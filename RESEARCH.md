# Research: Timetable-based Auto-DND app (Kotlin) for Realme — incl. MyGITAM timetable access

Date: 2026-12-21 · Method: 3 parallel research sub-agents (DND API/RealmeOS, Kotlin scheduler, MyGITAM access) + local APK inspection of `com.gitamapps.mygitam` pulled from the connected phone.

> ⚠️ Local device note: the phone connected during research was a **Samsung SM-A176B (Android 17)**, not the Realme. MyGITAM findings are from its real APK on that phone. Realme-specific behaviour is from official docs/manuals/forums — **must be verified on the actual Realme** (test list at the end).

## TL;DR verdict

1. **DND control is easy and standard:** `NotificationManager.setInterruptionFilter(NONE)` in an exact-alarm receiver. One special permission the user toggles once in Settings.
2. **Realme/ColorOS does not break the DND API** (no confirmed breakage reports; same AOSP Zen code). The real Realme problem is its **battery killer** — autostart/background/battery-optimization settings must be done by the user in an onboarding checklist.
3. **You CANNOT read the timetable out of MyGITAM** from another app on a non-rooted phone. Verified on the actual APK (details below). Realistic input: **one-time import** — user exports timetable from the logged-in G-Student web portal (JSON/HTML/PDF/screenshot shared into your app), plus manual entry as fallback. Optional v2: WebView login + DOM extraction inside your app.
4. **Scheduler:** single "next transition" exact `AlarmManager` alarm (+ merge back-to-back classes), reschedule on boot, WorkManager 15-min reconciler as safety net. No foreground service.

---

## 1. How the Android DND API works

Core API (`NotificationManager`, since API 23):

| Call | Purpose |
|---|---|
| `setInterruptionFilter(Int)` | Turn DND on/off |
| `getCurrentInterruptionFilter()` | Read current state (works without permission) |
| `isNotificationPolicyAccessGranted()` | Check the special permission |
| `addAutomaticZenRule()` / `setAutomaticZenRuleState()` | System-managed named rules (API 24+, `ZenPolicy` API 29) |

Filter constants: `INTERRUPTION_FILTER_ALL` (1, DND off) · `PRIORITY` (2, only priority pass) · `NONE` (3, everything suppressed except calls) · `ALARMS` (4).

**Permission:** declare `android.permission.ACCESS_NOTIFICATION_POLICY` in the manifest, but that alone grants nothing usable — the user must manually enable it in Settings. Request it with `Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS`. Without it, `setInterruptionFilter` throws `SecurityException: Not allowed to change Do Not Disturb state`.

**Android 15+ (targetSdk 35+) behaviour change — important:** apps can no longer change *global* DND state. `setInterruptionFilter()` creates/toggles an **implicit rule owned by your app**; the system merges all active rules (most restrictive wins). Consequences:
- Your "OFF" (`FILTER_ALL`) only removes *your* rule — it will **not** undo DND the user set from Quick Settings or another app.
- So your app must keep its own persisted "lecture active" flag and never infer global state from `getCurrentInterruptionFilter()`.
- Explicit `AutomaticZenRule` + `ZenPolicy` exists (per-rule exceptions, visible in Settings), but it does **not** remove your scheduler — you still call `setAutomaticZenRuleState` from your alarm receiver. Defer to v2 if needed.

Minimal Kotlin:

```kotlin
// Manifest: <uses-permission android:name="android.permission.ACCESS_NOTIFICATION_POLICY" />
fun setLectures(ctx: Context, on: Boolean) {
    val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
    if (!nm.isNotificationPolicyAccessGranted) {
        ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
    }
    nm.setInterruptionFilter(
        if (on) NotificationManager.INTERRUPTION_FILTER_NONE   // or PRIORITY
        else NotificationManager.INTERRUPTION_FILTER_ALL)
}
```

**ADB equivalents (testing, verified on the connected phone `zen_mode 0→3→0`):**
```bash
adb shell cmd notification set_dnd on|priority|alarms|all|off
adb shell cmd notification allow_dnd com.example.app   # dev-only grant, skips Settings tapping
adb shell settings get global zen_mode                 # legacy: 0=off 1=priority 2=none 3=alarms
adb shell dumpsys notification --noredact | grep -i -A5 zen
```

Refs: developer.android.com/reference/android/app/NotificationManager · /reference/android/service/notification/ZenPolicy · Android 15 behaviour changes (DND changes).

## 2. Realme UI / ColorOS differences

- **Device context:** Realme P3 series shipped on Android 15 / Realme UI 6.0 (updates promised up to Android 18; Realme UI 7.0/Android 16 reported). So the Android-15 implicit-rule semantics above apply to a modern-targeted build.
- **UI:** Realme keeps the classic layout — *Settings → Sound & vibration → Do Not Disturb → Schedules* (Realme UI 6.0 & 7.0 manuals). No Pixel-style "Modes" hub. The DND-access settings page may be an app-list page on ColorOS — code must handle "user finds app manually"; label the button clearly.
- **API breakage:** **none confirmed.** No reports found of `setInterruptionFilter` being broken/ignored on Realme UI 5/6/7. Treat any such claim as unproven until tested on the RMX device.
- **The real Realme issue — battery killer** (dontkillmyapp.com/realme, rated 3/5 harsh; "no known solution on dev end" = user-settings checklist):
  Settings → Battery → App battery management for your app: **Allow auto-launch ON**, **Allow background activity ON**, battery use **Don't optimize**, **OFF**: Sleep standby optimization, App quick freeze, Power saving modes. Plus lock app in recents. Also standard: `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` exemption.
- **Foreground services:** not needed and heavily restricted on Android 12+ — keep receiver work to a few ms (set filter, reschedule, return). Do NOT forgive this: an FGS/"keep-alive" design is the fragile path on ColorOS.

## 3. Kotlin app design (v1)

**Scheduler pattern — one next alarm, not one per class:**
1. Merge overlapping/adjacent slots into DND intervals (also required: allow-while-idle exact alarms are quota-limited ~1/min, ~9–15 min in deep idle — back-to-back classes minutes apart must merge, optionally keep DND on across breaks <10–15 min).
2. Compute earliest future transition (next start or end) from the weekly timetable; schedule **one** `setExactAndAllowWhileIdle(RTC_WAKEUP, …)` with a stable `PendingIntent` (re-setting replaces).
3. On fire (`AlarmReceiver`): toggle DND via `DndController`, then reschedule next transition.
4. Reschedule triggers, all funneling into one idempotent `reschedule()`: timetable edits, `BOOT_COMPLETED` (+reconcile current state then, e.g. reboot mid-class → DND ON immediately), `MY_PACKAGE_REPLACED`, `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED`, time/timezone change.
   - Note: reconcile on boot/update/grant only — NOT on every app open (would fight a user's manual DND override during class). Force-stop blocks everything until relaunch (unavoidable, warn in-app).

**Why not the alternatives:** WorkManager is inexact + 15-min minimum — fine as a low-frequency *reconciler safety net* (compare desired vs actual state, fix missed toggles), useless as the trigger. ForegroundService: banned from background start on most paths, needs declared types on Android 14+, zero timing benefit. None.

**Exact-alarm permission (Android 12–14+):** `SCHEDULE_EXACT_ALARM`; denied by default for fresh installs targeting 33+ on Android 14. Flow: explain → check `canScheduleExactAlarms()` → send user to `Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM` (`package:` URI) → re-check on resume + on permission-changed broadcast. If denied: fall back to inexact `setAndAllowWhileIdle` + "approximate timing" banner + WorkManager reconciler. Never call exact APIs unguarded (`SecurityException`). (Battery-exempt apps are treated as allowed.)

**Storage (simplest):** Preferences DataStore, one JSON string key, single singleton repository (receiver does one-shot `data.first()`). Entry: `{day 1..7, startMin, endMin (minutes since midnight), label, enabled}` — no overnight slots in v1. Keep merge/next-transition as pure Kotlin functions (unit-testable). Room only if multiple semesters/search appear. Hardcoded JSON only as a first-run seed.

**Skeleton:**
```
MainActivity.kt            single Activity + Compose
ui/TimetableScreen.kt      week list, add/edit (TimePicker), master switch
ui/SetupScreen.kt          live checklist: DND access → exact alarms → battery → Realme autostart steps
data/Models.kt             TimetableEntry, mergeIntervals(), nextTransition()
data/TimetableRepository.kt DataStore singleton
schedule/AlarmScheduler.kt / AlarmReceiver.kt / RescheduleReceiver.kt
dnd/DndController.kt       NotificationManager wrapper
```

**Versions:** compileSdk/targetSdk 36 (or accept Android Studio template's tested set — Compose BOM + Kotlin 2.x with `org.jetbrains.kotlin.plugin.compose` locked to Kotlin version; minSdk 26). Manifest v1 permissions: `ACCESS_NOTIFICATION_POLICY`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. No FGS/WAKE_LOCK/POST_NOTIFICATIONS needed.

## 4. Can we read the timetable from MyGITAM (`com.gitamapps.mygitam`)? — No (verified)

**Local APK inspection** (pulled `base.apk` from the connected phone; v1.5.5, versionCode 13, minSdk 24, targetSdk 36, 55 MB):

- `run-as com.gitamapps.mygitam` → **"package not debuggable"** — private dir (`shared_prefs/`, SQLite DBs, files) is sandbox-sealed; no root ⇒ no third-party read, regardless of storage permissions. This is hard Android sandboxing (per-UID `0700` + SELinux), not a missing permission.
- **All ContentProviders are `exported=false`** (WebView FileProvider, Firebase init, ML Kit, Expo filesystem/sharing). The only exported activity is `MainActivity` (launcher + `mygitam://` deep link) — opening their UI is not a data contract; no result-returning timetable contract exists.
- **It's an Expo/React Native (Hermes) app**, not native. The JS bundle (`assets/index.android.bundle`) contains screens `(student)/timetable.tsx`, `Learn_TimetableScreen`, `getStaffTimetable`, log tag `[StudentHome] Timetable` — i.e. timetable is **fetched from GITAM servers after login**, e.g. hosts visible in the bundle: `studentmobileapi.gitam.edu`, `gitamappsapi.gitam.edu/api…`, `gstudent.gitam.edu/GetAcademic…?cryptid=…` (+ "[WebView] Failed to build cryptid" strings → timetable likely rendered via WebView with a generated `cryptid` from the logged-in session). There is no local "field called timetable" to read.
- Web corroboration: no public MyGITAM API docs, exported-provider contract, or GitHub scraper for the mobile backend found. The canonical source is the logged-in G-Student portal (`login.gitam.edu` → `gstudent.gitam.edu/Home`, CAPTCHA login). A third-party Chrome extension (**BUNKoo-EXTENSION**, GitHub) already extracts a logged-in student's timetable from the portal DOM to JSON — good reference implementation for an import path.

**Ranked realistic ways to get timetable data into your app:**

| # | Route | Complexity | Reliability |
|---|---|---|---|
| 1 | **One-time import (recommended v1):** user opens G-Student logged in, exports JSON/HTML/PDF (BUNKoo-style) or screenshots; shares file into your app (`ACTION_SEND`/SAF) → parse → store. Screenshot+ML Kit OCR as a weaker variant. | Low | High (once/semester) |
| 2 | **WebView login + DOM extraction in your app:** user types own credentials + solves CAPTCHA in your WebView; extract timetable tables in-page. Never store the password. | Medium | Medium (portal redesigns break it; session expiry) |
| 3 | Reverse-engineered API client (extract endpoints/auth from APK with jadx, replay with user's token) | High | Low, ToS/brittleness risk — not a foundation |
| 4 | AccessibilityService scraping MyGITAM UI | High | Low (Play policy, restricted-settings friction, UI changes) |
| 5 | Manual entry / copy-paste in your app | Trivial | Perfect — always ship as fallback |

Do not plan on: reading their DB/SharedPrefs, `run-as`, MITM capture (user-CA distrust + likely pinning; token is in their Keystore anyway), or any undocumented provider.

## 5. Recommended build order

1. Scaffold Compose app (template versions), DataStore timetable model + pure merge/next-transition logic + unit tests.
2. `DndController` + permission screens (DND access, exact alarms) with live status.
3. `AlarmScheduler`/`AlarmReceiver`/`RescheduleReceiver` + WorkManager reconciler.
4. **Realme setup checklist screen** (autostart, background activity, battery, quick-freeze off, lock-in-recents) — this is the feature that makes it actually work on the P3.
5. Timetable input: manual entry first, then file import (JSON/HTML/PDF share-in). OCR/WebView-login only if wanted later.
6. Test on the physical Realme (below), then sideload.

## 6. On-device Realme test list

- [ ] DND-access intent lands somewhere usable; moon icon appears in status bar/QS at class start
- [ ] Exact alarm fires with app swiped away and with "App quick freeze" left ON (confirm it breaks/fix it: OFF)
- [ ] Reboot mid-class → DND restored after unlock (`BOOT_COMPLETED` reconcile)
- [ ] Sideloaded update → `MY_PACKAGE_REPLACED` reschedule fires
- [ ] Back-to-back classes <15 min apart → merged, no flapping
- [ ] Manual QS-tile DND during class → respected until next transition; your OFF doesn't clear it (API 35+ semantics)
- [ ] Timezone/time change, Doze overnight → first morning class correct
- [ ] `adb shell cmd notification set_dnd …` / `dumpsys notification` sanity checks

## 7. Will the app differ on Samsung (your phone) vs Realme/ColorOS (friend's phone)?

**Code: NO. Onboarding/instructions: YES.** The Zen/DND public API is AOSP-mandated (CDD/CTS): OEMs must preserve `setInterruptionFilter`/`ZenPolicy`/`AutomaticZenRule` behaviour and show app-provided rules in DND settings (source.android.com/docs/core/display/dnd). No credible Samsung- or ColorOS-specific report of the API being ignored/delayed was found. Differences are UI skincare, not API:

| | Samsung One UI 7/8 | Realme UI 6/7 (ColorOS) | Pixel (Android 15/16) |
|---|---|---|---|
| DND settings path | Settings > Notifications > Do not disturb | Settings > Sound & vibration > Do Not Disturb | Settings > Modes > Do Not Disturb |
| QS tile | "Do not disturb" (+ separate Modes tile) | DND tile, crescent icon | "Modes" tile |
| Schedules hub | Modes and Routines (Sleep mode etc. can enable DND) + classic DND schedules | DND screen > Schedules (preset Sleep + custom) | Modes hub (DND/Bedtime/Driving/custom) |
| Exception naming | "Allowed during Do not disturb" | Calls/messages: None/Favourites/Contacts; repeat-call ring = 2nd call in 3 min | People/Apps/Alarms filters; repeat caller = twice in 15 min |
| Battery-killer checklist | Battery > Unrestricted; remove from Sleeping/Deep sleeping apps, add to **Never sleeping apps**, off "Put unused apps to sleep" | App battery management: auto-launch + foreground + background activity ON, Optimize OFF; exclude from App quick freeze | Standard unrestricted exemption only |

Consequences for the app design:
- **One codebase, no OEM branches in DND code.** Only branch (a) manufacturer-specific *setup-screen text/deep-links* (try standard intent → catch → manual instructions, never hard-code OEM components), and (b) `targetSdk ≥35` implicit-rule semantics, which apply identically everywhere.
- Samsung-specific trap: do NOT try to drive Samsung Modes/Routines via private intents (One UI 8 blocks third-party routine control). Use the Zen API only.
- Built-in Samsung Sleep Mode / Realme schedules / Pixel Bedtime all merge most-restrictive-wins with your rule — if one stays active, the phone stays silent after your app turns its own rule off. Expected, not a bug.

## 8. Extra MyGITAM extraction attempts (executed on the connected Samsung)

On top of manifest/bundle inspection, these were actually tried against the installed app:

1. **Provider probe:** `content query` on `com.gitamapps.mygitam.fileprovider` and `.FileSystemFileProvider` → `SecurityException: Permission Denial … not exported from UID 10812`. Confirmed closed.
2. **External storage:** `/sdcard/Android/data/com.gitamapps.mygitam/files/` exists but is **empty**; a find over `/sdcard` for `*gitam*`/`*timetable*` returned nothing. No timetable files in shared storage.
3. **Backup rules:** manifest has `allowBackup=true` with `xml/secure_store_backup_rules` / `xml/secure_store_data_extraction_rules` = include `sharedpref/.`, exclude `sharedpref/SecureStore` (expo-secure-store tokens). So SharedPreferences (minus tokens) are *in principle* backup-eligible — but only the `sharedpref` domain, **no databases/files domains**, so AsyncStorage's SQLite store would not be included anyway.
4. **`adb backup` attempt:** ran twice; second run (confirmed on-device) produced a valid `backup.ab` (47 bytes) that decompresses to a **completely empty tar (zero files)**. No app data obtained via backup either.
5. **JS bundle strings:** tokens found include `getTodayTimetable`, `getTimeTable`, `getStaffTimetable`, `Learn_TimetableScreen`, `(student)/timetable.tsx`, hosts `studentmobileapi.gitam.edu`, `gitamappsapi.gitam.edu/api…`, `gstudent.gitam.edu/GetAcademic…?cryptid=…`, plus "[WebView] Failed to build cryptid" — consistent with server-fetched timetable rendered after login, not a local extractable field.

**Bottom line stands:** no timetable data is extractable from MyGITAM by another app on a non-rooted phone — not via providers, shared storage, backup, or `run-as`. Input must come from the user (portal export) or manual entry.

## Sources (selection)

- developer.android.com/reference/android/app/NotificationManager · android/service/notification/ZenPolicy · /about/versions/15/behavior-changes-15#dnd-changes · /about/versions/14/changes/schedule-exact-alarms · alarms scheduling guide · DataStore docs · Settings/PowerManager reference
- AOSP NotificationManagerService / NotificationShellCmd source
- dontkillmyapp.com/realme
- Real­me UI 6.0 / 7.0 manuals (DND settings path)
- Local: `aapt dump xmltree` of com.gitamapps.mygitam base.apk v1.5.5; JS bundle string/URL scan
- GitHub: SUMANTHXT900/BUNKoo-EXTENSION (G-Student DOM→JSON); home-assistant/android #5334 (API-35 implicit-rule confirmation)
