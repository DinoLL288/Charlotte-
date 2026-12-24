// Reasons jar — a jar full of reasons why. Pull one out whenever
// one of you needs a reminder, and add your own reasons so the jar
// grows with the two of you. Stored in data/reasons-jar.json on
// GitHub, the same way love coupons are stored (see
// functions/api/love-coupons.js). Writes are read-modify-write
// against the GitHub file, so a save retries (re-reading first)
// when someone else saved in the same moment. Identity comes from
// the request body, like every other GitHub-JSON endpoint on this
// site — there is no real auth, so "only the person who added it
// can remove it" is enforced against the name the caller sends,
// not a verified login. The store file itself is public (the repo
// is public and Pages serves data/), the same as the bucket list
// and wishlist stores.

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
    'User-Agent': 'cf-pages-reasons-jar'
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

export const MAX_REASON_LENGTH = 120;
export const MAX_CUSTOM_REASONS = 50;

// The jar starts with thirty reasons, so there is always
// something to pull from the first visit. Seed reasons carry no
// adder — they came with the jar, so nobody can take one out.
export const SEED_REASONS = [
  { id: 'seed-1', text: 'Your laugh turns a bad day around.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-2', text: 'The way you get excited about the little things.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-3', text: 'You always save me the last bite. (Most of the time.)', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-4', text: 'Your good-morning texts are the best part of waking up.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-5', text: 'You make boring errands feel like an adventure.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-6', text: 'The way you dance when your favourite song comes on.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-7', text: 'You remember the small things I tell you.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-8', text: 'Your hugs fix things words can’t.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-9', text: 'You cheer the loudest, even for my smallest wins.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-10', text: 'The way your eyes light up when you talk about something you love.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-11', text: 'You make me laugh when I’m trying to be serious.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-12', text: 'You’re the first person I want to tell when something good happens.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-13', text: 'Your terrible jokes. I pretend not to laugh. I always laugh.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-14', text: 'The way you say goodnight, every single night.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-15', text: 'You believe in me even when I don’t believe in myself.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-16', text: 'Sharing snacks with you is my favourite hobby.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-17', text: 'You always know when I need a hug before I do.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-18', text: 'The way you sing along, even when you don’t know the words.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-19', text: 'You make ordinary days feel special just by being in them.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-20', text: 'Your kindness — even to people who don’t deserve it.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-21', text: 'The way you get competitive over the silliest games.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-22', text: 'You listen. Really listen.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-23', text: 'Your sleepy voice in the morning.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-24', text: 'The way you look at me like I’m your favourite person.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-25', text: 'You make me want to be a better person.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-26', text: 'Our inside jokes — nobody else would even get them.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-27', text: 'The way you hold my hand like you never want to let go.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-28', text: 'You turn my worst days into stories we’ll laugh about later.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-29', text: 'Your courage — you face hard things head-on.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' },
  { id: 'seed-30', text: 'Simply put: you’re you. And you’re my favourite.', addedBy: '', addedAt: '2026-12-25T00:00:00+08:00' }
];

export const SEED_COUNT = SEED_REASONS.length;

function seededReasons() {
  return SEED_REASONS.map(function (reason) {
    return { ...reason };
  });
}

function normalizeReason(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !value.id) return null;
  // Text fields must arrive as text: a non-string would otherwise
  // be coerced ("[object Object]") and stored. Over-length values
  // are rejected, not truncated — a truncated emoji can be cut
  // apart mid-sequence, and a cut reason would not be the reason
  // that was given.
  if (typeof value.text !== 'string') return null;
  const text = value.text.trim();
  if (!text || [...text].length > MAX_REASON_LENGTH) return null;
  // A seed reason carries no adder; an added reason must name one
  // of the two of them.
  const addedBy = value.addedBy ? normalizePerson(value.addedBy) : '';
  if (addedBy === 'Unknown') return null;
  return {
    id: value.id,
    text,
    addedBy,
    addedAt: typeof value.addedAt === 'string' ? value.addedAt : ''
  };
}

export function normalizeStore(data) {
  const rawReasons = Array.isArray(data.reasons) ? data.reasons : [];
  const reasons = rawReasons.map(normalizeReason).filter(Boolean);
  // A reason that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (reasons.length !== rawReasons.length) {
    throw new Error(`${STORE_PATH} has ${rawReasons.length - reasons.length} reason(s) that could not be read — fix the file instead of saving over it`);
  }
  const seen = new Set();
  for (const reason of reasons) {
    if (seen.has(reason.id)) {
      throw new Error(`${STORE_PATH} lists "${reason.id}" twice — fix the file instead of saving over it`);
    }
    seen.add(reason.id);
  }
  return { reasons };
}

const STORE_PATH = 'data/reasons-jar.json';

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
    console.warn(`reasons-jar: ${STORE_PATH} not found on ${branch} — starting from the seed reasons; check the repo, token and branch if the jar should not be empty`);
    // No store file yet — start from the seed reasons. They are
    // only saved when the first reason is added or removed, so a
    // read alone never creates the file.
    return { reasons: seededReasons(), sha: null };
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
  // would let the next save wipe the jar.
  if (!data || typeof data !== 'object' || !Array.isArray(data.reasons)) {
    throw new Error(`${STORE_PATH} is damaged — it has no reason list`);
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
    reasons: store.reasons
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

// How two reasons compare for duplicates: same words, whatever the
// spacing or apostrophe style. The stored text stays as typed.
function comparableText(text) {
  return String(text || '').trim().replace(/\s+/g, ' ').replace(/[\u2019\u2018]/g, "'").toLowerCase();
}

// Collapse whitespace for commit messages: a label can carry
// newlines when it arrives over the API, and a commit message
// should stay on one line.
function oneLine(value) {
  return String(value || '').replace(/\s+/g, ' ').trim();
}

function findReason(store, id) {
  if (typeof id !== 'string') return null;
  return store.reasons.find(function (reason) { return reason.id === id; }) || null;
}

function newReasonId() {
  return 'r-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 8);
}

export function applyAction(store, body) {
  const action = body.action || '';

  // Either person can add a reason of their own — it goes at the
  // end, after the thirty the jar came with.
  if (action === 'add') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    // Text must arrive as text, and an over-length reason is
    // rejected, not truncated — see normalizeReason.
    if (typeof body.text !== 'string') fail(400, 'A reason needs some words');
    const text = body.text.trim();
    // A reason of only invisible characters looks empty once shown.
    if (!text.replace(/[\u200B-\u200D\uFEFF]/g, '')) fail(400, 'A reason needs some words');
    if ([...text].length > MAX_REASON_LENGTH) fail(400, 'Keep it under 120 characters');
    if (store.reasons.some(function (reason) { return comparableText(reason.text) === comparableText(text); })) {
      fail(400, 'That reason is already in the jar');
    }
    const addedCount = store.reasons.filter(function (reason) { return Boolean(reason.addedBy); }).length;
    if (addedCount >= MAX_CUSTOM_REASONS) fail(400, 'The jar is full (50 of your own) — take one out first');
    const reason = {
      id: newReasonId(),
      text,
      addedBy: by,
      addedAt: new Date().toISOString()
    };
    store.reasons.push(reason);
    return {
      message: `Reasons jar: ${by} added "${oneLine(text)}"`,
      result: { reasons: store.reasons },
      changed: true
    };
  }

  // Only the person who added a reason can take it back. A seed
  // reason came with the jar, so it stays in.
  if (action === 'remove') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    const reason = findReason(store, body.id);
    if (!reason) fail(400, 'That reason is not in the jar');
    if (!reason.addedBy) fail(400, 'That reason came with the jar');
    if (reason.addedBy !== by) fail(400, 'Only the person who added it can take it back');
    store.reasons = store.reasons.filter(function (r) { return r.id !== reason.id; });
    return {
      message: `Reasons jar: ${by} removed "${oneLine(reason.text)}"`,
      result: { reasons: store.reasons },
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
        reasons: [],
        count: 0,
        error: 'The reasons could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({
      reasons: store.reasons,
      count: store.reasons.length,
      sha: store.sha
    });
  } catch (e) {
    console.error('reasons-jar GET failed:', e);
    return jsonResponse({
      reasons: [],
      count: 0,
      error: 'The reasons could not load right now'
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
    console.error('reasons-jar POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
