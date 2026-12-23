import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { canRedeem, canRemove, countActive, countRedeemed, givenLabel, redeemedLabel } from '../assets/js/love-coupons.js';
import {
  SEED_COUPONS,
  SEED_COUNT,
  MAX_TITLE,
  MAX_NOTE,
  normalizeStore,
  applyAction,
  onRequestGet,
  onRequestPost
} from '../functions/api/love-coupons.js';

function freshStore() {
  return {
    coupons: SEED_COUPONS.map(function (coupon) {
      return { ...coupon };
    }),
    sha: 'abc123'
  };
}

function add(store, title, from = 'Luke', extra = {}) {
  return applyAction(store, { action: 'add', title, from, ...extra });
}

function redeem(store, id, by = 'Charlotte') {
  return applyAction(store, { action: 'redeem', id, by });
}

function remove(store, id, by = 'Luke') {
  return applyAction(store, { action: 'remove', id, by });
}

/* ---------------- Client helpers ---------------- */

test('canRedeem lets only the other person cash a coupon in', function () {
  // A coupon from Luke is for Charlotte, and the other way round.
  assert.equal(canRedeem({ from: 'Luke', redeemedBy: '' }, 'Charlotte'), true);
  assert.equal(canRedeem({ from: 'Charlotte', redeemedBy: '' }, 'Luke'), true);
  // Your own coupons are promises you made, not ones you can spend.
  assert.equal(canRedeem({ from: 'Luke', redeemedBy: '' }, 'Luke'), false);
  assert.equal(canRedeem({ from: 'Charlotte', redeemedBy: '' }, 'Charlotte'), false);
  // A used coupon cannot be cashed in again, and a stranger cannot.
  assert.equal(canRedeem({ from: 'Luke', redeemedBy: 'Charlotte' }, 'Charlotte'), false);
  assert.equal(canRedeem({ from: 'Luke', redeemedBy: '' }, 'Sam'), false);
  assert.equal(canRedeem({ from: 'Luke', redeemedBy: '' }, 'Unknown'), false);
  assert.equal(canRedeem(null, 'Charlotte'), false);
});

test('canRemove lets only the giver take back an unused coupon', function () {
  assert.equal(canRemove({ from: 'Luke', redeemedBy: '' }, 'Luke'), true);
  assert.equal(canRemove({ from: 'Luke', redeemedBy: '' }, 'Charlotte'), false);
  // A redeemed coupon stays in the book as a memory.
  assert.equal(canRemove({ from: 'Luke', redeemedBy: 'Charlotte' }, 'Luke'), false);
  assert.equal(canRemove(null, 'Luke'), false);
});

test('countActive and countRedeemed track the book', function () {
  const store = freshStore();
  assert.equal(countActive(store.coupons), SEED_COUNT);
  assert.equal(countRedeemed(store.coupons), 0);
  redeem(store, 'seed-pick-movie', 'Charlotte');
  assert.equal(countActive(store.coupons), SEED_COUNT - 1);
  assert.equal(countRedeemed(store.coupons), 1);
  assert.equal(countActive([]), 0);
  assert.equal(countActive(null), 0);
  assert.equal(countRedeemed([]), 0);
  assert.equal(countRedeemed(null), 0);
});

test('givenLabel and redeemedLabel name the person and the Perth date', function () {
  assert.equal(givenLabel({ from: '', createdAt: '' }), '');
  assert.equal(givenLabel({ from: 'Luke', createdAt: '' }), 'From Luke');
  assert.equal(
    givenLabel({ from: 'Charlotte', createdAt: '2026-12-24T00:00:00+08:00' }),
    'From Charlotte · 24 Dec'
  );
  assert.equal(redeemedLabel({ redeemedBy: '', redeemedAt: '' }), '');
  assert.equal(redeemedLabel({ redeemedBy: 'Luke', redeemedAt: '' }), 'Redeemed by Luke');
  assert.equal(
    redeemedLabel({ redeemedBy: 'Charlotte', redeemedAt: '2026-12-24T10:00:00+08:00' }),
    'Redeemed by Charlotte · 24 Dec'
  );
  assert.equal(givenLabel(null), '');
  assert.equal(redeemedLabel(null), '');
});

/* ---------------- The seed coupons ---------------- */

test('the book starts with 6 unique, short coupons, three from each of them', function () {
  assert.equal(SEED_COUPONS.length, 6);
  assert.equal(SEED_COUNT, 6);
  const ids = SEED_COUPONS.map(function (c) { return c.id; });
  assert.equal(new Set(ids).size, 6);
  assert.equal(SEED_COUPONS.filter(function (c) { return c.from === 'Luke'; }).length, 3);
  assert.equal(SEED_COUPONS.filter(function (c) { return c.from === 'Charlotte'; }).length, 3);
  SEED_COUPONS.forEach(function (coupon) {
    assert.ok(coupon.title && coupon.title.length <= MAX_TITLE, 'title fits a coupon card: ' + coupon.title);
    assert.ok(coupon.note.length <= MAX_NOTE, 'note fits a coupon card: ' + coupon.title);
    assert.ok(coupon.emoji, 'every coupon has an emoji: ' + coupon.title);
    assert.equal(coupon.redeemedBy, '');
  });
});

/* ---------------- The store ---------------- */

test('normalizeStore accepts the real committed data/love-coupons.json', function () {
  const raw = readFileSync(new URL('../data/love-coupons.json', import.meta.url), 'utf8');
  const store = normalizeStore(JSON.parse(raw));
  // The book changes with use — coupons are added, redeemed and
  // taken back — so pin nothing about its contents here, or the
  // first real use would turn this test red. The point of this test
  // is that a bad commit cannot take the book down: normalizeStore
  // already rejects a damaged entry, a duplicate id and an unknown
  // person, so a file that reads clean here is a file the page can
  // show.
  assert.ok(Array.isArray(store.coupons));
  store.coupons.forEach(function (coupon) {
    assert.ok(coupon.id);
    assert.ok(coupon.title);
    assert.ok(coupon.from === 'Luke' || coupon.from === 'Charlotte');
    assert.ok(coupon.redeemedBy === '' || coupon.redeemedBy === 'Luke' || coupon.redeemedBy === 'Charlotte');
  });
});

test('normalizeStore accepts an empty book', function () {
  // An empty book is legitimate — every coupon taken back or
  // cashed in and cleared — so it must not be re-seeded.
  const store = normalizeStore({ coupons: [] });
  assert.deepEqual(store.coupons, []);
});

test('normalizeStore accepts a half-used book and rejects a damaged one', function () {
  const store = normalizeStore(freshStore());
  assert.equal(store.coupons.length, SEED_COUNT);
  // A redeemed coupon stays redeemed through the round-trip — an
  // empty redeemedBy must not become "Unknown", or every coupon
  // would read as used.
  const used = freshStore();
  redeem(used, 'seed-pick-movie', 'Charlotte');
  const roundTripped = normalizeStore(JSON.parse(JSON.stringify(used)));
  assert.equal(roundTripped.coupons.find(function (c) { return c.id === 'seed-pick-movie'; }).redeemedBy, 'Charlotte');
  assert.equal(roundTripped.coupons.find(function (c) { return c.id === 'seed-long-hug'; }).redeemedBy, '');

  const emptyTitle = freshStore();
  emptyTitle.coupons[0] = { ...emptyTitle.coupons[0], title: '   ' };
  assert.throws(function () { normalizeStore(emptyTitle); }, /could not be read/);

  const unknownPerson = freshStore();
  unknownPerson.coupons[0] = { ...unknownPerson.coupons[0], from: 'Sam' };
  assert.throws(function () { normalizeStore(unknownPerson); }, /could not be read/);

  const unknownRedeemer = freshStore();
  unknownRedeemer.coupons[0] = { ...unknownRedeemer.coupons[0], redeemedBy: 'Sam' };
  assert.throws(function () { normalizeStore(unknownRedeemer); }, /could not be read/);

  const objectTitle = freshStore();
  objectTitle.coupons[0] = { ...objectTitle.coupons[0], title: { text: 'Hi' } };
  assert.throws(function () { normalizeStore(objectTitle); }, /could not be read/);

  const longNote = freshStore();
  longNote.coupons[0] = { ...longNote.coupons[0], note: 'y'.repeat(201) };
  assert.throws(function () { normalizeStore(longNote); }, /could not be read/);

  const longEmoji = freshStore();
  longEmoji.coupons[0] = { ...longEmoji.coupons[0], emoji: '👨‍👩‍👧‍👦👨‍👩‍👧‍👦' };
  assert.throws(function () { normalizeStore(longEmoji); }, /could not be read/);

  const duplicate = freshStore();
  duplicate.coupons[1] = { ...duplicate.coupons[0] };
  assert.throws(function () { normalizeStore(duplicate); }, /twice/);
});

/* ---------------- Actions ---------------- */

test('add puts the new coupon first, with the giver and the time', function () {
  const store = freshStore();
  const outcome = add(store, 'Pick the film', 'Charlotte', { note: 'Anything but horror', emoji: '🎬' });
  assert.equal(store.coupons.length, SEED_COUNT + 1);
  const coupon = store.coupons[0];
  assert.equal(coupon.title, 'Pick the film');
  assert.equal(coupon.note, 'Anything but horror');
  assert.equal(coupon.emoji, '🎬');
  assert.equal(coupon.from, 'Charlotte');
  assert.ok(coupon.id.startsWith('c-'));
  assert.ok(coupon.createdAt);
  assert.equal(coupon.redeemedBy, '');
  assert.equal(outcome.changed, true);
});

test('add defaults the picture to a ticket when none is given', function () {
  const store = freshStore();
  add(store, 'A surprise', 'Luke');
  assert.equal(store.coupons[0].emoji, '🎟️');
});

test('add rejects bad input', function () {
  const store = freshStore();
  assert.throws(function () { add(store, '', 'Luke'); }, /needs a title/);
  assert.throws(function () { add(store, '   ', 'Luke'); }, /needs a title/);
  assert.throws(function () { add(store, 'A surprise', 'Sam'); }, /known person/);
  // A non-string title must not be coerced into "[object Object]".
  assert.throws(function () { add(store, { text: 'A surprise' }, 'Luke'); }, /needs a title/);
  assert.throws(function () { add(store, 'A surprise', 'Luke', { note: { text: 'hi' } }); }, /not text/);
  assert.throws(function () { add(store, 'A surprise', 'Luke', { emoji: { text: 'hi' } }); }, /not text/);
  // Over-length values are rejected, not truncated.
  assert.throws(function () { add(store, 'x'.repeat(81), 'Luke'); }, /too long/);
  assert.throws(function () { add(store, 'A surprise', 'Luke', { note: 'y'.repeat(201) }); }, /too long/);
  assert.throws(function () { add(store, 'A surprise', 'Luke', { emoji: '👨‍👩‍👧‍👦👨‍👩‍👧‍👦' }); }, /too long/);
  assert.equal(store.coupons.length, SEED_COUNT);
});

test('redeem marks a coupon with the redeemer and the time', function () {
  const store = freshStore();
  const outcome = redeem(store, 'seed-pick-movie', 'Charlotte');
  const coupon = store.coupons.find(function (c) { return c.id === 'seed-pick-movie'; });
  assert.equal(coupon.redeemedBy, 'Charlotte');
  assert.ok(coupon.redeemedAt);
  assert.equal(outcome.changed, true);
});

test('redeem rejects bad input', function () {
  const store = freshStore();
  assert.throws(function () { redeem(store, 'seed-pick-movie', 'Sam'); }, /known person/);
  assert.throws(function () { redeem(store, 'not-a-coupon', 'Charlotte'); }, /not in the book/);
  assert.throws(function () { redeem(store, null, 'Charlotte'); }, /not in the book/);
  // You cannot redeem your own coupon.
  assert.throws(function () { redeem(store, 'seed-pick-movie', 'Luke'); }, /your own coupon/);
  redeem(store, 'seed-pick-movie', 'Charlotte');
  assert.throws(function () { redeem(store, 'seed-pick-movie', 'Charlotte'); }, /already redeemed/);
});

test('remove deletes only the giver\u2019s unused coupon', function () {
  const store = freshStore();
  assert.throws(function () { remove(store, 'seed-pick-movie', 'Charlotte'); }, /Only the person who gave it/);
  assert.throws(function () { remove(store, 'not-a-coupon', 'Luke'); }, /not in the book/);
  redeem(store, 'seed-car-song', 'Luke');
  assert.throws(function () { remove(store, 'seed-car-song', 'Charlotte'); }, /stays in the book/);
  const outcome = remove(store, 'seed-pick-movie', 'Luke');
  assert.equal(store.coupons.length, SEED_COUNT - 1);
  assert.equal(store.coupons.find(function (c) { return c.id === 'seed-pick-movie'; }), undefined);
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
      // can change the book between reads.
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
  return new Request('https://example.com/api/love-coupons', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body: JSON.stringify(payload)
  });
}

test('GET returns the coupons and the counts', async function () {
  const store = freshStore();
  redeem(store, 'seed-pick-movie', 'Charlotte');
  const stub = makeFetch({ coupons: store.coupons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.coupons.length, SEED_COUNT);
    assert.equal(data.coupons.find(function (c) { return c.id === 'seed-pick-movie'; }).redeemedBy, 'Charlotte');
    assert.equal(data.activeCount, SEED_COUNT - 1);
    assert.equal(data.redeemedCount, 1);
  } finally {
    ctx.restore();
  }
});

test('GET returns the seed coupons when the store file is missing', async function () {
  // A deleted store file must not leave the book empty — the seeds
  // are the starting book.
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
    assert.equal(data.coupons.length, SEED_COUNT);
    assert.equal(data.activeCount, SEED_COUNT);
    assert.equal(data.redeemedCount, 0);
    assert.deepEqual(data.coupons.map(function (c) { return c.id; }), SEED_COUPONS.map(function (c) { return c.id; }));

    // And an add on the missing file saves the seeded book, plus one.
    const addRes = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', title: 'A surprise', from: 'Luke' }) });
    assert.equal(addRes.status, 200);
    const saved = JSON.parse(Buffer.from(putBody.content, 'base64').toString('utf8'));
    assert.equal(saved.coupons.length, SEED_COUNT + 1);
    assert.equal(saved.coupons[0].title, 'A surprise');
    assert.equal(putBody.sha, undefined, 'a new file is created, not updated');
  } finally {
    ctx.restore();
  }
});

test('POST add saves the book with the new coupon first', async function () {
  const store = freshStore();
  const stub = makeFetch({ coupons: store.coupons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'add', title: 'A surprise', note: 'For you', emoji: '💝', from: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    const saved = stub.savedStore();
    assert.equal(saved.coupons[0].title, 'A surprise');
    assert.equal(saved.coupons[0].from, 'Charlotte');
    assert.equal(saved.coupons.length, SEED_COUNT + 1);
  } finally {
    ctx.restore();
  }
});

test('POST redeem saves the book', async function () {
  const store = freshStore();
  const stub = makeFetch({ coupons: store.coupons });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'redeem', id: 'seed-long-hug', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    const saved = stub.savedStore();
    assert.equal(saved.coupons.find(function (c) { return c.id === 'seed-long-hug'; }).redeemedBy, 'Charlotte');
  } finally {
    ctx.restore();
  }
});

test('POST retries after a simultaneous-save conflict instead of failing', async function () {
  const store = freshStore();
  const stub = makeFetch(
    { coupons: store.coupons },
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'redeem', id: 'seed-pick-movie', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    assert.equal(stub.putCalls(), 2, 'one conflict, one retry');
    assert.equal(stub.savedStore().coupons.find(function (c) { return c.id === 'seed-pick-movie'; }).redeemedBy, 'Charlotte');
  } finally {
    ctx.restore();
  }
});

test('POST rejects an unknown action with a 400', async function () {
  const store = freshStore();
  const stub = makeFetch({ coupons: store.coupons });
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
  const stub = makeFetch({ coupons: store.coupons });
  const ctx = context(stub.fetchStub);
  try {
    // A plain form post from another site sends text/plain without
    // a preflight — it must not reach the store.
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'redeem', id: 'seed-pick-movie', by: 'Charlotte' }, 'text/plain') });
    assert.equal(res.status, 415);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
  } finally {
    ctx.restore();
  }
});

test('POST refuses a redeem on a coupon the partner just redeemed', async function () {
  const first = freshStore();
  const second = freshStore();
  redeem(second, 'seed-pick-movie', 'Charlotte');
  // The first read shows the coupon unredeemed. The PUT is rejected
  // as stale, and by the time the retry re-reads, the partner has
  // redeemed the same coupon — so the redeem must be refused, not
  // applied over the partner's redeem.
  const stub = makeFetch(
    function (getCall) {
      return getCall === 1 ? { coupons: first.coupons } : { coupons: second.coupons };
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'redeem', id: 'seed-pick-movie', by: 'Charlotte' }) });
    assert.equal(res.status, 400);
    const data = await res.json();
    assert.match(data.error, /already redeemed/);
    assert.equal(stub.putCalls(), 1, 'the retry must not save over the partner\u2019s redeem');
  } finally {
    ctx.restore();
  }
});
