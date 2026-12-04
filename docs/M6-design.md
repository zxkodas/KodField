# M6 design: push notifications, tracking link, map, email-confirmed page

## Context

M6 from PLAN.md: Android push when a job is assigned or done, a client tracking page that updates live, a map of today's jobs, and an "email confirmed" page with Supabase's Site URL pointed at it.
*Done when:* a test client gets the link and sees it update.
M0–M5 are pushed. CI for M5 (c202b33) failed in the **ios** job: `PdfPlatform.ios.kt:148 Unresolved reference 'popoverPresentationController'`. That gets fixed first.

Decisions made with Agustin (2026-12-03):
- **Hosting:** GitHub Pages from `web/` in the repo, deployed by a GitHub Actions job. Tracking URL `https://zxkodas.github.io/KodField/track/#<token>`; email page `https://zxkodas.github.io/KodField/confirmed/`.
- **Tracking page shows:** company name, phone and logo; job title; time window; status as steps; the technician's first name. Once done: finish time, checklist done/total, "Signed by <name>". No address, photos, prices or description.
- **Map:** MapLibre (maplibre-compose) with OpenFreeMap tiles (no key). Addresses are geocoded on the owner's phone with the platform geocoder when a client is saved, stored in `clients.latitude/longitude` (the columns and grants already exist). The owner can move the pin.
- **Link rules:** the owner and the assigned worker can share it. It stops working 30 days after the job is done or cancelled. The owner can make a new link, which turns off the old one.
- **Push:** Firebase Cloud Messaging HTTP v1. A database trigger calls a Supabase Edge Function through `pg_net`, and the function sends to FCM. Agustin creates the Firebase project and all keys.
- **iOS now:** everything compiles in CI. Share-link works through the system share sheet. The map, the pin picker and geocoding are stubs that say "Map comes on iPhone later", and there is no push (not in v1, it needs the paid Apple account). M8 adds the iOS map and geocoder.

What already exists: `jobs.tracking_token` (32 hex characters, unique, random default); `clients.latitude/longitude` with a range check and insert/update grants; `ContactLinks.maps(address)`; a `presentShareSheet` on iOS; `generateSupabaseConfig` in `shared/build.gradle.kts`, which turns `local.properties` into a generated Kotlin object.

## 0. Fix the M5 iOS build

`shared/src/iosMain/.../pdf/PdfPlatform.ios.kt`: add `import platform.UIKit.popoverPresentationController` (in Kotlin/Native it's an extension property from a category). If CI still can't resolve it, delete line 148 (it only matters on iPad; that check moves to M8). Make `presentShareSheet(items: List<Any>)` take generic items so `shareText` (section 4) can reuse it, and move it to `iosMain/.../ShareSheet.ios.kt`.

## 1. Database: `supabase/migrations/20261206000000_push_tracking.sql`

Header comment lists the rules and the new error keys (same style as earlier migrations). `create extension if not exists pg_net with schema extensions;`

**Jobs:**
- `closed_at timestamptz`, set by a `jobs_closed_at` BEFORE UPDATE trigger when status becomes `done` or `cancelled` (`clock_timestamp()`). Backfill: `update jobs set closed_at = updated_at where status in ('done','cancelled')`.
- `new_tracking_link(job_id uuid) returns text`: owners of the job's company only (`not_owner` / `job_not_found`); sets `tracking_token = encode(extensions.gen_random_bytes(16),'hex')` and returns it.

**Tracking read** `public.track_job(token text) returns jsonb`, security definer, `set search_path = ''`, **granted to anon and authenticated**:
- `token !~ '^[0-9a-f]{32}$'` → null. No match → null. `closed_at < now() - interval '30 days'` → null.
- Returns `{company:{name, phone, logo_path}, job:{title, status, start, end, closed_at}, technician: first word of the member's display_name or null, checklist:{done,total} | null, signature:{signer_name, signed_at} | null}`. Checklist and signature only when the status is `done`.
- **Logo:** `update storage.buckets set public = true where id = 'company-logos'`, so the page can show `<url>/storage/v1/object/public/company-logos/<logo_path>`. The path contains a random uuid, and logos already go out on every quote. The app keeps using authenticated downloads.

**Live updates (broadcast):** `private.broadcast_tracking(job_id uuid)` calls `realtime.send('{}'::jsonb, 'changed', 'track:' || token, false)` inside `begin … exception when others then null; end`, so a broadcast never blocks a write. AFTER triggers call it: jobs (update of status, scheduled_start, scheduled_end, assigned_to, title, tracking_token, using the OLD token when the token changes), checklist_items (insert/update/delete), signatures (insert/update). The payload is empty; the page fetches again through `track_job`. The topic is only as secret as the token.

**Push tokens:**
```sql
create table public.push_tokens (
  token text primary key constraint invalid_push_token check (char_length(token) between 20 and 4096),
  user_id uuid not null references auth.users (id) on delete cascade,
  company_id uuid not null references public.companies (id) on delete cascade,
  platform text not null default 'android' constraint invalid_platform check (platform in ('android','ios')),
  updated_at timestamptz not null default now()
);
```
RLS on, no grants to anon or authenticated (only the functions below and the service role touch it). Index `(company_id)`, `(user_id)`.
- `save_push_token(token text)`: `not_signed_in` / `no_company`; upsert on token setting user_id = `auth.uid()`, company = `my_company_id()`, `updated_at = now()`. A phone that switches accounts moves its token.
- `delete_push_token(token text)`: deletes only where `user_id = auth.uid()`.

**Push trigger:** `private.queue_push()` AFTER INSERT OR UPDATE OF assigned_to, status ON jobs, security definer:
- event `assigned`: insert with `assigned_to` not null, or `assigned_to` changed to a non-null value, while status is not done/cancelled. Recipient: that worker.
- event `done`: status changed to `done`. Recipients: the company's owners.
- The actor (`auth.uid()`) is never notified about their own action.
- Reads `push_url` and `push_secret` from `vault.decrypted_secrets`. If either is missing, it returns without doing anything (CI, local, tests without secrets).
- `perform net.http_post(url := …, body := jsonb_build_object('job_id', id, 'event', e, 'actor', auth.uid()), headers := jsonb_build_object('Content-Type','application/json','Authorization','Bearer ' || secret))`. pg_net sends after commit, so a rolled-back change sends nothing, and an offline change that syncs later notifies when it arrives.

New error keys: `invalid_push_token` (the others are reused).

## 2. Edge Function: `supabase/functions/push/index.ts` (Deno)

- `supabase/config.jsonc`: `functions.push.verify_jwt = false` (the function checks its own secret). Also set the local `auth.site_url` to the confirmed page and add it to `additional_redirect_urls`, so the files match the live settings.
- Checks `Authorization: Bearer ${PUSH_WEBHOOK_SECRET}` (constant-time compare) → 401 otherwise.
- `npm:@supabase/supabase-js@2` (pinned exact) with `SUPABASE_URL` + `SUPABASE_SERVICE_ROLE_KEY` (provided by the platform): reads the job (title, scheduled_start/end, company_id, assigned_to, status) and the worker's display name. Recipients' tokens come from `push_tokens`: `assigned` → tokens of `assigned_to`; `done` → tokens of the company's owners. The actor is dropped from both.
- FCM auth: secret `FCM_SERVICE_ACCOUNT` (the service-account JSON). An RS256 JWT is signed with `npm:jose` (pinned) and exchanged at `https://oauth2.googleapis.com/token` for scope `https://www.googleapis.com/auth/firebase.messaging`. The token is cached in module scope until 5 minutes before it expires.
- Sends one **data-only** message per token to `https://fcm.googleapis.com/v1/projects/${project_id}/messages:send`: `{message:{token, android:{priority:"HIGH"}, data:{kind, job_id, title, start, end, worker}}}`. The phone writes the text in its own time zone and language. A 404, or `UNREGISTERED` / `INVALID_ARGUMENT` about the token, deletes that row. Responds `{sent, removed}`.
- Logic that can be tested without Deno lives in `supabase/functions/push/logic.ts` (`recipients(event, job, owners, actor)`, `fcmBody(...)`), with `logic_test.ts` for `deno test` if Deno is on the PATH; otherwise it's checked in the phone test.

## 3. Android push

**Config:** `local.properties` gets `firebase.apiKey`, `firebase.applicationId`, `firebase.projectId`, `firebase.senderId` (Agustin copies them from the Firebase console). `generateSupabaseConfig` also writes them to the generated object (`FirebaseConfig`, with `enabled = apiKey.isNotEmpty()`). No `google-services.json`, no google-services plugin. CI builds with Firebase off.

**Dependencies** (latest stable, pinned in `libs.versions.toml`): `firebase-bom` + `firebase-messaging` in shared `androidMain` and `androidApp`.

**androidApp:**
- `KodFieldApp : Application` (manifest `android:name`): if `FirebaseConfig.enabled`, `FirebaseApp.initializeApp(this, FirebaseOptions.Builder()…build())`. Creates the notification channel `jobs` ("Jobs", importance high).
- `PushService : FirebaseMessagingService`: `onMessageReceived` builds the notification from `data` with `PushText.of(kind, title, start, end, worker, zone)` (commonMain, below) and posts it with a `PendingIntent` to `MainActivity` carrying extra `job_id` (request code = job id hash, `FLAG_IMMUTABLE`). `onNewToken` → if signed in, `JobsRepository.savePushToken(token)` in a short coroutine (errors ignored).
- Manifest: `POST_NOTIFICATIONS` permission, the service with the `com.google.firebase.MESSAGING_EVENT` filter, `exported=false`.
- `MainActivity`: reads `job_id` in `onCreate` and `onNewIntent` → `OpenRequests.openJob.value = id`.

**Shared:**
- `push/Push.kt`: `expect object PushPlatform { val available: Boolean; suspend fun token(): String? }`. Android: Firebase enabled + `FirebaseMessaging.getInstance().token.await()`. iOS: false/null.
- `push/PushText.kt` (commonMain, unit-tested): `assigned` → "New job: <title>" / "<Today|Tomorrow|3 Dec>, 09:00–11:00"; `done` → "Job done: <title>" / "Finished by <worker>". Reuses `Schedule.dayLabel` and the time formatting.
- `OpenRequests` (commonMain object, `MutableStateFlow<String?>`): `MainScreen` collects it, pushes `detail:<id>` and clears it.
- `JobsRepository`: `savePushToken(token)`, `deletePushToken(token)` (RPCs).
- `JobsViewModel` (or the account view model, whichever owns sign-in state): once the membership is known and `PushPlatform.available`, register the token (once per app start). Sign-out calls `deletePushToken` first, best effort, with a 3 s timeout.
- `@Composable expect fun NotificationPermissionEffect()`: Android 13+ asks once (remembered in `meta` key `notif_asked`) when the main screen first shows and push is available. iOS: no-op.

## 4. Tracking link in the app

- Room **version 2** with `@AutoMigration(from = 1, to = 2)`: `JobEntity.trackingToken: String?`, `ClientEntity.latitude: Double?`, `longitude: Double?`. Commit the generated `shared/schemas/.../2.json`. The outbox keeps its rows across the upgrade. The repository's selects and the Kotlin `Job`/`Client` models carry the new fields.
- `jobs/ContactLinks.kt`: `TRACKING_BASE = "https://zxkodas.github.io/KodField/track/#"`, `tracking(token)`, `navigate(lat, lng)` = `https://www.google.com/maps/dir/?api=1&destination=lat,lng`, and `trackingMessage(clientName, companyName, link)` ("Hi Laura, you can follow your visit from Clima Sur here: …").
- `expect fun shareText(text: String)` (Android: `ACTION_SEND` text/plain in a chooser, `FLAG_ACTIVITY_NEW_TASK`; iOS: the share sheet).
- `ui/JobDetail.kt`: "Share tracking link" button for the owner and the assigned worker (works offline from the local copy). Owners also get "New tracking link" (confirm: "The old link will stop working"; online only, reloads after).

## 5. Map and geocoding

**Shared (commonMain):**
- `map/MapModel.kt` (unit-tested): `LatLng`, `MapPin(jobId, title, window, clientName, workerName, status, position)`, `MapPins.forDay(state, day, zone): Pair<List<MapPin>, List<Job>>` (pins and jobs whose client has no position; cancelled jobs left out), `bounds(pins)` with padding, a default centre (Buenos Aires) when there are no pins.
- `expect val mapsAvailable: Boolean`; `@Composable expect fun JobsMap(pins, selected, onSelect, modifier)`; `@Composable expect fun PinPicker(start: LatLng?, onPick: (LatLng) -> Unit, modifier)`; `expect suspend fun geocode(address: String): LatLng?`.
- iOS actuals: `false`, a centred "Map comes on iPhone later" text, the same for the picker, `null`.

**Android actuals (`androidMain`, maplibre-compose only here, so iOS linking is unaffected):**
- `org.maplibre.compose:maplibre-compose` (latest stable, 0.20.0 at planning time; pin it). Style `https://tiles.openfreemap.org/styles/liberty`. Attribution stays visible (OpenFreeMap, OpenMapTiles, OpenStreetMap contributors).
- `JobsMap`: camera fits `bounds` on first show; a circle layer coloured by status (same colours as the status chips) with the job's start time as a label; a tap selects a pin. If maplibre-compose's API gives trouble, fall back to the MapLibre Android SDK in an `AndroidView`, keeping the same expect signature.
- `PinPicker`: a centred crosshair over the map; "Use this spot" returns the camera target.
- `geocode`: `android.location.Geocoder(context, Locale.getDefault())`. API 33+ uses the listener `getFromLocationName(address, 1, listener)`, older the blocking call on `Dispatchers.IO`. `Geocoder.isPresent()` false, an exception, or no result → null. 8 s timeout.

**Screens:**
- `ui/JobsScreen.kt`: when `mapsAvailable`, a "List | Map" segmented button. Map shows today's jobs (owner: all; worker: theirs, already filtered by RLS). Tapping a pin shows a bottom card: title, time window, client, worker (owner only), "Open job" → `detail:<id>`, "Navigate" → `ContactLinks.navigate`. Under the map: "Not on the map: N" (tap → list of those jobs). Offline: the map shows cached tiles and a small "Map needs internet" note when nothing loads.
- `ui/ClientsScreen.kt` (editor): on save, if the address changed or there's no position, `geocode(address)` first; a result goes into `ClientDraft.latitude/longitude`. If it fails, save anyway and show "Couldn't place this address on the map. You can set the pin." A "Location" row: "On the map" / "Not on the map" and a "Set pin" button for saved clients (`pin:<client id>` route, online only, saves coordinates through `updateClient`).
- `ui/MainScreen.kt`: route `pin:<client id>`.
- `JobDetail` "Open in Maps" keeps using the address. With a position, it uses `navigate(lat,lng)` instead.

## 6. Web pages (`web/`, GitHub Pages)

- `web/index.html`: a one-line page linking to the repo (Pages needs a root).
- `web/track/index.html` + `web/track/track.js` + `web/style.css`: no build step. `@supabase/supabase-js` pinned exact from jsDelivr (`+esm`).
  - Token from `location.hash`. `rpc('track_job', {token})`. A null result shows "This link isn't valid anymore. Ask the business for a new one."
  - Shows the logo (if any), company name, `tel:` link, job title, the time window in the browser's time zone (`Intl.DateTimeFormat`), technician first name, and four steps (Scheduled, On the way, In progress, Done) with the current one highlighted. Cancelled shows "This visit was cancelled." Done shows the finish time, "Checklist: 5 of 5 done" and "Signed by Laura on 3 Dec, 14:32".
  - Live: `channel('track:' + token).on('broadcast', {event:'changed'}, refetch).subscribe()`; refetches are debounced 500 ms. Also refetches every 60 s, on `visibilitychange` to visible, and on `online`. "Updated 14:32" footer.
  - Spanish or English from `navigator.language` (a small dictionary in `track.js`). Phone-first layout, readable at 360 px.
  - No `referrer` leak: `<meta name="referrer" content="no-referrer">`. The token stays in the fragment, so it's never sent to GitHub's servers.
- `web/confirmed/index.html`: "Email confirmed. Go back to Kod Field and sign in." When the URL has `error`/`error_description` (in the query or the hash): "This link has expired or was already used. Open Kod Field and sign in; if it says your email isn't confirmed, sign up again for a new link." The page clears the hash with `history.replaceState` and never uses the tokens.
- `web/config.js` is **generated in the workflow** from the repo variables `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` (the publishable key is meant for browsers; RLS and `track_job` guard the data). For a local check, a gitignored `web/config.local.js` is loaded when present.
- `.github/workflows/pages.yml`: on push to `main` touching `web/**` (plus manual dispatch): write `config.js`, `actions/upload-pages-artifact`, `actions/deploy-pages`; permissions `pages: write`, `id-token: write`.
- `AccountRepository.signUp`: pass `redirectUrl = "https://zxkodas.github.io/KodField/confirmed/"` (the supabase-kt `signUpWith(Email, redirectUrl = …)` parameter).

## 7. Steps only Agustin does (the session stops and asks)

1. **Firebase:** create the project "Kod Field", add the Android app `app.kod.field`, copy the four values into `local.properties`. Project settings → Service accounts → generate a key (JSON), save it **outside the repo**.
2. **Secrets:** pick a long random `PUSH_WEBHOOK_SECRET` and run `npx.cmd supabase secrets set PUSH_WEBHOOK_SECRET=… FCM_SERVICE_ACCOUNT="$(cat <json>)"`. Then, in the SQL editor: `select vault.create_secret('https://<ref>.supabase.co/functions/v1/push','push_url'); select vault.create_secret('<same secret>','push_secret');`
3. **GitHub:** Settings → Pages → Source "GitHub Actions"; `gh variable set SUPABASE_URL` and `gh variable set SUPABASE_PUBLISHABLE_KEY`.
4. **Supabase dashboard:** Authentication → URL Configuration: Site URL `https://zxkodas.github.io/KodField/confirmed/`, add the same to Redirect URLs. Realtime settings: public channels allowed (the default).
5. Approve `supabase db push --remote` (after `--dry-run`) and `npx.cmd supabase functions deploy push --no-verify-jwt`.

## 8. Tests

- **commonTest:** `PushTextTest` (assigned/done text, today/tomorrow/date, time zone), `MapModelTest` (pins only for the day and with positions, cancelled left out, "not on map" list, bounds and padding, a single pin, none → default), `ContactLinksTest` additions (tracking, navigate, message), `JobError` key for `invalid_push_token`.
- **pgTAP `supabase/tests/push_tracking_test.sql`** (fixtures like `quotes_test.sql`):
  - `track_job` as anon: wrong or malformed token → null; the right token → title, status, first name; the JSON has no `address`, `description`, client `phone` or `tracking_token` keys; checklist/signature null until done, then present.
  - After done with `closed_at` 31 days back → null.
  - `new_tracking_link`: a worker gets `not_owner`; for the owner the old token → null and the new one works.
  - anon can't select `jobs` or `push_tokens`.
  - `save_push_token` sets user and company; the same token from user B moves to B; `delete_push_token` by another user removes nothing; authenticated can't select `push_tokens`.
  - Without vault secrets, assigning and finishing a job works and queues nothing. With test vault secrets: assigning queues one `net.http_request_queue` row with event `assigned`, finishing queues `done`, the actor's own change has `actor` set, an unrelated edit (title) queues nothing.
  - `closed_at` is set on done/cancelled.
- **Room:** a host test that opens a v1 database file and migrates it to v2 (`MigrationTestHelper` if it works on the KMP host target; otherwise the phone install over the M5 build is the check, step 10.2).
- Build: `.\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shared:compileCommonMainKotlinMetadata`.

## 9. Phone test (Moto G75 + emulator-5554)

First check the emulator has Google Play services (`adb -s emulator-5554 shell pm list packages com.google.android.gms`). If it doesn't, every push is checked on the Moto, switching accounts on it.
1. Install the M6 APK **over** the M5 one on the Moto (no uninstall): queued changes and the local copy survive the v1→v2 upgrade, and the app opens on the same jobs.
2. Notification permission prompt appears once. Moto signed in as Walter, emulator as Agustin.
3. Agustin assigns a new job "Test: Push (M6)" for today to Walter → Walter's phone gets "New job: Test: Push (M6)" within ~10 s, app in the background **and** swiped away. Tap → opens that job.
4. Walter moves it to done (with a signature) → Agustin's device gets "Job done… Finished by Walter" (switch accounts on the Moto if the emulator has no Play services). Agustin doesn't get a notification for his own changes.
5. Edit "Test client (M3)" with a real address (e.g. "Av. Corrientes 1234, CABA") → saved "On the map". A nonsense address → the "Couldn't place" message, then Set pin works.
6. Jobs → Map: today's jobs as pins coloured by status; a tap shows the card; Navigate opens Google Maps directions; "Not on the map" counts right.
7. **Done-when:** Walter shares the tracking link of a scheduled job (the share sheet shows WhatsApp; also copy it) and opens it in Chrome on the PC (the "test client"). Walter taps On the way → In progress → ticks a checklist item → done: the page updates within a few seconds each time, without reloading. Done shows checklist and signature; no address or prices anywhere in the page source or the network response.
8. Agustin taps "New tracking link" → the old page shows "isn't valid anymore" on its next refresh; the new link works.
9. Sign up a new test email (Agustin types it) → the confirmation link opens the "Email confirmed" page; opening it a second time shows the expired message. Sign in works.
10. Offline (`tools/offline.sh on`): Share tracking link still works; the map shows cached tiles or the note; a status change made offline sends its push and updates the tracking page after `tools/offline.sh off`.
11. iOS: CI ios job green.

## Order of work and models

Planning ran on Opus 5.5 (this design). Agustin asked for cheaper models wherever possible: **Haiku 5.5** for mechanical steps, **Sonnet 5.5** for the rest, and Opus 5.5 only as the listed escalation. A step's model is picked when its session starts. Consecutive steps on the same model run in one session.

| # | Step | Model |
| --- | --- | --- |
| 1 | Save this design as `docs/M6-design.md`; fix the iOS import (section 0); commit and push when Agustin says; `gh run watch` in the background | Haiku 5.5; Sonnet 5.5 if the ios job still fails |
| 2 | Migration + pgTAP test (section 1, 8) | Sonnet 5.5; Opus 5.5 if the pg_net/vault or broadcast tests still fail after two tries |
| 3 | Edge Function `push` + `logic.ts` (section 2) | Sonnet 5.5 |
| 4 | Room v2 + models + repository fields + tracking link UI + `shareText` (section 4) | Sonnet 5.5 |
| 5 | `PushText`, `OpenRequests`, Firebase config generation, `KodFieldApp`, `PushService`, permission effect (section 3) | Sonnet 5.5 |
| 6 | Map model + tests, Android map/picker/geocoder, Jobs map view, client location, `pin:` route, iOS stubs (section 5) | Sonnet 5.5; Opus 5.5 if maplibre-compose won't build or render after two tries |
| 7 | Web pages, `pages.yml`, `signUp` redirect (section 6) | Haiku 5.5 for the confirmed page, `index.html` and the workflow; Sonnet 5.5 for `track.js` |
| 8 | Build + tests locally; commit and push when Agustin says; watch CI | Haiku 5.5 (watching); Sonnet 5.5 for any fix; Opus 5.5 if the ios job fails twice on this code |
| 9 | Agustin's setup (section 7), then `db push --remote` (`--dry-run` first) and `functions deploy`, each after asking | Haiku 5.5 (runs commands, waits for Agustin) |
| 10 | Phone test (section 9) and the fixes it finds | Sonnet 5.5 (needs Agustin, the phone and the emulator) |
| 11 | Update CLAUDE.md "Where it stands" (M6 done, migrations through `20261206000000_push_tracking.sql`, the test job "Test: Push (M6)", Firebase/Pages/vault setup notes) | Haiku 5.5 |

When a step hits its escalation condition, the session stops, says what failed and what it tried, and Agustin opens a session on the next model for that step only.
