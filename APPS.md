# Charlotte & Luke — iOS app

A real installable iPhone app for the site, built with **Capacitor**.
This branch is **iOS only** — there is no `android/` folder and no
`src-tauri/` desktop project here. (The old Android + Tauri work still
exists on the `feature/native-apps` branch if it is ever wanted again.)

## Honest note: what this app is

This is a native shell around the live site
(`https://charlotte-3ts.pages.dev`), not a rewrite of the site in Swift.
The app opens the live site in the iPhone's system web view, so login,
the calendar, moods, the APIs and realtime features all work exactly as
on the web — and the app never needs an update when the site changes,
because it loads the live site every time. The trade-off: the app needs
the internet (the site is a live service anyway), and it will not feel
faster than the site in Safari — it is the same site, just installed as
its own app with its own icon, instead of a tab in a browser.

The one layout change for app mode: the "Add to home screen" banner is
hidden inside the native app, since the site is already installed there
(`assets/js/install-prompt.js` checks for `window.Capacitor`). Nothing
else about the site was redesigned.

## Apple: no paid account needed

You do **not** need a paid Apple Developer account for any of this. A
free Apple ID is enough — Xcode lets you sign with a "personal team"
and install the app on your own devices. Limits of the free route: the
app certificate lasts 7 days, so you re-sign/re-install about once a
week, and you can only install on your own devices (no App Store).
That is all Luke needs.

## iOS (free Apple ID, no paid account)

**What you need:** a Mac with Xcode (free from the Mac App Store) and a
free Apple ID. You cannot build iOS apps on Linux or Windows — the
Xcode project in `ios/` can only be opened and built on a Mac.

1. On the Mac, in this repo: `npm install`, then `npx cap sync ios`
   (copies the config + offline fallback page into the Xcode project).
2. Open `ios/App/App.xcodeproj` in Xcode. (Open the `.xcodeproj` —
   Capacitor 8 uses Swift Package Manager, not CocoaPods, so there is
   no `.xcworkspace` and no `pod install` to run. Xcode fetches the
   Capacitor Swift package the first time it opens the project, which
   needs an internet connection.)
3. Select the **App** target → **Signing & Capabilities** → tick
   **Automatically manage signing** → pick your **Personal Team**
   (your free Apple ID — add it in Xcode → Settings → Accounts if it
   is not there). No paid developer account is needed; leave the
   bundle ID as `com.charlotte.luke`.
4. Plug in the iPhone, pick it as the run destination, press Run.
   Xcode installs the app on the phone.
5. On the phone the first time: Settings → General → VPN & Device
   Management → trust your Apple ID.
6. The free certificate lasts **7 days** — after that, plug the phone
   in and press Run again to re-sign. (AltStore automates this over
   Wi-Fi if you get tired of the weekly plug-in.)

## App icon & splash screen

Done — no placeholder left. The app icon is the site's real icon
(`icons/icon-512.png`, the gold heart on navy) at 1024×1024, and the
launch screen is the same gold heart on the site's navy gradient, in
light and dark variants.

To regenerate them after the site icon changes, edit the sources
`assets/icon.png` (1024×1024) and `assets/splash.png` (the heart on a
transparent background), then run:

```sh
npx @capacitor/assets generate --ios
```

(The tool flattens the splash onto black, so the navy-gradient splash
files in `ios/App/App/Assets.xcassets/Splash.imageset/` were finished
by hand afterwards — if you re-run the tool, check the splash
background is navy again, not black.)

## Files

| Path | What it is |
| --- | --- |
| `capacitor.config.json` | Capacitor config — app id `com.charlotte.luke`, live site URL |
| `ios/` | Capacitor iOS project (Xcode) |
| `apps/capacitor-web/` | Tiny offline fallback page bundled in the app |
| `assets/icon.png` | Source for the app icon (1024×1024, from `icons/icon-512.png`) |
| `assets/splash.png` | Source for the splash screen (gold heart, transparent background) |
| `tests/ios-app.test.mjs` | Tests that the iOS project is valid and points at the live site |

## What has not been tested yet

No iPhone build has been run from this branch. There is no Xcode on
the Linux machine this was prepared on, so no `.ipa` was built and
nothing was installed on a phone. The first real build has to happen
on Luke's MacBook Air in Xcode, following the steps above.
