# Kod Field

Jobs app for small trade businesses (owner plans jobs, workers do them on site, offline too).
Kotlin Multiplatform + Compose Multiplatform + Supabase. Package `app.kod.field`, repo
zxkodas/KodField (public). PLAN.md has the full plan and milestones (M0–M8); read only the
milestone you're working on.

## Where it stands

- Done and pushed: M0–M4. M4 (offline mode) is `bc2029d`.
- Live database: all migrations through `20261204000000_offline_sync.sql`.
- Demo data to keep: client "Test client (M3)", finished jobs "Test: AC service (M3)" and
  "Test: Offline service (M4)" (owner Agustin, worker Walter). A stray business "YKEC-Q343"
  exists; ask before deleting it.
- Next: M5 (quotes and PDF reports).
- Not tested yet: a queued change the server refuses (needs a second device), and real airplane
  mode (only the per-app block in `tools/offline.sh` was used).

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
  - `ui/MainScreen.kt`: back stack of routes (`detail:`, `sign:`, `job:`, `client:`).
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
- Offline without losing adb: `tools/offline.sh on|off`.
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
