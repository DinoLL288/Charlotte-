import test from 'node:test';
import assert from 'node:assert/strict';
import { onRequestGet, onRequestPost } from '../functions/api/working-on.js';
import { sortEntries, statusLabel, formatAddedDate } from '../assets/js/working-on.js';

// The working-on API talks to GitHub; here fetch is stubbed so
// the handler can be exercised end to end.
function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

function makeFetch(initialStore) {
  let saved = null;
  let putCalls = 0;
  let current = initialStore;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(current)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    putCalls += 1;
    saved = JSON.parse(options.body);
    current = JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8'));
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  return {
    fetchStub,
    putCount: function () { return putCalls; },
    savedStore: function () {
      return JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8'));
    },
    currentStore: function () { return current; }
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

function getRequest() {
  return new Request('https://example.com/api/working-on', { method: 'GET' });
}

function postRequest(payload) {
  return new Request('https://example.com/api/working-on', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

function entry(overrides) {
  return {
    id: 'e1',
    title: 'Our songs',
    description: 'Dedicate songs to each other.',
    testUrl: 'https://idea-our-songs.charlotte-3ts.pages.dev/',
    status: 'testing',
    addedAt: '2026-12-20T00:20:00+08:00',
    ...(overrides || {})
  };
}

function starterStore() {
  return { entries: [entry(), entry({ id: 'e2', title: 'Second thing', testUrl: 'https://example.com/preview', status: 'done', addedAt: '2026-12-19T10:00:00+08:00' })] };
}

test('GET returns the stored entries with their test links and statuses', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.entries.length, 2);
    assert.equal(json.entries[0].testUrl, 'https://idea-our-songs.charlotte-3ts.pages.dev/');
    assert.equal(json.entries[0].status, 'testing');
    assert.equal(json.entries[1].status, 'done');
    assert.equal(json.sha, 'abc123');
  } finally {
    ctx.restore();
  }
});

test('GET seeds the Our songs preview when the store file does not exist yet', async function () {
  const fetchStub = async function (url, options) {
    return new Response(JSON.stringify({ message: 'Not Found' }), {
      status: 404, headers: { 'content-type': 'application/json' }
    });
  };
  const ctx = context(fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.entries.length, 1);
    assert.equal(json.entries[0].title, 'Our songs');
    assert.equal(json.entries[0].testUrl, 'https://idea-our-songs.charlotte-3ts.pages.dev/');
    assert.equal(json.entries[0].status, 'testing');
    assert.equal(json.sha, null);
  } finally {
    ctx.restore();
  }
});

test('Luke can remove an entry, and it is gone from the saved store', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', id: 'e1', by: 'Luke' })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.ok, true);
    assert.equal(json.id, 'e1');
    assert.equal(mock.savedStore().entries.length, 1);
    assert.equal(mock.savedStore().entries[0].id, 'e2');
  } finally {
    ctx.restore();
  }
});

test('removing an entry that is not there is a 404 and saves nothing', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', id: 'nope', by: 'Luke' })
    });
    assert.equal(res.status, 404);
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('Charlotte cannot remove or mark done — only Luke can change the board', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const remove = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', id: 'e1', by: 'Charlotte' })
    });
    assert.equal(remove.status, 403);
    const mark = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'e1', status: 'done', by: 'Charlotte' })
    });
    assert.equal(mark.status, 403);
    const stranger = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', id: 'e1', by: 'Alex' })
    });
    assert.equal(stranger.status, 403);
    // Nothing was saved by any of those.
    assert.equal(mock.putCount(), 0);
    assert.equal(mock.currentStore().entries.length, 2);
  } finally {
    ctx.restore();
  }
});

test('Luke can mark an entry done and back to testing', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const done = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'e1', status: 'done', by: 'Luke' })
    });
    const doneJson = await done.json();
    assert.equal(done.status, 200);
    assert.equal(doneJson.status, 'done');
    assert.equal(mock.savedStore().entries.find(e => e.id === 'e1').status, 'done');

    const back = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'e1', status: 'testing', by: 'Luke' })
    });
    assert.equal(back.status, 200);
    assert.equal(mock.savedStore().entries.find(e => e.id === 'e1').status, 'testing');
  } finally {
    ctx.restore();
  }
});

test('marking an entry with the status it already has saves nothing', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'e1', status: 'testing', by: 'Luke' })
    });
    assert.equal(res.status, 200);
    assert.equal((await res.json()).status, 'testing');
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('set-status rejects a bad status, an unknown entry and an unknown action', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const badStatus = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'e1', status: 'soon', by: 'Luke' })
    });
    assert.equal(badStatus.status, 400);
    const missing = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'set-status', id: 'nope', status: 'done', by: 'Luke' })
    });
    assert.equal(missing.status, 404);
    const unknown = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', title: 'Sneaky', by: 'Luke' })
    });
    assert.equal(unknown.status, 400);
    // None of those saved anything.
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('a damaged store fails loudly instead of being wiped by the next save', async function () {
  const mock = makeFetch({ nope: true });
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 500);
    // The client sees a generic message; the real error is logged
    // server-side instead of leaking GitHub details.
    assert.equal(json.error, 'The list could not load right now');
  } finally {
    ctx.restore();
  }
});

test('an entry that fails validation fails the read instead of being dropped and erased', async function () {
  const badLink = starterStore();
  badLink.entries.push(entry({ id: 'e-bad', testUrl: 'javascript:alert(1)' }));
  const mockLink = makeFetch(badLink);
  const ctxLink = context(mockLink.fetchStub);
  try {
    const res = await onRequestGet({ env: ctxLink.env, request: getRequest() });
    assert.equal(res.status, 500);
    assert.equal((await res.json()).error, 'The list could not load right now');
  } finally {
    ctxLink.restore();
  }

  const badStatus = starterStore();
  badStatus.entries.push(entry({ id: 'e-bad', status: 'soon' }));
  const mockStatus = makeFetch(badStatus);
  const ctxStatus = context(mockStatus.fetchStub);
  try {
    const res = await onRequestGet({ env: ctxStatus.env, request: getRequest() });
    assert.equal(res.status, 500);
  } finally {
    ctxStatus.restore();
  }

  const noLink = starterStore();
  noLink.entries.push(entry({ id: 'e-bad', testUrl: '' }));
  const mockNoLink = makeFetch(noLink);
  const ctxNoLink = context(mockNoLink.fetchStub);
  try {
    const res = await onRequestGet({ env: ctxNoLink.env, request: getRequest() });
    assert.equal(res.status, 500);
  } finally {
    ctxNoLink.restore();
  }
});

test('two entries with the same id fail the read', async function () {
  const dup = starterStore();
  dup.entries.push(entry({ id: 'e1', title: 'Copy?' }));
  const mock = makeFetch(dup);
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 500);
  } finally {
    ctx.restore();
  }
});

test('missing GitHub configuration gives a generic error, not the config detail', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const noConfig = { GITHUB_REPO: '', GITHUB_TOKEN: '', GITHUB_BRANCH: 'main' };
    const getRes = await onRequestGet({ env: noConfig, request: getRequest() });
    assert.equal(getRes.status, 500);
    assert.equal((await getRes.json()).error, 'The list could not load right now');
    const postRes = await onRequestPost({
      env: noConfig,
      request: postRequest({ action: 'remove', id: 'e1', by: 'Luke' })
    });
    assert.equal(postRes.status, 500);
    assert.equal((await postRes.json()).error, 'Could not save — please try again');
  } finally {
    ctx.restore();
  }
});

test('a stale write retries after re-reading, so the other person\'s save survives', async function () {
  let current = starterStore();
  let putCalls = 0;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(current)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    putCalls += 1;
    if (putCalls === 1) {
      // Someone else saved between our read and our write: the PUT
      // is rejected as stale, and the other save lands meanwhile.
      current = {
        entries: [...current.entries, entry({ id: 'e3', title: 'New thing', testUrl: 'https://example.com/new' })]
      };
      return new Response(JSON.stringify({ message: 'sha mismatch' }), {
        status: 409, headers: { 'content-type': 'application/json' }
      });
    }
    const saved = JSON.parse(options.body);
    current = JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8'));
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  const ctx = context(fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', id: 'e1', by: 'Luke' })
    });
    assert.equal(res.status, 200);
    assert.equal(putCalls, 2);
    // Both the remove and the other save survived the clash.
    assert.equal(current.entries.find(e => e.id === 'e1'), undefined);
    assert.equal(current.entries.find(e => e.id === 'e3').title, 'New thing');
  } finally {
    ctx.restore();
  }
});

test('sortEntries puts the newest first and dateless entries last, without mutating', async function () {
  const input = [
    entry({ id: 'old', addedAt: '2026-12-19T10:00:00+08:00' }),
    entry({ id: 'new', addedAt: '2026-12-20T00:20:00+08:00' }),
    entry({ id: 'nodate', addedAt: '' })
  ];
  const sorted = sortEntries(input);
  assert.deepEqual(sorted.map(e => e.id), ['new', 'old', 'nodate']);
  // The input order is untouched.
  assert.deepEqual(input.map(e => e.id), ['old', 'new', 'nodate']);
  assert.deepEqual(sortEntries(null), []);
});

test('statusLabel names the two statuses, and falls back to Testing', async function () {
  assert.equal(statusLabel('testing'), 'Testing');
  assert.equal(statusLabel('done'), 'Done');
  assert.equal(statusLabel('soon'), 'Testing');
  assert.equal(statusLabel(undefined), 'Testing');
});

test('formatAddedDate shows the day-first Perth date', async function () {
  assert.equal(formatAddedDate('2026-12-20T00:20:00+08:00'), '20 Dec 2026');
  assert.equal(formatAddedDate(''), '');
  assert.equal(formatAddedDate('not-a-date'), '');
});
