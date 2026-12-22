# Dev setup & protocol

## Prerequisites

- JDK 17 (`java -version`)
- Android SDK: platform `android-35` + build-tools `35.0.0`
  (Android Studio's bundled SDK, or cmdline-tools + `sdkmanager "platforms;android-35" "build-tools;35.0.0"`)
- Git + GitHub CLI (`gh`) — hutps transport with gh credential helper (below)

`local.properties` (gitignored) must point at your SDK:

```properties
sdk.dir=/path/to/Android/Sdk
```

## Clone & first build

```bash
gh auth login            # if not already; add both accounts if you have them
git clone https://github.com/a3hhhhh/hardeep-dnd.git
cd hardeep-dnd
./gradlew testDebugUnitTest lintDebug assembleDebug
```

## GitHub transport protocol (multi-account machines)

gh supports multiple accounts; SSH keys don't switch with gh, so **use HTTPS**:

```bash
gh auth switch --user a3hhhhh --hostname github.com
gh auth setup-git --hostname github.com
git remote set-url origin https://github.com/a3hhhhh/hardeep-dnd.git
```

Pushing then authenticates as the active gh account (`a3hhhhh`) over HTTPS.

## Verified commits (SSH signing)

This repo signs every commit and tag with an SSH signing key that is
registered on the `a3hhhhh` GitHub account (GitHub shows a green **Verified**
badge when: key belongs to the account **and** commit email matches).

Owner-side, once:

```bash
# 1) upload the signing public key (only needed once)
gh ssh-key add ~/.ssh/id_ed25519_edu_sign.pub --type signing --title "a3hhhhh-signing-hardeep-dnd"

# 2) tell git to sign with it, as the account identity
git config user.name "ash"
git config user.email "216126773+a3hhhhh@users.noreply.github.com"   # your account's noreply email
git config gpg.format ssh
git config user.signingkey "$HOME/.ssh/id_ed25519_edu_sign.pub"
git config commit.gpgsign true
git config tag.gpgsign true

# 3) let local git verify signatures
mkdir -p ~/.config/git
echo "216126773+a3hhhhh@users.noreply.github.com $(cat ~/.ssh/id_ed25519_edu_sign.pub)" \
  > ~/.config/git/allowed_signers
git config gpg.ssh.allowedSignersFile "$HOME/.config/git/allowed_signers"
```

Check anytime:

```bash
git log --show-signature -3        # expect: Good "git" signature for 216126773+a3hhhhh@…
git tag -v v5.0.0                  # same for tags
gh api repos/a3hhhhh/hardeep-dnd/commits/<sha> --jq .commit.verification
```

History note: all commits up to and including the rename were rewritten
once (2026-12-22) to this identity/signature; a local pre-rewrite bundle
was kept out of the repo. Don't rewrite published history again casually —
force-push breaks anyone's clone freshness.

## Release signing (your own keystore)

```bash
keytool -genkeypair -keystore app/autodnd-release.keystore \
  -alias autodnd -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=HardeepDND, O=Personal"
cp keystore.properties.sample keystore.properties   # fill real passwords, chmod 600
```

`keystore.properties` and `*.keystore` are gitignored. **Back them up
offline** — losing them means existing installs cannot be updated in place.
`./gradlew assembleRelease` then produces a signed APK; verify with
`apksigner verify --print-certs <apk>`.

## Everyday loop

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug   # before committing
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Follow `docs/DEVELOPMENT.md` for commit/tag conventions. Publishing a
release (tag → GitHub Release → `latest.json`) is in
`docs/UPDATE_MANIFEST.md`; distribution (F-Droid/Obtainium) in
`docs/DISTRIBUTION.md`.
