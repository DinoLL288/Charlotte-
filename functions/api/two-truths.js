// Two truths & a lie — a little guessing game Luke and Charlotte play
// together. Each of them writes three things about themselves: two
// true, one a fib. The other one reads the three (shuffled, so the
// lie is never in the same spot) and taps the one they think is the
// lie. A right guess earns 3 tokens.
//
// Stored in data/two-truths.json on GitHub, the same way the plant
// and the journal are stored (see functions/api/plant.js).
//
// The lie is hidden from the guesser: a GET made as one of them
// strips the other person's unguessed lie out of the answer, so
// peeking at the network reply cannot spoil the game. (The author
// always sees their own lie — they wrote it.)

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
    'User-Agent': 'cf-pages-two-truths'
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

function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

export function otherUser(user) {
  if (user === 'Luke') return 'Charlotte';
  if (user === 'Charlotte') return 'Luke';
  return null;
}

const STORE_PATH = 'data/two-truths.json';
export const MAX_STATEMENT_LENGTH = 140;
const MAX_GUESSES = 50;
export const CORRECT_GUESS_TOKENS = 3;

export function defaultState() {
  return {
    sets: { Luke: null, Charlotte: null },
    guesses: [],
    score: { Luke: 0, Charlotte: 0 }
  };
}

function isValidOrder(order) {
  return Array.isArray(order) && order.length === 3 &&
    order.slice().sort().join(',') === '0,1,2';
}

// A stored set may be missing fields (older shape, or a hand-edited
// file); fill the gaps so the page never breaks. A set that fails
// validation is dropped, never trusted.
function normalizeSet(raw) {
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
  if (!Array.isArray(raw.statements) || raw.statements.length !== 3) return null;
  const statements = raw.statements.map(s => (typeof s === 'string' ? s.trim() : ''));
  if (statements.some(s => !s || s.length > MAX_STATEMENT_LENGTH)) return null;
  if (new Set(statements.map(s => s.toLowerCase())).size !== 3) return null;
  // lie may be null when the API stripped it for the guesser — the
  // set is still playable, the answer is just hidden.
  if (raw.lie !== null && (!Number.isInteger(raw.lie) || raw.lie < 0 || raw.lie > 2)) return null;
  if (!isValidOrder(raw.order)) return null;
  let guessed = null;
  if (raw.guessed && typeof raw.guessed === 'object' && !Array.isArray(raw.guessed)) {
    const by = normalizePerson(raw.guessed.by);
    const pick = raw.guessed.pick;
    if (by !== 'Unknown' && Number.isInteger(pick) && pick >= 0 && pick <= 2 &&
      typeof raw.guessed.correct === 'boolean' && typeof raw.guessed.at === 'string') {
      guessed = { by, pick, correct: raw.guessed.correct, at: raw.guessed.at };
    }
  }
  return {
    statements,
    lie: raw.lie,
    order: raw.order.slice(),
    at: typeof raw.at === 'string' ? raw.at : '',
    guessed
  };
}

export function normalizeState(raw) {
  const state = defaultState();
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return state;
  if (raw.sets && typeof raw.sets === 'object' && !Array.isArray(raw.sets)) {
    state.sets.Luke = normalizeSet(raw.sets.Luke);
    state.sets.Charlotte = normalizeSet(raw.sets.Charlotte);
  }
  if (Array.isArray(raw.guesses)) {
    state.guesses = raw.guesses
      .filter(g => g && typeof g === 'object' && !Array.isArray(g) &&
        normalizePerson(g.by) !== 'Unknown' &&
        normalizePerson(g.about) !== 'Unknown' &&
        Number.isInteger(g.pick) && g.pick >= 0 && g.pick <= 2 &&
        typeof g.correct === 'boolean' && typeof g.at === 'string')
      .map(g => ({ by: normalizePerson(g.by), about: normalizePerson(g.about), pick: g.pick, correct: g.correct, at: g.at }))
      .slice(-MAX_GUESSES);
  }
  if (raw.score && typeof raw.score === 'object' && !Array.isArray(raw.score)) {
    if (Number.isFinite(raw.score.Luke) && raw.score.Luke >= 0) state.score.Luke = Math.floor(raw.score.Luke);
    if (Number.isFinite(raw.score.Charlotte) && raw.score.Charlotte >= 0) state.score.Charlotte = Math.floor(raw.score.Charlotte);
  }
  return state;
}

// Check three statements before they are saved. Returns
// { ok: true, statements } with the trimmed statements, or
// { ok: false, error } with a plain-word reason.
export function validateStatements(statements) {
  if (!Array.isArray(statements) || statements.length !== 3) {
    return { ok: false, error: 'Write three things about yourself.' };
  }
  const clean = statements.map(s => (typeof s === 'string' ? s.trim() : ''));
  if (clean.some(s => !s)) {
    return { ok: false, error: 'Fill in all three — two truths and one lie.' };
  }
  if (clean.some(s => s.length > MAX_STATEMENT_LENGTH)) {
    return { ok: false, error: 'Keep each one under 140 characters.' };
  }
  if (new Set(clean.map(s => s.toLowerCase())).size !== 3) {
    return { ok: false, error: 'Make all three different from each other.' };
  }
  return { ok: true, statements: clean };
}

// A shuffled display order, so the lie is never in the same spot.
export function randomOrder(randomFn) {
  const rnd = randomFn || Math.random;
  const order = [0, 1, 2];
  for (let i = order.length - 1; i > 0; i--) {
    const j = Math.floor(rnd() * (i + 1));
    [order[i], order[j]] = [order[j], order[i]];
  }
  return order;
}

// The statements as the guesser sees them: in display order.
export function displayStatements(set) {
  if (!set) return [];
  return set.order.map(i => set.statements[i]);
}

// You can only write a new set when you have none waiting to be
// guessed — one puzzle at a time, so nothing gets lost.
export function canWriteSet(state, user) {
  const person = normalizePerson(user);
  if (person === 'Unknown') return false;
  const mine = normalizeState(state).sets[person];
  return !mine || Boolean(mine.guessed);
}

// Save a set of three statements. Returns { ok: true, state } or
// { ok: false, error }.
export function applySet(state, user, statements, lie, at, randomFn) {
  const person = normalizePerson(user);
  if (person === 'Unknown') return { ok: false, error: 'Sign in as Luke or Charlotte first.' };
  const checked = validateStatements(statements);
  if (!checked.ok) return checked;
  if (!Number.isInteger(lie) || lie < 0 || lie > 2) {
    return { ok: false, error: 'Pick which one is the lie.' };
  }
  const next = normalizeState(state);
  if (!canWriteSet(next, person)) {
    return { ok: false, error: `${otherUser(person)} hasn't guessed your last one yet.` };
  }
  next.sets[person] = {
    statements: checked.statements,
    lie,
    order: randomOrder(randomFn),
    at: at || new Date().toISOString(),
    guessed: null
  };
  return { ok: true, state: next };
}

// The other person's set is ready to guess when it exists and has
// not been guessed yet.
export function canGuess(state, user) {
  const person = normalizePerson(user);
  if (person === 'Unknown') return false;
  const other = otherUser(person);
  const set = normalizeState(state).sets[other];
  return Boolean(set && !set.guessed);
}

// Guess the lie. `pick` is the display position tapped (0, 1 or 2).
// Returns { ok: true, state, correct } or { ok: false, error }.
export function applyGuess(state, user, pick, at) {
  const person = normalizePerson(user);
  if (person === 'Unknown') return { ok: false, error: 'Sign in as Luke or Charlotte first.' };
  if (!Number.isInteger(pick) || pick < 0 || pick > 2) {
    return { ok: false, error: 'Tap one of the three to guess.' };
  }
  const next = normalizeState(state);
  const other = otherUser(person);
  const set = next.sets[other];
  if (!set) return { ok: false, error: `${other} hasn't written one yet — nudge them!` };
  if (set.guessed) return { ok: false, error: 'You already guessed this one.' };
  const correct = set.order[pick] === set.lie;
  set.guessed = { by: person, pick, correct, at: at || new Date().toISOString() };
  next.guesses = [...next.guesses, { by: person, about: other, pick, correct, at: set.guessed.at }]
    .slice(-MAX_GUESSES);
  if (correct) next.score[person] += 1;
  return { ok: true, state: next, correct };
}

// What one person is allowed to see. The other person's unguessed
// lie is blanked out, so the answer cannot leak through the API.
export function publicState(state, user) {
  const next = normalizeState(state);
  const person = normalizePerson(user);
  const other = otherUser(person);
  if (other && next.sets[other] && !next.sets[other].guessed) {
    next.sets[other] = { ...next.sets[other], lie: null };
  }
  if (person === 'Unknown') {
    if (next.sets.Luke && !next.sets.Luke.guessed) next.sets.Luke = { ...next.sets.Luke, lie: null };
    if (next.sets.Charlotte && !next.sets.Charlotte.guessed) next.sets.Charlotte = { ...next.sets.Charlotte, lie: null };
  }
  return next;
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
    return { state: defaultState(), sha: null };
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
  return { state: normalizeState(data), sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify(store.state, null, 2));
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
    throw new Error(json.message || 'GitHub API error');
  }
  return json.content?.sha || null;
}

export async function onRequestGet(context) {
  try {
    const { env, request } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({ error: 'Missing GitHub configuration' }, 500);
    }
    const store = await getStore(context);
    const user = new URL(request.url).searchParams.get('user') || '';
    return jsonResponse({ ...publicState(store.state, user), sha: store.sha });
  } catch (e) {
    return jsonResponse({ error: e.message }, 500);
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({ error: 'Missing GITHUB_REPO or GITHUB_TOKEN' }, 500);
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
    const user = normalizePerson(body.user);

    if (action === 'set') {
      const result = applySet(store.state, user, body.statements, body.lie);
      if (!result.ok) return jsonResponse({ error: result.error }, 400);
      store.state = result.state;
      const sha = await saveStore(context, store, `Two truths & a lie (${user})`);
      return jsonResponse({ ok: true, sha, ...publicState(store.state, user) });
    }

    if (action === 'guess') {
      const result = applyGuess(store.state, user, body.pick);
      if (!result.ok) return jsonResponse({ error: result.error }, 400);
      store.state = result.state;
      const sha = await saveStore(context, store, `Two truths guess (${user})`);
      const other = otherUser(user);
      const set = store.state.sets[other];
      return jsonResponse({
        ok: true,
        sha,
        correct: result.correct,
        lieStatement: set ? set.statements[set.lie] : null,
        ...publicState(store.state, user)
      });
    }

    return jsonResponse({ error: 'Unknown action', received: action }, 400);
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
