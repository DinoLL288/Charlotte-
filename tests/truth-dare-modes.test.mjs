import test from 'node:test';
import assert from 'node:assert/strict';
import { QuestionNightRoom } from '../question-room-worker/index.js';

// Truth or dare: the text-only and call-only custom prompts went dead.
// Once a custom had been used it stayed in usedPrompts until the whole
// pool (presets included) ran out, so the chooser's cards ended up
// showing only the 'both' prompts while the text-only and call-only ones
// never came back. The fix reshuffles just the matching customs when
// every one of them has been used.

function makeContext(storage, sockets = []) {
  let gate = Promise.resolve();
  return {
    storage: {
      get: async key => storage.get(key),
      put: async (key, value) => storage.set(key, value),
      delete: async key => storage.delete(key),
      list: async () => new Map()
    },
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

function makeRoom() {
  const storage = new Map();
  const sockets = [fakeSocket('Charlotte', '2000-01-02'), fakeSocket('Luke', '2000-01-02')];
  return new QuestionNightRoom(makeContext(storage, sockets), {});
}

async function post(room, body) {
  const response = await room.fetch(new Request(`${origin}/api/question-room`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body)
  }));
  return { status: response.status, json: await response.json() };
}

async function getView(room, user) {
  const response = await room.fetch(new Request(`${origin}/api/question-room?view=truth-dare&user=${encodeURIComponent(user)}`, { method: 'GET' }));
  return { status: response.status, json: await response.json() };
}

async function addPrompt(room, user, prompt, promptType, mode) {
  const result = await post(room, { action: 'truth-dare', operation: 'add-prompt', user, prompt, promptType, mode });
  assert.equal(result.status, 200, `add-prompt ${mode} ${promptType} should save: ${JSON.stringify(result.json)}`);
  return result.json.data.customPrompts.find(item => item.prompt === prompt);
}

async function requestPrompt(room, user, promptType, mode) {
  const result = await post(room, { action: 'truth-dare', operation: 'request-prompt', user, promptType, mode });
  assert.equal(result.status, 200, `request-prompt ${mode} ${promptType} should work: ${JSON.stringify(result.json)}`);
  return result;
}

async function selectPrompt(room, user, extra) {
  return post(room, { action: 'truth-dare', operation: 'select-prompt', user, ...extra });
}

test('a text-only custom comes back once every matching custom has been used', async () => {
  const room = makeRoom();
  const custom = await addPrompt(room, 'Charlotte', 'TEXT DARE ONE', 'dare', 'text');

  // First round: Luke asks for a text dare, Charlotte picks her text dare.
  await requestPrompt(room, 'Luke', 'dare', 'text');
  let picked = await selectPrompt(room, 'Charlotte', { promptId: custom.id });
  assert.equal(picked.status, 200);
  assert.equal(picked.json.data.current.prompt, 'TEXT DARE ONE');

  // It is used now, so on its own it would never show again.
  let view = await getView(room, 'Charlotte');
  assert.ok(view.json.usedPrompts.includes(custom.id));

  // Second round: Luke asks for a text dare again. The used text custom
  // is reshuffled instead of staying dead, so Charlotte can pick it again.
  await requestPrompt(room, 'Luke', 'dare', 'text');
  view = await getView(room, 'Charlotte');
  assert.ok(!view.json.usedPrompts.includes(custom.id), 'used text custom should be reshuffled for the next round');
  picked = await selectPrompt(room, 'Charlotte', { promptId: custom.id });
  assert.equal(picked.status, 200);
  assert.equal(picked.json.data.current.prompt, 'TEXT DARE ONE');
});

test('a call-only custom comes back once every matching custom has been used', async () => {
  const room = makeRoom();
  const custom = await addPrompt(room, 'Charlotte', 'CALL DARE ONE', 'dare', 'call');

  await requestPrompt(room, 'Luke', 'dare', 'call');
  let picked = await selectPrompt(room, 'Charlotte', { promptId: custom.id });
  assert.equal(picked.status, 200);
  assert.equal(picked.json.data.current.prompt, 'CALL DARE ONE');

  await requestPrompt(room, 'Luke', 'dare', 'call');
  const view = await getView(room, 'Charlotte');
  assert.ok(!view.json.usedPrompts.includes(custom.id), 'used call custom should be reshuffled for the next round');
  picked = await selectPrompt(room, 'Charlotte', { promptId: custom.id });
  assert.equal(picked.status, 200);
  assert.equal(picked.json.data.current.prompt, 'CALL DARE ONE');
});

test('used customs are not reshuffled while an unused one remains', async () => {
  const room = makeRoom();
  const first = await addPrompt(room, 'Charlotte', 'TEXT DARE ONE', 'dare', 'text');
  await addPrompt(room, 'Charlotte', 'TEXT DARE TWO', 'dare', 'text');

  await requestPrompt(room, 'Luke', 'dare', 'text');
  const picked = await selectPrompt(room, 'Charlotte', { promptId: first.id });
  assert.equal(picked.status, 200);

  // One text custom is still unused, so the used one stays used.
  await requestPrompt(room, 'Luke', 'dare', 'text');
  const view = await getView(room, 'Charlotte');
  assert.ok(view.json.usedPrompts.includes(first.id), 'used custom should stay used while another is still fresh');
  assert.ok(!view.json.usedPrompts.includes(view.json.customPrompts.find(item => item.prompt === 'TEXT DARE TWO').id));
});

test('a both prompt still fits a text-only or call-only round', async () => {
  const room = makeRoom();
  await addPrompt(room, 'Charlotte', 'BOTH DARE', 'dare', 'both');
  await addPrompt(room, 'Charlotte', 'TEXT DARE', 'dare', 'text');
  await addPrompt(room, 'Charlotte', 'CALL DARE', 'dare', 'call');
  const data = await room.getTruthDareData();

  const textPool = room.getTruthDarePool(data, 'Charlotte', 'Luke', 'dare', 'text');
  assert.ok(textPool.some(item => item.prompt === 'BOTH DARE'), 'both custom should be in a text pool');
  assert.ok(textPool.some(item => item.prompt === 'TEXT DARE'), 'text custom should be in a text pool');
  assert.ok(!textPool.some(item => item.prompt === 'CALL DARE'), 'call custom should not be in a text pool');
  assert.ok(textPool.some(item => item.preset && item.mode === 'text'), 'text presets should be in a text pool');
  assert.ok(!textPool.some(item => item.preset && item.mode === 'call'), 'call presets should not be in a text pool');

  const callPool = room.getTruthDarePool(data, 'Charlotte', 'Luke', 'dare', 'call');
  assert.ok(callPool.some(item => item.prompt === 'BOTH DARE'), 'both custom should be in a call pool');
  assert.ok(callPool.some(item => item.prompt === 'CALL DARE'), 'call custom should be in a call pool');
  assert.ok(!callPool.some(item => item.prompt === 'TEXT DARE'), 'text custom should not be in a call pool');
});

test('a call round still works from presets when the chooser has no call customs', async () => {
  const room = makeRoom();
  await addPrompt(room, 'Charlotte', 'TEXT DARE', 'dare', 'text');

  await requestPrompt(room, 'Luke', 'dare', 'call');
  const picked = await selectPrompt(room, 'Charlotte', { random: true });
  assert.equal(picked.status, 200);
  assert.equal(picked.json.data.current.mode, 'call');
  assert.equal(picked.json.data.current.source, 'preset');
});

test('a random text pick can land on a reshuffled text custom', async () => {
  const room = makeRoom();
  const custom = await addPrompt(room, 'Charlotte', 'TEXT DARE ONE', 'dare', 'text');

  // Use the text custom once, then ask for a text dare again. The
  // reshuffle frees it, and a random pick from the pool can land on it.
  await requestPrompt(room, 'Luke', 'dare', 'text');
  await selectPrompt(room, 'Charlotte', { promptId: custom.id });

  await requestPrompt(room, 'Luke', 'dare', 'text');
  const data = await room.getTruthDareData();
  const pool = room.getTruthDarePool(data, 'Charlotte', 'Luke', 'dare', 'text');
  const available = pool.filter(item => !data.usedPrompts.includes(item.id));
  assert.ok(available.some(item => item.id === custom.id), 'reshuffled text custom should be drawable again');
});
