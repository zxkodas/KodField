-- Security tests for M3 checklists. Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(25);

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

-- Owner B adds an item to their own job
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
with i as (insert into public.checklist_items (job_id, text) values ('30000000-0000-0000-0000-0000000000b1', 'Check breaker') returning id)
  insert into ids select 'ib', id from i;

-- Owner A builds checklists ----------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
with i as (insert into public.checklist_items (job_id, text, position) values ('30000000-0000-0000-0000-0000000000a1', 'Clean filters', 0) returning id)
  insert into ids select 'i1', id from i;
with i as (insert into public.checklist_items (job_id, text, position) values ('30000000-0000-0000-0000-0000000000a1', 'Check gas pressure', 1) returning id)
  insert into ids select 'i2', id from i;
with i as (insert into public.checklist_items (job_id, text) values ('30000000-0000-0000-0000-0000000000a2', 'Mount bracket') returning id)
  insert into ids select 'i3', id from i;

select is((select company_id from public.checklist_items where id = pg_temp.id('i1')), '10000000-0000-0000-0000-00000000000a'::uuid,
  'a new item belongs to the owner''s company');
select is((select done from public.checklist_items where id = pg_temp.id('i1')), false, 'new items start unticked');
select is((select count(*)::int from public.checklist_items), 3, 'the owner sees every checklist in their company');
select throws_ok(
  $$ insert into public.checklist_items (job_id, text) values ('30000000-0000-0000-0000-0000000000b1', 'Planted') $$,
  '23503', null::text, 'items cannot be added to another company''s job');
select throws_ok(
  $$ insert into public.checklist_items (job_id, text) values ('30000000-0000-0000-0000-0000000000a1', '  ') $$,
  '23514', null::text, 'items need text');
select throws_ok(
  $$ insert into public.checklist_items (company_id, job_id, text) values ('10000000-0000-0000-0000-00000000000b', '30000000-0000-0000-0000-0000000000a1', 'x') $$,
  '42501', null::text, 'the company of an item cannot be chosen');
update public.checklist_items set text = 'Clean both filters' where id = pg_temp.id('i1');
select is((select text from public.checklist_items where id = pg_temp.id('i1')), 'Clean both filters', 'the owner can edit an item');

-- Owner B cannot touch company A -----------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select is((select array_agg(id) from public.checklist_items), array[pg_temp.id('ib')], 'owner B sees only company B items');
select throws_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i1')),
  'P0001', 'item_not_found', 'owner B cannot tick company A items');
update public.checklist_items set text = 'Hacked by B' where id = pg_temp.id('i1');

-- Worker Walter ----------------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select is((select count(*)::int from public.checklist_items), 2, 'a worker sees only the items of their jobs');
select is((select count(*)::int from public.checklist_items where id = pg_temp.id('i3')), 0, 'a worker cannot see a teammate''s checklist');
select throws_ok(
  $$ insert into public.checklist_items (job_id, text) values ('30000000-0000-0000-0000-0000000000a1', 'Walter''s item') $$,
  '42501', null::text, 'workers cannot add items');
select throws_ok(format($$ update public.checklist_items set done = true where id = %L $$, pg_temp.id('i1')),
  '42501', null::text, 'workers cannot write done directly');
update public.checklist_items set text = 'Edited by Walter' where id = pg_temp.id('i2');
delete from public.checklist_items where id = pg_temp.id('i2');

select lives_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i1')), 'a worker can tick an item on their job');
select is((select done from public.checklist_items where id = pg_temp.id('i1')), true, 'the tick is saved');
select lives_ok(format($$ select public.set_checklist_item_done(%L, false) $$, pg_temp.id('i1')), 'a worker can untick an item');
select throws_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i3')),
  'P0001', 'item_not_found', 'a worker cannot tick a teammate''s items');

-- Closed jobs ------------------------------------------------------------------------------
reset role;
update public.jobs set status = 'done' where id = '30000000-0000-0000-0000-0000000000a1';
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select throws_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i1')),
  'P0001', 'job_closed', 'workers cannot tick items once the job is done');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i1')), 'owners can still fix a closed job''s checklist');

-- What the failed writes left behind -------------------------------------------------------
reset role;
select is((select text from public.checklist_items where id = pg_temp.id('i1')), 'Clean both filters', 'other companies cannot edit items');
select is((select text from public.checklist_items where id = pg_temp.id('i2')), 'Check gas pressure', 'workers cannot edit items');
select is((select count(*)::int from public.checklist_items where id = pg_temp.id('i2')), 1, 'workers cannot delete items');

-- Deleting a job deletes its checklist
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
delete from public.jobs where id = '30000000-0000-0000-0000-0000000000a2';
reset role;
select is((select count(*)::int from public.checklist_items where id = pg_temp.id('i3')), 0, 'deleting a job deletes its checklist');

-- Anonymous visitors get nothing -----------------------------------------------------------
set local role anon;
select throws_ok($$ select * from public.checklist_items $$, '42501', null::text, 'anonymous users cannot read checklists');
select throws_ok(format($$ select public.set_checklist_item_done(%L, true) $$, pg_temp.id('i1')),
  '42501', null::text, 'anonymous users cannot tick items');

select * from finish();
rollback;
