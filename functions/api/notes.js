const NOTE_AUTHORS = ['Charlotte', 'Luke'];

import { readStore, writeStore } from './_site-store.js';

async function getNotes(env) {
  const store = await readStore({ env }, 'notes', 'data/notes.json', { notes: [] });
  return { notes: Array.isArray(store.notes) ? store.notes : [], sha: store.sha, version: store.version };
}

async function saveNotes(env, notes, sha, version, message) {
  const saved = await writeStore({ env }, 'notes', 'data/notes.json', { notes, sha, version }, message);
  return saved;
}

export async function onRequestGet(context) {
  try {
    const { env } = context;
    const result = await getNotes(env);
    return new Response(JSON.stringify(result), {
      status: 200,
      headers: { 'content-type': 'application/json', 'cache-control': 'public, s-maxage=60, stale-while-revalidate=30' }
    });
  } catch (e) {
    return new Response(JSON.stringify({ notes: [], error: e.message }), {
      status: 200,
      headers: { 'content-type': 'application/json' }
    });
  }
}

function isUnknownAuthor(note) {
  return !note.author || note.author === 'Unknown';
}

function findNoteIndex(notes, id, note) {
  if (id) {
    const byId = notes.findIndex(n => n.id === id);
    if (byId !== -1) return byId;
  }
  // Older notes may not have an id, so match on their contents instead.
  if (note) {
    return notes.findIndex(n =>
      n.title === note.title &&
      n.body === note.body &&
      n.date === note.date &&
      (n.author || '') === (note.author || '')
    );
  }
  return -1;
}

export async function onRequestPost(context) {
  try {
    const { request, env } = context;
    const body = await request.json();
    
    if (body.action === 'delete') {
      const { id, sha, currentUser, note } = body;
      const { notes, sha: currentSha, version } = await getNotes(env);
      const index = findNoteIndex(notes, id, note);
      if (index === -1) {
        return new Response(JSON.stringify({ error: 'Note not found' }), {
          status: 404,
          headers: { 'content-type': 'application/json' }
        });
      }

      const target = notes[index];
      if (target.locked) {
        return new Response(JSON.stringify({ error: 'This note is protected and cannot be deleted' }), {
          status: 403,
          headers: { 'content-type': 'application/json' }
        });
      }
      if (!isUnknownAuthor(target) && target.author !== currentUser) {
        return new Response(JSON.stringify({ error: 'We can only delete notes we wrote or notes without a saved author' }), {
          status: 403,
          headers: { 'content-type': 'application/json' }
        });
      }

      notes.splice(index, 1);
      const saved = await saveNotes(env, notes, sha || currentSha, version, `Delete note ${id || target.title || 'Untitled'}`);
      return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }

    if (body.action === 'edit') {
      const { id, sha, currentUser, note: changes } = body;
      if (!id) {
        return new Response(JSON.stringify({ error: 'This note cannot be edited' }), {
          status: 400,
          headers: { 'content-type': 'application/json' }
        });
      }

      const { notes, sha: currentSha, version } = await getNotes(env);
      const target = notes.find(entry => entry.id === id);
      if (!target) {
        return new Response(JSON.stringify({ error: 'Note not found' }), {
          status: 404,
          headers: { 'content-type': 'application/json' }
        });
      }

      if (!isUnknownAuthor(target) && target.author !== currentUser) {
        return new Response(JSON.stringify({ error: 'We can only edit notes we wrote or notes without a saved author' }), {
          status: 403,
          headers: { 'content-type': 'application/json' }
        });
      }

      const newBody = typeof changes?.body === 'string' ? changes.body.trim() : '';
      if (!newBody) {
        return new Response(JSON.stringify({ error: 'Note body is required' }), {
          status: 400,
          headers: { 'content-type': 'application/json' }
        });
      }

      target.title = typeof changes?.title === 'string' ? changes.title.trim() : (target.title || '');
      target.body = newBody;
      target.editedAt = new Date().toLocaleString();

      const saved = await saveNotes(env, notes, sha || currentSha, version, `Edit note ${id}`);
      return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version, note: target }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }

    if (body.action === 'lock' || body.action === 'unlock') {
      const { id, sha, currentUser } = body;
      if (!id) {
        return new Response(JSON.stringify({ error: 'This note cannot be protected' }), {
          status: 400,
          headers: { 'content-type': 'application/json' }
        });
      }

      const { notes, sha: currentSha, version } = await getNotes(env);
      const target = notes.find(entry => entry.id === id);
      if (!target) {
        return new Response(JSON.stringify({ error: 'Note not found' }), {
          status: 404,
          headers: { 'content-type': 'application/json' }
        });
      }

      if (body.action === 'lock') {
        if (!isUnknownAuthor(target) && target.author === currentUser) {
          return new Response(JSON.stringify({ error: 'Only the other person can protect this note' }), {
            status: 403,
            headers: { 'content-type': 'application/json' }
          });
        }
        if (target.locked) {
          return new Response(JSON.stringify({ error: 'This note is already protected' }), {
            status: 409,
            headers: { 'content-type': 'application/json' }
          });
        }

        target.locked = true;
        target.lockedBy = currentUser || 'Unknown';
        target.lockedAt = new Date().toLocaleString();
      } else {
        if (!target.locked) {
          return new Response(JSON.stringify({ error: 'This note is not protected' }), {
            status: 409,
            headers: { 'content-type': 'application/json' }
          });
        }
        if (target.lockedBy !== currentUser) {
          return new Response(JSON.stringify({ error: 'Only the person who protected this note can unlock it' }), {
            status: 403,
            headers: { 'content-type': 'application/json' }
          });
        }

        delete target.locked;
        delete target.lockedBy;
        delete target.lockedAt;
      }

      const saved = await saveNotes(
        env,
        notes,
        sha || currentSha,
        version,
        `${body.action === 'lock' ? 'Protect' : 'Unprotect'} note ${id}`
      );
      return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version, note: target }), {
        status: 200,
        headers: { 'content-type': 'application/json' }
      });
    }
    
    const { note, sha } = body;
    if (!note || typeof note !== 'object' || typeof note.body !== 'string' || !note.body.trim()) {
      return new Response(JSON.stringify({ error: 'Note body is required' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }
    const author = typeof note.author === 'string' ? note.author.trim() : '';
    if (!NOTE_AUTHORS.includes(author)) {
      return new Response(JSON.stringify({ error: 'Note author must be Charlotte or Luke' }), {
        status: 400,
        headers: { 'content-type': 'application/json' }
      });
    }
    const newNote = { ...note, author };
    const { notes, sha: currentSha, version } = await getNotes(env);
    notes.push(newNote);
    const saved = await saveNotes(env, notes, sha || currentSha, version, `Add note: ${newNote.title || 'Untitled'} by ${author}`);
    return new Response(JSON.stringify({ ok: true, sha: saved.sha, version: saved.version }), {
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
