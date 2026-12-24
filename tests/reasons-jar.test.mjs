import test from 'node:test';
import assert from 'node:assert/strict';
import {
  DEFAULT_REASONS,
  COUNT_KEY,
  MAX_CUSTOM_REASONS,
  MAX_REASON_LENGTH,
  dateKey,
  hashString,
  reasonForDate,
  pickReason,
  canRemove,
  addedLabel,
  validateReason,
  comparableText,
  seedReasonObjects,
  loadPullCount,
  savePullCount
} from '../assets/js/reasons-jar.js';
import {
  SEED_REASONS,
  SEED_COUNT,
  normalizeStore,
  applyAction,
  onRequestGet,
  onRequestPost
} from '../functions/api/reasons-jar.js';

function freshStore() {
  return {
    reasons: SEED_REASONS.map(function (reason) {
      return { ...reason };
    }),
    sha: 'abc123'
  };
}

function seedObjects() {
  return seedReasonObjects();
}

function add(store, text, by = 'Luke') {
  return applyAction(store, { action: 'add', text, by });
}

function remove(store, id, by = 'Luke') {
  return applyAction(store, { action: 'remove', id, by });
}

function fakeStorage(initial) {
  var store = new Map(Object.entries(initial || {}));
  return {
    getItem: function (key) { return store.has(key) ? store.get(key) : null; },
    setItem: function (key, value) { store.set(key, String(value)); },
    removeItem: function (key) { store.delete(key); }
  };
}

/* ---------------- Client helpers ---------------- */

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
  assert.equal(dateKey(new Date(2026, 11, 25)), '2026-12-25');
  assert.equal(dateKey(new Date(2026, 0, 5)), '2026-01-05');
  assert.match(dateKey(), /^\d{4}-\d{2}-\d{2}$/);
});

test('reasonForDate is the same reason for the same day, every time', function () {
  var reasons = seedObjects();
  var first = reasonForDate(reasons, '2026-12-25');
  assert.ok(reasons.includes(first));
  assert.equal(reasonForDate(reasons, '2026-12-25'), first);
  assert.equal(reasonForDate(reasons, '2026-12-25'), first);
  // Different days can differ, and the hash spreads across the jar.
  var seen = new Set();
  for (var d = 1; d <= 30; d++) {
    seen.add(reasonForDate(reasons, '2026-12-' + String(d).padStart(2, '0')).id);
  }
  assert.ok(seen.size > 10, 'a month of days covers many reasons, got ' + seen.size);
  // Consecutive days do not just walk the jar in order.
  var steps = 0;
  var prev = null;
  for (var d2 = 1; d2 <= 30; d2++) {
    var pick = reasonForDate(reasons, '2026-12-' + String(d2).padStart(2, '0'));
    var index = reasons.indexOf(pick);
    if (prev !== null && index === (prev + 1) % reasons.length) steps++;
    prev = index;
  }
  assert.ok(steps < 15, 'consecutive days step forward ' + steps + ' times out of 29');
  assert.equal(reasonForDate([], '2026-12-25'), null);
});

test('today’s reason comes from the seed list, so adding reasons cannot move it', function () {
  // The pick is hash % length, so a pick from the whole jar would
  // move every time a reason is added or taken out. The page picks
  // today's reason from the thirty the jar came with, which never
  // changes length — the same day always shows the same reason,
  // however many reasons are added afterwards.
  var seeds = seedReasonObjects();
  var withAdded = seeds.concat([
    { id: 'r-1', text: 'A new reason', addedBy: 'Luke', addedAt: '' },
    { id: 'r-2', text: 'Another new reason', addedBy: 'Charlotte', addedAt: '' }
  ]);
  // The hazard is real: on some December days the full-jar pick
  // differs from the seed pick, so picking from the whole jar
  // would move today's reason when the jar grows.
  var moved = 0;
  for (var d = 1; d <= 31; d++) {
    var date = '2026-12-' + String(d).padStart(2, '0');
    if (reasonForDate(withAdded, date).id !== reasonForDate(seeds, date).id) moved++;
  }
  assert.ok(moved > 0, 'a growing jar would move today’s reason on ' + moved + ' December days');
  // …while the seed pick itself never moves.
  for (var d2 = 1; d2 <= 31; d2++) {
    var date2 = '2026-12-' + String(d2).padStart(2, '0');
    assert.equal(reasonForDate(seedReasonObjects(), date2).id, reasonForDate(seeds, date2).id);
  }
});

test('hashString is deterministic', function () {
  assert.equal(hashString('2026-12-25'), hashString('2026-12-25'));
  assert.notEqual(hashString('2026-12-25'), hashString('2026-12-26'));
});

test('pickReason stays in range and never repeats the last one', function () {
  var reasons = seedObjects();
  for (var i = 0; i < 200; i++) {
    var picked = pickReason(reasons, 7);
    assert.ok(picked.index >= 0 && picked.index < reasons.length);
    assert.notEqual(picked.index, 7);
    assert.equal(picked.reason, reasons[picked.index]);
  }
  // A forced repeat steps to the next slip instead.
  assert.equal(pickReason(reasons, 0, function () { return 0; }).index, 1);
  assert.equal(pickReason(reasons, 29, function () { return 0.999; }).index, 0);
  // One reason in the jar is the only possible pick.
  assert.deepEqual(pickReason([{ id: 'x', text: 'only one' }], 0), { reason: { id: 'x', text: 'only one' }, index: 0 });
  assert.deepEqual(pickReason([], -1), { reason: null, index: -1 });
});

test('canRemove lets only the adder take their own reason back out', function () {
  var mine = { id: 'r-1', text: 'Mine', addedBy: 'Luke', addedAt: '' };
  var theirs = { id: 'r-2', text: 'Theirs', addedBy: 'Charlotte', addedAt: '' };
  var seed = { id: 'seed-1', text: 'A seed', addedBy: '', addedAt: '' };
  assert.equal(canRemove(mine, 'Luke'), true);
  assert.equal(canRemove(mine, 'Charlotte'), false);
  assert.equal(canRemove(theirs, 'Charlotte'), true);
  // A reason that came with the jar has no adder, so it stays in.
  assert.equal(canRemove(seed, 'Luke'), false);
  assert.equal(canRemove(seed, 'Charlotte'), false);
  assert.equal(canRemove(mine, 'Sam'), false);
  assert.equal(canRemove(mine, 'Unknown'), false);
  assert.equal(canRemove(null, 'Luke'), false);
});

test('addedLabel names the adder and the Perth date, and stays empty for seeds', function () {
  assert.equal(addedLabel({ id: 'seed-1', text: 'A seed', addedBy: '', addedAt: '' }), '');
  assert.equal(addedLabel({ id: 'r-1', text: 'Mine', addedBy: 'Luke', addedAt: '' }), 'Added by Luke');
  assert.equal(
    addedLabel({ id: 'r-1', text: 'Mine', addedBy: 'Charlotte', addedAt: '2026-12-25T10:00:00+08:00' }),
    'Added by Charlotte · 25 Dec'
  );
  assert.equal(addedLabel(null), '');
});

test('validateReason checks before a reason is sent', function () {
  var reasons = seedObjects();
  assert.deepEqual(validateReason(reasons, '  '), { ok: false, error: 'Type a reason first!' });
  // A reason of only invisible characters looks empty once shown.
  assert.deepEqual(validateReason(reasons, '\u200B'), { ok: false, error: 'Type a reason first!' });
  assert.equal(validateReason(reasons, 'x'.repeat(MAX_REASON_LENGTH + 1)).ok, false);
  assert.equal(validateReason(reasons, 'x'.repeat(MAX_REASON_LENGTH)).ok, true);
  // Length counts code points, so a long run of emoji is too long.
  assert.equal(validateReason(reasons, '💝'.repeat(121)).ok, false);
  assert.equal(validateReason(reasons, '💝'.repeat(120)).ok, true);
  // Duplicates are rejected, case-insensitively, against the seeds too.
  assert.equal(validateReason(reasons, DEFAULT_REASONS[0].toUpperCase()).ok, false);
  var withMine = reasons.concat([{ id: 'r-1', text: 'mine', addedBy: 'Luke', addedAt: '' }]);
  assert.equal(validateReason(withMine, 'MINE').ok, false);
  // …and extra spacing or a curly apostrophe does not smuggle a copy in.
  assert.equal(validateReason(withMine, '  mine  ').ok, false);
  assert.equal(validateReason(withMine, 'mi  ne').ok, true);
  var withApostrophe = reasons.concat([{ id: 'r-1', text: "you're lovely", addedBy: 'Luke', addedAt: '' }]);
  assert.equal(validateReason(withApostrophe, 'you’re lovely').ok, false);
  // Trims and passes the clean text back.
  assert.deepEqual(validateReason(reasons, '  a new reason  '), { ok: true, text: 'a new reason' });
  // A full jar refuses more of your own — the seeds do not count.
  var full = reasons.concat(Array.from({ length: MAX_CUSTOM_REASONS }, function (_, i) {
    return { id: 'r-' + i, text: 'reason ' + i, addedBy: 'Luke', addedAt: '' };
  }));
  assert.equal(validateReason(full, 'one more').ok, false);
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

test('comparableText ignores spacing, case and apostrophe style', function () {
  assert.equal(comparableText('  Hello   World  '), 'hello world');
  assert.equal(comparableText('you’re lovely'), "you're lovely");
  assert.equal(comparableText('you‘re lovely'), "you're lovely");
  assert.equal(comparableText(null), '');
  assert.equal(comparableText(''), '');
});

test('seedReasonObjects is the thirty the jar came with', function () {
  const seeds = seedReasonObjects();
  assert.equal(seeds.length, 30);
  seeds.forEach(function (reason, i) {
    assert.equal(reason.id, 'seed-' + (i + 1));
    assert.equal(reason.text, DEFAULT_REASONS[i]);
    assert.equal(reason.addedBy, '');
  });
  assert.deepEqual(seeds.map(function (r) { return r.text; }), SEED_REASONS.map(function (r) { return r.text; }));
});

/* ---------------- The seed reasons ---------------- */

test('the jar starts with 30 unique seed reasons that came with it', function () {
  assert.equal(SEED_REASONS.length, 30);
  assert.equal(SEED_COUNT, 30);
  const ids = SEED_REASONS.map(function (r) { return r.id; });
  assert.equal(new Set(ids).size, 30);
  SEED_REASONS.forEach(function (reason, i) {
    assert.equal(reason.id, 'seed-' + (i + 1));
    assert.equal(reason.addedBy, '', 'a seed reason has no adder: ' + reason.id);
    assert.ok(reason.text && [...reason.text].length <= MAX_REASON_LENGTH, 'reason fits on a slip: ' + reason.text);
  });
  // The seeds are the same thirty the page falls back to offline.
  assert.deepEqual(SEED_REASONS.map(function (r) { return r.text; }), DEFAULT_REASONS);
});

/* ---------------- The store ---------------- */

test('normalizeStore accepts the seed jar and an empty jar', function () {
  const store = normalizeStore(freshStore());
  assert.equal(store.reasons.length, SEED_COUNT);
  assert.deepEqual(normalizeStore({ reasons: [] }), { reasons: [] });
});

test('normalizeStore rejects a damaged jar instead of dropping reasons', function () {
  const emptyText = freshStore();
  emptyText.reasons[0] = { ...emptyText.reasons[0], text: '   ' };
  assert.throws(function () { normalizeStore(emptyText); }, /could not be read/);

  const unknownPerson = freshStore();
  unknownPerson.reasons[0] = { ...unknownPerson.reasons[0], addedBy: 'Sam' };
  assert.throws(function () { normalizeStore(unknownPerson); }, /could not be read/);

  const objectText = freshStore();
  objectText.reasons[0] = { ...objectText.reasons[0], text: { text: 'Hi' } };
  assert.throws(function () { normalizeStore(objectText); }, /could not be read/);

  const longText = freshStore();
  longText.reasons[0] = { ...longText.reasons[0], text: 'y'.repeat(121) };
  assert.throws(function () { normalizeStore(longText); }, /could not be read/);

  const duplicate = freshStore();
  duplicate.reasons[1] = { ...duplicate.reasons[0] };
  assert.throws(function () { normalizeStore(duplicate); }, /twice/);
});

/* ---------------- Actions ---------------- */

test('add puts the new reason at the end, with the adder and the time', function () {
  const store = freshStore();
  const outcome = add(store, 'The way you hum while you cook', 'Charlotte');
  assert.equal(store.reasons.length, SEED_COUNT + 1);
  const reason = store.reasons[store.reasons.length - 1];
  assert.equal(reason.text, 'The way you hum while you cook');
  assert.equal(reason.addedBy, 'Charlotte');
  assert.ok(reason.id.startsWith('r-'));
  assert.ok(reason.addedAt);
  assert.equal(outcome.changed, true);
});

test('add rejects bad input', function () {
  const store = freshStore();
  assert.throws(function () { add(store, '', 'Luke'); }, /needs some words/);
  assert.throws(function () { add(store, '   ', 'Luke'); }, /needs some words/);
  assert.throws(function () { add(store, 'A reason', 'Sam'); }, /known person/);
  // A non-string reason must not be coerced into "[object Object]".
  assert.throws(function () { add(store, { text: 'A reason' }, 'Luke'); }, /needs some words/);
  // Over-length values are rejected, not truncated.
  assert.throws(function () { add(store, 'x'.repeat(121), 'Luke'); }, /under 120/);
  assert.throws(function () { add(store, '💝'.repeat(121), 'Luke'); }, /under 120/);
  // Duplicates are rejected, case-insensitively.
  assert.throws(function () { add(store, DEFAULT_REASONS[0].toUpperCase(), 'Luke'); }, /already in the jar/);
  add(store, 'A new reason', 'Luke');
  assert.throws(function () { add(store, 'a new reason', 'Charlotte'); }, /already in the jar/);
  // …and extra spacing or a curly apostrophe does not smuggle a copy in.
  assert.throws(function () { add(store, '  a   new   reason  ', 'Charlotte'); }, /already in the jar/);
  assert.throws(function () { add(store, 'a new reason', 'Charlotte'); }, /already in the jar/);
  // A reason of only invisible characters is empty.
  assert.throws(function () { add(store, '\u200B', 'Luke'); }, /needs some words/);
  assert.equal(store.reasons.length, SEED_COUNT + 1);
});

test('add refuses a 51st reason of your own', function () {
  const store = freshStore();
  for (let i = 0; i < MAX_CUSTOM_REASONS; i++) {
    add(store, 'reason ' + i, 'Luke');
  }
  assert.equal(store.reasons.length, SEED_COUNT + MAX_CUSTOM_REASONS);
  assert.throws(function () { add(store, 'one more', 'Luke'); }, /jar is full/);
});

test('remove takes only your own added reason back out', function () {
  const store = freshStore();
  add(store, 'Mine to take back', 'Luke');
  const mine = store.reasons[store.reasons.length - 1];
  add(store, 'Theirs to keep', 'Charlotte');
  const theirs = store.reasons[store.reasons.length - 1];
  assert.throws(function () { remove(store, mine.id, 'Charlotte'); }, /Only the person who added it/);
  assert.throws(function () { remove(store, theirs.id, 'Luke'); }, /Only the person who added it/);
  // A seed reason came with the jar, so it stays in.
  assert.throws(function () { remove(store, 'seed-1', 'Luke'); }, /came with the jar/);
  assert.throws(function () { remove(store, 'not-a-reason', 'Luke'); }, /not in the jar/);
  assert.throws(function () { remove(store, mine.id, 'Sam'); }, /known person/);
  const outcome = remove(store, mine.id, 'Luke');
  assert.equal(store.reasons.length, SEED_COUNT + 1);
  assert.equal(store.reasons.find(function (r) { return r.id === mine.id; }), undefined);
  assert.equal(outcome.changed, true);
});

test('an unknown action is rejected', function () {
  assert.throws(function () { applyAction(freshStore(), { action: 'dance' }); }, /Unknown action/);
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
      // can change the jar between reads.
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
  return new Request('https://example.com/api/reasons-jar', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body: JSON.stringify(payload)
  });
}

test('GET returns the reasons and the count', async function () {
  const store = freshStore();
  add(store, 'A new reason', 'Charlotte');
  const stub = makeFetch({ reasons: store.reasons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.reasons.length, SEED_COUNT + 1);
    assert.equal(data.count, SEED_COUNT + 1);
    assert.equal(data.reasons[data.reasons.length - 1].text, 'A new reason');
  } finally {
    ctx.restore();
  }
});

test('GET returns the seed reasons when the store file is missing', async function () {
  // A deleted store file must not leave the jar empty — the seeds
  // are the starting jar.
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
    assert.equal(data.reasons.length, SEED_COUNT);
    assert.equal(data.count, SEED_COUNT);
    assert.deepEqual(data.reasons.map(function (r) { return r.id; }), SEED_REASONS.map(function (r) { return r.id; }));

    // And an add on the missing file saves the seeded jar, plus one.
    const addRes = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', text: 'A surprise', by: 'Luke' }) });
    assert.equal(addRes.status, 200);
    const saved = JSON.parse(Buffer.from(putBody.content, 'base64').toString('utf8'));
    assert.equal(saved.reasons.length, SEED_COUNT + 1);
    assert.equal(saved.reasons[SEED_COUNT].text, 'A surprise');
    assert.equal(putBody.sha, undefined, 'a new file is created, not updated');
  } finally {
    ctx.restore();
  }
});

test('POST add saves the jar with the new reason at the end', async function () {
  const store = freshStore();
  const stub = makeFetch({ reasons: store.reasons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', text: 'A surprise', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    const saved = stub.savedStore();
    assert.equal(saved.reasons[saved.reasons.length - 1].text, 'A surprise');
    assert.equal(saved.reasons[saved.reasons.length - 1].addedBy, 'Charlotte');
    assert.equal(saved.reasons.length, SEED_COUNT + 1);
  } finally {
    ctx.restore();
  }
});

test('POST remove saves the jar without the reason', async function () {
  const store = freshStore();
  add(store, 'Mine to take back', 'Luke');
  const mine = store.reasons[store.reasons.length - 1];
  const stub = makeFetch({ reasons: store.reasons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'remove', id: mine.id, by: 'Luke' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    const saved = stub.savedStore();
    assert.equal(saved.reasons.length, SEED_COUNT);
    assert.equal(saved.reasons.find(function (r) { return r.id === mine.id; }), undefined);
  } finally {
    ctx.restore();
  }
});

test('POST retries after a simultaneous-save conflict instead of failing', async function () {
  const store = freshStore();
  const stub = makeFetch(
    { reasons: store.reasons },
    function (putCall) {
      if (putCall === 1) {
        return new Response(JSON.stringify({ message: 'sha mismatch' }), {
          status: 409, headers: { 'content-type': 'application/json' }
        });
      }
      return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
        status: 200, headers: { 'content-type': 'application/json' }
      });
    }
  );
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', text: 'A surprise', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    assert.equal(stub.putCalls(), 2, 'one conflict, one retry');
    assert.equal(stub.savedStore().reasons.length, SEED_COUNT + 1);
  } finally {
    ctx.restore();
  }
});

test('POST rejects an unknown action with a 400', async function () {
  const store = freshStore();
  const stub = makeFetch({ reasons: store.reasons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'dance' }) });
    assert.equal(res.status, 400);
    assert.equal(stub.putCalls(), 0, 'a rejected action never saves');
  } finally {
    ctx.restore();
  }
});

test('POST refuses a non-JSON content type', async function () {
  const store = freshStore();
  const stub = makeFetch({ reasons: store.reasons });
  const ctx = context(stub.fetchStub);
  try {
    // A plain form post from another site sends text/plain without
    // a preflight — it must not reach the store.
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', text: 'A surprise', by: 'Luke' }, 'text/plain') });
    assert.equal(res.status, 415);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
    // …and a header that merely contains the words is not JSON.
    const sneaky = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', text: 'A surprise', by: 'Luke' }, 'text/plain; application/json') });
    assert.equal(sneaky.status, 415);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
  } finally {
    ctx.restore();
  }
});

test('POST refuses a remove on a reason the partner just took out', async function () {
  const first = freshStore();
  add(first, 'Mine to take back', 'Luke');
  const mine = first.reasons[first.reasons.length - 1];
  const second = freshStore();
  // The first read shows the reason still in the jar. The PUT is
  // rejected as stale, and by the time the retry re-reads, the
  // partner has taken the same reason out — so the remove must be
  // refused, not applied over the partner's save.
  const stub = makeFetch(
    function (getCall) {
      return getCall === 1 ? { reasons: first.reasons } : { reasons: second.reasons };
    },
    function (putCall) {
      if (putCall === 1) {
        return new Response(JSON.stringify({ message: 'sha mismatch' }), {
          status: 409, headers: { 'content-type': 'application/json' }
        });
      }
      return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
        status: 200, headers: { 'content-type': 'application/json' }
      });
    }
  );
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'remove', id: mine.id, by: 'Luke' }) });
    assert.equal(res.status, 400);
    const data = await res.json();
    assert.match(data.error, /not in the jar/);
    assert.equal(stub.putCalls(), 1, 'the retry must not save over the partner’s remove');
  } finally {
    ctx.restore();
  }
});
