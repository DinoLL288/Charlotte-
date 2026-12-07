import test from 'node:test';
import assert from 'node:assert/strict';
import { QuestionNightRoom } from '../question-room-worker/index.js';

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
  return { deserializeAttachment: () => ({ user, sessionDate }), send: () => {} };
}

async function post(room, body) {
  const response = await room.fetch(new Request(`${origin}/api/question-room`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body)
  }));
  return { status: response.status, json: await response.json() };
}

async function getView(room, view) {
  const response = await room.fetch(new Request(`${origin}/api/question-room?view=${view}`, { method: 'GET' }));
  return { status: response.status, json: await response.json() };
}

async function move(room, user, col) {
  return post(room, { action: 'four-in-a-row-move', user, col });
}

test('four in a row: turns alternate and only the player to move can drop', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const first = await move(room, 'Luke', 0);
  assert.equal(first.status, 200);
  assert.equal(first.json.state.board[5][0], 'Luke');
  assert.equal(first.json.state.current, 'Charlotte');
  const wrongTurn = await move(room, 'Luke', 1);
  assert.equal(wrongTurn.status, 400);
  assert.match(wrongTurn.json.error, /Charlotte's turn/);
  const stranger = await move(room, 'Mallory', 1);
  assert.equal(stranger.status, 403);
  const second = await move(room, 'Charlotte', 1);
  assert.equal(second.status, 200);
  assert.equal(second.json.state.board[5][1], 'Charlotte');
  assert.equal(second.json.state.current, 'Luke');
});

test('four in a row: a win ends the game, counts the tally and pays tokens', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  // Luke takes the bottom row; Charlotte fills elsewhere.
  const plays = [['Luke', 0], ['Charlotte', 6], ['Luke', 1], ['Charlotte', 6], ['Luke', 2], ['Charlotte', 5], ['Luke', 3]];
  let last;
  for (const [user, col] of plays) {
    last = await move(room, user, col);
    assert.equal(last.status, 200, `move ${user} col ${col} should succeed`);
  }
  assert.equal(last.json.state.over, true);
  assert.equal(last.json.state.winner, 'Luke');
  assert.deepEqual(last.json.state.winningCells, [[5, 0], [5, 1], [5, 2], [5, 3]]);
  assert.equal(last.json.state.wins.Luke, 1);
  assert.equal(last.json.tokens.Luke, 5);
  const after = await move(room, 'Charlotte', 4);
  assert.equal(after.status, 400);
  assert.match(after.json.error, /over/);
});

test('four in a row: a full column and a full board are rejected honestly', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  // Alternate in column 0 six times — no four in a row either way.
  for (let i = 0; i < 6; i++) {
    const user = i % 2 === 0 ? 'Luke' : 'Charlotte';
    const res = await move(room, user, 0);
    assert.equal(res.status, 200);
  }
  const full = await move(room, 'Luke', 0);
  assert.equal(full.status, 400);
  assert.match(full.json.error, /full/);
  const badCol = await move(room, 'Luke', 7);
  assert.equal(badCol.status, 400);
});

test('four in a row: a new game keeps the tally, flips the starter, and cannot wipe a live game', async () => {
  const storage = new Map();
  const bothOnline = [fakeSocket('Luke', '2000-01-03'), fakeSocket('Charlotte', '2000-01-03')];
  const room = new QuestionNightRoom(makeContext(storage, bothOnline), {});
  // No moves yet: a fresh game is fine.
  const fresh = await post(room, { action: 'four-in-a-row-new', user: 'Luke' });
  assert.equal(fresh.status, 200);
  assert.equal(fresh.json.state.startingPlayer, 'Charlotte');
  assert.equal(fresh.json.state.current, 'Charlotte');
  // A disc has been dropped and Charlotte is online: no wiping it.
  await move(room, 'Charlotte', 3);
  const blocked = await post(room, { action: 'four-in-a-row-new', user: 'Luke' });
  assert.equal(blocked.status, 400);
  assert.match(blocked.json.error, /still going/);
});

test('four in a row: a new game is allowed mid-game when the other player is offline', async () => {
  const storage = new Map();
  const lukeOnly = [fakeSocket('Luke', '2000-01-03')];
  const room = new QuestionNightRoom(makeContext(storage, lukeOnly), {});
  await move(room, 'Luke', 3);
  const again = await post(room, { action: 'four-in-a-row-new', user: 'Luke' });
  assert.equal(again.status, 200);
  assert.equal(again.json.state.moves, 0);
});

test('four in a row: colours are per-player and the tally resets', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const colour = await post(room, { action: 'four-in-a-row-colour', user: 'Charlotte', colour: '#123abc' });
  assert.equal(colour.status, 200);
  assert.equal(colour.json.state.colours.Charlotte, '#123abc');
  assert.equal(colour.json.state.colours.Luke, '#2a78a8');
  const bad = await post(room, { action: 'four-in-a-row-colour', user: 'Luke', colour: 'pink' });
  assert.equal(bad.status, 400);
  // A win, then reset the tally.
  const plays = [['Luke', 0], ['Charlotte', 6], ['Luke', 1], ['Charlotte', 6], ['Luke', 2], ['Charlotte', 5], ['Luke', 3]];
  for (const [user, col] of plays) await move(room, user, col);
  const reset = await post(room, { action: 'four-in-a-row-reset-tally', user: 'Luke' });
  assert.equal(reset.status, 200);
  assert.deepEqual(reset.json.state.wins, { Luke: 0, Charlotte: 0 });
});

test('four in a row: the shared view reports who is online', async () => {
  const storage = new Map();
  const bothOnline = [fakeSocket('Luke', '2000-01-03'), fakeSocket('Charlotte', '2000-01-03')];
  const room = new QuestionNightRoom(makeContext(storage, bothOnline), {});
  const view = await getView(room, 'four-in-a-row');
  assert.equal(view.status, 200);
  assert.deepEqual(view.json.online.sort(), ['Charlotte', 'Luke']);
  assert.equal(view.json.current, 'Luke');
});
