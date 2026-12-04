<p align="center">
  <img src="docs/media/icon.png" width="96" alt="Kod Field icon">
</p>

<h1 align="center">Kod Field</h1>

<p align="center">
  <b>Plan jobs, do them on site, even offline.</b><br>
  A jobs app for small trade businesses: the owner plans the day, workers do the jobs from their phone, and the client gets a live tracking link and a PDF report.
</p>

<p align="center">
  <a href="https://github.com/zxkodas/KodField/releases/latest"><img src="https://img.shields.io/github/v/release/zxkodas/KodField?label=release&color=2A5BB5" alt="Latest release"></a>
  <a href="https://github.com/zxkodas/KodField/actions/workflows/ci.yml"><img src="https://github.com/zxkodas/KodField/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-34A853?logo=android&logoColor=white" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-Multiplatform-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin Multiplatform">
  <img src="https://img.shields.io/badge/Compose-Multiplatform-4285F4?logo=jetpackcompose&logoColor=white" alt="Compose Multiplatform">
  <img src="https://img.shields.io/badge/Supabase-Postgres%20%2B%20Realtime-3FCF8E?logo=supabase&logoColor=white" alt="Supabase">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT license"></a>
</p>

<p align="center">
  <a href="https://github.com/zxkodas/KodField/releases/latest"><b>Download the APK</b></a> ·
  <a href="#try-it-in-a-minute"><b>Try the demo</b></a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="README.es.md">Español</a>
</p>

<p align="center">
  <img src="docs/media/en/01-jobs-list.png" width="240" alt="Owner dashboard: today's jobs with status chips and the now line">
  <img src="docs/media/en/14-worker-today.png" width="240" alt="Worker's day: the current job outlined with its next step">
  <img src="docs/media/en/03-job-detail.png" width="240" alt="Job detail: time, status track, client and checklist">
</p>

## Try it in a minute

1. Download `KodField-x.y.z.apk` from the [latest release](https://github.com/zxkodas/KodField/releases/latest) and open it on an Android phone (allow installs from your browser if asked).
2. Open Kod Field and tap **Try the demo**. No account, no email.
3. You're the owner of a sample business with a full day of jobs. Open the **Team** tab and tap **Switch to worker view** to see the same day from the technician's side.

The demo is yours alone and is deleted after a week.

## The problem

Small HVAC, plumbing and electrical businesses run on WhatsApp and paper. The owner doesn't know where the day stands, workers retype the same details, the client keeps asking "when are you coming?", and the proof of work (photos, signature, what was done) gets lost in a chat.

## What I built

| Clients ask for | Kod Field shows it with |
| --- | --- |
| Login, accounts, roles | Owner and worker roles, invite codes, a no-account demo |
| "My data in the cloud" | Supabase Postgres with row-level security per company |
| Live updates | Status changes show on every phone within seconds (Realtime) |
| Works with bad signal | Full offline mode: changes queue on the phone and sync later |
| Camera, photos, files | Before/after photos uploaded to storage, even when taken offline |
| Documents | PDF quotes and job reports, shared via WhatsApp or email |
| Notifications | Push when a job is assigned or finished (FCM) |
| Maps | Today's jobs on a map, directions to the next one |
| Android **and** iOS | One Kotlin Multiplatform codebase; CI builds the iOS side |
| A web part | A live tracking page for the end client |
| Two languages | English and Spanish throughout: app, PDFs, push, web |

<p>
  <img src="docs/media/en/02-jobs-map.png" width="200" alt="Map of today's jobs, pins coloured by status">
  <img src="docs/media/en/06-evidence.png" width="200" alt="Before and after photos and the client's signature">
  <img src="docs/media/en/07-signature.png" width="200" alt="The client signs on the phone">
  <img src="docs/media/en/01-jobs-list-dark.png" width="200" alt="Dark theme">
</p>

## How it works

```mermaid
flowchart LR
  subgraph Phone["Android app (Kotlin Multiplatform + Compose)"]
    UI[Compose UI] --> VM[ViewModels]
    VM --> Room[(Room: server copy + outbox)]
    Room <--> Sync[SyncEngine]
  end
  Sync <-->|REST + Realtime| SB[(Supabase Postgres + RLS)]
  Sync -->|photos| ST[Supabase Storage]
  SB -->|webhook| EF[Edge Function: push]
  EF --> FCM[Firebase Cloud Messaging] --> Phone
  SB -->|broadcast| Web[Tracking page on GitHub Pages]
  Cron[pg_cron] --> Clean[Edge Function: demo-cleanup] --> SB
```

- **Offline first.** Every on-site action (status, checklist tick, photo, signature) is written to a local outbox and shown at once. The sync engine sends each job's changes in order and different jobs in parallel. IDs are made on the phone, so every call is safe to repeat; ticks and signatures carry the time they were made and the newest wins. If the server refuses a change (say the owner cancelled the job meanwhile), the app shows exactly what was refused and why.
- **Security in the database.** Row-level security decides what each person can see and change: workers only touch their own jobs, status only moves forward, only owners cancel. 331 pgTAP assertions test these rules in CI.
- **Kotlin Multiplatform.** All logic and UI live in `shared/`; the Android app is a thin wrapper. The iOS framework compiles in CI; the iOS app itself, with its map and push, is the next milestone.
- **CI.** Every push runs the shared unit tests and builds the APK, runs the pgTAP security tests against a local Supabase, and compiles the iOS target. A `v*` tag builds a signed, R8-shrunk release APK and publishes it.

## Design

The visual system: Material 3 with a single blue accent, Atkinson Hyperlegible Next for legibility in sunlight, five status colours used the same way in the list, map, PDFs and tracking page, and a "now" line that turns the job list into a day.

## Running it yourself

### Backend setup (Supabase)

1. Create a free project at [supabase.com](https://supabase.com) (a region close to your users, e.g. São Paulo).
2. In the project, open **Project Settings → API Keys** and add the project URL and the publishable key to `local.properties` (never commit it):

   ```properties
   supabase.url=https://<project-ref>.supabase.co
   supabase.publishableKey=sb_publishable_...
   ```

3. Apply the database schema from this folder. In PowerShell use `npx.cmd`, because the default script policy blocks `npx`; `--remote` makes the push go to the online project instead of a local one:

   ```powershell
   npx.cmd supabase login
   npx.cmd supabase link --project-ref <project-ref>
   npx.cmd supabase db push --remote
   ```

4. For demos, you can turn off **Authentication → Sign In / Providers → Email → Confirm email** so new accounts can sign in right away. With it on, the app asks people to open the confirmation link first.

Without step 2 the app builds and shows a "No backend configured" screen.

### Build and test

Needs JDK 17+ and the Android SDK with compile SDK 37.2 (`local.properties` points at it).

```powershell
.\gradlew.bat :androidApp:assembleDebug      # APK -> androidApp\build\outputs\apk\debug\
.\gradlew.bat :shared:testAndroidHostTest    # shared unit tests
adb install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

On macOS or Linux use `./gradlew`. iOS targets are skipped on Windows and Linux.

The database security tests need Docker: `npx.cmd supabase db start`, then `npx.cmd supabase test db`. CI runs them on every push.

### CI

`.github/workflows/ci.yml`, on every push to `main` and every pull request:

- **android**: runs the shared unit tests and builds the APK
- **database**: starts a local Supabase database and runs the security tests
- **ios**: compiles the shared code for the iOS simulator on macOS

## Credits

- Typeface: [Atkinson Hyperlegible Next](https://www.brailleinstitute.org/freefont/), SIL Open Font License (`licenses/`).
- Icons: [Material Symbols](https://fonts.google.com/icons), Apache 2.0.
- Maps: [MapLibre](https://maplibre.org/), tiles from [OpenFreeMap](https://openfreemap.org/), data © OpenStreetMap contributors.
- Demo photos: [Pexels](https://www.pexels.com/), listed in [supabase/demo-assets/CREDITS.md](supabase/demo-assets/CREDITS.md).

## License

MIT, see [LICENSE](LICENSE). The bundled font and icons keep their own licenses (listed above).
