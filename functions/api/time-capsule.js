// Time capsule — little notes sealed until a date you pick. Write
// one for the other person, choose the day it opens, and it stays
// locked until then: sealed capsules show only who sealed them and
// when they open, never the note inside. Stored in
// data/time-capsule.json on GitHub, the same way reasons jar is
// stored (see functions/api/reasons-jar.js). Writes are
// read-modify-write against the GitHub file, so a save retries
// (re-reading first) when someone else saved in the same moment.
// Identity comes from the request body, like every other GitHub-JSON
// endpoint on this site — there is no real auth, so "only the person
// who sealed it can take it back" is enforced against the name the
// caller sends, not a verified login. The store file itself is
// public (the repo is public and Pages serves data/), the same as
// the bucket list and wishlist stores.
//
// A capsule opens on its opensAt date. Whether a capsule is open
// depends on whose "today" you ask — Perth is up to 8 hours ahead
// of the server's UTC clock — so the server works out "today" in
// Australia/Perth (see perthDateKey) and blanks the message of
// every capsule that has not opened yet, in every response. The
// saved file keeps the full text, and the page never sees a sealed
// note's words — hiding them in the page alone would still leave
// them readable in the network tab. What the server cannot hide is
// the file itself: data/time-capsule.json is public in the repo,
// like every other store on this site, so a sealed note is hidden
// from the site, not from the repo.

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
    'User-Agent': 'cf-pages-time-capsule'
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

export function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

export const MAX_TITLE = 80;
export const MAX_MESSAGE = 500;
export const MAX_CAPSULES = 50;
export const MIN_YEAR = 2026;
export const MAX_YEAR = 2032;

// The capsule starts with two notes already sealed, so there is
// something waiting to open from the first visit: one from Luke
// for their second anniversary, one from Charlotte for Luke's
// sixteenth birthday. Seed capsules carry a sealer, so their
// owner can still take them back like any other.
export const SEED_CAPSULES = [
  {
    id: 'seed-anniversary',
    title: 'Two years of us',
    message: 'Two years ago today, everything changed for the better. I sealed this one thinking about our first year and our second — and about all the ones still to come.',
    from: 'Luke',
    createdAt: '2026-12-26T00:00:00+08:00',
    opensAt: '2027-02-11'
  },
  {
    id: 'seed-birthday',
    title: 'Happy 16th',
    message: 'Sixteen! I hope your day is as good as you are. I sealed this months ago, just so you would have something waiting for you today.',
    from: 'Charlotte',
    createdAt: '2026-12-26T00:00:00+08:00',
    opensAt: '2027-07-21'
  }
];

export const SEED_COUNT = SEED_CAPSULES.length;

function seededCapsules() {
  return SEED_CAPSULES.map(function (capsule) {
    return { ...capsule };
  });
}

// Is this a real calendar date in YYYY-MM-DD form? The round-trip
// through the Date constructor catches impossible days like
// 2027-02-30, which a regex alone would let through.
export function isRealDate(value) {
  if (typeof value !== 'string') return false;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const year = Number(value.slice(0, 4));
  const month = Number(value.slice(5, 7));
  const day = Number(value.slice(8, 10));
  if (year < MIN_YEAR || year > MAX_YEAR) return false;
  if (month < 1 || month > 12 || day < 1 || day > 31) return false;
  const date = new Date(Date.UTC(year, month - 1, day));
  return date.getUTCFullYear() === year
    && date.getUTCMonth() === month - 1
    && date.getUTCDate() === day;
}

// Today's date in Australia/Perth, as YYYY-MM-DD. The server
// runs on UTC, which is still yesterday in Perth until 8 am —
// checking against UTC would accept yesterday's Perth date as a
// future one, so every date decision here uses Perth time.
export function perthDateKey(date) {
  const d = date || new Date();
  const parts = new Intl.DateTimeFormat('en-AU', {
    timeZone: 'Australia/Perth',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).formatToParts(d);
  const out = {};
  parts.forEach(function (p) { out[p.type] = p.value; });
  return out.year + '-' + out.month + '-' + out.day;
}

// What the API sends back: the same capsules, but a note that has
// not opened yet carries an empty message. The copy keeps the
// saved file untouched, and an opened note still carries its text.
export function publicCapsules(capsules, todayKey) {
  const today = todayKey || perthDateKey();
  return capsules.map(function (capsule) {
    if (capsule.opensAt > today) return { ...capsule, message: '' };
    return { ...capsule };
  });
}

function normalizeCapsule(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !value.id) return null;
  // Text fields must arrive as text: a non-string would otherwise
  // be coerced ("[object Object]") and stored. Over-length values
  // are rejected, not truncated — a cut message would not be the
  // message that was sealed.
  if (typeof value.title !== 'string') return null;
  const title = value.title.trim();
  if ([...title].length > MAX_TITLE) return null;
  if (typeof value.message !== 'string') return null;
  const message = value.message.trim();
  if (!message || [...message].length > MAX_MESSAGE) return null;
  const from = normalizePerson(value.from);
  if (from === 'Unknown') return null;
  if (!isRealDate(value.opensAt)) return null;
  return {
    id: value.id,
    title,
    message,
    from,
    createdAt: typeof value.createdAt === 'string' ? value.createdAt : '',
    opensAt: value.opensAt
  };
}

export function normalizeStore(data) {
  const rawCapsules = Array.isArray(data.capsules) ? data.capsules : [];
  const capsules = rawCapsules.map(normalizeCapsule).filter(Boolean);
  // A capsule that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (capsules.length !== rawCapsules.length) {
    throw new Error(`${STORE_PATH} has ${rawCapsules.length - capsules.length} capsule(s) that could not be read — fix the file instead of saving over it`);
  }
  const seen = new Set();
  for (const capsule of capsules) {
    if (seen.has(capsule.id)) {
      throw new Error(`${STORE_PATH} lists "${capsule.id}" twice — fix the file instead of saving over it`);
    }
    seen.add(capsule.id);
  }
  return { capsules };
}

const STORE_PATH = 'data/time-capsule.json';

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
    console.warn(`time-capsule: ${STORE_PATH} not found on ${branch} — starting from the seed capsules; check the repo, token and branch if the capsule should not be empty`);
    // No store file yet — start from the seed capsules. They are
    // only saved when the first capsule is added or removed, so a
    // read alone never creates the file.
    return { capsules: seededCapsules(), sha: null };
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
  // would let the next save wipe the capsule.
  if (!data || typeof data !== 'object' || !Array.isArray(data.capsules)) {
    throw new Error(`${STORE_PATH} is damaged — it has no capsule list`);
  }
  const store = normalizeStore(data);
  return { ...store, sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({
    capsules: store.capsules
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

function findCapsule(store, id) {
  if (typeof id !== 'string') return null;
  return store.capsules.find(function (capsule) { return capsule.id === id; }) || null;
}

function newCapsuleId() {
  return 't-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 8);
}

export function applyAction(store, body) {
  const action = body.action || '';

  // Either person can seal a note — it goes at the end, after the
  // ones already waiting to open.
  if (action === 'add') {
    const by = normalizePerson(body.from);
    if (by === 'Unknown') fail(400, 'A known person is required');
    // Text must arrive as text, and an over-length message is
    // rejected, not truncated — see normalizeCapsule.
    if (typeof body.message !== 'string') fail(400, 'A capsule needs a note inside');
    const message = body.message.trim();
    // A note of only invisible characters looks empty once opened.
    if (!message.replace(/[\u200B-\u200D\uFEFF]/g, '')) fail(400, 'A capsule needs a note inside');
    if ([...message].length > MAX_MESSAGE) fail(400, 'Keep the note under 500 characters');
    if (body.title != null && typeof body.title !== 'string') fail(400, 'That title is not text');
    const title = (body.title || '').trim();
    if ([...title].length > MAX_TITLE) fail(400, 'Keep the title under 80 characters');
    if (!isRealDate(body.opensAt)) {
      // A date past the last year gets its own message instead of
      // the generic "real date" one.
      const year = Number(String(body.opensAt || '').slice(0, 4));
      if (/^\d{4}-\d{2}-\d{2}$/.test(body.opensAt || '') && year > MAX_YEAR) fail(400, 'Pick a date before 2033');
      fail(400, 'Pick a real date for it to open');
    }
    if (body.opensAt <= perthDateKey()) fail(400, 'That day has already passed — pick a future date');
    if (store.capsules.length >= MAX_CAPSULES) fail(400, 'The capsule is full (50 notes) — take one out first');
    const capsule = {
      id: newCapsuleId(),
      title,
      message,
      from: by,
      createdAt: new Date().toISOString(),
      opensAt: body.opensAt
    };
    store.capsules.push(capsule);
    return {
      message: `Time capsule: ${by} sealed a note for ${body.opensAt}`,
      result: { capsules: store.capsules },
      changed: true
    };
  }

  // Only the person who sealed a note can take it back out —
  // sealed or already opened, a note is theirs to withdraw.
  if (action === 'remove') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    const capsule = findCapsule(store, body.id);
    if (!capsule) fail(400, 'That note is not in the capsule');
    if (capsule.from !== by) fail(400, 'Only the person who sealed it can take it back');
    store.capsules = store.capsules.filter(function (c) { return c.id !== capsule.id; });
    return {
      message: `Time capsule: ${by} took back a note for ${capsule.opensAt}`,
      result: { capsules: store.capsules },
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
        capsules: [],
        count: 0,
        error: 'The capsule could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({
      capsules: publicCapsules(store.capsules),
      count: store.capsules.length,
      sha: store.sha
    });
  } catch (e) {
    console.error('time-capsule GET failed:', e);
    return jsonResponse({
      capsules: [],
      count: 0,
      error: 'The capsule could not load right now'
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
    // JSON is refused before it is read. The media type itself must
    // be JSON — a header that merely contains the words (for
    // example text/plain with a JSON-looking parameter) is not.
    const contentType = (request.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
    if (contentType !== 'application/json') {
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
        // The save keeps the full text; the reply blanks sealed
        // notes, like GET does.
        return jsonResponse({
          ok: true,
          sha,
          capsules: publicCapsules(outcome.result.capsules)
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
    console.error('time-capsule POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
