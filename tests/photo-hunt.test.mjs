import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { canUntick, countDone, allDone, doneLabel } from '../assets/js/photo-hunt.js';
import {
  MISSIONS,
  MISSION_COUNT,
  normalizeStore,
  applyAction,
  onRequestGet,
  onRequestPost
} from '../functions/api/photo-hunt.js';

function freshStore() {
  return {
    missions: MISSIONS.map(function (mission) {
      return { id: mission.id, text: mission.text, emoji: mission.emoji, doneBy: '', doneAt: '' };
    }),
    sha: 'abc123'
  };
}

function tick(store, id, by = 'Luke') {
  return applyAction(store, { action: 'tick', id, by });
}

function untick(store, id, by) {
  return applyAction(store, { action: 'untick', id, by });
}

/* ---------------- Client helpers ---------------- */

test('canUntick lets only the ticker untick', function () {
  assert.equal(canUntick({ doneBy: 'Luke' }, 'Luke'), true);
  assert.equal(canUntick({ doneBy: 'Luke' }, 'Charlotte'), false);
  assert.equal(canUntick({ doneBy: '' }, 'Luke'), false);
  assert.equal(canUntick(null, 'Luke'), false);
});

test('countDone and allDone track the hunt', function () {
  const store = freshStore();
  assert.equal(countDone(store.missions), 0);
  assert.equal(allDone(store.missions), false);
  tick(store, 'sunset', 'Luke');
  tick(store, 'moon', 'Charlotte');
  assert.equal(countDone(store.missions), 2);
  assert.equal(allDone(store.missions), false);
  assert.equal(countDone([]), 0);
  assert.equal(countDone(null), 0);
  assert.equal(allDone([]), false, 'an empty list is not a finished hunt');
  assert.equal(allDone(null), false);
  store.missions.forEach(function (mission) {
    if (!mission.doneBy) tick(store, mission.id, 'Luke');
  });
  assert.equal(countDone(store.missions), MISSION_COUNT);
  assert.equal(allDone(store.missions), true);
});

test('doneLabel names the ticker and the Perth date', function () {
  assert.equal(doneLabel({ doneBy: '', doneAt: '' }), '');
  assert.equal(doneLabel({ doneBy: 'Luke', doneAt: '' }), 'Done by Luke');
  assert.equal(
    doneLabel({ doneBy: 'Charlotte', doneAt: '2026-12-22T10:00:00+08:00' }),
    'Done by Charlotte · 22 Dec'
  );
  assert.equal(doneLabel(null), '');
});

/* ---------------- The mission list ---------------- */

test('the hunt has 12 unique, short missions, each with an emoji', function () {
  assert.equal(MISSIONS.length, 12);
  assert.equal(MISSION_COUNT, 12);
  const ids = MISSIONS.map(function (m) { return m.id; });
  assert.equal(new Set(ids).size, 12);
  MISSIONS.forEach(function (mission) {
    assert.ok(mission.text && mission.text.length <= 40, 'label fits a mission row: ' + mission.text);
    assert.ok(mission.emoji, 'every mission has an emoji: ' + mission.text);
  });
});

/* ---------------- The store ---------------- */

test('normalizeStore accepts the real committed data/photo-hunt.json', function () {
  const raw = readFileSync(new URL('../data/photo-hunt.json', import.meta.url), 'utf8');
  const store = normalizeStore(JSON.parse(raw));
  assert.equal(store.missions.length, MISSION_COUNT);
  assert.deepEqual(store.missions.map(function (m) { return m.id; }), MISSIONS.map(function (m) { return m.id; }));
});

test('normalizeStore accepts an empty store', function () {
  const store = normalizeStore({ missions: [] });
  assert.deepEqual(store.missions, []);
});

test('normalizeStore accepts a half-done hunt and rejects a damaged one', function () {
  const store = normalizeStore(freshStore());
  assert.equal(store.missions.length, MISSION_COUNT);
  // Unticked missions stay unticked through the round-trip — an
  // empty doneBy must not become "Unknown", or every mission would
  // read as done.
  const ticked = freshStore();
  tick(ticked, 'sunset', 'Luke');
  const roundTripped = normalizeStore(JSON.parse(JSON.stringify(ticked)));
  assert.equal(roundTripped.missions.find(function (m) { return m.id === 'sunset'; }).doneBy, 'Luke');
  assert.equal(roundTripped.missions.find(function (m) { return m.id === 'moon'; }).doneBy, '');

  const badMission = freshStore();
  badMission.missions[0] = { id: 'sunset', text: '', emoji: '🌅', doneBy: '', doneAt: '' };
  assert.throws(function () { normalizeStore(badMission); }, /could not be read/);

  const wrongSize = freshStore();
  wrongSize.missions = wrongSize.missions.slice(0, 5);
  assert.throws(function () { normalizeStore(wrongSize); }, /not 12/);

  const duplicate = freshStore();
  duplicate.missions[1] = { ...duplicate.missions[0] };
  assert.throws(function () { normalizeStore(duplicate); }, /twice/);

  const unknownId = freshStore();
  unknownId.missions[0] = { id: 'not-a-mission', text: 'Something else', emoji: '❓', doneBy: '', doneAt: '' };
  assert.throws(function () { normalizeStore(unknownId); }, /could not be read/);

  const unknownPerson = freshStore();
  unknownPerson.missions[0] = { ...unknownPerson.missions[0], doneBy: 'Sam' };
  assert.throws(function () { normalizeStore(unknownPerson); }, /could not be read/);
});

/* ---------------- Actions ---------------- */

test('tick marks a mission with the ticker and the time', function () {
  const store = freshStore();
  const outcome = tick(store, 'sunset', 'Luke');
  const mission = store.missions.find(function (m) { return m.id === 'sunset'; });
  assert.equal(mission.doneBy, 'Luke');
  assert.ok(mission.doneAt);
  assert.equal(outcome.result.allDone, false);
  assert.equal(outcome.changed, true);
});

test('ticking the last mission reports the hunt finished', function () {
  const store = freshStore();
  store.missions.forEach(function (mission) {
    if (mission.id !== 'moon') tick(store, mission.id, 'Luke');
  });
  const finishing = tick(store, 'moon', 'Charlotte');
  assert.equal(finishing.result.allDone, true);
});

test('tick rejects bad input', function () {
  const empty = { missions: [] };
  assert.throws(function () { tick(empty, 'sunset'); }, /not started yet/);
  const store = freshStore();
  assert.throws(function () { tick(store, 'sunset', 'Sam'); }, /known person/);
  assert.throws(function () { tick(store, 'not-a-mission'); }, /not on the hunt/);
  assert.throws(function () { tick(store, null); }, /not on the hunt/);
  tick(store, 'sunset', 'Luke');
  assert.throws(function () { tick(store, 'sunset', 'Charlotte'); }, /already done/);
});

test('untick lets only the ticker undo', function () {
  const store = freshStore();
  tick(store, 'sunset', 'Luke');
  assert.throws(function () { untick(store, 'sunset', 'Charlotte'); }, /Only the person who ticked it/);
  assert.throws(function () { untick(store, 'moon', 'Luke'); }, /not done yet/);
  assert.throws(function () { untick(store, 'not-a-mission', 'Luke'); }, /not on the hunt/);
  const undone = untick(store, 'sunset', 'Luke');
  const mission = store.missions.find(function (m) { return m.id === 'sunset'; });
  assert.equal(mission.doneBy, '');
  assert.equal(mission.doneAt, '');
  assert.equal(undone.result.allDone, false);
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
      // can change the hunt between reads.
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
  return new Request('https://example.com/api/photo-hunt', {
    method: 'POST',
    headers: { 'content-type': contentType },
    body: JSON.stringify(payload)
  });
}

test('GET returns the missions, the done count and whether the hunt is finished', async function () {
  const store = freshStore();
  tick(store, 'sunset', 'Luke');
  const stub = makeFetch({ missions: store.missions });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.missions.length, MISSION_COUNT);
    assert.equal(data.missions.find(function (m) { return m.id === 'sunset'; }).doneBy, 'Luke');
    assert.equal(data.doneCount, 1);
    assert.equal(data.allDone, false);
  } finally {
    ctx.restore();
  }
});

test('GET reports the hunt finished when every mission is done', async function () {
  const store = freshStore();
  store.missions.forEach(function (mission) { tick(store, mission.id, 'Luke'); });
  const stub = makeFetch({ missions: store.missions });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    const data = await res.json();
    assert.equal(data.doneCount, MISSION_COUNT);
    assert.equal(data.allDone, true);
  } finally {
    ctx.restore();
  }
});

test('GET returns the seeded missions when the store file is missing', async function () {
  // A deleted store file must not leave the hunt with nothing to
  // tap — the mission list is fixed, so the endpoint seeds it.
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
    assert.equal(data.missions.length, MISSION_COUNT);
    assert.equal(data.doneCount, 0);
    assert.equal(data.allDone, false);
    assert.deepEqual(data.missions.map(function (m) { return m.id; }), MISSIONS.map(function (m) { return m.id; }));

    // And a tick on the missing file saves the seeded hunt, ticked.
    const tickRes = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', id: 'sunset', by: 'Luke' }) });
    assert.equal(tickRes.status, 200);
    const saved = JSON.parse(Buffer.from(putBody.content, 'base64').toString('utf8'));
    assert.equal(saved.missions.length, MISSION_COUNT);
    assert.equal(saved.missions.find(function (m) { return m.id === 'sunset'; }).doneBy, 'Luke');
    assert.equal(putBody.sha, undefined, 'a new file is created, not updated');
  } finally {
    ctx.restore();
  }
});

test('GET seeds the missions when the stored list is empty', async function () {
  const stub = makeFetch({ missions: [] });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env });
    const data = await res.json();
    assert.equal(data.missions.length, MISSION_COUNT);
    assert.equal(data.doneCount, 0);
  } finally {
    ctx.restore();
  }
});

test('POST tick saves the hunt', async function () {
  const store = freshStore();
  const stub = makeFetch({ missions: store.missions });
  const ctx = context(stub.fetchStub);
  try {
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', id: 'moon', by: 'Charlotte' }) });
    assert.equal(res.status, 200);
    const data = await res.json();
    assert.equal(data.ok, true);
    assert.equal(data.allDone, false);
    const saved = stub.savedStore();
    assert.equal(saved.missions.find(function (m) { return m.id === 'moon'; }).doneBy, 'Charlotte');
  } finally {
    ctx.restore();
  }
});

test('POST retries after a simultaneous-save conflict instead of failing', async function () {
  const store = freshStore();
  const stub = makeFetch(
    { missions: store.missions },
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', id: 'sunset', by: 'Luke' }) });
    assert.equal(res.status, 200);
    assert.equal(stub.putCalls(), 2, 'one conflict, one retry');
    assert.equal(stub.savedStore().missions.find(function (m) { return m.id === 'sunset'; }).doneBy, 'Luke');
  } finally {
    ctx.restore();
  }
});

test('POST rejects an unknown action with a 400', async function () {
  const store = freshStore();
  const stub = makeFetch({ missions: store.missions });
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
  const stub = makeFetch({ missions: store.missions });
  const ctx = context(stub.fetchStub);
  try {
    // A plain form post from another site sends text/plain without
    // a preflight — it must not reach the store.
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', id: 'sunset', by: 'Luke' }, 'text/plain') });
    assert.equal(res.status, 415);
    assert.equal(stub.putCalls(), 0, 'a refused write never saves');
  } finally {
    ctx.restore();
  }
});

test('POST refuses a tick on a mission the partner just ticked', async function () {
  const first = freshStore();
  const second = freshStore();
  tick(second, 'sunset', 'Charlotte');
  // The first read shows the hunt unticked. The PUT is rejected as
  // stale, and by the time the retry re-reads, the partner has
  // ticked the same mission — so the tick must be refused, not
  // applied over the partner's tick.
  const stub = makeFetch(
    function (getCall) {
      return getCall === 1 ? { missions: first.missions } : { missions: second.missions };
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
    const res = await onRequestPost({ env: ctx.env, request: postRequest({ action: 'tick', id: 'sunset', by: 'Luke' }) });
    assert.equal(res.status, 400);
    const data = await res.json();
    assert.match(data.error, /already done/);
    assert.equal(stub.putCalls(), 1, 'the retry must not save over the partner’s tick');
  } finally {
    ctx.restore();
  }
});
