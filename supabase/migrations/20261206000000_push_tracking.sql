-- M6: push notifications and the client tracking link.
--
-- Rules:
-- - A job records when it was closed (done or cancelled). The tracking link stops working 30 days
--   after that.
-- - Anyone holding a job's tracking token can read a small public summary through track_job: the
--   business name, phone and logo, the job's title, time window and status, the technician's first
--   name, and, once the job is done, the checklist count and the signer's name. Never the address,
--   description, prices, photos, or any client detail.
-- - Owners can make a new tracking token for a job; the old one stops working at once.
-- - Changes that matter to a tracking page send an empty broadcast on the channel track:<token>, so
--   the page fetches again. A failing broadcast never blocks a write.
-- - Push tokens (one row per phone) are saved and deleted only through functions. A phone that
--   switches accounts moves its token to the new user.
-- - Assigning a job to a worker, and finishing a job, call the push Edge Function through pg_net,
--   after the transaction commits. The URL and the shared secret live in the vault (push_url and
--   push_secret); without them nothing is sent. The person who made the change is sent along as
--   actor, so the function can leave them out.
-- - Error keys: not_signed_in, no_company, not_owner, job_not_found, invalid_push_token,
--   invalid_platform. Only invalid_push_token and invalid_platform are new.

create extension if not exists pg_net with schema extensions;

-- Jobs: when they closed --------------------------------------------------------------------

alter table public.jobs add column closed_at timestamptz;

-- The touch trigger would move updated_at on every closed job, which phones use to see changes.
alter table public.jobs disable trigger jobs_touch;
update public.jobs set closed_at = updated_at where status in ('done', 'cancelled');
alter table public.jobs enable trigger jobs_touch;

create function private.set_job_closed_at() returns trigger
language plpgsql set search_path = ''
as $$
begin
  if new.status in ('done', 'cancelled') and new.status is distinct from old.status then
    new.closed_at := clock_timestamp();
  end if;
  return new;
end
$$;

create trigger jobs_closed_at before update of status on public.jobs
  for each row execute function private.set_job_closed_at();

revoke all on function private.set_job_closed_at() from public;

-- New tracking token (owners only) ----------------------------------------------------------

create function public.new_tracking_link(job_id uuid) returns text
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  new_token text;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select * into me from public.members m where m.user_id = uid;
  if me.role is distinct from 'owner' then raise exception 'not_owner'; end if;

  update public.jobs j
    set tracking_token = encode(extensions.gen_random_bytes(16), 'hex')
    where j.id = new_tracking_link.job_id and j.company_id = me.company_id
    returning j.tracking_token into new_token;
  if new_token is null then raise exception 'job_not_found'; end if;
  return new_token;
end
$$;

revoke all on function public.new_tracking_link(uuid) from public, anon;
grant execute on function public.new_tracking_link(uuid) to authenticated;

-- Tracking read -----------------------------------------------------------------------------

-- Returns the public summary of the job with this token, or null when the token is malformed,
-- unknown, or the job closed more than 30 days ago.
create function public.track_job(token text) returns jsonb
language plpgsql stable security definer set search_path = ''
as $$
declare
  job public.jobs;
  company public.companies;
  technician text;
  checklist jsonb;
  signature jsonb;
begin
  if track_job.token is null or track_job.token !~ '^[0-9a-f]{32}$' then return null; end if;

  select * into job from public.jobs j where j.tracking_token = track_job.token;
  if job.id is null then return null; end if;
  if job.closed_at < now() - interval '30 days' then return null; end if;

  select * into company from public.companies c where c.id = job.company_id;
  select split_part(btrim(m.display_name), ' ', 1) into technician
    from public.members m where m.user_id = job.assigned_to;

  if job.status = 'done' then
    select jsonb_build_object('done', count(*) filter (where i.done), 'total', count(*))
      into checklist
      from public.checklist_items i where i.job_id = job.id;
    select jsonb_build_object('signer_name', s.signer_name, 'signed_at', s.signed_at)
      into signature
      from public.signatures s where s.job_id = job.id;
  end if;

  return jsonb_build_object(
    'company', jsonb_build_object('name', company.name, 'phone', company.phone, 'logo_path', company.logo_path),
    'job', jsonb_build_object(
      'title', job.title, 'status', job.status, 'start', job.scheduled_start, 'end', job.scheduled_end,
      'closed_at', job.closed_at
    ),
    'technician', technician,
    'checklist', checklist,
    'signature', signature
  );
end
$$;

revoke all on function public.track_job(text) from public;
grant execute on function public.track_job(text) to anon, authenticated;

-- Live updates for tracking pages -----------------------------------------------------------

-- Sends the empty "changed" message on a token's channel. Any failure (no realtime schema, a
-- missing partition...) is ignored so the write that caused it still goes through.
create function private.send_tracking_broadcast(token text) returns void
language plpgsql security definer set search_path = ''
as $$
begin
  perform realtime.send('{}'::jsonb, 'changed', 'track:' || send_tracking_broadcast.token, false);
exception when others then
  null;
end
$$;

create function private.broadcast_tracking(job_id uuid) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  job_token text;
begin
  select j.tracking_token into job_token from public.jobs j where j.id = broadcast_tracking.job_id;
  if job_token is not null then
    perform private.send_tracking_broadcast(job_token);
  end if;
end
$$;

-- jobs: also tells pages on the old token when the token changes.
create function private.broadcast_job_change() returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  perform private.send_tracking_broadcast(new.tracking_token);
  if old.tracking_token is distinct from new.tracking_token then
    perform private.send_tracking_broadcast(old.tracking_token);
  end if;
  return null;
end
$$;

-- checklist_items and signatures: both have a job_id.
create function private.broadcast_child_change() returns trigger
language plpgsql security definer set search_path = ''
as $$
begin
  if tg_op = 'DELETE' then
    perform private.broadcast_tracking(old.job_id);
  else
    perform private.broadcast_tracking(new.job_id);
  end if;
  return null;
end
$$;

revoke all on function private.send_tracking_broadcast(text) from public;
revoke all on function private.broadcast_tracking(uuid) from public;
revoke all on function private.broadcast_job_change() from public;
revoke all on function private.broadcast_child_change() from public;

create trigger jobs_broadcast after update of status, scheduled_start, scheduled_end, assigned_to, title, tracking_token
  on public.jobs
  for each row execute function private.broadcast_job_change();
create trigger checklist_items_broadcast after insert or update or delete on public.checklist_items
  for each row execute function private.broadcast_child_change();
create trigger signatures_broadcast after insert or update on public.signatures
  for each row execute function private.broadcast_child_change();

-- The tracking page shows the logo straight from storage. The path holds a random uuid, and logos
-- already go out on every quote. The app keeps using authenticated downloads.
do $$
begin
  if to_regclass('storage.buckets') is not null then
    update storage.buckets set public = true where id = 'company-logos';
  end if;
end
$$;

-- Push tokens -------------------------------------------------------------------------------

create table public.push_tokens (
  token text primary key constraint invalid_push_token check (char_length(token) between 20 and 4096),
  user_id uuid not null references auth.users (id) on delete cascade,
  company_id uuid not null references public.companies (id) on delete cascade,
  platform text not null default 'android' constraint invalid_platform check (platform in ('android', 'ios')),
  updated_at timestamptz not null default now()
);
create index push_tokens_company_idx on public.push_tokens (company_id);
create index push_tokens_user_idx on public.push_tokens (user_id);

-- No grants and no policies: only the functions below and the service role touch this table.
alter table public.push_tokens enable row level security;
revoke all on public.push_tokens from anon, authenticated;

-- Saves this phone's token for the signed-in user. The same token from another user moves to them.
create function public.save_push_token(token text) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  company uuid;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select m.company_id into company from public.members m where m.user_id = uid;
  if company is null then raise exception 'no_company'; end if;

  insert into public.push_tokens as t (token, user_id, company_id)
    values (save_push_token.token, uid, company)
    on conflict on constraint push_tokens_pkey do update
      set user_id = excluded.user_id,
          company_id = excluded.company_id,
          updated_at = now();
end
$$;

-- Forgets a token, only if it belongs to the signed-in user.
create function public.delete_push_token(token text) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  delete from public.push_tokens t where t.token = delete_push_token.token and t.user_id = uid;
end
$$;

revoke all on function public.save_push_token(text) from public, anon;
revoke all on function public.delete_push_token(text) from public, anon;
grant execute on function public.save_push_token(text) to authenticated;
grant execute on function public.delete_push_token(text) to authenticated;

-- Push trigger ------------------------------------------------------------------------------

-- assigned: a job is assigned to a worker (on insert, or when assigned_to changes to someone)
-- while it is open. done: a job's status becomes done. The Edge Function works out the recipients
-- and drops the actor.
create function private.queue_push() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  push_event text;
  push_url text;
  push_secret text;
begin
  if tg_op = 'INSERT' then
    if new.assigned_to is not null and new.status not in ('done', 'cancelled') then
      push_event := 'assigned';
    end if;
  elsif new.status is distinct from old.status and new.status = 'done' then
    push_event := 'done';
  elsif new.assigned_to is not null
        and new.assigned_to is distinct from old.assigned_to
        and new.status not in ('done', 'cancelled') then
    push_event := 'assigned';
  end if;
  if push_event is null then return null; end if;

  -- A push must never block or undo the change, so any failure here (no vault, no pg_net...)
  -- just means nothing is sent.
  begin
    select s.decrypted_secret into push_url from vault.decrypted_secrets s where s.name = 'push_url';
    select s.decrypted_secret into push_secret from vault.decrypted_secrets s where s.name = 'push_secret';
    if push_url is null or push_secret is null then return null; end if;

    perform net.http_post(
      url := push_url,
      body := jsonb_build_object('job_id', new.id, 'event', push_event, 'actor', auth.uid()),
      headers := jsonb_build_object('Content-Type', 'application/json', 'Authorization', 'Bearer ' || push_secret)
    );
  exception when others then
    null;
  end;
  return null;
end
$$;

revoke all on function private.queue_push() from public;

create trigger jobs_push after insert or update of assigned_to, status on public.jobs
  for each row execute function private.queue_push();
