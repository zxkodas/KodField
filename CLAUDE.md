# Kod Field

Jobs app for small trade businesses (owner plans jobs, workers do them on site, offline too).
Kotlin Multiplatform + Compose Multiplatform + Supabase. Package `app.kod.field`, repo
zxkodas/KodField (public). PLAN.md has the full plan and milestones (M0–M8); read only the
milestone you're working on.

## Where it stands

- Done and pushed: M0–M7. M6 is the "M6:" commit plus two fixes (pgTAP test, service_role grants).
- Live database: all migrations through `20261207000000_demo.sql`. Edge Functions `push` and `demo-cleanup` are deployed.
- Demo data to keep: business "Clima Sur Demo" with a logo, client "Test client (M3)" (now has a map
  pin), finished jobs "Test: AC service (M3)" (quotes Q-0001 sent, Q-0002 with 25 items, Q-0003 with
  long text), "Test: Offline service (M4)" and "Test: Push (M6)", cancelled job "Test: Refused
  change" (owner Agustin, worker Walter). A stray business "YKEC-Q343" exists; ask before deleting it.
- M6 setup that lives outside the repo: Firebase project "kod-field" (keys in `local.properties`
  as `firebase.*`, push is off without them), Edge Function secrets `PUSH_WEBHOOK_SECRET` and
  `FCM_SERVICE_ACCOUNT`, vault entries `push_url` and `push_secret`, GitHub Pages from `web/`
  (repo variables `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`), and the Supabase Site URL set to
  the confirmed page. The webhook secret is also in `C:UsersAgustinsecrets`.
- The map uses the MapLibre Android SDK directly (not maplibre-compose). iOS has map, geocoding and
  push stubs until M8.
- M6 phone test done on the Moto (and checks from the PC): upgrade over M5, notification prompt, assigned
  push (app swiped away, tap opens the job), done push to the owner, geocoding and the "Couldn't
  place" message with Set pin, map pin and card, Navigate, tracking page live over broadcast, new
  tracking link, share sheet, sign-up confirmation page, offline share, offline map, and a status
  change made offline that synced on reconnect. The garbled pin time label was fixed in M7 (pins are drawn as bitmaps).
- Next: M8 (iOS app). M7 done: Spanish/English, the no-account demo, the redesign (DESIGN.md, `ui/components/`),
  app icon and splash, release build, README case study. Open: the 60-second video (raw clips not recorded yet;
  shot list in docs/M7-design.md part 5) and the full release phone test on the Moto.
- M7 setup outside the repo: anonymous sign-ins on, vault `demo_cleanup_url`, Edge Function `demo-cleanup` and
  its cron job; release keystore `C:\Users\Agustin\secrets\kodfield-release.jks` (alias `kodfield`, password in
  `kodfield-release-keystore.txt` next to it; back both up); repo secrets `RELEASE_KEYSTORE_BASE64`,
  `KOD_KEYSTORE_PASSWORD`, `KOD_KEY_PASSWORD`, `KOD_KEY_ALIAS`; repo variables `FIREBASE_*`. A `v*` tag runs
  `release.yml`, which publishes the signed APK. The Moto has the debug build: uninstall it before installing a release.
- Tested on two devices earlier: a queued change the server refuses, and real airplane mode (emulator).

Update this section when a milestone is pushed.

## Environment (Windows)

- PowerShell, or Git Bash for scripts. JDK 17: set `JAVA_HOME=C:\Users\Agustin\AppData\Local\jdk-17`.
- Use `.\gradlew.bat` and `npx.cmd` (plain `npx` is blocked). No Android Studio, emulator or Docker.
- Supabase keys are in `local.properties` (gitignored; never commit it).

## Commands

- Build and test: `.\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug`
  (add `:shared:compileCommonMainKotlinMetadata` to check shared code the way iOS sees it).
  Filter the output (`-q`, or `Select-String "^e:|FAIL|BUILD"`): it's long.
- Migrations: `npx.cmd supabase db push --remote` (`--dry-run` first). Read-only queries:
  `npx.cmd supabase db query --remote --read-only -f <file>` (multi-line SQL must go in a file).
- pgTAP tests (`supabase/tests`) only run in CI.
- CI jobs: android, database, ios (ios takes ~20 min). `gh run list`, then `gh run watch <id>` in
  the background.

## Rules

- Ask before `supabase db push` to the live database, and before deleting live data.
- Commit and push only when told. No AI co-author or attribution lines. After pushing, check CI.
- The user types all passwords and creates all accounts; leave password-manager prompts to them.

## Architecture

- `shared/src/commonMain/kotlin/app/kod/field/`
  - `data/JobsRepository.kt`: every Supabase call. Realtime on jobs, clients, members,
    checklist_items, photos, signatures, filtered by company_id.
  - `data/SyncEngine.kt`: lives as long as the app; sends the outbox (each job's changes in order,
    jobs in parallel), reloads the local copy, measures the server clock gap. `Offline` holds the
    database, photo files and engine.
  - `data/local/`: Room database (server copies, membership, outbox, photo_queue, meta), photo
    files in `filesDir/pending-photos`, platform pieces (expect/actual).
  - `jobs/Offline.kt`: queued `Change` types and the pure rules (apply queue on top of the server
    copy, lanes, error sorting, refused groups, clock). Unit-tested in `commonTest`.
  - `jobs/JobsViewModel.kt`: reads Room + queue; on-site actions are queued, job and client forms
    are online-only.
  - `ui/MainScreen.kt`: back stack of routes (`detail:`, `sign:`, `job:`, `client:`, `pin:`).
- Server rules: status only moves forward (done and cancelled are final, only owners cancel);
  ticks and signatures carry the time they were made and the newest wins; photo and checklist ids
  are made on the phone, so every queued call is safe to repeat. Errors are stable keys mapped in
  `jobs/JobError.kt`. RLS uses `can_see_job` / `can_work_on_job`.

## Testing on the phone (Moto G75, wireless adb)

- `adb devices` may list it twice (IP and mDNS): set `ANDROID_SERIAL=<ip:port>`.
- Install: `adb install -r androidApp/build/outputs/apk/debug/androidApp-debug.apk`.
- Read the screen with `tools/ui.sh` (texts with tap points), tap with `adb shell input tap x y`.
  Use `tools/shot.sh` only to check how something looks: screenshots cost far more than text.
- `adb shell input text` with parentheses needs inner quotes: `"'Test:%s(M4)'"` (`%s` is a space).
- Offline without losing adb: `tools/offline.sh on|off` (the phone; the API 34 emulator lacks
  those commands, use `adb shell cmd connectivity airplane-mode enable|disable` there).
- Emulator: AVD `kod34` (1080×2400 at 420 dpi, like the Moto), serial `emulator-5554`. Start it with
  `& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -avd kod34 -no-boot-anim -no-audio -gpu host`.
  With both connected, set `ANDROID_SERIAL` on every adb call. If its screenshots come back
  blank, restart it.
- In Git Bash, set `MSYS_NO_PATHCONV=1` for adb commands with `/sdcard/...` paths.

## Working on a milestone

- One session per milestone. Planning runs on the strongest model; a cheaper model executes.
- The planning session writes the approved design to `docs/<milestone>-design.md`: files to
  change, migrations, tests and the phone test steps, concrete enough to follow without
  re-deciding anything. The executing session follows it and asks when something doesn't fit.
- Before ending a milestone, update "Where it stands" above.

Handoff for a new session (fill in and paste):

```
Milestone: M5. Design: docs/M5-design.md (or: plan it first, wait for my OK).
Phone: adb at <ip:port>. Accounts: owner Agustin, worker Walter. Second device: yes/no.
CI: <green / what's pending>.
```
