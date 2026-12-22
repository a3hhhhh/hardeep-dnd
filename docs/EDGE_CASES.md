# Edge cases — background execution, external DND, compatibility, signing

## 1. Background execution: the app does NOT need to stay running

There is no "inject into a running process" step, and none is needed:

- `AlarmManager` alarms are held by the **system process** (`system_server`),
  not by our app. With the app swiped away — even with its process dead —
  Android still delivers the alarm at the exact minute.
- Delivery is a sanctioned injection point: an explicit `PendingIntent`
  broadcast to `AlarmReceiver`. Android **creates the app process on demand**
  for that broadcast, the receiver applies DND in a few ms, arms the next
  alarm, and the process is free to die again.
- **Battery-optimization exemption** (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`)
  is still worth granting: it stops OEM/AppOps from *deferring* the receiver
  and lifts exact-alarm quotas. It does not keep a process alive.
- **Notification permission is irrelevant to scheduling.** We post no
  notifications for DND actions; the receiver runs with or without
  `POST_NOTIFICATIONS`. (That permission is used only for the optional
  "update available" alert, and only when already granted.)
- Keeping a foreground service / persistent process alive to "watch the
  clock" would waste battery, be killed by ColorOS/Samsung anyway, and is
  restricted on Android 12+. We deliberately do none of that.

## 2. External DND conflicts — can we override them?

Reality matrix (Android 15+, our targetSdk 35):

| Situation | Can our app force it? | What we do instead |
|---|---|---|
| We want DND **ON**, user/other rule is OFF | ✅ Yes — most-restrictive-wins: our implicit rule silences regardless | Quick sessions & red periods just work |
| We want DND **OFF**, user QS-tile DND is ON | ❌ No public API can cancel another owner's rule | Detect via scan, warn in banner + Preferences scan card |
| Samsung Sleep/Modes rule active | ❌ Same (owned by Samsung system apps) | Scan lists it; banner explains |
| OxygenOS/ColorOS schedule or Bedtime active | ❌ Same (owned by OPlus system) | Scan lists it |
| Digital Wellbeing Bedtime / other automation app | ❌ Same (owned by that app) | Scan lists owner package |
| Our own rule stuck on | ✅ Yes — `setInterruptionFilter(ALL)` removes it | Reconciler every alarm/boot/15 min |

Techniques that exist, and why we don't use the forceful ones:
- **TargetSdk ≤ 34** retains old *global* `setInterruptionFilter` semantics
  and could cancel manual DND. Rejected: it fights the platform direction,
  Play requires target 35+ (36 from Aug 2026), and overriding a user's manual
  silent is hostile UX. Our app targets 35+.
- **Accessibility automation** tapping QS tiles: fragile, Play-policy hostile,
  OEM-dependent. Rejected.
- **Chosen technique — scan + surface:** `DndController.scan()` enumerates all
  automatic Zen rules (owner package, name, enabled, filter). Conflicts are
  detected and explained where the user can act (banner + scan card).

## 3. Edge-case catalogue

| Case | Behaviour |
|---|---|
| User toggles QS DND mid-class (off) | Respected until next transition; our rule re-applies only at next slot start |
| User toggles QS DND mid-break (on) | Stays on after our OFF at class end; banner warns (external rule) |
| Samsung Sleep Mode / OxygenOS Bedtime overlaps class | Both rules merge (most restrictive); scan card identifies owner |
| DND-access revoked in Settings | `applyMode` returns false; Setup tab shows not-granted; alarms keep firing harmlessly |
| Exact-alarm permission revoked | Scheduler falls back to inexact alarm (never early, maybe late); Setup tab flags it; WorkManager reconciler catches up within ~15 min |
| Force-stop | All alarms/receivers paused by Android until user opens app again (unavoidable, stated in Setup) |
| Reboot mid-class | `BOOT_COMPLETED` receiver reconciles immediately after unlock (DND restored) |
| Reboot before first unlock | Waits for `BOOT_COMPLETED` (post-unlock) — alarms before unlock are not promised |
| App update (sideload new APK) | `MY_PACKAGE_REPLACED` re-arms; **signature must match** or Android treats it as a new app (see §5) |
| Timezone / clock change | `TIMEZONE_CHANGED` / `TIME_SET` receivers recompute next transition |
| DST spring-forward (skipped hour) | Slots in the skipped hour simply don't exist that day; next valid transition fires |
| Slot crossing midnight | Not supported by grid (08:00–16:00); quick sessions handle one-offs with absolute end times |
| Quick session overlaps class slot | Temp session wins (priority order), then schedule resumes |
| Profile switched mid-slot | Desired state recomputed immediately (mutate → reconcile) |
| Airplane mode / offline | Scheduling is 100% local; only the updater needs internet and fails softly |
| GitHub API rate-limit (403) | Updater shows the HTTP code; background check retries next cycle; nothing else affected |
| Work profile / managed profile | Zen API unsupported there (AOSP); use the personal profile |
| OEM quick-freeze / sleeping-apps (ColorOS/Samsung) | Can swallow receiver delivery despite exact alarms until Setup-tab steps are done; 15-min reconciler is the safety net |

## 4. Compatibility: Android 11+, no Play services, custom ROMs

- `minSdk = 26` (Android 8) — Android 11, 12, … 16 all covered; newer APIs
  (`canScheduleExactAlarms`, `POST_NOTIFICATIONS`) are version-guarded.
- **Zero Google Play services dependency**: no GMS/Firebase imports anywhere;
  DND, alarms, WorkManager (JobScheduler-based), DataStore and the GitHub
  updater (plain HTTPS) all work on LineageOS/custom ROMs without GMS.
- Exact-alarm and battery-optimization settings screens use standard AOSP
  intents with try/catch fallbacks for OEM variants.
- Caveat: some custom ROMs re-add their own battery killers — the Setup-tab
  checklist (and ROM equivalents) still applies.

## 5. Signing & install trust (Play Protect)

- **Debug builds** are signed with the public debug key → Play Protect and
  installers flag them more readily. **Release builds** are now signed with a
  personal upload key (`app/autodnd-release.keystore`, generated locally;
  passwords only in gitignored `keystore.properties` — back both up offline;
  losing them means existing installs cannot be updated in place).
- Self-signing is **free** and gives signature continuity, but it does not
  transfer Google's reputation: sideloaded APKs from an unknown developer can
  still show "unknown developer"/Play Protect warnings on first install.
- The only official Google trust path is **Play Console** (one-time $25
  developer fee): Play's app signing itself is free (Google encrypts/holds the
  signing key; you keep the upload key), and Play distribution builds the
  reputation that silences warnings.
- Free alternatives for trust/distribution: publish source + signed releases
  on GitHub with SHA-256 checksums (what the in-app updater expects), or an
  F-Droid repository (free, open-source only).
- **Switching from a debug install to the release signature requires an
  uninstall first** (Android forbids signature-changing updates); DataStore
  data is lost on uninstall — timetable is quick to re-enter, and this only
  affects the one-time switch.
