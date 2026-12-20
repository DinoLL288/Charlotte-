import test from 'node:test';
import assert from 'node:assert/strict';
import { onRequestGet, onRequestPost } from '../functions/api/sweet-dreams.js';

// The sweet-dreams API talks to GitHub; here fetch is stubbed so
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
    lastPutBody: function () { return saved; }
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

// The handler logs server-side errors; silence them in the tests
// that deliberately cause a 500 so the output stays readable.
function silenceConsoleError() {
  const original = console.error;
  console.error = function () {};
  return function () { console.error = original; };
}

function getRequest() {
  return new Request('https://example.com/api/sweet-dreams', { method: 'GET' });
}

function postRequest(payload) {
  return new Request('https://example.com/api/sweet-dreams', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

function starterStore() {
  return {
    dreams: [
      { id: 'd1', text: 'First dream', feeling: 'sweet', from: 'Luke', at: '2026-12-18T10:00:00.000Z' },
      { id: 'd2', text: 'Second dream', feeling: 'funny', from: 'Charlotte', at: '2026-12-19T10:00:00.000Z' }
    ]
  };
}

test('GET returns the stored dreams', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.dreams.length, 2);
    assert.equal(json.dreams[0].text, 'First dream');
    assert.equal(json.dreams[1].from, 'Charlotte');
    assert.equal(json.sha, 'abc123');
    // A read never writes.
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('GET starts empty when the store file does not exist yet', async function () {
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
    assert.deepEqual(json.dreams, []);
    assert.equal(json.sha, null);
  } finally {
    ctx.restore();
  }
});

test('adding a dream saves it with the dreamer, the feeling and the time', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Charlotte', text: 'New dream', feeling: 'weird' })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.ok, true);
    const saved = mock.savedStore();
    assert.equal(saved.dreams.length, 3);
    const added = saved.dreams[2];
    assert.equal(added.text, 'New dream');
    assert.equal(added.feeling, 'weird');
    assert.equal(added.from, 'Charlotte');
    assert.ok(added.id);
    assert.ok(added.at);
    assert.equal(json.id, added.id);
    assert.equal(json.dream.text, 'New dream');
  } finally {
    ctx.restore();
  }
});

test('adding a dream trims the text', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: '  Spaced dream  ', feeling: 'sweet' })
    });
    assert.equal(res.status, 200);
    const added = mock.savedStore().dreams[2];
    assert.equal(added.text, 'Spaced dream');
  } finally {
    ctx.restore();
  }
});

test('adding a dream rejects missing words, a bad feeling and an unknown person', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const noText = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: '   ', feeling: 'sweet' })
    });
    assert.equal(noText.status, 400);
    const badFeeling = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: 'A dream', feeling: 'happy' })
    });
    assert.equal(badFeeling.status, 400);
    const stranger = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Alex', text: 'A dream', feeling: 'sweet' })
    });
    assert.equal(stranger.status, 400);
    const unknown = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'mystery', by: 'Luke' })
    });
    assert.equal(unknown.status, 400);
    // Nothing above was saved — no PUT landed at all.
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('adding a dream stops at 365 dreams', async function () {
  const many = Array.from({ length: 365 }, (_, i) => ({
    id: 'd-cap-' + i, text: 'Dream ' + i, feeling: 'sweet', from: 'Luke', at: '2026-12-19T00:00:00.000Z'
  }));
  const mock = makeFetch({ dreams: many });
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: 'One too many', feeling: 'sweet' })
    });
    assert.equal(res.status, 400);
    assert.match((await res.json()).error, /365/);
    // The rejected add saved nothing.
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('an over-long dream gets its own error, not the missing-words one', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: 'T'.repeat(501), feeling: 'sweet' })
    });
    assert.equal(res.status, 400);
    assert.match((await res.json()).error, /too long/);
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('removing a dream works for the dreamer, and nobody else can', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', by: 'Charlotte', id: 'd2' })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.ok, true);
    assert.deepEqual(mock.savedStore().dreams.map(d => d.id), ['d1']);

    // Luke removes his own dream too — the list is empty now.
    const own = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', by: 'Luke', id: 'd1' })
    });
    assert.equal(own.status, 200);
    assert.deepEqual(mock.savedStore().dreams.map(d => d.id), []);
  } finally {
    ctx.restore();
  }
});

test('removing someone else\'s dream fails, and a missing dream is a 404', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const notYours = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', by: 'Luke', id: 'd2' })
    });
    assert.equal(notYours.status, 400);
    const missing = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', by: 'Luke', id: 'nope' })
    });
    assert.equal(missing.status, 404);
    // Neither failed remove saved anything.
    assert.equal(mock.putCount(), 0);
  } finally {
    ctx.restore();
  }
});

test('a damaged store fails loudly instead of being wiped by the next save', async function () {
  const mock = makeFetch({ nope: true });
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 500);
    // The client sees a generic message; the real error is logged
    // server-side instead of leaking GitHub details.
    assert.equal(json.error, 'The dreams could not load right now');
    // A read never writes.
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});

test('a dream that fails validation fails the read instead of being dropped and erased', async function () {
  const bad = starterStore();
  bad.dreams.push({ id: 'd-bad', text: '', feeling: 'sweet', from: 'Luke', at: '' });
  const mock = makeFetch(bad);
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 500);
    assert.equal((await res.json()).error, 'The dreams could not load right now');
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});

test('two dreams with the same id fail the read', async function () {
  const dup = starterStore();
  dup.dreams.push({ id: 'd1', text: 'Copy', feeling: 'sweet', from: 'Luke', at: '' });
  const mock = makeFetch(dup);
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 500);
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});

test('missing GitHub configuration gives a generic error, not the config detail', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const noConfig = { GITHUB_REPO: '', GITHUB_TOKEN: '', GITHUB_BRANCH: 'main' };
    const getRes = await onRequestGet({ env: noConfig, request: getRequest() });
    assert.equal(getRes.status, 500);
    assert.equal((await getRes.json()).error, 'The dreams could not load right now');
    const postRes = await onRequestPost({
      env: noConfig,
      request: postRequest({ action: 'add', by: 'Luke', text: 'A dream', feeling: 'sweet' })
    });
    assert.equal(postRes.status, 500);
    assert.equal((await postRes.json()).error, 'Could not save — please try again');
  } finally {
    unsilence();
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
        dreams: [...current.dreams, { id: 'd3', text: 'Their dream', feeling: 'funny', from: 'Charlotte', at: '2026-12-19T11:00:00.000Z' }]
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
      request: postRequest({ action: 'add', by: 'Luke', text: 'My dream', feeling: 'sweet' })
    });
    assert.equal(res.status, 200);
    assert.equal(putCalls, 2);
    // Both saves survived the clash.
    assert.deepEqual(current.dreams.map(d => d.text), ['First dream', 'Second dream', 'Their dream', 'My dream']);
  } finally {
    ctx.restore();
  }
});

test('a POST against a damaged store saves nothing', async function () {
  const mock = makeFetch({ nope: true });
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'add', by: 'Luke', text: 'A dream', feeling: 'sweet' })
    });
    assert.equal(res.status, 500);
    // The damaged file is still there, untouched — no PUT landed.
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});

test('a POST against a duplicate-id store saves nothing', async function () {
  const dup = starterStore();
  dup.dreams.push({ id: 'd1', text: 'Copy', feeling: 'sweet', from: 'Luke', at: '' });
  const mock = makeFetch(dup);
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', by: 'Luke', id: 'd1' })
    });
    assert.equal(res.status, 500);
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});

test('an over-long stored dream fails the read instead of being shortened on save', async function () {
  const bad = starterStore();
  bad.dreams.push({ id: 'd-long', text: 'T'.repeat(501), feeling: 'sweet', from: 'Luke', at: '' });
  const mock = makeFetch(bad);
  const ctx = context(mock.fetchStub);
  const unsilence = silenceConsoleError();
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 500);
    assert.equal(mock.putCount(), 0);
  } finally {
    unsilence();
    ctx.restore();
  }
});
