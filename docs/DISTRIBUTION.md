# Distribution: Obtainium & F-Droid

The app is built for three channels, in order of effort. All of them work
because the repo already has: signed releases with downloadable APKs,
SemVer tags, a `latest.json` manifest, **no telemetry**, and **no Google
Play services dependency** (LINEAGE/custom-ROM friendly).

## 1. Obtainium (easiest — works today, no code changes)

Obtainium tracks a GitHub Releases URL and notifies/installs updates itself.

For users:

1. Install Obtainium (from its GitHub releases or F-Droid).
2. **Add App** → paste `https://github.com/a3hhhhh/hardeep-dnd`
   (Source: GitHub Releases).
3. Leave defaults: it picks the APK asset from the **latest full release**.
   (Optionally enable "include pre-releases" to also track the
   preview builds — v1.0.0–v4.0.0 are published as GitHub prereleases.)
4. Obtainium then polls GitHub itself and offers the update — the app
   doesn't need to do anything, and our in-app updater can stay off.

Asset naming matters for Obtainium's picker: stable release assets are
named like `hardeepdnd-vX.Y.Z-release.apk` (one APK per release).

## 2. The in-app updater (already built in)

Users who get the APK directly can enter `a3hhhhh/hardeep-dnd` in
Preferences. The app fetches `latest.json` from this repo (see
`docs/UPDATE_MANIFEST.md`) and offers the download. No account, no push
server, no telemetry.

## 3. F-Droid (official repo — most trust, most setup)

F-Droid builds apps **from source** on their servers; your signed APKs are
not used. Requirements this repo now meets: free license (`LICENSE`,
GPL-3.0), buildable with Gradle, no non-free dependencies (AndroidX only),
no tracking (our selling point).

To submit (one-time, in the `fdroiddata` repo):

1. Fork `https://codeberg.org/fdroid/fdroiddata`, branch, add
   `metadata/com.a3hhhhh.hardeepdnd.yml` (template below).
2. Open a merge request; F-Droid builds it, checks reproducibility against
   a developer-signed build if available, and merges if clean.
3. After merge, `AutoUpdateMode`/`UpdateCheckMode` below tracks your tags
   automatically — every new signed tag becomes an F-Droid update.

Template (`metadata/com.a3hhhhh.hardeepdnd.yml`):

```yaml
Categories:
  - System
License: GPL-3.0-only
AuthorName: meoww
SourceCode: https://github.com/a3hhhhh/hardeep-dnd
Issues: https://github.com/a3hhhhh/hardeep-dnd/issues
RepoType: git
Repo: https://github.com/a3hhhhh/hardeep-dnd.git

Builds:
  - versionName: 5.0.0
    versionCode: 8
    commit: v5.0.0
    subdir: app
    gradle:
      - yes

AutoUpdateMode: Version
UpdateCheckMode: Tags %cs/%v
CurrentVersion: 5.0.0
```

Notes:

- F-Droid signs the built APK with the **F-Droid key** for the official
  repo (your personal release key is for GitHub/Obtainium installs — an
  F-Droid install and a GitHub install have different signatures and
  cannot update each other in place; users pick one channel).
- Keep versions/tags in sync: bump `versionName`/`versionCode` in
  `app/build.gradle.kts` (see `docs/DEVELOPMENT.md`) before tagging.
- Self-hosting your own F-Droid repo (with your keystore) is also possible
  via `fdroidserver` — same metadata, served from any static host — but
  the official repo is zero-hosting-cost and builds trust for you.

## What NOT to do

- Don't upload APKs to random mirrors — signature/reputation checks break.
- Don't enable Play-services-only components for distribution features
  (they'd break custom-ROM users and the no-GMS rule).
- Don't auto-download APKs in-app; user-tap download from the manifest is
  the deliberate design (see UPDATE_MANIFEST.md).
