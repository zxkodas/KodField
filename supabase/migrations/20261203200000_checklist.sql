-- M3: job checklists.
--
-- Rules:
-- - Checklist items belong to a job and are visible to whoever can see the job: the company's
--   owner, and the worker assigned to it.
-- - Owners add, edit, reorder and delete items.
-- - Ticking an item goes through public.set_checklist_item_done: owners on any job of their
--   company, workers only on their own open jobs (not done or cancelled).
-- - Error keys: not_signed_in, item_not_found, job_closed, invalid_item_text, job_invalid.

-- Lets checklist items reference a job *of the same company* with a composite foreign key.
alter table public.jobs add constraint jobs_company_id_key unique (company_id, id);

create table public.checklist_items (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null default private.my_company_id() references public.companies (id) on delete cascade,
  job_id uuid not null,
  text text not null constraint invalid_item_text check (char_length(btrim(text)) between 1 and 200),
  done boolean not null default false,
  position integer not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint job_invalid foreign key (company_id, job_id)
    references public.jobs (company_id, id) on delete cascade
);
create index checklist_items_job_idx on public.checklist_items (job_id, position);

create trigger checklist_items_touch before update on public.checklist_items
  for each row execute function private.touch_updated_at();

-- Table access ------------------------------------------------------------------------------
-- done is never written directly: it changes through set_checklist_item_done.
alter table public.checklist_items enable row level security;

revoke all on public.checklist_items from anon, authenticated;
grant select, delete on public.checklist_items to authenticated;
grant insert (job_id, text, position), update (text, position) on public.checklist_items to authenticated;

create policy "owners read every checklist, workers the checklists of their jobs" on public.checklist_items
  for select to authenticated
  using (
    company_id = (select private.my_company_id())
    and (
      (select private.is_owner())
      or exists (
        select 1 from public.jobs j
        where j.id = checklist_items.job_id and j.assigned_to = (select auth.uid())
      )
    )
  );

create policy "owners add checklist items" on public.checklist_items
  for insert to authenticated
  with check (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners edit checklist items" on public.checklist_items
  for update to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()))
  with check (company_id = (select private.my_company_id()));

create policy "owners delete checklist items" on public.checklist_items
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- API functions -----------------------------------------------------------------------------

-- Ticks or unticks an item. Setting the value it already has does nothing.
create function public.set_checklist_item_done(item_id uuid, is_done boolean) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  job public.jobs;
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

  update public.checklist_items set done = coalesce(is_done, false)
    where id = item_id and done is distinct from coalesce(is_done, false);
end
$$;

revoke all on function public.set_checklist_item_done(uuid, boolean) from public, anon;
grant execute on function public.set_checklist_item_done(uuid, boolean) to authenticated;

-- Live updates ------------------------------------------------------------------------------
do $$
begin
  if exists (select 1 from pg_publication where pubname = 'supabase_realtime') then
    alter publication supabase_realtime add table public.checklist_items;
  end if;
end
$$;
