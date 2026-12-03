-- Security tests for M2 (clients, jobs, status flow). Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(50);

-- Company A: owner Ana, workers Walter and Wanda. Company B: owner Bruno, worker Fede.
insert into auth.users (id, email, aud, role) values
  ('00000000-0000-0000-0000-0000000000a1', 'ana@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a2', 'walter@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a3', 'wanda@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000b1', 'bruno@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000b2', 'fede@test.local', 'authenticated', 'authenticated');

insert into public.companies (id, name) values
  ('10000000-0000-0000-0000-00000000000a', 'Clima Sur'),
  ('10000000-0000-0000-0000-00000000000b', 'Electricidad Norte');

insert into public.members (user_id, company_id, role, display_name) values
  ('00000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'owner', 'Ana'),
  ('00000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', 'worker', 'Walter'),
  ('00000000-0000-0000-0000-0000000000a3', '10000000-0000-0000-0000-00000000000a', 'worker', 'Wanda'),
  ('00000000-0000-0000-0000-0000000000b1', '10000000-0000-0000-0000-00000000000b', 'owner', 'Bruno'),
  ('00000000-0000-0000-0000-0000000000b2', '10000000-0000-0000-0000-00000000000b', 'worker', 'Fede');

-- Rows created during the test, by label.
create temp table ids (label text primary key, id uuid not null);
grant all on ids to authenticated, anon;

create function pg_temp.act_as(uid uuid) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

create function pg_temp.id(lbl text) returns uuid language sql stable as $$
  select id from ids where label = lbl
$$;

-- Owner B sets up a client and a job in company B -----------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
with c as (insert into public.clients (name) values ('Norte client') returning id)
  insert into ids select 'cb', id from c;
with j as (
  insert into public.jobs (client_id, assigned_to, title, scheduled_start, scheduled_end)
  values (pg_temp.id('cb'), '00000000-0000-0000-0000-0000000000b2', 'Norte job', now(), now() + interval '2 hours')
  returning id)
  insert into ids select 'jb', id from j;

-- Owner A creates clients and jobs ---------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
with c as (insert into public.clients (name, phone, address) values ('Laura Gomez', '+54 11 5555 0001', 'Av. Siempre Viva 742') returning id)
  insert into ids select 'c1', id from c;
with c as (insert into public.clients (name) values ('Mario Ruiz') returning id)
  insert into ids select 'c2', id from c;
with j as (
  insert into public.jobs (client_id, assigned_to, title, scheduled_start, scheduled_end)
  values (pg_temp.id('c1'), '00000000-0000-0000-0000-0000000000a2', 'Fix AC', now(), now() + interval '2 hours')
  returning id)
  insert into ids select 'j1', id from j;
with j as (
  insert into public.jobs (client_id, assigned_to, title, scheduled_start, scheduled_end)
  values (pg_temp.id('c1'), '00000000-0000-0000-0000-0000000000a3', 'Install split', now(), now() + interval '3 hours')
  returning id)
  insert into ids select 'j2', id from j;
with j as (
  insert into public.jobs (client_id, title, scheduled_start, scheduled_end)
  values (pg_temp.id('c2'), 'Maintenance', now() + interval '1 day', now() + interval '1 day 1 hour')
  returning id)
  insert into ids select 'j3', id from j;

select is((select company_id from public.clients where id = pg_temp.id('c1')), '10000000-0000-0000-0000-00000000000a'::uuid,
  'a new client belongs to the owner''s company');
select is((select status::text from public.jobs where id = pg_temp.id('j1')), 'scheduled', 'new jobs start as scheduled');
select matches((select tracking_token from public.jobs where id = pg_temp.id('j1')), '^[0-9a-f]{32}$', 'jobs get a tracking token');
select is((select count(*)::int from public.jobs), 3, 'the owner sees every job in their company');
select is((select count(*)::int from public.clients), 2, 'the owner sees every client in their company');

select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end, status) values (%L, 'x', now(), now() + interval '1 hour', 'done') $$, pg_temp.id('c1')),
  '42501', null::text, 'the status cannot be set when creating a job');
select throws_ok(
  $$ insert into public.clients (company_id, name) values ('10000000-0000-0000-0000-00000000000b', 'Planted') $$,
  '42501', null::text, 'the company of a new client cannot be chosen');
select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end) values (%L, 'x', now(), now() + interval '1 hour') $$, pg_temp.id('cb')),
  '23503', null::text, 'a job cannot use another company''s client');
select throws_ok(
  format($$ insert into public.jobs (client_id, assigned_to, title, scheduled_start, scheduled_end) values (%L, '00000000-0000-0000-0000-0000000000b2', 'x', now(), now() + interval '1 hour') $$, pg_temp.id('c1')),
  '23503', null::text, 'a job cannot be assigned to another company''s worker');
select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end) values (%L, 'x', now(), now() - interval '1 hour') $$, pg_temp.id('c1')),
  '23514', null::text, 'a job cannot end before it starts');
select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end) values (%L, '   ', now(), now() + interval '1 hour') $$, pg_temp.id('c1')),
  '23514', null::text, 'a job needs a title');
select throws_ok($$ update public.jobs set company_id = '10000000-0000-0000-0000-00000000000b' $$,
  '42501', null::text, 'a job cannot be moved to another company');

update public.jobs set title = 'Yearly maintenance' where id = pg_temp.id('j3');
select is((select title from public.jobs where id = pg_temp.id('j3')), 'Yearly maintenance', 'the owner can edit a job');
update public.clients set phone = '+54 11 5555 0002' where id = pg_temp.id('c2');
select is((select phone from public.clients where id = pg_temp.id('c2')), '+54 11 5555 0002', 'the owner can edit a client');

-- Owner B cannot touch company A -----------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select is((select count(*)::int from public.clients where id in (pg_temp.id('c1'), pg_temp.id('c2'))), 0,
  'owner B cannot see company A clients');
select is((select count(*)::int from public.jobs where company_id = '10000000-0000-0000-0000-00000000000a'), 0,
  'owner B cannot see company A jobs');
select throws_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('j1')),
  'P0001', 'job_not_found', 'owner B cannot change the status of company A jobs');
select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end) values (%L, 'x', now(), now() + interval '1 hour') $$, pg_temp.id('c1')),
  '23503', null::text, 'owner B cannot add jobs for company A clients');
update public.jobs set title = 'Hacked by B' where id = pg_temp.id('j1');
update public.clients set name = 'Hacked by B' where id = pg_temp.id('c1');
delete from public.jobs where id = pg_temp.id('j1');

-- Worker Walter sees only his own jobs -----------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select is((select array_agg(id) from public.jobs), array[pg_temp.id('j1')], 'a worker sees only the jobs assigned to them');
select is((select count(*)::int from public.jobs where id = pg_temp.id('j2')), 0, 'a worker cannot see a teammate''s job');
select is((select count(*)::int from public.jobs where id = pg_temp.id('j3')), 0, 'a worker cannot see unassigned jobs');
select is((select count(*)::int from public.jobs where id = pg_temp.id('jb')), 0, 'a worker cannot see another company''s jobs');
select is((select array_agg(id) from public.clients), array[pg_temp.id('c1')], 'a worker sees only the clients of their jobs');

select throws_ok($$ insert into public.clients (name) values ('Walter''s client') $$, '42501', null::text, 'workers cannot add clients');
select throws_ok(
  format($$ insert into public.jobs (client_id, title, scheduled_start, scheduled_end) values (%L, 'x', now(), now() + interval '1 hour') $$, pg_temp.id('c1')),
  '42501', null::text, 'workers cannot add jobs');
select throws_ok(format($$ update public.jobs set status = 'done' where id = %L $$, pg_temp.id('j1')),
  '42501', null::text, 'workers cannot write the status column directly');
update public.jobs set title = 'Edited by Walter', assigned_to = null where id = pg_temp.id('j1');
update public.clients set name = 'Edited by Walter' where id = pg_temp.id('c1');
delete from public.jobs where id = pg_temp.id('j1');
delete from public.clients where id = pg_temp.id('c1');

select lives_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('j1')), 'a worker can move their job forward');
select is((select status::text from public.jobs where id = pg_temp.id('j1')), 'on_the_way', 'the new status is saved');
select lives_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('j1')), 'setting the same status again does nothing');
select throws_ok(format($$ select public.set_job_status(%L, 'scheduled') $$, pg_temp.id('j1')),
  'P0001', 'status_invalid', 'the status cannot move backwards');
select throws_ok(format($$ select public.set_job_status(%L, 'cancelled') $$, pg_temp.id('j1')),
  'P0001', 'not_owner', 'workers cannot cancel jobs');
select throws_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('j2')),
  'P0001', 'job_not_found', 'workers cannot change a teammate''s job');
select throws_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('jb')),
  'P0001', 'job_not_found', 'workers cannot change another company''s job');
select lives_ok(format($$ select public.set_job_status(%L, 'done') $$, pg_temp.id('j1')), 'steps can be skipped going forward');
select throws_ok(format($$ select public.set_job_status(%L, 'in_progress') $$, pg_temp.id('j1')),
  'P0001', 'status_invalid', 'done is final');

-- What the failed writes above left behind -------------------------------------------------
reset role;
select is((select title from public.jobs where id = pg_temp.id('j1')), 'Fix AC', 'workers and other companies cannot edit job details');
select is((select assigned_to from public.jobs where id = pg_temp.id('j1')), '00000000-0000-0000-0000-0000000000a2'::uuid,
  'workers cannot unassign themselves');
select is((select name from public.clients where id = pg_temp.id('c1')), 'Laura Gomez', 'workers and other companies cannot edit clients');
select is((select count(*)::int from public.jobs where id = pg_temp.id('j1')), 1, 'workers and other companies cannot delete jobs');
select is((select count(*)::int from public.clients where id = pg_temp.id('c1')), 1, 'workers cannot delete clients');
select ok((select updated_at > created_at from public.jobs where id = pg_temp.id('j1')), 'changes update updated_at');
select throws_ok(format($$ update public.jobs set status = 'in_progress' where id = %L $$, pg_temp.id('j1')),
  'P0001', 'status_invalid', 'the database blocks backwards moves from any writer, not only the API');

-- Owner A cancels and reassigns ------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok(format($$ select public.set_job_status(%L, 'cancelled') $$, pg_temp.id('j2')), 'the owner can cancel a job');
select throws_ok(format($$ select public.set_job_status(%L, 'on_the_way') $$, pg_temp.id('j2')),
  'P0001', 'status_invalid', 'cancelled is final');
select throws_ok(format($$ select public.set_job_status(%L, 'cancelled') $$, pg_temp.id('j1')),
  'P0001', 'status_invalid', 'a done job cannot be cancelled');
update public.jobs set assigned_to = '00000000-0000-0000-0000-0000000000a2' where id = pg_temp.id('j3');
update public.jobs set assigned_to = '00000000-0000-0000-0000-0000000000a3' where id = pg_temp.id('j1');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select is((select array_agg(id) from public.jobs), array[pg_temp.id('j3')], 'reassigned jobs move to the new worker''s list');

-- Removing a worker unassigns their jobs
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
delete from public.members where user_id = '00000000-0000-0000-0000-0000000000a3';
select is((select count(*)::int from public.jobs where assigned_to is null and id in (pg_temp.id('j1'), pg_temp.id('j2'))), 2,
  'removing a worker unassigns their jobs');

-- Anonymous visitors get nothing -----------------------------------------------------------
set local role anon;
select throws_ok($$ select * from public.jobs $$, '42501', null::text, 'anonymous users cannot read jobs');
select throws_ok($$ select * from public.clients $$, '42501', null::text, 'anonymous users cannot read clients');
select throws_ok(format($$ select public.set_job_status(%L, 'done') $$, pg_temp.id('j3')),
  '42501', null::text, 'anonymous users cannot change a status');

select * from finish();
rollback;
