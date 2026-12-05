# Charlotte & Luke — native Apple apps

Fully native Swift/SwiftUI apps for the Charlotte & Luke site — no WebView,
no Capacitor, no pods, zero external dependencies (URLSession +
URLSessionWebSocketTask only). Same site, same account, same data: anything
done in the app shows up on the website and vice versa.

> **Not built yet — on this machine.** There is no Xcode or Swift
> toolchain on the Linux VM this was written on, so nothing here has
> compiled or run. The builds now happen in the cloud instead (see
> "Automatic cloud builds" below): GitHub's macOS runner builds both
> apps and publishes them as a release, so Luke never has to build
> on his Mac. The first cloud build is also the first proof the
> project builds at all — until it runs green, treat everything
> here as uncompiled code.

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
      YoutubeUpload.swift        # video upload: resumable YouTube upload
                                 # (16 MB chunks, 308 resume, delegate
                                 # progress), channel check, shelf register
      OfflineQueue.swift         # offline outbox logic: queued ops,
                                 # collapsing, optimistic cache applies
      OfflineStore.swift         # durable queue + cached mood/bathroom/
                                 # calendar/gallery (UserDefaults + JSON)
      OfflineSync.swift          # NWPathMonitor reconnection watcher +
                                 # flush that replays the outbox
      UpdateCheck.swift          # branch-head SHA check for
                                 # feature/ios-native (GitHub API)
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
                                 # journey, Watch together, Video upload
                                 # (+ shared pieces)
    iOS/CharlotteLukeApp.swift   # iPhone + iPad, NavigationStack
    macOS/CharlotteLukeMacApp.swift  # real Mac app: sidebar, Cmd+1/2/3
    Resources/Assets.xcassets    # app icons from icons/icon-512.png,
                                 # navy/gold splash, gold accent
  CharlotteLukeTests/            # XCTest for the data layer + mood/bathroom logic
  VERSION                        # the release version (one integer):
                                 # cloud builds tag apple-v<VERSION>
  generate-project.py            # regenerates the .xcodeproj (deterministic UUIDs)
                                 # AND the two shared schemes, from the
                                 # same ids — xcodebuild on a fresh
                                 # checkout can only see shared schemes
  CharlotteLuke.xcodeproj/xcshareddata/xcschemes/
                                 # CharlotteLuke + CharlotteLukeMac schemes
```

## Automatic cloud builds

`.github/workflows/apple-native-release.yml` (branch
`feature/ios-native`) builds both apps on GitHub's macOS runner —
no Mac, no Xcode needed on Luke's side at all:

- **Trigger:** any push to `feature/ios-native` that touches
  `ios-native/`, or a manual run from the Actions tab.
- **Tests first:** `xcodebuild test` for the `CharlotteLuke` scheme
  on an iPhone 16 simulator. (The Mac scheme has no test run — the
  test bundle is iOS-only — but the Mac app is still compiled.)
- **iPhone:** unsigned archive of `CharlotteLuke`, packaged as
  `CharlotteLuke.ipa`. **Mac:** unsigned build of
  `CharlotteLukeMac`, zipped as `CharlotteLukeMac.zip`.
- **Publish:** one GitHub release tagged `apple-v<VERSION>` with
  both files attached, plus the same files as workflow artifacts
  as a fallback. A failed test or a missing file fails the job and
  publishes nothing — never a partial release.
- **No secrets needed:** both apps are built unsigned
  (`CODE_SIGNING_ALLOWED=NO`), so there is nothing to set up in
  the repo settings.

**Versioning — how a new release happens:** bump the single
integer in `ios-native/VERSION` (then re-run
`ios-native/generate-project.py` so the Xcode build number
`CURRENT_PROJECT_VERSION` follows it) and push. The workflow
refuses to publish over an existing `apple-v` tag, so without a
bump there is no new release — same trap as the Android app's
`versionCode`. The first release is `apple-v1`.

**How the in-app update check sees it:** the app does not read
release tags — it compares its own stamped commit SHA against the
`feature/ios-native` branch head on GitHub. Every cloud release
is built from that branch head, so a new release always shows up
as "a newer build is ready", and the banner points at the release
download.

**Installing the iPhone app from Windows:** download
`CharlotteLuke.ipa` from the release, then install it with
[Sideloadly](https://sideloadly.io/) (free) — plug the iPhone in
(or use Wi-Fi), pick the `.ipa`, sign in with your free Apple ID
when it asks. Sideloadly signs the app with your own Apple ID at
install time. The free certificate lasts **7 days**, so re-install
about once a week (Sideloadly can do it over Wi-Fi once set up).
AltStore works the same way if you prefer it. The phone needs to
trust your Apple ID the first time (Settings → General → VPN &
Device Management).

**Installing the Mac app:** download `CharlotteLukeMac.zip` on
the Mac, unzip it, drag `CharlotteLukeMac.app` to Applications
(or run it from Downloads). The first time, right-click the app
→ Open → Open — it is unsigned, so Gatekeeper blocks a plain
double-click, but right-click Open runs it from then on. No
Xcode, no weekly re-sign. The Mac app does **not** run on
Windows — it is a macOS app; on Windows you want the iPhone
`.ipa` above.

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

**iPhone (`CharlotteLuke`, `com.charlotte.luke.native`):** run
destination is your iPhone; the first time, trust your Apple ID on
the phone (Settings → General → VPN & Device Management). The free
certificate lasts 7 days — after that, plug the phone in and press
Run again to re-sign.

**Mac (`CharlotteLukeMac`, `com.charlotte.luke.native.mac`):** run
destination is My Mac. Same free Apple ID / personal team; no
weekly re-sign for running it on your own Mac. It is a real Mac app
— resizable window, sidebar, menu bar — not the iPhone app in a
phone window.

No provisioning profiles, entitlements, or extra setup needed — the app
only talks to the site over HTTPS/WSS and stores its session in the
Keychain. If Xcode complains the bundle id is taken, it isn't: both ids
are new (the Capacitor app is `com.charlotte.luke`).

The project stamps this build's git SHA into the built app's
Info.plist as `GitCommitSHA` (the "Stamp build commit" run-script
phase in `generate-project.py`, `git rev-parse HEAD` at build time),
so the in-app update check knows what it was built from. It stamps
the built plist, not the checked-in source one, so the working copy
stays clean. If git is unavailable, the stamp is `unknown` and the
check says so plainly instead of guessing.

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
  rejects).

## Final batch (batch 5)

- Native video upload: pick a video from Photos (PHPicker), title /
  description / album, and it uploads to our shared YouTube channel
  as Unlisted with a resumable upload (16 MB chunks, 308 resume, up
  to 3 recoveries, real progress from a URLSession delegate), then
  registers on our video shelf — the website's own upload flow, done
  natively. It checks the site's `youtubeUpload` status flag first
  and the minted token's scope again before uploading, and says
  plainly in-app that upload isn't connected yet if either is false
  — never pretends to upload when it can't. The channel is checked
  against @secretdino.ll27 first, and a different channel asks
  before uploading, like the website does.
- In-app update check: the app bakes its own commit SHA into the
  build (see Build above) and checks the `feature/ios-native`
  branch head on GitHub. A banner on the Hub when a newer build
  exists, plus a manual "Check for updates" row in the Hub's App
  updates card (with this build's short SHA). It only detects and
  prompts — it cannot install, the app is sideloaded, so the banner
  and the card say that plainly, and point at the GitHub Releases
  download (see "Automatic cloud builds" above) instead of at
  rebuilding in Xcode. A failed check is silent on launch and plain
  on a manual check, never an error to dismiss.
- Offline queue for mood + bathroom: mood logs/deletes and bathroom
  check-ins queue durably on-device (UserDefaults + JSON) when
  offline and sync on reconnection, with optimistic display, a
  "N changes waiting to sync" chip, and collapsing (two bathroom
  taps offline send one final state; deleting an offline-only mood
  cancels its queued log). Everything else still needs a connection.
  Sync only fires while the app is running — if it is fully closed
  when the connection returns, it flushes on next open. Mood,
  bathroom, calendar and gallery also show their last saved copy
  offline (read-only, and the screens say so). Android only caches
  mood + bathroom; the calendar/gallery cached read is extra here.
- Full Mac polish: the sidebar covers every screen (including video
  upload), the Go menu covers every section (Cmd+1…9 for the main
  nine), a View menu toggles the sidebar (Cmd+Opt+S), and the
  physical keyboard reaches Save the heart and Our Word on Mac
  (`.focusable()` — `.onKeyPress` only fires on a focused view
  there). No new features — polish on what was there. Sheets stay
  window-attached sheets on Mac, whiteboard fullscreen uses the
  Mac window fullscreen, and the resizable window keeps its
  content-minimum size.
- Docs: this README and the root APPS.md (iOS/macOS sections only).

## First build — things to check

These are the watch-list items flagged while writing the code, all
untested (nothing here has compiled or run yet):

- CommonCrypto / PBKDF2 import (VaultCrypto) — the vault's
  key derivation.
- Vision cut-out availability (PhotoCutout) — the sticker mask,
  and its graceful fallback when the mask is unavailable.
- EventKit prompts (CalendarSync) — the device-calendar copy and
  its permission flow.
- Drag-to-move feel (CalendarView) — dragging an event onto
  another day, on touch and on Mac.
- URLSession upload delegate (YoutubeUpload) — the chunked
  resumable upload's progress and 308 resume after a dropped
  connection.
- WebSocket reconnect (QuestionRoomSocket) — live mood/bathroom
  sync after a drop, and the 30s ping.
- The "Stamp build commit" script phase — the Hub's App updates
  card should show a real 7-character SHA, not "unknown", and the
  update check should report up to date on a fresh build.
- The offline queue end to end — log a mood offline, close the
  app, come back online, open it, and watch the chip clear.
- PHPicker video picking on both targets, and the YouTube channel
  confirm when the token's channel is not @secretdino.ll27.
- The first cloud build (Actions → Apple native release): the
  shared schemes, the iPhone 16 simulator name, and the unsigned
  archive all have to work on the runner — if the test step fails
  on the simulator name, that name is the first thing to update
  in `.github/workflows/apple-native-release.yml`.
