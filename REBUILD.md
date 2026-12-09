# Charlotte- site rebuild

Ground-up rebuild on branch `rebuild/site-v2`. One slice at a time; nothing
merges to main until Luke says so. The branch preview —
https://rebuild-site-v2.charlotte-3ts.pages.dev/ — **is the staging**. There
is no separate staging Pages project.

## Ground rules (every slice)

- Data is read-only in spirit. New code reads and writes the same JSON files,
  D1 tables and Durable Object state, with the same shapes. No migrations, no
  renames, no cleanup passes.
- API contract is frozen. Each `functions/api/*` endpoint keeps its path,
  methods, request shape and response shape. The old client must still work
  against the new function and vice versa.
- One theme, one hub layout. No dark mode, no theme presets (blue / midnight /
  lavender / sage / sunset), no alternate home layouts (doors / calm), no
  accent picker. Anything dark-mode or theme related is deleted as you touch
  it, not preserved.
- The question-room worker is **not** changed unless a fix is truly needed.
  Rebuild the client only; do not change its storage keys or state shape.
- Done, for every slice: (1) each page loads with no console errors, (2) every
  action that writes data was tested and the stored shape is unchanged, (3) old
  and new give the same result for the same input, (4) page weight does not
  grow versus the old one, (5) the slice's parity rows below are ticked.

## Slices

| # | Slice | Status |
|---|-------|--------|
| 0 | Contract freeze | in progress — parity sheet below; endpoint→store map open |
| 1 | Foundation core | **in progress — this run** |
| 2 | Foundation components + single stylesheet | pending |
| 3 | Entry and hub shell | pending |
| 4 | Notes, letters and words | pending |
| 5 | Lists and ideas | pending |
| 6 | Time, calendar and countdowns | pending |
| 7 | Mood, plant and care | pending |
| 8 | Photos and stickers | pending |
| 9 | Video and private areas | pending |
| 10 | Roll-ups and hub fill-in | pending |
| 11 | Solo and turn-based games | pending |
| 12 | Live and shared features, part 1 | pending |
| 13 | Live and shared features, part 2 | pending |
| 14 | Parity sweep and cutover | pending |

### Slice 0 — Contract freeze (a short slice, no UI)

- Covers: safety net before anything is rebuilt. Record fixtures: for every
  endpoint in `functions/api`, save a sample request/response pair per method
  (as tests). Map each endpoint to its store (JSON, D1 or DO) — see Open
  questions. The parity sheet lives in this file, below. Backups: `data/*.json`
  are in git and DO/D1 state is untouched by the rebuild (no worker changes,
  no migrations), so the rollback is the old deploy. No separate staging
  project: the branch preview is the staging.
- Depends on: everything, read-only.
- Done when: every endpoint has a fixture, the endpoint→store map is
  complete, and every parity row below exists.

### Slice 1 — Foundation core (this run)

- Covers: the app shell, shared styles, shared components and routing, rebuilt
  from scratch with the same look and feel and the same public contract (same
  element IDs, globals, postMessage protocol and behaviour): `app-shell.html`,
  `assets/js/site-frame.js`, `site-shell.js`, `site-shell-guard.js`,
  `site-theme.js` (display preferences only — no presets, no dark mode),
  `dialog.js`, `last-known.js`, `request-cache.js`, `format-time.js`, `sw.js`
  (cache `charlotte-v38`), and `assets/css/theme.css`, `site-theme.css`,
  `site-polish.css`, `site-bundle.css` (regenerated from the three sources +
  `motion.css`). Hub, pages and games are NOT rebuilt here; they keep working
  exactly as now, on the same data stores and APIs.
- Done when: the full test suite passes (including `tests/foundation.test.mjs`),
  the branch preview serves the new shell files, and hub/pages/games still
  work unchanged on the branch.

### Slice 2 — Foundation components + single stylesheet

- Covers: the shared components not rebuilt in Slice 1 — `avatar.js`,
  `back-to-top.js`, `motion.js`, `install-prompt.js`, `presence.js`,
  `together.js`, `surprises.js`, `reactions.js`, `stickers-overlay.js`,
  `special-dates.js`, `site-reminders.js`, `playful.js`, `emoji-rain.js`,
  `ui-bouncy-balls.js`. Move every page onto the single shared stylesheet
  (`site-bundle.css`). Remove the theme / home-layout / accent picker UI from
  `profile.html`; remove the doors-layout read (`layoutFromPrefs`) in
  `index.html`; worker preference defaults (`theme`/`accent`/`homeLayout`)
  only if a fix is truly needed.
- Done when: no page loads more than one shared stylesheet; no
  `data-couple-theme` or `homeLayout` references remain in pages or foundation
  scripts; the suite passes.

### Slice 3 — Entry and hub shell

- Covers: login, profile, index (hub), about, privacy, terms, offline.
  Scripts: `hub-pins`, `last-known`, `together`, `site-reminders` (the shell
  only). The hub is built with empty widget slots (next-up, on-this-day, photo
  of the day, pins); later slices fill them in.
- Depends on: data `profiles`; API `auth`, `profile`, `shared-accounts`.
- Done when: both partners can log in, stay logged in, and log out. Profile
  edits persist to profiles unchanged. The hub renders the single layout with
  working navigation to every page. Not-yet-built pages link to the old
  versions. Offline page and install flow work.

### Slice 4 — Notes, letters and words

- Covers: journal, messages, open-when, our-word, secrets, rules, love,
  original-heart. Scripts: `open-when-letters`, `our-word`, `secrets`, `rules`.
- Depends on: data `journal`, `notes`, `open-when`, `rules`, `heart`; API
  `journal`, `notes`, `open-when`, `rules`, `heart`, `kiss-permission`.
  (`messages` is assumed to use notes, and `secrets` notes or D1 — verify in
  Slice 0.)
- Done when: existing entries, letters and rules display identically. New
  entries save and show up in the old build too (round-trip check). Open-when
  letters keep their lock and unlock behaviour. The kiss-permission flow works
  both ways.

### Slice 5 — Lists and ideas

- Covers: wishlist, bucket-list, date-spinner, tiktok, love-store. Scripts:
  `wishlist`, `bucket-list`, `date-spinner`.
- Depends on: data `wishlist`, `tiktok-plans`; API `wishlist`, `bucket-list`,
  `tiktok`.
- Done when: add, edit, tick off and delete all work for wishlist and bucket
  list. The spinner draws from the same option sources. TikTok plans read and
  write the same shape. Love store behaves as before — check what backs it,
  since it is not in the endpoint list.

### Slice 6 — Time, calendar and countdowns

- Covers: calendar, timeline, milestones, advent, apart, our-life. Scripts:
  `calendar-hub`, `milestones`, `advent`, `special-dates`, `surprises`,
  `site-reminders` (full behaviour).
- Depends on: data `calendar-events`, `timeline`, `apart`; API `calendar`,
  `calendar-sync`, `calendar-feed.ics`, `timeline`, `apart`.
- Done when: calendar events match the old build, including recurring and
  special dates. The `.ics` feed output is byte-identical apart from
  timestamps, so existing phone subscriptions keep working. Calendar sync
  still connects and runs. Advent days unlock on the correct dates. The apart
  counters are correct. Reminders fire as before.

### Slice 7 — Mood, plant and care

- Covers: mood, plant, bathroom, widgets. Scripts: `plant`, `bathroom`,
  `reactions`.
- Depends on: data `custom-moods`, `plant`; API `custom-moods`, `plant`,
  `trackers`.
- Done when: custom moods list and save, and mood history shows. The plant
  keeps its growth and watering state, and the same actions give the same
  result. Bathroom and tracker entries persist. Widgets show the same data as
  the old ones.

### Slice 8 — Photos and stickers

- Covers: gallery, stickers. Scripts: `gallery`, `gallery-load`,
  `google-photos`, `google-photos-token`, `photo-of-the-day`, `photo-stickers`,
  `stickers-overlay`, `roster-scan`, `roster-scan-ui`. Also fills the hub's
  photo-of-the-day slot.
- Depends on: data — none from the JSON files (assumed D1 or storage-backed,
  to confirm); API `gallery`, `gallery-auth`, `upload`, `google-auth`,
  `sticker-photo`.
- Done when: existing photos load fast (lazy loading and sensible sizes, since
  this page is the heaviest). Upload works end to end. Google Photos connect
  and token refresh work. Sticker placement on photos saves and shows in the
  overlay. The roster scan flow completes.

### Slice 9 — Video and private areas

- Covers: videos, vault. Scripts: `gallery-videos`, `vault`.
- Depends on: API `youtube-config`, `youtube-videos`, `vault`; storage: the
  vault store (assumed D1 or encrypted storage, to confirm).
- Done when: the video list loads from YouTube config and API. The vault locks
  and unlocks exactly as before, and existing contents open. Nothing in the
  vault is ever logged or cached in plain text by the new code.

### Slice 10 — Roll-ups and hub fill-in

- Covers: achievements, stats, discoveries, and filling the remaining hub
  slots. Scripts: `journey`, `on-this-day`, `next-up`, `hub-pins` (final).
- Depends on: all earlier data files read-only (`journal`, `timeline`,
  `calendar-events`, `plant`, etc.) and the matching APIs.
- Done when: stats and achievements give the same numbers as the old build on
  the same data. The on-this-day and next-up widgets surface the right items.
  The hub is fully populated and has no links left pointing at old pages,
  apart from games and live features.

### Slice 11 — Solo and turn-based games

- Covers: games, more-games, play, bubble-pop, color-tap, ball-course, hangman,
  would-you-rather. Scripts: `ball-course`, `hangman`, `would-you-rather`,
  `playful`, `ui-bouncy-balls`, `emoji-rain`.
- Depends on: data `would-you-rather`; API `would-you-rather`. (Confirm
  whether hangman keeps any server state. If it is two-player live, move it
  to Slice 13.)
- Done when: every game starts, runs and ends correctly. Scores and progress
  persist where they did before. Would-you-rather answers save to and read
  from the same file. Games load only their own code, not each other's.

### Slice 12 — Live and shared features, part 1

- Covers: watch, whiteboard. Scripts: `watch-together`, `whiteboard`,
  `whiteboard-shapes`, `presence`.
- Depends on: data `watch-queue`; API `watch-together`, `whiteboard`; worker:
  presence and shared state if they use the Durable Object (client only unless
  a fix is truly needed).
- Done when: two devices stay in sync on the watch queue and playback.
  Whiteboard drawing and shapes appear on both devices and survive a reload.
  Presence shows who is online. Stored whiteboard and queue contents are
  unchanged.

### Slice 13 — Live and shared features, part 2

- Covers: question-night, four-in-a-row, story. Scripts: `four-in-a-row`,
  `story`.
- Depends on: API `question-room`; worker: `question-room-worker` (Durable
  Object). Do not change its storage keys or state shape. Rebuild the client
  only, unless a fix is truly needed. (`story` is placed here on the
  assumption it is shared or live. Move it if it is solo.)
- Done when: two players can start, play and finish a game with moves in sync.
  A reconnect or reload mid-game resumes the same state. A game started in the
  old build can be finished in the new one, and the reverse. The
  question-night prompts and answers match the stored ones.

### Slice 14 — Parity sweep and cutover

- Covers: the final pass, with no new building. Walk the whole parity sheet
  below on the branch preview with both partners' accounts. Check that every
  page in the inventory has a route and every script is either used or
  deliberately dropped (list the dropped ones). Test the offline page and
  install prompt. Run a Lighthouse pass on the hub, gallery and one game.
  Re-run the Slice 0 fixtures against the live functions.
- Done when: every parity row is ticked. A final data backup is taken.
  Production is switched (merge to main only on Luke's yes), with a one-step
  rollback to the old deploy kept for a week.

## Parity sheet

One row per page and script. Tick a row when the slice that rebuilt it has
verified it behaves the same as the old build (same input → same result, same
stored shape). Claude also produced a Slice 0 parity sheet on 2026-12-09 (it
lives in the parent conversation, not in this repo yet) — reconcile it with
this sheet on the next run.

### Pages

| Page | Status |
|------|--------|
| `about.html` | pending |
| `achievements.html` | pending |
| `advent.html` | pending |
| `apart.html` | pending |
| `app-shell.html` | rebuilt — Slice 1 |
| `ball-course.html` | pending |
| `bathroom.html` | pending |
| `bubble-pop.html` | pending |
| `bucket-list.html` | pending |
| `calendar.html` | pending |
| `color-tap.html` | pending |
| `date-spinner.html` | pending |
| `discoveries.html` | pending |
| `four-in-a-row.html` | pending |
| `gallery.html` | pending |
| `games.html` | pending |
| `googledb8f094e7c8fd3fa.html` | pending |
| `hangman.html` | pending |
| `index.html` | pending |
| `journal.html` | pending |
| `login.html` | pending |
| `love-store.html` | pending |
| `love.html` | pending |
| `messages.html` | pending |
| `milestones.html` | pending |
| `mood.html` | pending |
| `more-games.html` | pending |
| `offline.html` | pending |
| `open-when.html` | pending |
| `original-heart.html` | pending |
| `our-life.html` | pending |
| `our-word.html` | pending |
| `plant.html` | pending |
| `play.html` | pending |
| `privacy.html` | pending |
| `profile.html` | pending |
| `question-night.html` | pending |
| `rules.html` | pending |
| `secrets.html` | pending |
| `stats.html` | pending |
| `stickers.html` | pending |
| `story.html` | pending |
| `terms.html` | pending |
| `tiktok.html` | pending |
| `timeline.html` | pending |
| `vault.html` | pending |
| `videos.html` | pending |
| `watch.html` | pending |
| `whiteboard.html` | pending |
| `widgets.html` | pending |
| `wishlist.html` | pending |
| `would-you-rather.html` | pending |

### Shared styles

| File | Status |
|------|--------|
| `site-bundle.css` | rebuilt — Slice 1 |
| `site-polish.css` | rebuilt — Slice 1 |
| `site-theme.css` | rebuilt — Slice 1 |
| `theme.css` | rebuilt — Slice 1 |

### Scripts

| Script | Status |
|--------|--------|
| `advent.js` | pending |
| `avatar.js` | pending |
| `back-to-top.js` | pending |
| `ball-course.js` | pending |
| `bathroom.js` | pending |
| `bucket-list.js` | pending |
| `calendar-hub.js` | pending |
| `date-spinner.js` | pending |
| `dialog.js` | rebuilt — Slice 1 |
| `emoji-rain.js` | pending |
| `format-time.js` | rebuilt — Slice 1 |
| `four-in-a-row.js` | pending |
| `gallery-load.js` | pending |
| `gallery-videos.js` | pending |
| `gallery.js` | pending |
| `google-photos-token.js` | pending |
| `google-photos.js` | pending |
| `hangman.js` | pending |
| `hub-pins.js` | pending |
| `install-prompt.js` | pending |
| `journey.js` | pending |
| `last-known.js` | rebuilt — Slice 1 |
| `milestones.js` | pending |
| `motion.js` | pending |
| `next-up.js` | pending |
| `on-this-day.js` | pending |
| `open-when-letters.js` | pending |
| `our-word.js` | pending |
| `photo-of-the-day.js` | pending |
| `photo-stickers.js` | pending |
| `plant.js` | pending |
| `playful.js` | pending |
| `presence.js` | pending |
| `reactions.js` | pending |
| `request-cache.js` | rebuilt — Slice 1 |
| `roster-scan-ui.js` | pending |
| `roster-scan.js` | pending |
| `rules.js` | pending |
| `secrets.js` | pending |
| `site-frame.js` | rebuilt — Slice 1 |
| `site-reminders.js` | pending |
| `site-shell-guard.js` | rebuilt — Slice 1 |
| `site-shell.js` | rebuilt — Slice 1 |
| `site-theme.js` | rebuilt — Slice 1 |
| `special-dates.js` | pending |
| `stickers-overlay.js` | pending |
| `story.js` | pending |
| `surprises.js` | pending |
| `together.js` | pending |
| `ui-bouncy-balls.js` | pending |
| `vault.js` | pending |
| `watch-together.js` | pending |
| `whiteboard-shapes.js` | pending |
| `whiteboard.js` | pending |
| `wishlist.js` | pending |
| `would-you-rather.js` | pending |

## Open questions (settle in Slice 0, or as the slice that needs them arrives)

- Which endpoints use D1 versus JSON versus the Durable Object (especially
  bucket-list, trackers, vault, whiteboard, gallery, shared-accounts)?
- Which scripts does the foundation cover? Answered: Slice 1 covers the shell,
  routing, SW and core helpers listed above; Slice 2 covers the remaining
  shared components.
- What backs love-store, secrets, messages and story, since none has a
  matching data file or endpoint by name?
- Is hangman solo or live?

## Progress log

- 2026-12-09 ~22:10 AWST: Slice 1 WIP commit 1 — shell scripts, SW v38 and
  shared CSS rebuilt (single light theme, no presets, no dark mode). Tests
  not yet updated; suite expected red on version pins until the test updates
  land. Next: version bumps in `avatar.js`/`index.html`/`games.html`, test
  updates, `tests/foundation.test.mjs`, full suite, preview check.
