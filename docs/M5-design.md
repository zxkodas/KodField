# M5 design: quotes and PDF reports

## Context

M5 from PLAN.md: quote builder, PDF quote, PDF job report, sharing via WhatsApp or email.
*Done when:* the PDFs open on a phone and look like something a real business would send.
M0–M4 are done. Decisions made with Agustin (2026-12-03):

- A quote belongs to a **job** (several per job, numbered per company: Q-0001, Q-0002…). Owners only.
- Letterhead: **business details plus a logo** (owner edits them; workers' phones cache them for offline reports).
- Money: **company currency** (ARS, USD or EUR) plus an optional **tax %** per quote (0 by default, a "21%" shortcut). Not a tax invoice.
- Job report: **anyone who can see the job, once it's done**, made on the phone from its local copy, so it works offline.

Where things run: quotes and business details are online-only owner forms (like job/client forms today). The report is built from the local view (server copy + queued changes) and works offline when the photos are on the phone.

## 1. Database: `supabase/migrations/20261205000000_quotes_reports.sql`

Header comment lists rules and the new error keys (same style as earlier migrations).

**Companies** (add columns):
- `phone text constraint invalid_phone check (char_length(phone) <= 40)`
- `email text constraint invalid_email check (email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$' and char_length(email) <= 120)`
- `address text constraint invalid_address check (char_length(address) <= 200)`
- `tax_id text constraint invalid_tax_id check (char_length(tax_id) <= 30)`
- `currency text not null default 'ARS' constraint invalid_currency check (currency in ('ARS','USD','EUR'))`
- `logo_path text constraint invalid_logo_path check (logo_path ~ ('^' || id::text || '/[^/]+$'))`
- `next_quote_number int not null default 1` (never granted; only `save_quote` touches it)
- `grant update (name, phone, email, address, tax_id, currency, logo_path) on public.companies to authenticated;` (the existing "owners rename their company" policy already limits updates to owners).

**Quotes:**
```sql
create type public.quote_status as enum ('draft', 'sent', 'accepted', 'declined');
create table public.quotes (
  id uuid primary key default gen_random_uuid(),        -- the phone sends its own id
  company_id uuid not null references public.companies (id) on delete cascade,
  job_id uuid not null,
  number int not null,
  status public.quote_status not null default 'draft',
  currency text not null,                                -- copied from the company at creation
  tax_rate_bp int not null default 0 constraint invalid_tax_rate check (tax_rate_bp between 0 and 10000),
  notes text constraint invalid_quote_notes check (char_length(notes) <= 2000),
  valid_until date not null,
  subtotal_cents bigint not null, tax_cents bigint not null, total_cents bigint not null,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  constraint job_invalid foreign key (company_id, job_id) references public.jobs (company_id, id) on delete cascade,
  constraint quotes_number_key unique (company_id, number)
);
create table public.quote_items (
  id uuid primary key default gen_random_uuid(),
  quote_id uuid not null references public.quotes (id) on delete cascade,
  company_id uuid not null,
  position int not null,
  description text not null constraint invalid_item_description check (char_length(btrim(description)) between 1 and 200),
  quantity numeric(6,2) not null constraint invalid_quantity check (quantity > 0),
  unit_price_cents bigint not null constraint invalid_unit_price check (unit_price_cents between 0 and 1000000000),
  amount_cents bigint not null
);
```
Indexes on `quotes (job_id)`, `quote_items (quote_id, position)`. `quotes_touch` trigger with `private.touch_updated_at()`.
RLS on both: owners of the company select and delete (`company_id = my_company_id() and is_owner()`); no insert/update grants. Not added to realtime.

**Functions** (security definer, `set search_path = ''`, revoke from public/anon, grant to authenticated):
- `save_quote(quote_id uuid, job_id uuid, tax_rate_bp int, notes text, valid_until date, items jsonb) returns int` (the quote number):
  not signed in → `not_signed_in`; not owner → `not_owner`; job not in my company → `job_not_found`;
  `items` not an array of 1–50 → `invalid_items`. If the id exists in my company: it must have the same job (else `quote_not_found`); update tax/notes/valid_until, delete its items. Else: `update companies set next_quote_number = next_quote_number + 1 ... returning next_quote_number - 1` (row lock keeps numbers unique), insert with the company's currency. Insert items from `jsonb_array_elements ... with ordinality` (position = ordinality - 1; keys `description`, `quantity`, `unit_price_cents`), `amount_cents = round(quantity * unit_price_cents)`. Then subtotal = sum, `tax = round(subtotal::numeric * tax_rate_bp / 10000)`, total. Blank notes → null. Calling it twice with the same id is harmless.
- `set_quote_status(quote_id uuid, new_status quote_status)`: owners of the quote's company, any move; missing → `quote_not_found`.
- `private.is_my_company_file(object_name text) returns boolean`: name matches `^[0-9a-f-]{36}/[^/]+$` and the first part equals `my_company_id()`.

**Storage:** private bucket `company-logos` (2 MB, `image/png`, `image/jpeg`, same guarded `do $$` block as job-photos). Policies: members select where `bucket_id = 'company-logos' and private.is_my_company_file(name)`; owners insert and delete with the same check plus `is_owner()`.

## 2. Shared logic (commonMain, unit-tested)

**`jobs/Quotes.kt`**
- `enum Currency(code)`: ARS, USD, EUR. `Money.format(cents, currency)`: ARS `$ 1.234,56`, EUR `€ 1.234,56`, USD `US$ 1,234.56` (one place to revisit for Spanish/English in M7).
- `Money.parse(text): Long?` (cents): accepts `1234`, `1234,5`, `1.234,56`, `1,234.56`, `12.345` (= 12345). When both `.` and `,` appear, the last one is the decimal separator; a single separator followed by exactly 3 digits is thousands; at most 2 decimals; null when invalid or over the limit.
- `Quantity.parse(text): Long?` (hundredths, 1..999_999), `Quantity.format(hundredths, currency)` (`1`, `1,5` / `1.5`).
- `QuoteItem(description, quantityHundredths, unitPriceCents)`, `QuoteMath`: `amount = (q * unit + 50) / 100`, `tax = (subtotal * bp + 5000) / 10000`, `totals(items, bp): QuoteTotals(subtotal, tax, total)`. Matches the SQL rounding (half up, all values ≥ 0). Limits: 1–50 items, description 1–200, unit price ≤ 1_000_000_000, bp 0–10000.
- `QuoteDraft(jobId, items, taxRateBp, notes, validUntil: LocalDate).validate(): JobError?`.
- `Quote(id, jobId, number, status, currency, taxRateBp, notes, validUntil, items, totals, createdAt)`, `QuoteStatus` (key, label), `Quote.label` = `"Q-" + number.padStart(4,'0')`.
- Default valid-until: today + 15 days.

**`jobs/Company.kt`**: `CompanyProfile(name, phone, email, address, taxId, currency, logoPath)` (`@Serializable`, cached as JSON) and `CompanyDraft.validate()` mirroring the checks (reuse `JobValidation.isValidPhone`, the address limit).

**`jobs/JobError.kt`**: add `InvalidItems`, `InvalidItemDescription`, `InvalidQuantity`, `InvalidUnitPrice`, `InvalidTaxRate`, `InvalidQuoteNotes`, `QuoteNotFound`, `InvalidEmail`, `InvalidTaxId`, `InvalidCurrency`, `InvalidLogo` (`invalid_logo_path`), `ReportPhotosMissing` ("Some photos aren't on this phone yet. Connect to the internet and try again."), `PdfFailed`, `NoPdfApp`. Reword `NeedsConnection` to cover quotes and business details.

## 3. PDF engine (commonMain `pdf/`, layout shared, drawing per platform)

- `pdf/PdfCanvas.kt`: interface, top-left origin, points, A4 595×842:
  `textWidth(text, style)`, `lineHeight(style)`, `drawText(text, x, top, style)`, `line(x1,y1,x2,y2,width,color)`, `fillRect`, `strokeRect`, `polyline(points, width, color)`, `image(img: PdfImage, x, y, w, h)`, `newPage()`.
  `PdfStyle(size, bold, color: Long ARGB)`. `PdfImage` has `width`, `height` (pixels) and a platform handle.
- `pdf/PdfLayout.kt`: cursor-based writer over a canvas: margins 40pt, `ensureSpace(h)` starts a new page and calls a footer/header hook, `wrap(text, style, width): List<String>` (word wrap, very long words broken by characters), `paragraph`, `keyValue`, a table helper that repeats its header row after a page break. Page count: render twice; the first pass uses `CountingCanvas` (delegates `textWidth`/`lineHeight`, draws nothing, counts pages), so the footer can say "Page 1 of 2".
- `pdf/Letterhead.kt`: logo at left (fit 140×60), company name bold 16pt, then one grey 9pt line each for address, "phone · email", "Tax ID: …"; a rule under it. Without a logo the text starts at the margin.
- `pdf/QuotePdf.kt`: letterhead; "QUOTE" 20pt bold with number, date, valid until on the right; "For" block (client name, address, phone) and "Job" (title); items table Description | Qty | Unit price | Amount (numbers right-aligned, header row light grey, thin separators); totals right-aligned (Subtotal and Tax (21%) only when tax > 0, Total bold 13pt); "Notes"; footer `<company> · Quote Q-0007` and "Page x of y".
- `pdf/ReportPdf.kt`: letterhead; "JOB REPORT" with date (job start date); two columns Client (name, address, phone) and Job (title, time window, technician, status); "Work requested" (description); "Checklist (4/5 done)" with a drawn box and tick per item; "Before" and "After" photo grids (2 per row, height from the photo's proportions, capped at 220pt, kept whole on one page); "Client signature" box drawn from the strokes with the signature's aspect, under it "Signed by <name> on <date, time>", or "Not signed". Footer like the quote's.
- `pdf/FileNames.kt`: `quote(label, client)` → `Quote Q-0007 - Laura Gomez.pdf`; `report(title, date)` → `Job report - Fix AC - 2026-12-03.pdf`; anything but letters, digits, space, `-`, `_` becomes `-`, max 80 chars.
- Dates on PDFs: `3 Dec 2026` and `14:32`, via a helper next to `Schedule` (English now, M7 translates; all PDF strings in one `PdfText` object).

**Platform pieces** (`pdf/PdfPlatform.kt` expect, actuals in androidMain/iosMain):
- `internal expect fun writePdf(path: String, render: (PdfCanvas) -> Unit)` and `internal expect fun decodePdfImage(bytes: ByteArray): PdfImage?`
- `internal expect fun pdfDir(): String` (cache folder `pdfs/`; old files there are deleted before each new one)
- `expect fun sharePdf(path: String, subject: String)` and `expect fun openPdf(path: String): Boolean` (false when no app can open it)
- **Android:** `PdfDocument` + `Canvas`/`Paint` (`Typeface.SANS_SERIF`, bold variant; baseline = top − ascent); images decoded with `inSampleSize` and scaled to at most 1000px on the long side; `FileProvider` (`androidx.core`) with authority `<packageName>.files`; share = `ACTION_SEND` `application/pdf` with `EXTRA_STREAM`, `EXTRA_SUBJECT`, `ClipData`, read-permission flag, in `createChooser`, `FLAG_ACTIVITY_NEW_TASK`; open = `ACTION_VIEW`, catching `ActivityNotFoundException`.
- **iOS:** `UIGraphicsPDFRenderer.writePDFToURL`, `NSString.drawAtPoint/sizeWithAttributes` with `UIFont.systemFontOfSize`/`boldSystemFontOfSize`, `UIBezierPath`, `UIImage(data:).drawInRect`; share and open both present a `UIActivityViewController` from the key window's root controller. Only compiled in CI until M8.
- `androidApp`: `<provider android:name="androidx.core.content.FileProvider" android:authorities="${applicationId}.files" android:exported="false" android:grantUriPermissions="true">` with `res/xml/file_paths.xml` (`<cache-path name="pdfs" path="pdfs/" />`). Add `androidx-core` (latest stable, pinned in `libs.versions.toml`) to shared `androidMain`.

## 4. Data layer

**`data/JobsRepository.kt`** (add):
- `company(companyId): CompanyProfile` (select from companies), `updateCompany(companyId, draft, logoPath)`.
- `uploadLogo(companyId, bytes, png: Boolean): String` → path `<company>/logo-<uuid>.png|jpg`; `deleteLogo(path)` best effort; `downloadLogo(path): ByteArray` (`downloadAuthenticated`).
- `downloadPhoto(path): ByteArray` from job-photos.
- `quotes(jobId): List<Quote>` (with items, `quote_items(...)` embedded, ordered by number), `saveQuote(id, draft): Int`, `setQuoteStatus(id, status)`, `deleteQuote(id)`.

**Company cache for offline reports:** `SyncEngine.refresh()` also loads `company(...)`, saves it as JSON in `meta` (key `company_profile`), and when `logoPath` changed or the file is missing downloads the logo to `appFilesDir()/company/logo` (meta `logo_cached_path`); a null path deletes the file. A logo download failure doesn't fail the reload. `LocalStore` gets `company: Flow<CompanyProfile?>` and `logoFile(): String?`. No Room schema change. `clearAll()` already clears meta; also delete the logo file on sign-out.

**`data/Documents.kt`** (new, built on the engine's repository, store and files):
- `quotePdf(quote, job, client): String` (path).
- `reportPdf(view: JobsState, job): String`. Photo bytes in this order: the pending local file, Coil's disk cache by storage path (`diskCache.openSnapshot(path)`, the key the photo screens use), then `downloadPhoto`. If any photo can't be had → `JobError.ReportPhotosMissing`. Logo from the cached file.
- Runs on `Dispatchers.Default` / IO; drawing happens off the main thread.

## 5. View model and screens

**`JobsViewModel`:**
- `JobsState.company: CompanyProfile?` (from the store).
- `quotes: StateFlow<QuotesState>` (jobId, list, loading, error): `loadQuotes(jobId)`, `saveQuote(id, draft, onSaved)` (online, uses the editor state like the other forms, new quotes get `Uuid.random()` ids made when the form opens), `setQuoteStatus`, `deleteQuote`.
- `saveCompany(draft, newLogo: ByteArray?/png flag, removeLogo, onSaved)`: upload new logo → update row → delete the old file → reload.
- `documents: StateFlow<DocumentState>` (busy, error): `shareQuote/openQuote(quote)` (sharing a draft marks it sent, failures ignored), `shareReport/openReport(job)`.

**Screens:**
- `ui/JobDetail.kt`: owners get a "Quotes" section under Notes (rows "Q-0007 · $ 12.345,67 · Draft", "New quote"; loads with `LaunchedEffect(job.id)`; offline shows the connection message). When the job is done, everyone gets "Share report" and "Open report" buttons (a progress state while it's made).
- `ui/QuoteEditor.kt` (new): items (description, quantity, unit price, line amount, remove), "Add item", tax field with "None" / "21%" chips, valid-until date (`DatePickerSheet`), notes, live totals from `QuoteMath`, Save; for a saved quote with no unsaved edits: status chips, "Share PDF", "Open PDF", "Delete quote" (confirm). Form kept in `rememberSaveable` as a JSON-encoded `@Serializable` form.
- `ui/BusinessEditor.kt` (new): name, phone, email, address, tax ID, currency (`MenuField`), logo preview with "Choose logo" (FileKit image picker, `FileKit.compressImage(file, imageFormat = ImageFormat.PNG, maxWidth = 600, maxHeight = 600)`) and "Remove logo".
- `ui/TeamScreen.kt`: owners get a "Business details" button. Header shows `state.company?.name ?: membership.companyName`.
- `ui/MainScreen.kt` routes: `quote:<job id>/<quote id or new>`, `business:me`.

## 6. Tests

- **commonTest:** `QuotesTest` (parse/format for each currency, rounding: 1,5 × $3,33 = $5,00, 21% of $5,00 = $1,05; limits; validate), `PdfLayoutTest` with a `FakeCanvas` (fixed width per character, records calls): wrap, long-word break, page break repeats the table header, "Page x of y" matches the page count; `QuotePdfTest` and `ReportPdfTest` (totals and rows drawn, tax lines hidden at 0, checklist ticks, photo grid rows, "Not signed"); `FileNamesTest`; `CompanyTest`; `JobError` keys.
- **pgTAP `supabase/tests/quotes_test.sql`** (same fixtures as `photos_signatures_test.sql`): workers see no quotes or items; another company's owner sees none; worker `save_quote` → `not_owner`; owner B on job A → `job_not_found`; numbers go 1, 2 per company and independently for company B; saving the same id twice keeps its number and replaces items; rounding (1.5 × 333 = 500, tax 2100 bp = 105, total 605); 0 and 51 items → `invalid_items`; blank description → `invalid_item_description`; `set_quote_status` works for the owner, not for workers; worker deletes nothing; worker can't change company details; bad email → `invalid_email`; logo path in another company's folder → `invalid_logo_path`; `is_my_company_file` cases.
- Build: `.\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shared:compileCommonMainKotlinMetadata`. iOS actuals are only checked by CI's ios job.

## 7. Phone test (Moto G75, adb at 192.168.1.10:42565)

1. Ask before `npx.cmd supabase db push --remote` (after `--dry-run`). Install the APK.
2. Owner: Team → Business details: phone, email, address, CUIT `30-71234567-8`, ARS, pick a logo (push a PNG to `/sdcard/Pictures` first and run a media scan). Save, reopen: values and logo kept.
3. "Test: AC service (M3)" → New quote: "Service visit" 1 × `25.000`; "Gas refill R410A" `1,5` × `12.345,67`; "Filter" 2 × `3.500`. Tax 21%. Save → Q-0001. Check totals by hand: 25.000 + 18.518,51 + 7.000 = 50.518,51; tax 10.608,89; total 61.127,40.
4. Open PDF → it opens in the phone's PDF viewer; also pull it (`adb shell run-as app.kod.field cat cache/pdfs/<file>` into a local file) and read it on the PC to check layout.
5. Share PDF → the chooser lists WhatsApp and Gmail (Agustin sends to himself if he wants); the quote shows "Sent".
6. Add items to 25 → page 2: table header repeated, "Page 1 of 2", totals not split from the table end.
7. "Test: Offline service (M4)" (done) → Open report: logo, checklist ticks, before/after photos, signature, page footer; file size under 5 MB.
8. `tools/offline.sh on` → report again (photos taken or viewed on this phone come from its copy; a never-seen photo gives the "photos aren't on this phone" message); `tools/offline.sh off`.
9. Worker Walter (Agustin signs in): no Quotes section, no Business details; report on his done job works and shows the owner's logo.
10. Long text: a client with a 200-character address and a quote item with a 200-character description wrap cleanly.

## Order of work and models

Planning ran on Opus 5.5 (this design). One build session does steps 1–9 on **Sonnet 5.5**; the model is picked in the app when the session starts. Steps marked Opus get their own session only when the condition holds.

| # | Step | Model |
| --- | --- | --- |
| 1 | Check CI (`gh run list`); fix the ios job if it failed | Sonnet 5.5; Opus 5.5 if the fix isn't obvious after one try |
| 2 | Migration + pgTAP test | Sonnet 5.5 |
| 3 | `Quotes.kt`, `Company.kt`, `JobError` + unit tests | Sonnet 5.5 |
| 4 | PDF engine (`PdfCanvas`, `PdfLayout`, letterhead, quote, report, file names) + fake-canvas tests | Sonnet 5.5; Opus 5.5 if page breaks or "Page x of y" tests still fail after two tries |
| 5 | Android actuals + FileProvider + `androidx.core` | Sonnet 5.5 |
| 6 | Repository, company/logo cache, `Documents` | Sonnet 5.5 |
| 7 | View model + screens (JobDetail, QuoteEditor, BusinessEditor, Team, routes) | Sonnet 5.5 |
| 8 | iOS actuals; build + tests locally; commit and push when Agustin says, watch CI | Sonnet 5.5; Opus 5.5 if the ios CI job fails twice on this code (each run takes ~20 min) |
| 9 | Stop and ask before `supabase db push --remote` (`--dry-run` first) | Sonnet 5.5 |
| 10 | Phone test (section 7), fixes it finds | Sonnet 5.5 (needs Agustin and the phone) |
| 11 | Update CLAUDE.md "Where it stands" | Sonnet 5.5 |

When a step hits its Opus condition, the Sonnet session stops, says what failed and what it tried, and Agustin opens an Opus 5.5 session for that step only. Nothing in M5 needs Haiku: CI is watched with `gh run watch` in the background.
