# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

Kotlin Multiplatform + Compose Multiplatform with shared UI. Android is the shipped target; iOS builds from the same code (map, geocoding and push are stubs until M8).

## Users

- **Owner** of a small trade business (plumbing, electrical, AC installation, cleaning): plans, schedules and assigns jobs, manages clients and quotes, watches the day's progress. Often on the move, not at a desk.
- **Worker / technician**: does the jobs on site from their phone. Sees today's jobs, changes status, ticks the checklist, takes before/after photos, collects the client's signature. Works outdoors, in sunlight, often one-handed, often with bad or no signal.
- **End client** (no app): opens a tracking link in the browser to see status, technician and time window, then a report when the job is done.
- **Portfolio viewer**: a prospective client of the developer, judging from screenshots, the README and the in-app demo. The redesign must win them over as much as the trade users.

## Product Purpose

Replace WhatsApp-and-paper job management for small trade businesses. Success: an owner can plan the day and see it move live; a worker can finish a job on site with no signal; a stranger can install the APK and finish the demo without help.

## Positioning

A complete field-service loop (plan, assign, do offline, sign, report, track) in one Kotlin codebase, built as a portfolio piece where every feature answers something real clients ask for.

## Operating Context

- Status flow: scheduled → on the way → in progress → done, or cancelled (only owners cancel; done and cancelled are final).
- Owner dashboard: today, by status, by worker, live updates; list and map.
- Job detail: call the client, navigate, status, checklist, photos, signature, notes, quotes.
- Quote and job report PDFs shared via WhatsApp or email; tracking page on GitHub Pages.
- Demo: anonymous sign-in builds a private made-up business ("Frío Austral Climatización" in Spanish), starting as owner, with "Switch to worker view". Deleted after 7 days.

## Capabilities and Constraints

- Offline-first: on-site actions queue and sync; job and client forms are online-only. Sync state must be visible (banners).
- Spanish (es-AR, "vos" forms) and English. Spanish is longer; text must never be cut off.
- PDFs use Android `PdfDocument` with platform fonts.
- Not in v1: payments, tax invoices, live GPS, iOS push, web admin.

## Brand Commitments

- Name "Kod Field" (Kod family rule: "Kod <Name>", never a bare K). No other visual commitments: colours, type and icon are free to define.

## Evidence on Hand

- Demo dataset (`supabase/migrations/20261207000000_demo.sql`, `supabase/demo-assets/`): made-up business, clients, jobs, quotes, Pexels photos.
- No testimonials, customers or metrics exist; don't invent any.

## Product Principles

1. Status readable at a glance, the same treatment everywhere (list, detail, map, PDF, tracking page).
2. Built for the site, not the desk: high contrast, big tap targets, one-handed reach.
3. Never lose work: offline state and pending changes are always honest and visible.
4. Credible as a daily tool and as a showcase, both at once.

## Accessibility & Inclusion

- WCAG AA contrast in light and dark themes; tap targets at least 48dp; legible in direct sunlight.
