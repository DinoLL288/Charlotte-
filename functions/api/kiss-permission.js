import { readStore, writeStore, hasSiteDb } from './_site-store.js';

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json', 'cache-control': 'no-store' }
  });
}

async function readPermissionState(env) {
  const store = await readStore({ env }, 'kiss-permission', 'calendar/kiss-permissions.json', { state: { welcome: false, updatedAt: null } });
  // Old date-limited notices are deliberately not treated as ongoing permission.
  const raw = store.state && typeof store.state === 'object' ? store.state : {};
  const state = {
    welcome: raw.welcome === true,
    updatedAt: raw.updatedAt || null,
    updatedBy: raw.updatedBy || 'Charlotte'
  };
  return { state, sha: store.sha, version: store.version };
}

async function savePermissionState(env, state, sha, version) {
  return writeStore({ env }, 'kiss-permission', 'calendar/kiss-permissions.json', { state, sha, version }, state.welcome ? 'Set kisses as welcome' : 'Pause kiss welcome setting');
}

export async function onRequestGet({ request, env }) {
  if (!hasSiteDb({ env }) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) return jsonResponse({ error: 'Calendar storage is not configured.' }, 500);
  const user = new URL(request.url).searchParams.get('user');
  if (!['Charlotte', 'Luke'].includes(user)) return jsonResponse({ error: 'Choose a valid account.' }, 400);
  try {
    const { state, version } = await readPermissionState(env);
    return jsonResponse({ state, version });
  } catch (error) {
    return jsonResponse({ error: error.message || 'Could not load the kiss welcome setting.' }, 500);
  }
}

export async function onRequestPost({ request, env }) {
  if (!hasSiteDb({ env }) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) return jsonResponse({ error: 'Calendar storage is not configured.' }, 500);
  let body;
  try { body = await request.json(); } catch { return jsonResponse({ error: 'Invalid request.' }, 400); }
  if (body.user !== 'Charlotte') return jsonResponse({ error: 'Only Charlotte can change this setting.' }, 403);
  if (typeof body.welcome !== 'boolean') return jsonResponse({ error: 'Choose whether kisses are welcome.' }, 400);

  try {
    const { sha, version } = await readPermissionState(env);
    const state = {
      welcome: body.welcome,
      updatedAt: new Date().toISOString(),
      updatedBy: 'Charlotte'
    };
    const saved = await savePermissionState(env, state, sha, version);
    return jsonResponse({ ok: true, state, version: saved.version });
  } catch (error) {
    return jsonResponse({ error: error.message || 'Could not save the kiss welcome setting.' }, 500);
  }
}
