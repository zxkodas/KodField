-- Security and arithmetic tests for M5 quotes, business details and the logo helper.
-- Run with `supabase test db`.
begin;
create extension if not exists pgtap with schema extensions;
select plan(51);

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

-- Quote ids: q1 and q2 in company A, qb in company B.
-- q1 = 40000000-...-a1, q2 = 40000000-...-a2, qb = 40000000-...-b1

-- Saving and numbering ---------------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select is(
  public.save_quote('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 0, '  ', current_date + 15,
    '[{"description": "Service visit", "quantity": 1, "unit_price_cents": 2500000},
      {"description": "Filter", "quantity": "2", "unit_price_cents": 350000}]'),
  1, 'the first quote of a company is number 1');
select is(
  public.save_quote('40000000-0000-0000-0000-0000000000a2', '30000000-0000-0000-0000-0000000000a2', 0, null, current_date + 15,
    '[{"description": "Split unit", "quantity": 1, "unit_price_cents": 100}]'),
  2, 'the next quote is number 2');
select is((select currency from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 'ARS',
  'a quote takes the company''s currency');
select is((select notes from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), null::text,
  'blank notes are saved as nothing');
select is((select total_cents from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 3200000::bigint,
  'the total adds up the lines');

-- Saving the same quote again keeps its number and replaces its items; rounding is half up.
select is(
  public.save_quote('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a1', 2100, ' Call first ', current_date + 30,
    '[{"description": " Gas refill ", "quantity": 1.5, "unit_price_cents": 333}]'),
  1, 'saving a quote again keeps its number');
select is((select count(*)::int from public.quote_items where quote_id = '40000000-0000-0000-0000-0000000000a1'), 1,
  'saving again replaces the items');
select is((select amount_cents from public.quote_items where quote_id = '40000000-0000-0000-0000-0000000000a1'), 500::bigint,
  '1.5 x 3.33 rounds to 5.00');
select is((select description from public.quote_items where quote_id = '40000000-0000-0000-0000-0000000000a1'), 'Gas refill',
  'item descriptions are trimmed');
select is((select subtotal_cents from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 500::bigint, 'the subtotal');
select is((select tax_cents from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 105::bigint, '21% of 5.00 is 1.05');
select is((select total_cents from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 605::bigint, 'the total includes tax');
select is((select notes from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 'Call first', 'notes are trimmed');
select is((select next_quote_number from public.companies where id = '10000000-0000-0000-0000-00000000000a'), 3,
  'saving again does not use up a number');

-- Positions follow the array order.
select is(
  (select array_agg(description order by position) from public.quote_items where quote_id = '40000000-0000-0000-0000-0000000000a1'),
  array['Gas refill'], 'items keep their order');

-- Bad input
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date, '[]') $$,
  'P0001', 'invalid_items', 'a quote needs at least one item');
select throws_ok(
  format($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date, %L) $$,
    (select jsonb_agg(jsonb_build_object('description', 'Item', 'quantity', 1, 'unit_price_cents', 1)) from generate_series(1, 51))),
  'P0001', 'invalid_items', 'a quote has at most 50 items');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date, '{"a": 1}') $$,
  'P0001', 'invalid_items', 'items must be a list');
select throws_like($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "   ", "quantity": 1, "unit_price_cents": 1}]') $$,
  '%invalid_item_description%', 'an item needs a description');
select throws_like($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "X", "quantity": 0, "unit_price_cents": 1}]') $$,
  '%invalid_quantity%', 'a quantity must be more than zero');
select throws_like($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "X", "quantity": 1.234, "unit_price_cents": 1}]') $$,
  '%invalid_quantity%', 'a quantity has at most 2 decimals');
select throws_like($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": -5}]') $$,
  '%invalid_unit_price%', 'a unit price cannot be negative');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a3', '30000000-0000-0000-0000-0000000000a1', 10001, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": 1}]') $$,
  'P0001', 'invalid_tax_rate', 'tax is at most 100%');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000a2', 0, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": 1}]') $$,
  'P0001', 'quote_not_found', 'a saved quote cannot move to another job');
select is((select next_quote_number from public.companies where id = '10000000-0000-0000-0000-00000000000a'), 3,
  'refused saves do not use up a number');

-- Workers and other companies --------------------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a9', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": 1}]') $$,
  'P0001', 'not_owner', 'workers cannot save quotes');
select is((select count(*)::int from public.quotes), 0, 'workers see no quotes');
select is((select count(*)::int from public.quote_items), 0, 'workers see no quote items');
select throws_ok($$ select public.set_quote_status('40000000-0000-0000-0000-0000000000a1', 'accepted') $$,
  'P0001', 'not_owner', 'workers cannot change a quote''s status');
delete from public.quotes;
select throws_ok($$ insert into public.quotes (company_id, job_id, number, currency, valid_until, subtotal_cents, tax_cents, total_cents)
    values ('10000000-0000-0000-0000-00000000000a', '30000000-0000-0000-0000-0000000000a1', 9, 'ARS', current_date, 0, 0, 0) $$,
  '42501', null::text, 'quotes cannot be written directly');
update public.companies set phone = '123' where id = '10000000-0000-0000-0000-00000000000a';

select pg_temp.act_as('00000000-0000-0000-0000-0000000000b1');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000b9', '30000000-0000-0000-0000-0000000000a1', 0, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": 1}]') $$,
  'P0001', 'job_not_found', 'an owner cannot quote another company''s job');
select throws_ok($$ select public.save_quote('40000000-0000-0000-0000-0000000000a1', '30000000-0000-0000-0000-0000000000b1', 0, null, current_date,
    '[{"description": "X", "quantity": 1, "unit_price_cents": 1}]') $$,
  'P0001', 'quote_not_found', 'an owner cannot overwrite another company''s quote');
select is(
  public.save_quote('40000000-0000-0000-0000-0000000000b1', '30000000-0000-0000-0000-0000000000b1', 0, null, current_date + 15,
    '[{"description": "Panel", "quantity": 1, "unit_price_cents": 100}]'),
  1, 'each company numbers its quotes from 1');
select is((select count(*)::int from public.quotes), 1, 'an owner sees only their company''s quotes');
select is((select count(*)::int from public.quote_items), 1, 'an owner sees only their company''s quote items');
select throws_ok($$ select public.set_quote_status('40000000-0000-0000-0000-0000000000a1', 'accepted') $$,
  'P0001', 'quote_not_found', 'an owner cannot change another company''s quote');

reset role;
select is((select count(*)::int from public.quotes where company_id = '10000000-0000-0000-0000-00000000000a'), 2,
  'workers delete nothing');
select is((select phone from public.companies where id = '10000000-0000-0000-0000-00000000000a'), null::text,
  'workers cannot change business details');

-- Owners: status, delete, business details -------------------------------------------------
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a1');
select public.set_quote_status('40000000-0000-0000-0000-0000000000a1', 'sent');
select is((select status::text from public.quotes where id = '40000000-0000-0000-0000-0000000000a1'), 'sent',
  'owners change a quote''s status');
delete from public.quotes where id = '40000000-0000-0000-0000-0000000000a2';
select is((select count(*)::int from public.quotes), 1, 'owners delete quotes');

select lives_ok($$ update public.companies set phone = '+54 11 5555-0000', email = 'info@climasur.test', address = 'Av. Siempre Viva 742',
    tax_id = '30-71234567-8', currency = 'USD', logo_path = '10000000-0000-0000-0000-00000000000a/logo-1.png'
    where id = '10000000-0000-0000-0000-00000000000a' $$,
  'owners edit their business details');
select throws_like($$ update public.companies set email = 'not an email' where id = '10000000-0000-0000-0000-00000000000a' $$,
  '%invalid_email%', 'the email must look like one');
select throws_like($$ update public.companies set logo_path = '10000000-0000-0000-0000-00000000000b/logo.png' where id = '10000000-0000-0000-0000-00000000000a' $$,
  '%invalid_logo_path%', 'the logo must be in the company''s own folder');
select throws_like($$ update public.companies set currency = 'GBP' where id = '10000000-0000-0000-0000-00000000000a' $$,
  '%invalid_currency%', 'only ARS, USD and EUR');
select throws_ok($$ update public.companies set next_quote_number = 1 where id = '10000000-0000-0000-0000-00000000000a' $$,
  '42501', null::text, 'quote numbers cannot be reset');

-- Logo files -------------------------------------------------------------------------------
select ok(private.is_my_company_file('10000000-0000-0000-0000-00000000000a/logo-1.png'), 'an owner''s own logo folder is theirs');
select ok(not private.is_my_company_file('10000000-0000-0000-0000-00000000000b/logo-1.png'), 'another company''s folder is not');
select ok(not private.is_my_company_file('10000000-0000-0000-0000-00000000000a/x/logo.png'), 'nested folders are not');
select ok(not private.is_my_company_file('logo.png'), 'a bare file name is not');
select pg_temp.act_as('00000000-0000-0000-0000-0000000000a2');
select ok(private.is_my_company_file('10000000-0000-0000-0000-00000000000a/logo-1.png'), 'workers can read their company''s logo');

-- Anonymous visitors get nothing -----------------------------------------------------------
set local role anon;
select throws_ok($$ select * from public.quotes $$, '42501', null::text, 'anonymous users cannot read quotes');

select * from finish();
rollback;
