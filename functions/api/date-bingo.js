// Date bingo — a shared 5×5 card of cute things to do together.
// Tick a square when you've done it; finish a row, column or
// diagonal and the line is claimed for 5 tokens. Either person can
// deal a fresh card when the board is done. Stored in
// data/date-bingo.json on GitHub, the same way our songs are stored
// (see functions/api/our-songs.js). Writes are read-modify-write
// against the GitHub file, so a save retries (re-reading first)
// when someone else saved in the same moment. Identity comes from
// the request body, like every other GitHub-JSON endpoint on this
// site — there is no real auth, so "only the person who ticked a
// square can untick it" is enforced against the name the caller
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
    'User-Agent': 'cf-pages-date-bingo'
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

// 40 things to do together — cheap, close to home, and doable in an
// evening or an afternoon. A card shows 25 of them, so no two cards
// are quite the same. Labels stay short so they fit a bingo cell.
export const SQUARE_POOL = [
  { text: 'Cook dinner together', emoji: '🍳' },
  { text: 'Picnic in the park', emoji: '🧺' },
  { text: 'Watch the sunset', emoji: '🌅' },
  { text: 'Stargazing night', emoji: '✨' },
  { text: 'Movie night', emoji: '🎬' },
  { text: 'Bake cookies', emoji: '🍪' },
  { text: 'Bubble tea run', emoji: '🧋' },
  { text: 'Walk by the river', emoji: '🚶' },
  { text: 'Blanket fort', emoji: '🏰' },
  { text: 'Dance in the kitchen', emoji: '💃' },
  { text: 'Photo walk', emoji: '📸' },
  { text: 'Board game night', emoji: '🎲' },
  { text: 'Make a playlist', emoji: '🎵' },
  { text: 'Ice cream stop', emoji: '🍦' },
  { text: 'Read together', emoji: '📖' },
  { text: 'Draw each other', emoji: '✏️' },
  { text: 'Sunrise breakfast', emoji: '🌞' },
  { text: 'Beach day', emoji: '🏖️' },
  { text: 'Mini golf', emoji: '⛳' },
  { text: 'Thrift shop hunt', emoji: '🛍️' },
  { text: 'Puzzle night', emoji: '🧩' },
  { text: 'Cloud watching', emoji: '☁️' },
  { text: 'Karaoke night', emoji: '🎤' },
  { text: 'Bake a cake', emoji: '🎂' },
  { text: 'Bike ride', emoji: '🚲' },
  { text: 'Feed the ducks', emoji: '🦆' },
  { text: 'Friendship bracelets', emoji: '📿' },
  { text: 'Campfire stories', emoji: '🔥' },
  { text: 'Library trip', emoji: '📚' },
  { text: 'Paint night', emoji: '🎨' },
  { text: 'Farmers market', emoji: '🥕' },
  { text: 'Train ride', emoji: '🚆' },
  { text: 'Bake brownies', emoji: '🍫' },
  { text: 'Hot chocolate', emoji: '☕' },
  { text: 'Silly photo booth', emoji: '🤪' },
  { text: 'Write a letter', emoji: '💌' },
  { text: 'Plant something', emoji: '🌱' },
  { text: 'Learn a dance', emoji: '🕺' },
  { text: 'Swap playlists', emoji: '🔀' },
  { text: 'Midnight snack run', emoji: '🌙' }
];

export const FREE_SQUARE = { text: 'A big hug', emoji: '🤗', free: true };

// The middle square of every card — already ticked, because a hug
// is always done.
export const FREE_INDEX = 12;
export const CARD_SIZE = 25;
export const LINE_TOKENS = 5;

// The 12 winning lines on a 5×5 card: 5 rows, 5 columns,
// 2 diagonals. Keys read "row-2", "col-4", "diag-0" (top-left to
// bottom-right) and "diag-1" (top-right to bottom-left).
export const LINES = [
  { key: 'row-0', cells: [0, 1, 2, 3, 4] },
  { key: 'row-1', cells: [5, 6, 7, 8, 9] },
  { key: 'row-2', cells: [10, 11, 12, 13, 14] },
  { key: 'row-3', cells: [15, 16, 17, 18, 19] },
  { key: 'row-4', cells: [20, 21, 22, 23, 24] },
  { key: 'col-0', cells: [0, 5, 10, 15, 20] },
  { key: 'col-1', cells: [1, 6, 11, 16, 21] },
  { key: 'col-2', cells: [2, 7, 12, 17, 22] },
  { key: 'col-3', cells: [3, 8, 13, 18, 23] },
  { key: 'col-4', cells: [4, 9, 14, 19, 24] },
  { key: 'diag-0', cells: [0, 6, 12, 18, 24] },
  { key: 'diag-1', cells: [4, 8, 12, 16, 20] }
];

// Deal a fresh card: 24 squares drawn from the pool, shuffled, with
// the free square in the middle. `random` is injectable so tests
// can deal a known card.
export function buildCard(random = Math.random) {
  const pool = SQUARE_POOL.slice();
  for (let i = pool.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1));
    const tmp = pool[i];
    pool[i] = pool[j];
    pool[j] = tmp;
  }
  const picked = pool.slice(0, CARD_SIZE - 1).map(function (square) {
    return { text: square.text, emoji: square.emoji, doneBy: '', doneAt: '' };
  });
  picked.splice(FREE_INDEX, 0, {
    text: FREE_SQUARE.text,
    emoji: FREE_SQUARE.emoji,
    free: true,
    doneBy: 'Free',
    doneAt: ''
  });
  return picked;
}

// Which lines are fully ticked on this card? A square counts when
// someone ticked it (doneBy is set) — the free square starts ticked.
export function completedLines(card) {
  if (!Array.isArray(card) || card.length !== CARD_SIZE) return [];
  const done = card.map(function (square) {
    return Boolean(square && square.doneBy);
  });
  return LINES.filter(function (line) {
    return line.cells.every(function (index) { return done[index]; });
  }).map(function (line) { return line.key; });
}

export const MAX_TEXT = 40;

function normalizeSquare(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.text !== 'string') return null;
  const text = cleanText(value.text, MAX_TEXT);
  if (!text) return null;
  const emoji = typeof value.emoji === 'string' ? cleanText(value.emoji, 4) : '';
  // An unticked square stores an empty doneBy — it must stay empty,
  // not become "Unknown", or every square would read as ticked.
  const doneBy = value.doneBy === 'Free'
    ? 'Free'
    : value.doneBy
      ? normalizePerson(value.doneBy)
      : '';
  if (doneBy === 'Unknown') return null;
  return {
    text,
    emoji,
    ...(value.free === true ? { free: true } : {}),
    doneBy,
    doneAt: typeof value.doneAt === 'string' ? value.doneAt : ''
  };
}

export function normalizeStore(data) {
  const rawCard = Array.isArray(data.card) ? data.card : [];
  const card = rawCard.map(normalizeSquare).filter(Boolean);
  // A square that fails validation is not silently dropped: the
  // next save would erase it for good, so fail loudly instead.
  if (card.length !== rawCard.length) {
    throw new Error(`${STORE_PATH} has ${rawCard.length - card.length} square(s) that could not be read — fix the file instead of saving over it`);
  }
  if (card.length !== 0 && card.length !== CARD_SIZE) {
    throw new Error(`${STORE_PATH} has ${card.length} squares, not ${CARD_SIZE} — fix the file instead of saving over it`);
  }
  if (card.length === CARD_SIZE) {
    const free = card[FREE_INDEX];
    if (!free.free || free.doneBy !== 'Free') {
      throw new Error(`${STORE_PATH} has no free square in the middle — fix the file instead of saving over it`);
    }
    const seen = new Set();
    for (const square of card) {
      if (square.free) continue;
      if (seen.has(square.text)) {
        throw new Error(`${STORE_PATH} has two squares saying "${square.text}" — fix the file instead of saving over it`);
      }
      seen.add(square.text);
    }
  }
  const rawClaimed = Array.isArray(data.claimed) ? data.claimed : [];
  const knownKeys = new Set(LINES.map(function (line) { return line.key; }));
  const claimed = rawClaimed.filter(function (key) { return knownKeys.has(key); });
  if (claimed.length !== rawClaimed.length) {
    throw new Error(`${STORE_PATH} has a claimed line that is not a real line — fix the file instead of saving over it`);
  }
  if (new Set(claimed).size !== claimed.length) {
    throw new Error(`${STORE_PATH} claims a line twice — fix the file instead of saving over it`);
  }
  const cardsPlayed = Number.isInteger(data.cardsPlayed) && data.cardsPlayed >= 0
    ? data.cardsPlayed
    : 0;
  return { card, claimed, cardsPlayed };
}

const STORE_PATH = 'data/date-bingo.json';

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
    console.warn(`date-bingo: ${STORE_PATH} not found on ${branch} — starting empty; check the repo, token and branch if the card should not be empty`);
    // No store file yet — start empty. It is only saved when the
    // first card is dealt, so a read alone never creates it.
    return { card: [], claimed: [], cardsPlayed: 0, sha: null };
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
  // would let the next save wipe the card.
  if (!data || typeof data !== 'object' || !Array.isArray(data.card)) {
    throw new Error(`${STORE_PATH} is damaged — it has no card list`);
  }
  return { ...normalizeStore(data), sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({
    card: store.card,
    claimed: store.claimed,
    cardsPlayed: store.cardsPlayed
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

function validIndex(value) {
  return Number.isInteger(value) && value >= 0 && value < CARD_SIZE;
}

// The page sends the cardsPlayed value it is showing with every
// write. If the partner dealt a fresh card while this page was
// open, the numbers disagree and the write is refused — otherwise
// a tap would land on whatever square now sits at that index, or
// a stale "deal" would wipe the partner's newer card and ticks.
// A mismatch is a 409: the page reloads and tries again.
function requireCurrentCard(store, body) {
  if (!Number.isInteger(body.cardsPlayed) || body.cardsPlayed !== store.cardsPlayed) {
    fail(409, 'The card changed — please reload and try again');
  }
}
export function applyAction(store, body) {
  const action = body.action || '';

  // Either person can tick a square they have done together.
  if (action === 'tick') {
    requireCurrentCard(store, body);
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    if (!store.card.length) fail(400, 'Deal a card first');
    if (!validIndex(body.index)) fail(400, 'That square is not on the card');
    const square = store.card[body.index];
    if (square.doneBy) fail(400, 'That square is already ticked');
    square.doneBy = by;
    square.doneAt = new Date().toISOString();
    // A finished line pays 5 tokens, once — the line is claimed
    // here, and the page awards the tokens for the lines this
    // tick completed.
    const done = completedLines(store.card);
    const newLines = done.filter(function (key) { return !store.claimed.includes(key); });
    store.claimed.push(...newLines);
    return {
      message: `Date bingo: ${by} ticked "${oneLine(square.text)}"`,
      result: { card: store.card, claimed: store.claimed, newLines },
      changed: true
    };
  }

  // Only the person who ticked a square can untick it; the free
  // square stays ticked. A claimed line stays claimed even if a
  // square in it is unticked later — the tokens were already paid.
  if (action === 'untick') {
    requireCurrentCard(store, body);
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    if (!store.card.length) fail(400, 'Deal a card first');
    if (!validIndex(body.index)) fail(400, 'That square is not on the card');
    const square = store.card[body.index];
    if (square.free) fail(400, 'The free square stays ticked');
    if (!square.doneBy) fail(400, 'That square is not ticked');
    if (square.doneBy !== by) fail(400, 'Only the person who ticked it can untick it');
    square.doneBy = '';
    square.doneAt = '';
    return {
      message: `Date bingo: ${by} unticked "${oneLine(square.text)}"`,
      result: { card: store.card, claimed: store.claimed, newLines: [] },
      changed: true
    };
  }

  // Either person can deal a fresh card. The old card's ticks go
  // with it — the page asks first, because there is no undo.
  if (action === 'new-card') {
    requireCurrentCard(store, body);
    const by = normalizePerson(body.by);
    if (by === 'Unknown') fail(400, 'A known person is required');
    store.card = buildCard();
    store.claimed = [];
    store.cardsPlayed = (store.cardsPlayed || 0) + 1;
    return {
      message: `Date bingo: ${by} dealt a fresh card`,
      result: { card: store.card, claimed: store.claimed, newLines: [] },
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
        card: [],
        claimed: [],
        cardsPlayed: 0,
        error: 'The bingo card could not load right now'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ card: store.card, claimed: store.claimed, cardsPlayed: store.cardsPlayed, sha: store.sha });
  } catch (e) {
    console.error('date-bingo GET failed:', e);
    return jsonResponse({
      card: [],
      claimed: [],
      cardsPlayed: 0,
      error: 'The bingo card could not load right now'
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
          cardsPlayed: store.cardsPlayed,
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
    console.error('date-bingo POST failed:', e);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
