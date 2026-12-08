import test from 'node:test';
import assert from 'node:assert/strict';
import {
  onRequestGet,
  onRequestPost,
  defaultState,
  normalizeState,
  validateStatements,
  randomOrder,
  displayStatements,
  canWriteSet,
  applySet,
  canGuess,
  applyGuess,
  publicState,
  MAX_STATEMENT_LENGTH,
  CORRECT_GUESS_TOKENS
} from '../functions/api/two-truths.js';

// The two-truths API talks to GitHub; here fetch is stubbed so the
// handler can be exercised end to end.
function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

function makeFetch(initialStore) {
  let saved = null;
  let current = initialStore;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      if (current === null) {
        return new Response(JSON.stringify({ message: 'Not Found' }), { status: 404 });
      }
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(current)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    saved = JSON.parse(options.body);
    current = JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8'));
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  return {
    fetchStub,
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

function getRequest(user) {
  const url = user
    ? `https://example.com/api/two-truths?user=${user}`
    : 'https://example.com/api/two-truths';
  return new Request(url, { method: 'GET' });
}

function postRequest(payload) {
  return new Request('https://example.com/api/two-truths', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

const TRUTHS = ['I can whistle', 'I have a pet fish', 'I once met a parrot'];

test('validateStatements needs three different short truths', () => {
  assert.deepEqual(validateStatements(TRUTHS), { ok: true, statements: TRUTHS });
  assert.equal(validateStatements(['a', 'b']).ok, false);
  assert.equal(validateStatements(['a', 'b', '']).ok, false);
  assert.equal(validateStatements(['same', 'Same', 'other']).ok, false);
  assert.equal(validateStatements(['a', 'b', 'x'.repeat(MAX_STATEMENT_LENGTH + 1)]).ok, false);
  assert.equal(validateStatements(['  padded  ', 'b', 'c']).statements[0], 'padded');
  assert.equal(validateStatements(null).ok, false);
});

test('randomOrder is a real shuffle of 0, 1, 2', () => {
  // A fixed random function that swaps: 0.99 keeps, 0.0 swaps.
  assert.deepEqual(randomOrder(() => 0.99), [0, 1, 2]);
  assert.deepEqual(randomOrder(() => 0), [1, 2, 0]);
  for (let i = 0; i < 20; i++) {
    assert.deepEqual(randomOrder().slice().sort(), [0, 1, 2]);
  }
});

test('displayStatements shows the set in display order', () => {
  const set = { statements: TRUTHS, lie: 2, order: [2, 0, 1], at: '', guessed: null };
  assert.deepEqual(displayStatements(set), ['I once met a parrot', 'I can whistle', 'I have a pet fish']);
  assert.deepEqual(displayStatements(null), []);
});

test('a set can be written once, then waits for a guess', () => {
  const state = defaultState();
  assert.equal(canWriteSet(state, 'Luke'), true);
  const saved = applySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0.99);
  assert.equal(saved.ok, true);
  assert.deepEqual(saved.state.sets.Luke.statements, TRUTHS);
  assert.equal(saved.state.sets.Luke.lie, 1);
  assert.deepEqual(saved.state.sets.Luke.order, [0, 1, 2]);
  assert.equal(saved.state.sets.Luke.guessed, null);
  // A second set while one waits is refused.
  assert.equal(canWriteSet(saved.state, 'Luke'), false);
  assert.equal(applySet(saved.state, 'Luke', TRUTHS, 0).ok, false);
  // The other person can still write theirs.
  assert.equal(canWriteSet(saved.state, 'Charlotte'), true);
  // Unknown users cannot write.
  assert.equal(applySet(state, 'Bob', TRUTHS, 0).ok, false);
  // A bad lie index is refused.
  assert.equal(applySet(state, 'Luke', TRUTHS, 3).ok, false);
  assert.equal(applySet(state, 'Luke', TRUTHS, null).ok, false);
});

test('guessing spots the lie by display position, and scores', () => {
  const state = defaultState();
  // Order [2, 0, 1] puts the lie (index 1) at display position 2.
  const saved = applySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0);
  assert.deepEqual(saved.state.sets.Luke.order, [1, 2, 0]);
  assert.equal(canGuess(saved.state, 'Charlotte'), true);
  assert.equal(canGuess(saved.state, 'Luke'), false);
  // Display position 0 shows statement 1 — the lie. Right guess.
  const guessed = applyGuess(saved.state, 'Charlotte', 0, '2026-12-09T00:05:00.000Z');
  assert.equal(guessed.ok, true);
  assert.equal(guessed.correct, true);
  assert.equal(guessed.state.score.Charlotte, 1);
  assert.equal(guessed.state.sets.Luke.guessed.correct, true);
  assert.equal(guessed.state.guesses.length, 1);
  assert.equal(CORRECT_GUESS_TOKENS, 3);
  // No second guess on the same set, and a fresh set can be written now.
  assert.equal(canGuess(guessed.state, 'Charlotte'), false);
  assert.equal(applyGuess(guessed.state, 'Charlotte', 0).ok, false);
  assert.equal(canWriteSet(guessed.state, 'Luke'), true);
});

test('a wrong guess is recorded without scoring', () => {
  const state = defaultState();
  const saved = applySet(state, 'Charlotte', TRUTHS, 0, '2026-12-09T00:00:00.000Z', () => 0.99);
  // Order [0, 1, 2]: display position 1 is statement 1, a truth.
  const guessed = applyGuess(saved.state, 'Luke', 1, '2026-12-09T00:05:00.000Z');
  assert.equal(guessed.ok, true);
  assert.equal(guessed.correct, false);
  assert.equal(guessed.state.score.Luke, 0);
  assert.equal(guessed.state.sets.Charlotte.guessed.correct, false);
});

test('guessing with nothing to guess is refused', () => {
  assert.equal(applyGuess(defaultState(), 'Luke', 0).ok, false);
  assert.equal(applyGuess(defaultState(), 'Bob', 0).ok, false);
  assert.equal(applyGuess(defaultState(), 'Luke', 5).ok, false);
});

test('publicState hides the unguessed lie from the guesser only', () => {
  const state = defaultState();
  const saved = applySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0.99);
  const forCharlotte = publicState(saved.state, 'Charlotte');
  assert.equal(forCharlotte.sets.Luke.lie, null);
  assert.deepEqual(forCharlotte.sets.Luke.statements, TRUTHS);
  // The author still sees their own lie.
  assert.equal(publicState(saved.state, 'Luke').sets.Luke.lie, 1);
  // Once guessed, the lie is revealed to both.
  const guessed = applyGuess(saved.state, 'Charlotte', 0, '2026-12-09T00:05:00.000Z');
  assert.equal(publicState(guessed.state, 'Charlotte').sets.Luke.lie, 1);
  // With no user at all, every unguessed lie is hidden.
  const anonymous = publicState(saved.state, '');
  assert.equal(anonymous.sets.Luke.lie, null);
});

test('normalizeState drops broken sets but keeps good ones', () => {
  const raw = {
    sets: {
      Luke: { statements: TRUTHS, lie: 1, order: [0, 1, 2], at: 'x', guessed: null },
      Charlotte: { statements: ['a', 'a', 'b'], lie: 0, order: [0, 1, 2], at: 'x', guessed: null }
    },
    guesses: [{ by: 'Charlotte', about: 'Luke', pick: 0, correct: true, at: 'x' }, 'junk'],
    score: { Luke: -3, Charlotte: 2 }
  };
  const state = normalizeState(raw);
  assert.equal(state.sets.Luke.lie, 1);
  assert.equal(state.sets.Charlotte, null);
  assert.equal(state.guesses.length, 1);
  assert.equal(state.score.Luke, 0);
  assert.equal(state.score.Charlotte, 2);
  assert.deepEqual(normalizeState(null), defaultState());
  assert.deepEqual(normalizeState('junk'), defaultState());
});

test('GET returns the stored game, and a fresh game when GitHub has none', async () => {
  const seeded = {
    sets: { Luke: { statements: TRUTHS, lie: 1, order: [0, 1, 2], at: 'x', guessed: null }, Charlotte: null },
    guesses: [],
    score: { Luke: 0, Charlotte: 0 }
  };
  const { fetchStub } = makeFetch(seeded);
  const ctx = context(fetchStub);
  try {
    const res = await onRequestGet({ ...ctx, request: getRequest('Charlotte') });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.sets.Luke.lie, null);
    assert.deepEqual(data.sets.Luke.statements, TRUTHS);
    assert.equal(data.sha, 'abc123');
  } finally {
    ctx.restore();
  }

  const empty = makeFetch(null);
  const ctx2 = context(empty.fetchStub);
  try {
    const res = await onRequestGet({ ...ctx2, request: getRequest('Luke') });
    const data = await res.json();
    assert.deepEqual(data.sets, { Luke: null, Charlotte: null });
    assert.equal(data.sha, null);
  } finally {
    ctx2.restore();
  }
});

test('POST set then guess round-trips through the stubbed store', async () => {
  const { fetchStub, savedStore } = makeFetch(null);
  const ctx = context(fetchStub);
  try {
    const setRes = await onRequestPost({ ...ctx, request: postRequest({ action: 'set', user: 'Luke', statements: TRUTHS, lie: 2 }) });
    assert.equal(setRes.status, 200);
    const setData = await setRes.json();
    assert.equal(setData.ok, true);
    assert.equal(setData.sets.Luke.lie, 2);
    assert.equal(savedStore().sets.Luke.statements.length, 3);

    const order = setData.sets.Luke.order;
    const lieDisplay = order.indexOf(2);
    const guessRes = await onRequestPost({ ...ctx, request: postRequest({ action: 'guess', user: 'Charlotte', pick: lieDisplay }) });
    assert.equal(guessRes.status, 200);
    const guessData = await guessRes.json();
    assert.equal(guessData.correct, true);
    assert.equal(guessData.lieStatement, TRUTHS[2]);
    assert.equal(guessData.score.Charlotte, 1);
    assert.equal(savedStore().score.Charlotte, 1);
  } finally {
    ctx.restore();
  }
});

test('POST rejects bad actions and bad sets', async () => {
  const { fetchStub } = makeFetch(null);
  const ctx = context(fetchStub);
  try {
    const badAction = await onRequestPost({ ...ctx, request: postRequest({ action: 'dance', user: 'Luke' }) });
    assert.equal(badAction.status, 400);
    const badSet = await onRequestPost({ ...ctx, request: postRequest({ action: 'set', user: 'Luke', statements: ['only one'], lie: 0 }) });
    assert.equal(badSet.status, 400);
    const badGuess = await onRequestPost({ ...ctx, request: postRequest({ action: 'guess', user: 'Charlotte', pick: 0 }) });
    assert.equal(badGuess.status, 400);
  } finally {
    ctx.restore();
  }
});
