# Auto DND — timetable-based Do Not Disturb (Kotlin / Jetpack Compose)

Simple personal app: follows a manually-entered weekly timetable and switches
Android Do Not Disturb **on during class/activity, off afterwards —
automatically**. (Timetable-only by design — location/WiFi-based ideas are a
separate project, deliberately not in this app.) Built for daily use on any OEM (Samsung One UI,
Realme UI/ColorOS, Pixel…): the DND code is the standard AOSP API everywhere;
only the in-app Setup instructions differ per brand. See `RESEARCH.md` for the
full research (DND API, RealmeOS differences, MyGITAM data-access findings).

## The "forgot to turn it back" problem (core design)

Nobody wants to remember to un-silent their phone. So in this app **nothing is
open-ended**:

- **Class slots** end at their timetable end time → alarm restores normal.
- **Quick sessions** (Library / Study / one-off) require choosing a duration
  (30m–4h presets). At expiry the alarm fires and normal sound is restored —
  even if the app is swiped away, the phone reboots mid-session (boot receiver
  reconciles), or you forget entirely. There's also an "End now" button.

## Features

- **Multiple named timetables (“profiles”)** — e.g. `College`, `Library`,
  `Exam week`. Exactly one is active at a time; switch with one tap. Each
  profile is a full week of slots (Mon–Sun).
- **Period-grid timetable (08:00–16:00, Mon–Fri)** — eight college periods,
  each **50 min class + 10 min break**: P1 08:00–08:50, P2 09:00–09:50, …
  Tap a period cell once: red = DND during that class, again = green/free.
  Breaks are never DND. Changes are a draft until **Save**; **Undo tap**
  steps back one tap, **Back (discard)** restores the saved grid.
  Always-free periods are locked grey: P6 (1–2 PM) & P8 (3–4 PM) daily,
  P5 (12–1 PM) on Thursday/Friday. Mode per save: `Full DND` or `Priority only`.
  (Virtual UX render: `preview/virtual-render-v2.1.html` / `.png`.)
- **Preferences (no telemetry, optional GitHub updater)** — the app contains no
  analytics/ads/crash SDKs and the only network code is one optional GitHub
  Releases check. The repo (`owner/repo`) is typed by the user in Preferences,
  stored on-device only, **never hardcoded** (empty by default = updater off).
  Includes a privacy summary and a **Delete all app data** button.
- **Quick sessions** — start Library/Study mode now with auto-off timer.
- **Setup screen** — live checklist with deep links: DND access
  (`ACCESS_NOTIFICATION_POLICY`), exact alarms (`SCHEDULE_EXACT_ALARM`),
  battery exemption, plus manufacturer-specific survival steps
  (Samsung: Never-sleeping/Unrestricted; Realme/ColorOS: auto-launch,
  background activity, no quick-freeze…).

## How scheduling works

1. One exact `AlarmManager` alarm is armed at a time — the next moment the
   desired state changes (slot/session start or end). On fire: apply DND via
   `NotificationManager.setInterruptionFilter`, arm the next one.
2. `BOOT_COMPLETED` / app update / clock change / permission change receivers
   reconcile state and re-arm (reboot mid-class → DND restored).
3. A periodic WorkManager job (15 min) is only a safety net: it re-checks
   the desired state in case an OEM battery killer ate an alarm.
   No foreground service (fragile + restricted on modern Android).

Priority order: quick session > timetable grid slot > normal.

## Platform limitations (basic DND API) — important

What OEM skins (Samsung One UI, Realme UI/ColorOS, OnePlus OxygenOS — the
last two share the OPlus codebase) add on top of stock Android DND:
exception lists (favourites/repeat callers/alarms), built-in schedules,
Bedtime/Sleep modes, Focus Mode (Digital Wellbeing — *hides and disables
apps*, far beyond the DND API), Smart Scenes/routines, and hardware triggers
(OnePlus alert slider / Plus Key). The public Zen API itself is AOSP-mandated
and identical everywhere — OEM differences are UI + battery-killer behaviour.

Limits this app inherits from that basic API:

- **Android 15+ (targetSdk 35+)**: `setInterruptionFilter` toggles only *our
  own* implicit rule. Turning OFF never cancels DND set from Quick Settings,
  a Samsung Mode, an OxygenOS schedule, etc. (most-restrictive-wins merging).
- **Exceptions are all-or-nothing**: `PRIORITY` mode uses the *user's global*
  priority policy from system Settings. Per-period exception lists would need
  `AutomaticZenRule`+`ZenPolicy` (possible later iteration; more complex, and
  OEM visibility of third-party rules varies).
- **No exact ringer/volume control**: Zen DND suppresses notifications/mutes
  streams; it is not "set ringtone volume to X and restore it later".
- **Exact timing needs two user grants** (DND access + exact alarms) and sane
  battery settings. Without exact-alarm permission, switches can be minutes
  late in Doze; force-stop pauses everything until relaunch (unavoidable).
- **Manual override always wins**: if the user untoggles DND mid-class via QS
  tile, the app respects that until the next scheduled transition.
- **OEM killers are the main failure mode**, not the API: ColorOS quick-freeze
  and Samsung sleeping-apps can swallow alarms until the Setup-tab steps
  (auto-launch/background activity/Unrestricted/never-sleeping) are done.

## Power & memory profile

- **No polling, no foreground service, no held wake-locks.** The system holds
  one exact alarm; at a switch the app process wakes, does a few ms of work
  (read DataStore, call the Zen API, arm next alarm), and exits. Between
  switches the process is not running — near-zero CPU/memory.
- Only recurring wake-up: a 15-min WorkManager safety-net check (few ms).
- Foreground UI refreshes its countdown once per minute.
- Verify on-device: Settings > Battery > Battery usage (Auto DND), or
  `adb shell dumpsys batterystats <package>`.

## Compatibility, signing, edge cases

- **Android 11+ standalone**: `minSdk 26`, zero Google Play services
  dependency (no GMS/Firebase) — works on LineageOS/custom ROMs without GMS.
- **No background process needed**: alarms are held by the system; the app
  process is created on demand at each switch and exits (see
  `docs/EDGE_CASES.md` for the full background-execution model).
- **Release signing**: `assembleRelease` signs with a personal keystore
  (`keystore.properties`, gitignored — see `keystore.properties.sample`).
  Debug→release signature switch requires one uninstall.
- Full edge-case catalogue (external DND conflicts, force-stop, reboot,
  DST, OEM killers, updater failures): **`docs/EDGE_CASES.md`**.

## Roadmap / next iterations

- [ ] Import timetable instead of manual typing: share-in JSON/HTML/PDF from
      the G-Student portal (MyGITAM itself exposes nothing — see RESEARCH.md §4/§8),
      screenshot OCR, or WebView portal extraction.
- [ ] Quick Settings tile for one-tap Library/class sessions.
- [ ] Edit existing slots (v1: delete + re-add), copy-week, semester switch.
- [ ] Official `AutomaticZenRule` (named rules visible in system DND settings).

## Build & run

Requires JDK 17 and Android SDK platform 35 (Android Studio's bundled SDK works).

```bash
./gradlew assembleDebug   # APK: app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open the app and complete the **Setup** tab (3 permissions + brand steps),
add slots on the **Timetable** tab. Test without the app:
`adb shell cmd notification set_dnd on|off`.

## Project layout

```
app/src/main/java/com/autodnd/app/
  MainActivity.kt            entry point, starts reconciler
  data/Models.kt             Profile, Slot, TempSession, ScheduleEngine (pure logic)
  data/Grid.kt               08:00–16:00 Mon–Fri grid <-> slots, always-free rules
  update/Updater.kt          ONLY network code: optional GitHub Releases check
  data/Store.kt              DataStore (JSON) singleton repository
  dnd/DndController.kt       NotificationManager Zen API wrapper
  schedule/Scheduler.kt      one-next-alarm AlarmManager logic + receivers
  schedule/ReconcileWorker.kt 15-min WorkManager safety net
  ui/AppRoot.kt              navigation + mutation plumbing
  ui/TimetableScreen.kt      profiles, 5-min button grid, quick sessions
  ui/SetupScreen.kt          permissions + OEM checklists + Preferences (updates/privacy/delete)
```
