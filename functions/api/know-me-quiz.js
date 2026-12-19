// Know me quiz — "How well do you know me?" Each person answers
// multiple-choice questions about the other person and is scored
// against the answers the other person set for themselves. Stored in
// data/know-me-quiz.json on GitHub, the same way the bucket list is
// stored (see functions/api/bucket-list.js). Writes are
// read-modify-write against the GitHub file, so a save retries
// (re-reading first) when someone else saved in the same moment.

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
    'User-Agent': 'cf-pages-know-me-quiz'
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

function isOptionIndex(value) {
  return Number.isInteger(value) && value >= 0 && value <= 3;
}

function normalizeQuestion(value) {
  if (!value || typeof value !== 'object') return null;
  const about = normalizePerson(value.about);
  if (about === 'Unknown') return null;
  const text = cleanText(value.text, 200);
  if (!text) return null;
  if (!Array.isArray(value.options) || value.options.length !== 4) return null;
  const options = value.options.map(o => cleanText(o, 80));
  if (options.some(o => !o)) return null;
  return {
    id: typeof value.id === 'string' && value.id ? value.id : newId(),
    text,
    options,
    about
  };
}

function normalizeAnswers(value) {
  const out = { Luke: {}, Charlotte: {} };
  if (!value || typeof value !== 'object') return out;
  for (const person of ['Luke', 'Charlotte']) {
    const set = value[person];
    if (!set || typeof set !== 'object') continue;
    for (const [qid, index] of Object.entries(set)) {
      if (typeof qid === 'string' && isOptionIndex(index)) out[person][qid] = index;
    }
  }
  return out;
}

function normalizeAttempt(value) {
  if (!value || typeof value !== 'object') return null;
  const user = normalizePerson(value.user);
  const about = normalizePerson(value.about);
  if (user === 'Unknown' || about === 'Unknown' || user === about) return null;
  if (!Number.isInteger(value.score) || !Number.isInteger(value.total)) return null;
  if (value.score < 0 || value.total <= 0 || value.score > value.total) return null;
  return {
    user,
    about,
    score: value.score,
    total: value.total,
    at: typeof value.at === 'string' ? value.at : new Date().toISOString()
  };
}

function normalizeStore(data) {
  const questions = Array.isArray(data.questions)
    ? data.questions.map(normalizeQuestion).filter(Boolean)
    : [];
  // One question per id — first one wins if the store ever holds two.
  const seen = new Set();
  const unique = questions.filter(q => {
    if (seen.has(q.id)) return false;
    seen.add(q.id);
    return true;
  });
  const answers = normalizeAnswers(data.answers);
  // Drop answers that point at questions that no longer exist.
  const ids = new Set(unique.map(q => q.id));
  for (const person of ['Luke', 'Charlotte']) {
    for (const qid of Object.keys(answers[person])) {
      if (!ids.has(qid)) delete answers[person][qid];
    }
  }
  const attempts = Array.isArray(data.attempts)
    ? data.attempts.map(normalizeAttempt).filter(Boolean)
    : [];
  return { questions: unique, answers, attempts };
}

const STORE_PATH = 'data/know-me-quiz.json';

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
    return { questions: [], answers: { Luke: {}, Charlotte: {} }, attempts: [], sha: null };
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
  // would let the next save wipe the questions and answers.
  if (!data || typeof data !== 'object' || !Array.isArray(data.questions)) {
    throw new Error(`${STORE_PATH} is damaged — it has no questions list`);
  }
  return { ...normalizeStore(data), sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({
    questions: store.questions,
    answers: store.answers,
    attempts: store.attempts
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

// Score a set of picks against the answers the about-person set.
// Only questions the about-person has answered count; the rest are
// skipped, never guessed at.
function scorePicks(store, about, picks) {
  const answered = store.questions.filter(q => q && q.about === about && isOptionIndex(store.answers[about][q.id]));
  let score = 0;
  for (const q of answered) {
    if (picks && picks[q.id] === store.answers[about][q.id]) score += 1;
  }
  return { score, total: answered.length };
}

// Apply one action to an already-read store. Throws fail() errors
// for bad input; returns the commit message and result.
function applyAction(store, body) {
  const action = body.action || '';

  // The person a question is about sets their own answer to it —
  // that answer is what the other person is scored against.
  if (action === 'answer') {
    const about = normalizePerson(body.about);
    const by = normalizePerson(body.by);
    if (about === 'Unknown' || by === 'Unknown') fail(400, 'A known person is required');
    if (by !== about) fail(400, 'Only the person a question is about can set its answer');
    const question = store.questions.find(q => q && q.id === body.id);
    if (!question) fail(404, 'Question not found');
    if (question.about !== about) fail(400, 'That question is not about you');
    if (!isOptionIndex(body.optionIndex)) fail(400, 'Pick one of the four options');
    store.answers[about][question.id] = body.optionIndex;
    return { message: `Know me quiz: ${about} set an answer`, result: { id: question.id, about } };
  }

  // Either person can add a question about themselves, with four
  // options, then set their own answer to it.
  if (action === 'add-question') {
    const about = normalizePerson(body.about);
    const by = normalizePerson(body.by);
    if (about === 'Unknown' || by === 'Unknown') fail(400, 'A known person is required');
    if (by !== about) fail(400, 'You can only add questions about yourself');
    const question = normalizeQuestion({
      id: newId(),
      text: body.text,
      options: body.options,
      about
    });
    if (!question) fail(400, 'Write a question with four options');
    store.questions.push(question);
    if (isOptionIndex(body.optionIndex)) {
      store.answers[about][question.id] = body.optionIndex;
    }
    return { message: `Know me quiz: ${about} added a question`, result: { id: question.id, question } };
  }

  // Record a quiz attempt. The score is worked out server-side from
  // the stored answers, so a made-up score cannot be saved.
  if (action === 'attempt') {
    const user = normalizePerson(body.user);
    const about = normalizePerson(body.about);
    if (user === 'Unknown' || about === 'Unknown') fail(400, 'A known person is required');
    if (user === about) fail(400, 'You cannot take a quiz about yourself');
    if (!body.picks || typeof body.picks !== 'object' || Array.isArray(body.picks)) {
      fail(400, 'Your picks are required');
    }
    const { score, total } = scorePicks(store, about, body.picks);
    if (total === 0) fail(400, `${about} hasn't answered any questions yet`);
    const attempt = { user, about, score, total, at: new Date().toISOString() };
    store.attempts.push(attempt);
    const perfect = score === total ? ' — a perfect score!' : '';
    return { message: `Know me quiz: ${user} scored ${score}/${total} about ${about}${perfect}`, result: { attempt, score, total } };
  }

  fail(400, 'Unknown action');
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({
        questions: [], answers: { Luke: {}, Charlotte: {} }, attempts: [],
        error: 'Missing GitHub configuration'
      }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({
      questions: store.questions,
      answers: store.answers,
      attempts: store.attempts,
      sha: store.sha
    });
  } catch (e) {
    return jsonResponse({
      questions: [], answers: { Luke: {}, Charlotte: {} }, attempts: [],
      error: e.message
    }, 500);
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
          questions: store.questions,
          answers: store.answers,
          attempts: store.attempts,
          ...outcome.result
        });
      } catch (e) {
        const conflict = e.status === 409 || (e.status === 422 && !store.sha);
        if (!conflict || attempt === 3) throw e;
        await new Promise(resolve => setTimeout(resolve, 100 * attempt));
      }
    }
    // Unreachable: the loop either returns or throws.
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  } catch (e) {
    if (e.expected) return jsonResponse({ error: e.message }, e.status);
    return jsonResponse({ error: 'Could not save — please try again' }, 500);
  }
}
