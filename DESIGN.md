---
name: Kod Field
description: Jobs app for small trade businesses, built for the site, not the desk.
colors:
  primary: "#2A5BB5"
  on-primary: "#FFFFFF"
  primary-container: "#D6E3FF"
  on-primary-container: "#001B3E"
  surface: "#F8F9FF"
  on-surface: "#191C20"
  on-surface-variant: "#44474E"
  outline: "#74777F"
  outline-variant: "#C4C6D0"
  card: "#FFFFFF"
  error: "#BA1A1A"
  status-scheduled: "#E1E2EA"
  on-status-scheduled: "#191C20"
  status-on-the-way: "#FFDEA8"
  on-status-on-the-way: "#271900"
  status-in-progress: "#D6E3FF"
  on-status-in-progress: "#001B3E"
  status-done: "#B7F1C6"
  on-status-done: "#00210E"
  status-cancelled: "#FFDAD6"
  on-status-cancelled: "#410002"
  dark-primary: "#AAC7FF"
  dark-on-primary: "#0A305F"
  dark-surface: "#111318"
  dark-on-surface: "#E2E2E9"
  dark-on-surface-variant: "#C4C6D0"
  dark-card: "#1D2024"
  dark-status-scheduled: "#44474E"
  dark-on-status-scheduled: "#E2E2E9"
  dark-status-on-the-way: "#5C4200"
  dark-on-status-on-the-way: "#FFDEA8"
  dark-status-in-progress: "#284777"
  dark-on-status-in-progress: "#D6E3FF"
  dark-status-done: "#005227"
  dark-on-status-done: "#B7F1C6"
  dark-status-cancelled: "#93000A"
  dark-on-status-cancelled: "#FFDAD6"
typography:
  headline:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "24sp"
    fontWeight: 700
    lineHeight: "30sp"
  title-large:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "22sp"
    fontWeight: 700
    lineHeight: "28sp"
  title-medium:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "17sp"
    fontWeight: 500
    lineHeight: "23sp"
  title-small:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "15sp"
    fontWeight: 700
    lineHeight: "20sp"
  body-large:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "17sp"
    fontWeight: 400
    lineHeight: "24sp"
  body-medium:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "15sp"
    fontWeight: 400
    lineHeight: "21sp"
  label-large:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "15sp"
    fontWeight: 700
    lineHeight: "20sp"
  label-medium:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "13sp"
    fontWeight: 700
    lineHeight: "18sp"
  time:
    fontFamily: "Atkinson Hyperlegible Next"
    fontSize: "15sp"
    fontWeight: 700
    lineHeight: "20sp"
rounded:
  xs: "4dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "28dp"
  full: "999dp"
spacing:
  xs: "4dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "24dp"
  xxl: "32dp"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: "52dp"
  button-secondary:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: "48dp"
  fab:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    rounded: "{rounded.lg}"
    height: "56dp"
  job-card:
    backgroundColor: "{colors.card}"
    textColor: "{colors.on-surface}"
    rounded: "{rounded.md}"
    padding: "14dp 16dp"
  status-chip:
    typography: "{typography.label-medium}"
    rounded: "{rounded.sm}"
    padding: "4dp 10dp"
  filter-chip:
    rounded: "{rounded.sm}"
    height: "36dp"
---

# Design System: Kod Field

## Overview

Kod Field is used outdoors, often one-handed, often in direct sun, by owners and technicians of small trade businesses (AC installers, plumbers, electricians). It is also a portfolio piece judged from screenshots. The system is **Material 3, played straight and finished well**, with three things of its own: a typeface made for legibility, one status treatment used everywhere, and a "now" line that splits the day into done and still to do.

Dials: ENERGY 1 / RHYTHM 1 / MOTION 1. Calm, uniform, hover-and-state motion only. A working tool: the identity lives in precision, not decoration.

Direction history: chosen at gate 1 (M7b) from "Ahora" (legibility type, now line, layout) merged with the category standard (Material 3 structure and colours). Mocks: `.impeccable/mocks/decision/fusion2.html`.

## Colors

Light theme on a cool near-white ground (`surface` #F8F9FF) with white cards; dark theme on #111318 with #1D2024 cards. Both are first-class; the app follows the system setting.

### Primary
`primary` #2A5BB5 (dark: #AAC7FF) is the single accent. It is spent on: the main action of a screen (filled button), the selected filter chip and navigation item (as `primary-container`), the checklist ticks, the status track's filled segments, and the "now" line. Nothing else is blue.

### Neutral
`on-surface` #191C20 for text, `on-surface-variant` #44474E for secondary text (9:1 on surface), `outline` #74777F for outlined controls, `outline-variant` #C4C6D0 for hairline dividers.

### Status (the only other colours)
Five tonal pairs, one per job status. Container + text, never colour alone (the label is always written):

| Status | Light container / text | Dark container / text |
|---|---|---|
| Programado / Scheduled | #E1E2EA / #191C20 | #44474E / #E2E2E9 |
| En camino / On the way | #FFDEA8 / #271900 | #5C4200 / #FFDEA8 |
| En curso / In progress | #D6E3FF / #001B3E | #284777 / #D6E3FF |
| Terminado / Done | #B7F1C6 / #00210E | #005227 / #B7F1C6 |
| Cancelado / Cancelled | #FFDAD6 / #410002 | #93000A / #FFDAD6 |

Every pair is above 7:1. The same five pairs are used in the list, the detail, the map pin and card, the PDFs and the tracking page.

### Named Rules
- **One accent.** Blue marks the action and the present moment. If a second thing on a screen wants blue, it doesn't get it.
- **Status is a word in a tint.** Never a coloured dot alone, never a coloured stripe, never a full-colour block.
- **No raw hex in screens.** Screens read `MaterialTheme.colorScheme` and `KodTheme.status`; only `ui/Theme.kt` holds values.

## Typography

One family: **Atkinson Hyperlegible Next** (OFL, bundled in `composeResources/font/`, weights 400/500/700). Chosen because it was designed for low-vision legibility: distinct letterforms (I/l/1, 0/O) that survive glare and a quick glance. It covers Spanish fully.

### Hierarchy
- `headlineSmall` 24/30 bold: the job title on the detail screen.
- `titleLarge` 22/28 bold: screen titles and the business name.
- `titleMedium` 17/23 medium: job titles in lists, client names.
- `titleSmall` 15/20 bold: section labels ("Lista de pasos", day headers).
- `bodyLarge` 17/24: form text and notes. `bodyMedium` 15/21: secondary lines (client · technician). `bodySmall` 13/18: captions.
- `labelLarge` 15 bold: buttons. `labelMedium` 13 bold: chips and tags.
- **Times** (`KodTheme.type.time`, 15 bold, and `timeLarge`, 24 bold): tabular figures (`tnum`), so 10:30–13:00 lines up down a list. Tabular figures only on times; addresses and counts use the normal figures.

### Named Rules
- Sizes come from the type scale only. No `fontSize =` in screens.
- Body text is never under 13sp. Sentence case everywhere; no all-caps labels, no wide tracking.

## Layout

- Phone first. Screen gutter 16dp; cards inset 16dp from the edges, 10dp apart. Content max width 640dp on tablets, centered.
- Spacing scale 4/8/12/16/24/32. Tight inside a group (4–8), 16 between groups, 24 above a section label and 8 below it.
- Owner shell: top app header (business name, "Laura · Dueña", Demo tag, live state), then content, then the **Material navigation bar** at the bottom (Trabajos, Clientes, Equipo; workers get Trabajos, Equipo). This replaces the top tab row.
- One primary action per screen, at the bottom: the extended FAB on lists ("Nuevo trabajo"), a full-width filled button pinned to the bottom of detail screens ("Terminar el trabajo"), above the system navigation insets. The worker's list is the one exception: the current job card carries its own next-step button, and no other card has one.
- Job detail opens with the day, the time window in `timeLarge`, the title in `headlineSmall` and the `StatusTrack`, directly on the ground rather than in a card (a change from the comp, which boxed them): the time is the first thing read on site, and the cards below (client, notes, quotes, checklist, photos) keep their own boundaries. Secondary owner actions (edit, tracking link, report, cancel) live in the top bar's overflow menu.
- Every touch target is at least 48×48dp, with 8dp between targets.

## Elevation & Depth

Flat by default. Two levels only:
- **Card** (light theme): white on the #F8F9FF ground with Material level-1 shadow (1dp). In the dark theme cards are lighter surfaces (#1D2024) with no shadow: tonal elevation, not shadow.
- **Floating** (FAB, snackbar, bottom sheet, dialogs): Material level 3.
Nothing else casts a shadow.

## Shapes

Radius is a hierarchy tool: 4dp tags, 8dp chips and checkboxes, 12dp cards and fields, 16dp FAB and bottom sheet top corners, 28dp dialogs, fully rounded for buttons. Nothing else is pill-shaped.

## Components

All live in `shared/src/commonMain/kotlin/app/kod/field/ui/components/`. Screens build only from these plus standard Material 3 components (TextField internals, `NavigationBar`, `FilterChip`, `Checkbox`, `AlertDialog`, `ModalBottomSheet`, `SnackbarHost`). If a screen needs something that doesn't exist, it notes it and keeps going.

### Buttons (`Buttons.kt`)
- `PrimaryButton(text, onClick, busy, icon?)`: filled, primary, 52dp tall, full width by default; shows a spinner while busy.
- `SecondaryButton(text, onClick, icon?)`: outlined, 48dp. Used in pairs ("Llamar" / "Abrir en Maps"), or next to the primary on the current job card, where it matches the primary's 52dp and drops its icon so "Cómo llegar" fits.
- `QuietButton(text, onClick)`: text button for low-weight actions ("Reintentar", "Borrar", "Salir de la demo"), in `on-surface-variant`, not blue: blue is kept for the primary action and the present moment.
- `DangerButton`: text button in `error` for destructive actions; destructive actions always confirm in a dialog.
- Icons are Material Symbols (outlined, 24dp) from `composeResources/drawable/ic_*.xml`, via `KodIcons`.

### Status (`Status.kt`)
- `StatusChip(status)`: tonal container + label, 8dp radius, `labelMedium`.
- `StatusTrack(status)`: four equal segments (Programado → En camino → En curso → Terminado), filled in primary up to the current one, the four labels underneath in `bodySmall`, all start-aligned under their segment; the current one is bold and `on-surface`. A cancelled job shows the chip instead of the track.
- Status colours come from `KodTheme.status.of(status)`.

### Cards and rows (`Cards.kt`)
- `KodCard(onClick?)`: the card container described in Elevation.
- `JobCard`: row 1 = time window (`time` style) left, `StatusChip` right; row 2 = title (`titleMedium`); row 3 = "Client · Technician" (owner) or "Client · address" (worker) (`bodyMedium`, variant, one line, ellipsis), with checklist progress "2/4" appended. Done and cancelled jobs render at 65% content alpha so the current work stands out. A waiting-to-sync job shows the "waiting" line in `bodySmall`. `current = true` marks the worker's job of the moment (`Schedule.currentJob`: in progress, else on the way, else the next scheduled): 2dp primary outline, the time in `timeLarge`, and the only buttons in the list, "Cómo llegar" plus the primary next step. Other cards have no buttons.
- `InfoRows`: a card of label/value rows (Horario, Técnico, Nota) separated by hairlines; the label in `on-surface-variant`, the value right-aligned and wrapping.
- `ListRow(title, subtitle?, trailing?, onClick)`: one-line or two-line row for clients and team members, 56–72dp tall.

### Signature: the now line (`NowDivider`)
A 2dp primary line with the label "Ahora 11:12" ("Now 11:12") at its start in `labelMedium` primary, placed in today's list between the last job that has started and the first that hasn't (`Schedule.nowIndex`). Only in the "Hoy" section, and only with no status filter; it updates each minute. Before the first job starts it sits at the top of the day. It is the one thing that makes the list read as a day, not a table.

### Section header (`SectionHeader`)
`titleSmall` in `on-surface-variant`, optional trailing count ("2 de 4"). 24dp above, 8dp below. Day headers use it: "Hoy, vie 4 dic" / "Today, Fri 4 Dec" for today, tomorrow and yesterday (`Schedule.dayHeader`), "mié 9 dic" for other days.

### Chips (`FilterChips`)
Material `FilterChip`, 8dp radius, 36dp tall inside a 48dp touch row. Selected: `primary-container` fill, no checkmark icon. Labels carry the count ("En camino 1").

### Header and navigation (`Chrome.kt`)
- `AppHeader(title, subtitle, demo, indicator)`: business name in `titleLarge` on its own line (one line, ellipsis), then a row with "Person · Role", the `DemoTag`, and the live indicator at the end, so a longer indicator ("Sin conexión") never pushes the title onto two lines.
- Jobs tab: a Material segmented control (Lista / Mapa) sits under the header. It is product truth since M6 (the map), not part of the comp.
- `TopBar(title, onBack, actions)`: 64dp, back arrow icon (not a "← Volver" text button), title in `titleLarge`.
- `KodNavigationBar(items, selected, onSelect)`: Material `NavigationBar` with outlined icons, filled when selected.
- `DemoTag`: "Demo" in `labelMedium` on `secondaryContainer`, 4dp radius. It marks a real state (this is a demo business), never decoration.

### Inputs (`Forms.kt`)
Material outlined text fields, 12dp radius, `bodyLarge`, label always visible above the value when filled. `Field`, `PasswordField`, `FormPage`, `FormMessage` keep their current behaviour. `FormSection(text)` labels a group of fields inside a `FormPage` ("Trabajo", "Cuándo", "Quién"): the section header's style without its side padding, since the page already has it.

### Banners (`Banners.kt`)
Full-width strips under the header for sync state (`Banner` in `States.kt`, used by `SyncBanner`): offline with changes waiting ("Sin conexión · 2 esperando", neutral) and changes refused (error container, "Revisar" action). Offline with nothing waiting is shown only by the header indicator ("Sin conexión"), not a strip. Icon + one sentence + optional action. They push content down; they never cover it.

### Empty, loading and error states (`States.kt`)
- `EmptyState(title, body, action?, compact)`: says why the list is empty and the one action that fills it. Every list has one: jobs, clients, team, quotes, checklist, photos. Inside a section of a longer page (quotes, checklist, photos, signature) it is `compact`: one `bodyMedium` line in `on-surface-variant` and the action, 12dp padding.
- `LoadingState`: centered progress with what's loading.
- `ErrorState(message, onRetry)`: what failed and a retry button.

### Dialogs and sheets
Material `AlertDialog` (28dp radius) only for decisions that must interrupt: cancel a job, delete, sign out with unsent changes. Pickers use `ModalBottomSheet`.

### Checklist (`ChecklistRow`)
Material checkbox (primary when ticked) + text, 48dp row; ticked items in `on-surface-variant`.

## Motion

Material defaults only: navigation and sheets use Material transitions; status chips crossfade their colour in 200ms when the status changes live. No entrance animations, no loops. Everything respects the system "remove animations" setting.

## Do's and Don'ts

### Do:
- Write the status, always: chip text, track labels, PDF and tracking page.
- Keep one blue thing per region: the action or the now line.
- Check every screen in Spanish (the longer language) and in the dark theme.
- Use drawn Material Symbols for icons.

### Don't:
- Don't use unicode arrows or glyphs as icons ("←", "▾").
- Don't add stripes, glows, gradients, or shadows beyond the two levels.
- Don't put the brand blue on decoration, headers or backgrounds.
- Don't invent numbers or sample data in empty states.
