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
      GamesLogic.swift           # hangman / Our Word / Four in a Row / Bubble Pop /
                                 # Color Tap / ball course / spinner / would-you-
                                 # rather / fidget-ball physics (pure, tested)
      GamesData.swift            # Our Word answers + valid words, WYR questions
                                 # (generated verbatim from the site's lists)
      GamesApi.swift             # playful tokens + Would you rather endpoints
      TonePlayer.swift           # generated game tones (AVAudioEngine)
      AppState.swift             # who is signed in, where we are
      Views/                     # Login, Hub, Mood, Bathroom, Calendar, Plant,
                                 # Gallery, Whiteboard, Vault, custom-mood form,
                                 # Games + Save the heart, Our Word, Four in a
                                 # Row, Bubble Pop, Color Tap, Ball course,
                                 # Date spinner, Would you rather, Fidget balls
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

## Games (batch 3)

- Games hub (games.html): Save the heart, Our Word, Four in a Row,
  Bubble Pop, Color Tap, Ball course, Date Night Spinner and Would you
  rather, with the love-token balance (🪙) from
  /api/question-room?view=playful-state, awarded through the same
  playful-award endpoint the site uses.
- Save the heart (hangman.js): the site's 30 love words, six pips, five
  tiles, on-screen keyboard (plus the physical keyboard on Mac), +5
  tokens on a win, wins and streak saved on this device.
- Our Word (our-word.js): one shared five-letter word a day, picked
  from the Perth date with the same FNV-1a hash, so both of them get
  the same puzzle; Wordle-style tiles, 6 guesses, +5 tokens on a win,
  streak and share grid saved on this device. The 200 answers and
  1,995 valid guesses are generated verbatim from the site's lists
  (GamesData.swift).
- Four in a Row (four-in-a-row.js): pass-and-play, first to four wins,
  disc-colours picker (saved on this device), falling-disc animation,
  +5 tokens to the winner, +1 on a draw.
- Bubble Pop (bubble-pop.html): 60 seconds, combos pay off, one token
  per bubble popped at the end; Frenzy (5 tokens, 2× for 10s) and +10s
  (3 tokens) spend tokens like the site. Sounds are generated tones
  (TonePlayer, AVAudioEngine): the site's 400 + combo*30 Hz triangle
  pop, the two-note power-up jingle and the two-note ending.
- Color Tap (color-tap.html): 30 seconds, tap the button matching the
  WORD not the ink; best score kept on this device.
- Ball course (ball-course.js): build a course from the site's 12
  emoji stickers (tap to add, drag to move, × to remove), drop balls
  that bounce off the stickers and roll to the floor; the course is
  saved per user on this device. The physics is the site's own numbers
  (gravity 0.35, floor bounce 0.72, sticker bounce 0.8), no engine.
- Date Night Spinner (date-spinner.js): the wheel from the same 10
  ideas and 4 categories, custom ideas on this device (12 max), and
  "That's the one!" locks tonight's plan in.
- Would you rather (would-you-rather.js): one shared question a day
  from the site's 365 (day number modulo the list), picks shared via
  /api/would-you-rather, a match earns each of them 2 tokens, match
  streak + 7-day history. Falls back to a per-device game, saying so
  plainly, when the shared API cannot load.
- Fidget balls (ui-bouncy-balls.js): a toggle on the Hub, off by
  default on phone like the site; balls fall and pile into a compact
  centred heap at the bottom of the screen, max 160 settled balls.
  Native animation, no WebView.

## Deliberately not in this batch

Journal, wishlist, timeline, watch together, messages/Open when,
love store, achievements, Advent, photo of the day, milestones, Our
Story, bucket list, On this day, Secrets journey, video upload,
update check, offline queue, full Mac polish. They come as later
batches on this same branch, reusing the data layer here.
