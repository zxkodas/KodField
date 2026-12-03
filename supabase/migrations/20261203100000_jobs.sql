-- M2: clients and jobs.
--
-- Rules:
-- - Members only ever see rows of their own company.
-- - Owners create and edit clients and jobs. Workers see only the jobs assigned to them, and the
--   clients of those jobs.
-- - Status changes only through public.set_job_status. Workers may change it only on their own
--   jobs; only owners may cancel.
-- - Status only moves forward: scheduled -> on_the_way -> in_progress -> done (steps may be
--   skipped), or to cancelled from any open status. done and cancelled are final. A trigger
--   enforces this for every writer, not only the API.
-- - Error messages raised here, and the constraint names, are stable keys the app maps to text:
--   not_signed_in, job_not_found, not_owner, status_invalid, invalid_title, invalid_description,
--   invalid_window, invalid_client_name, invalid_phone, invalid_address, invalid_location,
--   client_invalid, assignee_invalid.

create type public.job_status as enum ('scheduled', 'on_the_way', 'in_progress', 'done', 'cancelled');

-- Lets jobs reference a member *of the same company* with a composite foreign key.
alter table public.members add constraint members_company_user_key unique (company_id, user_id);

create table public.clients (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null default private.my_company_id() references public.companies (id) on delete cascade,
  name text not null constraint invalid_client_name check (char_length(btrim(name)) between 1 and 80),
  phone text constraint invalid_phone check (char_length(phone) <= 40),
  address text constraint invalid_address check (char_length(address) <= 200),
  latitude double precision,
  longitude double precision,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint invalid_location check (
    (latitude is null and longitude is null)
    or (latitude between -90 and 90 and longitude between -180 and 180)
  ),
  constraint clients_company_id_key unique (company_id, id)
);

create table public.jobs (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null default private.my_company_id() references public.companies (id) on delete cascade,
  client_id uuid not null,
  assigned_to uuid,
  title text not null constraint invalid_title check (char_length(btrim(title)) between 1 and 120),
  description text constraint invalid_description check (char_length(description) <= 2000),
  scheduled_start timestamptz not null,
  scheduled_end timestamptz not null,
  status public.job_status not null default 'scheduled',
  tracking_token text not null unique default encode(extensions.gen_random_bytes(16), 'hex'),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint invalid_window check (scheduled_end > scheduled_start),
  -- The client and the assigned worker must belong to the job's company.
  constraint client_invalid foreign key (company_id, client_id)
    references public.clients (company_id, id) on delete restrict,
  constraint assignee_invalid foreign key (company_id, assigned_to)
    references public.members (company_id, user_id) on delete set null (assigned_to)
);
create index jobs_company_start_idx on public.jobs (company_id, scheduled_start);
create index jobs_assigned_to_idx on public.jobs (assigned_to);
create index jobs_client_id_idx on public.jobs (company_id, client_id);

-- Triggers ----------------------------------------------------------------------------------

-- clock_timestamp, not now(): several changes in one transaction still get increasing times,
-- which the offline sync (M4) relies on.
create function private.touch_updated_at() returns trigger
language plpgsql set search_path = ''
as $$
begin
  new.updated_at := clock_timestamp();
  return new;
end
$$;

create trigger clients_touch before update on public.clients
  for each row execute function private.touch_updated_at();
create trigger jobs_touch before update on public.jobs
  for each row execute function private.touch_updated_at();

-- Jobs start as scheduled and their status only moves forward. Enum values compare in the order
-- they were declared, so "forward" is simply new > old.
create function private.check_job_status() returns trigger
language plpgsql set search_path = ''
as $$
begin
  if tg_op = 'INSERT' then
    if new.status <> 'scheduled' then raise exception 'status_invalid'; end if;
  elsif new.status is distinct from old.status then
    if old.status in ('done', 'cancelled') then raise exception 'status_invalid'; end if;
    if new.status <> 'cancelled' and new.status <= old.status then raise exception 'status_invalid'; end if;
  end if;
  return new;
end
$$;

create trigger jobs_status_forward before insert or update of status on public.jobs
  for each row execute function private.check_job_status();

revoke all on function private.touch_updated_at() from public;
revoke all on function private.check_job_status() from public;

-- Table access ------------------------------------------------------------------------------
-- company_id, status, tracking_token and the timestamps are never written by the app: they come
-- from defaults, triggers and set_job_status.
alter table public.clients enable row level security;
alter table public.jobs enable row level security;

revoke all on public.clients, public.jobs from anon, authenticated;
grant select, delete on public.clients, public.jobs to authenticated;
grant insert (name, phone, address, latitude, longitude),
      update (name, phone, address, latitude, longitude)
  on public.clients to authenticated;
grant insert (client_id, assigned_to, title, description, scheduled_start, scheduled_end),
      update (client_id, assigned_to, title, description, scheduled_start, scheduled_end)
  on public.jobs to authenticated;

create policy "owners read their clients, workers the clients of their jobs" on public.clients
  for select to authenticated
  using (
    company_id = (select private.my_company_id())
    and (
      (select private.is_owner())
      or exists (select 1 from public.jobs j where j.client_id = clients.id and j.assigned_to = (select auth.uid()))
    )
  );

create policy "owners add clients" on public.clients
  for insert to authenticated
  with check (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners edit clients" on public.clients
  for update to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()))
  with check (company_id = (select private.my_company_id()));

create policy "owners delete clients" on public.clients
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners read their jobs, workers the jobs assigned to them" on public.jobs
  for select to authenticated
  using (
    company_id = (select private.my_company_id())
    and ((select private.is_owner()) or assigned_to = (select auth.uid()))
  );

create policy "owners add jobs" on public.jobs
  for insert to authenticated
  with check (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners edit jobs" on public.jobs
  for update to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()))
  with check (company_id = (select private.my_company_id()));

create policy "owners delete jobs" on public.jobs
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- API functions -----------------------------------------------------------------------------

-- Moves a job to a new status. Setting the status it already has does nothing, so a retried
-- request (or a later offline sync) is harmless.
create function public.set_job_status(job_id uuid, new_status public.job_status) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  job public.jobs;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if new_status is null then raise exception 'status_invalid'; end if;

  select * into me from public.members m where m.user_id = uid;
  select * into job from public.jobs j where j.id = job_id and j.company_id = me.company_id for update;
  if job.id is null or (me.role <> 'owner' and job.assigned_to is distinct from uid) then
    raise exception 'job_not_found';
  end if;
  if new_status = 'cancelled' and me.role <> 'owner' then raise exception 'not_owner'; end if;
  if job.status = new_status then return; end if;

  update public.jobs set status = new_status where id = job.id; -- the trigger checks the move
end
$$;

revoke all on function public.set_job_status(uuid, public.job_status) from public, anon;
grant execute on function public.set_job_status(uuid, public.job_status) to authenticated;

-- Live updates ------------------------------------------------------------------------------
-- Realtime sends row changes to subscribed apps, filtered by the select policies above. members is
-- included so a worker who just joined shows up in the owner's assign list right away.
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    alter publication supabase_realtime add table public.clients, public.jobs, public.members;
  end if;
end
$$;
