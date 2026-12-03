# Kod Field: plan

Working name. Package `app.kod.field`, following the Kod family rule ("Kod <Name>", never a bare K).

A jobs app for small trade businesses: plumbers, electricians, AC installers, cleaners. The owner plans and assigns jobs; workers do them on site from their phone, even without signal; the end client gets a link that shows when the technician is on the way, plus a report when the job is done.

It's a portfolio piece. Every feature is there because clients ask for it in real app projects.

## What it proves to a client

| Client asks for | Shown by |
| --- | --- |
| Login, accounts, roles | Owner and worker roles, invite codes |
| A backend, "my data in the cloud" | Supabase database with per-company security |
| Live updates | Job status changes appear on other phones within seconds |
| Works with bad signal | Full offline mode with sync |
| Camera, photos, files | Before/after photos uploaded to storage |
| Documents | PDF quotes and job reports, shared via WhatsApp or email |
| Notifications | Push when a job is assigned or finished (Android) |
| Maps | Today's jobs on a map, "navigate there" |
| Android **and** iOS | One Kotlin codebase, iOS build shown in the simulator |
| A web part | Tracking page for the end client |

## Version 1 scope

**Owner**
- Create the company, invite workers with a code
- Clients: name, phone, address
- Jobs: create, schedule, assign, edit; status flow `scheduled → on the way → in progress → done` (or `cancelled`)
- Dashboard: today, by status, by worker, updating live
- Quotes: line items, total, PDF to share
- Job report PDF: checklist, photos, signature

**Worker**
- Today's jobs as a list and on a map
- Job detail: call the client, open the address in Maps, change the status
- Checklist, before/after photos, client signature on screen, notes
- All of it works offline and syncs later

**End client** (no app)
- Tracking link: job status, technician's name, time window; report when done

**Not in v1:** payments, tax invoices (ARCA e-invoicing), live GPS tracking, iOS push notifications (they need the paid Apple account), a web admin panel. The web admin panel is a good later add-on to show website skills.

## Stack

Built on what Kod Weather already uses (Ktor, kotlinx.serialization, coroutines, Material 3), so most of it is familiar.

| Part | Choice | Why |
| --- | --- | --- |
| App | Kotlin Multiplatform + Compose Multiplatform, shared UI | One codebase for Android and iOS |
| Backend | Supabase: Postgres, Auth, Realtime, Storage, Edge Functions | Its Kotlin client (`supabase-kt`) works on both platforms and uses Ktor underneath. Free tier is enough |
| Local database | Room (multiplatform) | Offline mode; Room is also a skill Android clients ask for |
| Navigation and dependency injection | Compose Multiplatform navigation, Koin | Both support multiplatform |
| Photos | FileKit (camera, gallery, compression) and Coil to show them, files in a private Storage bucket | Camera and gallery on both; picked in M3 |
| Signature | Drawn on a Compose `Canvas`, saved as SVG-style path data in the database | Shared code, no library; small, and sharp in the PDF report |
| PDF | Per platform: `PdfDocument` on Android, `UIGraphicsPDFRenderer` on iOS | Neither has a shared PDF API |
| Map | Decide in M6: MapLibre for Compose, or an "open in Maps" button only | Avoid a Google Maps API key if we can |
| Push | Firebase Cloud Messaging (Android only in v1), sent by a Supabase Edge Function | |
| Tracking page | Small web page reading one job by its secret token | Doubles as a website sample |
| Strings | Spanish and English | Sell to both markets |

Pin versions at setup to the latest stable releases and record them in `gradle/libs.versions.toml`, the same as Kod Weather.

## Data model (first draft)

- `companies`: id, name
- `members`: user id, company id, role (`owner` | `worker`), display name
- `invites`: code, company id, role, expires at
- `clients`: id, company id, name, phone, address, latitude/longitude
- `jobs`: id, company id, client id, assigned worker, title, description, scheduled time window, status, public tracking token, updated at
- `checklist_items`: id, job id, text, done
- `photos`: id, job id, kind (`before` | `after`), storage path
- `signatures`: job id, signer's name, the drawn lines as path data, pad proportions, signed at
- `quotes`: id, job id, line items, total, status

**Security:** Postgres row-level security on every table, so a member only ever sees their own company's rows and a worker only sees jobs assigned to them. The tracking page only gets the single job that matches its token. This gets tests of its own, because it's the part clients can't see and that matters most.

**Offline sync:** every change goes into a local outbox and is sent when there's signal. Photos queue separately. On a conflict, the newest `updated_at` wins, except status, which only moves forward.

## Milestones

Each one ends with a "Done when" check. Don't start the next one until it passes.

**M0: Setup**
Generate the project with JetBrains' multiplatform wizard (Android + iOS, shared UI). Create the Supabase project, a git repo on GitHub, and CI that builds the Android APK.
*Done when:* the empty app runs on your phone and CI is green.

**M1: Accounts and company**
Sign up and log in. The owner creates the company; a worker joins with an invite code. Row-level security policies.
*Done when:* a test confirms a worker can't read another company's data.

**M2: Jobs**
Clients, jobs, assignment, status flow, owner dashboard, live updates.
*Done when:* changing a status on one phone shows on another within a few seconds.

**M3: Worker on site**
Today's jobs, job detail, checklist, photos, signature, finishing a job.
*Done when:* a whole job is done on the phone from start to finish.

**M4: Offline**
Room database, outbox, photo queue, sync status indicator.
*Done when:* all of M3 done in airplane mode shows up correctly on the owner's phone after reconnecting, with no duplicates.

**M5: Quotes and reports**
Quote builder, PDF quote, PDF job report, sharing via WhatsApp or email.
*Done when:* the PDFs open on a phone and look like something a real business would send.

**M6: Notifications, tracking link, map**
Android push notifications for assignment and completion, the client tracking page, the map of today's jobs.
Also an "email confirmed" web page (hosted next to the tracking page) that tells people to go back to the app and sign in, and Supabase's **Authentication → URL Configuration → Site URL** set to it. Today the confirmation link opens `localhost:3000`, which fails on a phone.
*Done when:* a test client gets the link and sees it update.

**M7: Polish and portfolio**
Design pass, Spanish and English, a made-up demo company with realistic data, a demo login, screenshots, a 60-second video, an APK on GitHub Releases, and a README written as a case study (problem → what I built → how).
*Done when:* someone who has never seen it can install it and try it alone.

**M8: iOS**
On the friend's Mac: build, run in the simulator, fix iOS-only issues, record a video.
The iOS app needs `NSCameraUsageDescription` in its Info.plist for "Take photo".

*Done when:* the main flows work in the simulator and there's a recording.
Tip: if the repo is public, GitHub Actions' macOS runners can compile the iOS app on every push at no cost. That catches most iOS errors before you need the Mac.

## Tests

- Shared unit tests (`commonTest`): status rules, quote totals, the sync outbox, conflict handling
- Security tests against a local Supabase: one test per row-level security rule
- A manual checklist per milestone, run on your Android phone

## Open questions

1. Keep the name "Kod Field", or pick another?
2. Public or private GitHub repo? Public helps the portfolio and gives free macOS CI.
3. How many hours a week can you put in? That decides the timeline.
4. The model and year of your friend's MacBook (to confirm it runs the current Xcode).
