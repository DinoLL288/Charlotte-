const FILE_PATH = 'data/rules.json';
const SECTIONS = ['rules', 'boundaries'];
const LABELS = { rules: 'rule', boundaries: 'boundary' };
const MAX_LENGTH = 500;

import { readStore, writeStore } from './_site-store.js';

function emptyRules() {
  return { rules: [], boundaries: [] };
}

function isUnknownAuthor(item) {
  return !item.author || item.author === 'Unknown';
}

async function getRules(env) {
  const store = await readStore({ env }, 'rules', FILE_PATH, emptyRules());
  return {
    rules: Array.isArray(store.rules) ? store.rules : [],
    boundaries: Array.isArray(store.boundaries) ? store.boundaries : [],
    sha: store.sha,
    version: store.version
  };
}

async function saveRules(env, data, sha, version, message) {
  const saved = await writeStore({ env }, 'rules', FILE_PATH, { ...data, sha, version }, message);
  return saved;
}

function jsonResponse(payload, status = 200) {
  return new Response(JSON.stringify(payload), {
    status,
    headers: { 'content-type': 'application/json' }
  });
}

export async function onRequestGet(context) {
  try {
    const result = await getRules(context.env);
    return jsonResponse(result);
  } catch (e) {
    return jsonResponse({ ...emptyRules(), error: e.message });
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    const body = await request.json();
    const { action, section, item, id, currentUser, sha } = body;

    if (!SECTIONS.includes(section)) {
      return jsonResponse({ error: 'Unknown section' }, 400);
    }

    const { rules, boundaries, sha: currentSha, version } = await getRules(env);
    const data = { rules, boundaries };

    if (action === 'delete') {
      const index = data[section].findIndex(entry => entry.id === id);
      if (index === -1) {
        return jsonResponse({ error: 'Item not found' }, 404);
      }

      const target = data[section][index];
      if (!isUnknownAuthor(target) && target.author !== currentUser) {
        return jsonResponse({ error: 'We can only delete items we added or items without a saved author' }, 403);
      }

      data[section].splice(index, 1);
      const saved = await saveRules(env, data, sha || currentSha, version, `Delete ${LABELS[section]}`);
      return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, ...data });
    }

    const text = typeof item?.text === 'string' ? item.text.trim() : '';
    if (!text) {
      return jsonResponse({ error: 'Write something first' }, 400);
    }
    if (text.length > MAX_LENGTH) {
      return jsonResponse({ error: `Keep it under ${MAX_LENGTH} characters` }, 400);
    }

    const entry = {
      id: Date.now().toString() + '-' + Math.random().toString(36).slice(2),
      text,
      author: (item && item.author) || currentUser || 'Unknown',
      date: new Date().toLocaleString()
    };
    data[section].push(entry);

    const saved = await saveRules(env, data, sha || currentSha, version, `Add ${LABELS[section]}: ${text.slice(0, 60)}`);
    return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, ...data });
  } catch (e) {
    return jsonResponse({ error: e.message }, 500);
  }
}
