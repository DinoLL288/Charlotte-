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
      CalendarLogic.swift        # month grid, event times, device-sync items
      PlantLogic.swift           # plant stages, watering history times
      GalleryLogic.swift         # photo resolving, sticker sizes
      WhiteboardLogic.swift      # stroke normalising, HSV <-> hex
      VaultCrypto.swift          # AES-GCM + PBKDF2, base64url, password tools
      CustomMoodLogic.swift      # custom-emoji / mood-name validation
      CalendarSync.swift         # EventKit device-calendar copy
      PhotoCutout.swift          # Vision foreground mask for stickers
      AppState.swift             # who is signed in, where we are
      Views/                     # Login, Hub, Mood, Bathroom, Calendar, Plant,
                                 # Gallery, Whiteboard, Vault, custom-mood form
                                 # (+ shared pieces)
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
  "add your own emotion" form (name + emoji) is in this batch too.
- Bathroom check-ins: live status for both of us, tap to flip
  ("I'm going now" / "I'm back", optimistic like the website),
  leaderboard (Today / This month / This year / All time), break history
  grouped by day.
- Live sync first, like the Android app: mood and bathroom each hold a
  WebSocket to the question room (`wss://…/api/question-room`, rooms
  `2000-01-07` and `2000-01-01`); a `refresh` / `bathroom` message
  reloads, so the other person's mood or check-in arrives on its own.
  The socket reconnects itself after a drop and pings every 30s.
- Calendar: month grid with both people's events, add/edit/delete,
  drag an event onto another day to move it, a list view, the
  WhatsApp-call log, and sync — the site has no Google/Apple API sync,
  it hands out a private .ics feed, so the app copies events to the
  local device calendar (EventKit, permission prompt, "Us · Charlotte
  & Luke") and offers the feed link (with rotate). If calendar access
  is denied the screen says so plainly.
- Our plant: stage and growth from total waters, the Water button
  (same endpoint as the site — once per person per Perth day),
  watering history, rename.
- Gallery: the list renders before the slow Google URLs resolve
  (B2 photos carry signed URLs; Google Photos ones resolve in the
  background with a server-minted token + batchGet), albums, photo
  detail, and "Google Photos connected" only when the server says so.
  Photo stickers: turn any photo into a sticker, with the background
  cut out via Vision's foreground mask (graceful fallback to the
  whole photo when the mask is unavailable — never a crash, never a
  silently faked cut-out).
- Whiteboard: shared drawing canvas, true fullscreen (full-screen
  cover on iOS, window fullscreen on macOS), free colour picker
  (presets + native picker + HSV), brush sizes, squared paper,
  eraser, undo, clear, 2-second poll live sync like the site.
- Vault: our little safe — a shared passphrase (10+ characters)
  seals logins with AES-GCM (PBKDF2-SHA256, 310k iterations) before
  anything reaches the site. Auto-locks after 5 idle minutes and the
  moment the app backgrounds, and on leaving the screen.
- Custom moods: the "add your own emotion" form — name + emoji,
  validated the same way the server does, saved forever via
  /api/custom-moods, then it appears in the Mood screen's grid. Your
  own custom moods can be deleted from the same form.

## Deliberately not in this batch

Games (incl. Save the heart), journal, wishlist, timeline, watch
together, messages/Open when, love store, achievements, Advent,
photo of the day, milestones, Our Story, bucket list, On this day,
Secrets journey, video upload, update check, offline queue, full Mac
polish. They come as later batches on this same branch, reusing the
data layer here.
