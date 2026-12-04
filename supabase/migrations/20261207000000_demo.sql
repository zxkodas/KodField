-- M7: the demo.
--
-- Anyone can try the app without an account: the app signs in anonymously and calls start_demo,
-- which builds a made-up company just for that visitor and makes them its owner. A demo company
-- has demo_expires_at set, and the demo-cleanup Edge Function deletes it (and its users and files)
-- once that time passes.
--
-- Rules:
-- - Anonymous users can only start a demo: create_company and join_company refuse them (demo_only).
-- - Demo companies can't make invites (demo_limit), so strangers never join a demo.
-- - A visitor can switch to a worker's point of view. The demo has three "ghost" workers (auth users
--   nobody can sign in as). The owner asks for a short-lived code, a second anonymous session
--   claims it and takes over the ghost Diego's place: his jobs, photos and signature move to the
--   new session and the ghost is deleted.
-- - Seeding and claiming never send pushes: they set kod.seeding for their transaction and
--   private.queue_push() then returns early.
-- - The shared demo photos and logo live under demo/ in storage and are readable by every signed-in
--   user. Nothing in demo/ is ever written or deleted by users or by the cleanup.
-- - At most 1000 demo companies exist at once.
-- - Error keys: demo_only, demo_limit, demo_worker_taken (new), plus already_member, not_owner and
--   invite_invalid from before.

-- Schema and guards -------------------------------------------------------------------------

alter table public.companies add column demo_expires_at timestamptz;
create index companies_demo_expires_idx on public.companies (demo_expires_at) where demo_expires_at is not null;

create function private.is_anonymous() returns boolean
language sql stable set search_path = ''
as $$ select coalesce((auth.jwt() ->> 'is_anonymous')::boolean, false) $$;

revoke all on function private.is_anonymous() from public;

-- Anonymous users can only start a demo.
create or replace function public.create_company(company_name text, display_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  new_id uuid;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if private.is_anonymous() then raise exception 'demo_only'; end if;
  if char_length(btrim(coalesce(company_name, ''))) not between 1 and 80
     or char_length(btrim(coalesce(display_name, ''))) not between 1 and 60 then
    raise exception 'invalid_name';
  end if;
  if exists (select 1 from public.members where user_id = uid) then
    raise exception 'already_member';
  end if;

  insert into public.companies (name) values (btrim(company_name)) returning id into new_id;
  insert into public.members (user_id, company_id, role, display_name)
    values (uid, new_id, 'owner', btrim(display_name));
  return new_id;
end
$$;

create or replace function public.join_company(invite_code text, display_name text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  clean_code text := upper(regexp_replace(coalesce(invite_code, ''), '[^A-Za-z0-9]', '', 'g'));
  invite public.invites;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if private.is_anonymous() then raise exception 'demo_only'; end if;
  if char_length(btrim(coalesce(display_name, ''))) not between 1 and 60 then
    raise exception 'invalid_name';
  end if;
  if exists (select 1 from public.members where user_id = uid) then
    raise exception 'already_member';
  end if;

  select * into invite from public.invites where code = clean_code for update;
  if invite.code is null or invite.used_by is not null or invite.expires_at <= now() then
    raise exception 'invite_invalid';
  end if;

  insert into public.members (user_id, company_id, role, display_name)
    values (uid, invite.company_id, invite.role, btrim(display_name));
  update public.invites set used_by = uid, used_at = now() where code = invite.code;
  return invite.company_id;
end
$$;

-- Demos can't recruit.
create or replace function public.create_invite() returns text
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  company uuid;
  new_code text;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select company_id into company from public.members where user_id = uid and role = 'owner';
  if company is null then raise exception 'not_owner'; end if;
  if exists (select 1 from public.companies c where c.id = company and c.demo_expires_at is not null) then
    raise exception 'demo_limit';
  end if;

  for attempt in 1..5 loop
    new_code := private.new_invite_code();
    begin
      insert into public.invites (code, company_id, role, created_by)
        values (new_code, company, 'worker', uid);
      return new_code;
    exception when unique_violation then
      -- Same code already exists; try another one.
    end;
  end loop;
  raise exception 'could not create a unique invite code';
end
$$;

-- Seeding without pushes --------------------------------------------------------------------

create or replace function private.queue_push() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  push_event text;
  push_url text;
  push_secret text;
begin
  if current_setting('kod.seeding', true) = 'on' then return null; end if;

  if tg_op = 'INSERT' then
    if new.assigned_to is not null and new.status not in ('done', 'cancelled') then
      push_event := 'assigned';
    end if;
  elsif new.status is distinct from old.status and new.status = 'done' then
    push_event := 'done';
  elsif new.assigned_to is not null
        and new.assigned_to is distinct from old.assigned_to
        and new.status not in ('done', 'cancelled') then
    push_event := 'assigned';
  end if;
  if push_event is null then return null; end if;
  -- Demo ghosts have no phone, so reassigning jobs between them would only waste calls.
  if push_event = 'assigned' and exists (select 1 from private.demo_ghosts g where g.user_id = new.assigned_to) then
    return null;
  end if;

  -- A push must never block or undo the change, so any failure here (no vault, no pg_net...)
  -- just means nothing is sent.
  begin
    select s.decrypted_secret into push_url from vault.decrypted_secrets s where s.name = 'push_url';
    select s.decrypted_secret into push_secret from vault.decrypted_secrets s where s.name = 'push_secret';
    if push_url is null or push_secret is null then return null; end if;

    perform net.http_post(
      url := push_url,
      body := jsonb_build_object('job_id', new.id, 'event', push_event, 'actor', auth.uid()),
      headers := jsonb_build_object('Content-Type', 'application/json', 'Authorization', 'Bearer ' || push_secret)
    );
  exception when others then
    null;
  end;
  return null;
end
$$;

-- Shared demo files -------------------------------------------------------------------------

-- Demo photos and the demo logo are shared files under demo/, so every demo company points at the
-- same storage object. The paths are allowed only in this exact form, and a path is unique within
-- a company instead of across the whole table.
alter table public.photos drop constraint photo_path_invalid;
alter table public.photos add constraint photo_path_invalid check (
  storage_path ~ ('^' || company_id::text || '/' || job_id::text || '/[^/]+$')
  or storage_path ~ '^demo/[a-z0-9-]+\.jpg$'
);
alter table public.photos drop constraint photos_storage_path_key;
alter table public.photos add constraint photos_company_path_key unique (company_id, storage_path);

alter table public.companies drop constraint invalid_logo_path;
alter table public.companies add constraint invalid_logo_path check (
  logo_path ~ ('^' || id::text || '/[^/]+$') or logo_path = 'demo/logo.png'
);

do $$
begin
  if to_regclass('storage.objects') is null then return; end if;
  create policy "job photos: shared demo files are readable" on storage.objects
    for select to authenticated
    using (bucket_id = 'job-photos' and name ~ '^demo/[a-z0-9-]+\.jpg$');
  create policy "company logos: the shared demo logo is readable" on storage.objects
    for select to authenticated
    using (bucket_id = 'company-logos' and name = 'demo/logo.png');
end
$$;

-- Ghost workers and worker claims -----------------------------------------------------------

-- Auth users nobody can sign in as, kept so demo jobs can be assigned. switchable marks the one
-- a visitor can take over.
create table private.demo_ghosts (
  user_id uuid primary key references auth.users (id) on delete cascade,
  company_id uuid not null references public.companies (id) on delete cascade,
  switchable boolean not null default false
);
create index demo_ghosts_company_idx on private.demo_ghosts (company_id);

create table private.demo_claims (
  code text primary key,
  company_id uuid not null references public.companies (id) on delete cascade,
  ghost_user_id uuid not null references auth.users (id) on delete cascade,
  expires_at timestamptz not null
);

alter table private.demo_ghosts enable row level security;
alter table private.demo_claims enable row level security;
revoke all on private.demo_ghosts, private.demo_claims from public, anon, authenticated;

-- Seed helpers ------------------------------------------------------------------------------

create function private.pick(es boolean, spanish text, english text) returns text
language sql immutable set search_path = ''
as $$ select case when es then spanish else english end $$;

-- Inserts a job as scheduled, then moves it through the statuses up to final_status, because the
-- status trigger only allows forward steps.
create function private.demo_job(
  company uuid, client uuid, assignee uuid, job_title text, job_description text,
  starts timestamptz, ends timestamptz, final_status public.job_status
) returns uuid
language plpgsql set search_path = ''
as $$
declare
  new_id uuid;
begin
  insert into public.jobs (company_id, client_id, assigned_to, title, description, scheduled_start, scheduled_end)
    values (company, client, assignee, job_title, job_description, starts, ends)
    returning id into new_id;
  if final_status = 'cancelled' then
    update public.jobs set status = 'cancelled' where id = new_id;
  else
    if final_status >= 'on_the_way' then update public.jobs set status = 'on_the_way' where id = new_id; end if;
    if final_status >= 'in_progress' then update public.jobs set status = 'in_progress' where id = new_id; end if;
    if final_status >= 'done' then update public.jobs set status = 'done' where id = new_id; end if;
  end if;
  return new_id;
end
$$;

-- The first `ticked` steps are done.
create function private.demo_checklist(company uuid, job uuid, steps text[], ticked int) returns void
language sql set search_path = ''
as $$
  insert into public.checklist_items (company_id, job_id, text, done, position, done_changed_at)
    select company, job, s.step, s.ord <= ticked, (s.ord - 1)::int, case when s.ord <= ticked then now() end
    from unnest(steps) with ordinality as s(step, ord)
$$;

-- items: a JSON array of [description, quantity, unit price in cents].
create function private.demo_quote(
  company uuid, job uuid, quote_status public.quote_status, tax_bp int, quote_notes text, items jsonb
) returns void
language plpgsql set search_path = ''
as $$
declare
  quote_id uuid := gen_random_uuid();
  quote_number int;
  subtotal bigint;
  tax bigint;
begin
  update public.companies c set next_quote_number = c.next_quote_number + 1
    where c.id = company returning c.next_quote_number - 1 into quote_number;
  insert into public.quotes (id, company_id, job_id, number, status, currency, tax_rate_bp, notes, valid_until,
                             subtotal_cents, tax_cents, total_cents)
    select quote_id, c.id, job, quote_number, quote_status, c.currency, tax_bp, quote_notes, current_date + 15, 0, 0, 0
    from public.companies c where c.id = company;
  insert into public.quote_items (quote_id, company_id, position, description, quantity, unit_price_cents, amount_cents)
    select quote_id, company, (e.ord - 1)::int, e.value ->> 0, (e.value ->> 1)::numeric(6, 2),
           (e.value ->> 2)::bigint, round((e.value ->> 1)::numeric(6, 2) * (e.value ->> 2)::bigint)::bigint
    from jsonb_array_elements(items) with ordinality as e(value, ord);
  select coalesce(sum(i.amount_cents), 0) into subtotal from public.quote_items i where i.quote_id = demo_quote.quote_id;
  tax := round(subtotal::numeric * tax_bp / 10000)::bigint;
  update public.quotes q set subtotal_cents = subtotal, tax_cents = tax, total_cents = subtotal + tax where q.id = quote_id;
end
$$;

revoke all on function private.pick(boolean, text, text) from public;
revoke all on function private.demo_job(uuid, uuid, uuid, text, text, timestamptz, timestamptz, public.job_status) from public;
revoke all on function private.demo_checklist(uuid, uuid, text[], int) from public;
revoke all on function private.demo_quote(uuid, uuid, public.quote_status, int, text, jsonb) from public;

-- The demo dataset --------------------------------------------------------------------------

-- Fills a new demo company: its details, 3 ghost workers, 8 clients and 14 jobs around today (in
-- Buenos Aires time). Spanish gets pesos, anything else dollars. Called only by start_demo.
create function private.seed_demo(company uuid, owner_uid uuid, lang text) returns void
language plpgsql set search_path = ''
as $$
declare
  es boolean := lang = 'es';
  fx int := case when es then 1000 else 1 end; -- the same price list in pesos or dollars
  tz constant text := 'America/Argentina/Buenos_Aires';
  today0 timestamptz := date_trunc('day', now() at time zone tz) at time zone tz;
  diego uuid := gen_random_uuid();
  martin uuid := gen_random_uuid();
  camila uuid := gen_random_uuid();
  c uuid[] := array[]::uuid[];
  cid uuid;
  j uuid;
  ck_install text[] := case when es
    then array['Verificar ubicación y medidas', 'Montar soporte y unidad interior', 'Conectar cañerías y hacer vacío', 'Prueba de funcionamiento']
    else array['Check location and measurements', 'Mount bracket and indoor unit', 'Connect line set and evacuate', 'Run a function test'] end;
  ck_service text[] := case when es
    then array['Limpiar filtros', 'Limpiar serpentina', 'Verificar presión de gas', 'Probar drenaje']
    else array['Clean filters', 'Clean coil', 'Check gas pressure', 'Test drain'] end;
  ck_gas text[] := case when es
    then array['Medir presión inicial', 'Detectar y sellar fugas', 'Cargar gas R410A', 'Medir presión final']
    else array['Measure starting pressure', 'Find and seal leaks', 'Charge R410A gas', 'Measure final pressure'] end;
  ck_leak text[] := case when es
    then array['Revisar bandeja y drenaje', 'Destapar desagüe', 'Verificar pendiente', 'Probar con agua']
    else array['Check pan and drain', 'Clear the drain line', 'Check the slope', 'Test with water'] end;
  ck_repair text[] := case when es
    then array['Cortar la energía', 'Reemplazar capacitor', 'Medir consumo', 'Probar arranque']
    else array['Cut the power', 'Replace the capacitor', 'Measure current draw', 'Test start-up'] end;
  -- Real signatures captured on a phone, as stroke data.
  sig1 constant text := 'M196 651L208 666L226 689L237 704L271 747L286 766L297 780L307 793L316 805L327 818L336 831L346 843L356 856L365 868L375 880L385 893L395 905L404 918L414 930L424 942L433 955L443 967L453 980M458 987L469 975L481 962L493 950L504 937L516 925L528 912L539 900L551 887L563 875L574 863L586 850L597 838L609 825L621 813L632 801L644 788L656 776L668 763L679 751L691 738L702 726L714 713L726 701L738 688L749 676L761 663L773 651';
  sig2 constant text := 'M102 567L127 478L152 408L177 369L202 371L227 413L253 485L278 574L303 661L328 730L353 765L378 760L404 715L429 639L454 550L479 463L504 398L529 366L555 376L580 423L605 500L630 591L655 676L680 738L705 767L731 753L756 703L781 624L806 534M248 785L263 784L277 783L291 782L305 781L319 781L333 780L347 779L361 778L375 777L389 776L403 775L417 774L431 773L445 772L459 771L473 770L487 769L501 768L515 767L529 767L543 766L557 765L571 764L585 763L599 762L613 761L627 760L641 759L655 758L669 757L683 756L697 755L711 754L725 753L739 752L753 752';
  sig3 constant text := 'M144 567L155 552L172 530L193 503L207 486L216 474L226 462L236 449L246 436L255 424L265 412L275 399L285 387L294 374L304 362L314 349L323 337L333 324L343 312L353 299L362 287L372 275L382 262L392 250L401 237M406 232L414 247L421 263L432 283L453 327L468 356L476 372L484 388L491 403L499 419L507 434L515 450L523 465L530 481L538 497L546 512L554 528L561 543L569 559L577 574L585 590L593 606L600 621L608 637L616 652';
  rec record;
begin
  update public.companies set
    currency = case when es then 'ARS' else 'USD' end,
    phone = '+54 11 5550-0142',
    email = case when es then 'hola@frioaustral.example' else 'hello@bluepeak.example' end,
    address = case when es then 'Av. Triunvirato 4210, Villa Urquiza, CABA' else '4210 Triunvirato Ave, Villa Urquiza, Buenos Aires' end,
    tax_id = '30-71234567-8',
    logo_path = 'demo/logo.png'
    where id = company;

  -- Ghost workers: auth users that can't sign in, so jobs can be assigned to them.
  -- Filled like a real row: the Auth API fails on users with empty token columns or no timestamps.
  insert into auth.users (instance_id, id, aud, role, is_anonymous, created_at, updated_at,
                          raw_app_meta_data, raw_user_meta_data,
                          confirmation_token, recovery_token, email_change_token_new, email_change)
    select '00000000-0000-0000-0000-000000000000', g, 'authenticated', 'authenticated', true, now(), now(),
           '{"provider":"demo","providers":[]}', '{}', '', '', '', ''
    from unnest(array[diego, martin, camila]) as g;
  insert into public.members (user_id, company_id, role, display_name) values
    (diego, company, 'worker', 'Diego Ferreyra'),
    (martin, company, 'worker', 'Martín Sosa'),
    (camila, company, 'worker', 'Camila Ruiz');
  insert into private.demo_ghosts (user_id, company_id, switchable) values
    (diego, company, true), (martin, company, false), (camila, company, false);

  -- Clients: homes and small shops in Palermo, Belgrano, Caballito and Núñez, all on the map.
  for rec in
    select * from (values
      (1, 'Marcela Benítez', '+54 11 5550-1101', 'Av. Santa Fe 3421, Palermo', -34.5875, -58.4100),
      (2, 'Panadería La Espiga', '+54 11 5550-1102', 'Av. Cabildo 2150, Belgrano', -34.5617, -58.4565),
      (3, 'Familia Domínguez', '+54 11 5550-1103', 'Thames 1840, Palermo', -34.5898, -58.4280),
      (4, 'Estudio Contable Vera', '+54 11 5550-1104', 'Av. Rivadavia 5120, Caballito', -34.6185, -58.4350),
      (5, 'Gimnasio Fuerza Norte', '+54 11 5550-1105', 'Av. del Libertador 7800, Núñez', -34.5446, -58.4560),
      (6, 'Julián Paz', '+54 11 5550-1106', 'Av. Pedro Goyena 640, Caballito', -34.6198, -58.4392),
      (7, 'Café del Parque', '+54 11 5550-1107', 'Juramento 1900, Belgrano', -34.5600, -58.4500),
      (8, 'Lucía Ferraro', '+54 11 5550-1108', 'Av. Congreso 3600, Núñez', -34.5560, -58.4640)
    ) as v(n, client_name, client_phone, client_address, lat, lng) order by n
  loop
    insert into public.clients (company_id, name, phone, address, latitude, longitude)
      values (company, rec.client_name, rec.client_phone, rec.client_address, rec.lat, rec.lng)
      returning id into cid;
    c := c || cid;
  end loop;

  -- Past jobs, done, each with a ticked checklist, before and after photos and a signature.
  j := private.demo_job(company, c[1], martin,
    private.pick(es, 'Instalación split 3000 fg', 'Install 3000 fg split AC'),
    private.pick(es, 'Dormitorio principal, 2.º piso. Llevar escalera de 4 pasos.', 'Main bedroom, 2nd floor. Bring the 4-step ladder.'),
    today0 - interval '10 days' + interval '9 hours', today0 - interval '10 days' + interval '12 hours', 'done');
  perform private.demo_checklist(company, j, ck_install, 4);
  insert into public.photos (company_id, job_id, kind, storage_path, created_by) values
    (company, j, 'before', 'demo/before-1.jpg', martin), (company, j, 'after', 'demo/after-1.jpg', martin);
  insert into public.signatures (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (j, company, 'Marcela Benítez', sig1, 1.60067, today0 - interval '10 days' + interval '11 hours 40 minutes', martin);
  perform private.demo_quote(company, j, 'accepted', case when es then 2100 else 0 end,
    private.pick(es, 'Los precios incluyen mano de obra.', 'Prices include labour.'),
    jsonb_build_array(
      jsonb_build_array(private.pick(es, 'Split inverter 3000 fg', '3000 fg inverter split unit'), 1, 52000 * fx),
      jsonb_build_array(private.pick(es, 'Instalación estándar hasta 3 m', 'Standard installation up to 10 ft'), 1, 9500 * fx),
      jsonb_build_array(private.pick(es, 'Caño de cobre adicional (por metro)', 'Extra copper line set (per meter)'), 2, 1800 * fx),
      jsonb_build_array(private.pick(es, 'Soporte de unidad exterior', 'Outdoor unit bracket'), 1, 2800 * fx),
      jsonb_build_array(private.pick(es, 'Cable de interconexión', 'Interconnection cable'), 1, 1500 * fx),
      jsonb_build_array(private.pick(es, 'Carga de gas y puesta en marcha', 'Gas charge and commissioning'), 1, 4000 * fx)));

  j := private.demo_job(company, c[2], diego,
    private.pick(es, 'Service anual + limpieza de filtros', 'Annual service + filter cleaning'), null,
    today0 - interval '7 days' + interval '10 hours', today0 - interval '7 days' + interval '11 hours 30 minutes', 'done');
  perform private.demo_checklist(company, j, ck_service, 4);
  insert into public.photos (company_id, job_id, kind, storage_path, created_by) values
    (company, j, 'before', 'demo/before-2.jpg', diego), (company, j, 'after', 'demo/after-2.jpg', diego);
  insert into public.signatures (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (j, company, 'Rosa Giménez', sig2, 1.60067, today0 - interval '7 days' + interval '11 hours 20 minutes', diego);
  perform private.demo_quote(company, j, 'sent', case when es then 2100 else 0 end, null,
    jsonb_build_array(
      jsonb_build_array(private.pick(es, 'Service anual', 'Annual service'), 1, 8000 * fx),
      jsonb_build_array(private.pick(es, 'Limpieza de filtros y serpentina', 'Filter and coil cleaning'), 1, 4500 * fx),
      jsonb_build_array(private.pick(es, 'Revisión de presión de gas', 'Gas pressure check'), 1, 2500 * fx)));

  j := private.demo_job(company, c[3], camila,
    private.pick(es, 'Carga de gas R410A', 'R410A gas recharge'), null,
    today0 - interval '5 days' + interval '15 hours', today0 - interval '5 days' + interval '16 hours 30 minutes', 'done');
  perform private.demo_checklist(company, j, ck_gas, 4);
  insert into public.photos (company_id, job_id, kind, storage_path, created_by) values
    (company, j, 'before', 'demo/before-3.jpg', camila), (company, j, 'after', 'demo/after-3.jpg', camila);
  insert into public.signatures (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (j, company, 'Héctor Domínguez', sig3, 1.60067, today0 - interval '5 days' + interval '16 hours 15 minutes', camila);

  j := private.demo_job(company, c[4], diego,
    private.pick(es, 'Revisión pérdida de agua en unidad interior', 'Indoor unit water leak check'),
    private.pick(es, 'Gotea sobre el escritorio de recepción.', 'Dripping onto the reception desk.'),
    today0 - interval '3 days' + interval '11 hours', today0 - interval '3 days' + interval '12 hours 30 minutes', 'done');
  perform private.demo_checklist(company, j, ck_leak, 4);
  insert into public.photos (company_id, job_id, kind, storage_path, created_by) values
    (company, j, 'before', 'demo/before-4.jpg', diego), (company, j, 'after', 'demo/after-4.jpg', diego);
  insert into public.signatures (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (j, company, 'Pablo Vera', sig1, 1.60067, today0 - interval '3 days' + interval '12 hours 20 minutes', diego);

  j := private.demo_job(company, c[5], martin,
    private.pick(es, 'Reemplazo de capacitor del compresor', 'Compressor capacitor replacement'), null,
    today0 - interval '1 day' + interval '9 hours 30 minutes', today0 - interval '1 day' + interval '11 hours', 'done');
  perform private.demo_checklist(company, j, ck_repair, 4);
  insert into public.photos (company_id, job_id, kind, storage_path, created_by) values
    (company, j, 'before', 'demo/before-5.jpg', martin), (company, j, 'after', 'demo/after-5.jpg', martin);
  insert into public.signatures (job_id, company_id, signer_name, strokes, aspect, signed_at, signed_by)
    values (j, company, 'Gustavo Ríos', sig2, 1.60067, today0 - interval '1 day' + interval '10 hours 50 minutes', martin);

  -- Today, Diego: one done this morning, one in progress, one on the way, one this afternoon.
  j := private.demo_job(company, c[6], diego,
    private.pick(es, 'Mantenimiento de split en oficina', 'Office split maintenance'), null,
    today0 + interval '8 hours', today0 + interval '9 hours 30 minutes', 'done');
  perform private.demo_checklist(company, j, ck_service, 4);

  j := private.demo_job(company, c[7], diego,
    private.pick(es, 'Instalación split inverter 2250 fg', 'Install 2250 fg inverter split'),
    private.pick(es, 'Local con cielorraso bajo: confirmar altura antes de montar.', 'Shop with a low ceiling: confirm the height before mounting.'),
    today0 + interval '10 hours 30 minutes', today0 + interval '13 hours', 'in_progress');
  perform private.demo_checklist(company, j, ck_install, 2);

  j := private.demo_job(company, c[8], diego,
    private.pick(es, 'Diagnóstico: el equipo no enfría', 'Diagnosis: unit not cooling'),
    private.pick(es, 'Dice que sopla aire pero no enfría desde el fin de semana.', 'Says it blows air but has not cooled since the weekend.'),
    today0 + interval '14 hours', today0 + interval '15 hours 30 minutes', 'on_the_way');
  perform private.demo_checklist(company, j, ck_gas, 0);

  j := private.demo_job(company, c[2], diego,
    private.pick(es, 'Relevamiento y presupuesto para 3 equipos', 'Survey and quote for 3 units'), null,
    today0 + interval '16 hours 30 minutes', today0 + interval '17 hours 30 minutes', 'scheduled');

  -- Today, Martín and Camila.
  j := private.demo_job(company, c[3], martin,
    private.pick(es, 'Limpieza de unidad exterior', 'Outdoor unit coil cleaning'), null,
    today0 + interval '11 hours', today0 + interval '12 hours 30 minutes', 'scheduled');
  perform private.demo_checklist(company, j, ck_service, 0);

  j := private.demo_job(company, c[4], camila,
    private.pick(es, 'Instalación de cañerías y soporte', 'Line set and bracket installation'), null,
    today0 + interval '9 hours', today0 + interval '12 hours', 'in_progress');
  perform private.demo_checklist(company, j, ck_install, 3);

  -- Later: one unassigned, one for Camila.
  j := private.demo_job(company, c[5], null,
    private.pick(es, 'Revisión de ruido en split', 'Noisy split inspection'), null,
    today0 + interval '1 day 10 hours', today0 + interval '1 day 11 hours 30 minutes', 'scheduled');

  j := private.demo_job(company, c[6], camila,
    private.pick(es, 'Instalación split 4500 fg', 'Install 4500 fg split AC'), null,
    today0 + interval '2 days 9 hours', today0 + interval '2 days 13 hours', 'scheduled');
  perform private.demo_checklist(company, j, ck_install, 0);

  -- One the client cancelled.
  j := private.demo_job(company, c[7], null,
    private.pick(es, 'Visita cancelada por el cliente', 'Visit cancelled by the client'), null,
    today0 - interval '2 days' + interval '14 hours', today0 - interval '2 days' + interval '15 hours', 'cancelled');

  -- Finished jobs closed when they ended, not when the demo was made.
  update public.jobs set closed_at = least(scheduled_end, now())
    where company_id = company and status in ('done', 'cancelled');
end
$$;

revoke all on function private.seed_demo(uuid, uuid, text) from public;

-- Starting a demo --------------------------------------------------------------------------

-- Builds a demo company for the signed-in anonymous visitor, who becomes its owner. lang is 'es' or
-- anything else (English). Returns the company id.
create function public.start_demo(lang text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  es boolean := lang = 'es';
  new_id uuid;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not private.is_anonymous() then raise exception 'demo_only'; end if;
  if exists (select 1 from public.members where user_id = uid) then raise exception 'already_member'; end if;
  -- One at a time, so two visitors can't both pass the count. Expired demos waiting for the daily
  -- cleanup don't hold a place.
  perform pg_advisory_xact_lock(hashtext('start_demo'));
  if (select count(*) from public.companies where demo_expires_at > now()) >= 1000 then
    raise exception 'demo_limit';
  end if;

  perform set_config('kod.seeding', 'on', true);
  insert into public.companies (name, demo_expires_at)
    values (private.pick(es, 'Frío Austral Climatización', 'Bluepeak Heating & Cooling'), now() + interval '7 days')
    returning id into new_id;
  insert into public.members (user_id, company_id, role, display_name)
    values (uid, new_id, 'owner', private.pick(es, 'Laura (dueña)', 'Laura (owner)'));
  perform private.seed_demo(new_id, uid, lang);
  return new_id;
end
$$;

-- Switching to a worker's point of view -----------------------------------------------------

-- The owner of a demo gets a code, good for 15 minutes, for the ghost worker Diego.
create function public.demo_worker_code() returns text
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  ghost uuid;
  new_code text;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select * into me from public.members m where m.user_id = uid;
  if me.role is distinct from 'owner' then raise exception 'not_owner'; end if;
  if not exists (select 1 from public.companies c where c.id = me.company_id and c.demo_expires_at is not null) then
    raise exception 'demo_only';
  end if;
  select g.user_id into ghost from private.demo_ghosts g where g.company_id = me.company_id and g.switchable;
  if ghost is null then raise exception 'demo_worker_taken'; end if;
  perform 1 from private.demo_ghosts g where g.user_id = ghost for update;

  delete from private.demo_claims where ghost_user_id = ghost;
  new_code := private.new_invite_code();
  insert into private.demo_claims (code, company_id, ghost_user_id, expires_at)
    values (new_code, me.company_id, ghost, now() + interval '15 minutes');
  return new_code;
end
$$;

-- A new anonymous session takes Diego's place with a valid code. His jobs, photos and signature
-- move to the caller, and the ghost goes away. The code works once.
create function public.claim_demo_worker(code text) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  clean_code text := upper(regexp_replace(coalesce(code, ''), '[^A-Za-z0-9]', '', 'g'));
  claim private.demo_claims;
  ghost_name text;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if not private.is_anonymous() then raise exception 'demo_only'; end if;
  if exists (select 1 from public.members where user_id = uid) then raise exception 'already_member'; end if;

  select * into claim from private.demo_claims c where c.code = clean_code for update;
  if claim.code is null or claim.expires_at <= now() then raise exception 'invite_invalid'; end if;
  delete from private.demo_claims c where c.code = claim.code;
  perform 1 from private.demo_ghosts g where g.user_id = claim.ghost_user_id for update;
  select m.display_name into ghost_name
    from public.members m
    join private.demo_ghosts g on g.user_id = m.user_id and g.switchable
    join public.companies co on co.id = m.company_id and co.demo_expires_at > now()
    where m.user_id = claim.ghost_user_id and m.company_id = claim.company_id;
  if ghost_name is null then raise exception 'invite_invalid'; end if;

  perform set_config('kod.seeding', 'on', true);
  insert into public.members (user_id, company_id, role, display_name)
    values (uid, claim.company_id, 'worker', ghost_name);
  update public.jobs j set assigned_to = uid where j.company_id = claim.company_id and j.assigned_to = claim.ghost_user_id;
  update public.photos p set created_by = uid where p.company_id = claim.company_id and p.created_by = claim.ghost_user_id;
  update public.signatures s set signed_by = uid where s.company_id = claim.company_id and s.signed_by = claim.ghost_user_id;
  delete from public.members m where m.user_id = claim.ghost_user_id;
  delete from auth.users u where u.id = claim.ghost_user_id;
  return claim.company_id;
end
$$;

revoke all on function public.start_demo(text) from public, anon;
revoke all on function public.demo_worker_code() from public, anon;
revoke all on function public.claim_demo_worker(text) from public, anon;
grant execute on function public.start_demo(text) to authenticated;
grant execute on function public.demo_worker_code() to authenticated;
grant execute on function public.claim_demo_worker(text) to authenticated;

-- Cleanup -----------------------------------------------------------------------------------

-- The demo-cleanup Edge Function runs as service_role. It lists the expired demos, removes their
-- jobs (clients can't go while jobs point at them) and then the companies. Deleting the users and
-- the files is done through the Auth and Storage APIs.
grant select, delete on public.companies, public.jobs to service_role;

create extension if not exists pg_cron with schema pg_catalog;

-- Asks the Edge Function to clean up. The URL and the shared secret live in the vault (demo_cleanup_url
-- and push_secret); without them nothing happens. Failures are swallowed: the next run tries again.
create function private.call_demo_cleanup() returns void
language plpgsql security definer set search_path = ''
as $$
declare
  cleanup_url text;
  cleanup_secret text;
begin
  select s.decrypted_secret into cleanup_url from vault.decrypted_secrets s where s.name = 'demo_cleanup_url';
  select s.decrypted_secret into cleanup_secret from vault.decrypted_secrets s where s.name = 'push_secret';
  if cleanup_url is null or cleanup_secret is null then return; end if;
  perform net.http_post(
    url := cleanup_url,
    body := '{}'::jsonb,
    headers := jsonb_build_object('Content-Type', 'application/json', 'Authorization', 'Bearer ' || cleanup_secret)
  );
exception when others then
  null;
end
$$;

revoke all on function private.call_demo_cleanup() from public;

select cron.schedule('demo-cleanup', '17 6 * * *', 'select private.call_demo_cleanup()');


-- Limits for demo visitors ------------------------------------------------------------------

-- Anyone can start a demo without an account, so a demo holds only so much. Seeding is exempt.
create function private.demo_row_cap() returns trigger
language plpgsql security definer set search_path = ''
as $$
declare
  n int;
begin
  if current_setting('kod.seeding', true) = 'on' then return new; end if;
  if not exists (select 1 from public.companies c where c.id = new.company_id and c.demo_expires_at is not null) then
    return new;
  end if;
  execute format('select count(*) from public.%I where company_id = $1', tg_table_name) into n using new.company_id;
  if n >= tg_argv[0]::int then raise exception 'demo_limit'; end if;
  return new;
end
$$;

revoke all on function private.demo_row_cap() from public;

create trigger clients_demo_cap before insert on public.clients
  for each row execute function private.demo_row_cap(40);
create trigger jobs_demo_cap before insert on public.jobs
  for each row execute function private.demo_row_cap(60);
create trigger quotes_demo_cap before insert on public.quotes
  for each row execute function private.demo_row_cap(20);
create trigger checklist_items_demo_cap before insert on public.checklist_items
  for each row execute function private.demo_row_cap(400);
create trigger photos_demo_cap before insert on public.photos
  for each row execute function private.demo_row_cap(100);

-- Demos use the shared logo, and the logo bucket is public: no uploads from a demo.
do $$
begin
  if to_regclass('storage.objects') is not null then
    drop policy "company logos: owners upload" on storage.objects;
    create policy "company logos: owners upload" on storage.objects
      for insert to authenticated
      with check (
        bucket_id = 'company-logos' and (select private.is_owner()) and private.is_my_company_file(name)
        and not exists (select 1 from public.companies c
                        where c.id = private.my_company_id() and c.demo_expires_at is not null)
      );
  end if;
end
$$;

-- For the demo-cleanup Edge Function (service_role only) ------------------------------------

-- The users of a demo that has expired: members, and ghosts whose member row an owner removed.
create function public.demo_user_ids(company uuid) returns setof uuid
language sql stable security definer set search_path = ''
as $$
  select u.id from (
    select m.user_id as id from public.members m where m.company_id = demo_user_ids.company
    union
    select g.user_id from private.demo_ghosts g where g.company_id = demo_user_ids.company
  ) u
  where exists (select 1 from public.companies c
                where c.id = demo_user_ids.company and c.demo_expires_at < now())
$$;

-- Anonymous visitors older than 7 days who never started a demo (or whose demo is long gone).
create function public.demo_abandoned_user_ids(max_rows int) returns setof uuid
language sql stable security definer set search_path = ''
as $$
  select u.id from auth.users u
  where u.is_anonymous and u.email is null
    and u.created_at < now() - interval '7 days'
    and not exists (select 1 from public.members m where m.user_id = u.id)
    and not exists (select 1 from private.demo_ghosts g where g.user_id = u.id)
  order by u.created_at
  limit demo_abandoned_user_ids.max_rows
$$;

revoke all on function public.demo_user_ids(uuid) from public, anon, authenticated;
revoke all on function public.demo_abandoned_user_ids(int) from public, anon, authenticated;
grant execute on function public.demo_user_ids(uuid) to service_role;
grant execute on function public.demo_abandoned_user_ids(int) to service_role;
