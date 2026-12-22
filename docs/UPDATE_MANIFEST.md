# Updates: JSON manifest pull (why not "push")

## The honest model

GitHub **cannot push to a phone**. No service can initiate a connection to
an app that is not running/reachable — "push" on Android means FCM (Google
Play services, a server holding your device token) or your own always-on
server + socket. Both are deliberately out of scope for this app
(no-telemetry / no-GMS rules).

What we do instead is the standard privacy-preserving equivalent:

1. **The app fetches one tiny JSON file** — `latest.json` — from the repo
   *the user configured in Preferences*. Nothing else is ever downloaded
   automatically; the APK itself is fetched only when the user taps
   "Download update APK" (opened in the browser).
2. GitHub's job is only to *hand out* that JSON (and the release APK) over
   plain HTTPS when asked. GitHub never contacts the phone.
3. Checks happen: manually (button), and in the background by the existing
   15-min reconciler — **only if** the user enabled update checks.
4. Fallback: if `latest.json` is missing/404, the app asks the GitHub
   Releases API for the latest release instead.

This is also how the "Test connection to GitHub" button works: one GET to
`api.github.com`, reporting HTTP code + latency, only on tap.

## Publishing a new version (release checklist)

1. Bump `versionName`/`versionCode` in `app/build.gradle.kts`, commit
   (`chore(release): bump version to X.Y.Z`), tag `vX.Y.Z`.
   See `docs/DEVELOPMENT.md`.
2. `./gradlew testDebugUnitTest lintDebug assembleRelease`
3. Create a GitHub Release for the tag; upload the signed APK
   (`app-release.apk`, renamed e.g. `autodnd-vX.Y.Z-release.apk`) as an asset.
4. Update `latest.json` on the repo's **default branch** (template:
   `update-manifest.example.json` in this repo):

   ```json
   {
     "versionName": "2.4.0",
     "versionCode": 5,
     "apkUrl": "https://github.com/YOURNAME/YOURREPO/releases/download/v2.4.0/autodnd-v2.4.0-release.apk",
     "pageUrl": "https://github.com/YOURNAME/YOURREPO/releases/tag/v2.4.0",
     "notes": "What changed in this release"
   }
   ```

   `versionName`/`versionCode` are plain values; `apkUrl` is what the
   "Download update APK" button opens. Keep the signature identical to the
   previous release or Android will refuse the in-place update.
5. Users with update checks enabled pick it up within ~15 min (background
   pull) or instantly via *Check for updates*. No account, no push server,
   no telemetry — the manifest fetch is a normal anonymous HTTPS GET.
