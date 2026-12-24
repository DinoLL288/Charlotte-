import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { lineLabel, canUntick, countDone } from '../assets/js/date-bingo.js';
import {
  SQUARE_POOL,
  FREE_INDEX,
  CARD_SIZE,
  LINE_TOKENS,
  LINES,
  buildCard,
  completedLines,
  normalizeStore,
  applyAction,
  onRequestGet,
  onRequestPost
} from '../functions/api/date-bingo.js';

// A small deterministic random source, so a dealt card is the same
// every run.
function seededRandom(seed) {
  let s = seed;
  return function () {
    s = (s * 1103515245 + 12345) % 2147483648;
    return s / 2147483648;
  };
}

function freshStore(seed = 7) {
  return { card: buildCard(seededRandom(seed)), claimed: [], cardsPlayed: 1, sha: 'abc123' };
}

function tick(store, index, by = 'Luke') {
  return applyAction(store, { action: 'tick', index, by, cardsPlayed: store.cardsPlayed });
}

function untick(store, index, by) {
  return applyAction(store, { action: 'untick', index, by, cardsPlayed: store.cardsPlayed });
}

function newCard(store, by) {
  return applyAction(store, { action: 'new-card', by, cardsPlayed: store.cardsPlayed });
}

/* ---------------- Client helpers ---------------- */

test('lineLabel names every line in words', function () {
  assert.equal(lineLabel('row-0'), 'Row 1');
  assert.equal(lineLabel('row-4'), 'Row 5');
  assert.equal(lineLabel('col-0'), 'Column 1');
  assert.equal(lineLabel('col-4'), 'Column 5');
  assert.equal(lineLabel('diag-0'), 'Diagonal ↘');
  assert.equal(lineLabel('diag-1'), 'Diagonal ↙');
  assert.equal(lineLabel('nope'), '');
  assert.equal(lineLabel(null), '');
  assert.equal(LINES.length, 12, '5 rows + 5 columns + 2 diagonals');
});

test('canUntick lets only the ticker untick, never the free square', function () {
  assert.equal(canUntick({ doneBy: 'Luke' }, 'Luke'), true);
  assert.equal(canUntick({ doneBy: 'Luke' }, 'Charlotte'), false);
  assert.equal(canUntick({ doneBy: '' }, 'Luke'), false);
  assert.equal(canUntick({ doneBy: 'Free', free: true }, 'Luke'), false);
  assert.equal(canUntick(null, 'Luke'), false);
});

test('countDone counts ticked squares, free square included', function () {
  const store = freshStore();
  assert.equal(countDone(store.card), 1, 'only the free square starts ticked');
  tick(store, 0, 'Luke');
  tick(store, 1, 'Charlotte');
  assert.equal(countDone(store.card), 3);
  assert.equal(countDone([]), 0);
  assert.equal(countDone(null), 0);
});

/* ---------------- The card ---------------- */

test('the pool has 40 unique, short labels', function () {
  assert.equal(SQUARE_POOL.length, 40);
  const labels = SQUARE_POOL.map(function (s) { return s.text; });
  assert.equal(new Set(labels).size, 40);
  SQUARE_POOL.forEach(function (square) {
    assert.ok(square.text && square.text.length <= 22, 'label fits a bingo cell: ' + square.text);
    assert.ok(square.emoji, 'every square has an emoji: ' + square.text);
  });
});

test('buildCard deals 25 squares with the free square in the middle', function () {
  const card = buildCard(seededRandom(7));
  assert.equal(card.length, CARD_SIZE);
  assert.equal(card[FREE_INDEX].text, 'A big hug');
  assert.equal(card[FREE_INDEX].free, true);
  assert.equal(card[FREE_INDEX].doneBy, 'Free');
  const labels = card.filter(function (s) { return !s.free; }).map(function (s) { return s.text; });
  assert.equal(labels.length, 24);
  assert.equal(new Set(labels).size, 24, 'no square twice on one card');
  labels.forEach(function (label) {
    assert.ok(SQUARE_POOL.some(function (s) { return s.text === label; }), label + ' is not in the pool');
  });
  // Same seed, same card — and a different seed deals a different one.
  assert.deepEqual(buildCard(seededRandom(7)), card);
  assert.notDeepEqual(
    buildCard(seededRandom(8)).map(function (s) { return s.text; }),
    card.map(function (s) { return s.text; })
  );
});

test('completedLines finds rows, columns and diagonals — and only those', function () {
  // Nothing ticked yet except the free square: no line is complete.
  assert.deepEqual(completedLines(freshStore().card), []);
  // Row 0: tick 0–4.
  let store = freshStore();
  [0, 1, 2, 3, 4].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), ['row-0']);
  // Row 2 runs through the free middle square, so four ticks finish it.
  store = freshStore();
  [10, 11, 13, 14].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), ['row-2']);
  // Column 4: tick 4, 9, 14, 19, 24.
  store = freshStore();
  [4, 9, 14, 19, 24].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), ['col-4']);
  // Diagonal top-left to bottom-right, through the free square.
  store = freshStore();
  [0, 6, 18, 24].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), ['diag-0']);
  // Diagonal top-right to bottom-left, through the free square.
  store = freshStore();
  [4, 8, 16, 20].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), ['diag-1']);
  // Four in a row is not a line.
  store = freshStore();
  [0, 1, 2, 3].forEach(function (i) { tick(store, i); });
  assert.deepEqual(completedLines(store.card), []);
  // A short or missing card has no lines.
  assert.deepEqual(completedLines([]), []);
  assert.deepEqual(completedLines(null), []);
});

/* ---------------- The store ---------------- */

test('normalizeStore accepts the real committed data/date-bingo.json', function () {
  // The committed file changes the moment a card is dealt, so pin
  // nothing about its contents — only that it reads cleanly. The
  // empty shape is checked against an inline fixture below.
  const raw = readFileSync(new URL('../data/date-bingo.json', import.meta.url), 'utf8');
  const store = normalizeStore(JSON.parse(raw));
  assert.ok(Array.isArray(store.card));
  assert.ok(Array.isArray(store.claimed));
  assert.ok(Number.isInteger(store.cardsPlayed));
});

test('normalizeStore accepts an empty store', function () {
  const store = normalizeStore({ card: [], claimed: [], cardsPlayed: 0 });
  assert.deepEqual(store.card, []);
  assert.deepEqual(store.claimed, []);
  assert.equal(store.cardsPlayed, 0);
});

test('normalizeStore accepts a dealt card and rejects a damaged one', function () {
  const store = normalizeStore(freshStore());
  assert.equal(store.card.length, CARD_SIZE);
  assert.deepEqual(store.claimed, []);
  // Unticked squares stay unticked through the round-trip — an
  // empty doneBy must not become "Unknown", or every square would
  // read as ticked.
  const ticked = freshStore();
  tick(ticked, 0, 'Luke');
  const roundTripped = normalizeStore(JSON.parse(JSON.stringify(ticked)));
  assert.equal(roundTripped.card[0].doneBy, 'Luke');
  assert.equal(roundTripped.card[1].doneBy, '');
  assert.equal(roundTripped.card[FREE_INDEX].doneBy, 'Free');

  const badSquare = freshStore();
  badSquare.card[0] = { text: '', emoji: '🍳', doneBy: '', doneAt: '' };
  assert.throws(function () { normalizeStore(badSquare); }, /could not be read/);

  const wrongSize = freshStore();
  wrongSize.card = wrongSize.card.slice(0, 10);
  assert.throws(function () { normalizeStore(wrongSize); }, /not 25/);

  const noFree = freshStore();
  noFree.card[FREE_INDEX] = { text: 'A big hug', emoji: '🤗', doneBy: '', doneAt: '' };
  assert.throws(function () { normalizeStore(noFree); }, /free square/);

  const duplicate = freshStore();
  duplicate.card[1] = { ...duplicate.card[0] };
  assert.throws(function () { normalizeStore(duplicate); }, /two squares/);

  const badClaim = freshStore();
  badClaim.claimed = ['row-9'];
  assert.throws(function () { normalizeStore(badClaim); }, /not a real line/);

  const doubleClaim = freshStore();
  doubleClaim.claimed = ['row-0', 'row-0'];
  assert.throws(function () { normalizeStore(doubleClaim); }, /twice/);
});

/* ---------------- Actions ---------------- */

test('tick marks a square and claims a finished line once, for 5 tokens', function () {
  const store = freshStore();
  const first = tick(store, 0, 'Luke');
  assert.equal(store.card[0].doneBy, 'Luke');
  assert.ok(store.card[0].doneAt);
  assert.deepEqual(first.result.newLines, []);
  assert.equal(first.changed, true);

  // Finish row 0: the tick that completes it claims the line.
  [1, 2, 3].forEach(function (i) { tick(store, i); });
  const finishing = tick(store, 4, 'Charlotte');
  assert.deepEqual(finishing.result.newLines, ['row-0']);
  assert.deepEqual(store.claimed, ['row-0']);
  assert.equal(LINE_TOKENS, 5);

  // Ticking elsewhere cannot claim the same line again.
  const later = tick(store, 5, 'Luke');
  assert.deepEqual(later.result.newLines, []);
  assert.deepEqual(store.claimed, ['row-0']);
});

test('tick rejects bad input', function () {
  const empty = { card: [], claimed: [], cardsPlayed: 0 };
  assert.throws(function () { tick(empty, 0); }, /Deal a card first/);
  const store = freshStore();
  assert.throws(function () { tick(store, 0, 'Sam'); }, /known person/);
  assert.throws(function () { tick(store, 25); }, /not on the card/);
  assert.throws(function () { tick(store, -1); }, /not on the card/);
  tick(store, 0, 'Luke');
  assert.throws(function () { tick(store, 0, 'Charlotte'); }, /already ticked/);
  assert.throws(function () { tick(store, FREE_INDEX, 'Luke'); }, /already ticked/);
});

test('untick lets only the ticker undo, and the free square stays ticked', function () {
  const store = freshStore();
  tick(store, 0, 'Luke');
  assert.throws(function () { untick(store, 0, 'Charlotte'); }, /Only the person who ticked it/);
  assert.throws(function () { untick(store, FREE_INDEX, 'Luke'); }, /free square stays ticked/);
  assert.throws(function () { untick(store, 1, 'Luke'); }, /not ticked/);
  const undone = untick(store, 0, 'Luke');
  assert.equal(store.card[0].doneBy, '');
  assert.equal(store.card[0].doneAt, '');
  assert.deepEqual(undone.result.newLines, []);
});

test('unticking a square in a claimed line does not unclaim the line', function () {
  const store = freshStore();
  [0, 1, 2, 3, 4].forEach(function (i) { tick(store, i); });
  assert.deepEqual(store.claimed, ['row-0']);
  untick(store, 0, 'Luke');
  assert.deepEqual(store.claimed, ['row-0'], 'tokens already paid stay paid');
  assert.deepEqual(completedLines(store.card), []);
});

test('a write from a stale page is refused — the card changed', function () {
  const store = freshStore();
  // The partner dealt a fresh card while this page was open: the
  // page still shows the old card, so its cardsPlayed is behind.
  const stale = { action: 'tick', index: 0, by: 'Luke', cardsPlayed: store.cardsPlayed - 1 };
  assert.throws(function () { applyAction(store, stale); }, /card changed/);
  assert.throws(function () { applyAction(store, { action: 'untick', index: 0, by: 'Luke', cardsPlayed: 99 }); }, /card changed/);
  assert.throws(function () { applyAction(store, { action: 'new-card', by: 'Luke', cardsPlayed: 99 }); }, /card changed/);
  // No cardsPlayed at all is a mismatch too — an old client that
  // does not send one must not write over a newer card.
  assert.throws(function () { applyAction(store, { action: 'tick', index: 0, by: 'Luke' }); }, /card changed/);
  // Nothing changed on the refused writes.
  assert.equal(store.card[0].doneBy, '');
  assert.equal(store.cardsPlayed, 1);
});

test('new-card deals a fresh card, clears claims and counts the card', function () {
  const store = freshStore();
  [0, 1, 2, 3, 4].forEach(function (i) { tick(store, i); });
  assert.deepEqual(store.claimed, ['row-0']);
  const dealt = newCard(store, 'Charlotte');
  assert.equal(store.card.length, CARD_SIZE);
  assert.equal(countDone(store.card), 1, 'only the free square is ticked');
  assert.deepEqual(store.claimed, []);
  assert.equal(store.cardsPlayed, 2);
  assert.deepEqual(dealt.result.newLines, []);
  assert.throws(function () { applyAction(store, { action: 'new-card', by: 'Sam', cardsPlayed: store.cardsPlayed }); }, /known person/);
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
      // can change the card between reads.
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
  return new Request('https://example.com/api/date-bingo', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body: JSON.stringify(payload)
  });
}

test('GET returns the card, claims and cards played', async function () {
  const store = freshStore();
  tick(store, 0, 'Luke');
  const stub = makeFetch({ card: store.card, claimed: store.claimed, cardsPlayed: 1 });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.card.length, CARD_SIZE);
    assert.equal(data.card[0].doneBy, 'Luke');
    assert.equal(data.cardsPlayed, 1);
  } finally {
    ctx.restore();
  }
});

test('POST tick saves the card and reports the finished line', async function () {
  const store = freshStore();
  [0, 1, 2, 3].forEach(function (i) { tick(store, i); });
  const stub = makeFetch({ card: store.card, claimed: store.claimed, cardsPlayed: 1 });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', index: 4, by: 'Charlotte', cardsPlayed: 1 }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.deepEqual(data.newLines, ['row-0']);
    const saved = stub.savedStore();
    assert.equal(saved.card[4].doneBy, 'Charlotte');
    assert.deepEqual(saved.claimed, ['row-0']);
    assert.equal(saved.cardsPlayed, 1);
  } finally {
    ctx.restore();
  }
});

test('POST retries after a simultaneous-save conflict instead of failing', async function () {
  const store = freshStore();
  const stub = makeFetch(
    { card: store.card, claimed: store.claimed, cardsPlayed: 1 },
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', index: 0, by: 'Luke', cardsPlayed: 1 }) });
    assert.equal(res.status, 200);
    assert.equal(stub.putCalls(), 2, 'one conflict, one retry');
    assert.equal(stub.savedStore().card[0].doneBy, 'Luke');
  } finally {
    ctx.restore();
  }
});

test('POST rejects an unknown action with a 400', async function () {
  const store = freshStore();
  const stub = makeFetch({ card: store.card, claimed: store.claimed, cardsPlayed: 1 });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'dance' }) });
    assert.equal(res.status, 400);
    assert.equal(stub.putCalls(), 0, 'a rejected action never saves');
  } finally {
    ctx.restore();
  }
});

test('POST tick with a stale cardsPlayed returns 409 and saves nothing', async function () {
  const store = freshStore();
  const stub = makeFetch({ card: store.card, claimed: store.claimed, cardsPlayed: 1 });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', index: 0, by: 'Luke', cardsPlayed: 0 }) });
    assert.equal(res.status, 409);
    const data = await res.json();
    assert.match(data.error, /card changed/);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
  } finally {
    ctx.restore();
  }
});

test('POST refuses a non-JSON content type', async function () {
  const store = freshStore();
  const stub = makeFetch({ card: store.card, claimed: store.claimed, cardsPlayed: 1 });
  const ctx = context(stub.fetchStub);
  try {
    // A plain form post from another site sends text/plain without
    // a preflight — it must not reach the store.
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', index: 0, by: 'Luke', cardsPlayed: 1 }, 'text/plain') });
    assert.equal(res.status, 415);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
  } finally {
    ctx.restore();
  }
});

test('POST returns 409 when the card changes between a conflict and the retry', async function () {
  const firstCard = freshStore();
  const secondCard = freshStore(8);
  // The first read shows card 1. The PUT is rejected as stale, and
  // by the time the retry re-reads, the partner has dealt card 2 —
  // so the tick must be refused, not re-applied to the new card.
  const stub = makeFetch(
    function (getCall) {
      return getCall === 1
        ? { card: firstCard.card, claimed: [], cardsPlayed: 1 }
        : { card: secondCard.card, claimed: [], cardsPlayed: 2 };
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', index: 0, by: 'Luke', cardsPlayed: 1 }) });
    assert.equal(res.status, 409);
    const data = await res.json();
    assert.match(data.error, /card changed/);
    assert.equal(stub.putCalls(), 1, 'the retry must not save over the new card');
  } finally {
    ctx.restore();
  }
});
