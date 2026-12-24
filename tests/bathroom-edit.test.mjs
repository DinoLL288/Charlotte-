import test from 'node:test';
import assert from 'node:assert/strict';
import { QuestionNightRoom } from '../question-room-worker/index.js';

function makeContext(storage) {
  let gate = Promise.resolve();
  return {
    // Real Durable Object storage serializes on put and get, so the
    // object the handler mutates is never the stored one: a request
    // refused before its put leaves the stored state alone.
    storage: { get: async key => structuredClone(storage.get(key)), put: async (key, value) => storage.set(key, structuredClone(value)), delete: async key => storage.delete(key) },
    getWebSockets: () => [],
    blockConcurrencyWhile(callback) {
      const previous = gate;
      let release;
      gate = new Promise(resolve => { release = resolve; });
      return previous.then(callback).finally(release);
    }
  };
}

const origin = 'https://room.internal';

async function post(room, body) {
  const response = await room.fetch(new Request(`${origin}/api/question-room`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify(body)
  }));
  return { status: response.status, json: await response.json() };
}

function seedBathroom(storage, events, status = {}) {
  // No stats: getBathroomData derives them from the events on first read.
  storage.set('bathroomData', { status, events });
}

function hoursAgo(hours) {
  return new Date(Date.now() - hours * 60 * 60 * 1000).toISOString();
}

function minutesAgo(minutes) {
  return new Date(Date.now() - minutes * 60 * 1000).toISOString();
}

test('adding a session within 10 minutes of its start gets no added-later tag', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, []);
  const { status, json } = await post(room, { action: 'bathroom-history-session', user: 'Luke', startAt: minutesAgo(5), returnAt: minutesAgo(2) });
  assert.equal(status, 200);
  assert.equal(json.events.length, 2);
  assert.equal(json.events[0].addedLater, undefined);
  assert.equal(json.events[1].addedLater, undefined);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events[0].addedLater, undefined);
  assert.equal(saved.events[1].addedLater, undefined);
});

test('adding a session more than 10 minutes after its start keeps the tag', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, []);
  const { status, json } = await post(room, { action: 'bathroom-history-session', user: 'Luke', startAt: hoursAgo(2), returnAt: hoursAgo(1) });
  assert.equal(status, 200);
  assert.equal(json.events[0].addedLater, true);
  assert.equal(json.events[1].addedLater, true);
});

test('adding a single event within 10 minutes gets no tag, an older one keeps it', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, []);
  const recent = await post(room, { action: 'bathroom-history', user: 'Luke', eventAction: 'start', at: minutesAgo(5) });
  assert.equal(recent.status, 200);
  assert.equal(recent.json.event.addedLater, undefined);
  const older = await post(room, { action: 'bathroom-history', user: 'Luke', eventAction: 'return', at: hoursAgo(2) });
  assert.equal(older.status, 200);
  assert.equal(older.json.event.addedLater, true);
});

test('editing a break start changes its time and the open check-in', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(2);
  const returnAt = hoursAgo(1);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt }
  ], { Luke: { active: false, startedAt: null, returnedAt: returnAt } });
  const newStart = hoursAgo(3);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: newStart, returnAt });
  assert.equal(status, 200);
  assert.equal(json.ok, true);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-1').at, newStart);
  assert.equal(saved.events.find(event => event.id === 'return-1').at, returnAt);
  // Same-day edit: the leaderboard totals do not move.
  assert.equal(saved.stats.allTime.Luke, 1);
  assert.equal(Object.values(saved.stats.daily).reduce((sum, day) => sum + (day.Luke || 0), 0), 1);
});

test('editing a start to another day moves its leaderboard count', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(2);
  const returnAt = hoursAgo(1);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt }
  ]);
  const movedStart = hoursAgo(26);
  const movedReturn = hoursAgo(25);
  const { status } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: movedStart, returnAt: movedReturn });
  assert.equal(status, 200);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.stats.allTime.Luke, 1);
  const dayKey = value => new Intl.DateTimeFormat('en-CA', { timeZone: 'Australia/Perth', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(value));
  assert.equal(saved.stats.daily[dayKey(startAt)]?.Luke || 0, 0);
  assert.equal(saved.stats.daily[dayKey(movedStart)]?.Luke, 1);
});

test('editing only a return time leaves the start alone', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(3);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-1', user: 'Luke', action: 'return', at: hoursAgo(2) }
  ]);
  const newReturn = hoursAgo(1);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt, returnAt: newReturn });
  assert.equal(status, 200);
  assert.equal(json.events.find(event => event.id === 'return-1').at, newReturn);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-1').at, startAt);
});

test('editing a start-only break can add the missing return', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(2);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt }
  ]);
  const returnAt = hoursAgo(1);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt });
  assert.equal(status, 200);
  assert.equal(json.ok, true);
  const added = json.events.find(event => event.id !== 'start-1');
  assert.equal(added.action, 'return');
  assert.equal(added.user, 'Luke');
  assert.equal(added.at, returnAt);
  assert.equal(added.addedLater, true);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-1').at, startAt);
  assert.equal(saved.events.find(event => event.id === added.id).at, returnAt);
  // A return never moves the leaderboard counts (those count starts).
  assert.equal(saved.stats.allTime.Luke, 1);
});

test('editing a return-only break can add the missing start', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const returnAt = hoursAgo(1);
  seedBathroom(storage, [
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt }
  ]);
  const startAt = hoursAgo(2);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: '', endEventId: 'return-1', startAt, returnAt });
  assert.equal(status, 200);
  const added = json.events.find(event => event.id !== 'return-1');
  assert.equal(added.action, 'start');
  assert.equal(added.at, startAt);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'return-1').at, returnAt);
  // A start does count, on its own day.
  assert.equal(saved.stats.allTime.Luke, 1);
  assert.equal(Object.values(saved.stats.daily).reduce((sum, day) => sum + (day.Luke || 0), 0), 1);
});

test('adding a missing half rejects a backwards time and a clash', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(3);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-2', user: 'Luke', action: 'return', at: hoursAgo(1) }
  ]);
  const backwards = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt: hoursAgo(4) });
  assert.equal(backwards.status, 400);
  const clash = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt: hoursAgo(1) });
  assert.equal(clash.status, 400);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 2);
});

test('leaving the missing half empty adds nothing', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(2);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt: '' });
  assert.equal(status, 200);
  assert.equal(json.events.length, 1);
  assert.equal(json.events[0].id, 'start-1');
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 1);
});

test('a sent id that is not found refuses the whole save', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(3);
  const returnAt = hoursAgo(2);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt }
  ]);
  const newStart = hoursAgo(4);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'bogus', startAt: newStart, returnAt });
  assert.equal(status, 404);
  assert.match(json.error, /no longer in our history/);
  // Nothing was updated: a stale id must not silently save half a save.
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 2);
  assert.equal(saved.events.find(event => event.id === 'start-1').at, startAt);
  assert.equal(saved.events.find(event => event.id === 'return-1').at, returnAt);
});

test('editing rejects another person’s break, bad order, clashes, and unknown ids', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(3);
  const returnAt = hoursAgo(2);
  const otherStart = hoursAgo(5);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt },
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt },
    { id: 'start-2', user: 'Luke', action: 'start', at: otherStart },
    { id: 'return-2', user: 'Luke', action: 'return', at: hoursAgo(4) }
  ]);
  const other = await post(room, { action: 'bathroom-edit-session', user: 'Charlotte', startEventId: 'start-1', endEventId: 'return-1', startAt, returnAt });
  assert.equal(other.status, 403);
  const backwards = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: hoursAgo(1), returnAt });
  assert.equal(backwards.status, 400);
  const clash = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: otherStart, returnAt });
  assert.equal(clash.status, 400);
  const missing = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'nope', endEventId: '', startAt, returnAt: '' });
  assert.equal(missing.status, 404);
  // Nothing changed after the rejections.
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-1').at, startAt);
  assert.equal(saved.events.find(event => event.id === 'return-1').at, returnAt);
});

function minuteFloor(value) {
  return new Date(Math.floor(new Date(value).getTime() / 60_000) * 60_000).toISOString();
}

function seedFullHistory(storage, extraEvents = []) {
  // 5,000 starts, one a minute, plus any extra events: the store is full.
  const events = [];
  const now = Date.now();
  for (let i = 0; i < 5000; i++) {
    events.push({ id: `bulk-${i}`, user: 'Luke', action: 'start', at: new Date(now - (i + 1) * 60 * 1000).toISOString() });
  }
  events.push(...extraEvents);
  seedBathroom(storage, events);
}

test('adding a return to the active break marks the person back', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(2);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt }
  ], { Luke: { active: true, startedAt: startAt, returnedAt: null } });
  const returnAt = hoursAgo(1);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt });
  assert.equal(status, 200);
  assert.equal(json.bathroom.status.Luke.active, false);
  assert.equal(json.bathroom.status.Luke.returnedAt, returnAt);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.status.Luke.active, false);
  assert.equal(saved.status.Luke.returnedAt, returnAt);
  assert.equal(saved.events.length, 2);
  // A later "got back" tap must not record a second return for the break.
  await post(room, { action: 'bathroom', user: 'Luke', active: false });
  const afterTap = await storage.get('bathroomData');
  assert.equal(afterTap.events.length, 2);
});

test('adding a return to an old break keeps the latest return time', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const firstReturn = hoursAgo(4);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: hoursAgo(5) },
    { id: 'return-1', user: 'Luke', action: 'return', at: firstReturn },
    { id: 'start-2', user: 'Luke', action: 'start', at: hoursAgo(3) }
  ], { Luke: { active: false, startedAt: null, returnedAt: firstReturn } });
  const returnAt = hoursAgo(2);
  const { status } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-2', endEventId: '', startAt: hoursAgo(3), returnAt });
  assert.equal(status, 200);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.status.Luke.active, false);
  assert.equal(saved.status.Luke.returnedAt, returnAt);
});

test('adding an older return does not move the latest return time back', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const latestReturn = hoursAgo(3);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: hoursAgo(6) },
    { id: 'start-2', user: 'Luke', action: 'start', at: hoursAgo(4) },
    { id: 'return-2', user: 'Luke', action: 'return', at: latestReturn }
  ], { Luke: { active: false, startedAt: null, returnedAt: latestReturn } });
  const { status } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt: hoursAgo(6), returnAt: hoursAgo(5) });
  assert.equal(status, 200);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.status.Luke.returnedAt, latestReturn);
});

test('a repeat add for the same missing return is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const startAt = hoursAgo(3);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: startAt }
  ]);
  const first = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt: hoursAgo(2) });
  assert.equal(first.status, 200);
  // A stale page (or a second device) still shows no return: the repeat
  // is in a different minute, so the clash check alone would allow it.
  const repeat = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt, returnAt: minutesAgo(90) });
  assert.equal(repeat.status, 400);
  assert.match(repeat.json.error, /already has a return time/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 2);
});

test('a repeat add for the same missing start is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const returnAt = hoursAgo(1);
  seedBathroom(storage, [
    { id: 'return-1', user: 'Luke', action: 'return', at: returnAt }
  ]);
  const first = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: '', endEventId: 'return-1', startAt: hoursAgo(2), returnAt });
  assert.equal(first.status, 200);
  const repeat = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: '', endEventId: 'return-1', startAt: hoursAgo(3), returnAt });
  assert.equal(repeat.status, 400);
  assert.match(repeat.json.error, /already has a leaving time/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 2);
});

test('an added return after the next break start is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: hoursAgo(5) },
    { id: 'start-2', user: 'Luke', action: 'start', at: hoursAgo(3) },
    { id: 'return-2', user: 'Luke', action: 'return', at: hoursAgo(2) }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt: hoursAgo(5), returnAt: minutesAgo(150) });
  assert.equal(status, 400);
  assert.match(json.error, /after the start of the next break/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 3);
});

test('an added start before the previous break return is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: hoursAgo(5) },
    { id: 'return-1', user: 'Luke', action: 'return', at: hoursAgo(4) },
    { id: 'return-2', user: 'Luke', action: 'return', at: hoursAgo(1) }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: '', endEventId: 'return-2', startAt: minutesAgo(270), returnAt: hoursAgo(1) });
  assert.equal(status, 400);
  assert.match(json.error, /before the return of the previous break/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 3);
});

test('editing existing times across a neighbouring break is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const start1 = hoursAgo(5);
  const return1 = hoursAgo(4);
  const start2 = hoursAgo(3);
  const return2 = hoursAgo(2);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: start1 },
    { id: 'return-1', user: 'Luke', action: 'return', at: return1 },
    { id: 'start-2', user: 'Luke', action: 'start', at: start2 },
    { id: 'return-2', user: 'Luke', action: 'return', at: return2 }
  ]);
  const earlyStart = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-2', endEventId: 'return-2', startAt: minutesAgo(270), returnAt: return2 });
  assert.equal(earlyStart.status, 400);
  assert.match(earlyStart.json.error, /before the return of the previous break/);
  const lateReturn = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: start1, returnAt: minutesAgo(150) });
  assert.equal(lateReturn.status, 400);
  assert.match(lateReturn.json.error, /after the start of the next break/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-2').at, start2);
  assert.equal(saved.events.find(event => event.id === 'return-1').at, return1);
});

test('resaving a break shorter than a minute keeps its seconds', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const start = new Date(Date.now() - 2 * 60 * 60 * 1000);
  start.setSeconds(10, 0);
  const ret = new Date(start.getTime() + 40 * 1000);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: start.toISOString() },
    { id: 'return-1', user: 'Luke', action: 'return', at: ret.toISOString() }
  ]);
  // The form only sends minutes, so both ends arrive in the same minute.
  const { status } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: 'return-1', startAt: minuteFloor(start), returnAt: minuteFloor(ret) });
  assert.equal(status, 200);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.find(event => event.id === 'start-1').at, start.toISOString());
  assert.equal(saved.events.find(event => event.id === 'return-1').at, ret.toISOString());
});

test('adding a return in the same minute as the start saves it just after the start', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const start = new Date(Date.now() - 2 * 60 * 60 * 1000);
  start.setSeconds(50, 0);
  seedBathroom(storage, [
    { id: 'start-1', user: 'Luke', action: 'start', at: start.toISOString() }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'start-1', endEventId: '', startAt: minuteFloor(start), returnAt: minuteFloor(start) });
  assert.equal(status, 200);
  const added = json.events.find(event => event.id !== 'start-1');
  assert.equal(added.action, 'return');
  assert.equal(added.at, new Date(start.getTime() + 1000).toISOString());
});

test('adding a session in one minute keeps the return a second after the start', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedBathroom(storage, []);
  const startAt = minuteFloor(hoursAgo(2));
  const { status, json } = await post(room, { action: 'bathroom-history-session', user: 'Luke', startAt, returnAt: startAt });
  assert.equal(status, 200);
  assert.equal(json.events.length, 2);
  assert.equal(json.events[1].at, new Date(new Date(startAt).getTime() + 1000).toISOString());
});

test('adding a missing return when the history is full is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const oldStart = new Date(Date.now() - 6000 * 60 * 1000).toISOString();
  seedFullHistory(storage, [
    { id: 'old-start', user: 'Luke', action: 'start', at: oldStart }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: 'old-start', endEventId: '', startAt: oldStart, returnAt: new Date(Date.now() - 5999 * 60 * 1000).toISOString() });
  assert.equal(status, 400);
  assert.match(json.error, /too far back/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 5001);
  assert.equal(saved.events.find(event => event.id === 'old-start').at, oldStart);
});

test('adding a missing start when the history is full is refused and not counted', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  const oldReturn = new Date(Date.now() - 6000 * 60 * 1000).toISOString();
  seedFullHistory(storage, [
    { id: 'old-return', user: 'Luke', action: 'return', at: oldReturn }
  ]);
  const { status, json } = await post(room, { action: 'bathroom-edit-session', user: 'Luke', startEventId: '', endEventId: 'old-return', startAt: new Date(Date.now() - 6001 * 60 * 1000).toISOString(), returnAt: oldReturn });
  assert.equal(status, 400);
  assert.match(json.error, /too far back/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 5001);
  // The sliced-off start was not counted in the leaderboard.
  assert.equal(saved.stats.allTime.Luke, 5000);
});

test('adding a session when the history is full is refused', async () => {
  const storage = new Map();
  const room = new QuestionNightRoom(makeContext(storage), {});
  seedFullHistory(storage, []);
  const { status, json } = await post(room, { action: 'bathroom-history-session', user: 'Luke', startAt: new Date(Date.now() - 6001 * 60 * 1000).toISOString(), returnAt: new Date(Date.now() - 6000 * 60 * 1000).toISOString() });
  assert.equal(status, 400);
  assert.match(json.error, /too far back/);
  const saved = await storage.get('bathroomData');
  assert.equal(saved.events.length, 5000);
});
