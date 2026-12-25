import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_TITLE,
  MAX_MESSAGE,
  MAX_CAPSULES,
  MAX_OPENS_AT,
  perthDateKey,
  nextDateKey,
  isRealDate,
  isOpen,
  daysUntil,
  formatOpenDate,
  countSealed,
  countOpened,
  sortCapsules,
  canRemove,
  validateCapsule
} from '../assets/js/time-capsule.js';
import {
  SEED_CAPSULES,
  SEED_COUNT,
  isRealDate as serverIsRealDate,
  perthDateKey as serverPerthDateKey,
  publicCapsules,
  normalizeStore,
  applyAction,
  onRequestGet,
  onRequestPost
} from '../functions/api/time-capsule.js';

const TODAY = '2026-12-26';

function capsule(overrides) {
  return {
    id: 't-test-1',
    title: 'For later',
    message: 'A note for you.',
    from: 'Luke',
    createdAt: '2026-12-26T00:00:00+08:00',
    opensAt: '2027-02-11',
    ...(overrides || {})
  };
}

function freshStore() {
  return {
    capsules: SEED_CAPSULES.map(function (c) { return { ...c }; }),
    sha: 'abc123'
  };
}

/* ---------------- Client helpers ---------------- */

test('perthDateKey reads the date in Australia/Perth, not UTC', function () {
  // 16:00 UTC is midnight in Perth — the next day there.
  assert.equal(perthDateKey(new Date('2026-12-25T16:00:00Z')), '2026-12-26');
  // 08:00 UTC is 16:00 in Perth — the same day.
  assert.equal(perthDateKey(new Date('2026-12-25T08:00:00Z')), '2026-12-25');
  assert.match(perthDateKey(), /^\d{4}-\d{2}-\d{2}$/);
});

test('nextDateKey rolls over months, years and leap days', function () {
  assert.equal(nextDateKey('2026-12-31'), '2027-01-01');
  assert.equal(nextDateKey('2027-02-28'), '2027-03-01');
  assert.equal(nextDateKey('2028-02-28'), '2028-02-29');
  assert.equal(nextDateKey('2026-12-26'), '2026-12-27');
});

test('isRealDate accepts real dates and rejects impossible ones', function () {
  assert.equal(isRealDate('2027-02-11'), true);
  assert.equal(isRealDate('2028-02-29'), true);
  assert.equal(isRealDate('2027-02-30'), false, 'February has no 30th');
  assert.equal(isRealDate('2027-02-29'), false, '2027 is not a leap year');
  assert.equal(isRealDate('2026-13-01'), false);
  assert.equal(isRealDate('2026-00-10'), false);
  assert.equal(isRealDate('2026-12-00'), false);
  assert.equal(isRealDate('2026-12-32'), false);
  assert.equal(isRealDate('11 Feb 2027'), false);
  assert.equal(isRealDate('2027-2-11'), false);
  assert.equal(isRealDate(20270211), false);
  assert.equal(isRealDate(null), false);
  assert.equal(isRealDate('2025-12-26'), false, 'before the earliest year');
  assert.equal(isRealDate('2033-01-01'), false, 'after the latest year');
  assert.equal(serverIsRealDate('2027-02-30'), false, 'server and client agree');
  assert.equal(serverIsRealDate('2027-02-11'), true);
});

test('isOpen opens on the day itself and stays open after', function () {
  assert.equal(isOpen(capsule({ opensAt: '2026-12-26' }), TODAY), true);
  assert.equal(isOpen(capsule({ opensAt: '2026-12-25' }), TODAY), true);
  assert.equal(isOpen(capsule({ opensAt: '2026-12-27' }), TODAY), false);
  assert.equal(isOpen(capsule({ opensAt: '2027-02-11' }), TODAY), false);
  assert.equal(isOpen(capsule({ opensAt: null }), TODAY), false);
  assert.equal(isOpen(null, TODAY), false);
});

test('daysUntil counts whole days to opening', function () {
  assert.equal(daysUntil('2026-12-26', TODAY), 0);
  assert.equal(daysUntil('2026-12-27', TODAY), 1);
  assert.equal(daysUntil('2026-12-31', TODAY), 5);
  assert.equal(daysUntil('2027-01-01', TODAY), 6, 'across the new year');
  assert.equal(daysUntil('2026-12-25', TODAY), -1);
  assert.equal(daysUntil('2027-02-11', TODAY), 47);
});

test('formatOpenDate reads as an Australian date', function () {
  assert.equal(formatOpenDate('2027-02-11'), '11 Feb 2027');
  assert.equal(formatOpenDate('2027-07-21'), '21 July 2027');
  assert.equal(formatOpenDate('not-a-date'), 'not-a-date');
});

test('sortCapsules puts sealed notes first, soonest first, then opened newest first', function () {
  var sealedSoon = capsule({ id: 'a', opensAt: '2027-01-15' });
  var sealedLater = capsule({ id: 'b', opensAt: '2027-06-01' });
  var openedRecent = capsule({ id: 'c', opensAt: '2026-12-20' });
  var openedOlder = capsule({ id: 'd', opensAt: '2026-11-01' });
  var sorted = sortCapsules([openedOlder, sealedLater, openedRecent, sealedSoon], TODAY);
  assert.deepEqual(sorted.map(function (c) { return c.id; }), ['a', 'b', 'c', 'd']);
  assert.deepEqual(sortCapsules([], TODAY), []);
});

test('countSealed and countOpened split the capsule on today', function () {
  var list = [
    capsule({ id: 'a', opensAt: '2027-02-11' }),
    capsule({ id: 'b', opensAt: '2026-12-26' }),
    capsule({ id: 'c', opensAt: '2026-12-01' })
  ];
  assert.equal(countSealed(list, TODAY), 1);
  assert.equal(countOpened(list, TODAY), 2);
  assert.equal(countSealed([], TODAY), 0);
  assert.equal(countOpened([], TODAY), 0);
});

test('canRemove lets only the sealer take a note back', function () {
  assert.equal(canRemove(capsule({ from: 'Luke' }), 'Luke'), true);
  assert.equal(canRemove(capsule({ from: 'Luke' }), 'Charlotte'), false);
  assert.equal(canRemove(capsule({ from: 'Charlotte' }), 'Charlotte'), true);
  assert.equal(canRemove(capsule({ from: 'Luke' }), 'Unknown'), false);
  assert.equal(canRemove(null, 'Luke'), false);
});

test('validateCapsule takes ordinary words and refuses invisible-only notes', function () {
  // A note of capitals is a real note — the invisible-character
  // check must only strip zero-width characters, never letters.
  assert.equal(validateCapsule([], '', 'LOL', '2027-02-11', TODAY).ok, true);
  assert.equal(validateCapsule([], '', 'XOXO', '2027-02-11', TODAY).ok, true);
  assert.equal(validateCapsule([], '', 'YAY', '2027-02-11', TODAY).ok, true);
  assert.equal(validateCapsule([], '', '\uFEFF', '2027-02-11', TODAY).ok, false);
  assert.equal(validateCapsule([], '', '\u200B', '2027-02-11', TODAY).ok, false);
});

test('validateCapsule checks the note, the title and the opening date', function () {
  var ok = validateCapsule([], 'For you', 'A lovely note.', '2027-02-11', TODAY);
  assert.equal(ok.ok, true);
  assert.equal(ok.title, 'For you');
  assert.equal(ok.message, 'A lovely note.');
  assert.equal(ok.opensAt, '2027-02-11');
  // An untitled note is fine — the title is optional.
  assert.equal(validateCapsule([], '', 'A lovely note.', '2027-02-11', TODAY).ok, true);
  assert.equal(validateCapsule([], '  ', 'A lovely note.', '2027-02-11', TODAY).ok, true);
  // Trims the note and title.
  var trimmed = validateCapsule([], '  hi  ', '  hello  ', '2027-02-11', TODAY);
  assert.equal(trimmed.title, 'hi');
  assert.equal(trimmed.message, 'hello');
  // Empty or invisible-only notes are refused.
  assert.equal(validateCapsule([], '', '  ', '2027-02-11', TODAY).ok, false);
  assert.equal(validateCapsule([], '', '\uFEFF', '2027-02-11', TODAY).ok, false);
  // Over-length text is refused, not truncated.
  assert.equal(validateCapsule([], 'x'.repeat(MAX_TITLE + 1), 'ok', '2027-02-11', TODAY).ok, false);
  assert.equal(validateCapsule([], 'x'.repeat(MAX_TITLE), 'ok', '2027-02-11', TODAY).ok, true);
  assert.equal(validateCapsule([], '', 'x'.repeat(MAX_MESSAGE + 1), '2027-02-11', TODAY).ok, false);
  assert.equal(validateCapsule([], '', 'x'.repeat(MAX_MESSAGE), '2027-02-11', TODAY).ok, true);
  // The opening date must be a real future date.
  assert.equal(validateCapsule([], '', 'ok', '', TODAY).ok, false);
  assert.equal(validateCapsule([], '', 'ok', '2027-02-30', TODAY).ok, false);
  assert.equal(validateCapsule([], '', 'ok', '2027-02-30', TODAY).error, 'Pick a real date for it to open.');
  assert.equal(validateCapsule([], '', 'ok', '2026-12-26', TODAY).ok, false, 'today is not a future date');
  assert.equal(validateCapsule([], '', 'ok', '2026-12-26', TODAY).error, 'It has to open in the future — pick tomorrow or later.');
  assert.equal(validateCapsule([], '', 'ok', '2026-12-25', TODAY).ok, false, 'the past is not a future date');
  assert.equal(validateCapsule([], '', 'ok', '2026-12-25', TODAY).error, 'That day has already passed — pick a future date.');
  assert.equal(validateCapsule([], '', 'ok', '2026-12-27', TODAY).ok, true, 'tomorrow is the earliest');
  assert.equal(validateCapsule([], '', 'ok', '2033-01-01', TODAY).ok, false, 'too far out');
  assert.equal(validateCapsule([], '', 'ok', '2033-01-01', TODAY).error, 'Pick a date before 2033.');
  assert.equal(validateCapsule([], '', 'ok', MAX_OPENS_AT, TODAY).ok, true);
  // A full capsule refuses more.
  var full = Array.from({ length: MAX_CAPSULES }, function (_, i) { return capsule({ id: 'c' + i }); });
  assert.equal(validateCapsule(full, '', 'one more', '2027-02-11', TODAY).ok, false);
});

/* ---------------- Endpoint: seeds and store ---------------- */

test('the capsule starts with two sealed notes, one from each of them', function () {
  assert.equal(SEED_COUNT, 2);
  assert.equal(SEED_CAPSULES.length, 2);
  var ids = SEED_CAPSULES.map(function (c) { return c.id; });
  assert.equal(new Set(ids).size, 2, 'seed ids are distinct');
  assert.deepEqual(SEED_CAPSULES.map(function (c) { return c.from; }).sort(), ['Charlotte', 'Luke']);
  SEED_CAPSULES.forEach(function (c) {
    assert.ok(c.title && c.message, 'seed has a title and a note');
    assert.ok(isRealDate(c.opensAt), 'seed opens on a real date: ' + c.opensAt);
    assert.ok(c.opensAt > TODAY, 'seed opens in the future: ' + c.opensAt);
    assert.equal(isOpen(c, TODAY), false, 'both seeds start sealed');
  });
  assert.equal(SEED_CAPSULES[0].opensAt, '2027-02-11', 'the anniversary note');
  assert.equal(SEED_CAPSULES[1].opensAt, '2027-07-21', 'the birthday note');
});

test('normalizeStore passes a good store and fails loudly on a bad one', function () {
  assert.deepEqual(normalizeStore({ capsules: [capsule()] }), { capsules: [capsule()] });
  assert.deepEqual(normalizeStore({ capsules: [] }), { capsules: [] });
  assert.deepEqual(normalizeStore({}), { capsules: [] });
  // A capsule with no note, a bad date or an unknown sealer is not
  // silently dropped — the next save would erase it for good.
  assert.throws(function () { normalizeStore({ capsules: [capsule({ message: '' })] }); }, /could not be read/);
  assert.throws(function () { normalizeStore({ capsules: [capsule({ opensAt: '2027-02-30' })] }); }, /could not be read/);
  assert.throws(function () { normalizeStore({ capsules: [capsule({ from: 'Alex' })] }); }, /could not be read/);
  assert.throws(function () { normalizeStore({ capsules: [capsule(), capsule()] }); }, /twice/);
});

/* ---------------- Endpoint: actions ---------------- */

test('add seals a note at the end with a fresh id', function () {
  var store = freshStore();
  var outcome = applyAction(store, { action: 'add', title: 'For you', message: 'Hello, future.', opensAt: '2030-06-15', from: 'Charlotte' });
  assert.equal(outcome.changed, true);
  assert.equal(store.capsules.length, SEED_COUNT + 1);
  var added = store.capsules[store.capsules.length - 1];
  assert.equal(added.title, 'For you');
  assert.equal(added.message, 'Hello, future.');
  assert.equal(added.opensAt, '2030-06-15');
  assert.equal(added.from, 'Charlotte');
  assert.ok(added.id && !SEED_CAPSULES.some(function (c) { return c.id === added.id; }));
  assert.match(outcome.message, /Charlotte sealed a note for 2030-06-15/);
  // The title is optional and the note is trimmed.
  var untitled = applyAction(freshStore(), { action: 'add', message: '  hi  ', opensAt: '2030-06-15', from: 'Luke' });
  assert.equal(untitled.result.capsules[SEED_COUNT].title, '');
  assert.equal(untitled.result.capsules[SEED_COUNT].message, 'hi');
});

test('add refuses bad input before anything is stored', function () {
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', opensAt: '2030-06-15', from: 'Alex' }); }, /known person/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', opensAt: '2030-06-15' }); }, /known person/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 42, opensAt: '2030-06-15', from: 'Luke' }); }, /needs a note/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: '   ', opensAt: '2030-06-15', from: 'Luke' }); }, /needs a note/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'x'.repeat(MAX_MESSAGE + 1), opensAt: '2030-06-15', from: 'Luke' }); }, /500 characters/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', title: 'x'.repeat(MAX_TITLE + 1), message: 'hi', opensAt: '2030-06-15', from: 'Luke' }); }, /80 characters/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', opensAt: '2030-02-30', from: 'Luke' }); }, /real date/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', opensAt: '2026-01-01', from: 'Luke' }); }, /already passed/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', opensAt: '2033-01-01', from: 'Luke' }); }, /before 2033/);
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: 'hi', from: 'Luke' }); }, /real date/);
  // Ordinary words are real notes, and invisible-only notes are not.
  assert.doesNotThrow(function () { applyAction(freshStore(), { action: 'add', message: 'LOL', opensAt: '2030-06-15', from: 'Luke' }); });
  assert.throws(function () { applyAction(freshStore(), { action: 'add', message: '\uFEFF', opensAt: '2030-06-15', from: 'Luke' }); }, /needs a note/);
  // A full capsule refuses more — and the store is untouched.
  var store = freshStore();
  store.capsules = Array.from({ length: MAX_CAPSULES }, function (_, i) { return capsule({ id: 'c' + i }); });
  assert.throws(function () { applyAction(store, { action: 'add', message: 'one more', opensAt: '2030-06-15', from: 'Luke' }); }, /full/);
  assert.equal(store.capsules.length, MAX_CAPSULES);
});

test('remove lets only the sealer take a note back', function () {
  var store = freshStore();
  var seed = SEED_CAPSULES[0];
  assert.throws(function () { applyAction(freshStore(), { action: 'remove', id: seed.id, by: 'Charlotte' }); }, /Only the person who sealed it/);
  assert.throws(function () { applyAction(freshStore(), { action: 'remove', id: 'no-such-id', by: 'Luke' }); }, /not in the capsule/);
  assert.throws(function () { applyAction(freshStore(), { action: 'remove', id: seed.id, by: 'Alex' }); }, /known person/);
  var outcome = applyAction(store, { action: 'remove', id: seed.id, by: seed.from });
  assert.equal(outcome.changed, true);
  assert.equal(store.capsules.length, SEED_COUNT - 1);
  assert.ok(!store.capsules.some(function (c) { return c.id === seed.id; }));
});

test('an unknown action is rejected', function () {
  assert.throws(function () { applyAction(freshStore(), { action: 'dance' }); }, /Unknown action/);
});

test('the server reads today in Perth, not UTC', function () {
  assert.match(serverPerthDateKey(), /^\d{4}-\d{2}-\d{2}$/);
  // 16:00 UTC is midnight in Perth — the next day there.
  assert.equal(serverPerthDateKey(new Date('2026-12-25T16:00:00Z')), '2026-12-26');
  assert.equal(serverPerthDateKey(new Date('2026-12-25T08:00:00Z')), '2026-12-25');
});

test('publicCapsules blanks sealed notes and keeps opened ones', function () {
  var sealed = capsule({ id: 's', opensAt: '2027-02-11', message: 'Not yet.' });
  var opened = capsule({ id: 'o', opensAt: '2026-12-01', message: 'Hello at last.' });
  var out = publicCapsules([sealed, opened], TODAY);
  assert.equal(out[0].message, '', 'a sealed note’s words never leave the server');
  assert.equal(out[0].title, 'For later', 'the title still shows');
  assert.equal(out[1].message, 'Hello at last.', 'an opened note still reads');
  // The input is untouched — only the response copy is blanked.
  assert.equal(sealed.message, 'Not yet.');
  // On the day itself the note is open.
  assert.equal(publicCapsules([capsule({ opensAt: TODAY, message: 'Today!' })], TODAY)[0].message, 'Today!');
});

/* ---------------- Handlers (fetch stubbed) ---------------- */

function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

function makeFetch(initialStore, putBehaviour) {
  let saved = null;
  let putCalls = 0;
  let getCalls = 0;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      getCalls++;
      // initialStore may be a function of the GET count, so a test
      // can change the capsule between reads.
      const store = typeof initialStore === 'function' ? initialStore(getCalls) : initialStore;
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(store)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    putCalls++;
    saved = JSON.parse(options.body);
    if (putBehaviour) return putBehaviour(putCalls);
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  return {
    fetchStub,
    putCalls: function () { return putCalls; },
    savedStore: function () {
      return JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8'));
    }
  };
}

function context(stub) {
  const realFetch = globalThis.fetch;
  globalThis.fetch = stub;
  return {
    env: { GITHUB_REPO: 'DinoLL288/Charlotte-', GITHUB_TOKEN: 'test-token', GITHUB_BRANCH: 'main' },
    restore: function () { globalThis.fetch = realFetch; }
  };
}

function postRequest(payload, contentType = 'application/json') {
  return new Request('https://example.com/api/time-capsule', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body: JSON.stringify(payload)
  });
}

test('GET returns the capsules and the count, with sealed notes blanked', async function () {
  const store = freshStore();
  const opened = capsule({ id: 't-opened', title: 'From last month', message: 'Hello at last.', from: 'Charlotte', opensAt: '2026-12-01' });
  const stub = makeFetch({ capsules: [...store.capsules, opened] });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.capsules.length, SEED_COUNT + 1);
    assert.equal(data.count, SEED_COUNT + 1);
    assert.equal(data.capsules[0].id, 'seed-anniversary');
    // The seeds open in 2027, so their words never leave the server.
    assert.equal(data.capsules[0].message, '');
    assert.equal(data.capsules[1].message, '');
    assert.equal(data.capsules[0].title, 'Two years of us', 'the title still shows');
    // The opened note still reads.
    assert.equal(data.capsules[2].message, 'Hello at last.');
  } finally {
    ctx.restore();
  }
});

test('GET returns the seed capsules when the store file is missing', async function () {
  // A deleted store file must not leave the capsule empty — the
  // seeds are the starting capsule.
  let putBody = null;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      return new Response(JSON.stringify({ message: 'Not Found' }), {
        status: 404, headers: { 'content-type': 'application/json' }
      });
    }
    putBody = JSON.parse(options.body);
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  const ctx = context(fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.capsules.length, SEED_COUNT);
    assert.equal(data.count, SEED_COUNT);
    assert.deepEqual(data.capsules.map(function (c) { return c.id; }), SEED_CAPSULES.map(function (c) { return c.id; }));

    // And an add on the missing file saves the seeded capsule, plus one.
    const addRes = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', title: 'Surprise', message: 'For you, later.', opensAt: '2030-06-15', from: 'Luke' }) });
    assert.equal(addRes.status, 200);
    const saved = JSON.parse(Buffer.from(putBody.content, 'base64').toString('utf8'));
    assert.equal(saved.capsules.length, SEED_COUNT + 1);
    assert.equal(saved.capsules[SEED_COUNT].message, 'For you, later.');
    assert.equal(putBody.sha, undefined, 'a new file is created, not updated');
  } finally {
    ctx.restore();
  }
});

test('POST add saves the capsule with the new note at the end', async function () {
  const store = freshStore();
  const stub = makeFetch({ capsules: store.capsules });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', title: 'Surprise', message: 'For you, later.', opensAt: '2030-06-15', from: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    // The reply blanks the new note — it is sealed until 2030.
    assert.equal(data.capsules[data.capsules.length - 1].message, '');
    // The saved file keeps the full text.
    const saved = stub.savedStore();
    assert.equal(saved.capsules[saved.capsules.length - 1].message, 'For you, later.');
    assert.equal(saved.capsules[saved.capsules.length - 1].from, 'Charlotte');
    assert.equal(saved.capsules.length, SEED_COUNT + 1);
  } finally {
    ctx.restore();
  }
});

test('POST remove saves the capsule without the note', async function () {
  const store = freshStore();
  const stub = makeFetch({ capsules: store.capsules });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'remove', id: 'seed-birthday', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.capsules.length, SEED_COUNT - 1);
    assert.equal(data.capsules[0].message, '', 'the remaining sealed note stays blanked in the reply');
    const saved = stub.savedStore();
    assert.equal(saved.capsules.length, SEED_COUNT - 1);
    assert.ok(!saved.capsules.some(function (c) { return c.id === 'seed-birthday'; }));
  } finally {
    ctx.restore();
  }
});

test('POST refuses non-JSON writes', async function () {
  const store = freshStore();
  const stub = makeFetch({ capsules: store.capsules });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add' }, 'text/plain') });
    assert.equal(res.status, 415);
    assert.equal(stub.putCalls(), 0, 'nothing was saved');
  } finally {
    ctx.restore();
  }
});

test('POST retries after a simultaneous save instead of erasing it', async function () {
  // The first read sees the two seeds; someone else seals a note
  // in between, so the first PUT is rejected as stale; the retry
  // re-reads, finds three notes, and saves all four.
  const otherNote = capsule({ id: 't-other', title: 'From the other side', message: 'I sealed this first.', from: 'Charlotte', opensAt: '2030-01-01' });
  const stub = makeFetch(function (getCalls) {
    return getCalls === 1
      ? { capsules: SEED_CAPSULES.map(function (c) { return { ...c }; }) }
      : { capsules: [...SEED_CAPSULES.map(function (c) { return { ...c }; }), otherNote] };
  }, function (putCalls) {
    if (putCalls === 1) {
      return new Response(JSON.stringify({ message: 'sha mismatch' }), {
        status: 409, headers: { 'content-type': 'application/json' }
      });
    }
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', title: 'Mine', message: 'Sealed at the same moment.', opensAt: '2030-06-15', from: 'Luke' }) });
    assert.equal(res.status, 200);
    assert.equal(stub.putCalls(), 2, 'the PUT was retried once');
    const saved = stub.savedStore();
    assert.equal(saved.capsules.length, SEED_COUNT + 2, 'both notes survive');
    assert.ok(saved.capsules.some(function (c) { return c.id === 't-other'; }), 'the other person’s note is kept');
    assert.ok(saved.capsules.some(function (c) { return c.message === 'Sealed at the same moment.'; }));
    // The saved file keeps both notes in full, but the reply blanks
    // sealed ones — neither note's words leave the server early.
    const data = await res.json();
    assert.ok(data.capsules.every(function (c) { return c.message === ''; }), 'every note in the reply is still sealed');
  } finally {
    ctx.restore();
  }
});

test('GET fails closed without GitHub configuration', async function () {
  const res = await onRequestGet({ env: {} });
  assert.equal(res.status, 500);
  const data = await res.json();
  assert.deepEqual(data.capsules, []);
  assert.ok(data.error);
});
