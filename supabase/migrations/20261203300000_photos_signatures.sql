-- M3: before/after photos and the client's signature.
--
-- Rules:
-- - Photos and signatures are visible to whoever can see the job: the company's owner and the
--   worker assigned to it.
-- - Adding them is "working on the job": owners always, the assigned worker only while the job is
--   open (not done or cancelled). Only owners delete.
-- - Photo files live in the private storage bucket job-photos at <company id>/<job id>/<file>,
--   and the storage policies use the same rules as the photos table.
-- - A signature is the drawn lines (an SVG path in a 1000x1000 box, plus the pad's width/height
--   ratio), not an image file. One per job; signing again replaces it.
-- - Error keys: not_signed_in, job_not_found, job_closed, invalid_signer_name, invalid_signature,
--   photo_path_invalid, job_invalid.

create type public.photo_kind as enum ('before', 'after');

-- Helpers shared by the table and storage policies ------------------------------------------

-- Whether the current user can see the job: its company's owner, or the worker assigned to it.
create function private.can_see_job(job uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1
    from public.jobs j
    join public.members m on m.user_id = auth.uid() and m.company_id = j.company_id
    where j.id = job and (m.role = 'owner' or j.assigned_to = auth.uid())
  )
$$;

-- Whether the current user can add photos or a signature: owners always, the assigned worker
-- while the job is open.
create function private.can_work_on_job(job uuid) returns boolean
language sql stable security definer set search_path = ''
as $$
  select exists (
    select 1
    from public.jobs j
    join public.members m on m.user_id = auth.uid() and m.company_id = j.company_id
    where j.id = job
      and (m.role = 'owner' or (j.assigned_to = auth.uid() and j.status not in ('done', 'cancelled')))
  )
$$;

-- The job a storage path belongs to, when it has the form <company id>/<job id>/<file> and the
-- company is really that job's company. Null otherwise.
create function private.job_of_file(object_name text) returns uuid
language sql stable security definer set search_path = ''
as $$
  select j.id
  from public.jobs j
  where object_name ~ '^[0-9a-f-]{36}/[0-9a-f-]{36}/[^/]+$'
    and j.company_id::text = split_part(object_name, '/', 1)
    and j.id::text = split_part(object_name, '/', 2)
$$;

revoke all on function private.can_see_job(uuid) from public;
revoke all on function private.can_work_on_job(uuid) from public;
revoke all on function private.job_of_file(text) from public;
grant execute on function private.can_see_job(uuid) to authenticated;
grant execute on function private.can_work_on_job(uuid) to authenticated;
grant execute on function private.job_of_file(text) to authenticated;

-- Photos ------------------------------------------------------------------------------------

create table public.photos (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null default private.my_company_id() references public.companies (id) on delete cascade,
  job_id uuid not null,
  kind public.photo_kind not null,
  storage_path text not null unique,
  created_by uuid default auth.uid() references auth.users (id) on delete set null,
  created_at timestamptz not null default now(),
  constraint job_invalid foreign key (company_id, job_id)
    references public.jobs (company_id, id) on delete cascade,
  -- The file must sit in this job's folder.
  constraint photo_path_invalid check (
    storage_path ~ ('^' || company_id::text || '/' || job_id::text || '/[^/]+$')
  )
);
create index photos_job_idx on public.photos (job_id, created_at);

alter table public.photos enable row level security;
revoke all on public.photos from anon, authenticated;
grant select, delete on public.photos to authenticated;
grant insert (job_id, kind, storage_path) on public.photos to authenticated;

create policy "members read the photos of jobs they can see" on public.photos
  for select to authenticated
  using (company_id = (select private.my_company_id()) and private.can_see_job(job_id));

create policy "owners and the assigned worker add photos" on public.photos
  for insert to authenticated
  with check (
    company_id = (select private.my_company_id())
    and private.can_work_on_job(job_id)
    and created_by = (select auth.uid())
  );

create policy "owners delete photos" on public.photos
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- Signatures --------------------------------------------------------------------------------

create table public.signatures (
  job_id uuid primary key,
  company_id uuid not null references public.companies (id) on delete cascade,
  signer_name text not null constraint invalid_signer_name check (char_length(btrim(signer_name)) between 1 and 80),
  strokes text not null constraint invalid_signature check (
    char_length(strokes) between 1 and 100000 and strokes ~ '^[ML0-9 ]+$'
  ),
  aspect real not null constraint invalid_signature_aspect check (aspect between 0.2 and 5),
  signed_at timestamptz not null default now(),
  signed_by uuid references auth.users (id) on delete set null,
  constraint job_invalid foreign key (company_id, job_id)
    references public.jobs (company_id, id) on delete cascade
);

alter table public.signatures enable row level security;
revoke all on public.signatures from anon, authenticated;
grant select, delete on public.signatures to authenticated;

create policy "members read the signatures of jobs they can see" on public.signatures
  for select to authenticated
  using (company_id = (select private.my_company_id()) and private.can_see_job(job_id));

create policy "owners delete signatures" on public.signatures
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- Saves (or replaces) the client's signature for a job.
create function public.save_signature(job_id uuid, signer_name text, strokes text, aspect real) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  job public.jobs;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not private.can_see_job(job_id) then raise exception 'job_not_found'; end if;
  if not private.can_work_on_job(job_id) then raise exception 'job_closed'; end if;

  select * into job from public.jobs j where j.id = save_signature.job_id;
  insert into public.signatures as s (job_id, company_id, signer_name, strokes, aspect, signed_by)
    values (job.id, job.company_id, btrim(signer_name), strokes, aspect, uid)
    on conflict on constraint signatures_pkey do update
      set signer_name = excluded.signer_name,
          strokes = excluded.strokes,
          aspect = excluded.aspect,
          signed_at = now(),
          signed_by = excluded.signed_by;
end
$$;

revoke all on function public.save_signature(uuid, text, text, real) from public, anon;
grant execute on function public.save_signature(uuid, text, text, real) to authenticated;

-- Storage -----------------------------------------------------------------------------------
-- Skipped where the storage schema doesn't exist (a bare database); Supabase always has it.
do $$
begin
  if to_regclass('storage.buckets') is null or to_regclass('storage.objects') is null then
    return;
  end if;

  insert into storage.buckets (id, name, public) values ('job-photos', 'job-photos', false)
    on conflict (id) do nothing;

  -- Newer storage versions can also cap size and type at the bucket.
  if exists (
    select 1 from information_schema.columns
    where table_schema = 'storage' and table_name = 'buckets' and column_name = 'allowed_mime_types'
  ) then
    execute $sql$
      update storage.buckets
      set file_size_limit = 10485760, allowed_mime_types = array['image/jpeg', 'image/png']
      where id = 'job-photos'
    $sql$;
  end if;

  execute $sql$
    create policy "job photos: members read files of jobs they can see" on storage.objects
      for select to authenticated
      using (bucket_id = 'job-photos' and private.can_see_job(private.job_of_file(name)))
  $sql$;
  execute $sql$
    create policy "job photos: owners and the assigned worker upload" on storage.objects
      for insert to authenticated
      with check (bucket_id = 'job-photos' and private.can_work_on_job(private.job_of_file(name)))
  $sql$;
  execute $sql$
    create policy "job photos: owners delete" on storage.objects
      for delete to authenticated
      using (
        bucket_id = 'job-photos'
        and (select private.is_owner())
        and private.can_see_job(private.job_of_file(name))
      )
  $sql$;
end
$$;

-- Live updates ------------------------------------------------------------------------------
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    alter publication supabase_realtime add table public.photos, public.signatures;
  end if;
end
$$;
