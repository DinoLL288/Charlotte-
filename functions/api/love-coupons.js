// Love coupons — a little book of promises either of them can
// give each other ("Pick the movie tonight", "Breakfast in bed").
// Either person can add a coupon for the other; only the other
// person can redeem it, and only the person who gave it can remove
// it while it is still unused. Stored in data/love-coupons.json on
// GitHub, the same way photo hunt is stored (see
// functions/api/photo-hunt.js). Writes are read-modify-write
// against the GitHub file, so a save retries (re-reading first)
// when someone else saved in the same moment. Identity comes from
// the request body, like every other GitHub-JSON endpoint on this
// site — there is no real auth, so "only the other person can
// redeem it" is enforced against the name the caller sends, not a
// verified login. The store file itself is public (the repo is
// public and Pages serves data/), the same as the bucket list and
// wishlist stores.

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
    'User-Agent': 'cf-pages-love-coupons'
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
export const MAX_NOTE = 200;
export const MAX_EMOJI = 4;

// The book starts with six promises, three from each of them, so
// there is something to cash in from the first visit.
export const SEED_COUPONS = [
  { id: 'seed-pick-movie', emoji: '🎬', title: 'Pick the movie tonight', note: 'Your choice — no arguments, even if it is a rom-com.', from: 'Luke', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' },
  { id: 'seed-breakfast-bed', emoji: '🥞', title: 'Breakfast in bed', note: 'Pancakes, delivered before you even get up.', from: 'Luke', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' },
  { id: 'seed-long-hug', emoji: '🤗', title: 'A long hug', note: 'A proper one, no letting go early.', from: 'Luke', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' },
  { id: 'seed-car-song', emoji: '🎵', title: 'Choose the song in the car', note: 'Your song, full volume, no skipping.', from: 'Charlotte', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' },
  { id: 'seed-no-dishes', emoji: '🍽️', title: 'No dishes tonight', note: 'Your night off — I will do the washing up.', from: 'Charlotte', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' },
  { id: 'seed-cosy-night', emoji: '🕯️', title: 'A cosy night in', note: 'Blankets, snacks and nowhere to be.', from: 'Charlotte', createdAt: '2026-12-24T00:00:00+08:00', redeemedBy: '', redeemedAt: '' }
];

export const SEED_COUNT = SEED_COUPONS.length;

function seededCoupons() {
  return SEED_COUPONS.map(function (coupon) {
    return { ...coupon };
  });
}

function normalizeCoupon(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !value.id) return null;
  // Text fields must arrive as text: a non-string would otherwise
  // be coerced ("[object Object]") and stored. Over-length values
  // are rejected, not truncated — a truncated emoji can be cut
  // apart mid-sequence, and a cut title would not be the title
  // that was given.
  if (typeof value.title !== 'string') return null;
  const title = value.title.trim();
  if (!title || [...title].length > MAX_TITLE) return null;
  if (value.note != null && typeof value.note !== 'string') return null;
  const note = (value.note || '').trim();
  if ([...note].length > MAX_NOTE) return null;
  if (value.emoji != null && typeof value.emoji !== 'string') return null;
  const emoji = (value.emoji || '').trim();
  if ([...emoji].length > MAX_EMOJI) return null;
  const from = normalizePerson(value.from);
  if (from === 'Unknown') return null;
  // An unredeemed coupon stores an empty redeemedBy — it must stay
  // empty, not become "Unknown", or every coupon would read as used.
  const redeemedBy = value.redeemedBy ? normalizePerson(value.redeemedBy) : '';
  if (redeemedBy === 'Unknown') return null;
  return {
    id: value.id,
    title,
    note,
    emoji,
    from,
    createdAt: typeof value.createdAt === 'string' ? value.createdAt : '',
    redeemedBy,
    redeemedAt: typeof value.redeemedAt === 'string' ? value.redeemedAt : ''
  };
}

export function normalizeStore(data) {
  const rawCoupons = Array.isArray(data.coupons) ? data.coupons : [];
  const coupons = rawCoupons.map(normalizeCoupon).filter(Boolean);
  // A coupon that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (coupons.length !== rawCoupons.length) {
    throw new Error(`${STORE_PATH} has ${rawCoupons.length - coupons.length} coupon(s) that could not be read — fix the file instead of saving over it`);
  }
  const seen = new Set();
  for (const coupon of coupons) {
    if (seen.has(coupon.id)) {
      throw new Error(`${STORE_PATH} lists "${coupon.id}" twice — fix the file instead of saving over it`);
    }
    seen.add(coupon.id);
  }
  return { coupons };
}

const STORE_PATH = 'data/love-coupons.json';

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
    console.warn(`love-coupons: ${STORE_PATH} not found on ${branch} — starting from the seed coupons; check the repo, token and branch if the book should not be empty`);
    // No store file yet — start from the seed coupons. They are
    // only saved when the first coupon is added, redeemed or
    // removed, so a read alone never creates the file.
    return { coupons: seededCoupons(), sha: null };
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
  // would let the next save wipe the book.
  if (!data || typeof data !== 'object' || !Array.isArray(data.coupons)) {
    throw new Error(`${STORE_PATH} is damaged — it has no coupon list`);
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
    coupons: store.coupons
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

function findCoupon(store, id) {
  if (typeof id !== 'string') return null;
  return store.coupons.find(function (coupon) { return coupon.id === id; }) || null;
}

function newCouponId() {
  return 'c-' + Date.now().toString(36) + '-' + Math.random().toString(36).slice(2, 8);
}

export function applyAction(store, body) {
  const action = body.action || '';

  // Either person can add a coupon for the other — it goes at the
  // front, newest first.
  if (action === 'add') {
    const by = normalizePerson(body.from);
    if (by === 'Unknown') fail(400, 'A known person is required');
    // Text fields must arrive as text, and over-length values are
    // rejected, not truncated — see normalizeCoupon.
    if (typeof body.title !== 'string') fail(400, 'A coupon needs a title');
    const title = body.title.trim();
    if (!title) fail(400, 'A coupon needs a title');
    if ([...title].length > MAX_TITLE) fail(400, 'That title is too long');
    if (body.note != null && typeof body.note !== 'string') fail(400, 'That note is not text');
    const note = (body.note || '').trim();
    if ([...note].length > MAX_NOTE) fail(400, 'That note is too long');
    if (body.emoji != null && typeof body.emoji !== 'string') fail(400, 'That picture is not text');
    const emoji = (body.emoji || '').trim() || '🎟️';
    if ([...emoji].length > MAX_EMOJI) fail(400, 'That picture is too long');
    const coupon = {
      id: newCouponId(),
      title,
      note,
      emoji,
      from: by,
      createdAt: new Date().toISOString(),
      redeemedBy: '',
      redeemedAt: ''
    };
    store.coupons.unshift(coupon);
    return {
      message: `Love coupons: ${by} added "${oneLine(title)}"`,
      result: { coupons: store.coupons },
      changed: true
    };
  }

  // Only the other person can cash a coupon in — your own coupons
  // are promises you made, not ones you can spend yourself.
  if (action === 'redeem') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    const coupon = findCoupon(store, body.id);
    if (!coupon) fail(400, 'That coupon is not in the book');
    if (coupon.redeemedBy) fail(400, 'That coupon is already redeemed');
    if (coupon.from === by) fail(400, 'You cannot redeem your own coupon');
    coupon.redeemedBy = by;
    coupon.redeemedAt = new Date().toISOString();
    return {
      message: `Love coupons: ${by} redeemed "${oneLine(coupon.title)}"`,
      result: { coupons: store.coupons },
      changed: true
    };
  }

  // Only the person who gave a coupon can take it back, and only
  // while it is still unused — a redeemed coupon stays as a memory.
  if (action === 'remove') {
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    const coupon = findCoupon(store, body.id);
    if (!coupon) fail(400, 'That coupon is not in the book');
    if (coupon.redeemedBy) fail(400, 'A redeemed coupon stays in the book');
    if (coupon.from !== by) fail(400, 'Only the person who gave it can remove it');
    store.coupons = store.coupons.filter(function (c) { return c.id !== coupon.id; });
    return {
      message: `Love coupons: ${by} removed "${oneLine(coupon.title)}"`,
      result: { coupons: store.coupons },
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
        coupons: [],
        activeCount: 0,
        redeemedCount: 0,
        error: 'The coupons could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({
      coupons: store.coupons,
      activeCount: store.coupons.filter(function (c) { return !c.redeemedBy; }).length,
      redeemedCount: store.coupons.filter(function (c) { return Boolean(c.redeemedBy); }).length,
      sha: store.sha
    });
  } catch (e) {
    console.error('love-coupons GET failed:', e);
    return jsonResponse({
      coupons: [],
      activeCount: 0,
      redeemedCount: 0,
      error: 'The coupons could not load right now'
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
    console.error('love-coupons POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
