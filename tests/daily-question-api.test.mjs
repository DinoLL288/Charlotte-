import test from 'node:test';
import assert from 'node:assert/strict';
import { onRequestGet, onRequestPost } from '../functions/api/daily-questions.js';
import { QUESTIONS, questionForDateKey } from '../assets/js/daily-question.js';

// The daily-questions API talks to GitHub; here fetch is stubbed so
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
  return new Request('https://example.com/api/daily-questions', { method: 'GET' });
}

function postRequest(payload) {
  return new Request('https://example.com/api/daily-questions', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

test('GET returns the stored days with both answers', async function () {
  const store = {
    items: [
      {
        date: '2026-12-16',
        question: QUESTIONS[0],
        answers: [
          { by: 'Luke', text: 'My answer', at: '2026-12-16T00:00:00.000Z' },
          { by: 'Charlotte', text: 'Her answer', at: '2026-12-16T01:00:00.000Z' }
        ]
      }
    ]
  };
  const mock = makeFetch(store);
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.items.length, 1);
    assert.equal(json.items[0].question, QUESTIONS[0]);
    assert.equal(json.items[0].answers.length, 2);
  } finally {
    ctx.restore();
  }
});

test('answer creates the day with the question, then adds the second answer to it', async function () {
  const mock = makeFetch({ items: [] });
  const ctx = context(mock.fetchStub);
  try {
    const first = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', date: '2026-12-16', question: questionForDateKey('2026-12-16'), text: '  My answer  ', answeredBy: 'Luke' })
    });
    assert.equal(first.status, 200);
    let saved = mock.savedStore();
    assert.equal(saved.items.length, 1);
    assert.equal(saved.items[0].date, '2026-12-16');
    assert.equal(saved.items[0].question, QUESTIONS[0]);
    assert.equal(saved.items[0].answers.length, 1);
    assert.equal(saved.items[0].answers[0].text, 'My answer');
    assert.equal(saved.items[0].answers[0].by, 'Luke');

    const second = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', date: '2026-12-16', question: 'A different question?', text: 'Her answer', answeredBy: 'Charlotte' })
    });
    assert.equal(second.status, 200);
    saved = mock.savedStore();
    assert.equal(saved.items.length, 1, 'a second day was created for the same date');
    assert.equal(saved.items[0].question, QUESTIONS[0], 'the day question changed on the second answer');
    assert.equal(saved.items[0].answers.length, 2);
  } finally {
    ctx.restore();
  }
});

test('answering again replaces your own answer and keeps the other one', async function () {
  const store = {
    items: [{
      date: '2026-12-16',
      question: QUESTIONS[0],
      answers: [
        { by: 'Luke', text: 'Old answer', at: '2026-12-16T00:00:00.000Z' },
        { by: 'Charlotte', text: 'Her answer', at: '2026-12-16T01:00:00.000Z' }
      ]
    }]
  };
  const mock = makeFetch(store);
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'answer', date: '2026-12-16', question: QUESTIONS[0], text: 'New answer', answeredBy: 'Luke' })
    });
    assert.equal(res.status, 200);
    const saved = mock.savedStore();
    assert.equal(saved.items[0].answers.length, 2, 'editing added a second answer instead of replacing');
    assert.equal(saved.items[0].answers.find(a => a.by === 'Luke').text, 'New answer');
    assert.equal(saved.items[0].answers.find(a => a.by === 'Charlotte').text, 'Her answer');
  } finally {
    ctx.restore();
  }
});

test('remove deletes only your answer and keeps the day', async function () {
  const store = {
    items: [{
      date: '2026-12-16',
      question: QUESTIONS[0],
      answers: [
        { by: 'Luke', text: 'My answer', at: '2026-12-16T00:00:00.000Z' },
        { by: 'Charlotte', text: 'Her answer', at: '2026-12-16T01:00:00.000Z' }
      ]
    }]
  };
  const mock = makeFetch(store);
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestPost({
      env: ctx.env,
      request: postRequest({ action: 'remove', date: '2026-12-16', answeredBy: 'Luke' })
    });
    assert.equal(res.status, 200);
    const saved = mock.savedStore();
    assert.equal(saved.items.length, 1, 'the day entry was dropped');
    assert.equal(saved.items[0].answers.length, 1);
    assert.equal(saved.items[0].answers[0].by, 'Charlotte');
  } finally {
    ctx.restore();
  }
});

test('bad input is rejected: bad date, unknown person, empty answer, missing question, unknown action', async function () {
  const cases = [
    { payload: { action: 'answer', date: '16/12/2026', question: QUESTIONS[0], text: 'Hi', answeredBy: 'Luke' }, status: 400 },
    { payload: { action: 'answer', date: '2026-12-16', question: QUESTIONS[0], text: 'Hi', answeredBy: 'Nobody' }, status: 400 },
    { payload: { action: 'answer', date: '2026-12-16', question: QUESTIONS[0], text: '   ', answeredBy: 'Luke' }, status: 400 },
    { payload: { action: 'answer', date: '2026-12-16', text: 'Hi', answeredBy: 'Luke' }, status: 400 },
    { payload: { action: 'answer', date: '2026-12-16', question: QUESTIONS[0], answeredBy: 'Luke' }, status: 400 },
    { payload: { action: 'dance', date: '2026-12-16', answeredBy: 'Luke' }, status: 400 },
    { payload: { action: 'remove', date: '2026-12-16', answeredBy: 'Luke' }, status: 404 },
    { payload: { action: 'remove', date: 'bad', answeredBy: 'Luke' }, status: 400 }
  ];
  for (const { payload, status } of cases) {
    const mock = makeFetch({ items: [] });
    const ctx = context(mock.fetchStub);
    try {
      const res = await onRequestPost({ env: ctx.env, request: postRequest(payload) });
      assert.equal(res.status, status, JSON.stringify(payload));
    } finally {
      ctx.restore();
    }
  }
});

test('GET normalises stored days: bad entries dropped, duplicate answers deduped', async function () {
  const store = {
    items: [
      { date: '2026-12-16', question: QUESTIONS[0], answers: [
        { by: 'Luke', text: 'First', at: '2026-12-16T00:00:00.000Z' },
        { by: 'Luke', text: 'Second copy', at: '2026-12-16T01:00:00.000Z' },
        { by: 'Nobody', text: 'Not a person', at: '2026-12-16T02:00:00.000Z' },
        { by: 'Charlotte', text: '   ', at: '2026-12-16T03:00:00.000Z' }
      ] },
      { date: 'not-a-date', question: QUESTIONS[1], answers: [] },
      { date: '2026-12-17', question: '   ', answers: [] },
      null
    ]
  };
  const mock = makeFetch(store);
  const ctx = context(mock.fetchStub);
  try {
    const res = await onRequestGet({ env: ctx.env, request: getRequest() });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.items.length, 1);
    assert.equal(json.items[0].answers.length, 1);
    assert.equal(json.items[0].answers[0].text, 'First');
  } finally {
    ctx.restore();
  }
});

test('GET returns an empty list when the store file does not exist yet', async function () {
  const fetchStub = async function () {
    return new Response(JSON.stringify({ message: 'Not Found' }), { status: 404 });
  };
  const realFetch = globalThis.fetch;
  globalThis.fetch = fetchStub;
  try {
    const res = await onRequestGet({ env: { GITHUB_REPO: 'DinoLL288/Charlotte-', GITHUB_TOKEN: 'test-token' }, request: getRequest() });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.deepEqual(json.items, []);
  } finally {
    globalThis.fetch = realFetch;
  }
});
