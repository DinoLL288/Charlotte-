// Open when… — sealed letters for Charlotte, written by Luke in his own
// words. Letter text lives in D1 (see functions/api/_site-store.js);
// the GitHub file is the seed source and the fallback when no D1
// binding is configured. Only Luke can edit a letter — Charlotte reads
// them. The page falls back to the built-in letters in
// assets/js/open-when-letters.js when this API is unavailable (for
// example on a preview, which has no GitHub secrets).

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

// Split textarea text into paragraphs on blank lines; an array input is
// cleaned the same way. Returns null when there is nothing worth saving:
// no paragraphs, more than 10, or any paragraph over 2000 characters.
export function normalizeBody(input) {
  const parts = Array.isArray(input) ? input : String(input || '').split(/\n\s*\n/);
  const paras = parts
    .map(function (p) { return String(p == null ? '' : p).trim(); })
    .filter(function (p) { return p.length > 0; });
  if (paras.length === 0 || paras.length > 10) return null;
  if (paras.some(function (p) { return p.length > 2000; })) return null;
  return paras;
}

// Pure: returns a new letters array with that letter's body replaced,
// or null when the id is unknown or the body is invalid. The original
// array is never mutated.
export function applyLetterEdit(letters, id, body) {
  const paras = normalizeBody(body);
  if (!paras) return null;
  const index = (letters || []).findIndex(function (l) { return l && l.id === id; });
  if (index === -1) return null;
  const next = letters.slice();
  next[index] = Object.assign({}, letters[index], { body: paras });
  return next;
}

const STORE_PATH = 'data/open-when.json';

async function getStore(context) {
  const store = await readStore(context, 'open-when', STORE_PATH, { letters: [] });
  return {
    letters: Array.isArray(store.letters) ? store.letters : [],
    sha: store.sha,
    version: store.version
  };
}

async function saveStore(context, store, message) {
  return writeStore(context, 'open-when', STORE_PATH, { letters: store.letters, sha: store.sha, version: store.version }, message);
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ letters: [], error: 'Missing storage configuration' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ letters: store.letters, sha: store.sha, version: store.version });
  } catch (e) {
    return jsonResponse({ letters: [], error: e.message }, 500);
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

    const action = body.action || '';
    if (action !== 'edit') {
      return jsonResponse({ error: 'Unknown action', received: action }, 400);
    }

    // These are Luke's letters to Charlotte, in his own words — only he
    // can rewrite them.
    if (body.user !== 'Luke') {
      return jsonResponse({ error: 'Only Luke can edit these letters' }, 403);
    }

    const store = await getStore(context);
    const updated = applyLetterEdit(store.letters, body.id, body.body);
    if (!updated) {
      return jsonResponse({ error: 'Letter not found or message is empty' }, 400);
    }
    store.letters = updated;
    const letter = store.letters.find(function (l) { return l.id === body.id; });
    const saved = await saveStore(context, store, `Edit open-when letter: ${letter ? letter.title : body.id}`);
    return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, id: body.id, letters: store.letters });
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
