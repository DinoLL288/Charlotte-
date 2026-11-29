// Shared bucket list — things Luke and Charlotte want to do together.
// Stored in D1 (see functions/api/_site-store.js); the GitHub file is
// the seed source and the fallback when no D1 binding is configured.
// Items carry the text, who added it, and the done state (when it was
// ticked off and by whom). Completed items are shown struck through at
// the bottom of the page.

import { readStore, writeStore, hasSiteDb } from './_site-store.js';

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'content-type': 'application/json',
      'cache-control': 'no-store'
    }
  });
}

function newId() {
  return crypto.randomUUID
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

// Keep items tidy: text is required, trimmed, and capped so one long
// paste cannot blow up the store.
function cleanText(value) {
  return String(value || '').trim().slice(0, 200);
}

function normalizeItem(value) {
  if (!value || typeof value !== 'object') return null;
  const text = cleanText(value.text);
  if (!text) return null;
  return {
    id: typeof value.id === 'string' && value.id ? value.id : newId(),
    text,
    addedBy: normalizePerson(value.addedBy),
    addedAt: typeof value.addedAt === 'string' ? value.addedAt : new Date().toISOString(),
    done: value.done === true,
    doneAt: typeof value.doneAt === 'string' ? value.doneAt : null,
    doneBy: normalizePerson(value.doneBy)
  };
}

const STORE_PATH = 'data/bucket-list.json';

async function getStore(context) {
  const store = await readStore(context, 'bucket-list', STORE_PATH, { items: [] });
  const items = Array.isArray(store.items) ? store.items.map(normalizeItem).filter(Boolean) : [];
  return { items, sha: store.sha, version: store.version };
}

async function saveStore(context, store, message) {
  return writeStore(context, 'bucket-list', STORE_PATH, { items: store.items, sha: store.sha, version: store.version }, message);
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ items: [], error: 'Missing storage configuration' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ items: store.items, sha: store.sha, version: store.version });
  } catch (e) {
    return jsonResponse({ items: [], error: e.message }, 500);
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ error: 'Missing storage configuration' }, 500);
    }
    let body;
    try {
      body = await request.json();
    } catch {
      return jsonResponse({ error: 'Invalid JSON request body' }, 400);
    }
    if (!body || typeof body !== 'object' || Array.isArray(body)) {
      return jsonResponse({ error: 'Invalid request body' }, 400);
    }

    const store = await getStore(context);
    const action = body.action || '';
    let message = '';
    let result = {};

    if (action === 'add') {
      const text = cleanText(body.text);
      if (!text) {
        return jsonResponse({ error: 'Write something for the bucket list first' }, 400);
      }
      const item = {
        id: newId(),
        text,
        addedBy: normalizePerson(body.addedBy),
        addedAt: new Date().toISOString(),
        done: false,
        doneAt: null,
        doneBy: 'Unknown'
      };
      store.items.push(item);
      message = `Add to bucket list: ${text}`;
      result = { id: item.id, item };
    } else if (action === 'toggle') {
      const item = store.items.find(v => v && v.id === body.id);
      if (!item) return jsonResponse({ error: 'Bucket list item not found' }, 404);
      item.done = body.done === true;
      if (item.done) {
        item.doneAt = new Date().toISOString();
        item.doneBy = normalizePerson(body.doneBy);
      } else {
        item.doneAt = null;
        item.doneBy = 'Unknown';
      }
      message = `${item.done ? 'Tick off bucket list' : 'Untick bucket list'}: ${item.text}`;
      result = { id: item.id, done: item.done, doneAt: item.doneAt, doneBy: item.doneBy };
    } else if (action === 'remove') {
      const index = store.items.findIndex(v => v && v.id === body.id);
      if (index === -1) return jsonResponse({ error: 'Bucket list item not found' }, 404);
      const removed = store.items.splice(index, 1)[0];
      message = `Remove from bucket list: ${removed.text}`;
      result = { id: removed.id };
    } else {
      return jsonResponse({ error: 'Unknown action', received: action }, 400);
    }

    const saved = await saveStore(context, store, message);
    return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, items: store.items, ...result });
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
