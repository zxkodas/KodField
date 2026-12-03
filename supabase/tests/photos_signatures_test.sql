-- Security tests for M3 photos, signatures and the storage helpers. Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(32);

-- Company A: owner Ana, workers Walter and Wanda. Company B: owner Bruno.
insert into auth.users (id, email, aud, role) values
  ('00000000-0000-0000-0000-0000000000a1', 'ana@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a2', 'walter@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a3', 'wanda@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000b1', 'bruno@test.local', 'authenticated', 'authenticated');

insert into public.companies (id, name) values
  ('10000000-0000-0000-0000-00000000000a', 'Clima Sur'),
  ('10000000-0000-0000-0000-00000000000b', 'Electricidad Norte');

insert into public.members (user_id, company_id, role, display_name) values
  ('00000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'owner', 'Ana'),
  ('00000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', 'worker', 'Walter'),
  ('00000000-0000-0000-0000-0000000000a3', '10000000-0000-0000-0000-00000000000a', 'worker', 'Wanda'),
  ('00000000-0000-0000-0000-0000000000b1', '10000000-0000-0000-0000-00000000000b', 'owner', 'Bruno');

insert into public.clients (id, company_id, name) values
  ('20000000-0000-0000-0000-00000000000a', '10000000-0000-0000-0000-00000000000a', 'Laura Gomez'),
  ('20000000-0000-0000-0000-00000000000b', '10000000-0000-0000-0000-00000000000b', 'Norte client');

-- j1: Walter's job, j2: Wanda's job, jb: company B's job.
insert into public.jobs (id, company_id, client_id, assigned_to, title, scheduled_start, scheduled_end) values
  ('30000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a2', 'Fix AC', now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a3', 'Install split', now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000b1', '10000000-0000-0000-0000-00000000000b', '20000000-0000-0000-0000-00000000000b',
   null, 'Norte job', now(), now() + interval '2 hours');

create function pg_temp.act_as(uid uuid) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- Storage paths
create temp table paths (label text primary key, path text not null);
grant all on paths to authenticated, anon;
insert into paths values
  ('j1', '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/one.jpg'),
  ('j1b', '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/two.jpg'),
  ('j2', '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a2/one.jpg'),
  ('jb', '10000000-0000-0000-0000-00000000000b/30000000-0000-0000-0000-0000000000b1/one.jpg'),
  -- company A's folder, company B's job: must not resolve
  ('mixed', '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000b1/one.jpg'),
  ('nested', '10000000-0000-0000-0000-00000000000a/30000000-0000-0000-0000-0000000000a1/x/one.jpg');

create function pg_temp.path(lbl text) returns text language sql stable as $$
  select path from paths where label = lbl
$$;

-- Storage helpers --------------------------------------------------------------------------
select is(private.job_of_file(pg_temp.path('j1')), '30000000-0000-0000-0000-0000000000a1'::uuid, 'a well-formed path resolves to its job');
select is(private.job_of_file(pg_temp.path('mixed')), null::uuid, 'a path mixing two companies resolves to nothing');
select is(private.job_of_file(pg_temp.path('nested')), null::uuid, 'nested folders resolve to nothing');
select is(private.job_of_file('not-a-path.jpg'), null::uuid, 'a bare file name resolves to nothing');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select ok(private.can_see_job(private.job_of_file(pg_temp.path('j1'))), 'a worker can read files of their job');
select ok(not private.can_see_job(private.job_of_file(pg_temp.path('j2'))), 'a worker cannot read files of a teammate''s job');
select ok(not private.can_see_job(private.job_of_file(pg_temp.path('jb'))), 'a worker cannot read files of another company');
select ok(private.can_work_on_job(private.job_of_file(pg_temp.path('j1'))), 'a worker can upload to their open job');
select ok(not private.can_work_on_job(private.job_of_file(pg_temp.path('j2'))), 'a worker cannot upload to a teammate''s job');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select ok(not private.can_see_job(private.job_of_file(pg_temp.path('j1'))), 'owner B cannot read company A files');
select ok(not private.can_work_on_job(private.job_of_file(pg_temp.path('mixed'))), 'a mixed path cannot be used to upload');

-- Photos -----------------------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok(
  format($$ insert into public.photos (job_id, kind, storage_path) values ('30000000-0000-0000-0000-0000000000a1', 'before', %L) $$, pg_temp.path('j1')),
  'a worker can add a photo to their job');
select is((select created_by from public.photos where storage_path = pg_temp.path('j1')), '00000000-0000-0000-0000-0000000000a2'::uuid,
  'the photo records who took it');
select throws_ok(
  format($$ insert into public.photos (job_id, kind, storage_path) values ('30000000-0000-0000-0000-0000000000a2', 'before', %L) $$, pg_temp.path('j2')),
  '42501', null::text, 'a worker cannot add photos to a teammate''s job');
select throws_ok(
  format($$ insert into public.photos (job_id, kind, storage_path) values ('30000000-0000-0000-0000-0000000000a1', 'after', %L) $$, pg_temp.path('j2')),
  '23514', null::text, 'a photo''s file must be in its own job''s folder');
select throws_ok(
  format($$ insert into public.photos (job_id, kind, storage_path, created_by) values ('30000000-0000-0000-0000-0000000000a1', 'after', %L, '00000000-0000-0000-0000-0000000000a1') $$, pg_temp.path('j1b')),
  '42501', null::text, 'who took a photo cannot be faked');
delete from public.photos where storage_path = pg_temp.path('j1');
select is((select count(*)::int from public.photos), 1, 'workers cannot delete photos');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a3');
select is((select count(*)::int from public.photos), 0, 'a worker cannot see a teammate''s photos');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select is((select count(*)::int from public.photos), 0, 'another company cannot see the photos');

-- Signatures -------------------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', ' Laura Gomez ', 'M10 20L30 40', 2.5) $$,
  'a worker can save the client''s signature on their job');
select is((select signer_name from public.signatures where job_id = '30000000-0000-0000-0000-0000000000a1'), 'Laura Gomez', 'the signer''s name is saved trimmed');
select lives_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', 'Laura G.', 'M1 2L3 4M5 6L7 8', 2.5) $$,
  'signing again replaces the signature');
select is((select count(*)::int from public.signatures), 1, 'there is one signature per job');
select throws_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a2', 'X', 'M1 2L3 4', 1) $$,
  'P0001', 'job_not_found', 'a worker cannot sign a teammate''s job');
select throws_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', '  ', 'M1 2L3 4', 1) $$,
  '23514', null::text, 'a signature needs the signer''s name');
select throws_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', 'X', '<script>', 1) $$,
  '23514', null::text, 'a signature is only path data');
select throws_ok($$ insert into public.signatures (job_id, company_id, signer_name, strokes, aspect) values ('30000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'X', 'M1 2', 1) $$,
  '42501', null::text, 'signatures cannot be written directly');

-- Closed jobs ------------------------------------------------------------------------------
reset role;
update public.jobs set status = 'done' where id = '30000000-0000-0000-0000-0000000000a1';
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select throws_ok($$ select public.save_signature('30000000-0000-0000-0000-0000000000a1', 'Laura', 'M1 2L3 4', 1) $$,
  'P0001', 'job_closed', 'workers cannot sign once the job is done');
select throws_ok(
  format($$ insert into public.photos (job_id, kind, storage_path) values ('30000000-0000-0000-0000-0000000000a1', 'after', %L) $$, pg_temp.path('j1b')),
  '42501', null::text, 'workers cannot add photos once the job is done');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok(
  format($$ insert into public.photos (job_id, kind, storage_path) values ('30000000-0000-0000-0000-0000000000a1', 'after', %L) $$, pg_temp.path('j1b')),
  'owners can still add photos to a closed job');
delete from public.photos where storage_path = pg_temp.path('j1');
select is((select count(*)::int from public.photos where job_id = '30000000-0000-0000-0000-0000000000a1'), 1, 'owners can delete photos');

-- Anonymous visitors get nothing -----------------------------------------------------------
set local role anon;
select throws_ok($$ select * from public.signatures $$, '42501', null::text, 'anonymous users cannot read signatures');

select * from finish();
rollback;
