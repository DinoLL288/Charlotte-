// Working on — the board of things currently being tested.
// Pure helpers are exported so tests can check them without a DOM.

// Newest first, by when the entry was added; entries with no usable
// date go last, in their stored order. Returns a new array, never
// mutates.
export function sortEntries(entries) {
  const list = Array.isArray(entries) ? [...entries] : [];
  return list.sort((a, b) => {
    const aTime = a && a.addedAt ? Date.parse(a.addedAt) : NaN;
    const bTime = b && b.addedAt ? Date.parse(b.addedAt) : NaN;
    if (Number.isNaN(aTime) && Number.isNaN(bTime)) return 0;
    if (Number.isNaN(aTime)) return 1;
    if (Number.isNaN(bTime)) return -1;
    return bTime - aTime;
  });
}

const STATUS_LABELS = { testing: 'Testing', done: 'Done' };

export function statusLabel(status) {
  return STATUS_LABELS[status] || 'Testing';
}

// Day-first, Perth time — the same way dates are shown everywhere
// else on the site. The timezone is pinned so the date never shifts
// with the viewer's clock.
export function formatAddedDate(iso) {
  const date = iso ? new Date(iso) : null;
  if (!date || Number.isNaN(date.getTime())) return '';
  return date.toLocaleDateString('en-AU', {
    timeZone: 'Australia/Perth',
    day: 'numeric',
    month: 'short',
    year: 'numeric'
  });
}

function escapeHtml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// --- Browser wiring: list UI, mark done, remove. ---
// Entries are added by Muse, not from this page — there is no add
// form here on purpose. Luke can remove an entry or mark it done;
// Charlotte only views the list and taps the test links.
if (typeof document !== 'undefined' && typeof fetch !== 'undefined') {
  (function initWorkingOn() {
    const user = localStorage.getItem('charlotte-user') || 'Unknown';
    const isLuke = user === 'Luke';
    const listEl = document.getElementById('workingOnList');
    const statusEl = document.getElementById('workingOnStatus');
    if (!listEl) return;

    let entries = [];

    function entryRow(entry) {
      const added = formatAddedDate(entry.addedAt);
      const done = entry.status === 'done';
      const controls = isLuke
        ? `<div class="working-on-actions">
          <button class="button secondary small" type="button" data-status="${escapeHtml(entry.id)}">${done ? 'Back to testing' : 'Mark done'}</button>
          <button class="button danger small" type="button" data-remove="${escapeHtml(entry.id)}">Remove</button>
        </div>`
        : '';
      return `<article class="working-on-entry${done ? ' done' : ''}">
          <div class="working-on-head">
            <strong>${escapeHtml(entry.title)}</strong>
            <span class="working-on-pill${done ? ' done' : ''}">${escapeHtml(statusLabel(entry.status))}</span>
          </div>
          ${entry.description ? `<p>${escapeHtml(entry.description)}</p>` : ''}
          <p><a class="button small" href="${escapeHtml(entry.testUrl)}" target="_blank" rel="noopener">Try it ↗</a></p>
          ${added ? `<p class="muted">Added ${escapeHtml(added)}</p>` : ''}
          ${controls}
        </article>`;
    }

    function render() {
      if (!entries.length) {
        listEl.innerHTML = '<span style="color:#6a8292;font-size:.9rem">Nothing being tested right now — check back soon.</span>';
        return;
      }
      listEl.innerHTML = sortEntries(entries).map(entryRow).join('');
      if (!isLuke) return;
      listEl.querySelectorAll('[data-status]').forEach(btn => btn.addEventListener('click', () => setStatus(btn.dataset.status)));
      listEl.querySelectorAll('[data-remove]').forEach(btn => btn.addEventListener('click', () => removeEntry(btn.dataset.remove)));
    }

    async function load() {
      try {
        const res = await fetch('/api/working-on', { cache: 'no-store' });
        const json = await res.json();
        if (!res.ok) throw new Error(json.error || 'Could not load the list');
        entries = Array.isArray(json.entries) ? json.entries : [];
      } catch (e) {
        listEl.innerHTML = `<span style="color:#8a3b2e;font-size:.9rem">The list could not load — ${escapeHtml(e.message || 'it may need the live site, not this preview.')}</span>`;
        return;
      }
      render();
    }

    async function post(payload) {
      const res = await fetch('/api/working-on', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(payload)
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json.error || 'Could not save');
      if (Array.isArray(json.entries)) entries = json.entries;
      render();
      return json;
    }

    async function setStatus(id) {
      const entry = entries.find(v => v && v.id === id);
      if (!entry) return;
      const next = entry.status === 'done' ? 'testing' : 'done';
      try {
        await post({ action: 'set-status', id, status: next, by: user });
        if (statusEl) statusEl.textContent = next === 'done' ? 'Marked done.' : 'Back to testing.';
      } catch (e) {
        if (statusEl) statusEl.textContent = e.message || 'Could not update it';
      }
    }

    async function removeEntry(id) {
      const entry = entries.find(v => v && v.id === id);
      if (!entry) return;
      const confirmed = await window.siteDialog.confirm(`Remove “${entry.title}” from the testing board?`, {
        title: 'Remove from the testing board?',
        confirmText: 'Remove it',
        cancelText: 'Keep it',
        danger: true
      });
      if (!confirmed) return;
      try {
        await post({ action: 'remove', id, by: user });
        if (statusEl) statusEl.textContent = 'Removed.';
      } catch (e) {
        if (statusEl) statusEl.textContent = e.message || 'Could not remove it';
      }
    }

    load();
  })();
}
