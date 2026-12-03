-- M1: companies, members and invite codes.
--
-- Rules:
-- - A user belongs to at most one company (v1).
-- - Members only ever see rows of their own company.
-- - Companies, memberships and invites are created only through the functions at the bottom,
--   never by writing to the tables directly.
-- - Error messages raised here are stable keys the app maps to text: not_signed_in,
--   already_member, not_owner, invite_invalid, invalid_name.

create type public.member_role as enum ('owner', 'worker');

create table public.companies (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(btrim(name)) between 1 and 80),
  created_at timestamptz not null default now()
);

create table public.members (
  user_id uuid primary key references auth.users (id) on delete cascade,
  company_id uuid not null references public.companies (id) on delete cascade,
  role public.member_role not null,
  display_name text not null check (char_length(btrim(display_name)) between 1 and 60),
  created_at timestamptz not null default now()
);
create index members_company_id_idx on public.members (company_id);

create table public.invites (
  code text primary key check (code ~ '^[A-HJ-NP-Z2-9]{8}$'),
  company_id uuid not null references public.companies (id) on delete cascade,
  role public.member_role not null default 'worker',
  created_by uuid not null references auth.users (id) on delete cascade,
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default now() + interval '7 days',
  used_by uuid references auth.users (id) on delete set null,
  used_at timestamptz
);
create index invites_company_id_idx on public.invites (company_id);

-- Helpers for the policies. They live outside the API-exposed schemas and run as their owner,
-- so policies on members can read members without recursing into themselves.
create schema if not exists private;
grant usage on schema private to authenticated;

create function private.my_company_id() returns uuid
language sql stable security definer set search_path = ''
as $$ select company_id from public.members where user_id = auth.uid() $$;

create function private.is_owner() returns boolean
language sql stable security definer set search_path = ''
as $$ select exists (select 1 from public.members where user_id = auth.uid() and role = 'owner') $$;

create function private.new_invite_code() returns text
language plpgsql volatile set search_path = ''
as $$
declare
  alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; -- 32 symbols, no I, O, 0 or 1
  bytes bytea := extensions.gen_random_bytes(8);
  result text := '';
begin
  for i in 0..7 loop
    result := result || substr(alphabet, (get_byte(bytes, i) % 32) + 1, 1);
  end loop;
  return result;
end
$$;

revoke all on function private.my_company_id() from public;
revoke all on function private.is_owner() from public;
revoke all on function private.new_invite_code() from public;
grant execute on function private.my_company_id() to authenticated;
grant execute on function private.is_owner() to authenticated;

-- Table access: nothing for anonymous users; signed-in users read through the policies below
-- and may only change what is granted explicitly.
alter table public.companies enable row level security;
alter table public.members enable row level security;
alter table public.invites enable row level security;

revoke all on public.companies, public.members, public.invites from anon, authenticated;
grant select on public.companies, public.members, public.invites to authenticated;
grant update (name) on public.companies to authenticated;
grant update (display_name) on public.members to authenticated;
grant delete on public.members, public.invites to authenticated;

create policy "members read their company" on public.companies
  for select to authenticated using (id = (select private.my_company_id()));

create policy "owners rename their company" on public.companies
  for update to authenticated
  using (id = (select private.my_company_id()) and (select private.is_owner()))
  with check (id = (select private.my_company_id()));

create policy "members read their teammates" on public.members
  for select to authenticated using (company_id = (select private.my_company_id()));

create policy "members edit their own name" on public.members
  for update to authenticated
  using (user_id = (select auth.uid()))
  with check (user_id = (select auth.uid()));

create policy "owners remove workers" on public.members
  for delete to authenticated
  using (
    company_id = (select private.my_company_id())
    and (select private.is_owner())
    and role = 'worker'
  );

create policy "owners read their invites" on public.invites
  for select to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners revoke their invites" on public.invites
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- API functions -----------------------------------------------------------------------------

create function public.create_company(company_name text, display_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  new_id uuid;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if char_length(btrim(coalesce(company_name, ''))) not between 1 and 80
     or char_length(btrim(coalesce(display_name, ''))) not between 1 and 60 then
    raise exception 'invalid_name';
  end if;
  if exists (select 1 from public.members where user_id = uid) then
    raise exception 'already_member';
  end if;

  insert into public.companies (name) values (btrim(company_name)) returning id into new_id;
  insert into public.members (user_id, company_id, role, display_name)
    values (uid, new_id, 'owner', btrim(display_name));
  return new_id;
end
$$;

create function public.create_invite() returns text
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  company uuid;
  new_code text;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select company_id into company from public.members where user_id = uid and role = 'owner';
  if company is null then raise exception 'not_owner'; end if;

  for attempt in 1..5 loop
    new_code := private.new_invite_code();
    begin
      insert into public.invites (code, company_id, role, created_by)
        values (new_code, company, 'worker', uid);
      return new_code;
    exception when unique_violation then
      -- Same code already exists; try another one.
    end;
  end loop;
  raise exception 'could not create a unique invite code';
end
$$;

create function public.join_company(invite_code text, display_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  clean_code text := upper(regexp_replace(coalesce(invite_code, ''), '[^A-Za-z0-9]', '', 'g'));
  invite public.invites;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if char_length(btrim(coalesce(display_name, ''))) not between 1 and 60 then
    raise exception 'invalid_name';
  end if;
  if exists (select 1 from public.members where user_id = uid) then
    raise exception 'already_member';
  end if;

  select * into invite from public.invites where code = clean_code for update;
  if invite.code is null or invite.used_by is not null or invite.expires_at <= now() then
    raise exception 'invite_invalid';
  end if;

  insert into public.members (user_id, company_id, role, display_name)
    values (uid, invite.company_id, invite.role, btrim(display_name));
  update public.invites set used_by = uid, used_at = now() where code = invite.code;
  return invite.company_id;
end
$$;

revoke all on function public.create_company(text, text) from public, anon;
revoke all on function public.create_invite() from public, anon;
revoke all on function public.join_company(text, text) from public, anon;
grant execute on function public.create_company(text, text) to authenticated;
grant execute on function public.create_invite() to authenticated;
grant execute on function public.join_company(text, text) to authenticated;
