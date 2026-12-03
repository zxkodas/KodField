-- M4: offline sync.
--
-- Phones queue changes while offline and send them later, possibly more than once (a reply can be
-- lost after the server applied the change). So every function the queue calls is safe to repeat,
-- and conflicts follow two rules:
-- - Status only moves forward: a move to an earlier status does nothing and returns the status the
--   job already has. A different status on a done or cancelled job raises job_closed.
-- - Otherwise the newest change wins: ticks and signatures carry the time they were made on the
--   phone (corrected to server time), and an older change never replaces a newer one. A time in
--   the future counts as now, so a phone with a wrong clock can't win every conflict.
-- - Photos and checklist items get their ids on the phone, so sending one twice saves it once.
-- New error key: job_closed for status changes.

-- The server's clock, so phones can correct the times they put on queued changes.
create function public.server_now() returns timestamptz
language sql volatile set search_path = ''
as $$ select clock_timestamp() $$;

revoke all on function public.server_now() from public, anon;
grant execute on function public.server_now() to authenticated;

-- Status ------------------------------------------------------------------------------------

drop function public.set_job_status(uuid, public.job_status);

-- Moves a job forward and returns its status afterwards. Repeating a move, or a move to a status
-- the job is already past, does nothing.
create function public.set_job_status(job_id uuid, new_status public.job_status) returns public.job_status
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
  if job.status = new_status then return job.status; end if;
  if job.status in ('done', 'cancelled') then raise exception 'job_closed'; end if;
  if new_status <> 'cancelled' and new_status < job.status then return job.status; end if;

  update public.jobs set status = new_status where id = job.id; -- the trigger checks the move
  return new_status;
end
$$;

revoke all on function public.set_job_status(uuid, public.job_status) from public, anon;
grant execute on function public.set_job_status(uuid, public.job_status) to authenticated;

-- Checklist ---------------------------------------------------------------------------------

-- When done was last changed, on its own: editing an item's text must not make an older offline
-- tick lose.
alter table public.checklist_items add column done_changed_at timestamptz;

-- Items can be created with an id from the phone, so a repeated insert is recognised.
grant insert (id) on public.checklist_items to authenticated;

drop function public.set_checklist_item_done(uuid, boolean);

-- Ticks or unticks an item, unless a newer change already did something else. changed_at is when
-- the change was made (null: now).
create function public.set_checklist_item_done(item_id uuid, is_done boolean, changed_at timestamptz default null)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  job public.jobs;
  stamp timestamptz := least(coalesce(changed_at, clock_timestamp()), clock_timestamp());
begin
  if uid is null then raise exception 'not_signed_in'; end if;

  select * into me from public.members m where m.user_id = uid;
  select j.* into job
    from public.checklist_items i
    join public.jobs j on j.id = i.job_id
    where i.id = item_id and i.company_id = me.company_id;
  if job.id is null or (me.role <> 'owner' and job.assigned_to is distinct from uid) then
    raise exception 'item_not_found';
  end if;
  if me.role <> 'owner' and job.status in ('done', 'cancelled') then raise exception 'job_closed'; end if;

  -- The time is kept even when the value doesn't change, so a later, older change still loses.
  update public.checklist_items
    set done = coalesce(is_done, false), done_changed_at = stamp
    where id = item_id and (done_changed_at is null or done_changed_at < stamp);
end
$$;

revoke all on function public.set_checklist_item_done(uuid, boolean, timestamptz) from public, anon;
grant execute on function public.set_checklist_item_done(uuid, boolean, timestamptz) to authenticated;

-- Photos ------------------------------------------------------------------------------------

-- Records an uploaded photo under the id the phone gave it. Recording the same id again does
-- nothing, even if the job has closed since, because it was saved the first time.
create function public.add_photo(photo_id uuid, job_id uuid, kind public.photo_kind, storage_path text) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  job public.jobs;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not private.can_see_job(add_photo.job_id) then raise exception 'job_not_found'; end if;
  if exists (select 1 from public.photos p where p.id = photo_id and p.job_id = add_photo.job_id) then return; end if;
  if not private.can_work_on_job(add_photo.job_id) then raise exception 'job_closed'; end if;

  select * into job from public.jobs j where j.id = add_photo.job_id;
  insert into public.photos (id, company_id, job_id, kind, storage_path, created_by)
    values (photo_id, job.company_id, job.id, kind, storage_path, uid);
end
$$;

revoke all on function public.add_photo(uuid, uuid, public.photo_kind, text) from public, anon;
grant execute on function public.add_photo(uuid, uuid, public.photo_kind, text) to authenticated;

-- Signatures --------------------------------------------------------------------------------

drop function public.save_signature(uuid, text, text, real);

-- Saves the client's signature, unless a newer one is already saved. signed_at is when it was
-- signed on the phone (null: now).
create function public.save_signature(job_id uuid, signer_name text, strokes text, aspect real, signed_at timestamptz default null)
returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  job public.jobs;
  stamp timestamptz := least(coalesce(signed_at, clock_timestamp()), clock_timestamp());
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not private.can_see_job(job_id) then raise exception 'job_not_found'; end if;
  if not private.can_work_on_job(job_id) then raise exception 'job_closed'; end if;

  select * into job from public.jobs j where j.id = save_signature.job_id;
  insert into public.signatures as s (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (job.id, job.company_id, btrim(signer_name), strokes, aspect, stamp, uid)
    on conflict on constraint signatures_pkey do update
      set signer_name = excluded.signer_name,
          strokes = excluded.strokes,
          aspect = excluded.aspect,
          signed_at = excluded.signed_at,
          signed_by = excluded.signed_by
      where s.signed_at < excluded.signed_at;
end
$$;

revoke all on function public.save_signature(uuid, text, text, real, timestamptz) from public, anon;
grant execute on function public.save_signature(uuid, text, text, real, timestamptz) to authenticated;
