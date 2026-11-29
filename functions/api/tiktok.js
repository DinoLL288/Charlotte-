const PLANS_PATH = 'data/tiktok-plans.json';
const EVENTS_PATH = 'data/calendar-events.json';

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

function cleanText(value, max) {
  return String(value == null ? '' : value).replace(/\s+/g, ' ').trim().slice(0, max);
}

function cleanNote(value, max) {
  return String(value == null ? '' : value).trim().slice(0, max);
}

function normalizeUrl(value) {
  let url = cleanText(value, 500);
  if (!url) return '';
  if (!/^https?:\/\//i.test(url)) url = 'https://' + url.replace(/^\/+/, '');
  try {
    const parsed = new URL(url);
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return '';
    return parsed.toString();
  } catch {
    return '';
  }
}

function isDate(value) {
  return /^\d{4}-\d{2}-\d{2}$/.test(value) && !Number.isNaN(Date.parse(value + 'T00:00:00'));
}

function isTime(value) {
  return /^\d{1,2}:\d{2}$/.test(value);
}

async function lookupTikTok(url) {
  if (!/tiktok\.com/i.test(url)) return null;
  try {
    const res = await fetch('https://www.tiktok.com/oembed?url=' + encodeURIComponent(url), {
      headers: { 'User-Agent': 'Mozilla/5.0 (compatible; cf-pages-tiktok)' }
    });
    if (!res.ok) return null;
    const data = await res.json();
    return {
      title: typeof data.title === 'string' ? data.title : '',
      author: typeof data.author_name === 'string' ? data.author_name : ''
    };
  } catch {
    return null;
  }
}

function sortPlans(plans) {
  return [...plans].sort((a, b) => {
    if (a.date && b.date) return a.date.localeCompare(b.date) || (a.time || '').localeCompare(b.time || '');
    if (a.date) return -1;
    if (b.date) return 1;
    return String(b.createdAt || '').localeCompare(String(a.createdAt || ''));
  });
}

async function syncCalendar(env, plan) {
  const store = await readStore({ env }, 'calendar', EVENTS_PATH, { events: {} });
  const events = store.events && typeof store.events === 'object' ? store.events : {};
  let changed = false;

  // Remove any calendar entry this plan created earlier (reschedules must not duplicate).
  for (const key of Object.keys(events)) {
    if (!Array.isArray(events[key])) continue;
    const before = events[key].length;
    events[key] = events[key].filter(e => !(e && e.source === 'tiktok' && e.sourceId === plan.id));
    if (events[key].length !== before) changed = true;
    if (events[key].length === 0) delete events[key];
  }

  if (plan.date) {
    if (!events[plan.date]) events[plan.date] = [];
    events[plan.date].push({
      title: 'TikTok: ' + (plan.title || 'Dance idea'),
      startTime: /^\d{1,2}:\d{2}$/.test(plan.time || '') ? plan.time : '',
      time: plan.url,
      author: plan.author || 'Unknown',
      date: new Date().toISOString(),
      source: 'tiktok',
      sourceId: plan.id
    });
    changed = true;
  }

  if (changed) {
    await writeStore({ env }, 'calendar', EVENTS_PATH, { events, sha: store.sha, version: store.version }, `Sync TikTok plan to calendar: ${plan.title || plan.id}`);
  }
  return changed;
}

async function handleSave(env, body) {
  if (!hasSiteDb({ env }) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
    return jsonResponse({ error: 'Saving needs storage configured in Cloudflare' }, 500);
  }

  const raw = body.plan || {};
  const store = await readStore({ env }, 'tiktok-plans', PLANS_PATH, { plans: [] });
  const plans = Array.isArray(store.plans) ? store.plans : [];

  const id = cleanText(raw.id, 100);
  const existingIndex = id ? plans.findIndex(p => p.id === id) : -1;
  const existing = existingIndex >= 0 ? plans[existingIndex] : null;

  const url = normalizeUrl(raw.url) || (existing ? existing.url : '');
  if (!url) return jsonResponse({ error: 'Please paste a valid link' }, 400);

  const date = isDate(cleanText(raw.date, 10)) ? cleanText(raw.date, 10) : '';
  const time = isTime(cleanText(raw.time, 5)) ? cleanText(raw.time, 5) : '';

  let title = cleanText(raw.title, 120);
  if (!title && !existing) {
    const info = await lookupTikTok(url);
    if (info && info.title) title = cleanText(info.title, 100);
  }

  const plan = {
    ...(existing || {}),
    id: existing ? existing.id : (crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random().toString(16).slice(2)}`),
    url,
    title: title || (existing && existing.title) || 'TikTok dance',
    date,
    time,
    note: cleanNote(raw.note, 500),
    author: (existing && existing.author) || cleanText(raw.author, 60) || 'Unknown',
    createdAt: (existing && existing.createdAt) || new Date().toISOString(),
    updatedAt: new Date().toISOString()
  };

  if (existingIndex >= 0) plans[existingIndex] = plan;
  else plans.push(plan);

  await writeStore({ env }, 'tiktok-plans', PLANS_PATH, { plans, sha: store.sha, version: store.version }, `${existing ? 'Update' : 'Add'} TikTok plan: ${plan.title}`);

  let calendarSynced = true;
  let calendarWarning = '';
  try {
    await syncCalendar(env, plan);
  } catch (e) {
    calendarSynced = false;
    calendarWarning = e.message;
  }

  return jsonResponse({ ok: true, plans: sortPlans(plans), plan, calendarSynced, calendarWarning });
}

async function handleDelete(env, body) {
  if (!hasSiteDb({ env }) && (!env.GITHUB_REPO || !env.GITHUB_TOKEN)) {
    return jsonResponse({ error: 'Saving needs storage configured in Cloudflare' }, 500);
  }

  const id = cleanText(body.id, 100);
  if (!id) return jsonResponse({ error: 'Missing plan id' }, 400);

  const store = await readStore({ env }, 'tiktok-plans', PLANS_PATH, { plans: [] });
  const plans = Array.isArray(store.plans) ? store.plans : [];
  const remaining = plans.filter(p => p.id !== id);

  if (remaining.length !== plans.length) {
    await writeStore({ env }, 'tiktok-plans', PLANS_PATH, { plans: remaining, sha: store.sha, version: store.version }, 'Delete TikTok plan');
  }

  let calendarSynced = true;
  let calendarWarning = '';
  try {
    await syncCalendar(env, { id });
  } catch (e) {
    calendarSynced = false;
    calendarWarning = e.message;
  }

  return jsonResponse({ ok: true, plans: sortPlans(remaining), calendarSynced, calendarWarning });
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    if (!env.GITHUB_REPO && !hasSiteDb(context)) return jsonResponse({ plans: [] });
    const store = await readStore(context, 'tiktok-plans', PLANS_PATH, { plans: [] });
    const plans = Array.isArray(store.plans) ? store.plans : [];
    return jsonResponse({ plans: sortPlans(plans) });
  } catch (e) {
    return jsonResponse({ plans: [], error: e.message });
  }
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    const body = await request.json().catch(() => ({}));
    if (body.action === 'delete') return await handleDelete(env, body);
    return await handleSave(env, body);
  } catch (e) {
    return jsonResponse({ error: e.message }, 500);
  }
}
