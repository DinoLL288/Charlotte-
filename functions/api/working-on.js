// Working on — the board of things currently being tested, each with
// its test link, so Charlotte can try what Luke is building before
// it goes live. Stored in data/working-on.json on GitHub, the same
// way the bucket list is stored (see functions/api/bucket-list.js).
// Writes are read-modify-write against the GitHub file, so a save
// retries (re-reading first) when someone else saved in the same
// moment.
//
// Entries are added by Muse, not from this page: whenever Muse hands
// Luke a preview link, Muse also commits the entry to
// data/working-on.json, so it shows up here. This endpoint only
// serves the list and lets Luke remove an entry or mark it done —
// there is deliberately no add action and no add form.

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'content-type': 'application/json',
      'cache-control': 'no-store'
    }
  });
}

function githubHeaders(token) {
  const headers = {
    'Accept': 'application/vnd.github.v3+json',
    'User-Agent': 'cf-pages-working-on'
  };
  if (token) {
    headers['Authorization'] = `Bearer ${token}`;
  }
  return headers;
}

function decodeContent(content) {
  const binary = atob((content || '').replace(/\s/g, ''));
  const bytes = Uint8Array.from(binary, c => c.charCodeAt(0));
  return new TextDecoder().decode(bytes);
}

function encodeContent(text) {
  const bytes = new TextEncoder().encode(text);
  let binary = '';
  for (const byte of bytes) {
    binary += String.fromCharCode(byte);
  }
  return btoa(binary);
}

function newId() {
  return crypto.randomUUID
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

// Slice by code point, so an emoji at the limit is dropped whole
// instead of being cut in half into a replacement character.
function truncate(value, max) {
  const chars = [...String(value || '')];
  return chars.length <= max ? chars.join('') : chars.slice(0, max).join('');
}

function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

function cleanText(value, max) {
  return truncate(String(value || '').trim(), max || 200);
}

const STATUSES = ['testing', 'done'];

// A test link has to be a real http(s) link — every entry on this
// board exists so someone can tap it and try the thing.
function cleanTestUrl(value) {
  if (typeof value !== 'string') return null;
  const url = value.trim().slice(0, 500);
  if (!url) return null;
  let parsed;
  try {
    parsed = new URL(url);
  } catch {
    return null;
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
  return url;
}

function normalizeEntry(value) {
  if (!value || typeof value !== 'object') return null;
  const title = cleanText(value.title, 120);
  if (!title) return null;
  const testUrl = cleanTestUrl(value.testUrl);
  if (!testUrl) return null;
  const status = STATUSES.includes(value.status) ? value.status : null;
  if (!status) return null;
  return {
    id: typeof value.id === 'string' && value.id ? value.id : newId(),
    title,
    description: cleanText(value.description, 300),
    testUrl,
    status,
    addedAt: typeof value.addedAt === 'string' ? value.addedAt : new Date().toISOString()
  };
}

function normalizeStore(data) {
  const rawEntries = Array.isArray(data.entries) ? data.entries : [];
  const entries = rawEntries.map(normalizeEntry).filter(Boolean);
  // An entry that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (entries.length !== rawEntries.length) {
    throw new Error(`${STORE_PATH} has ${rawEntries.length - entries.length} entr${rawEntries.length - entries.length === 1 ? 'y' : 'ies'} that could not be read — fix the file instead of saving over it`);
  }
  // One entry per id — a duplicate id is hand damage, not a second
  // entry, so fail loudly too.
  const seen = new Set();
  for (const entry of entries) {
    if (seen.has(entry.id)) {
      throw new Error(`${STORE_PATH} has two entries with the id ${entry.id} — fix the file instead of saving over it`);
    }
    seen.add(entry.id);
  }
  return { entries };
}

const STORE_PATH = 'data/working-on.json';

// The starter entry, seeded when the store file does not exist yet —
// the same entry committed in data/working-on.json. It is only saved
// when the first change lands, so a read alone never creates the file.
const STARTER_ENTRIES = [
  {
    id: 'seed-our-songs',
    title: 'Our songs',
    description: 'Dedicate songs to each other. Built — waiting for the merge call.',
    testUrl: 'https://idea-our-songs.charlotte-3ts.pages.dev/',
    status: 'testing',
    addedAt: '2026-12-20T00:20:00+08:00'
  }
];

// An expected client error: bad input, or something that is not
// there. The handler returns its status and message as-is.
function fail(status, message) {
  const error = new Error(message);
  error.status = status;
  error.expected = true;
  throw error;
}

async function getStore(context) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  if (!repo || !token) {
    throw new Error('Missing GITHUB_REPO or GITHUB_TOKEN');
  }
  const headers = githubHeaders(token);
  const url = `https://api.github.com/repos/${repo}/contents/${STORE_PATH}?ref=${encodeURIComponent(branch)}`;
  const response = await fetch(url, { headers });
  if (response.status === 404) {
    // No store file yet — start from the starter entry. It is only
    // saved when the first change lands, so a read alone never
    // creates the file.
    return { entries: STARTER_ENTRIES.map(normalizeEntry).filter(Boolean), sha: null };
  }
  if (!response.ok) {
    throw new Error(`GitHub read failed (${response.status})`);
  }
  const json = await response.json();
  if (typeof json.content !== 'string') {
    throw new Error(`Invalid ${STORE_PATH} from GitHub`);
  }
  let data;
  try {
    data = JSON.parse(decodeContent(json.content));
  } catch {
    throw new Error(`Could not parse ${STORE_PATH}`);
  }
  // A damaged file must fail loudly: silently treating it as empty
  // would let the next save wipe the board.
  if (!data || typeof data !== 'object' || !Array.isArray(data.entries)) {
    throw new Error(`${STORE_PATH} is damaged — it has no entries list`);
  }
  return { ...normalizeStore(data), sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({ entries: store.entries }, null, 2));
  const putBody = { message, content, branch };
  if (store.sha) putBody.sha = store.sha;
  const response = await fetch(
    `https://api.github.com/repos/${repo}/contents/${STORE_PATH}`,
    {
      method: 'PUT',
      headers: { ...githubHeaders(token), 'content-type': 'application/json' },
      body: JSON.stringify(putBody)
    }
  );
  const json = await response.json().catch(() => ({}));
  if (!response.ok) {
    const error = new Error(json.message || 'GitHub API error');
    error.status = response.status;
    throw error;
  }
  return json.content?.sha || null;
}

// Apply one action to an already-read store. Throws fail() errors
// for bad input; returns the commit message and result.
function applyAction(store, body) {
  const action = body.action || '';

  // Only Luke changes this board — Charlotte only views it, and
  // entries are added by Muse committing to the store file.
  const by = normalizePerson(body.by);
  if (by !== 'Luke') fail(403, 'Only Luke can change this list');

  if (action === 'remove') {
    const index = store.entries.findIndex(e => e && e.id === body.id);
    if (index === -1) fail(404, 'That entry is not on the board any more');
    const removed = store.entries.splice(index, 1)[0];
    return { message: `Working on: remove ${removed.title}`, result: { id: removed.id }, changed: true };
  }

  if (action === 'set-status') {
    const entry = store.entries.find(e => e && e.id === body.id);
    if (!entry) fail(404, 'That entry is not on the board any more');
    if (!STATUSES.includes(body.status)) fail(400, 'Pick Testing or Done');
    if (entry.status === body.status) {
      // Already there — nothing to save, so no commit lands.
      return { message: '', result: { id: entry.id, status: entry.status }, changed: false };
    }
    entry.status = body.status;
    const done = body.status === 'done' ? 'done' : 'back to testing';
    return { message: `Working on: mark ${entry.title} ${done}`, result: { id: entry.id, status: entry.status }, changed: true };
  }

  fail(400, 'Unknown action');
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({ entries: [], error: 'The list could not load right now' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ entries: store.entries, sha: store.sha });
  } catch (e) {
    console.error('working-on GET failed:', e);
    return jsonResponse({ entries: [], error: 'The list could not load right now' }, 500);
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({ error: 'Could not save — please try again' }, 500);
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

    // Read-modify-write against GitHub: if someone else saved in
    // between, our write is rejected as stale. Re-read and re-apply
    // (up to three tries) instead of failing — retrying only the PUT
    // would erase the other person's save.
    for (let attempt = 1; attempt <= 3; attempt++) {
      const store = await getStore(context);
      const outcome = applyAction(store, body);
      if (!outcome.changed) {
        // Nothing to save — the entry was already in that state.
        return jsonResponse({ ok: true, entries: store.entries, ...outcome.result });
      }
      try {
        const sha = await saveStore(context, store, outcome.message);
        return jsonResponse({ ok: true, entries: store.entries, sha, ...outcome.result });
      } catch (e) {
        const conflict = e.status === 409 || (e.status === 422 && !store.sha);
        if (!conflict || attempt === 3) throw e;
        await new Promise(resolve => setTimeout(resolve, 500 * attempt));
      }
    }
    // Unreachable: the loop either returns or throws.
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  } catch (e) {
    if (e.expected) return jsonResponse({ error: e.message }, e.status);
    console.error('working-on POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
