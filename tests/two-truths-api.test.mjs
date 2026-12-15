import test from 'node:test';
import assert from 'node:assert/strict';
import {
  QuestionNightRoom,
  twoTruthsDefaultState,
  twoTruthsNormalizeState,
  twoTruthsValidateStatements,
  twoTruthsRandomOrder,
  twoTruthsDisplayStatements,
  twoTruthsCanWriteSet,
  twoTruthsApplySet,
  twoTruthsCanGuess,
  twoTruthsApplyGuess,
  twoTruthsPublicState,
  TWO_TRUTHS_MAX_STATEMENT_LENGTH,
  TWO_TRUTHS_CORRECT_GUESS_TOKENS
} from '../question-room-worker/index.js';

// The game logic lives in the question-room Durable Object now (the
// old GitHub-backed endpoint is gone). The room is exercised through
// its fetch handler with a fake storage, the same way the Four in a
// Row live tests do it.

function makeContext(storage, sockets = []) {
  let gate = Promise.resolve();
  return {
    storage: { get: async key => storage.get(key), put: async (key, value) => storage.set(key, value), delete: async key => storage.delete(key) },
    getWebSockets: () => sockets,
    blockConcurrencyWhile(callback) {
      const previous = gate;
      let release;
      gate = new Promise(resolve => { release = resolve; });
      return previous.then(callback).finally(release);
    }
  };
}

const origin = 'https://room.internal';

function fakeSocket(user, sessionDate) {
  const sent = [];
  return {
    socket: { deserializeAttachment: () => ({ user, sessionDate }), send: (msg) => sent.push(msg) },
    sent
  };
}

async function post(room, body) {
  const response = await room.fetch(new Request(`${origin}/api/question-room`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body)
  }));
  return { status: response.status, json: await response.json() };
}

async function getView(room, view, user) {
  const query = user ? `?view=${view}&user=${encodeURIComponent(user)}` : `?view=${view}`;
  const response = await room.fetch(new Request(`${origin}/api/question-room${query}`, { method: 'GET' }));
  return { status: response.status, json: await response.json() };
}

async function set(room, user, statements, lie) {
  return post(room, { action: 'two-truths-set', user, statements, lie });
}

async function guess(room, user, pick) {
  return post(room, { action: 'two-truths-guess', user, pick });
}

const TRUTHS = ['I can whistle', 'I have a pet fish', 'I once met a parrot'];

test('validateStatements needs three different short truths', () => {
  assert.deepEqual(twoTruthsValidateStatements(TRUTHS), { ok: true, statements: TRUTHS });
  assert.equal(twoTruthsValidateStatements(['a', 'b']).ok, false);
  assert.equal(twoTruthsValidateStatements(['a', 'b', '']).ok, false);
  assert.equal(twoTruthsValidateStatements(['same', 'Same', 'other']).ok, false);
  assert.equal(twoTruthsValidateStatements(['a', 'b', 'x'.repeat(TWO_TRUTHS_MAX_STATEMENT_LENGTH + 1)]).ok, false);
  assert.equal(twoTruthsValidateStatements(['  padded  ', 'b', 'c']).statements[0], 'padded');
  assert.equal(twoTruthsValidateStatements(null).ok, false);
});

test('randomOrder is a real shuffle of 0, 1, 2', () => {
  // A fixed random function that swaps: 0.99 keeps, 0.0 swaps.
  assert.deepEqual(twoTruthsRandomOrder(() => 0.99), [0, 1, 2]);
  assert.deepEqual(twoTruthsRandomOrder(() => 0), [1, 2, 0]);
  for (let i = 0; i < 20; i++) {
    assert.deepEqual(twoTruthsRandomOrder().slice().sort(), [0, 1, 2]);
  }
});

test('displayStatements shows the set in display order', () => {
  const set = { statements: TRUTHS, lie: 2, order: [2, 0, 1], at: '', guessed: null };
  assert.deepEqual(twoTruthsDisplayStatements(set), ['I once met a parrot', 'I can whistle', 'I have a pet fish']);
  assert.deepEqual(twoTruthsDisplayStatements(null), []);
});

test('a set can be written once, then waits for a guess', () => {
  const state = twoTruthsDefaultState();
  assert.equal(twoTruthsCanWriteSet(state, 'Luke'), true);
  const saved = twoTruthsApplySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0.99);
  assert.equal(saved.ok, true);
  assert.deepEqual(saved.state.sets.Luke.statements, TRUTHS);
  assert.equal(saved.state.sets.Luke.lie, 1);
  assert.deepEqual(saved.state.sets.Luke.order, [0, 1, 2]);
  assert.equal(saved.state.sets.Luke.guessed, null);
  // A second set while one waits is refused.
  assert.equal(twoTruthsCanWriteSet(saved.state, 'Luke'), false);
  assert.equal(twoTruthsApplySet(saved.state, 'Luke', TRUTHS, 0).ok, false);
  // The other person can still write theirs.
  assert.equal(twoTruthsCanWriteSet(saved.state, 'Charlotte'), true);
  // Unknown users cannot write.
  assert.equal(twoTruthsApplySet(state, 'Bob', TRUTHS, 0).ok, false);
  // A bad lie index is refused.
  assert.equal(twoTruthsApplySet(state, 'Luke', TRUTHS, 3).ok, false);
  assert.equal(twoTruthsApplySet(state, 'Luke', TRUTHS, null).ok, false);
});

test('guessing spots the lie by display position, and scores', () => {
  const state = twoTruthsDefaultState();
  // Order [2, 0, 1] puts the lie (index 1) at display position 2.
  const saved = twoTruthsApplySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0);
  assert.deepEqual(saved.state.sets.Luke.order, [1, 2, 0]);
  assert.equal(twoTruthsCanGuess(saved.state, 'Charlotte'), true);
  assert.equal(twoTruthsCanGuess(saved.state, 'Luke'), false);
  // Display position 0 shows statement 1 — the lie. Right guess.
  const guessed = twoTruthsApplyGuess(saved.state, 'Charlotte', 0, '2026-12-09T00:05:00.000Z');
  assert.equal(guessed.ok, true);
  assert.equal(guessed.correct, true);
  assert.equal(guessed.state.score.Charlotte, 1);
  assert.equal(guessed.state.sets.Luke.guessed.correct, true);
  assert.equal(guessed.state.guesses.length, 1);
  assert.equal(TWO_TRUTHS_CORRECT_GUESS_TOKENS, 3);
  // No second guess on the same set, and a fresh set can be written now.
  assert.equal(twoTruthsCanGuess(guessed.state, 'Charlotte'), false);
  assert.equal(twoTruthsApplyGuess(guessed.state, 'Charlotte', 0).ok, false);
  assert.equal(twoTruthsCanWriteSet(guessed.state, 'Luke'), true);
});

test('a wrong guess is recorded without scoring', () => {
  const state = twoTruthsDefaultState();
  const saved = twoTruthsApplySet(state, 'Charlotte', TRUTHS, 0, '2026-12-09T00:00:00.000Z', () => 0.99);
  // Order [0, 1, 2]: display position 1 is statement 1, a truth.
  const guessed = twoTruthsApplyGuess(saved.state, 'Luke', 1, '2026-12-09T00:05:00.000Z');
  assert.equal(guessed.ok, true);
  assert.equal(guessed.correct, false);
  assert.equal(guessed.state.score.Luke, 0);
  assert.equal(guessed.state.sets.Charlotte.guessed.correct, false);
});

test('guessing with nothing to guess is refused', () => {
  assert.equal(twoTruthsApplyGuess(twoTruthsDefaultState(), 'Luke', 0).ok, false);
  assert.equal(twoTruthsApplyGuess(twoTruthsDefaultState(), 'Bob', 0).ok, false);
  assert.equal(twoTruthsApplyGuess(twoTruthsDefaultState(), 'Luke', 5).ok, false);
});

test('publicState hides the unguessed lie from the guesser only', () => {
  const state = twoTruthsDefaultState();
  const saved = twoTruthsApplySet(state, 'Luke', TRUTHS, 1, '2026-12-09T00:00:00.000Z', () => 0.99);
  const forCharlotte = twoTruthsPublicState(saved.state, 'Charlotte');
  assert.equal(forCharlotte.sets.Luke.lie, null);
  assert.deepEqual(forCharlotte.sets.Luke.statements, TRUTHS);
  // The author still sees their own lie.
  assert.equal(twoTruthsPublicState(saved.state, 'Luke').sets.Luke.lie, 1);
  // Once guessed, the lie is revealed to both.
  const guessed = twoTruthsApplyGuess(saved.state, 'Charlotte', 0, '2026-12-09T00:05:00.000Z');
  assert.equal(twoTruthsPublicState(guessed.state, 'Charlotte').sets.Luke.lie, 1);
  // With no user at all, every unguessed lie is hidden.
  const anonymous = twoTruthsPublicState(saved.state, '');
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
  const state = twoTruthsNormalizeState(raw);
  assert.equal(state.sets.Luke.lie, 1);
  assert.equal(state.sets.Charlotte, null);
  assert.equal(state.guesses.length, 1);
  assert.equal(state.score.Luke, 0);
  assert.equal(state.score.Charlotte, 2);
  assert.deepEqual(twoTruthsNormalizeState(null), twoTruthsDefaultState());
  assert.deepEqual(twoTruthsNormalizeState('junk'), twoTruthsDefaultState());
});

test('room view returns a fresh game, with the lie hidden from the guesser', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const fresh = await getView(room, 'two-truths', 'Charlotte');
  assert.equal(fresh.status, 200);
  assert.deepEqual(fresh.json.sets, { Luke: null, Charlotte: null });
  assert.deepEqual(fresh.json.online, []);

  const saved = await set(room, 'Luke', TRUTHS, 1);
  assert.equal(saved.status, 200);
  assert.equal(saved.json.sets.Luke.lie, 1);
  // The guesser sees the statements but not the lie.
  const forCharlotte = await getView(room, 'two-truths', 'Charlotte');
  assert.equal(forCharlotte.json.sets.Luke.lie, null);
  assert.deepEqual(forCharlotte.json.sets.Luke.statements, TRUTHS);
  // No user at all hides every unguessed lie.
  const anonymous = await getView(room, 'two-truths', '');
  assert.equal(anonymous.json.sets.Luke.lie, null);
});

test('room set then guess round-trips, reveals the lie to the guesser, and scores', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const saved = await set(room, 'Luke', TRUTHS, 2);
  assert.equal(saved.status, 200);
  assert.equal(saved.json.ok, true);
  assert.equal(saved.json.sets.Luke.lie, 2);
  const order = saved.json.sets.Luke.order;
  const lieDisplay = order.indexOf(2);

  const guessed = await guess(room, 'Charlotte', lieDisplay);
  assert.equal(guessed.status, 200);
  assert.equal(guessed.json.correct, true);
  assert.equal(guessed.json.lieStatement, TRUTHS[2]);
  assert.equal(guessed.json.score.Charlotte, 1);
  // The lie is revealed once guessed, and a second guess is refused.
  assert.equal(guessed.json.sets.Luke.lie, 2);
  const again = await guess(room, 'Charlotte', lieDisplay);
  assert.equal(again.status, 400);
  // Luke can write a fresh set now that his last one was guessed.
  const fresh = await set(room, 'Luke', TRUTHS, 0);
  assert.equal(fresh.status, 200);
});

test('room rejects bad users, bad sets and bad guesses', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const stranger = await set(room, 'Bob', TRUTHS, 0);
  assert.equal(stranger.status, 403);
  const badSet = await set(room, 'Luke', ['only one'], 0);
  assert.equal(badSet.status, 400);
  const badLie = await set(room, 'Luke', TRUTHS, 3);
  assert.equal(badLie.status, 400);
  const noSet = await guess(room, 'Charlotte', 0);
  assert.equal(noSet.status, 400);
  const unknown = await post(room, { action: 'two-truths-dance', user: 'Luke' });
  assert.equal(unknown.status, 400);
});

test('room broadcast sends each player their own public view', async () => {
  const lukeSocket = fakeSocket('Luke', '2000-01-05');
  const charlotteSocket = fakeSocket('Charlotte', '2000-01-05');
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage, [lukeSocket.socket, charlotteSocket.socket]), {});
  await set(room, 'Luke', TRUTHS, 1);
  // Both sockets get one message each, with the lie hidden from
  // Charlotte (the guesser) but visible to Luke (the author).
  assert.equal(lukeSocket.sent.length, 1);
  assert.equal(charlotteSocket.sent.length, 1);
  const lukeView = JSON.parse(lukeSocket.sent[0]);
  const charlotteView = JSON.parse(charlotteSocket.sent[0]);
  assert.equal(lukeView.type, 'two-truths');
  assert.equal(charlotteView.type, 'two-truths');
  assert.equal(lukeView.state.sets.Luke.lie, 1);
  assert.equal(charlotteView.state.sets.Luke.lie, null);
  assert.deepEqual(charlotteView.state.sets.Luke.statements, TRUTHS);
});

test('room does not award tokens on a correct guess — the page does that', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const saved = await set(room, 'Luke', TRUTHS, 2);
  const lieDisplay = saved.json.sets.Luke.order.indexOf(2);
  const guessed = await guess(room, 'Charlotte', lieDisplay);
  assert.equal(guessed.json.correct, true);
  const playful = await getView(room, 'playful-state', null);
  assert.deepEqual(playful.json.tokens, { Charlotte: 0, Luke: 0 });
});
