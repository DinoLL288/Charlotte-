# Charlotte & Luke — native Apple apps

Fully native Swift/SwiftUI apps for the Charlotte & Luke site — no WebView,
no Capacitor, no pods, zero external dependencies (URLSession +
URLSessionWebSocketTask only). Same site, same account, same data: anything
done in the app shows up on the website and vice versa.

> **Not built yet.** There is no Xcode or Swift toolchain on the Linux VM
> this was written on, so nothing here has compiled or run. The first real
> build is on Luke's Mac (see below).

## Layout

```
ios-native/
  CharlotteLuke.xcodeproj        # one project, three targets
  CharlotteLuke/
    Shared/                      # compiled into BOTH apps (and the tests)
      Theme.swift                # site palette: navy #0d2c44 → #2a78a8, gold
      Models.swift               # login / mood / custom mood / trackers / bathroom
      ApiClient.swift            # https://charlotte-3ts.pages.dev, Origin header,
                                 # gallery_session cookie sent by hand
      SessionStore.swift         # user in UserDefaults, token in the Keychain
      QuestionRoomSocket.swift   # live room over URLSessionWebSocketTask
      MoodLogic.swift            # mood normalising, stats, 30-day trend (Perth days)
      BathroomLogic.swift        # break pairing, leaderboard, day labels
      AppState.swift             # who is signed in, where we are
      Views/                     # Login, Hub, Mood, Bathroom (+ shared pieces)
    iOS/CharlotteLukeApp.swift   # iPhone + iPad, NavigationStack
    macOS/CharlotteLukeMacApp.swift  # real Mac app: sidebar, Cmd+1/2/3
    Resources/Assets.xcassets    # app icons from icons/icon-512.png,
                                 # navy/gold splash, gold accent
  CharlotteLukeTests/            # XCTest for the data layer + mood/bathroom logic
  generate-project.py            # regenerates the .xcodeproj (deterministic UUIDs)
```

## Targets

| Target | Bundle id | What it is |
| --- | --- | --- |
| CharlotteLuke | `com.charlotte.luke.native` | iOS app, iPhone + iPad, "Designed for iPhone/iPad on Mac" on |
| CharlotteLukeMac | `com.charlotte.luke.native.mac` | real macOS app (sidebar, resizable window, menu commands) |
| CharlotteLukeTests | `com.charlotte.luke.native.tests` | unit tests, no host app |

## Build (on Luke's Mac)

1. Open `CharlotteLuke.xcodeproj` in Xcode.
2. Pick a scheme: **CharlotteLuke** (iPhone/iPad) or **CharlotteLukeMac**.
3. Signing & Capabilities → Team → your personal team (free Apple ID).
   The iPhone build uses a 7-day certificate — re-sign weekly.
4. Run. For the iPhone scheme, pick your iPhone as the run destination.
5. Tests: `xcodebuild test -scheme CharlotteLuke` (or Product → Test in Xcode).

No provisioning profiles, entitlements, or extra setup needed — the app
only talks to the site over HTTPS/WSS and stores its session in the
Keychain. If Xcode complains the bundle id is taken, it isn't: both ids
are new (the Capacitor app is `com.charlotte.luke`).

## What's in this batch

- Login (same `/api/auth/login` as the website; session cookie in the
  Keychain, username on-device), session restore on launch, sign out.
- Hub: latest moods from `/api/trackers`, tiles for Mood and Bathroom.
- Mood tracker: all 13 moods, intensity 1–5, note, delete, month calendar
  with both people's moods, this-month stats, 30-day trend, partner card.
  Custom moods load from `/api/custom-moods` and show in the grid; the
  data model already carries a custom emotion (name + emoji) — the add
  form comes in a later batch.
- Bathroom check-ins: live status for both of us, tap to flip
  ("I'm going now" / "I'm back", optimistic like the website),
  leaderboard (Today / This month / This year / All time), break history
  grouped by day.
- Live sync first, like the Android app: mood and bathroom each hold a
  WebSocket to the question room (`wss://…/api/question-room`, rooms
  `2000-01-07` and `2000-01-01`); a `refresh` / `bathroom` message
  reloads, so the other person's mood or check-in arrives on its own.
  The socket reconnects itself after a drop and pings every 30s.

## Deliberately not in this batch

Calendar, plant, gallery, whiteboard, vault, games (incl. Save the heart),
journal, wishlist, timeline, watch together, video upload, update check,
offline queue, custom-emotion adding, full Mac polish. They come as later
batches on this same branch, reusing the data layer here.
