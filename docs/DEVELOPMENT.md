# Development — version control & code health

## Branching & commits

- One long-lived branch: `main`. Work directly on it in small steps (personal project).
- **Small commits, one concern each.** Message format (Conventional Commits):

  ```
  type(scope): short imperative summary

  Optional body: why, not just what. Wrap at ~72 chars.
  ```

  Types: `feat` (new feature), `fix`, `refactor` (no behaviour change),
  `docs`, `test`, `chore` (build/release/tooling).
  Scopes: `app`, `timetable`, `grid`, `schedule`, `ui`, `prefs`, `update`, `docs`.
  Examples: `feat(grid): add 50-minute college period model`,
  `test(grid): cover always-free periods`, `chore(release): bump version to 2.1.0`.

- Every commit should build: `./gradlew testDebugUnitTest assembleDebug` green
  before committing. Never commit build outputs (`*.apk`, `build/` are gitignored;
  APKs are published as GitHub Release assets instead).

## Versioning & tags

- App version lives in `app/build.gradle.kts`: `versionName` (e.g. `2.1.0`)
  and `versionCode` (integer, +1 every release).
- Tag releases with annotated SemVer tags: `vMAJOR.MINOR.PATCH`
  (`git tag -a v2.1.0 -m "AutoDND v2.1.0 — 50-minute period grid"`).
- PATCH = fixes, MINOR = features, MAJOR = breaking changes / redesigns.
- GitHub Releases: create a release from the tag and upload the debug APK as
  asset — that is what the in-app updater (Preferences) checks.

## Code health rules

- Keep logic pure and testable: schedule maths lives in `data/` with no Android
  types (`ScheduleEngine`, `TimetableGrid`); Android wrappers stay thin.
- Functions small; UI composables render state + emit events, mutations funnel
  through `AppRoot.mutate(...)` + `AlarmScheduler.reconcile(...)`.
- No new third-party dependency without asking "does it phone home?"
  (this app's rule: no analytics/telemetry/ads SDKs, ever — see README Privacy).
- No hardcoded user values (repo names, URLs with usernames): user settings
  belong in Preferences/DataStore.
- Format with `.editorconfig` (4-space indent, LF, max 120 cols for Kotlin).
- Before a release: run tests + build, update `versionName`/`versionCode`,
  rebuild APK, tag, publish GitHub Release with the APK attached.

## Local git identity

This repo was initialised locally with a placeholder identity
(`gatorzz <gatorzz@localhost>`). Before pushing to GitHub for the first time,
set your real one and amend the history:

```bash
git config user.name "Your Name"
git config user.email "your@email"
git rebase --root --exec 'git commit --amend --no-edit --reset-author'  # optional, pre-push only
```
