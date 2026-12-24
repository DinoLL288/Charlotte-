// Sweet dreams — the dreams we had last night, written down in the
// morning before they fade: what happened, and how it felt. Newest
// dreams first; only the person who dreamt it can remove it.
// Pure helpers are exported so tests can check them without a DOM.

// A nightly diary fills 100 entries in about three months, so the
// cap is a year of dreams, not a season of them.
export const MAX_DREAMS = 365;
export const MAX_TEXT = 500;

export const FEELINGS = ['sweet', 'funny', 'weird', 'scary'];

export const FEELING_LABELS = {
  sweet: 'Sweet 😊',
  funny: 'Funny 😂',
  weird: 'Weird 🤪',
  scary: 'Scary 😨'
};

export function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

export function normalizeFeeling(value) {
  return FEELINGS.includes(value) ? value : null;
}

// Slice by code point, so an emoji at the limit is dropped whole
// instead of being cut in half into a replacement character.
function truncate(value, max) {
  const chars = [...String(value || '')];
  return chars.length <= max ? chars.join('') : chars.slice(0, max).join('');
}

function cleanText(value, max) {
  return truncate(String(value || '').trim(), max || 500);
}

// Is this dream valid to add — some words and a feeling, from a
// known person?
export function isValidDream(text, feeling, by) {
  if (normalizePerson(by) === 'Unknown') return false;
  if (typeof text !== 'string' || text.trim() === '') return false;
  if (normalizeFeeling(feeling) === null) return false;
  return true;
}

// Normalise one stored dream the way the server does, so a damaged
// entry is dropped from the list instead of breaking the page.
export function normalizeDream(value) {
  if (!value || typeof value !== 'object') return null;
  if (typeof value.id !== 'string' || !value.id) return null;
  const from = normalizePerson(value.from);
  if (from === 'Unknown') return null;
  if (typeof value.text !== 'string') return null;
  const text = cleanText(value.text, MAX_TEXT);
  if (!text) return null;
  const feeling = normalizeFeeling(value.feeling);
  if (!feeling) return null;
  return {
    id: value.id,
    text,
    feeling,
    from,
    at: typeof value.at === 'string' ? value.at : ''
  };
}

// Newest dreams first, by the time they were added. Dreams with
// no usable date keep their stored order at the end.
export function sortDreamsNewest(dreams) {
  const list = (Array.isArray(dreams) ? dreams : []).map(normalizeDream).filter(Boolean);
  const dated = [];
  const undated = [];
  for (const dream of list) {
    const time = Date.parse(dream.at);
    if (Number.isFinite(time)) dated.push({ dream, time });
    else undated.push(dream);
  }
  dated.sort((a, b) => b.time - a.time);
  return [...dated.map(entry => entry.dream), ...undated];
}

// A short Perth date for a dream, or '' when there is none.
export function formatDreamDate(at) {
  const time = Date.parse(at);
  if (!Number.isFinite(time)) return '';
  try {
    return new Date(time).toLocaleDateString('en-AU', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
      timeZone: 'Australia/Perth'
    });
  } catch (e) {
    return '';
  }
}

function escapeHtml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// --- Browser wiring: write down a dream, list them, remove your own. ---
if (typeof document !== 'undefined' && typeof fetch !== 'undefined') {
  (function initSweetDreams() {
    let storedUser = null;
    try { storedUser = localStorage.getItem('charlotte-user'); } catch (e) { storedUser = null; }
    // Normalise: a stale or mistyped value in localStorage is not a
    // person, so it must not pass as one — otherwise adding fails
    // with the wrong message and your own dreams lose their Remove
    // button.
    const user = normalizePerson(storedUser);

    const listEl = document.getElementById('dreamsList');
    const listStatusEl = document.getElementById('dreamsListStatus');
    const addForm = document.getElementById('dreamsAddForm');
    const addStatusEl = document.getElementById('dreamsAddStatus');
    const countEl = document.getElementById('dreamsCount');
    if (!listEl || !addForm) return;

    let dreams = [];
    // Every load and post bumps this counter; a response that
    // arrives after a newer request started is stale and must not
    // overwrite the newer list (a visibilitychange load can resolve
    // after a later post, and the other way round).
    let requestSeq = 0;

    // One place for status lines: errors get the error colour,
    // successes clear themselves after a few seconds so they do
    // not sit there until the next action.
    function setStatus(el, message, isError) {
      if (!el) return;
      el.textContent = message;
      el.classList.toggle('error', !!isError);
      if (el._statusTimer) clearTimeout(el._statusTimer);
      if (message && !isError) {
        el._statusTimer = setTimeout(function () {
          if (el.textContent === message) { el.textContent = ''; el.classList.remove('error'); }
        }, 5000);
      }
    }

    function focusStatus(el) {
      if (!el) return;
      try { el.focus(); } catch (e) {}
    }

    function friendlyLoadError(message) {
      // Never show raw fetch text ("Unexpected token '<'…" or
      // "Failed to fetch") — if the message is not the server's own
      // friendly one, use the friendly one.
      return message && message.indexOf('The dreams could not load') === 0
        ? message
        : 'The dreams could not load right now — it may need the live site, not this preview.';
    }

    function render() {
      const ordered = sortDreamsNewest(dreams);
      if (countEl) countEl.textContent = ordered.length === 1 ? '1 dream' : `${ordered.length} dreams`;
      if (!ordered.length) {
        listEl.innerHTML = '<p class="muted">No dreams yet — write down the first one above.</p>';
        return;
      }
      listEl.innerHTML = ordered.map(function (dream) {
        const date = formatDreamDate(dream.at);
        const when = date ? ` · ${escapeHtml(date)}` : '';
        const who = dream.from === user ? `${escapeHtml(dream.from)} (you)` : escapeHtml(dream.from);
        const feeling = FEELING_LABELS[dream.feeling] || escapeHtml(dream.feeling);
        // Every Remove button needs its own name, or a screen-reader
        // user hears a row of identical buttons with no way to tell
        // which dream each one removes.
        const previewChars = [...dream.text];
        const preview = previewChars.slice(0, 40).join('');
        const removeLabel = escapeHtml(`Remove this dream: “${preview}${previewChars.length > 40 ? '…' : ''}”`);
        const remove = dream.from === user
          ? `<button class="button secondary small" type="button" data-remove="${escapeHtml(dream.id)}" aria-label="${removeLabel}">Remove</button>`
          : '';
        return `<article class="dream-card"><p class="dream-feeling">${feeling}</p>` +
          `<p class="dream-text">“${escapeHtml(dream.text)}”</p>` +
          `<p class="dream-meta">Dreamt by ${who}${when}</p>${remove}</article>`;
      }).join('');
      listEl.querySelectorAll('button[data-remove]').forEach(function (btn) {
        btn.addEventListener('click', async function () {
          const id = btn.getAttribute('data-remove');
          const dream = dreams.find(d => d && d.id === id);
          // Removing a dream is one click, so ask first — the same
          // confirm the bucket list uses.
          const dialog = (typeof window !== 'undefined' && window.siteDialog) || null;
          const confirmed = dialog
            ? await dialog.confirm(`Remove this dream from our sweet dreams?${dream ? `\n\n“${dream.text}”` : ''}`, {
              title: 'Remove this dream?',
              confirmText: 'Remove it',
              cancelText: 'Keep it',
              danger: true
            })
            : true;
          if (!confirmed) return;
          btn.disabled = true;
          setStatus(listStatusEl, 'Removing it…');
          try {
            await post({ action: 'remove', by: user, id });
            setStatus(listStatusEl, 'Removed.');
            // render() replaced the button that was tapped, so move
            // focus to the status line instead of leaving it nowhere.
            focusStatus(listStatusEl);
          } catch (e) {
            setStatus(listStatusEl, e.message || 'Could not remove it', true);
            // A 404 or 400 means the list on screen is out of date
            // (the other person already removed it, or the list is
            // full) — refresh instead of leaving a dead card.
            if (e.status === 404 || e.status === 400) load();
            else btn.disabled = false;
          }
        });
      });
    }

    function loadError(message) {
      const text = friendlyLoadError(message);
      listEl.innerHTML = `<p class="muted">${escapeHtml(text)}</p>` +
        '<button class="button secondary" type="button" data-dreams-retry>Try again</button>';
      // The list is a plain div, so a screen reader is not told
      // about the failure — say it in the status region too.
      setStatus(listStatusEl, text, true);
      document.querySelectorAll('[data-dreams-retry]').forEach(function (btn) {
        btn.addEventListener('click', function () { load(); });
      });
    }

    async function load() {
      const seq = ++requestSeq;
      try {
        const res = await fetch('/api/sweet-dreams', { cache: 'no-store' });
        let json;
        try {
          json = await res.json();
        } catch (e) {
          // An HTML error page (the preview, a 404) is not JSON.
          throw new Error('The dreams could not load right now');
        }
        if (!res.ok) throw new Error(json.error || 'The dreams could not load right now');
        if (seq !== requestSeq) return false;
        dreams = Array.isArray(json.dreams) ? json.dreams : [];
      } catch (e) {
        if (seq !== requestSeq) return false;
        if (dreams.length) {
          // A refresh that fails must not wipe a list that is already
          // on screen — keep the dreams and say so in the status
          // line instead.
          setStatus(listStatusEl, friendlyLoadError(e.message), true);
        } else {
          loadError(e.message);
        }
        return false;
      }
      // A load that worked clears a stale load-failure message, and
      // nothing else in this status line.
      if (listStatusEl && listStatusEl.textContent.indexOf('The dreams could not load') === 0) {
        setStatus(listStatusEl, '');
      }
      render();
      return true;
    }

    async function post(payload) {
      const seq = ++requestSeq;
      const res = await fetch('/api/sweet-dreams', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(payload)
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) {
        const error = new Error(json.error || 'Could not save');
        error.status = res.status;
        throw error;
      }
      if (seq !== requestSeq) return json;
      if (Array.isArray(json.dreams)) dreams = json.dreams;
      render();
      return json;
    }

    addForm.addEventListener('submit', async function (event) {
      event.preventDefault();
      const text = document.getElementById('dreamsAddText').value.trim();
      const feeling = document.getElementById('dreamsAddFeeling').value;
      if (!isValidDream(text, feeling, user)) {
        setStatus(addStatusEl, user === 'Unknown'
          ? 'Sign in first, then write down a dream.'
          : 'A dream needs some words and a feeling first.', true);
        return;
      }
      const submit = addForm.querySelector('button[type="submit"]');
      if (submit) submit.disabled = true;
      setStatus(addStatusEl, 'Writing it down…');
      try {
        await post({ action: 'add', by: user, text, feeling });
        addForm.reset();
        setStatus(addStatusEl, '');
        // The success message lives in the list status line, because
        // that is the line focus moves to — focusing an empty region
        // leaves keyboard and screen-reader users on nothing.
        setStatus(listStatusEl, 'Written down — it is on the list now.');
        // The new dream is at the top of the list, so move focus
        // there instead of leaving it on the cleared form.
        focusStatus(listStatusEl);
      } catch (e) {
        setStatus(addStatusEl, e.message || 'Could not write it down', true);
        // A 400 means the list on screen is out of date (it filled
        // up while the page was open) — refresh it.
        if (e.status === 404 || e.status === 400) load();
      } finally {
        if (submit) submit.disabled = false;
      }
    });

    // Typing again clears the last status, so a stale "Written
    // down" does not sit under a fresh attempt.
    addForm.addEventListener('input', function () {
      setStatus(addStatusEl, '');
    });

    // The other person may write down a dream while this page is
    // open — pick it up when the tab is looked at again.
    document.addEventListener('visibilitychange', function () {
      if (!document.hidden) load();
    });

    load();
  })();
}
