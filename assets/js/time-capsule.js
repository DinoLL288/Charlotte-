// Time capsule — little notes sealed until a date you pick. Seal
// one for the other person and it stays locked until its day
// arrives: sealed notes show only who sealed them and when they
// open, never the note inside. Notes are shared through
// /api/time-capsule, so the other person sees them too. Pure
// helpers are exported so tests can check the date, validation and
// sorting logic without a DOM.

export const MAX_TITLE = 80;
export const MAX_MESSAGE = 500;
export const MAX_CAPSULES = 50;
export const MAX_OPENS_AT = '2032-12-31';

// --- Pure helpers ---

// Today's date in Australia/Perth, as YYYY-MM-DD. The capsule
// opens on Perth days, not server days — the two of you are in
// Perth, and a note must not open a day early because the server
// runs on UTC.
export function perthDateKey(date) {
  var d = date || new Date();
  var parts = new Intl.DateTimeFormat('en-AU', {
    timeZone: 'Australia/Perth',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).formatToParts(d);
  var out = {};
  parts.forEach(function (p) { out[p.type] = p.value; });
  return out.year + '-' + out.month + '-' + out.day;
}

// The day after a YYYY-MM-DD date key, as a date key.
export function nextDateKey(dateKey) {
  var y = Number(dateKey.slice(0, 4));
  var m = Number(dateKey.slice(5, 7));
  var d = Number(dateKey.slice(8, 10));
  var next = new Date(Date.UTC(y, m - 1, d) + 86400000);
  var mm = String(next.getUTCMonth() + 1).padStart(2, '0');
  var dd = String(next.getUTCDate()).padStart(2, '0');
  return next.getUTCFullYear() + '-' + mm + '-' + dd;
}

// Is this a real calendar date in YYYY-MM-DD form? The round-trip
// through the Date constructor catches impossible days like
// 2027-02-30, which a regex alone would let through.
export function isRealDate(value) {
  if (typeof value !== 'string') return false;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  var year = Number(value.slice(0, 4));
  var month = Number(value.slice(5, 7));
  var day = Number(value.slice(8, 10));
  if (year < 2026 || year > 2032) return false;
  if (month < 1 || month > 12 || day < 1 || day > 31) return false;
  var date = new Date(Date.UTC(year, month - 1, day));
  return date.getUTCFullYear() === year
    && date.getUTCMonth() === month - 1
    && date.getUTCDate() === day;
}

// A note is open once its day has arrived — on the day itself, and
// every day after. YYYY-MM-DD strings compare in date order, so a
// plain string comparison is the whole check.
export function isOpen(capsule, todayKey) {
  if (!capsule || typeof capsule.opensAt !== 'string') return false;
  return capsule.opensAt <= (todayKey || perthDateKey());
}

// Whole days from today until a note opens: 0 on the day itself,
// negative once it has opened. Parsed as UTC midnights, so the
// count never wobbles with daylight saving.
export function daysUntil(opensAt, todayKey) {
  var today = todayKey || perthDateKey();
  var from = Date.UTC(Number(today.slice(0, 4)), Number(today.slice(5, 7)) - 1, Number(today.slice(8, 10)));
  var to = Date.UTC(Number(opensAt.slice(0, 4)), Number(opensAt.slice(5, 7)) - 1, Number(opensAt.slice(8, 10)));
  return Math.round((to - from) / 86400000);
}

// "2027-02-11" reads as "11 Feb 2027".
export function formatOpenDate(opensAt) {
  var date = new Date(opensAt + 'T00:00:00+08:00');
  if (Number.isNaN(date.getTime())) return opensAt;
  return date.toLocaleDateString('en-AU', {
    timeZone: 'Australia/Perth',
    day: 'numeric',
    month: 'short',
    year: 'numeric'
  });
}

export function countSealed(capsules, todayKey) {
  return (capsules || []).filter(function (c) { return !isOpen(c, todayKey); }).length;
}

export function countOpened(capsules, todayKey) {
  return (capsules || []).filter(function (c) { return isOpen(c, todayKey); }).length;
}

// Sealed notes first, soonest to open at the top; opened notes
// after them, most recently opened first. The two seed notes keep
// their place by date, like any other.
export function sortCapsules(capsules, todayKey) {
  var today = todayKey || perthDateKey();
  var list = (capsules || []).slice();
  list.sort(function (a, b) {
    var aOpen = isOpen(a, today);
    var bOpen = isOpen(b, today);
    if (aOpen !== bOpen) return aOpen ? 1 : -1;
    if (!aOpen) return a.opensAt < b.opensAt ? -1 : (a.opensAt > b.opensAt ? 1 : 0);
    return a.opensAt > b.opensAt ? -1 : (a.opensAt < b.opensAt ? 1 : 0);
  });
  return list;
}

// Only the person who sealed a note can take it back out.
export function canRemove(capsule, user) {
  return Boolean(capsule && capsule.from && user && capsule.from === user);
}

// Check a note before it is sent: empty, too long, no opening
// date, a date that already passed, or a full capsule. The server
// checks again — this is only so the page can answer straight away.
export function validateCapsule(capsules, title, message, opensAt, todayKey) {
  var cleanTitle = (title || '').trim();
  var cleanMessage = (message || '').trim();
  var today = todayKey || perthDateKey();
  // A note of only invisible characters looks empty once opened.
  if (!cleanMessage.replace(/[\u200B-\u200D\uFEFF]/g, '')) return { ok: false, error: 'Write a note to seal inside first!' };
  if ([...cleanMessage].length > MAX_MESSAGE) return { ok: false, error: 'Keep the note under 500 characters.' };
  if ([...cleanTitle].length > MAX_TITLE) return { ok: false, error: 'Keep the title under 80 characters.' };
  if (!opensAt) return { ok: false, error: 'Pick a date for it to open.' };
  if (!isRealDate(opensAt)) {
    // A date past the last year gets its own message instead of
    // the generic "real date" one.
    var year = Number(String(opensAt).slice(0, 4));
    if (/^\d{4}-\d{2}-\d{2}$/.test(opensAt) && year > 2032) return { ok: false, error: 'Pick a date before 2033.' };
    return { ok: false, error: 'Pick a real date for it to open.' };
  }
  if (opensAt === today) return { ok: false, error: 'It has to open in the future — pick tomorrow or later.' };
  if (opensAt < today) return { ok: false, error: 'That day has already passed — pick a future date.' };
  var all = capsules || [];
  if (all.length >= MAX_CAPSULES) return { ok: false, error: 'The capsule is full (50 notes) — take one out first.' };
  return { ok: true, title: cleanTitle, message: cleanMessage, opensAt: opensAt };
}

// --- Page wiring ---

if (typeof document !== 'undefined') {
  (function () {
    var titleInput = document.getElementById('capsuleTitle');
    var messageInput = document.getElementById('capsuleMessage');
    var dateInput = document.getElementById('capsuleDate');
    var sealBtn = document.getElementById('sealBtn');
    var statusEl = document.getElementById('capsuleStatus');
    var countEl = document.getElementById('capsuleCount');
    var sealedListEl = document.getElementById('sealedList');
    var openedListEl = document.getElementById('openedList');
    var sealedEmptyEl = document.getElementById('sealedEmpty');
    var openedEmptyEl = document.getElementById('openedEmpty');
    if (!sealBtn) return;

    var user = 'Unknown';
    try {
      user = localStorage.getItem('charlotte-user') || 'Unknown';
    } catch (e) {}

    var capsules = [];
    var busy = false;
    // Whether the first load has settled, which load is newest, and
    // whether the capsule itself loaded — a slow first response must
    // not overwrite a newer save, and in fallback mode (the load
    // failed) sealing is off: the page only has the two starter
    // notes then, so a save would be checked against the wrong
    // capsule.
    var loaded = false;
    var loadToken = 0;
    var online = false;
    // Which note had the keyboard focus, so a re-render can put it
    // back — taking a note out destroys its own × button.
    var focusedId = null;

    var todayKey = perthDateKey();
    if (dateInput) {
      dateInput.min = nextDateKey(todayKey);
      dateInput.max = MAX_OPENS_AT;
    }

    function setStatus(message, isError) {
      if (!statusEl) return;
      statusEl.textContent = message || '';
      statusEl.classList.toggle('error', Boolean(isError));
    }

    function refreshButtons() {
      if (sealBtn) sealBtn.disabled = busy || !loaded || !online;
    }

    function setBusy(value) {
      busy = value;
      refreshButtons();
    }

    function renderCount() {
      if (!countEl) return;
      countEl.textContent = !loaded
        ? 'Loading the capsule…'
        : countSealed(capsules, todayKey) + (countSealed(capsules, todayKey) === 1 ? ' note sealed' : ' notes sealed')
          + ' · ' + countOpened(capsules, todayKey) + (countOpened(capsules, todayKey) === 1 ? ' note opened' : ' notes opened');
    }

    function removeButton(capsule) {
      var remove = document.createElement('button');
      remove.type = 'button';
      remove.className = 'remove-capsule';
      remove.textContent = '×';
      remove.dataset.id = capsule.id;
      // Untitled notes would all read the same — the opening date
      // tells them apart.
      remove.setAttribute('aria-label', 'Take back: ' + (capsule.title || 'note opening ' + formatOpenDate(capsule.opensAt)));
      remove.addEventListener('click', function () { onRemove(capsule); });
      return remove;
    }

    function renderLists() {
      var ordered = sortCapsules(capsules, todayKey);
      var sealed = ordered.filter(function (c) { return !isOpen(c, todayKey); });
      var opened = ordered.filter(function (c) { return isOpen(c, todayKey); });
      if (sealedListEl) {
        sealedListEl.innerHTML = '';
        sealed.forEach(function (capsule) {
          var li = document.createElement('li');
          li.className = 'capsule sealed';
          var lock = document.createElement('div');
          lock.className = 'capsule-lock';
          lock.textContent = '🔒';
          li.appendChild(lock);
          var body = document.createElement('div');
          body.className = 'capsule-body';
          var title = document.createElement('strong');
          title.textContent = capsule.title || 'A sealed note';
          body.appendChild(title);
          var meta = document.createElement('p');
          var days = daysUntil(capsule.opensAt, todayKey);
          meta.textContent = 'Sealed by ' + capsule.from + ' · opens ' + formatOpenDate(capsule.opensAt)
            + (days === 1 ? ' · tomorrow' : ' · in ' + days + ' days');
          body.appendChild(meta);
          li.appendChild(body);
          if (canRemove(capsule, user)) li.appendChild(removeButton(capsule));
          sealedListEl.appendChild(li);
        });
      }
      if (openedListEl) {
        openedListEl.innerHTML = '';
        opened.forEach(function (capsule) {
          var li = document.createElement('li');
          li.className = 'capsule opened';
          var body = document.createElement('div');
          body.className = 'capsule-body';
          var title = document.createElement('strong');
          title.textContent = capsule.title || 'A note';
          body.appendChild(title);
          var note = document.createElement('p');
          note.className = 'capsule-note';
          note.textContent = capsule.message;
          body.appendChild(note);
          var meta = document.createElement('p');
          meta.className = 'capsule-meta';
          meta.textContent = 'Sealed by ' + capsule.from + ' · opened ' + formatOpenDate(capsule.opensAt);
          body.appendChild(meta);
          li.appendChild(body);
          if (canRemove(capsule, user)) li.appendChild(removeButton(capsule));
          openedListEl.appendChild(li);
        });
      }
      if (sealedEmptyEl) sealedEmptyEl.hidden = !loaded || sealed.length > 0;
      if (openedEmptyEl) openedEmptyEl.hidden = !loaded || opened.length > 0;
    }

    function render() {
      // "Today" is worked out fresh on every render, so a tab left
      // open past midnight shows the new day's notes, not
      // yesterday's, and the date picker stops offering yesterday.
      var freshToday = perthDateKey();
      if (freshToday !== todayKey) {
        todayKey = freshToday;
        if (dateInput) dateInput.min = nextDateKey(todayKey);
      }
      renderCount();
      renderLists();
      refreshButtons();
      if (focusedId) {
        var again = document.querySelector('[data-id="' + focusedId + '"]');
        if (again) {
          again.focus();
        } else if (statusEl) {
          // The note is gone — it was taken out — so focus the
          // status instead, which also scrolls it into view on a
          // phone.
          statusEl.focus();
        }
        focusedId = null;
      }
    }

    async function load() {
      var token = ++loadToken;
      try {
        const res = await fetch('/api/time-capsule');
        const data = await res.json();
        // A newer load has taken over — this response is stale and
        // must not overwrite the newer list.
        if (token !== loadToken) return;
        if (!res.ok || !Array.isArray(data.capsules)) {
          throw new Error(data && data.error ? data.error : 'Could not load the capsule');
        }
        capsules = data.capsules;
        loaded = true;
        online = true;
        render();
      } catch (e) {
        if (token !== loadToken) return;
        online = false;
        loaded = true;
        // No made-up notes on a failed load: showing the two
        // starter notes from the page would bring back notes that
        // were taken out, and offer to remove notes that are not
        // really there. An empty capsule and an honest error instead.
        render();
        setStatus(capsules.length
          ? 'Couldn’t refresh the capsule — showing what was last saved.'
          : 'Couldn’t reach the capsule — please check your connection and try again.', true);
      } finally {
        refreshButtons();
      }
    }

    // A tab left open past midnight, or one that failed to load:
    // when it comes back into view, reload if the day has changed
    // or the capsule never loaded — newly opened notes only arrive
    // with a fresh load, since the server blanks sealed ones.
    document.addEventListener('visibilitychange', function () {
      if (document.hidden) return;
      if (!online || perthDateKey() !== todayKey) load();
    });

    async function post(body) {
      const res = await fetch('/api/time-capsule', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(body)
      });
      // A dropped connection or an error page is not JSON — read
      // it safely so a technical message never reaches the screen.
      const data = await res.json().catch(function () { return {}; });
      if (!res.ok || !data.ok) {
        const error = new Error(data.error || 'Could not save — please try again.');
        error.fromApi = true;
        throw error;
      }
      return data;
    }

    // Taking a note back is one tap with no undo, so ask first —
    // the same confirm the bucket list and reasons jar use. The
    // site dialog (window.siteDialog) is the only confirm on the
    // site — the browser's own confirm is swallowed in some web
    // views, which is how deletes broke before. If dialog.js failed
    // to load, load it on demand instead of removing blind.
    var siteDialogPromise = null;
    function ensureSiteDialog() {
      if (window.siteDialog && typeof window.siteDialog.confirm === 'function') return Promise.resolve(window.siteDialog);
      if (!siteDialogPromise) {
        siteDialogPromise = new Promise(function (resolve, reject) {
          var script = document.createElement('script');
          script.src = '/assets/js/dialog.js?v=2';
          script.onload = function () { resolve(window.siteDialog); };
          script.onerror = function () { siteDialogPromise = null; reject(new Error('Could not load the site dialog')); };
          document.head.appendChild(script);
        });
      }
      return siteDialogPromise;
    }

    async function confirmRemove(capsule) {
      var dialog = await ensureSiteDialog();
      if (!dialog || typeof dialog.confirm !== 'function') throw new Error('Could not load the site dialog');
      var opened = isOpen(capsule, todayKey);
      return dialog.confirm('Take “' + (capsule.title || 'this note') + '” back out of the capsule?', {
        title: 'Take this note back?',
        confirmText: 'Take it back',
        cancelText: opened ? 'Keep it' : 'Keep it sealed',
        danger: true
      });
    }

    async function onRemove(capsule) {
      if (busy) return;
      var confirmed;
      try {
        confirmed = await confirmRemove(capsule);
      } catch (e) {
        setStatus('Could not ask first — please try again.', true);
        return;
      }
      if (!confirmed) return;
      setBusy(true);
      focusedId = capsule.id;
      setStatus('Taking it back…');
      try {
        const data = await post({ action: 'remove', id: capsule.id, by: user });
        capsules = data.capsules;
        render();
        setStatus('Taken back — the note is out of the capsule.');
      } catch (e) {
        await load();
        setStatus(e.fromApi ? e.message : 'Could not save — please try again.', true);
      } finally {
        setBusy(false);
      }
    }

    sealBtn.addEventListener('click', async function () {
      if (busy) return;
      if (!loaded) {
        setStatus('Still loading the capsule — one moment.', true);
        return;
      }
      if (!online) {
        setStatus('Couldn’t reach the capsule — sealing is off until it loads.', true);
        return;
      }
      var checked = validateCapsule(capsules, titleInput.value, messageInput.value, dateInput.value, todayKey);
      if (!checked.ok) {
        setStatus(checked.error, true);
        return;
      }
      setBusy(true);
      // The fields go quiet while the save runs, so a half-typed
      // edit cannot be wiped when they are cleared below.
      titleInput.disabled = true;
      messageInput.disabled = true;
      dateInput.disabled = true;
      setStatus('Sealing your note…');
      try {
        const data = await post({ action: 'add', title: checked.title, message: checked.message, opensAt: checked.opensAt, from: user });
        capsules = data.capsules;
        titleInput.value = '';
        messageInput.value = '';
        dateInput.value = '';
        render();
        setStatus('Sealed! It opens on ' + formatOpenDate(checked.opensAt) + '. 🔒');
      } catch (err) {
        await load();
        setStatus(err.fromApi ? err.message : 'Could not save — please try again.', true);
      } finally {
        titleInput.disabled = false;
        messageInput.disabled = false;
        dateInput.disabled = false;
        setBusy(false);
        // Disabling the focused button drops focus to the page, so
        // put it back on the button once it is live again.
        sealBtn.focus();
      }
    });

    renderCount();
    load();
  })();
}
