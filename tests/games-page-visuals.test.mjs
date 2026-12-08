import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const read = (p) => readFileSync(join(root, p), 'utf8');

const games = read('games.html');
const surprisesJs = read('assets/js/surprises.js');
const surprisesCss = read('assets/css/surprises.css');
const avatarJs = read('assets/js/avatar.js');
const presenceJs = read('assets/js/presence.js');
const sw = read('sw.js');

function px(rule, prop) {
  const m = rule.match(new RegExp(`${prop}:\\s*(\\d+)px`));
  assert.ok(m, `${prop} not found in ${rule.slice(0, 60)}`);
  return Number(m[1]);
}

/* ---------------- Token display: one balance, shown once ---------------- */

test('games page has exactly one tokenCount span, so updates can never land in the wrong place', () => {
  const count = (games.match(/id="tokenCount"/g) || []).length;
  assert.equal(count, 1, `expected 1 tokenCount, found ${count}`);
});

test('the floating token badge uses its own id and the updater writes to both spans', () => {
  assert.match(surprisesJs, /id="tokenBadgeCount"/, 'badge span should have the unique id tokenBadgeCount');
  assert.doesNotMatch(surprisesJs, /innerHTML = 'Tokens: <span id="tokenCount">/, 'badge must not reuse the page span id');
  assert.match(surprisesJs, /getElementById\('tokenBadgeCount'\)/, 'updater should write to the badge span');
  assert.match(surprisesJs, /getElementById\('tokenCount'\)/, 'updater should also write to the page span');
});

test('the token bar has no dangling separators and no duplicate back-to-hub link', () => {
  assert.doesNotMatch(games, /&nbsp;\|&nbsp;/, 'token bar should not use | separators');
  assert.doesNotMatch(games, /Back to hub \(fidget balls\)/, 'duplicate back-to-hub link should be gone');
  assert.match(games, /href="ball-course\.html"/, 'ball course link must stay in the token bar');
  assert.match(games, /id="livePresence"/, 'presence line must stay in the token bar');
});

/* ---------------- Top-right rail: nothing overlaps ---------------- */

test('the top-right rail stacks without overlap: profile, presence, badge, spinner', () => {
  // Profile picture: fixed top:16, 48px tall, so it ends at 64px.
  const presence = presenceJs.match(/#shared-presence\s*{[^}]*}/s)[0];
  const presenceTop = px(presence, 'top');
  assert.equal(presenceTop, 70, 'presence pill should sit just below the profile picture');
  // Presence pill is about 38px tall (min-height 26 + padding + border).
  const badge = surprisesCss.match(/\.token-badge\s*{[^}]*}/s)[0];
  const badgeTop = px(badge, 'top');
  assert.ok(badgeTop >= presenceTop + 38, `badge top ${badgeTop}px overlaps the presence pill`);
  // Badge is about 33px tall (padding + one line of text).
  const spinner = surprisesCss.match(/\.fidget-spinner\s*{[^}]*}/s)[0];
  const spinnerTop = px(spinner, 'top');
  assert.ok(spinnerTop >= badgeTop + 33, `spinner top ${spinnerTop}px overlaps the token badge`);
});

/* ---------------- Tabs: a deliberate grid, not ragged rows ---------------- */

test('game tabs use a grid that beats the global flex tabs rule', () => {
  assert.match(games, /\.shell \.tabs\{display:grid;grid-template-columns:repeat\(5,1fr\)/, 'tabs should be a 5-column grid on desktop');
  assert.match(games, /@media\(max-width:520px\)\{[\s\S]*?\.shell \.tabs\{grid-template-columns:repeat\(3,1fr\)/, 'tabs should be a 3-column grid on phones');
});

/* ---------------- Layout: desktop width and compact boxes ---------------- */

test('the shell uses the desktop width instead of a narrow central column', () => {
  assert.match(games, /\.shell\{width:min\(1120px,100%\)/, 'shell should widen to 1120px');
});

test('short games use a compact play area instead of the tall fixed box', () => {
  const compact = (games.match(/class="game-area compact"/g) || []).length;
  assert.equal(compact, 7, `expected 7 compact game areas, found ${compact}`);
});

/* ---------------- Idle previews: no blank box before play ---------------- */

test('the four field games show an idle preview until play starts', () => {
  const idle = (games.match(/class="game-idle"/g) || []).length;
  assert.equal(idle, 4, `expected 4 idle previews, found ${idle}`);
  assert.match(games, /classList\.add\('playing'\)/, 'starting a game should hide its preview');
  const reshown = (games.match(/classList\.remove\('playing'\)/g) || []).length;
  assert.ok(reshown >= 3, `expected at least 3 games to bring the preview back on game over, found ${reshown}`);
});

/* ---------------- Flappy heart: a centred frame with a bird in it ---------------- */

test('the Flappy canvas fills its area and draws an opening frame', () => {
  assert.match(games, /\.canvas-game\{[^}]*width:min\(100%,560px\);height:auto/, 'canvas should scale to the play area');
  assert.match(games, /bird=\{x:60,y:150,vy:0\}/, 'bird should start with a real x position');
  assert.match(games, /draw\(\);\s*\}\)\(\);/, 'the opening frame should be drawn at load');
});

/* ---------------- Controls: consistent, sized to their card ---------------- */

test('action buttons are centred the same way in every panel', () => {
  assert.match(games, /\.panel>\.btn\{display:block;width:max-content;margin:16px auto 0\}/, 'panel buttons should be centred');
});

test('the number-guess input is wide with a useful placeholder', () => {
  assert.match(games, /\.guess-input\{[^}]*width:200px/, 'guess input should be 200px wide');
  assert.match(games, /id="guessInput"[^>]*placeholder="1–100"/, 'guess input should say the range');
});

test('the dice and tic-tac-toe are sized to fill their cards', () => {
  assert.match(games, /\.dice-area\{[^}]*font-size:4rem/, 'dice should be larger');
  assert.match(games, /\.ttt-grid\{max-width:300px\}/, 'tic-tac-toe grid should be wider');
  assert.match(games, /\.ttt-cell\{height:80px;font-size:2rem\}/, 'tic-tac-toe cells should be larger');
});

/* ---------------- Readability: darker, slightly larger text ---------------- */

test('intro, status and eyebrow text are darker and larger', () => {
  assert.match(games, /\.intro\{[^}]*color:#41617a;font-size:1\.02rem/, 'intro should be darker and larger');
  assert.match(games, /\.status\{[^}]*color:#5f4a12[^}]*font-size:1rem/, 'status should be darker and larger');
  assert.match(games, /\.hero \.eyebrow\{[^}]*font-size:1\.05rem;letter-spacing:\.22em/, 'eyebrow should be larger with letter spacing');
});

/* ---------------- Version bumps: every changed file is fetched fresh ---------------- */

test('every changed script and style is version-bumped at its load site and in the service worker', () => {
  assert.match(surprisesJs, /surprises\.css\?v=2/, 'surprises.js should load the versioned surprises.css');
  assert.match(avatarJs, /'surprises\.js\?v=2'/, 'avatar.js should load the versioned surprises.js');
  assert.match(avatarJs, /\/assets\/js\/presence\.js\?v=2/, 'avatar.js should load the versioned presence.js');
  assert.match(sw, /\/assets\/js\/presence\.js\?v=2/, 'sw precache should list the versioned presence.js');
  assert.match(sw, /\/assets\/js\/surprises\.js\?v=2/, 'sw precache should list the versioned surprises.js');
  assert.match(sw, /\/assets\/css\/surprises\.css\?v=2/, 'sw precache should list the versioned surprises.css');
  assert.match(sw, /\/assets\/js\/avatar\.js\?v=3/, 'sw precache should list the versioned avatar.js');
  assert.match(sw, /CACHE_NAME = 'charlotte-v33'/, 'service worker cache should be bumped to v33');
  const stalePages = [];
  for (const file of readdirSync(root)) {
    if (!file.endsWith('.html')) continue;
    if (read(file).includes('avatar.js?v=2')) stalePages.push(file);
  }
  assert.deepEqual(stalePages, [], 'no page should still load avatar.js?v=2');
});
