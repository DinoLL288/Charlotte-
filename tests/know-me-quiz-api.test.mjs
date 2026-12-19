import test from 'node:test';
import assert from 'node:assert/strict';
import { onRequestGet, onRequestPost } from '../functions/api/know-me-quiz.js';

// The know-me-quiz API talks to GitHub; here fetch is stubbed so
// the handler can be exercised end to end.
function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

function makeFetch(initialStore) {
  let saved = null;
  let current = initialStore;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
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

function getRequest() {
  return new Request('https://example.com/api/know-me-quiz', { method: 'GET' });
}

function postRequest(payload) {
  return new Request('https://example.com/api/know-me-quiz', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

function starterStore() {
  return {
    questions: [
      { id: 'q1', text: "What is Luke's favourite colour?", options: ['Red', 'Blue', 'Green', 'Purple'], about: 'Luke' },
      { id: 'q2', text: "What is Charlotte's dream pet?", options: ['Dog', 'Cat', 'Rabbit', 'Axolotl'], about: 'Charlotte' }
    ],
    answers: { Luke: { q1: 1 }, Charlotte: {} },
    attempts: []
  };
}

test('GET returns the stored questions, answers and attempts', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(json.questions.length, 2);
    assert.deepEqual(json.answers, { Luke: { q1: 1 }, Charlotte: {} });
    assert.deepEqual(json.attempts, []);
  } finally {
    ctx.restore();
  }
});

test('the about-person sets their own answer, and nobody else can', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', about: 'Charlotte', by: 'Charlotte', id: 'q2', optionIndex: 2 })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.equal(mock.savedStore().answers.Charlotte.q2, 2);
    assert.equal(json.ok, true);

    const sneaky = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', about: 'Charlotte', by: 'Luke', id: 'q2', optionIndex: 0 })
    });
    assert.equal(sneaky.status, 400);
    // The sneaky save did not overwrite the real answer.
    assert.equal(mock.savedStore().answers.Charlotte.q2, 2);
  } finally {
    ctx.restore();
  }
});

test('setting an answer rejects a bad option index and an unknown question', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const badIndex = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', about: 'Luke', by: 'Luke', id: 'q1', optionIndex: 4 })
    });
    assert.equal(badIndex.status, 400);
    const missing = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', about: 'Luke', by: 'Luke', id: 'nope', optionIndex: 0 })
    });
    assert.equal(missing.status, 404);
  } finally {
    ctx.restore();
  }
});

test('adding a question about yourself works, with your answer set; about the other person fails', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({
        action: 'add-question', about: 'Luke', by: 'Luke',
        text: 'What is my dream superpower?', options: ['Fly', 'Invisibility', 'Time travel', 'Talk to animals'],
        optionIndex: 2
      })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    const saved = mock.savedStore();
    assert.equal(saved.questions.length, 3);
    const added = saved.questions[2];
    assert.equal(added.text, 'What is my dream superpower?');
    assert.equal(saved.answers.Luke[added.id], 2);
    assert.equal(json.id, added.id);

    const wrongPerson = await onRequestPost({
      env: ctx.env,
      request: postRequest({
        action: 'add-question', about: 'Charlotte', by: 'Luke',
        text: 'Sneaky?', options: ['A', 'B', 'C', 'D']
      })
    });
    assert.equal(wrongPerson.status, 400);
    const tooFew = await onRequestPost({
      env: ctx.env,
      request: postRequest({
        action: 'add-question', about: 'Luke', by: 'Luke',
        text: 'Too few?', options: ['A', 'B', 'C']
      })
    });
    assert.equal(tooFew.status, 400);
  } finally {
    ctx.restore();
  }
});

test('an attempt is scored server-side against the stored answers, and only answered questions count', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    // Luke's colour answer is stored (Blue, index 1). Charlotte's
    // pet question has no answer yet, so it cannot be asked or scored.
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({
        action: 'attempt', user: 'Charlotte', about: 'Luke',
        picks: { q1: 1, q2: 0 }
      })
    });
    const json = await res.json();
    assert.equal(res.status, 200);
    assert.deepEqual({ score: json.score, total: json.total }, { score: 1, total: 1 });
    const saved = mock.savedStore();
    assert.equal(saved.attempts.length, 1);
    assert.deepEqual(saved.attempts[0], { user: 'Charlotte', about: 'Luke', score: 1, total: 1, at: saved.attempts[0].at });

    // A made-up score in the body is ignored — the server works it out.
    const res2 = await onRequestPost({
      env: ctx.env,
      request: postRequest({
        action: 'attempt', user: 'Charlotte', about: 'Luke',
        picks: { q1: 0 }, score: 99, total: 99
      })
    });
    const json2 = await res2.json();
    assert.deepEqual({ score: json2.score, total: json2.total }, { score: 0, total: 1 });
  } finally {
    ctx.restore();
  }
});

test('an attempt fails when the about-person has not answered anything, and you cannot quiz yourself', async function () {
  const mock = makeFetch(starterStore());
  const ctx = context(mock.fetchStub);
  try {
    const none = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'attempt', user: 'Luke', about: 'Charlotte', picks: { q2: 1 } })
    });
    assert.equal(none.status, 400);
    const self = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'attempt', user: 'Luke', about: 'Luke', picks: { q1: 1 } })
    });
    assert.equal(self.status, 400);
    const unknown = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'mystery', user: 'Luke' })
    });
    assert.equal(unknown.status, 400);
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
    assert.match(json.error, /damaged/);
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
        ...current,
        answers: { Luke: { q1: 1 }, Charlotte: { q2: 3 } }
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
      request: postRequest({ action: 'answer', about: 'Luke', by: 'Luke', id: 'q1', optionIndex: 0 })
    });
    assert.equal(res.status, 200);
    assert.equal(putCalls, 2);
    // Both saves survived the clash.
    assert.equal(current.answers.Luke.q1, 0);
    assert.equal(current.answers.Charlotte.q2, 3);
  } finally {
    ctx.restore();
  }
});
