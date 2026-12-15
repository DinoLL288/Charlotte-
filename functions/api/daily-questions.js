// Question of the day — one question each day, answered by both of
// us. Stored in data/daily-questions.json on GitHub, the same way the
// bucket list is stored (see functions/api/bucket-list.js). Each day
// holds the question that was asked and each person's answer to it.
// The question itself is picked client-side from a fixed list by Perth
// date, so both phones agree; the endpoint only stores what the client
// sends, first-wins per day.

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
    'User-Agent': 'cf-pages-daily-questions'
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

function isDateKey(value) {
  return typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value);
}

// Answers are capped so one long paste cannot blow up the store.
function cleanAnswer(value) {
  return String(value || '').trim().slice(0, 500);
}

function cleanQuestion(value) {
  return String(value || '').trim().slice(0, 300);
}

function normalizeAnswer(value) {
  if (!value || typeof value !== 'object') return null;
  const by = normalizePerson(value.by);
  if (by === 'Unknown') return null;
  const text = cleanAnswer(value.text);
  if (!text) return null;
  return {
    by,
    text,
    at: typeof value.at === 'string' ? value.at : new Date().toISOString()
  };
}

function normalizeDay(value) {
  if (!value || typeof value !== 'object') return null;
  if (!isDateKey(value.date)) return null;
  const question = cleanQuestion(value.question);
  if (!question) return null;
  const answers = Array.isArray(value.answers)
    ? value.answers.map(normalizeAnswer).filter(Boolean)
    : [];
  // One answer per person per day — first one wins if the store ever
  // holds two.
  const seen = new Set();
  const unique = answers.filter(a => {
    if (seen.has(a.by)) return false;
    seen.add(a.by);
    return true;
  });
  return { date: value.date, question, answers: unique };
}

const STORE_PATH = 'data/daily-questions.json';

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
    return { items: [], sha: null };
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
  const items = Array.isArray(data.items) ? data.items.map(normalizeDay).filter(Boolean) : [];
  return { items, sha: json.sha };
}

async function saveStore(context, store, message) {
  const { env } = context;
  const repo = env.GITHUB_REPO;
  const token = env.GITHUB_TOKEN;
  const branch = env.GITHUB_BRANCH || 'main';
  const content = encodeContent(JSON.stringify({ items: store.items }, null, 2));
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
    const { env } = context;
    if (!env.GITHUB_REPO || !env.GITHUB_TOKEN) {
      return jsonResponse({ items: [], error: 'Missing GitHub configuration' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ items: store.items, sha: store.sha });
  } catch (e) {
    return jsonResponse({ items: [], error: e.message }, 500);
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
    let message = '';
    let result = {};

    if (action === 'answer') {
      const date = body.date;
      if (!isDateKey(date)) {
        return jsonResponse({ error: 'A valid date is required' }, 400);
      }
      const by = normalizePerson(body.answeredBy);
      if (by === 'Unknown') {
        return jsonResponse({ error: 'A known person is required' }, 400);
      }
      const text = cleanAnswer(body.text);
      if (!text) {
        return jsonResponse({ error: 'Write your answer first' }, 400);
      }
      let day = store.items.find(d => d && d.date === date);
      if (!day) {
        const question = cleanQuestion(body.question);
        if (!question) {
          return jsonResponse({ error: 'A question is required for a new day' }, 400);
        }
        day = { date, question, answers: [] };
        store.items.push(day);
      }
      const existing = day.answers.find(a => a && a.by === by);
      if (existing) {
        existing.text = text;
        existing.at = new Date().toISOString();
      } else {
        day.answers.push({ by, text, at: new Date().toISOString() });
      }
      message = `Question of the day: ${by} answered for ${date}`;
      result = { date, by };
    } else if (action === 'remove') {
      const date = body.date;
      if (!isDateKey(date)) {
        return jsonResponse({ error: 'A valid date is required' }, 400);
      }
      const by = normalizePerson(body.answeredBy);
      if (by === 'Unknown') {
        return jsonResponse({ error: 'A known person is required' }, 400);
      }
      const day = store.items.find(d => d && d.date === date);
      if (!day) return jsonResponse({ error: 'No answers for that day' }, 404);
      const index = day.answers.findIndex(a => a && a.by === by);
      if (index === -1) return jsonResponse({ error: 'No answer to remove' }, 404);
      day.answers.splice(index, 1);
      message = `Question of the day: ${by} removed an answer for ${date}`;
      result = { date, by };
    } else {
      return jsonResponse({ error: 'Unknown action', received: action }, 400);
    }

    const sha = await saveStore(context, store, message);
    return jsonResponse({ ok: true, sha, items: store.items, ...result });
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
