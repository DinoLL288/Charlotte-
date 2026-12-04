# Charlotte & Luke — native Android app

A proper native Android app for the Charlotte- site: Kotlin + Jetpack
Compose, no WebView anywhere. It talks to the same live API as the website
(`https://charlotte-3ts.pages.dev/api/*`), so the calendar, moods, plant
and gallery are always up to date — the app never bundles site content.

## What is native in v1

- **Login** — signs in exactly like the website (`POST /api/auth/login`),
  keeps the `gallery_session` cookie in EncryptedSharedPreferences.
- **Hub** — hero photo from the website, Next-up countdown (ticks every
  30s, same words as the site: "Today!", "tomorrow at 6:00 PM",
  "in 3 days"), This week, plant status, latest moods
  (live from `/api/calendar`, `/api/plant`, `/api/trackers`).
- **Calendar** — event list grouped by day; tap "+ Add event" to add one
  (title, date, times, who it is for, repeat, details) or tap an event
  to edit or delete it — same fields and endpoint as the website.
- **Mood** — the 13 built-in moods plus custom moods; log a mood with
  intensity and note, delete one, add/remove custom moods.
- **Plant** — live stage, Water button (once a day each), rename.
- **Gallery** — photo grid (B2 thumbnails + Google Photos resolved live),
  tap for the full-size photo; each tile and the detail view show who
  added the photo ("by … · album · date", "One of us" when unknown).
  Uploads are not in v1 — use the website.

## What is not native yet

Everything else on the website (games, journal, whiteboard, wishlist,
letters, watch-together, and the rest) is not in this app yet — it simply
does not appear. New website features do not appear in the app until the
app is rebuilt with a screen for them; the content on the screens above
stays live automatically.

## Build it (Android Studio, on any computer)

From the repo root in VS Code, press `Ctrl+Shift+B` (default build task:
**Android: Build release APK**) or run `npm run android:build`. The task finds
the Android SDK and JDK 17 automatically, signs the APK, and prints the APK
path. Other VS Code tasks/terminal commands: **Android: Build debug APK** /
`npm run android:build:debug` (unsigned, for local testing), **Android: Install
debug on device** / `npm run android:install`, and **Android: Run unit tests** /
`npm run android:test`.

1. Open this `android-native/` folder in Android Studio (not the repo root).
2. Let Gradle finish syncing (first time downloads the Android Gradle
   plugin, Kotlin and the libraries — a few minutes).
3. Run on a plugged-in phone, or Build → Build App Bundle(s) / APK(s) →
   Build APK(s). The debug APK lands at
   `app/build/outputs/apk/debug/app-debug.apk`.
4. Copy the APK to the phone and tap it to install (allow "install unknown
   apps" for your file manager the first time).

Command line instead: `cd android-native && ./gradlew assembleDebug`
(needs JDK 17 and the Android SDK).

The app installs as `com.charlotte.luke.native`, so it sits alongside the
Capacitor app (`com.charlotte.luke`) instead of replacing it.

## Release build

`versionCode` 2, `versionName` "1.0". The release build is minified
(`isMinifyEnabled`, `isShrinkResources`) and signed from
`keystore.properties` at the `android-native/` root (storeFile,
storePassword, keyAlias, keyPassword) — that file and the keystore
itself are git-ignored and must be backed up separately; losing the
keystore means the app can never be updated. Build it with
`./gradlew assembleRelease` (or Generate Signed App Bundle / APK in
Android Studio). A release APK is signed with a different key than the
debug APK, so it will not install over a debug build — uninstall the
debug app first, then install the release and sign in again.

## Updates via GitHub releases

The app is sideloaded, not on Google Play, so updates come as GitHub
releases on this repo — the app checks for them itself and offers a
Download button that fetches the APK and opens the system installer.

**The convention (the app follows it exactly):**

- Tags are `native-v<versionCode>` — e.g. `native-v3` for
  `versionCode` 3. Bump `versionCode` in `app/build.gradle.kts` for
  every release; `versionName` can stay "1.0".
- One `.apk` asset per release: the signed release APK, named
  `app-release.apk`. It must be built from the `feature/android-native`
  branch and signed with the same keystore as the install it updates,
  or Android will refuse the install.
- The older `android-v1.0` / `android-v1.1` / `android-v1.2` tags
  belong to the Capacitor app and are ignored by this app.

**Automatic releases:** `.github/workflows/android-native-release.yml`
builds the signed release APK and publishes it as
`native-v<versionCode>` on every push to `feature/android-native`
that touches `android-native/` — so once a release is out, the
app's update button has an APK to download. It needs four repository
secrets (repo → Settings → Secrets and variables → Actions):
`ANDROID_KEYSTORE_BASE64` (the release keystore, base64-encoded),
`KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. If any is missing
the job fails with a clear error and publishes nothing — an unsigned
APK is never built or published. The keystore itself must never be
committed; only its base64 form lives in the secret.

**How to publish a release by hand** (if the workflow is not in
place):

1. Pull `feature/android-native`, bump `versionCode`, and build the
   signed release APK (`Ctrl+Shift+B` in VS Code, or
   `./gradlew assembleRelease`).
2. On GitHub, create a release on the `feature/android-native`
   branch (or from the commit you built), tag it `native-v<versionCode>`
   (e.g. `native-v3`), leave it as a full release — not a draft, not
   a prerelease — and attach `app/build/outputs/apk/release/app-release.apk`
   as the asset.

**How the app checks:** on launch and from Profile → "Check for
updates", it asks the public GitHub API for the releases on this repo
(no sign-in), takes the newest release that is not a draft or
prerelease and whose tag is `native-v*`, and compares its versionCode
with the installed build. A newer release with an APK shows a
Download button on the Hub banner and in Profile; the download goes
to the app's private files folder (never a shared folder) and only
ever from a `native-v*` release asset on this repo, then the system
installer opens. The first install from the app needs "Install
unknown apps" turned on for Charlotte & Luke in Settings — the app
sends you to that exact setting. When no `native-v*` release exists
yet, the launch check stays silent and the manual check says so
plainly, falling back to the branch-head check ("pull and rebuild").

The UI is styled to match the website (navy/gold, serif headings,
`ui/SiteComponents.kt` for the shared hero, cards and section titles).

## Tests

`./gradlew testDebugUnitTest` — parsing tests against the real sample
files in `app/src/test/resources` (copies of the site's `data/*.json`)
plus ports of the countdown/week maths from `assets/js/next-up.js` and
`assets/js/calendar-hub.js`.
