-- Tests for M6: closed_at, the public tracking read, new tracking links, push tokens and the push
-- trigger. Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(69);

-- Company A: owner Ana, workers Walter and Wanda. Company B: owner Bruno. Loner has no company.
insert into auth.users (id, email, aud, role) values
  ('00000000-0000-0000-0000-0000000000a1', 'ana@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a2', 'walter@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000a3', 'wanda@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000b1', 'bruno@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-0000000000c1', 'loner@test.local', 'authenticated', 'authenticated');

insert into public.companies (id, name) values
  ('10000000-0000-0000-0000-00000000000a', 'Clima Sur'),
  ('10000000-0000-0000-0000-00000000000b', 'Electricidad Norte');

update public.companies
  set phone = '+54 11 5555-0000', logo_path = '10000000-0000-0000-0000-00000000000a/logo-1.png'
  where id = '10000000-0000-0000-0000-00000000000a';

insert into public.members (user_id, company_id, role, display_name) values
  ('00000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'owner', 'Ana'),
  ('00000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', 'worker', 'Walter White'),
  ('00000000-0000-0000-0000-0000000000a3', '10000000-0000-0000-0000-00000000000a', 'worker', 'Wanda'),
  ('00000000-0000-0000-0000-0000000000b1', '10000000-0000-0000-0000-00000000000b', 'owner', 'Bruno');

insert into public.clients (id, company_id, name, phone, address) values
  ('20000000-0000-0000-0000-00000000000a', '10000000-0000-0000-0000-00000000000a', 'Laura Gomez', '555-CLIENT', 'Calle Falsa 123'),
  ('20000000-0000-0000-0000-00000000000b', '10000000-0000-0000-0000-00000000000b', 'Norte client', null, null);

-- j1: Walter's job (with a checklist and a signature), j2: Wanda's job, jc: unassigned, to be
-- cancelled, jb: company B's job. Created before the vault secrets exist, so nothing is queued.
insert into public.jobs (id, company_id, client_id, assigned_to, title, description, scheduled_start, scheduled_end) values
  ('30000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a2', 'Fix AC', 'secret description', now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000a2', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a3', 'Install split', null, now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000a3', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   null, 'Cancelled visit', null, now(), now() + interval '2 hours'),
  ('30000000-0000-0000-0000-0000000000b1', '10000000-0000-0000-0000-00000000000b', '20000000-0000-0000-0000-00000000000b',
   null, 'Norte job', null, now(), now() + interval '2 hours');

insert into public.checklist_items (company_id, job_id, text, done, position) values
  ('10000000-0000-0000-0000-00000000000a', '30000000-0000-0000-0000-0000000000a1', 'Check filter', true, 0),
  ('10000000-0000-0000-0000-00000000000a', '30000000-0000-0000-0000-0000000000a1', 'Clean unit', false, 1);

insert into public.signatures (job_id, company_id, signer_name, strokes, aspect) values
  ('30000000-0000-0000-0000-0000000000a1', '10000000-0000-0000-0000-00000000000a', 'Laura Gomez', 'M0 0L10 10', 1);

-- Tracking tokens by name, readable by every role. job_id values: j1 = ...a1, j2 = ...a2, jc = ...a3.
create temp table tokens as
  select 'j1'::text as name, tracking_token as token from public.jobs where id = '30000000-0000-0000-0000-0000000000a1'
  union all select 'j2', tracking_token from public.jobs where id = '30000000-0000-0000-0000-0000000000a2'
  union all select 'jc', tracking_token from public.jobs where id = '30000000-0000-0000-0000-0000000000a3';
grant select on tokens to anon, authenticated;

create function pg_temp.act_as(uid uuid) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- Sets who the triggers see as the actor, without changing role.
create function pg_temp.actor(uid uuid) returns void language sql as $$
  select set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- Makes a new link for a job and says whether the answer is the token now stored.
create function pg_temp.relink(j uuid) returns boolean language plpgsql as $$
declare t text;
begin
  t := public.new_tracking_link(j);
  return t = (select tracking_token from public.jobs where id = j);
end
$$;

-- The pushes sent to the Edge Function so far.
create function pg_temp.queued() returns table (id bigint, body jsonb) language sql as $$
  select q.id::bigint, convert_from(q.body, 'utf8')::jsonb
  from net.http_request_queue q
  where q.url = 'https://example.test/push'
$$;

-- Tracking read: before the job is done ----------------------------------------------------
set local role anon;
select is(public.track_job('not a token'), null::jsonb, 'a malformed token gives nothing');
select is(public.track_job(repeat('a', 32)), null::jsonb, 'an unknown token gives nothing');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'job' ->> 'title', 'Fix AC',
  'the right token gives the job''s title');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'job' ->> 'status', 'scheduled', 'and its status');
select is(public.track_job((select token from tokens where name = 'j1')) ->> 'technician', 'Walter',
  'the technician is a first name only');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'company' ->> 'name', 'Clima Sur', 'the business name');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'company' ->> 'phone', '+54 11 5555-0000', 'the business phone');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'company' ->> 'logo_path',
  '10000000-0000-0000-0000-00000000000a/logo-1.png', 'the logo path');
select ok(public.track_job((select token from tokens where name = 'j1'))::text not like '%tracking_token%', 'the token is not in the answer');
select ok(public.track_job((select token from tokens where name = 'j1'))::text not like '%"address"%', 'there is no address key');
select ok(public.track_job((select token from tokens where name = 'j1'))::text not like '%secret description%', 'the description is not in the answer');
select ok(public.track_job((select token from tokens where name = 'j1'))::text not like '%Calle Falsa%', 'the client''s address is not in the answer');
select ok(public.track_job((select token from tokens where name = 'j1'))::text not like '%555-CLIENT%', 'the client''s phone is not in the answer');
select is(jsonb_typeof(public.track_job((select token from tokens where name = 'j1')) -> 'checklist'), 'null',
  'no checklist until the job is done');
select is(jsonb_typeof(public.track_job((select token from tokens where name = 'j1')) -> 'signature'), 'null',
  'no signature until the job is done');

select throws_ok($$ select * from public.jobs $$, '42501', null::text, 'anonymous users cannot read jobs');
select throws_ok($$ select * from public.push_tokens $$, '42501', null::text, 'anonymous users cannot read push tokens');
select throws_ok($$ select public.new_tracking_link('30000000-0000-0000-0000-0000000000a1') $$,
  '42501', null::text, 'anonymous users cannot make tracking links');
select throws_ok($$ select public.save_push_token('anon-token-aaaaaaaaaaaaaaaaaaaaaaaa') $$,
  '42501', null::text, 'anonymous users cannot save push tokens');

-- closed_at --------------------------------------------------------------------------------
reset role;
select is((select closed_at from public.jobs where id = '30000000-0000-0000-0000-0000000000a1'), null::timestamptz,
  'an open job has no closed_at');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.set_job_status('30000000-0000-0000-0000-0000000000a1', 'done') $$,
  'a worker finishes their job (nothing is queued without vault secrets)');
reset role;
select is((select closed_at is not null from public.jobs where id = '30000000-0000-0000-0000-0000000000a1'), true,
  'done sets closed_at');
select is((select closed_at from public.jobs where id = '30000000-0000-0000-0000-0000000000a2'), null::timestamptz,
  'other open jobs keep no closed_at');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select lives_ok($$ select public.set_job_status('30000000-0000-0000-0000-0000000000a3', 'cancelled') $$, 'an owner cancels a job');
reset role;
select is((select closed_at is not null from public.jobs where id = '30000000-0000-0000-0000-0000000000a3'), true,
  'cancelled sets closed_at');

select is((select count(*)::int from net.http_request_queue), 0, 'without vault secrets nothing is queued');

-- Tracking read: after the job is done or cancelled ----------------------------------------
set local role anon;
select is(public.track_job((select token from tokens where name = 'j1')) -> 'job' ->> 'status', 'done', 'a done job shows done');
select is((public.track_job((select token from tokens where name = 'j1')) -> 'checklist' ->> 'done')::int, 1, 'checklist: items done');
select is((public.track_job((select token from tokens where name = 'j1')) -> 'checklist' ->> 'total')::int, 2, 'checklist: items in all');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'signature' ->> 'signer_name', 'Laura Gomez',
  'the signer''s name shows once done');
select is(public.track_job((select token from tokens where name = 'j1')) -> 'job' ->> 'closed_at' is not null, true,
  'the finish time shows once done');
select is(public.track_job((select token from tokens where name = 'jc')) -> 'job' ->> 'status', 'cancelled', 'a cancelled job shows cancelled');
select is(jsonb_typeof(public.track_job((select token from tokens where name = 'jc')) -> 'checklist'), 'null',
  'a cancelled job shows no checklist');

reset role;
update public.jobs set closed_at = now() - interval '29 days' where id = '30000000-0000-0000-0000-0000000000a1';
set local role anon;
select is(public.track_job((select token from tokens where name = 'j1')) -> 'job' ->> 'title', 'Fix AC',
  'the link still works 29 days after the job closed');
reset role;
update public.jobs set closed_at = now() - interval '31 days' where id = '30000000-0000-0000-0000-0000000000a1';
set local role anon;
select is(public.track_job((select token from tokens where name = 'j1')), null::jsonb,
  'the link stops working 31 days after the job closed');

-- New tracking links -----------------------------------------------------------------------
reset role;
insert into tokens values ('j2_old', (select tracking_token from public.jobs where id = '30000000-0000-0000-0000-0000000000a2'));

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select throws_ok($$ select public.new_tracking_link('30000000-0000-0000-0000-0000000000a2') $$,
  'P0001', 'not_owner', 'workers cannot make a new tracking link');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select throws_ok($$ select public.new_tracking_link('30000000-0000-0000-0000-0000000000a2') $$,
  'P0001', 'job_not_found', 'an owner cannot renew another company''s link');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select ok(pg_temp.relink('30000000-0000-0000-0000-0000000000a2'), 'an owner gets a new token, and it is the stored one');
reset role;
insert into tokens values ('j2_new', (select tracking_token from public.jobs where id = '30000000-0000-0000-0000-0000000000a2'));
select ok((select token ~ '^[0-9a-f]{32}$' from tokens where name = 'j2_new')
  and (select token from tokens where name = 'j2_new') <> (select token from tokens where name = 'j2_old'),
  'the new token is 32 hex characters and different');
set local role anon;
select is(public.track_job((select token from tokens where name = 'j2_old')), null::jsonb, 'the old link stops working');
select is(public.track_job((select token from tokens where name = 'j2_new')) -> 'job' ->> 'title', 'Install split', 'the new link works');

-- Logo bucket ------------------------------------------------------------------------------
reset role;
select is((select b.public from storage.buckets b where b.id = 'company-logos'), true, 'the logo bucket is public');

-- Push tokens ------------------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.save_push_token('token-shared-by-two-phones-0001') $$, 'a worker saves a push token');
reset role;
select is((select user_id from public.push_tokens where token = 'token-shared-by-two-phones-0001'),
  '00000000-0000-0000-0000-0000000000a2'::uuid, 'the token belongs to the user');
select is((select company_id from public.push_tokens where token = 'token-shared-by-two-phones-0001'),
  '10000000-0000-0000-0000-00000000000a'::uuid, 'and to their company');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a3');
select lives_ok($$ select public.save_push_token('token-shared-by-two-phones-0001') $$, 'the same token from another user');
reset role;
select is((select user_id from public.push_tokens where token = 'token-shared-by-two-phones-0001'),
  '00000000-0000-0000-0000-0000000000a3'::uuid, 'moves to that user');
select is((select count(*)::int from public.push_tokens where token = 'token-shared-by-two-phones-0001'), 1, 'and is still one row');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select lives_ok($$ select public.delete_push_token('token-shared-by-two-phones-0001') $$, 'deleting someone else''s token is accepted');
reset role;
select is((select count(*)::int from public.push_tokens where token = 'token-shared-by-two-phones-0001'), 1,
  'but removes nothing');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a3');
select lives_ok($$ select public.delete_push_token('token-shared-by-two-phones-0001') $$, 'the owner of a token deletes it');
reset role;
select is((select count(*)::int from public.push_tokens where token = 'token-shared-by-two-phones-0001'), 0, 'and it is gone');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select throws_like($$ select public.save_push_token('too short') $$, '%invalid_push_token%', 'a short token is refused');
select throws_ok($$ select * from public.push_tokens $$, '42501', null::text, 'signed-in users cannot read push tokens');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000c1');
select throws_ok($$ select public.save_push_token('token-of-a-loner-aaaaaaaaaaaaaaa') $$,
  'P0001', 'no_company', 'a user without a company cannot save a token');

reset role;
select set_config('request.jwt.claims', '', true);
select throws_ok($$ select public.save_push_token('token-without-session-aaaaaaaaaa') $$,
  'P0001', 'not_signed_in', 'saving needs a session');
select throws_ok($$ select public.delete_push_token('token-without-session-aaaaaaaaaa') $$,
  'P0001', 'not_signed_in', 'deleting needs a session');

-- Push trigger, with vault secrets ---------------------------------------------------------
select vault.create_secret('https://example.test/push', 'push_url');
select vault.create_secret('s3cret', 'push_secret');

-- jp: assigned to Walter by Ana.
select pg_temp.actor('00000000-0000-0000-0000-0000000000a1');
insert into public.jobs (id, company_id, client_id, assigned_to, title, scheduled_start, scheduled_end) values
  ('30000000-0000-0000-0000-0000000000d1', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   '00000000-0000-0000-0000-0000000000a2', 'Push job', now(), now() + interval '2 hours');
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'), 1,
  'assigning a new job queues one push');
select is((select q.body ->> 'event' from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'),
  'assigned', 'the event is assigned');
select is((select q.body ->> 'actor' from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'),
  '00000000-0000-0000-0000-0000000000a1', 'the actor is the person who made the change');
select is((select count(*)::int from net.http_request_queue
  where url = 'https://example.test/push' and headers ->> 'Authorization' = 'Bearer s3cret'), 1,
  'the request carries the secret');

update public.jobs set title = 'Push job renamed', assigned_to = assigned_to
  where id = '30000000-0000-0000-0000-0000000000d1';
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'), 1,
  'an edit that keeps the same worker queues nothing');

update public.jobs set assigned_to = '00000000-0000-0000-0000-0000000000a3'
  where id = '30000000-0000-0000-0000-0000000000d1';
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'), 2,
  'assigning to another worker queues another push');

update public.jobs set status = 'in_progress' where id = '30000000-0000-0000-0000-0000000000d1';
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'), 2,
  'a move to in progress queues nothing');

select pg_temp.actor('00000000-0000-0000-0000-0000000000a3');
update public.jobs set status = 'done' where id = '30000000-0000-0000-0000-0000000000d1';
select is((select array_agg(q.body ->> 'event' order by q.id) from pg_temp.queued() q
    where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1'),
  array['assigned', 'assigned', 'done'], 'finishing queues a done push');
select is((select q.body ->> 'actor' from pg_temp.queued() q
    where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d1' and q.body ->> 'event' = 'done'),
  '00000000-0000-0000-0000-0000000000a3', 'the done push names the worker who finished it');

-- jq: no worker at first, then Walter, then nobody again.
select pg_temp.actor('00000000-0000-0000-0000-0000000000a1');
insert into public.jobs (id, company_id, client_id, assigned_to, title, scheduled_start, scheduled_end) values
  ('30000000-0000-0000-0000-0000000000d2', '10000000-0000-0000-0000-00000000000a', '20000000-0000-0000-0000-00000000000a',
   null, 'Unassigned job', now(), now() + interval '2 hours');
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d2'), 0,
  'a job with no worker queues nothing');
update public.jobs set assigned_to = '00000000-0000-0000-0000-0000000000a2'
  where id = '30000000-0000-0000-0000-0000000000d2';
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d2'), 1,
  'assigning it queues a push');
update public.jobs set assigned_to = null where id = '30000000-0000-0000-0000-0000000000d2';
select is((select count(*)::int from pg_temp.queued() q where q.body ->> 'job_id' = '30000000-0000-0000-0000-0000000000d2'), 1,
  'taking the worker off queues nothing');

select * from finish();
rollback;
