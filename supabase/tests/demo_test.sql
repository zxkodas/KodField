-- Tests for M7: the demo. Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(60);

-- Users. d1 and d2 are anonymous visitors starting demos, w1 and w2 are anonymous visitors who
-- switch to the worker view, x1 is another anonymous visitor with no demo. r1 owns a real company,
-- r2 has no company.
insert into auth.users (id, email, aud, role, is_anonymous) values
  ('00000000-0000-0000-0000-0000000000d1', null, 'authenticated', 'authenticated', true),
  ('00000000-0000-0000-0000-0000000000d2', null, 'authenticated', 'authenticated', true),
  ('00000000-0000-0000-0000-0000000000e1', null, 'authenticated', 'authenticated', true),
  ('00000000-0000-0000-0000-0000000000e2', null, 'authenticated', 'authenticated', true),
  ('00000000-0000-0000-0000-0000000000f1', null, 'authenticated', 'authenticated', true),
  ('00000000-0000-0000-0000-0000000000a1', 'real-owner@test.local', 'authenticated', 'authenticated', false),
  ('00000000-0000-0000-0000-0000000000a2', 'real-loner@test.local', 'authenticated', 'authenticated', false);

create function pg_temp.act_as(uid uuid, anon boolean) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims',
                    json_build_object('sub', uid, 'role', 'authenticated', 'is_anonymous', anon)::text, true);
$$;

-- Results kept between steps, filled in by the signed-in users.
create temp table real_invite (code text);
create temp table es_demo (company_id uuid);
create temp table en_demo (company_id uuid);
create temp table es_code (code text);
create temp table en_code (code text);
grant all on real_invite, es_demo, en_demo, es_code, en_code to authenticated;

-- Vault secrets, so a push or a cleanup call would be queued if nothing stopped it.
select vault.create_secret('https://example.test/push', 'push_url');
select vault.create_secret('s3cret', 'push_secret');

-- Real accounts are unaffected --------------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1', false);
select lives_ok($$select public.create_company('Real Co', 'Rita')$$, 'a real user can still create a company');
select throws_ok($$select public.start_demo('en')$$, 'demo_only', 'a real user cannot start a demo');
select throws_ok($$select public.demo_worker_code()$$, 'demo_only', 'a real company has no worker switch');
reset role;
select is((select demo_expires_at from public.companies where name = 'Real Co'), null, 'a real company is not a demo');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1', false);
insert into real_invite select public.create_invite();
reset role;

-- Anonymous users can only start a demo ------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000f1', true);
select throws_ok($$select public.create_company('Mine', 'Me')$$, 'demo_only', 'an anonymous user cannot create a company');
select throws_ok($$select public.join_company((select code from real_invite), 'Me')$$, 'demo_only',
  'an anonymous user cannot join a company, even with a valid code');
select throws_ok($$select public.demo_worker_code()$$, 'not_owner', 'someone with no company has no worker code');
reset role;

-- Starting a Spanish demo --------------------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d1', true);
insert into es_demo select public.start_demo('es');
reset role;

select is((select count(*)::int from public.companies where demo_expires_at is not null), 1, 'one demo company exists');
select ok((select demo_expires_at between now() + interval '6 days 23 hours' and now() + interval '7 days 1 hour'
           from public.companies where id = (select company_id from es_demo)), 'a demo lasts 7 days');
select is((select name from public.companies where id = (select company_id from es_demo)),
  'Frío Austral Climatización', 'the Spanish demo has the Spanish company name');
select is((select currency from public.companies where id = (select company_id from es_demo)), 'ARS',
  'the Spanish demo quotes in pesos');
select is((select role::text from public.members where user_id = '00000000-0000-0000-0000-0000000000d1'), 'owner',
  'the visitor is the owner');
select is((select count(*)::int from public.members where company_id = (select company_id from es_demo)), 4,
  'the demo has an owner and three workers');
select is((select count(*)::int from public.clients where company_id = (select company_id from es_demo)), 8, 'eight clients');
select is((select count(*)::int from public.clients
           where company_id = (select company_id from es_demo) and latitude is not null and longitude is not null), 8,
  'every client has a map pin');
select is((select count(*)::int from public.jobs where company_id = (select company_id from es_demo)), 14, 'fourteen jobs');
select results_eq(
  $$select status::text, count(*)::int from public.jobs
    where company_id = (select company_id from es_demo) group by status order by status::text$$,
  $$values ('cancelled', 1), ('done', 6), ('in_progress', 2), ('on_the_way', 1), ('scheduled', 4)$$,
  'the jobs have the right status counts');
select is((select count(*)::int from public.jobs
           where company_id = (select company_id from es_demo) and status in ('done', 'cancelled') and closed_at is null), 0,
  'finished jobs have a closing time');
select is((select count(*)::int from public.photos where company_id = (select company_id from es_demo)), 10, 'ten photos');
select is((select count(*)::int from public.signatures where company_id = (select company_id from es_demo)), 5, 'five signatures');
select is((select count(*)::int from public.checklist_items
           where company_id = (select company_id from es_demo) and not done
             and job_id in (select id from public.jobs where status = 'done')), 0,
  'every checklist on a finished job is ticked');
select results_eq(
  $$select number, status::text, (select count(*)::int from public.quote_items i where i.quote_id = q.id)
    from public.quotes q where company_id = (select company_id from es_demo) order by number$$,
  $$values (1, 'accepted', 6), (2, 'sent', 3)$$,
  'two quotes, Q-0001 accepted with 6 items and Q-0002 sent with 3');
select is((select next_quote_number from public.companies where id = (select company_id from es_demo)), 3,
  'the next quote number follows the seeded ones');
select ok((select total_cents = subtotal_cents + tax_cents and tax_cents > 0 and subtotal_cents > 0
           from public.quotes where company_id = (select company_id from es_demo) and number = 1), 'quote totals add up');
select is((select count(*)::int from public.jobs j
           join public.members m on m.user_id = j.assigned_to
           where j.company_id = (select company_id from es_demo) and m.display_name = 'Diego Ferreyra'), 6,
  'Diego has six jobs: two past ones and four today');

select is((select count(*)::int from net.http_request_queue), 0, 'seeding queued no pushes');
select is((select count(*)::int from auth.users u join private.demo_ghosts g on g.user_id = u.id
           where u.created_at is null or u.updated_at is null or u.raw_app_meta_data is null
              or u.confirmation_token is null or u.recovery_token is null
              or u.email_change_token_new is null or u.email_change is null), 0,
  'ghost users are complete rows the Auth API can read');

-- Starting twice, and the cap ----------------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d1', true);
select throws_ok($$select public.start_demo('es')$$, 'already_member', 'a visitor starts one demo only');
select throws_ok($$select public.create_invite()$$, 'demo_limit', 'a demo cannot make invites');
reset role;

-- A normal change outside seeding still queues a push, so the earlier silence was the seeding rule.
-- (The flag lasts for one transaction; this whole test is one, so it is switched off by hand.)
select set_config('kod.seeding', 'off', true);
update public.jobs set assigned_to = (select user_id from public.members where display_name = 'Martín Sosa' limit 1)
  where id = (select id from public.jobs where title = 'Instalación split 4500 fg');
select is((select count(*)::int from net.http_request_queue where url = 'https://example.test/push'), 0,
  'reassigning a job to a ghost queues no push, since ghosts have no phone');

-- A demo holds only so much, and the cleanup helpers are not for visitors.
select pg_temp.act_as('00000000-0000-0000-0000-0000000000d1', true);
select throws_ok($$insert into public.clients (name) select 'Extra ' || g from generate_series(1, 40) g$$,
  'demo_limit', 'a demo holds only so many clients');
select throws_ok($$select * from public.demo_abandoned_user_ids(10)$$, '42501', null::text,
  'visitors cannot call the cleanup helpers');
reset role;

-- Starting an English demo -------------------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d2', true);
insert into en_demo select public.start_demo('en');
reset role;
select is((select currency from public.companies where id = (select company_id from en_demo)), 'USD',
  'the English demo quotes in dollars');
select is((select name from public.companies where id = (select company_id from en_demo)),
  'Bluepeak Heating & Cooling', 'the English demo has the English company name');
select is((select count(*)::int from public.jobs where company_id = (select company_id from en_demo)), 14,
  'the English demo has fourteen jobs too');

-- Another company cannot see a demo ----------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d2', true);
select is((select count(distinct company_id)::int from public.jobs), 1, 'a demo owner sees only their own jobs');
select is((select count(*)::int from public.companies where id = (select company_id from es_demo)), 0,
  'one demo cannot see another demo company');
reset role;
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1', false);
select is((select count(*)::int from public.jobs where company_id = (select company_id from es_demo)), 0,
  'a real company cannot see demo jobs');
reset role;

-- Switching to the worker view ---------------------------------------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d1', true);
insert into es_code select public.demo_worker_code();
reset role;
select matches((select code from es_code), '^[A-HJ-NP-Z2-9]{8}$', 'the worker code looks like an invite code');

select set_config('kod.seeding', 'off', true);
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1', true);
select lives_ok($$select public.claim_demo_worker((select code from es_code))$$, 'a new session can claim the worker code');
reset role;
select is((select display_name from public.members where user_id = '00000000-0000-0000-0000-0000000000e1'), 'Diego Ferreyra',
  'the claimer takes Diego''s name');
select is((select role::text from public.members where user_id = '00000000-0000-0000-0000-0000000000e1'), 'worker',
  'the claimer is a worker');
select is((select count(*)::int from public.jobs where assigned_to = '00000000-0000-0000-0000-0000000000e1'), 6,
  'Diego''s jobs moved to the claimer');
select is((select count(*)::int from public.photos where created_by = '00000000-0000-0000-0000-0000000000e1'), 4,
  'Diego''s photos moved too');
select is((select count(*)::int from public.signatures where signed_by = '00000000-0000-0000-0000-0000000000e1'), 2,
  'and his signatures');
select is((select count(*)::int from private.demo_ghosts where company_id = (select company_id from es_demo)), 2,
  'the ghost is gone, two remain');
select is((select count(*)::int from net.http_request_queue where url = 'https://example.test/push'), 0,
  'claiming queued no pushes');
select set_config('kod.seeding', 'off', true);
update public.jobs set assigned_to = '00000000-0000-0000-0000-0000000000e1'
  where id = (select j.id from public.jobs j join public.members m on m.user_id = j.assigned_to
              where m.display_name = 'Camila Ruiz' limit 1);
select is((select count(*)::int from net.http_request_queue where url = 'https://example.test/push'), 1,
  'a job given to a real worker outside seeding queues a push');

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1', true);
select is((select count(*)::int from public.jobs), 7, 'the worker sees only their own jobs: Diego''s six and the one just given');
reset role;

-- Codes are single-use, expire, and need an anonymous session --------------------------------

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e2', true);
select throws_ok($$select public.claim_demo_worker((select code from es_code))$$, 'invite_invalid', 'a code works once');
reset role;
select pg_temp.act_as('00000000-0000-0000-0000-0000000000d1', true);
select throws_ok($$select public.demo_worker_code()$$, 'demo_worker_taken', 'the worker seat is taken once claimed');
reset role;

select pg_temp.act_as('00000000-0000-0000-0000-0000000000d2', true);
insert into en_code select public.demo_worker_code();
reset role;
update private.demo_claims set expires_at = now() - interval '1 minute';
select pg_temp.act_as('00000000-0000-0000-0000-0000000000e2', true);
select throws_ok($$select public.claim_demo_worker((select code from en_code))$$, 'invite_invalid', 'an expired code is refused');
select throws_ok($$select public.claim_demo_worker('NOTACODE')$$, 'invite_invalid', 'a made-up code is refused');
reset role;

select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2', false);
select throws_ok($$select public.claim_demo_worker('ABCDEFGH')$$, 'demo_only', 'a real account cannot claim a worker seat');
reset role;

select pg_temp.act_as('00000000-0000-0000-0000-0000000000e1', true);
select throws_ok($$select public.claim_demo_worker('ABCDEFGH')$$, 'already_member', 'a member cannot claim again');
reset role;

-- Shared demo files and cleanup --------------------------------------------------------------

select throws_ok(
  $$insert into public.photos (company_id, job_id, kind, storage_path)
    select company_id, id, 'before', 'demo/nested/x.jpg' from public.jobs limit 1$$,
  '23514', null, 'only flat demo/ photo paths are allowed');
select throws_ok(
  $$update public.companies set logo_path = 'demo/other.png' where id = (select company_id from es_demo)$$,
  '23514', null, 'only the shared demo logo path is allowed');
select ok(exists (select 1 from pg_policies where schemaname = 'storage' and tablename = 'objects'
                  and policyname = 'job photos: shared demo files are readable') or to_regclass('storage.objects') is null,
  'signed-in users may read the shared demo photos');

select is((select count(*)::int from cron.job where jobname = 'demo-cleanup'), 1, 'the cleanup is scheduled');
select vault.create_secret('https://example.test/cleanup', 'demo_cleanup_url');
select private.call_demo_cleanup();
select is((select count(*)::int from net.http_request_queue
           where url = 'https://example.test/cleanup' and headers ->> 'Authorization' = 'Bearer s3cret'), 1,
  'the cleanup call carries the secret');

select * from finish();
rollback;
