// Photo hunt — a shared list of 12 cute photo missions to do
// together. Tap a mission when you've done it and it is ticked
// with your name and the date; only the person who ticked a
// mission can untick it. Stored in data/photo-hunt.json on GitHub,
// the same way date bingo is stored (see
// functions/api/date-bingo.js). Writes are read-modify-write
// against the GitHub file, so a save retries (re-reading first)
// when someone else saved in the same moment. Identity comes from
// the request body, like every other GitHub-JSON endpoint on this
// site — there is no real auth, so "only the person who ticked a
// mission can untick it" is enforced against the name the caller
// sends, not a verified login. The store file itself is public
// (the repo is public and Pages serves data/), the same as the
// bucket list and wishlist stores.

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
    'User-Agent': 'cf-pages-photo-hunt'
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

// Slice by code point, so an emoji at the limit is dropped whole
// instead of being cut in half into a replacement character.
function truncate(value, max) {
  const chars = [...String(value || '')];
  return chars.length <= max ? chars.join('') : chars.slice(0, max).join('');
}

function cleanText(value, max) {
  return truncate(String(value || '').trim(), max || 40);
}

export function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

// The 12 missions. The list is fixed — the hunt is the same for
// both of them, and a mission is found by its id, never by its
// position, so a tick can never land on the wrong mission.
export const MISSIONS = [
  { id: 'holding-hands', text: 'Us holding hands', emoji: '🤝' },
  { id: 'sunset', text: 'A sunset together', emoji: '🌅' },
  { id: 'ice-cream', text: 'Sharing an ice cream', emoji: '🍦' },
  { id: 'cute-animal', text: 'A cute animal we spotted', emoji: '🐶' },
  { id: 'made-us-laugh', text: 'Something that made us laugh', emoji: '😂' },
  { id: 'cooked-together', text: 'Something we cooked together', emoji: '🍳' },
  { id: 'flower', text: 'A flower for each other', emoji: '🌸' },
  { id: 'bubble-tea', text: 'Our bubble tea order', emoji: '🧋' },
  { id: 'car-selfie', text: 'A selfie in the car', emoji: '🚗' },
  { id: 'moon', text: 'The moon tonight', emoji: '🌙' },
  { id: 'something-made', text: 'Something we made', emoji: '🎨' },
  { id: 'little-note', text: 'A note we wrote each other', emoji: '💌' }
];

export const MISSION_COUNT = MISSIONS.length;

// The hunt as it starts: every mission unticked. The store file
// is committed with this list, but getStore builds it again when
// the file is missing or empty, so a deleted file can never leave
// the hunt with nothing to tap.
function seededMissions() {
  return MISSIONS.map(function (mission) {
    return { id: mission.id, text: mission.text, emoji: mission.emoji, doneBy: '', doneAt: '' };
  });
}

const KNOWN_IDS = new Set(MISSIONS.map(function (mission) { return mission.id; }));

export const MAX_TEXT = 40;

function normalizeMission(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !KNOWN_IDS.has(value.id)) return null;
  if (typeof value.text !== 'string') return null;
  const text = cleanText(value.text, MAX_TEXT);
  if (!text) return null;
  const emoji = typeof value.emoji === 'string' ? cleanText(value.emoji, 4) : '';
  // An unticked mission stores an empty doneBy — it must stay empty,
  // not become "Unknown", or every mission would read as ticked.
  const doneBy = value.doneBy ? normalizePerson(value.doneBy) : '';
  if (doneBy === 'Unknown') return null;
  return {
    id: value.id,
    text,
    emoji,
    doneBy,
    doneAt: typeof value.doneAt === 'string' ? value.doneAt : ''
  };
}

export function normalizeStore(data) {
  const rawMissions = Array.isArray(data.missions) ? data.missions : [];
  const missions = rawMissions.map(normalizeMission).filter(Boolean);
  // A mission that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (missions.length !== rawMissions.length) {
    throw new Error(`${STORE_PATH} has ${rawMissions.length - missions.length} mission(s) that could not be read — fix the file instead of saving over it`);
  }
  if (missions.length !== 0 && missions.length !== MISSION_COUNT) {
    throw new Error(`${STORE_PATH} has ${missions.length} missions, not ${MISSION_COUNT} — fix the file instead of saving over it`);
  }
  if (missions.length === MISSION_COUNT) {
    const seen = new Set();
    for (const mission of missions) {
      if (seen.has(mission.id)) {
        throw new Error(`${STORE_PATH} lists "${mission.id}" twice — fix the file instead of saving over it`);
      }
      seen.add(mission.id);
    }
    // Twelve unique known ids can only be the whole hunt: there
    // are exactly twelve known ids, so nothing can be missing.
  }
  return { missions };
}

const STORE_PATH = 'data/photo-hunt.json';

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
    console.warn(`photo-hunt: ${STORE_PATH} not found on ${branch} — starting from the mission list; check the repo, token and branch if the hunt should not be empty`);
    // No store file yet — start from the mission list. It is only
    // saved when the first mission is ticked, so a read alone never
    // creates it.
    return { missions: seededMissions(), sha: null };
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
  // would let the next save wipe the hunt.
  if (!data || typeof data !== 'object' || !Array.isArray(data.missions)) {
    throw new Error(`${STORE_PATH} is damaged — it has no mission list`);
  }
  const store = normalizeStore(data);
  // An empty list is not a hunt: the file was emptied, so start
  // again from the mission list instead of a page with nothing to tap.
  if (!store.missions.length) {
    return { missions: seededMissions(), sha: json.sha };
  }
  return { ...store, sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({
    missions: store.missions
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

// Collapse whitespace for commit messages: a label can carry
// newlines when it arrives over the API, and a commit message
// should stay on one line.
function oneLine(value) {
  return String(value || '').replace(/\s+/g, ' ').trim();
}

function findMission(store, id) {
  if (typeof id !== 'string') return null;
  return store.missions.find(function (mission) { return mission.id === id; }) || null;
}

export function applyAction(store, body) {
  const action = body.action || '';

  // Either person can tick a mission they have done together.
  if (action === 'tick') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    if (!store.missions.length) fail(400, 'The hunt has not started yet');
    const mission = findMission(store, body.id);
    if (!mission) fail(400, 'That mission is not on the hunt');
    if (mission.doneBy) fail(400, 'That mission is already done');
    mission.doneBy = by;
    mission.doneAt = new Date().toISOString();
    return {
      message: `Photo hunt: ${by} did "${oneLine(mission.text)}"`,
      result: { missions: store.missions, allDone: store.missions.every(function (m) { return Boolean(m.doneBy); }) },
      changed: true
    };
  }

  // Only the person who ticked a mission can untick it.
  if (action === 'untick') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    if (!store.missions.length) fail(400, 'The hunt has not started yet');
    const mission = findMission(store, body.id);
    if (!mission) fail(400, 'That mission is not on the hunt');
    if (!mission.doneBy) fail(400, 'That mission is not done yet');
    if (mission.doneBy !== by) fail(400, 'Only the person who ticked it can untick it');
    mission.doneBy = '';
    mission.doneAt = '';
    return {
      message: `Photo hunt: ${by} unticked "${oneLine(mission.text)}"`,
      result: { missions: store.missions, allDone: false },
      changed: true
    };
  }

  fail(400, 'Unknown action');
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({
        missions: [],
        doneCount: 0,
        allDone: false,
        error: 'The photo hunt could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({
      missions: store.missions,
      doneCount: store.missions.filter(function (m) { return Boolean(m.doneBy); }).length,
      allDone: store.missions.length === MISSION_COUNT && store.missions.every(function (m) { return Boolean(m.doneBy); }),
      sha: store.sha
    });
  } catch (e) {
    console.error('photo-hunt GET failed:', e);
    return jsonResponse({
      missions: [],
      doneCount: 0,
      allDone: false,
      error: 'The photo hunt could not load right now'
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
    // Only JSON writes: a plain form post from another site can
    // send text/plain without a preflight, so anything that is not
    // JSON is refused before it is read.
    const contentType = request.headers.get('content-type') || '';
    if (!contentType.includes('application/json')) {
      return jsonResponse({ error: 'JSON is required' }, 415);
    }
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
    console.error('photo-hunt POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
