-- M5: business details, logo and quotes.
--
-- Rules:
-- - Business details (phone, email, address, tax ID, currency, logo) are edited by owners and read
--   by every member, so workers' phones can put them on job reports.
-- - The logo lives in the private storage bucket company-logos at <company id>/<file>. Members read
--   their company's folder; owners upload and delete there.
-- - A quote belongs to a job. Only owners see, save and delete quotes. Quotes are numbered per
--   company (1, 2, 3...) and the number never changes once given.
-- - Quotes are saved whole through save_quote, under an id made on the phone, so saving the same
--   quote twice is harmless. The server works out every amount: line amount = quantity x unit
--   price, tax = subtotal x rate, both rounded half up to the cent. The currency is copied from the
--   company when the quote is created.
-- - Error keys: not_signed_in, not_owner, job_not_found, quote_not_found, invalid_items,
--   invalid_item_description, invalid_quantity, invalid_unit_price, invalid_tax_rate,
--   invalid_quote_notes, invalid_phone, invalid_email, invalid_address, invalid_tax_id,
--   invalid_currency, invalid_logo_path, status_invalid.

-- Business details --------------------------------------------------------------------------

alter table public.companies
  add column phone text constraint invalid_phone check (char_length(phone) <= 40),
  add column email text constraint invalid_email check (
    email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' and char_length(email) <= 120
  ),
  add column address text constraint invalid_address check (char_length(address) <= 200),
  add column tax_id text constraint invalid_tax_id check (char_length(tax_id) <= 30),
  add column currency text not null default 'ARS' constraint invalid_currency check (currency in ('ARS', 'USD', 'EUR')),
  add column logo_path text constraint invalid_logo_path check (logo_path ~ ('^' || id::text || '/[^/]+$')),
  -- The next quote's number. Only save_quote changes it.
  add column next_quote_number int not null default 1;

-- The existing "owners rename their company" policy already limits updates to owners.
grant update (name, phone, email, address, tax_id, currency, logo_path) on public.companies to authenticated;

-- Whether a storage path has the form <company id>/<file> and the company is mine.
create function private.is_my_company_file(object_name text) returns boolean
language sql stable security definer set search_path = ''
as $$
  select coalesce(
    object_name ~ '^[0-9a-f-]{36}/[^/]+$'
      and split_part(object_name, '/', 1) = (select private.my_company_id())::text,
    false
  )
$$;

revoke all on function private.is_my_company_file(text) from public;
grant execute on function private.is_my_company_file(text) to authenticated;

-- Quotes ------------------------------------------------------------------------------------

create type public.quote_status as enum ('draft', 'sent', 'accepted', 'declined');

create table public.quotes (
  id uuid primary key default gen_random_uuid(),
  company_id uuid not null references public.companies (id) on delete cascade,
  job_id uuid not null,
  number int not null,
  status public.quote_status not null default 'draft',
  currency text not null,
  tax_rate_bp int not null default 0 constraint invalid_tax_rate check (tax_rate_bp between 0 and 10000),
  notes text constraint invalid_quote_notes check (char_length(notes) <= 2000),
  valid_until date not null,
  subtotal_cents bigint not null,
  tax_cents bigint not null,
  total_cents bigint not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint job_invalid foreign key (company_id, job_id)
    references public.jobs (company_id, id) on delete cascade,
  constraint quotes_number_key unique (company_id, number)
);
create index quotes_job_idx on public.quotes (job_id);

create table public.quote_items (
  id uuid primary key default gen_random_uuid(),
  quote_id uuid not null references public.quotes (id) on delete cascade,
  company_id uuid not null,
  position int not null,
  description text not null constraint invalid_item_description check (char_length(btrim(description)) between 1 and 200),
  quantity numeric(6, 2) not null constraint invalid_quantity check (quantity > 0),
  unit_price_cents bigint not null constraint invalid_unit_price check (unit_price_cents between 0 and 1000000000),
  amount_cents bigint not null
);
create index quote_items_quote_idx on public.quote_items (quote_id, position);

create trigger quotes_touch before update on public.quotes
  for each row execute function private.touch_updated_at();

alter table public.quotes enable row level security;
alter table public.quote_items enable row level security;
revoke all on public.quotes, public.quote_items from anon, authenticated;
grant select, delete on public.quotes, public.quote_items to authenticated;

create policy "owners read their quotes" on public.quotes
  for select to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners delete their quotes" on public.quotes
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners read their quote items" on public.quote_items
  for select to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

create policy "owners delete their quote items" on public.quote_items
  for delete to authenticated
  using (company_id = (select private.my_company_id()) and (select private.is_owner()));

-- Saves a whole quote under the id the phone made for it and returns its number. items is a JSON
-- array of {description, quantity, unit_price_cents}; quantity has at most 2 decimals.
create function public.save_quote(
  quote_id uuid, job_id uuid, tax_rate_bp int, notes text, valid_until date, items jsonb
) returns int
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
  existing public.quotes;
  quote_number int;
  clean_notes text := nullif(btrim(coalesce(save_quote.notes, '')), '');
  item jsonb;
  subtotal bigint;
  tax bigint;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  select * into me from public.members m where m.user_id = uid;
  if me.role is distinct from 'owner' then raise exception 'not_owner'; end if;
  if save_quote.quote_id is null then raise exception 'quote_not_found'; end if;
  if not exists (
    select 1 from public.jobs j where j.id = save_quote.job_id and j.company_id = me.company_id
  ) then
    raise exception 'job_not_found';
  end if;
  if save_quote.tax_rate_bp is null or save_quote.tax_rate_bp not between 0 and 10000 then
    raise exception 'invalid_tax_rate';
  end if;
  if save_quote.items is null or jsonb_typeof(save_quote.items) <> 'array'
     or jsonb_array_length(save_quote.items) not between 1 and 50 then
    raise exception 'invalid_items';
  end if;
  for item in select value from jsonb_array_elements(save_quote.items) loop
    if jsonb_typeof(item) <> 'object' then raise exception 'invalid_items'; end if;
    if jsonb_typeof(item -> 'description') is distinct from 'string' then
      raise exception 'invalid_item_description';
    end if;
    if coalesce(item ->> 'quantity', '') !~ '^[0-9]{1,4}(\.[0-9]{1,2})?$' then
      raise exception 'invalid_quantity';
    end if;
    if coalesce(item ->> 'unit_price_cents', '') !~ '^[0-9]{1,10}$' then
      raise exception 'invalid_unit_price';
    end if;
  end loop;

  select * into existing from public.quotes q where q.id = save_quote.quote_id for update;
  if existing.id is not null then
    if existing.company_id <> me.company_id or existing.job_id <> save_quote.job_id then
      raise exception 'quote_not_found';
    end if;
    quote_number := existing.number;
    update public.quotes q
      set tax_rate_bp = save_quote.tax_rate_bp,
          notes = clean_notes,
          valid_until = coalesce(save_quote.valid_until, q.valid_until)
      where q.id = save_quote.quote_id;
    delete from public.quote_items i where i.quote_id = save_quote.quote_id;
  else
    -- The row lock on the company keeps numbers unique when two quotes are saved at once.
    update public.companies c
      set next_quote_number = c.next_quote_number + 1
      where c.id = me.company_id
      returning c.next_quote_number - 1 into quote_number;
    insert into public.quotes (id, company_id, job_id, number, currency, tax_rate_bp, notes, valid_until,
                               subtotal_cents, tax_cents, total_cents)
      select save_quote.quote_id, c.id, save_quote.job_id, quote_number, c.currency, save_quote.tax_rate_bp,
             clean_notes, coalesce(save_quote.valid_until, current_date + 15), 0, 0, 0
      from public.companies c where c.id = me.company_id;
  end if;

  insert into public.quote_items (quote_id, company_id, position, description, quantity, unit_price_cents, amount_cents)
    select save_quote.quote_id, me.company_id, (e.ord - 1)::int, btrim(e.value ->> 'description'),
           (e.value ->> 'quantity')::numeric(6, 2), (e.value ->> 'unit_price_cents')::bigint,
           round((e.value ->> 'quantity')::numeric(6, 2) * (e.value ->> 'unit_price_cents')::bigint)::bigint
    from jsonb_array_elements(save_quote.items) with ordinality as e(value, ord);

  select coalesce(sum(i.amount_cents), 0) into subtotal
    from public.quote_items i where i.quote_id = save_quote.quote_id;
  tax := round(subtotal::numeric * save_quote.tax_rate_bp / 10000)::bigint;
  update public.quotes q
    set subtotal_cents = subtotal, tax_cents = tax, total_cents = subtotal + tax
    where q.id = save_quote.quote_id;
  return quote_number;
end
$$;

-- Moves a quote to any status (owners only).
create function public.set_quote_status(quote_id uuid, new_status public.quote_status) returns void
language plpgsql security definer set search_path = ''
as $$
declare
  uid uuid := auth.uid();
  me public.members;
begin
  if uid is null then raise exception 'not_signed_in'; end if;
  if new_status is null then raise exception 'status_invalid'; end if;
  select * into me from public.members m where m.user_id = uid;
  if me.role is distinct from 'owner' then raise exception 'not_owner'; end if;
  update public.quotes q set status = new_status
    where q.id = set_quote_status.quote_id and q.company_id = me.company_id;
  if not found then raise exception 'quote_not_found'; end if;
end
$$;

revoke all on function public.save_quote(uuid, uuid, int, text, date, jsonb) from public, anon;
revoke all on function public.set_quote_status(uuid, public.quote_status) from public, anon;
grant execute on function public.save_quote(uuid, uuid, int, text, date, jsonb) to authenticated;
grant execute on function public.set_quote_status(uuid, public.quote_status) to authenticated;

-- Storage -----------------------------------------------------------------------------------
-- Skipped where the storage schema doesn't exist (a bare database); Supabase always has it.
do $$
begin
  if to_regclass('storage.buckets') is null or to_regclass('storage.objects') is null then
    return;
  end if;

  insert into storage.buckets (id, name, public) values ('company-logos', 'company-logos', false)
    on conflict (id) do nothing;

  if exists (
    select 1 from information_schema.columns
    where table_schema = 'storage' and table_name = 'buckets' and column_name = 'allowed_mime_types'
  ) then
    execute $sql$
      update storage.buckets
      set file_size_limit = 2097152, allowed_mime_types = array['image/png', 'image/jpeg']
      where id = 'company-logos'
    $sql$;
  end if;

  execute $sql$
    create policy "company logos: members read" on storage.objects
      for select to authenticated
      using (bucket_id = 'company-logos' and private.is_my_company_file(name))
  $sql$;
  execute $sql$
    create policy "company logos: owners upload" on storage.objects
      for insert to authenticated
      with check (bucket_id = 'company-logos' and (select private.is_owner()) and private.is_my_company_file(name))
  $sql$;
  execute $sql$
    create policy "company logos: owners delete" on storage.objects
      for delete to authenticated
      using (bucket_id = 'company-logos' and (select private.is_owner()) and private.is_my_company_file(name))
  $sql$;
end
$$;
