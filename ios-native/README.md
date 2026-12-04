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
      Batch4Models.swift         # journal / wishlist / bucket / timeline /
                                 # open-when / notes / love store / watch /
                                 # discoveries
      Batch4Api.swift            # those endpoints, same shapes as the site
      Batch4Logic.swift          # Advent, love store, secrets + journey,
                                 # milestones, achievements, On this day,
                                 # photo of the day, Our Story, watch sync
                                 # (pure, tested)
      OpenWhenData.swift         # the eight Open-when letters, verbatim
                                 # (Luke's own words, 29 Nov 2026)
      GalleryUpload.swift        # photo upload: re-encode as JPEG, raw
                                 # Google Photos upload with progress,
                                 # register in the gallery
      AppState.swift             # who is signed in, where we are
      Views/                     # Login, Hub, Mood, Bathroom, Calendar, Plant,
                                 # Gallery, Whiteboard, Vault, custom-mood form,
                                 # Games + Save the heart, Our Word, Four in a
                                 # Row, Bubble Pop, Color Tap, Ball course,
                                 # Date spinner, Would you rather, Fidget balls,
                                 # Journal, Wishlist, Bucket list, Timeline,
                                 # Messages (notes + Open-when), Love store,
                                 # Achievements, Advent, Photo of the day,
                                 # Milestones, Our Story, On this day, Secrets
                                 # journey, Watch together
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

## Remaining site areas (batch 4)

- Journal: entries list + write, same storage as the site
  (GET/POST /api/journal), delete your own.
- Wishlist: items list, add, mark bought, remove (GET/POST
  /api/wishlist), with links and prices.
- Timeline: moments newest first, add with a date/title/story and an
  optional gallery photo, delete your own (GET/POST /api/timeline).
  A moment's photo is a gallery reference, resolved to a fresh URL
  on load like the site does.
- Messages: notes (leave, edit, delete, protect/unprotect — the
  server's rules mirrored so the buttons never lie) plus the eight
  Open-when letters in Luke's own words, from GET /api/open-when
  with the built-in copy as the website's own fallback. Luke can
  edit a letter's wording from the letter sheet.
- Love store: the site's ten promises at their verbatim costs,
  bought with the shared playful-token balance (love-buy deducts,
  then the app adds the "Love promise: … (for …)" calendar event
  like the site does), pending promises with "Mark done", and
  Charlotte's kiss-welcome banner (she can toggle it; Luke sees it).
- Achievements: the site's eighteen badges, verbatim, checked
  against the same live sources the site reads (notes, photos,
  tokens + finds, bathroom check-ins, vault, journal, mood days),
  with the live counts row on top.
- Advent calendar: the site's 25 surprises in the site's shuffled
  grid order. A door opens on its day and stays open after that;
  opened doors are saved on this device only, like the site's
  localStorage. Token doors award their tokens once — re-opening
  never pays twice.
- Photo of the day: one gallery photo per day, picked with the
  same FNV-1a hash of the Perth date key, so both phones see the
  same photo.
- Milestones: days together since 26 Oct 2026, the next round-number
  milestone, current/longest mood streaks, and totals (moods,
  calendar events, photos, journal entries) — all computed live
  from real stored data, never invented.
- Our Story: a timeline built live from timeline moments, calendar
  events, one mood marker per month, gallery photos and fixed
  milestones — same sources and same skip rules as story.js
  (no calls, quiet days, shifts, test events). Share copies the
  site's share text.
- Bucket list: items, add, check off, remove (GET/POST
  /api/bucket-list), done and still-to-do grouped.
- On this day: a look back at real memories from past years —
  moods and gallery photos. Same month-day in a past year wins,
  otherwise the most recent past memory, labelled honestly
  ("a year ago today", "last week", …). It never invents a memory.
- Secrets journey: the three whispers, the riddle (its lines are
  the whispers), the five glimmers of starlight, same three stages
  as the site — tiles in a grid instead of shimmering spots over a
  picture. Progress is saved on this device and mirrored to the
  server best-effort via the question-room 'discover' action.
  The Grand Journey lives here too: all five clues in one place
  (the site shows one gold key per page; the app has no floating
  key), same riddles, answers, words and final message.
- Watch together: the shared queue + now-playing state
  (/api/watch-together), polled fast while playing, slower when
  idle. No embedded player — Google killed the Android Player API
  in May 2023, so like the Android app it opens the YouTube app at
  the shared sync position (`t=` parameter, `youtube://` deep link
  when the app is installed) and broadcasts the play press so the
  other phone can follow along.
- Gallery photo upload: pick from Photos (PHPicker), choose albums
  (or make a new one), and it saves to our shared Google Photos
  account with a real progress bar, then registers in the gallery
  — the website's own upload flow. Photos are re-encoded as JPEG
  on-device first (iPhone photos arrive as HEIC, which the site
  rejects). Video upload is still on the website.

## Deliberately not in this batch

Native video upload, in-app update check, offline queue for
mood/bathroom, full Mac polish, final README/docs pass. They come
as the final batch on this same branch.
