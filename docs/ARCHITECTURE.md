# Architecture — simple layers

One rule: **pure logic in the middle, Android at the edges, UI on top.**
Nothing in the middle knows Android exists, so it is unit-tested on the JVM.

```
┌──────────────────────────────────────────────────────────────┐
│ UI (Compose)                                                  │
│  TimetableScreen (period grid) · SetupScreen (Preferences)    │
│  renders AppState, emits events, never writes storage itself  │
└──────────────┬───────────────────────────────────────────────┘
               │ mutate(transform)          ▲ Flow<AppState>
┌──────────────▼───────────────────────────────────────────────┐
│ AppRoot — the single mutation funnel                          │
│  UI edits and background workers both end up here             │
└──────┬───────────────────────────────────────┬───────────────┘
       │                                       │
┌──────▼──────────────────┐          ┌─────────▼─────────────┐
│ CORE (pure, no Android) │          │ Store (DataStore)     │
│  Models: ScheduleEngine │          │  AppState as one JSON │
│  Grid: periods ↔ slots  │          │  updateAndGet() atomic│
│  Updater decision logic │          └───────────────────────┘
│  (Fetcher injected)     │
└──────┬──────────────────┘
       │ desired mode / next switch / update info
┌──────▼───────────────────────────────────────────────────────┐
│ ANDROID EDGE                                                 │
│  AlarmScheduler + AlarmReceiver/BootReceiver (system-held    │
│  exact alarms; process created on demand at each switch)     │
│  ReconcileWorker (15-min safety net + optional update pull)  │
│  DndController → NotificationManager Zen API                 │
│  Updater.httpFetcher → HttpURLConnection (ONLY network code) │
└──────────────────────────────────────────────────────────────┘
```

## Layers, file by file

| Layer | Files | Job |
|---|---|---|
| UI | `ui/TimetableScreen.kt`, `ui/PeriodCell.kt`, `ui/SetupScreen.kt`, `ui/Theme.kt`, `ui/AppRoot.kt` | Render state; callbacks up, no storage writes except via AppRoot |
| Core logic | `data/Models.kt` (`ScheduleEngine`), `data/Grid.kt` | Pure timetable maths: slots indexed by weekday, transition candidates, period↔slot conversion, always-free rules |
| Storage | `data/Store.kt` | One DataStore file, whole `AppState` as JSON, atomic `updateAndGet` |
| Scheduling | `schedule/Scheduler.kt`, `schedule/ReconcileWorker.kt` | One exact alarm at the next switch; boot/update/clock receivers reconcile; worker is only a safety net + update pull |
| DND | `dnd/DndController.kt` | Thin wrapper over `NotificationManager` Zen API + filter labels |
| Network | `update/Updater.kt` | The *only* network code: injected `Fetcher`, manifest/releases parsing, ping. No other file opens a socket |

## Data structures (all in `data/Models.kt` + `data/Grid.kt`)

- `AppState` — everything persisted: profiles, slots, updater prefs + last-check
- `Profile` — a named timetable (College, Library, …); exactly one active
- `Slot` — one weekly class block (day, start/end minutes, mode); the scheduler's unit
- `CollegePeriod` — derived, not stored: P1–P8, 50 min class + 10 min break from 08:00
- `Effective(mode, source)` — the answer to "what should DND be right now, and why"

## Threading

- UI: main thread, state collected as a Flow.
- Receivers/worker: `Dispatchers.IO` one-shot coroutines via `goAsync()`
  (broadcast) — work takes milliseconds, then the process may die.
- Network: worker thread only (`withContext(Dispatchers.IO)` in UI handlers).

## Why this shape

- **Testable:** engine/grid/updater logic runs under plain JUnit (21 tests),
  with networking faked through the injected `Fetcher`.
- **No background process:** alarms live in `system_server`; the app process
  exists only for milliseconds at each switch. Nothing to keep alive, nothing
  for OEM battery killers to "keep", minimal CPU/memory (see EDGE_CASES.md).
- **No telemetry/GMS by construction:** there is exactly one network file,
  and zero Play-services dependencies — custom-ROM/Android-11 friendly.
