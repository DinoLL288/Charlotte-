// Watch together — a shared YouTube queue and a shared "now playing"
// state so Luke and Charlotte can queue videos and watch them in sync.
// The store lives in D1 (see functions/api/_site-store.js); the GitHub
// file is the seed source and the fallback when no D1 binding is
// configured.
//
// TODO (shared Google account): once the eu.org domain is approved and
// Google sign-in works for the site, connect the shared Google/YouTube
// account here — store a YouTube OAuth token server-side and use the
// YouTube Data API for titles, playlists and the shared account's
// subscriptions instead of the no-auth oEmbed lookup below. Until then
// this page uses the site login (Luke/Charlotte) only; no Google OAuth
// and no YouTube Data API are involved.

import { readStore, writeStore, hasSiteDb } from './_site-store.js';

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      'content-type': 'application/json',
      'cache-control': 'no-store'
    }
  });
}

function newId() {
  return crypto.randomUUID
    ? crypto.randomUUID()
    : `${Date.now()}-${Math.random().toString(16).slice(2)}`;
}

// Pull a YouTube video id out of a watch, short, shorts, embed or live
// URL, or a bare video id. Returns the 11-character id or null.
export function parseYouTubeId(input) {
  const raw = String(input || '').trim();
  if (!raw) return null;
  if (/^[A-Za-z0-9_-]{11}$/.test(raw)) return raw;
  let url;
  try {
    url = new URL(raw);
  } catch {
    return null;
  }
  const host = url.hostname.toLowerCase().replace(/^www\./, '');
  const id = /^[A-Za-z0-9_-]{11}$/;
  if (host === 'youtu.be') {
    const first = url.pathname.split('/').filter(Boolean)[0] || '';
    return id.test(first) ? first : null;
  }
  if (host === 'youtube.com' || host === 'm.youtube.com' || host.endsWith('.youtube.com')) {
    const v = url.searchParams.get('v') || '';
    if (id.test(v)) return v;
    const parts = url.pathname.split('/').filter(Boolean);
    if ((parts[0] === 'shorts' || parts[0] === 'embed' || parts[0] === 'live') && id.test(parts[1] || '')) {
      return parts[1];
    }
  }
  return null;
}

function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

// Look up a video title without any login, via YouTube's oEmbed
// endpoint. Returns the title string, or null when it cannot be found.
async function fetchVideoTitle(videoId) {
  try {
    const res = await fetch(
      `https://www.youtube.com/oembed?url=${encodeURIComponent(`https://www.youtube.com/watch?v=${videoId}`)}&format=json`
    );
    if (!res.ok) return null;
    const data = await res.json();
    const title = typeof data.title === 'string' ? data.title.trim() : '';
    return title || null;
  } catch {
    return null;
  }
}

const STORE_PATH = 'data/watch-queue.json';

async function getStore(context) {
  const store = await readStore(context, 'watch-queue', STORE_PATH, { queue: [], nowPlaying: null });
  return {
    queue: Array.isArray(store.queue) ? store.queue : [],
    nowPlaying: store.nowPlaying && typeof store.nowPlaying === 'object' ? store.nowPlaying : null,
    sha: store.sha,
    version: store.version
  };
}

async function saveStore(context, store, message) {
  return writeStore(context, 'watch-queue', STORE_PATH, { queue: store.queue, nowPlaying: store.nowPlaying, sha: store.sha, version: store.version }, message);
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ queue: [], nowPlaying: null, error: 'Missing storage configuration' }, 500);
    }
    const store = await getStore(context);
    return jsonResponse({ queue: store.queue, nowPlaying: store.nowPlaying, sha: store.sha, version: store.version });
  } catch (e) {
    return jsonResponse({ queue: [], nowPlaying: null, error: e.message }, 500);
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    if (!hasSiteDb(context) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
      return jsonResponse({ error: 'Missing storage configuration' }, 500);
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

    if (action === 'add') {
      const videoId = parseYouTubeId(body.url || body.videoId || '');
      if (!videoId) {
        return jsonResponse({ error: 'That does not look like a YouTube link', received: String(body.url || body.videoId || '') }, 400);
      }
      const existing = store.queue.find(v => v && v.videoId === videoId);
      if (existing) {
        return jsonResponse({ ok: true, duplicate: true, id: existing.id, queue: store.queue, nowPlaying: store.nowPlaying });
      }
      const addedBy = normalizePerson(body.addedBy);
      const title = (await fetchVideoTitle(videoId)) || videoId;
      const video = {
        id: newId(),
        videoId,
        title,
        addedBy,
        addedAt: new Date().toISOString(),
        watched: false
      };
      store.queue.push(video);
      message = `Add video to watch queue: ${title}`;
      result = { id: video.id, video };
    } else if (action === 'watch') {
      const item = store.queue.find(v => v && v.id === body.id);
      if (!item) return jsonResponse({ error: 'Video not found' }, 404);
      item.watched = body.watched === true;
      message = `${item.watched ? 'Mark video watched' : 'Mark video unwatched'}: ${item.title}`;
      result = { id: item.id, watched: item.watched };
    } else if (action === 'remove') {
      const index = store.queue.findIndex(v => v && v.id === body.id);
      if (index === -1) return jsonResponse({ error: 'Video not found' }, 404);
      const removed = store.queue.splice(index, 1)[0];
      if (store.nowPlaying && store.nowPlaying.videoId === removed.videoId) {
        store.nowPlaying = null;
      }
      message = `Remove video from watch queue: ${removed.title}`;
      result = { id: removed.id };
    } else if (action === 'play') {
      const videoId = parseYouTubeId(body.videoId || '');
      if (!videoId) return jsonResponse({ error: 'Invalid video' }, 400);
      if (!store.queue.some(v => v && v.videoId === videoId)) {
        return jsonResponse({ error: 'Video is not in the queue' }, 404);
      }
      const state = body.state === 'playing' ? 'playing' : 'paused';
      const position = Math.max(0, Number(body.position) || 0);
      store.nowPlaying = {
        videoId,
        state,
        position,
        updatedAt: new Date().toISOString(),
        updatedBy: normalizePerson(body.updatedBy)
      };
      message = `Watch together: ${state} ${videoId} at ${position}s`;
      result = { nowPlaying: store.nowPlaying };
    } else if (action === 'stop') {
      store.nowPlaying = null;
      message = 'Watch together: stop playback';
      result = { nowPlaying: null };
    } else {
      return jsonResponse({ error: 'Unknown action', received: action }, 400);
    }

    const saved = await saveStore(context, store, message);
    return jsonResponse({ ok: true, sha: saved.sha, version: saved.version, queue: store.queue, nowPlaying: store.nowPlaying, ...result });
  } catch (e) {
    return jsonResponse({ error: e.message || 'Internal server error' }, 500);
  }
}
