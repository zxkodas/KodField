# M7: Polish and portfolio: design

## Context
M0–M6 are done. M7 should turn Kod Field into something a stranger can install and try alone (PLAN.md:114). That needs six things:
- a visual redesign;
- Spanish and English;
- a demo with realistic data, and a way into it without creating an account;
- a signed APK on GitHub Releases;
- screenshots and a 60-second video;
- a README written as a case study.

Where things stand:
- Every string is hardcoded English, about 350–400 of them.
- There is no app icon, no splash screen, no release signing and no seed data.
- A CI-built APK has empty Supabase keys.
- The README still says "M2".

Decisions already made with the user:
- **Each visitor gets a private demo.** Anonymous sign-in, then a server function builds a made-up company for that visitor. It is deleted after 7 days.
- **The demo starts as the owner,** with a demo-only "Switch to worker view".
- **Signed release builds come from CI.** The keystore lives in GitHub secrets, and a workflow builds the APK when a `v*` tag is pushed.
- **Claude records the media through adb.** That covers screenshots and raw video clips; the user edits the clips into the 60-second video.
- **A full visual redesign, not polish.** The app looks bland, so part 3 picks a new direction with the user and rebuilds every screen.

Work in this order, because each part feeds the next. It's split over two sessions:
- **Session M7a**
  1. Strings: Spanish text changes layouts.
  2. Demo: its data fills the screens for the redesign and the screenshots.
- **Session M7b**
  3. Visual redesign: two user gates.
  4. Release.
  5. Media and README.

Make one commit per part (part 3: several, see there). Push only when told.

## Models
Each task names its model. **Opus 5.5** handles judgement, taste and security. **Sonnet 5.5** follows the doc where everything is already decided. **Haiku 5.5** runs scripted, repetitive steps.

**How to switch**
- Each session starts on its main model.
- A task on another model goes either to a subagent with that model (Agent tool, `model: "opus" | "sonnet" | "haiku"`), or to a switch point. At a switch point, the session stops and tells the user to run `/model <name>`.
- Subagents are for self-contained tasks with a clear input and output: a review, or a batch of files. Switch points are for long interactive stretches: the redesign, the gates.

| # | Task | Model | How |
|---|---|---|---|
| **M7a** | *main model: Sonnet* | | |
| 1a | Move strings into `strings.xml` (en), file by file | Sonnet | main session |
| 1b | Spanish translation of `values-es/strings.xml` and web `i18n.js` | Sonnet | main session |
| 1c | Review the Spanish copy: tone, "vos" forms, trade terms, consistency | Opus | subagent: give it both XML files and the "Spanish copy" rules |
| 1d | `JobError`/`AccountError`/`Schedule`/PDF/push refactor + tests | Sonnet | main session |
| 2a | Demo migration: schema, guards, `start_demo`, `seed_demo`, claims, cron | Sonnet | main session |
| 2b | Demo dataset content: names, addresses, job titles, quote items in both languages | Sonnet | main session |
| 2c | `demo_test.sql` | Sonnet | main session |
| 2d | **Security review** of the demo migration: anonymous abuse, claim takeover, RLS holes, the `queue_push` change, cleanup deleting the wrong data | Opus | subagent: give it the migration, the Edge Function and the "Worker switch" and "Cleanup" sections, *not* our conclusions. Fix every confirmed finding |
| 2e | Edge Function `demo-cleanup` | Sonnet | main session |
| 2f | App: `DemoSessions`, `AccountViewModel` switch and leave, UI entries | Sonnet | main session |
| 2g | Phone checks for parts 1–2 (walking screens via `tools/ui.sh`) | Haiku | subagent: give it the check list and the adb rules from CLAUDE.md. It reports pass/fail per step with what it saw |
| **M7b** | *main model: Opus* | | |
| 3a | "Before" screenshots, both languages | Haiku | subagent: the screen list + `tools/shot.sh` |
| 3b | 3 directions with mocks (gate 1) | Opus | main session |
| 3c | `DESIGN.md` | Opus | main session |
| 3d | Foundation: `Theme.kt`, fonts, `ui/components/` | Opus | main session |
| 3e | App icon and splash | Opus | main session |
| | **Switch point:** the user runs `/model sonnet` | | |
| 3f | Rebuild the screens with the components, one screen group at a time | Sonnet | main session. It follows `DESIGN.md` and uses only `ui/components/`. If a screen needs a component that doesn't exist, it notes it and keeps going |
| 3g | PDF and web restyle | Sonnet | main session |
| 3h | "After" screenshots, both languages and both themes | Haiku | subagent |
| | **Switch point:** the user runs `/model opus` | | |
| 3i | Missing components from 3f, finish review against `DESIGN.md` and the mocks, fixes, before/after (gate 2) | Opus | main session (impeccable finish reviewer) |
| | **Switch point:** the user runs `/model sonnet` | | |
| 4a | Signing config, R8 rules, `release.yml` | Sonnet | main session |
| 4b | R8 crash hunting on the phone | Sonnet | main session. Escalate to an Opus subagent with the stack trace if it isn't fixed after 3 tries |
| 5a | Screenshots and raw video clips, following the shot list | Haiku | subagent: the shot list, the adb demo-mode commands, and the output paths |
| 5b | README case study, English | Opus | subagent: give it PLAN.md "What it proves", the architecture section of CLAUDE.md, the pgTAP assertion count and the screenshot paths. Sonnet places the result |
| 5c | `README.es.md`, Spanish version of 5b | Sonnet | main session |
| 5d | Full phone test from Verification | Sonnet | main session (it needs to act on failures) |
| 5e | CLAUDE.md "Where it stands" | Sonnet | main session |

---

## 1. Spanish and English

**Mechanism.** Use Compose Multiplatform resources:
- Add `compose.components.resources` to `shared` commonMain.
- Put the strings in `shared/src/commonMain/composeResources/values/strings.xml` (English, the default) and `values-es/strings.xml`.
- The language follows the device. There is no in-app picker.

**Rules:**
- **UI text.** Use `stringResource(Res.string.x)`. For plurals use `pluralStringResource`, for example "%d changes waiting".
- **Key names.** Use `screen_thing`, for example `job_detail_call`, `error_invalid_title`.
- **`jobs/JobError.kt` and `account/AccountError.kt`.** Replace `message: String` with `text: StringResource`. Limits stay as format arguments (`%1$d`), passed where the text is shown. Leave `byKey`/`fromServerMessage` as they are.
- **`jobs/JobStatus.kt` and `jobs/Schedule.kt`** ("Today", "Tomorrow", weekdays):
  - Labels become `StringResource`.
  - Weekday and month names come from `values/strings.xml` arrays (`string-array`), not from a platform date formatter, so commonMain stays pure.
  - The pure functions return a key plus arguments. Composables resolve the text.
  - Update the existing `commonTest` tests to assert keys, not English text.
- **`pdf/Letterhead.kt`, `pdf/FileNames.kt` and the PDF builders.**
  - Generation already runs in a coroutine. Resolve every label with suspend `getString(Res.string.x)` into a `PdfLabels` data class built once per PDF.
  - The PDF language is the language of the phone that makes it.
  - File names: `Presupuesto-Q-0001.pdf` / `Quote-Q-0001.pdf`, and `Informe-…` / `Report-…`.
- **`push/PushText.kt`.** The server sends data only, so only the phone changes. Resolve with `runBlocking { getString(...) }` inside the FCM service. This is already off the main thread.
- **`SyncStatus.kt`, `Offline.kt` labels, `App.kt` ("No backend configured") and `AccountViewModel` notices.** Notices become `StringResource?` in `FormState`, not `String`.
- **Android app label.** Add `androidApp/src/main/res/values/strings.xml` (`app_name` = "Kod Field", the same in both languages) and use it in the manifest.
- **Web (`web/index.html`, `web/confirmed/`, `web/track/` + `track.js`):**
  - Add a small `web/i18n.js` with `{en:{…}, es:{…}}`.
  - Pick the language from `navigator.language.startsWith('es')`.
  - Static text gets `data-i18n="key"` attributes, filled in on load. `track.js` uses `t('key')`.
  - Set `document.documentElement.lang`.

**Spanish copy.**
- Use Rioplatense-neutral Spanish with "vos" forms: "Tocá", "Firmá".
- Trade terms: Trabajo, Cliente, Presupuesto, Informe, Técnico, Equipo, "En camino", "En curso", "Terminado", "Cancelado", "Programado".

**Done check.**
- `grep -rn 'Text("' shared/src/commonMain` returns nothing except non-text symbols.
- Switch the phone to Spanish and walk every screen. No English remains, and nothing is cut off.

## 2. Demo

### Database: migration `supabase/migrations/20261207000000_demo.sql`

**Schema and guards**
- Add `companies.demo_expires_at timestamptz` (nullable). A non-null value means the company is a demo.
- Add `private.is_anonymous()`, which returns `coalesce((auth.jwt()->>'is_anonymous')::boolean, false)`.
- Re-create `create_company` and `join_company` so they raise `demo_only` when `private.is_anonymous()`. Anonymous users can only start a demo.
- Re-create `create_invite` so it raises `demo_limit` when the caller's company has `demo_expires_at` set. Strangers can't join demos, and demos can't recruit.

**Seeding without pushes**
- Edit `private.queue_push()` (re-create it) so it returns early when `current_setting('kod.seeding', true) = 'on'`.
- `start_demo` runs `set_config('kod.seeding','on', true)`, so seeding sends no pushes.

**`public.start_demo(lang text) returns uuid`** (security definer):
- Requires `private.is_anonymous()`. Otherwise it raises `demo_only`.
- Raises `already_member` if the caller already belongs to a company.
- `lang` is `'es'`, and anything else means English.
- Creates the company with `demo_expires_at = now() + 7 days`, makes the caller the owner, then calls `private.seed_demo(company, owner_uid, lang)`.

**Ghost workers**
- `seed_demo` inserts 3 rows into `auth.users`, the same way the pgTAP fixtures do: `is_anonymous = true`, no email, `aud`/`role` set to `authenticated`.
- Each ghost becomes a worker member.
- They can't log in. They exist so that jobs can be assigned.

**Demo dataset.** It is the same in both languages, with translated text; currency is ARS for `es` and USD for `en`.

- **Company**
  - es: "Frío Austral Climatización"; en: "Bluepeak Heating & Cooling".
  - Phone, email and address are made up.
  - `logo_path = 'demo/logo.png'`, a shared file (see Assets).
- **Owner display name:** "Laura (dueña)" / "Laura (owner)".
- **Workers:** "Diego Ferreyra" (the one you can switch into), "Martín Sosa" and "Camila Ruiz".
- **8 clients**
  - Homes and small shops in CABA, with real-looking street addresses.
  - Each has a fixed lat/lng spread over Palermo, Belgrano, Caballito and Núñez, so every map pin shows.
  - Phones use the form `+54 11 5xxx-xxxx` and are made up.
- **14 jobs**, with times relative to `now()`:
  - 5 past jobs, done (1–10 days ago). Each has a checklist (all ticked), 2 photos (before/after, shared demo files) and a signature (stroke data copied from a real test signature in the live DB as a literal). 2 of them have quotes: one accepted with 6 items, one sent with 3 items.
  - 4 today, all assigned to Diego: one done in the morning, one `in_progress`, one `on_the_way`, and one `scheduled` for the afternoon.
  - 2 today for Martín and Camila: one scheduled, one in progress.
  - 2 tomorrow or later: one scheduled and unassigned, one assigned to Camila.
  - 1 cancelled.
  - Titles are realistic trade work: "Instalación split 3000 fg", "Service anual + limpieza de filtros", "Carga de gas R410A", "Revisión pérdida de agua en unidad interior"…
- **Status order.** Insert each job as `scheduled`, then update it step by step through the forward chain, because `check_job_status` rejects anything else. Set `closed_at` through the existing trigger. Checklist rows use `done_changed_at = now()`.
- **Quote numbers.** Use the company's `next_quote_number`: Q-0001 and Q-0002.

**Worker switch**
- Table `private.demo_claims(code text pk, company_id, ghost_user_id, expires_at)`.
- `public.demo_worker_code() returns text`:
  - Owner of a demo company only. Otherwise it raises `not_owner` or `demo_only`.
  - Creates a 15-minute claim for Diego's ghost.
- `public.claim_demo_worker(code text) returns uuid`:
  - The caller must be anonymous and not a member.
  - Inserts the caller as a worker with the ghost's display name.
  - Moves the ghost's work to the caller: `jobs.assigned_to`, `photos.created_by` and `signatures.signed_by`.
  - Deletes the ghost member and the ghost auth user, then deletes the claim.
  - Raises `invite_invalid` on a bad or expired code, so the existing error text applies.

**Shared demo files**
- Add a storage policy: authenticated users may `select` from bucket `job-photos` where `name like 'demo/%'`. These are read-only shared demo photos.
- `company-logos` is already public.

**Cleanup schedule**
- `create extension if not exists pg_cron`.
- Add `private.call_demo_cleanup()`. It runs `net.http_post` to vault `demo_cleanup_url` with bearer vault `push_secret`, the same pattern as `queue_push`, and swallows errors.
- Schedule it with `cron.schedule('demo-cleanup', '17 6 * * *', 'select private.call_demo_cleanup()')`.

**Cascade note.** `jobs` → `clients` is `on delete restrict`, so cleanup deletes jobs before the company.

### Edge Function `supabase/functions/demo-cleanup/`
- Write `index.ts` + `logic.ts`, in the same shape as `push`.
- Set `verify_jwt = false` in `config.jsonc` and check the bearer against `PUSH_WEBHOOK_SECRET`, reusing that secret.
- Use the service-role client. For each company where `demo_expires_at < now()`:
  1. Collect its member user ids.
  2. List and remove storage objects under `job-photos/<company>/` and `company-logos/<company>/`. Never touch `demo/`.
  3. Delete jobs, then the company.
  4. Delete each member with `auth.admin.deleteUser`.
- Also delete anonymous users older than 7 days who have no membership. These are abandoned demos that never started.
- Limit each run to 200 companies, and log counts.
- Add a Deno unit test for `logic.ts`, covering path filtering and never touching `demo/`, if `push` has one. Otherwise skip it.
- The migration grants `service_role` what the function needs (select/delete on companies, jobs, members).

### Assets (one-time; not in the migration)
- Add `supabase/demo-assets/` with `logo.png` and 10 photos (`before-1.jpg`…`after-5.jpg`), each under 400 KB.
- The photos are Pexels images of AC units, installs and filters (the Pexels license allows this). Credit them in the README.
- Upload them with `npx.cmd supabase storage cp --experimental --linked` to:
  - `ss:///job-photos/demo/…`
  - `ss:///company-logos/demo/logo.png`
- Ask the user before uploading.

### App
- **`AccountRepository`**
  - `startDemo()`: `signInAnonymously()`, then `rpc("start_demo", lang)`. `lang` comes from a new small expect/actual `currentLanguage()`, or Compose `Locale.current.language` passed in from the UI.
  - `demoWorkerCode()` and `claimDemoWorker(code)`.
  - The `membership()` select also reads `companies(name, demo_expires_at)`. `Membership` gains `isDemo: Boolean`.
- **`data/DemoSessions.kt`**
  - Two `SettingsSessionManager` instances from supabase-kt, with keys `kod.demo.owner` and `kod.demo.worker`.
  - Functions: `save(role, session)`, `load(role)` and `clear()`.
- **`AccountViewModel.tryDemo()`**: calls `startDemo()`, saves the owner session, then `loadMembership()`.
- **`AccountViewModel.switchDemoRole()`**:
  1. Allowed only when the outbox is empty. Otherwise it shows the error `demo_wait_sync`: "Wait until your changes are sent".
  2. Saves the current session under the current role.
  3. If the other role has a saved session: `auth.clearSession()` (local only, it doesn't revoke), `Offline.clear()`, then `auth.importSession(other)`.
  4. First switch to the worker: get the code as the owner, `clearSession`, `Offline.clear()`, `signInAnonymously()`, `claimDemoWorker(code)`, save the worker session.
  5. The membership reload happens through `sessionStatus`.
- **Leaving the demo.** Sign-out in a demo company is labeled "Leave demo". It signs out the current session, also signs out the stored other session (import, then signOut, best effort), and clears `DemoSessions`.
- **UI**
  - `AuthScreen`: a prominent "Try the demo" button above the form, with a one-line explanation: "A sample business, just for you. No account needed."
  - `TeamScreen`: when `isDemo`, a "Demo" card at the top. It shows the expiry date and "Switch to worker view (Diego)" or "Switch to owner view". It replaces the invite button with the text "Invites are off in the demo".
  - `MainScreen` top bar: a small "Demo" chip while `isDemo`.
- **Errors.** Add `demo_only`, `demo_limit` and `demo_wait_sync` to `AccountError`.
- **Unit test.** Pure helper `demoSwitchAllowed(outboxSize)` is trivial, so test it only if logic grows.

### Tests
- New `supabase/tests/demo_test.sql`, about 30 assertions:
  - `start_demo` refuses non-anonymous users and users who are already members.
  - It creates 1 company, 4 members, 8 clients and 14 jobs with the right status counts.
  - Pushes are suppressed: `net.http_post` is not called, mocked the way `push_tracking_test` does it.
  - Anonymous users can't `create_company` or `join_company`.
  - `create_invite` raises `demo_limit` in a demo.
  - `demo_worker_code` is owner-only.
  - `claim_demo_worker` moves the jobs and deletes the ghost.
  - Codes are single-use and expire.
  - Another company can't see the demo company (RLS).
  - The `demo/%` storage policy works.
- Set `enable_anonymous_sign_ins: true` in `supabase/config.jsonc`, for local and CI.

### User setup (outside the repo)
- Supabase dashboard: Authentication → turn on anonymous sign-ins.
- Vault: add the entry `demo_cleanup_url`, the function URL.
- Deploy with `npx.cmd supabase functions deploy demo-cleanup`.
- Push the migration with `db push` (dry run first, ask first).

## 3. Visual redesign (session M7b)
The app looks bland today, so this is a full redesign, not polish. It runs on the strongest model, with the `impeccable` skill (`impeccable:impeccable`), and has two user gates.

**Step 1: Pick a direction (gate 1).**
- Install the demo build and take a screenshot of every screen in Spanish and English with `tools/shot.sh`, as the "before" set. Save it to `docs/media/before/` (gitignored).
- Have impeccable propose **3 distinct visual directions**. Each one covers:
  - palette, light and dark;
  - typeface pairing, all open-licensed and bundled;
  - density and shapes;
  - how a job card, the status display, the top bar and the bottom navigation look;
  - a motion stance.
- Each direction gets a mock of the 3 key screens:
  - owner dashboard (Jobs tab);
  - job detail;
  - worker "today" list.
- Fit each direction to the product: trade businesses, used outdoors and often one-handed in sunlight. That means high contrast, big tap targets, and status readable at a glance.
- **Show the user the 3 directions. They pick one, or mix them.** Don't build anything before this.

**Step 2: Write `DESIGN.md` at the repo root.**
- Tokens: colours (light/dark), type scale, spacing, shapes, elevation and motion durations.
- Component specs: job card, status chip/badge, section header, empty state, primary and secondary buttons, text fields, list rows, banners (sync, demo), dialogs and the bottom sheet.
- Use the impeccable documenter conventions.

**Step 3: Rebuild.** Do this in order, building after each step:
1. **Foundation.** `ui/Theme.kt`: colour schemes, `Typography` with the bundled fonts in `composeResources/font/`, and `Shapes`. Add a new `ui/components/` with the components from `DESIGN.md`. Move the existing helpers from `ui/Common.kt` into it, or adapt them.
2. **Screens, rebuilt with those components.** The redesign may change layout, hierarchy and navigation chrome, but not behaviour or routes.
   - Auth (with "Try the demo"), Setup, Jobs (list and map card), Job detail, Evidence, Signature, Job editor, Quote editor, Clients, Team (with the demo card), Business, and the sync banners.
3. **Required items, whatever the direction:**
   - Every list has an empty state: jobs, clients, team, quotes.
   - One status treatment everywhere: list, detail, map pin/card and PDF.
   - Fix the garbled time label on map pins (`JobsMapView.kt`, the MapLibre symbol layer). It was an open item from M6.
   - Tap targets are at least 48dp.
   - Contrast meets WCAG AA in both themes.
   - Spanish text never gets cut off.
4. **App icon and splash.**
   - Adaptive icon in the new style: `mipmap-anydpi-v26/ic_launcher.xml`, a vector foreground, a background colour and a monochrome layer. No PNG mipmaps, because `minSdk` is 26.
   - Splash screen with `androidx.core:core-splashscreen`: theme `Theme.KodField.Starting`, and `installSplashScreen()` in `MainActivity`.
5. **PDFs** (`pdf/PdfLayout.kt`, `Letterhead.kt`): use the new colour accent and status style. Fonts stay platform-safe, because `PdfDocument` uses Android fonts. Use the closest system font if bundling it there is awkward.
6. **Web** (`web/style.css`, the tracking and confirmed pages): the same palette and fonts, so the client link matches the app.

**Step 4: Finish review (gate 2).**
- Take the "after" screenshots of every screen in both languages and both themes.
- Run the impeccable finish reviewer against `DESIGN.md` and the approved mocks.
- Fix the material findings, then show the user before/after pairs for the key screens.
- **The user approves before part 4 (Release) starts.**

**Rules**
- Don't change ViewModels, the repository or the sync logic, except to expose state a design needs. If that happens, keep it small and say why.
- Keep the existing unit tests green.
- Commit in pieces: one commit for the foundation and components, one per screen group, then icon/splash, PDF and web.

## 4. Release
- **`androidApp/build.gradle.kts`**
  - `signingConfigs.release` reads `KOD_KEYSTORE_PATH`, `KOD_KEYSTORE_PASSWORD`, `KOD_KEY_ALIAS` and `KOD_KEY_PASSWORD` from environment variables. If they are missing, `release` falls back to the debug key, so local `assembleRelease` still works.
  - `buildTypes.release` has `isMinifyEnabled = true` and `isShrinkResources = true`, with `proguard-rules.pro` keep rules for kotlinx.serialization `@Serializable` classes, Room, Ktor, supabase-kt and MapLibre.
  - Rule: if R8 problems aren't solved in about an hour of the phone test, set minify to false and note it in the README.
  - `versionName = "1.0.0"`, `versionCode = 1`.
- **`.github/workflows/release.yml`**
  - Runs on push of tag `v*`.
  - Checks that the tag equals `v` + versionName.
  - Writes `local.properties` from repo variables `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY` and `FIREBASE_API_KEY`/`_APPLICATION_ID`/`_PROJECT_ID`/`_SENDER_ID` (these are public client keys, so variables, not secrets).
  - Decodes secret `RELEASE_KEYSTORE_BASE64` to a file.
  - Runs `:shared:testAndroidHostTest :androidApp:assembleRelease`.
  - Renames the APK to `KodField-<version>.apk`.
  - Creates the GitHub Release with `gh release create` and `--generate-notes`.
- **User setup**
  - Create the keystore with `keytool -genkeypair` (the user types the passwords) and keep it outside the repo.
  - Add secrets `RELEASE_KEYSTORE_BASE64`, `KOD_KEYSTORE_PASSWORD`, `KOD_KEY_ALIAS` and `KOD_KEY_PASSWORD`.
  - Add the Firebase repo variables.
- **Upgrade warning.** The Moto has the debug build, so installing the release over it fails (different signature). Uninstall first.

## 5. Media and README
- **Screenshots**
  - Use the demo in English and in Spanish, through adb, saved as `docs/media/en/*.png` and `docs/media/es/*.png`.
  - Owner: dashboard, job detail, map, quote PDF, tracking page (taken in the phone's browser).
  - Worker: today's list, checklist and photos, signature, offline banner.
  - 8 per language. Strip the status bar with `adb shell settings put global sysui_demo_allowed 1` plus the demo-mode broadcasts (clock 10:00, full battery). Turn demo mode off afterwards.
- **Video shot list** (raw clips with `adb shell screenrecord --time-limit 30`, saved to `docs/media/raw/`, which is gitignored):
  1. Tap "Try the demo", then the dashboard fills in.
  2. The owner assigns a job, and the map shows it.
  3. Switch to worker view, then status "On the way", and the tracking page updates (second clip on the PC browser, recorded by the user).
  4. Airplane mode: tick the checklist, take a photo, sign. Reconnect, and it syncs.
  5. The report PDF opens, then share.
  6. Spanish UI flash.

  The user edits these into 60 seconds and uploads the result as a Release asset or to YouTube. The README links to it.
- **README.md, rewritten as a case study** (English, with a link to `README.es.md` in Spanish):
  - Hero screenshot plus "Download the APK" (latest release) and "Try the demo, no account needed".
  - Problem: small trade businesses run on WhatsApp and paper.
  - What I built: a feature table, the one from PLAN.md "What it proves", with screenshots.
  - How:
    - architecture diagram (Mermaid: app ↔ Room/outbox ↔ Supabase, Edge Functions, FCM, Pages);
    - offline sync rules;
    - RLS and pgTAP (count the assertions);
    - KMP/iOS status;
    - CI.
  - Running it yourself: setup moved from the current README.
  - Credits: Pexels photos, the bundled fonts, MapLibre/OSM.

---

## Files (main ones)
- **New**
  - `composeResources/values{,-es}/strings.xml`
  - `composeResources/font/*`
  - `DESIGN.md`
  - `ui/components/*`
  - `supabase/migrations/20261207000000_demo.sql`
  - `supabase/tests/demo_test.sql`
  - `supabase/functions/demo-cleanup/*`
  - `supabase/demo-assets/*`
  - `data/DemoSessions.kt`
  - `web/i18n.js`
  - `.github/workflows/release.yml`
  - `androidApp/proguard-rules.pro`
  - icon and splash resources
  - `README.es.md`
  - `docs/media/**`
- **Changed**
  - every `ui/*.kt`
  - `jobs/JobError.kt`, `JobStatus.kt`, `Schedule.kt`
  - `account/AccountError.kt`, `AccountViewModel.kt`
  - `data/AccountRepository.kt`
  - `pdf/*`
  - `push/PushText.kt`
  - `ui/Theme.kt`
  - `shared/build.gradle.kts`, `androidApp/build.gradle.kts`
  - the manifest
  - `supabase/config.jsonc`
  - `web/*`
  - `README.md`
  - CLAUDE.md "Where it stands"

## Verification
- **Build.** `.\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shared:compileCommonMainKotlinMetadata` is green.
- **CI is green:** android, database (with `demo_test.sql`) and ios.
- **Live DB:** `db push --dry-run`, then push after an OK. Check with a read-only query that `start_demo` exists and that the cron job is listed (`select * from cron.job`).
- **Phone test** (Moto, release APK from the tagged CI run, after uninstalling the debug build):
  1. Fresh install, Spanish device. "Probar la demo" opens a full dashboard in Spanish, with no push notifications arriving.
  2. Map: all pins show, and the time labels are readable.
  3. Open a past done job, then share the report PDF. It shows photos, signature and logo, and the labels are Spanish.
  4. Switch to worker view: Diego's 4 jobs today. Set "En camino"; the tracking link in the PC browser updates and is in the browser's language.
  5. Offline: tick, photo, sign, reconnect. It syncs. Switch to owner: the changes show, and there is a "done" push if the job was finished.
  6. Invites show "off in the demo". "Leave demo" goes back to the login.
  7. Switch the device to English, try a new demo: the data is in English with USD currency.
  8. Cleanup: set one test demo's `demo_expires_at` in the past (a live write: ask first), invoke the function with curl, then check with a read-only query that the company, its users and its files are gone.
  9. Old account: sign in as Agustin. The real data (Clima Sur Demo) is untouched and has no Demo chip.
- **"Done when."** Hand the APK link and README to someone who hasn't seen the app. They install it and finish the demo without help.
- **Finish.** Update the CLAUDE.md "Where it stands" section: M7 done, the demo setup outside the repo (anonymous sign-ins, vault `demo_cleanup_url`, function, keystore location, release secrets and variables).
