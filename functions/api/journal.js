// Shared journal — a short dated diary Luke and Charlotte both write in.
// The store lives in D1 (see functions/api/_site-store.js); the GitHub
// file data/journal.json is the seed source and the fallback when no
// D1 binding is configured (for example on a preview).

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

const STORE_PATH = 'data/journal.json';
const MAX_ENTRIES = 500;

// Newest first, by createdAt (ISO strings sort correctly). Entries
// without a usable date fall to the end, keeping their stored order.
export function sortEntriesNewestFirst(entries) {
  const list = Array.isArray(entries) ? entries.slice() : [];
  return list.sort((a, b) => {
    const ta = Date.parse((a && a.createdAt) || '');
    const tb = Date.parse((b && b.createdAt) || '');
    if (Number.isNaN(ta) && Number.isNaN(tb)) return 0;
    if (Number.isNaN(ta)) return 1;
    if (Number.isNaN(tb)) return -1;
    return tb - ta;
  });
}

// Only the person who wrote an entry may delete it.
export function isOwnEntry(entry, user) {
  return Boolean(entry && entry.author && user && entry.author === user);
}

async function getStore(context) {
  const store = await readStore(context, 'journal', STORE_PATH, { entries: [] });
  return {
    entries: Array.isArray(store.entries) ? store.entries : [],
    sha: store.sha,
    version: store.version
  };
}

async function saveStore(context, store, message) {
  return writeStore(context, 'journal', STORE_PATH, { entries: store.entries, sha: store.sha, version: store.version }, message);
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ entries: [], error: 'Missing storage configuration' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ entries: sortEntriesNewestFirst(store.entries), sha: store.sha, version: store.version });
  } catch (e) {
    return jsonResponse({ entries: [], error: e.message }, 500);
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
      const entry = body.entry || {};
      const text = String(entry.body || '').trim();
      if (!text) {
        return jsonResponse({ error: 'Write something first' }, 400);
      }
      const title = String(entry.title || '').trim();
      const author = normalizePerson(body.user || body.author || entry.author);
      const createdAt = new Date().toISOString();
      const newEntry = {
        id: newId(),
        title,
        body: text,
        author,
        createdAt
      };
      store.entries = sortEntriesNewestFirst([newEntry, ...store.entries]);
      if (store.entries.length > MAX_ENTRIES) {
        store.entries = store.entries.slice(0, MAX_ENTRIES);
      }
      message = `Add journal entry by ${author}${title ? `: ${title}` : ''}`;
      result = { id: newEntry.id, entry: newEntry };
    } else if (action === 'delete') {
      const user = normalizePerson(body.user);
      const index = store.entries.findIndex(e => e && e.id === body.id);
      if (index === -1) {
        return jsonResponse({ error: 'Entry not found' }, 404);
      }
      if (!isOwnEntry(store.entries[index], user)) {
        return jsonResponse({ error: 'You can only delete your own entries' }, 403);
      }
      const removed = store.entries.splice(index, 1)[0];
      message = `Delete journal entry by ${removed.author}${removed.title ? `: ${removed.title}` : ''}`;
      result = { id: removed.id };
    } else {
      return jsonResponse({ error: 'Unknown action', received: action }, 400);
    }

    const saved = await saveStore(context, store, message);
    return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, entries: sortEntriesNewestFirst(store.entries), ...result });
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
