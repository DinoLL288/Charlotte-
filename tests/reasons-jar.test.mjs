import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_REASONS,
  CUSTOM_KEY,
  COUNT_KEY,
  MAX_CUSTOM_REASONS,
  MAX_REASON_LENGTH,
  dateKey,
  hashString,
  reasonForDate,
  pickReason,
  allReasons,
  loadCustomReasons,
  saveCustomReasons,
  addCustomReason,
  removeCustomReason,
  loadPullCount,
  savePullCount,
} from '../assets/js/reasons-jar.js';

function fakeStorage(initial) {
  var store = new Map(Object.entries(initial || {}));
  return {
    getItem: function (key) { return store.has(key) ? store.get(key) : null; },
    setItem: function (key, value) { store.set(key, String(value)); },
    removeItem: function (key) { store.delete(key); },
  };
}

test('the jar starts with 30 built-in reasons, all short and sweet', function () {
  assert.equal(DEFAULT_REASONS.length, 30);
  DEFAULT_REASONS.forEach(function (reason) {
    assert.ok(typeof reason === 'string' && reason.length > 0, 'reason is non-empty text');
    assert.ok(reason.length <= MAX_REASON_LENGTH, 'reason fits on a slip: ' + reason);
  });
  assert.equal(new Set(DEFAULT_REASONS).size, DEFAULT_REASONS.length, 'no duplicate reasons');
});

test('dateKey formats a local date as YYYY-MM-DD', function () {
  // Months are 0-based in the Date constructor: 0 is January.
  assert.equal(dateKey(new Date(2026, 11, 8)), '2026-12-08');
  assert.equal(dateKey(new Date(2026, 0, 5)), '2026-01-05');
  assert.match(dateKey(), /^\d{4}-\d{2}-\d{2}$/);
});

test('reasonForDate is the same reason for the same day, every time', function () {
  var first = reasonForDate(DEFAULT_REASONS, '2026-12-08');
  assert.ok(DEFAULT_REASONS.includes(first));
  assert.equal(reasonForDate(DEFAULT_REASONS, '2026-12-08'), first);
  assert.equal(reasonForDate(DEFAULT_REASONS, '2026-12-08'), first);
  // Different days can differ, and the hash spreads across the jar.
  var seen = new Set();
  for (var d = 1; d <= 30; d++) {
    seen.add(reasonForDate(DEFAULT_REASONS, '2026-12-' + String(d).padStart(2, '0')));
  }
  assert.ok(seen.size > 10, 'a month of days covers many reasons, got ' + seen.size);
  assert.equal(reasonForDate([], '2026-12-08'), null);
});

test('hashString is deterministic', function () {
  assert.equal(hashString('2026-12-08'), hashString('2026-12-08'));
  assert.notEqual(hashString('2026-12-08'), hashString('2026-12-09'));
});

test('pickReason stays in range and never repeats the last one', function () {
  for (var i = 0; i < 200; i++) {
    var picked = pickReason(DEFAULT_REASONS, 7);
    assert.ok(picked.index >= 0 && picked.index < DEFAULT_REASONS.length);
    assert.notEqual(picked.index, 7);
    assert.equal(picked.reason, DEFAULT_REASONS[picked.index]);
  }
  // A forced repeat steps to the next slip instead.
  assert.equal(pickReason(DEFAULT_REASONS, 0, function () { return 0; }).index, 1);
  assert.equal(pickReason(DEFAULT_REASONS, 29, function () { return 0.999; }).index, 0);
  // One reason in the jar is the only possible pick.
  assert.deepEqual(pickReason(['only one'], 0), { reason: 'only one', index: 0 });
  assert.deepEqual(pickReason([], -1), { reason: null, index: -1 });
});

test('allReasons puts your own reasons after the built-in ones', function () {
  var all = allReasons(['my reason']);
  assert.equal(all.length, DEFAULT_REASONS.length + 1);
  assert.equal(all[all.length - 1], 'my reason');
  assert.equal(allReasons().length, DEFAULT_REASONS.length);
});

test('custom reasons round-trip through storage', function () {
  var storage = fakeStorage();
  assert.deepEqual(loadCustomReasons(storage), []);
  saveCustomReasons(storage, ['my reason', 'another one']);
  assert.deepEqual(loadCustomReasons(storage), ['my reason', 'another one']);
  assert.equal(storage.getItem(CUSTOM_KEY), JSON.stringify(['my reason', 'another one']));
  // Broken or wrong-shaped stored data loads as empty, never throws.
  assert.deepEqual(loadCustomReasons(fakeStorage({ [CUSTOM_KEY]: 'not json' })), []);
  assert.deepEqual(loadCustomReasons(fakeStorage({ [CUSTOM_KEY]: '{"a":1}' })), []);
  assert.deepEqual(loadCustomReasons(fakeStorage({ [CUSTOM_KEY]: '["ok", 42, "  ", null]' })), ['ok']);
});

test('addCustomReason validates before adding', function () {
  assert.deepEqual(addCustomReason([], '  '), { ok: false, error: 'Type a reason first!' });
  assert.equal(addCustomReason([], 'x'.repeat(MAX_REASON_LENGTH + 1)).ok, false);
  assert.equal(addCustomReason([], 'x'.repeat(MAX_REASON_LENGTH)).ok, true);
  // Duplicates are rejected, case-insensitively, against built-ins too.
  assert.equal(addCustomReason([], DEFAULT_REASONS[0].toUpperCase()).ok, false);
  assert.equal(addCustomReason(['mine'], 'MINE').ok, false);
  // Trims and appends.
  var added = addCustomReason(['mine'], '  a new reason  ');
  assert.equal(added.ok, true);
  assert.deepEqual(added.list, ['mine', 'a new reason']);
  // A full jar refuses more.
  var full = Array.from({ length: MAX_CUSTOM_REASONS }, function (_, i) { return 'reason ' + i; });
  assert.equal(addCustomReason(full, 'one more').ok, false);
});

test('removeCustomReason drops one entry and leaves the rest', function () {
  assert.deepEqual(removeCustomReason(['a', 'b', 'c'], 1), ['a', 'c']);
  assert.deepEqual(removeCustomReason(['a', 'b'], 5), ['a', 'b']);
  assert.deepEqual(removeCustomReason(['a', 'b'], -1), ['a', 'b']);
});

test('pull count round-trips through storage and ignores junk', function () {
  var storage = fakeStorage();
  assert.equal(loadPullCount(storage), 0);
  savePullCount(storage, 12);
  assert.equal(loadPullCount(storage), 12);
  assert.equal(storage.getItem(COUNT_KEY), '12');
  assert.equal(loadPullCount(fakeStorage({ [COUNT_KEY]: 'nope' })), 0);
  assert.equal(loadPullCount(fakeStorage({ [COUNT_KEY]: '-3' })), 0);
});
