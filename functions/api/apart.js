const APART_AUTHORS = ['Charlotte', 'Luke'];
const MAX_ENTRIES = 200;

import { readStore, writeStore, hasSiteDb } from './_site-store.js';

async function getApart(env) {
  const store = await readStore({ env }, 'apart', 'data/apart.json', { entries: [] });
  return { entries: Array.isArray(store.entries) ? store.entries : [], sha: store.sha, version: store.version };
}

async function saveApart(env, entries, sha, version, message) {
  const saved = await writeStore({ env }, 'apart', 'data/apart.json', { entries, sha, version }, message);
  return saved;
}

function cleanText(value, max) {
  return typeof value === 'string' ? value.trim().slice(0, max) : '';
}

function isDate(value) {
  if (typeof value !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const date = new Date(`${value}T00:00:00.000Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().slice(0, 10) === value;
}

export async function onRequestGet(context) {
  try {
    const result = await getApart(context.env);
    return new Response(JSON.stringify(result), {
      status: 200,
      headers: { 'content-type': 'application/json', 'cache-control': 'public, s-maxage=60, stale-while-revalidate=30' }
    });
  } catch (e) {
    return new Response(JSON.stringify({ error: e.message || 'Could not load quiet days' }), {
      status: 500,
      headers: { 'content-type': 'application/json' }
    });
  }
}

export async function onRequestPost(context) {
  try {
    const body = await context.request.json();
    const { env } = context;
    const { entries, sha: currentSha, version } = await getApart(env);

    if (body.action === 'delete') {
      const id = typeof body.id === 'string' ? body.id : '';
      const currentUser = typeof body.currentUser === 'string' ? body.currentUser : '';
      const index = entries.findIndex(entry => entry.id === id);

      if (index === -1) {
        return new Response(JSON.stringify({ error: 'Quiet days not found' }), {
          status: 404,
          headers: { 'content-type': 'application/json' }
        });
      }

      const target = entries[index];
      const author = target.author || '';
      if (author && author !== 'Unknown' && author !== currentUser) {
        return new Response(JSON.stringify({ error: 'We can only remove quiet days we added' }), {
          status: 403,
          headers: { 'content-type': 'application/json' }
        });
      }

      entries.splice(index, 1);
      const saved = await saveApart(
        env,
        entries,
        currentSha,
        version,
        `Remove quiet days: ${target.from} to ${target.until}`
      );

      return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version, entries }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }

    const input = body.entry;
    if (!input || typeof input !== 'object') {
      return new Response(JSON.stringify({ error: 'Quiet days are required' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }

    const from = input.from;
    const until = input.until;
    if (!isDate(from) || !isDate(until)) {
      return new Response(JSON.stringify({ error: 'Pick the first and last day' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }

    if (until < from) {
      return new Response(JSON.stringify({ error: 'The last day must be on or after the first' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }

    const author = cleanText(input.author, 40);
    if (!APART_AUTHORS.includes(author)) {
      return new Response(JSON.stringify({ error: 'Quiet days must be added by Charlotte or Luke' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }

    if (entries.length >= MAX_ENTRIES) {
      return new Response(JSON.stringify({ error: 'That is a lot of quiet days — remove some first' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }

    const overlaps = entries.some(entry => entry.from <= until && from <= entry.until);
    if (overlaps) {
      return new Response(JSON.stringify({ error: 'Those days are already marked as quiet days' }), {
        status: 409,
        headers: { 'content-type': 'application/json' }
      });
    }

    const entry = {
      id: `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`,
      from,
      until,
      note: cleanText(input.note, 300),
      author,
      createdAt: new Date().toISOString()
    };

    entries.push(entry);
    const saved = await saveApart(
      env,
      entries,
      currentSha,
      version,
      `Quiet days for ${author}: ${from} to ${until}`
    );

    return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version, entry, entries }), {
      status: 200,
      headers: { 'content-type': 'application/json' }
    });
  } catch (e) {
    return new Response(JSON.stringify({ error: e.message }), {
      status: 500,
      headers: { 'content-type': 'application/json' }
    });
  }
}
