import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { onRequestPost } from '../functions/api/rules.js';

// The rules API talks to GitHub; here fetch is stubbed so the
// handler can be exercised end to end.
function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

function makeFetch(initialStore) {
  let saved = null;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(initialStore)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    saved = JSON.parse(options.body);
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

function postRequest(payload) {
  return new Request('https://example.com/api/rules', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify(payload)
  });
}

// "31/10/2026, 5:13:17 pm" -> epoch ms, treating the wall time as Perth (UTC+8).
const AU_DATE = /^(\d{1,2})\/(\d{1,2})\/(\d{4}), (\d{1,2}):(\d{2}):(\d{2}) (am|pm)$/;
function parseAuDate(text) {
  const m = AU_DATE.exec(text || '');
  if (!m) return null;
  let [, day, month, year, hour, minute, second, meridiem] = m;
  hour = parseInt(hour, 10);
  if (meridiem === 'pm' && hour !== 12) hour += 12;
  if (meridiem === 'am' && hour === 12) hour = 0;
  return Date.UTC(+year, +month - 1, +day, hour, +minute, +second) - 8 * 3600 * 1000;
}

test('new rule is stamped with a day-first Australian date in Perth time', async () => {
  const { fetchStub, savedStore } = makeFetch({ rules: [], boundaries: [] });
  const ctx = context(fetchStub);
  try {
    const before = Date.now();
    const res = await onRequestPost({
      request: postRequest({
        action: 'add', section: 'rules',
        item: { text: 'Test rule', author: 'Luke' },
        currentUser: 'Luke'
      }),
      env: ctx.env
    });
    const after = Date.now();
    assert.equal(res.status, 200);
    const saved = savedStore();
    assert.equal(saved.rules.length, 1);
    const date = saved.rules[0].date;
    // Day first: 31/10/2026, not 10/31/2026. A bare toLocaleString()
    // on Cloudflare's servers stamps the American month-first form.
    assert.match(date, AU_DATE, `date should be day-first Australian, got ${date}`);
    const when = parseAuDate(date);
    assert.ok(when >= before - 2000 && when <= after + 2000,
      `date should be about now in Perth time, got ${date}`);
  } finally {
    ctx.restore();
  }
});

test('stored rules dates are day-first Australian, not month-first', () => {
  const data = JSON.parse(readFileSync(new URL('../data/rules.json', import.meta.url), 'utf8'));
  const dates = [...(data.rules || []), ...(data.boundaries || [])].map((item) => item.date);
  assert.ok(dates.length > 0, 'expected some stored rules or boundaries');
  for (const date of dates) {
    assert.match(date, AU_DATE, `stored date should be day-first Australian, got ${date}`);
  }
  // At least one entry proves day-first: its first number can only be a day.
  assert.ok(dates.some((date) => parseInt(date.split('/')[0], 10) > 12),
    'expected at least one stored date whose first number is a day, not a month');
  // Spot-check the migration of the old US stamps (stored as UTC).
  assert.ok(dates.includes('31/10/2026, 5:13:17 pm'), 'expected 10/31/2026 9:13 AM UTC as 31/10/2026 5:13 pm Perth');
  assert.ok(dates.includes('19/11/2026, 7:43:41 pm'), 'expected 11/19/2026 11:43 AM UTC as 19/11/2026 7:43 pm Perth');
});
