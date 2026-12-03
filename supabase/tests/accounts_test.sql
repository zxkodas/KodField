-- Security tests for M1 (companies, members, invites). Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(27);

-- Four users: owner A, worker A, owner B, and someone with no company.
insert into auth.users (id, email, aud, role) values
  ('00000000-0000-0000-0000-00000000000a', 'owner-a@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-00000000000b', 'worker-a@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-00000000000c', 'owner-b@test.local', 'authenticated', 'authenticated'),
  ('00000000-0000-0000-0000-00000000000d', 'loner@test.local', 'authenticated', 'authenticated');

-- Invite codes created during the test, by label.
create temp table codes (label text primary key, code text);
grant all on codes to authenticated;

create function pg_temp.act_as(uid uuid) returns void language sql as $$
  select set_config('role', 'authenticated', true),
         set_config('request.jwt.claims', json_build_object('sub', uid, 'role', 'authenticated')::text, true);
$$;

-- Owner A creates a company and an invite ------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-00000000000a');
select lives_ok($$ select public.create_company('Climatizacion Sur', 'Ana') $$, 'a signed-in user can create a company');
select is((select role::text from public.members where user_id = auth.uid()), 'owner', 'the creator becomes the owner');
select throws_ok($$ select public.create_company('Second', 'Ana') $$, 'P0001', 'already_member', 'a member cannot create a second company');
select throws_ok($$ select public.create_company('  ', 'Ana') $$, 'P0001', 'invalid_name', 'a blank company name is rejected');

insert into codes values ('a1', public.create_invite());
insert into codes values ('a2', public.create_invite());
select matches((select code from codes where label = 'a1'), '^[A-HJ-NP-Z2-9]{8}$', 'invite codes are 8 unambiguous characters');
select is((select count(*)::int from public.invites), 2, 'the owner sees their invites');

-- Owner B creates another company --------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-00000000000c');
select lives_ok($$ select public.create_company('Electricidad Norte', 'Bruno') $$, 'a second owner creates their own company');
insert into codes values ('b1', public.create_invite());

-- Worker A joins company A ---------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-00000000000b');
select is((select count(*)::int from public.companies), 0, 'before joining, a user sees no companies');
select throws_ok($$ select public.join_company('ZZZZZZZZ', 'Walter') $$, 'P0001', 'invite_invalid', 'an unknown code is rejected');
select lives_ok(
  format($$ select public.join_company(%L, 'Walter') $$, lower(substr((select code from codes where label = 'a1'), 1, 4)) || '-' || substr((select code from codes where label = 'a1'), 5)),
  'a code works lowercase and with a dash');
select is((select role::text from public.members where user_id = auth.uid()), 'worker', 'joining with an invite makes you a worker');
select is((select name from public.companies), 'Climatizacion Sur', 'the worker sees their own company');
select is((select count(*)::int from public.members), 2, 'the worker sees both members of their company');
select is((select count(*)::int from public.invites), 0, 'workers cannot see invites');
select throws_ok($$ select public.create_invite() $$, 'P0001', 'not_owner', 'workers cannot create invites');
select throws_ok(
  format($$ select public.join_company(%L, 'Walter') $$, (select code from codes where label = 'b1')),
  'P0001', 'already_member', 'a member cannot join a second company');

-- Workers cannot raise their own role or write rows directly
select throws_ok($$ update public.members set role = 'owner' where user_id = auth.uid() $$, '42501', null::text, 'a worker cannot change their role');
select throws_ok(
  $$ insert into public.members (user_id, company_id, role, display_name) values (auth.uid(), gen_random_uuid(), 'owner', 'x') $$,
  '42501', null::text, 'members cannot be inserted directly');
select throws_ok($$ insert into public.companies (name) values ('Fake') $$, '42501', null::text, 'companies cannot be inserted directly');
update public.members set display_name = 'Walter M.' where user_id = auth.uid();
update public.members set display_name = 'Hacked' where user_id = '00000000-0000-0000-0000-00000000000a';
select is((select display_name from public.members where user_id = auth.uid()), 'Walter M.', 'a member can rename themselves');
select is((select display_name from public.members where user_id = '00000000-0000-0000-0000-00000000000a'), 'Ana', 'a member cannot rename someone else');

-- A used code cannot be reused -----------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-00000000000d');
select throws_ok(
  format($$ select public.join_company(%L, 'Lucas') $$, (select code from codes where label = 'a1')),
  'P0001', 'invite_invalid', 'a used invite cannot be reused');

-- An expired code is rejected
reset role;
update public.invites set expires_at = now() - interval '1 minute' where code = (select code from codes where label = 'a2');
select pg_temp.act_as('00000000-0000-0000-0000-00000000000d');
select throws_ok(
  format($$ select public.join_company(%L, 'Lucas') $$, (select code from codes where label = 'a2')),
  'P0001', 'invite_invalid', 'an expired invite is rejected');

-- Companies are isolated from each other -------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-00000000000c');
select is((select array_agg(name) from public.companies), array['Electricidad Norte'], 'owner B sees only company B');
select is((select count(*)::int from public.members where display_name in ('Ana', 'Walter M.')), 0, 'owner B cannot see company A members');
delete from public.members where user_id = '00000000-0000-0000-0000-00000000000b';
reset role;
select is((select count(*)::int from public.members where user_id = '00000000-0000-0000-0000-00000000000b'), 1, 'owner B cannot remove company A workers');

-- Anonymous visitors get nothing ---------------------------------------------------------
set local role anon;
select throws_ok($$ select * from public.companies $$, '42501', null::text, 'anonymous users cannot read companies');

select * from finish();
rollback;
