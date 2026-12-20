// Sweet dreams — the dreams we had last night, written down in the
// morning before they fade: what happened, and how it felt. Stored in
// data/sweet-dreams.json on GitHub, the same way our songs are stored
// (see functions/api/our-songs.js). Writes are read-modify-write
// against the GitHub file, so a save retries (re-reading first) when
// someone else saved in the same moment. Identity comes from the
// request body, like every other GitHub-JSON endpoint on this site —
// there is no real auth, so "only the dreamer can remove one" is
// enforced against the name the caller sends, not a verified login.
// The store file itself is public (the repo is public and Pages
// serves data/), the same as the our-songs and wishlist stores.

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
    'User-Agent': 'cf-pages-sweet-dreams'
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

export const FEELINGS = ['sweet', 'funny', 'weird', 'scary'];

function normalizeFeeling(value) {
  return FEELINGS.includes(value) ? value : null;
}

function cleanText(value, max) {
  return truncate(String(value || '').trim(), max || 500);
}

// A nightly diary fills 100 entries in about three months, so the
// cap is a year of dreams, not a season of them.
export const MAX_DREAMS = 365;
export const MAX_TEXT = 500;

// Would trimming and truncating change this value? An over-long
// stored value is hand damage, not something to quietly shorten
// and save back — see normalizeDream.
function truncates(value, max) {
  return [...String(value || '').trim()].length > max;
}

export function normalizeDream(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !value.id) return null;
  const from = normalizePerson(value.from);
  if (from === 'Unknown') return null;
  if (typeof value.text !== 'string') return null;
  if (truncates(value.text, MAX_TEXT)) return null;
  const text = cleanText(value.text, MAX_TEXT);
  if (!text) return null;
  const feeling = normalizeFeeling(value.feeling);
  if (!feeling) return null;
  return {
    id: value.id,
    text,
    feeling,
    from,
    // A missing or non-string date stays empty — the client shows
    // it as undated. Stamping "now" here would make a hand-edited
    // dream without a date look newest on every read, and the next
    // write would save that invented date for good.
    at: typeof value.at === 'string' ? value.at : ''
  };
}

export function normalizeStore(data) {
  const rawDreams = Array.isArray(data.dreams) ? data.dreams : [];
  const dreams = rawDreams.map(normalizeDream).filter(Boolean);
  // A dream that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (dreams.length !== rawDreams.length) {
    throw new Error(`${STORE_PATH} has ${rawDreams.length - dreams.length} dream(s) that could not be read — fix the file instead of saving over it`);
  }
  // One dream per id — a duplicate id is hand damage, not a
  // second dream, so fail loudly too.
  const seen = new Set();
  for (const dream of dreams) {
    if (seen.has(dream.id)) {
      throw new Error(`${STORE_PATH} has two dreams with the id ${dream.id} — fix the file instead of saving over it`);
    }
    seen.add(dream.id);
  }
  return { dreams };
}

const STORE_PATH = 'data/sweet-dreams.json';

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
  // No-cache: GitHub's contents API can hand back a cached copy
  // right after a PUT, and a stale sha would fail the next write
  // as a conflict even though nothing else changed.
  const response = await fetch(url, { headers: { ...headers, 'cache-control': 'no-cache' } });
  if (response.status === 404) {
    // A 404 also comes back when the token cannot see the repo or
    // the branch is wrong — not only when the file is missing — so
    // log it rather than silently starting from empty.
    console.warn(`sweet-dreams: ${STORE_PATH} not found on ${branch} — starting empty; check the repo, token and branch if the list should not be empty`);
    // No store file yet — start empty. It is only saved when the
    // first dream lands, so a read alone never creates it.
    return { dreams: [], sha: null };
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
  // would let the next save wipe the dreams.
  if (!data || typeof data !== 'object' || !Array.isArray(data.dreams)) {
    throw new Error(`${STORE_PATH} is damaged — it has no dreams list`);
  }
  return { ...normalizeStore(data), sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({
    dreams: store.dreams
  }, null, 2));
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

// Collapse whitespace for commit messages: a dream can carry
// newlines when it arrives over the API, and a commit message
// should stay on one line.
function oneLine(value) {
  return String(value || '').replace(/\s+/g, ' ').trim();
}

// Apply one action to an already-read store. Throws fail() errors
// for bad input; returns the commit message and result.
function applyAction(store, body) {
  const action = body.action || '';

  // Either person can write down a dream they had.
  if (action === 'add') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    // An over-long dream fails normalisation the same way a missing
    // one does — say so plainly instead of claiming the dream has
    // no words. (truncates() trims first, so stray spaces around
    // the text never trigger this.)
    if (typeof body.text === 'string' && body.text.trim() !== '' && truncates(body.text, MAX_TEXT)) {
      fail(400, 'That dream is too long — 500 characters at most');
    }
    const dream = normalizeDream({
      id: newId(),
      text: body.text,
      feeling: body.feeling,
      from: by,
      at: new Date().toISOString()
    });
    if (!dream) fail(400, 'A dream needs some words and a feeling');
    if (store.dreams.length >= MAX_DREAMS) {
      fail(400, `There are already ${MAX_DREAMS} dreams — that is the limit for now`);
    }
    store.dreams.push(dream);
    return { message: `Sweet dreams: ${by} wrote down a ${dream.feeling} dream`, result: { id: dream.id, dream }, changed: true };
  }

  // Only the person who dreamt it can remove it.
  if (action === 'remove') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    const dream = store.dreams.find(d => d && d.id === body.id);
    if (!dream) fail(404, 'Dream not found');
    if (dream.from !== by) fail(400, 'Only the person who dreamt it can remove it');
    store.dreams = store.dreams.filter(d => d.id !== dream.id);
    return { message: `Sweet dreams: ${by} removed a ${oneLine(dream.feeling)} dream`, result: { id: dream.id }, changed: true };
  }

  fail(400, 'Unknown action');
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({
        dreams: [],
        error: 'The dreams could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ dreams: store.dreams, sha: store.sha });
  } catch (e) {
    console.error('sweet-dreams GET failed:', e);
    return jsonResponse({
      dreams: [],
      error: 'The dreams could not load right now'
    }, 500);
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
      try {
        const sha = await saveStore(context, store, outcome.message);
        return jsonResponse({
          ok: true,
          dreams: store.dreams,
          sha,
          ...outcome.result
        });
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
    // Three clashes in a row means someone else really did save at
    // the same moment — say so, instead of a generic failure.
    if (e.status === 409) return jsonResponse({ error: 'Someone saved at the same moment — please try again' }, 409);
    console.error('sweet-dreams POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
