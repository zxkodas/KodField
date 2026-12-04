---
version: 1
slug: "ain-kotlin-app-kod-field-ui-mainscreen-kt-c61a1837"
primary_target: "shared/src/commonMain/kotlin/app/kod/field/ui/MainScreen.kt"
related_targets: ["shared/src/commonMain/kotlin/app/kod/field/ui"]
---

# Kod Field app screens

Scope: every screen of the Android app (Compose Multiplatform shared UI). Mode: Operate.
Audience: trade owners planning the day and technicians on site, outdoors, one-handed; also portfolio viewers.
Constraints: behaviour and routes unchanged; Spanish and English; light and dark; WCAG AA; 48dp targets.

## Direction contract

THESIS: Material 3 played straight and finished well, for people working in the sun. It refuses the generic card-dashboard with colour-block statuses; status is a word in a tint, and the day reads as a day.
OWN-WORLD: cool near-white ground, white cards with level-1 shadow, one blue (#2A5BB5) for the action and the present moment, five tonal status pairs, Atkinson Hyperlegible Next throughout, tabular figures on times. Dark theme on #111318 with tonal cards.
STORY: the owner sees today's jobs, what's running and who's late at a glance, and adds a job; the technician sees their current job first and moves it forward with one button.
FIRST VIEWPORT: AppHeader (business, person · role, Demo tag, live state), filter chips with counts, "Hoy" section of job cards ordered by time with the "Ahora HH:MM" line between started and upcoming jobs, extended FAB bottom right above the Material navigation bar.
FORM: grounded merge of "Ahora" (round 2, safer register) with the category standard; seed:fa58c73a48e4d32f. Signature move: the now line. Motion: Material defaults, 200ms status crossfade.
FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
