-- Tests for M4 offline sync: every queued change is safe to send twice, and conflicts follow the
-- forward-only and newest-wins rules. Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(25);

-- Company A: owner Ana, worker Walter.
insert into auth.users (id, email, aud, role) values
  ('00000000-0000-0000-0000-0000000000a1', 'ana@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a2', 'walter@test.local', 'authenticated', 'authenticated');

insert into public.companies (id, name) values ('10000000-0000-0000-0000-00000000000a', 'Clima Sur');

insert into public.members (user_id, company_id, role, display_name) values
  ('00000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'owner', 'Ana'),
  ('00000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', 'worker', 'Walter');

insert into public.clients (id, company_id, name) values
  ('20000000-0000-0000-0000-00000000000a', '10000000-0000-0000-0000-00000000000a', 'Laura Gomez');

-- j1 and j2: Walter's jobs.
insert into public.jobs (id, company_id, client_id, assigned_to, title, scheduled_start, scheduled_end) values
  ('30000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a2', 'Fix AC', now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a2', 'Install split', now(), now() + interval '2 hours');

create function pg_temp.act_as(uid uuid) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- Server clock -----------------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select ok(public.server_now() is not null, 'members can read the server clock');

-- Status -----------------------------------------------------------------------------------
select is(public.set_job_status('30000000-0000-0000-0000-0000000000a1', 'in_progress')::text, 'in_progress',
  'a status change returns the new status');
select is(public.set_job_status('30000000-0000-0000-0000-0000000000a1', 'on_the_way')::text, 'in_progress',
  'a queued earlier step arriving late is skipped');
select is(public.set_job_status('30000000-0000-0000-0000-0000000000a1', 'in_progress')::text, 'in_progress',
  'sending the same status twice is harmless');

-- Checklist: ids from the phone and newest-wins ticks ---------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok($$ insert into public.checklist_items (id, job_id, text) values
  ('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 'Clean filters')
  on conflict (id) do nothing $$, 'owners can add an item with an id made on the phone');
select lives_ok($$ insert into public.checklist_items (id, job_id, text) values
  ('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 'Clean filters')
  on conflict (id) do nothing $$, 'adding the same item again is harmless');
select is((select count(*)::int from public.checklist_items), 1, 'the item is saved once');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.set_checklist_item_done('40000000-0000-0000-0000-0000000000a1', true, now() - interval '10 minutes') $$,
  'a worker can send a tick made offline');
select is((select done from public.checklist_items), true, 'the offline tick is saved');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok($$ select public.set_checklist_item_done('40000000-0000-0000-0000-0000000000a1', false, now() - interval '5 minutes') $$,
  'the owner unticks it later');
select is((select done from public.checklist_items), false, 'the newer untick wins');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.set_checklist_item_done('40000000-0000-0000-0000-0000000000a1', true, now() - interval '8 minutes') $$,
  'an older tick arriving late is accepted');
select is((select done from public.checklist_items), false, 'but it does not replace the newer change');

select lives_ok($$ select public.set_checklist_item_done('40000000-0000-0000-0000-0000000000a1', true, now() + interval '1 day') $$,
  'a tick from a phone with its clock ahead is accepted');
select ok((select done_changed_at <= clock_timestamp() from public.checklist_items), 'its time is capped at the server''s clock');

-- Photos -----------------------------------------------------------------------------------
select lives_ok($$ select public.add_photo('50000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 'before',
  '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/50000000-0000-0000-0000-0000000000a1.jpg') $$,
  'a worker can record a photo with an id made on the phone');
select lives_ok($$ select public.add_photo('50000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 'before',
  '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/50000000-0000-0000-0000-0000000000a1.jpg') $$,
  'recording the same photo again is harmless');
select is((select count(*)::int from public.photos), 1, 'the photo is saved once');
select is((select created_by from public.photos), '00000000-0000-0000-0000-0000000000a2'::uuid, 'the photo records who took it');

-- Signatures -------------------------------------------------------------------------------
select lives_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', 'Laura', 'M1 2L3 4', 1, now() - interval '1 minute') $$,
  'a worker can send a signature made offline');
select lives_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', 'Old', 'M5 6L7 8', 1, now() - interval '1 hour') $$,
  'an older signature arriving late is accepted');
select is((select signer_name from public.signatures), 'Laura', 'but it does not replace the newer one');

-- Closed jobs ------------------------------------------------------------------------------
select is(public.set_job_status('30000000-0000-0000-0000-0000000000a1', 'done')::text, 'done', 'the worker finishes the job');
select lives_ok($$ select public.add_photo('50000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 'before',
  '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/50000000-0000-0000-0000-0000000000a1.jpg') $$,
  'a photo saved before the job closed can still be confirmed');
select throws_ok($$ select public.add_photo('50000000-0000-0000-0000-0000000000a2', '30000000-0000-0000-0000-0000000000a1', 'after',
  '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/50000000-0000-0000-0000-0000000000a2.jpg') $$,
  'P0001', 'job_closed', 'a new photo on a closed job is refused');

select * from finish();
rollback;
