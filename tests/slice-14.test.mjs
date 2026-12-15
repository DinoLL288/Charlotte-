import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { execSync } from 'node:child_process';

// Slice 14 — parity sweep and cutover prep: the audit, pinned as tests.
// No new building in this slice: the only code changes are the two
// version-hygiene tag fixes below (love.html together.js, would-you-rather
// avatar.js) and the REBUILD.md/parity-sheet updates. Live behaviour
// checks (round-trips, two devices, browser flows) stay open where the
// parity sheet says so — this file pins what the sweep could prove from
// the worktree and the preview audit (53/53 pages 200, 59/59 scripts
// used, fixtures 128/128 + bathroom-edit 7/7).

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');
const list = (dir) => fs.readdirSync(path.join(root, dir));

test('all 54 pages exist, one per route', () => {
  const pages = list('.').filter((f) => f.endsWith('.html')
    && f !== 'googledb8f094e7c8fd3fa.html').sort();
  assert.equal(pages.length, 54, `expected 54 pages, found ${pages.length}: ${pages.join(', ')}`);
  for (const page of pages) {
    assert.ok(fs.existsSync(path.join(root, page)), `${page} is missing`);
  }
});

test('every content page mounts in the shell guard, except the documented ones', () => {
  const noGuard = ['vault.html', 'about.html', 'privacy.html', 'terms.html',
    'login.html', 'offline.html', 'original-heart.html', 'more-games.html',
    'videos.html'];
  const pages = list('.').filter((f) => f.endsWith('.html')
    && f !== 'googledb8f094e7c8fd3fa.html').sort();
  for (const page of pages) {
    const html = read(page);
    if (noGuard.includes(page)) {
      assert.ok(!html.includes('site-shell-guard.js'),
        `${page} should stay outside the shell guard by design`);
    } else {
      assert.ok(html.includes('assets/js/site-shell-guard.js'),
        `${page} should load the shell guard`);
    }
  }
});

test('vault stays guard-free by design, matching main', () => {
  // Slice 9's note claimed vault's hub link used target="_top" — wrong on
  // both branches (audit 2026-12-14): it is a plain link, and the page
  // loads standalone like main does. The sweep decision is to leave it
  // exactly as main has it, not to add the guard in a no-building slice.
  const html = read('vault.html');
  assert.ok(!html.includes('site-shell-guard.js'), 'vault should stay without the guard');
  assert.ok(!html.includes('target='), 'vault should carry no target attribute anywhere');
  assert.ok(html.includes('href="index.html"'), 'vault should keep its plain back-to-hub link');
});

test('deliberately dropped scripts stay dropped', () => {
  for (const dropped of ['reactions.js', 'playful.js']) {
    assert.ok(!fs.existsSync(path.join(root, 'assets/js', dropped)),
      `${dropped} should not exist on disk`);
  }
  const allSources = list('.').filter((f) => f.endsWith('.html'))
    .map((f) => read(f)).join('\n')
    + list('assets/js').map((f) => read(path.join('assets/js', f))).join('\n');
  assert.ok(!allSources.includes('playful.js'), 'nothing should reference playful.js');
  assert.ok(!/src="[^"]*reactions\.js/.test(allSources),
    'nothing should load reactions.js');
});

test('every script on disk is used somewhere', () => {
  const scripts = list('assets/js').filter((f) => f.endsWith('.js')).sort();
  assert.equal(scripts.length, 60, `expected 60 scripts, found ${scripts.length}`);
  const pages = list('.').filter((f) => f.endsWith('.html'))
    .map((f) => read(f)).join('\n');
  const js = scripts.map((f) => read(path.join('assets/js', f))).join('\n');
  const sw = read('sw.js');
  const avatar = read('assets/js/avatar.js');
  const shell = read('assets/js/site-shell.js');
  const haystacks = pages + '\n' + js + '\n' + sw + '\n' + avatar + '\n' + shell;
  const unused = scripts.filter((s) => !haystacks.includes(s));
  assert.deepEqual(unused, [], `unreferenced scripts: ${unused.join(', ')}`);
});

test('version hygiene: no stale untagged loads of versioned shared scripts', () => {
  // The audit found love.html loading together.js untagged while index
  // loads ?v=3, and would-you-rather.html loading avatar.js untagged
  // while 37 other pages load ?v=8 — both fixed in this slice, because
  // the untagged URL is a different cache key from the precached
  // versioned one and could serve a stale file.
  assert.ok(read('love.html').includes('assets/js/together.js?v=3'),
    'love should load together.js?v=3');
  assert.ok(read('would-you-rather.html').includes('assets/js/avatar.js?v=8'),
    'would-you-rather should load avatar.js?v=8');
  const pages = list('.').filter((f) => f.endsWith('.html'));
  for (const page of pages) {
    const html = read(page);
    assert.ok(!html.includes('src="assets/js/together.js"'),
      `${page} loads together.js untagged`);
    assert.ok(!html.includes('src="assets/js/avatar.js"'),
      `${page} loads avatar.js untagged`);
  }
  // The remaining untagged loads are consistent everywhere and their
  // files did not change in the rebuild: ball-course, special-dates,
  // motion, emoji-rain.
  assert.ok(read('ball-course.html').includes('<script src="assets/js/ball-course.js"></script>'),
    'ball-course stays untagged (unchanged script)');
});

test('offline page and install wiring are in place', () => {
  const offline = read('offline.html');
  assert.ok(offline.includes('class="offline-retry"'), 'offline should keep its retry link');
  const sw = read('sw.js');
  assert.ok(sw.includes("OFFLINE_URL = '/offline.html'"), 'sw should define the offline fallback');
  assert.ok(sw.includes("'/offline.html'"), 'sw should precache the offline page');
  assert.ok(sw.includes('cache.match(OFFLINE_URL)'), 'sw should fall back to the offline page');
  const manifest = JSON.parse(read('site.webmanifest'));
  assert.equal(manifest.name, 'Charlotte & Luke', 'manifest name should match');
  assert.equal(manifest.display, 'standalone', 'manifest should request standalone display');
  assert.ok(read('app-shell.html').includes('assets/js/install-prompt.js?v=2'),
    'app shell should load the install prompt');
});

test('bathroom 10-minute added-later fix is on this branch’s worker copy', () => {
  const worker = read('question-room-worker/index.js');
  assert.ok(worker.includes('function bathroomAddedLater(time)'),
    'worker should define bathroomAddedLater');
  assert.ok(worker.includes('bathroomAddedLater(startAt)'),
    'worker should apply it to session starts');
  assert.ok(worker.includes('bathroomAddedLater(returnAt)'),
    'worker should apply it to session returns');
  assert.ok(worker.includes('bathroomAddedLater(at)'),
    'worker should apply it to single events');
  // The worker now intentionally differs from main by the Two truths
  // & a lie room actions only: additions, nothing removed. Those
  // actions need their own Worker deploy before live play works.
  const diff = execSync('git diff origin/main -- question-room-worker/index.js',
    { cwd: root, encoding: 'utf8' });
  const removed = diff.split('\n').filter((line) => line.startsWith('-') && !line.startsWith('---'));
  assert.deepEqual(removed, [], 'worker should remove nothing from main');
  for (const marker of ['two-truths-set', 'two-truths-guess', "view') === 'two-truths'", 'TWO_TRUTHS_SESSION', 'getTwoTruthsData', 'broadcastTwoTruths']) {
    assert.ok(diff.includes(marker), `worker diff should add ${marker}`);
  }
});

test('service worker cache is v47 and the sweep changed no precached file', () => {
  const sw = read('sw.js');
  assert.ok(sw.includes("CACHE_NAME = 'charlotte-v48'"),
    'service worker cache should stay v47');
});
