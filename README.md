# Kod Field

A jobs app for small trade businesses: the owner plans and assigns jobs, workers do them on site from their phone (even offline), and the end client gets a tracking link and a report. Android and iOS from one Kotlin codebase.

Status: **M2, jobs.** Owners add clients, schedule jobs and assign them; workers see their own jobs and move them along (on the way, in progress, done). Every phone updates live through Supabase Realtime. Accounts, invite codes and the team come from M1. The full plan is in [PLAN.md](PLAN.md).

## Layout

| Path | What |
| --- | --- |
| `shared/` | Kotlin Multiplatform module: all app code and UI (Compose Multiplatform), for Android and iOS |
| `androidApp/` | The Android app: just `MainActivity`, which shows `App()` from `shared` |
| `iosApp/` | The Xcode wrapper for iOS. Not created yet (M8); CI already compiles `shared` for iOS |
| `supabase/migrations/` | Database schema and row-level security rules |
| `supabase/tests/` | Database security tests (pgTAP) |

## Backend setup (Supabase)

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

## Build and test

Needs JDK 17+ and the Android SDK with compile SDK 37.2 (`local.properties` points at it).

```powershell
.\gradlew.bat :androidApp:assembleDebug      # APK -> androidApp\build\outputs\apk\debug\
.\gradlew.bat :shared:testAndroidHostTest    # shared unit tests
adb install -r androidApp\build\outputs\apk\debug\androidApp-debug.apk
```

On macOS or Linux use `./gradlew`. iOS targets are skipped on Windows and Linux.

The database security tests need Docker: `npx.cmd supabase db start`, then `npx.cmd supabase test db`. CI runs them on every push.

## CI

`.github/workflows/ci.yml`, on every push to `main` and every pull request:

- **android**: runs the shared unit tests and builds the APK
- **database**: starts a local Supabase database and runs the security tests
- **ios**: compiles the shared code for the iOS simulator on macOS
