import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  OPEN_WHEN_LETTERS,
  formatOpenedDate,
  escapeHtml as escapeHtmlLetters,
} from '../assets/js/open-when-letters.js';
import {
  mergeFound,
  secretsProgress,
  stageLabel,
  createSecretsState,
} from '../assets/js/secrets.js';
import {
  findNewId,
} from '../assets/js/rules.js';
import {
  isValidGuess,
} from '../assets/js/our-word.js';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');

// ---------- Slice 4 wiring: the four rewritten scripts ----------

test('the four slice pages load the rewritten scripts at their new versions', () => {
  assert.ok(read('open-when.html').includes('open-when-letters.js?v=1'), 'open-when does not import open-when-letters.js?v=1');
  assert.ok(read('secrets.html').includes('assets/js/secrets.js?v=2'), 'secrets does not load secrets.js?v=2');
  assert.ok(read('rules.html').includes('assets/js/rules.js?v=2'), 'rules does not load rules.js?v=2');
  assert.ok(read('our-word.html').includes('assets/js/our-word.js?v=4'), 'our-word does not load our-word.js?v=4');
});

test('the service worker precaches the rewritten scripts on cache v42', () => {
  const sw = read('sw.js');
  assert.ok(sw.includes("CACHE_NAME = 'charlotte-v42'"), 'service worker cache is not v42');
  assert.ok(sw.includes("'/assets/js/rules.js?v=2'"), 'precache is missing rules.js?v=2');
  assert.ok(sw.includes("'/assets/js/secrets.js'"), 'precache is missing secrets.js');
});

test('the rewrites keep their shared-code links and live protocol', () => {
  // secrets.js still gets the journey through its import, not a copy.
  assert.ok(read('assets/js/secrets.js').includes("from './journey.js'"), 'secrets.js lost its journey.js import');
  // our-word.js still talks to the room with the same actions and session.
  const word = read('assets/js/our-word.js');
  assert.ok(word.includes("action: 'our-word-guess'"), 'our-word.js lost the our-word-guess action');
  assert.ok(word.includes("action: 'playful-award'"), 'our-word.js lost the token award action');
  assert.ok(word.includes("LIVE_SESSION = '2000-01-04'"), 'our-word.js lost its live session date');
  assert.ok(word.includes('view=our-word'), 'our-word.js lost its live state fetch');
});

test('none of the four rewrites reintroduces dark mode, themes or the reaction line', () => {
  for (const file of ['assets/js/open-when-letters.js', 'assets/js/secrets.js', 'assets/js/rules.js', 'assets/js/our-word.js']) {
    const src = read(file);
    assert.doesNotMatch(src, /darkMode|couple-theme/, `${file} mentions dark mode or themes`);
    assert.doesNotMatch(src, /setPresence|shared-presence/, `${file} mentions the removed presence line`);
  }
});

// ---------- Open when: letters are the stored letters, word for word ----------

test('the built-in letters match data/open-when.json exactly', () => {
  const stored = JSON.parse(read('data/open-when.json')).letters;
  assert.equal(OPEN_WHEN_LETTERS.length, 8, 'eight built-in letters expected');
  assert.deepEqual(OPEN_WHEN_LETTERS, stored, 'built-in fallback letters drifted from the stored letters');
});

test('open-when escapeHtml neutralises markup', () => {
  assert.equal(escapeHtmlLetters('<b>hi</b> & "bye"'), '&lt;b&gt;hi&lt;/b&gt; &amp; &quot;bye&quot;');
  assert.equal(escapeHtmlLetters(null), '');
});

test('opened dates fall back to the raw value when they cannot be parsed', () => {
  assert.equal(formatOpenedDate('2026-11-27T00:00:00.000Z'), '27 Nov 2026');
  assert.equal(formatOpenedDate('not a date'), 'not a date');
  assert.equal(formatOpenedDate(''), '');
});

// ---------- Secrets: merge + stage labels ----------

test('mergeFound reports new finds and dedupes', () => {
  const state = createSecretsState();
  assert.equal(mergeFound(state, ['w1', 'w2']), true, 'first finds should report a change');
  assert.deepEqual(state.found, ['w1', 'w2']);
  assert.equal(mergeFound(state, ['w2']), false, 'a repeat find should report no change');
  assert.deepEqual(state.found, ['w1', 'w2']);
  assert.equal(mergeFound(state, []), false, 'no ids should report no change');
});

test('stageLabel names each stage and the finished state', () => {
  assert.equal(stageLabel(secretsProgress({ found: [] })), 'Stage 1 of 3 · Find the three hidden whispers');
  assert.equal(stageLabel(secretsProgress({ found: ['w1', 'w2', 'w3'] })), 'Stage 2 of 3 · Solve the riddle');
  assert.equal(stageLabel(secretsProgress({ found: ['w1', 'w2', 'w3', 'riddle'] })), 'Stage 3 of 3 · Catch the five glimmers of starlight');
  assert.equal(stageLabel(secretsProgress({ found: ['w1', 'w2', 'w3', 'riddle', '1', '2', '3', '4', '5'] })), 'All secrets found! 🎉');
});

// ---------- Rules: findNewId null case ----------

test('findNewId returns null when nothing was added', () => {
  assert.equal(findNewId([{ id: 'a' }], [{ id: 'a' }]), null);
  assert.equal(findNewId([], []), null);
  assert.equal(findNewId(null, null), null);
});

// ---------- Our Word: uppercase guesses are valid ----------

test('isValidGuess accepts an answer in any case', () => {
  assert.equal(isValidGuess('HEART'), true, 'uppercase answer should be valid');
  assert.equal(isValidGuess('Heart'), true, 'mixed-case answer should be valid');
  assert.equal(isValidGuess('zzzzz'), false, 'a non-word should still be rejected');
});
