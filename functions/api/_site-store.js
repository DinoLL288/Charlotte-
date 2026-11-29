// Shared store for the site's saved data — the journal, wishlist,
// calendar, bucket list, and the rest. One D1 table, one row per
// store. The GitHub file stays as the seed source (the first D1 read
// carries the file's contents over) and as the fallback when no D1
// binding is configured (previews). The whiteboard has its own table
// and binding (WHITEBOARD_DB) and is untouched by this helper.
//
// Every store is a plain JSON object (for example { entries: [...] }
// or { events: {...} }); the row's version number plays the same role
// the GitHub file sha used to — a save only lands when the version is
// still the one that was read, so two people saving at once cannot
// silently overwrite each other.

const TABLE = 'site_data';

export function hasSiteDb(context) {
  return Boolean(context && context.env && context.env.SITE_DB);
}

function githubHeaders(token) {
  const headers = {
    'Accept': 'application/vnd.github.v3+json',
    'User-Agent': 'cf-pages-site-store'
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

// --- GitHub file access (seed source + fallback) ---

// Returns { data, sha }; data is null when the file does not exist
// or GitHub is not configured.
async function readRepoFile(context, path) {
  const env = (context && context.env) || {};
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  if (!repo) return { data: null, sha: null };
  const response = await fetch(
    `https://api.github.com/repos/${repo}/contents/${path}?ref=${encodeURIComponent(branch)}`,
    { headers: githubHeaders(token) }
  );
  if (response.status === 404) return { data: null, sha: null };
  if (!response.ok) throw new Error(`GitHub read failed (${response.status})`);
  const json = await response.json();
  if (typeof json.content !== 'string') throw new Error(`Invalid ${path} from GitHub`);
  let data;
  try {
    data = JSON.parse(decodeContent(json.content));
  } catch {
    throw new Error(`Could not parse ${path}`);
  }
  return { data, sha: json.sha };
}

async function writeRepoFile(context, path, data, sha, message) {
  const env = (context && context.env) || {};
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  if (!repo || !token) throw new Error('Missing GITHUB_REPO or GITHUB_TOKEN');
  const putBody = {
    message,
    content: encodeContent(JSON.stringify(data, null, 2)),
    branch
  };
  if (sha) putBody.sha = sha;
  const response = await fetch(
    `https://api.github.com/repos/${repo}/contents/${path}`,
    {
      method: 'PUT',
      headers: { ...githubHeaders(token), 'content-type': 'application/json' },
      body: JSON.stringify(putBody)
    }
  );
  const json = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(json.message || 'GitHub API error');
  return json.content?.sha || null;
}

// --- D1 ---

async function ensureTable(db) {
  await db.prepare(
    `CREATE TABLE IF NOT EXISTS ${TABLE} (
      key TEXT PRIMARY KEY,
      data TEXT NOT NULL DEFAULT '{}',
      version INTEGER NOT NULL DEFAULT 0
    )`
  ).run();
}

async function readStoreD1(context, key, storePath, fallback) {
  const db = context.env.SITE_DB;
  const select = db.prepare(`SELECT data, version FROM ${TABLE} WHERE key = ?`).bind(key);
  let row;
  try {
    row = await select.first();
  } catch (e) {
    // First use: the table does not exist yet.
    if (/no such table/i.test(e.message || '')) {
      await ensureTable(db);
      row = await db.prepare(`SELECT data, version FROM ${TABLE} WHERE key = ?`).bind(key).first();
    } else {
      throw e;
    }
  }
  if (!row) {
    // First use: carry the GitHub file's contents over so the move
    // does not wipe the store. A missing file just starts empty.
    const { data } = await readRepoFile(context, storePath);
    const seeded = data && typeof data === 'object' && !Array.isArray(data) ? data : fallback;
    try {
      await db.prepare(`INSERT INTO ${TABLE} (key, data, version) VALUES (?, ?, 0)`)
        .bind(key, JSON.stringify(seeded)).run();
    } catch {
      // Another request seeded the row a moment before us.
    }
    row = await db.prepare(`SELECT data, version FROM ${TABLE} WHERE key = ?`).bind(key).first();
    if (!row) return { ...fallback, sha: null, version: 0 };
  }
  let parsed = {};
  try {
    parsed = JSON.parse(row.data || '{}');
  } catch {
    parsed = {};
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) parsed = {};
  return { ...fallback, ...parsed, sha: null, version: Number(row.version) || 0 };
}

async function writeStoreD1(context, key, data, version) {
  const db = context.env.SITE_DB;
  const current = typeof version === 'number' ? version : 0;
  const res = await db.prepare(
    `UPDATE ${TABLE} SET data = ?, version = version + 1 WHERE key = ? AND version = ?`
  ).bind(JSON.stringify(data), key, current).run();
  const changed = res && res.meta ? res.meta.changes : 0;
  if (!changed) {
    // The version moved since we read it — the other person's save
    // landed first. Same as a GitHub sha clash: re-read and retry.
    const error = new Error('This changed while saving — please try again');
    error.isConflict = true;
    throw error;
  }
  return current + 1;
}

// Read a store: the parsed JSON object, plus `sha` (GitHub) or
// `version` (D1) for the next save. `fallback` is the empty store
// used when neither D1 nor GitHub has anything yet.
export async function readStore(context, key, storePath, fallback) {
  if (hasSiteDb(context)) return readStoreD1(context, key, storePath, fallback);
  const { data, sha } = await readRepoFile(context, storePath);
  const parsed = data && typeof data === 'object' && !Array.isArray(data) ? data : {};
  return { ...fallback, ...parsed, sha, version: null };
}

// Save a store. `store` is the data object plus the `sha`/`version`
// from the read — those two are stripped before serialising, never
// stored. Returns { sha, version } for the response.
export async function writeStore(context, key, storePath, store, message) {
  const { sha, version, ...data } = store;
  if (hasSiteDb(context)) {
    const newVersion = await writeStoreD1(context, key, data, version);
    return { sha: null, version: newVersion };
  }
  const newSha = await writeRepoFile(context, storePath, data, sha, message);
  return { sha: newSha, version: null };
}
