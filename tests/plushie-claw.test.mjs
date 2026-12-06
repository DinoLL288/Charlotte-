import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  PLUSHIES, pickPlushie, holdChance, grabSucceeds, tokensFor, collectionTotals,
} from '../assets/js/plushie-claw.js';

test('plushie catalogue has unique ids and exactly two rares', () => {
  assert.equal(new Set(PLUSHIES.map((p) => p.id)).size, PLUSHIES.length);
  assert.equal(PLUSHIES.filter((p) => p.rare).length, 2);
  for (const p of PLUSHIES) assert.ok(p.emoji && p.name);
});

test('pickPlushie can return rares and commons', () => {
  assert.equal(pickPlushie(() => 0).rare, true);
  assert.equal(pickPlushie(() => 0.99).rare, false);
});

test('holdChance is generous in the middle and zero far away', () => {
  assert.equal(holdChance(0), 1);
  assert.equal(holdChance(3), 1);
  assert.ok(holdChance(6) > 0.6 && holdChance(6) < 1);
  assert.equal(holdChance(12), 0);
  assert.equal(holdChance(40), 0);
});

test('grabSucceeds respects the chance', () => {
  assert.equal(grabSucceeds(0, () => 0.999), true);
  assert.equal(grabSucceeds(20, () => 0), false);
});

test('tokens: rare plushies earn more', () => {
  assert.equal(tokensFor(PLUSHIES.find((p) => p.rare)), 5);
  assert.equal(tokensFor(PLUSHIES.find((p) => !p.rare)), 1);
});

test('collectionTotals counts total and unique kinds', () => {
  assert.deepEqual(collectionTotals({}), { total: 0, unique: 0, kinds: PLUSHIES.length });
  const totals = collectionTotals({ bear: 3, unicorn: 1, nope: 9 });
  assert.equal(totals.total, 4);
  assert.equal(totals.unique, 2);
});

test('page is linked from the hub Play section and the games bar', () => {
  const hub = readFileSync(new URL('../index.html', import.meta.url), 'utf8');
  const games = readFileSync(new URL('../games.html', import.meta.url), 'utf8');
  assert.ok(hub.includes('href="plushie-claw.html"'));
  assert.ok(games.includes('href="plushie-claw.html"'));
});
