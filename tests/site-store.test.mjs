import test from 'node:test';
import assert from 'node:assert/strict';
import { readStore, writeStore, hasSiteDb } from '../functions/api/_site-store.js';

function b64(text) {
  return Buffer.from(text, 'utf8').toString('base64');
}

// GitHub stub: GET returns the file (or 404), PUT records the save.
function makeFetch(initialStore, { notFound = false } = {}) {
  let saved = null;
  let putCalls = 0;
  const fetchStub = async function (url, options) {
    const method = (options && options.method) || 'GET';
    if (method === 'GET') {
      if (notFound) return new Response('{}', { status: 404, headers: { 'content-type': 'application/json' } });
      return new Response(JSON.stringify({
        content: b64(JSON.stringify(initialStore)),
        sha: 'abc123'
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    putCalls++;
    saved = JSON.parse(options.body);
    return new Response(JSON.stringify({ content: { sha: 'newsha' } }), {
      status: 200, headers: { 'content-type': 'application/json' }
    });
  };
  return {
    fetchStub,
    putCalls: () => putCalls,
    savedStore: () => (saved ? JSON.parse(Buffer.from(saved.content, 'base64').toString('utf8')) : null)
  };
}

function context(stub, envOverrides = {}) {
  const realFetch = globalThis.fetch;
  globalThis.fetch = stub;
  return {
    env: { GITHUB_REPO: 'DinoLL288/Charlotte-', GITHUB_TOKEN: 'test-token', GITHUB_BRANCH: 'main', ...envOverrides },
    restore: function () { globalThis.fetch = realFetch; }
  };
}

// A tiny in-memory D1 stand-in for the site_data table: one row per
// store key, version-checked updates, and a hook that lets the other
// person's save land in between our read and our write.
class FakeD1 {
  constructor() {
    this.tableExists = false;
    this.rows = new Map();
    this.partner = null;
    this._partnerApplied = false;
  }

  prepare(sql) {
    const self = this;
    const stmt = {
      _args: [],
      bind: function (...args) { stmt._args = args; return stmt; },
      first: async function () {
        if (!self.tableExists) throw new Error('no such table: site_data');
        if (/SELECT/i.test(sql)) {
          const row = self.rows.get(stmt._args[0]);
          return row ? { data: row.data, version: row.version } : null;
        }
        return null;
      },
      run: async function () {
        if (/CREATE TABLE/i.test(sql)) {
          self.tableExists = true;
          return { meta: { changes: 0 } };
        }
        if (!self.tableExists) throw new Error('no such table: site_data');
        if (/INSERT/i.test(sql)) {
          const [key, data] = stmt._args;
          if (self.rows.has(key)) throw new Error('UNIQUE constraint failed: site_data.key');
          self.rows.set(key, { data, version: 0 });
          return { meta: { changes: 1 } };
        }
        if (/UPDATE/i.test(sql)) {
          if (self.partner && !self._partnerApplied) {
            self._partnerApplied = true;
            const current = self.rows.get(self.partner.key);
            if (current) {
              self.rows.set(self.partner.key, { data: self.partner.data, version: current.version + 1 });
            }
          }
          const [data, key, version] = stmt._args;
          const row = self.rows.get(key);
          if (!row || row.version !== version) return { meta: { changes: 0 } };
          self.rows.set(key, { data, version: version + 1 });
          return { meta: { changes: 1 } };
        }
        return { meta: { changes: 0 } };
      }
    };
    return stmt;
  }
}

test('no SITE_DB: reads the GitHub file and writes back to it', async () => {
  const made = makeFetch({ items: [{ id: 'a', text: 'x' }] });
  const ctx = context(made.fetchStub);
  try {
    const store = await readStore(ctx, 'wishlist', 'data/wishlist.json', { items: [] });
    assert.deepEqual(store.items, [{ id: 'a', text: 'x' }]);
    assert.equal(store.sha, 'abc123');
    assert.equal(store.version, null);
    const saved = await writeStore(ctx, 'wishlist', 'data/wishlist.json', { items: [{ id: 'b', text: 'y' }], sha: 'abc123', version: null }, 'Add to wishlist: y');
    assert.deepEqual(saved, { sha: 'newsha', version: null });
    assert.equal(made.putCalls(), 1);
    // sha and version are never stored in the file itself.
    assert.deepEqual(Object.keys(made.savedStore()), ['items']);
  } finally { ctx.restore(); }
});

test('no SITE_DB and no GitHub config: reads return the empty store', async () => {
  const made = makeFetch({ items: [] });
  const ctx = context(made.fetchStub, { GITHUB_REPO: '', GITHUB_TOKEN: '' });
  try {
    assert.equal(hasSiteDb(ctx), false);
    const store = await readStore(ctx, 'wishlist', 'data/wishlist.json', { items: [] });
    assert.deepEqual(store.items, []);
    assert.equal(store.sha, null);
  } finally { ctx.restore(); }
});

test('D1: reads an existing row with its version', async () => {
  const fake = new FakeD1();
  fake.tableExists = true;
  fake.rows.set('journal', { data: JSON.stringify({ entries: [{ id: 'e1' }] }), version: 4 });
  const made = makeFetch({ entries: [] });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    assert.equal(hasSiteDb(ctx), true);
    const store = await readStore(ctx, 'journal', 'data/journal.json', { entries: [] });
    assert.deepEqual(store.entries, [{ id: 'e1' }]);
    assert.equal(store.version, 4);
    assert.equal(store.sha, null);
    assert.equal(made.putCalls(), 0);
  } finally { ctx.restore(); }
});

test('D1: first use seeds the row from the GitHub file', async () => {
  const fake = new FakeD1();
  const made = makeFetch({ entries: [{ id: 'e1' }, { id: 'e2' }] });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    const store = await readStore(ctx, 'journal', 'data/journal.json', { entries: [] });
    assert.deepEqual(store.entries.map(e => e.id), ['e1', 'e2']);
    assert.equal(store.version, 0);
    assert.equal(fake.tableExists, true);
    assert.equal(JSON.parse(fake.rows.get('journal').data).entries.length, 2);
    assert.equal(made.putCalls(), 0);
  } finally { ctx.restore(); }
});

test('D1: first use with a missing GitHub file starts empty', async () => {
  const fake = new FakeD1();
  const made = makeFetch({ items: [] }, { notFound: true });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    const store = await readStore(ctx, 'bucket-list', 'data/bucket-list.json', { items: [] });
    assert.deepEqual(store.items, []);
    assert.equal(store.version, 0);
    assert.equal(JSON.parse(fake.rows.get('bucket-list').data).items.length, 0);
  } finally { ctx.restore(); }
});

test('D1: writes bump the version and store only the data', async () => {
  const fake = new FakeD1();
  fake.tableExists = true;
  fake.rows.set('wishlist', { data: JSON.stringify({ items: [] }), version: 2 });
  const made = makeFetch({ items: [] });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    const saved = await writeStore(ctx, 'wishlist', 'data/wishlist.json', { items: [{ id: 'b' }], sha: null, version: 2 }, 'Add to wishlist');
    assert.deepEqual(saved, { sha: null, version: 3 });
    assert.equal(fake.rows.get('wishlist').version, 3);
    assert.deepEqual(JSON.parse(fake.rows.get('wishlist').data), { items: [{ id: 'b' }] });
    assert.equal(made.putCalls(), 0);
  } finally { ctx.restore(); }
});

test('D1: a write that clashes throws a conflict instead of overwriting', async () => {
  const fake = new FakeD1();
  fake.tableExists = true;
  fake.rows.set('journal', { data: JSON.stringify({ entries: [{ id: 'e1' }] }), version: 1 });
  fake.partner = { key: 'journal', data: JSON.stringify({ entries: [{ id: 'e1' }, { id: 'e2' }] }) };
  const made = makeFetch({ entries: [] });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    await assert.rejects(
      writeStore(ctx, 'journal', 'data/journal.json', { entries: [{ id: 'e1' }, { id: 'e3' }], sha: null, version: 1 }, 'Add journal entry'),
      e => e.isConflict === true
    );
    // The partner's entry survived; ours was not written over it.
    assert.deepEqual(JSON.parse(fake.rows.get('journal').data).entries.map(e => e.id), ['e1', 'e2']);
  } finally { ctx.restore(); }
});

test('D1: a second read after a clash sees the other person’s save', async () => {
  const fake = new FakeD1();
  fake.tableExists = true;
  fake.rows.set('journal', { data: JSON.stringify({ entries: [{ id: 'e1' }] }), version: 1 });
  fake.partner = { key: 'journal', data: JSON.stringify({ entries: [{ id: 'e1' }, { id: 'e2' }] }) };
  const made = makeFetch({ entries: [] });
  const ctx = context(made.fetchStub, { SITE_DB: fake });
  try {
    const before = await readStore(ctx, 'journal', 'data/journal.json', { entries: [] });
    assert.equal(before.version, 1);
    await assert.rejects(
      writeStore(ctx, 'journal', 'data/journal.json', { ...before, entries: [...before.entries, { id: 'e3' }] }, 'Add journal entry'),
      e => e.isConflict === true
    );
    const after = await readStore(ctx, 'journal', 'data/journal.json', { entries: [] });
    assert.deepEqual(after.entries.map(e => e.id), ['e1', 'e2']);
    assert.equal(after.version, 2);
    const saved = await writeStore(ctx, 'journal', 'data/journal.json', { ...after, entries: [...after.entries, { id: 'e3' }] }, 'Add journal entry');
    assert.equal(saved.version, 3);
    assert.deepEqual(JSON.parse(fake.rows.get('journal').data).entries.map(e => e.id), ['e1', 'e2', 'e3']);
  } finally { ctx.restore(); }
});
