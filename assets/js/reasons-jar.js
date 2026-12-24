// Reasons jar — a jar full of reasons why. Pull one out whenever
// you need a reminder. The jar starts with thirty reasons and
// grows with the ones the two of you add — added reasons are
// shared through /api/reasons-jar, so the other person sees them
// too. Pure helpers are exported so tests can check the picking,
// date and validation logic without a DOM.

export const DEFAULT_REASONS = [
  'Your laugh turns a bad day around.',
  'The way you get excited about the little things.',
  'You always save me the last bite. (Most of the time.)',
  'Your good-morning texts are the best part of waking up.',
  'You make boring errands feel like an adventure.',
  'The way you dance when your favourite song comes on.',
  'You remember the small things I tell you.',
  'Your hugs fix things words can’t.',
  'You cheer the loudest, even for my smallest wins.',
  'The way your eyes light up when you talk about something you love.',
  'You make me laugh when I’m trying to be serious.',
  'You’re the first person I want to tell when something good happens.',
  'Your terrible jokes. I pretend not to laugh. I always laugh.',
  'The way you say goodnight, every single night.',
  'You believe in me even when I don’t believe in myself.',
  'Sharing snacks with you is my favourite hobby.',
  'You always know when I need a hug before I do.',
  'The way you sing along, even when you don’t know the words.',
  'You make ordinary days feel special just by being in them.',
  'Your kindness — even to people who don’t deserve it.',
  'The way you get competitive over the silliest games.',
  'You listen. Really listen.',
  'Your sleepy voice in the morning.',
  'The way you look at me like I’m your favourite person.',
  'You make me want to be a better person.',
  'Our inside jokes — nobody else would even get them.',
  'The way you hold my hand like you never want to let go.',
  'You turn my worst days into stories we’ll laugh about later.',
  'Your courage — you face hard things head-on.',
  'Simply put: you’re you. And you’re my favourite.',
];

export const COUNT_KEY = 'reasons-jar-pulled';
export const MAX_CUSTOM_REASONS = 50;
export const MAX_REASON_LENGTH = 120;

// --- Pure helpers ---

// Local YYYY-MM-DD for a Date (defaults to today).
export function dateKey(date) {
  var d = date || new Date();
  var m = String(d.getMonth() + 1).padStart(2, '0');
  var day = String(d.getDate()).padStart(2, '0');
  return d.getFullYear() + '-' + m + '-' + day;
}

// Small deterministic hash (djb2) so a date string always maps to the
// same index. The avalanche at the end matters: consecutive dates
// differ only in the last character, so without it the daily pick
// walks the jar in order instead of jumping around it.
export function hashString(str) {
  var h = 5381;
  for (var i = 0; i < str.length; i++) {
    h = ((h << 5) + h + str.charCodeAt(i)) >>> 0;
  }
  h = Math.imul(h ^ (h >>> 16), 2246822519) >>> 0;
  h = (h ^ (h >>> 13)) >>> 0;
  return h;
}

// Today’s reason: the same for both of you on the same day, so you can
// share it. Reasons are objects with a text field here.
export function reasonForDate(reasons, dateStr) {
  if (!reasons || !reasons.length) return null;
  return reasons[hashString(dateStr || dateKey()) % reasons.length];
}

// Pick a random reason, never the same one twice in a row.
export function pickReason(reasons, lastIndex, randomFn) {
  if (!reasons || !reasons.length) return { reason: null, index: -1 };
  if (reasons.length === 1) return { reason: reasons[0], index: 0 };
  var rnd = randomFn || Math.random;
  var index = Math.floor(rnd() * reasons.length);
  if (index === lastIndex) index = (index + 1) % reasons.length;
  return { reason: reasons[index], index: index };
}

// Can this person take this reason back out of the jar? Only the
// person who added it — a reason that came with the jar has no
// adder, so it stays in.
export function canRemove(reason, user) {
  if (!reason || !reason.addedBy) return false;
  if (user !== 'Luke' && user !== 'Charlotte') return false;
  return reason.addedBy === user;
}

// "Added by Luke · 25 Dec" — the date in Perth time, short and
// readable on a reason chip. Seed reasons carry no adder, so they
// have no label.
export function addedLabel(reason) {
  if (!reason || !reason.addedBy) return '';
  var label = 'Added by ' + reason.addedBy;
  if (reason.addedAt) {
    var when = new Date(reason.addedAt);
    if (!Number.isNaN(when.getTime())) {
      label += ' · ' + when.toLocaleDateString('en-AU', { timeZone: 'Australia/Perth', day: 'numeric', month: 'short' });
    }
  }
  return label;
}

// Check a reason before it is sent: empty, too long, already in the
// jar, or the jar is full of your own. The server checks again —
// this is only so the page can answer straight away.
export function validateReason(reasons, text) {
  var clean = (text || '').trim();
  // A reason of only invisible characters looks empty once shown.
  if (!clean.replace(/[\u200B-\u200D\uFEFF]/g, '')) return { ok: false, error: 'Type a reason first!' };
  if ([...clean].length > MAX_REASON_LENGTH) return { ok: false, error: 'Keep it under 120 characters.' };
  var all = reasons || [];
  if (all.some(function (r) { return r && typeof r.text === 'string' && comparableText(r.text) === comparableText(clean); })) {
    return { ok: false, error: 'That reason is already in the jar!' };
  }
  var addedCount = all.filter(function (r) { return r && r.addedBy; }).length;
  if (addedCount >= MAX_CUSTOM_REASONS) return { ok: false, error: 'The jar is full (50 of your own) — take one out first.' };
  return { ok: true, text: clean };
}

// How two reasons compare for duplicates: same words, whatever the
// spacing or apostrophe style. The stored text stays as typed.
export function comparableText(text) {
  return String(text || '').trim().replace(/\s+/g, ' ').replace(/[\u2019\u2018]/g, "'").toLowerCase();
}

// The thirty the jar came with, as reason objects — what the page
// falls back to when the jar cannot load, and what today's reason
// is picked from, so adding or removing a reason can never move it.
export function seedReasonObjects() {
  return DEFAULT_REASONS.map(function (text, i) {
    return { id: 'seed-' + (i + 1), text: text, addedBy: '', addedAt: '' };
  });
}

export function loadPullCount(storage) {
  try {
    var n = parseInt(storage.getItem(COUNT_KEY), 10);
    return isNaN(n) || n < 0 ? 0 : n;
  } catch (e) { return 0; }
}

export function savePullCount(storage, n) {
  try { storage.setItem(COUNT_KEY, String(n)); } catch (e) {}
}

// --- Page wiring ---

if (typeof document !== 'undefined') {
  (function () {
    var storage = window.localStorage;
    var jarEl = document.getElementById('reasonJar');
    var slipEl = document.getElementById('reasonSlip');
    var slipTextEl = document.getElementById('slipText');
    var pullBtn = document.getElementById('pullBtn');
    var againBtn = document.getElementById('againBtn');
    var statusEl = document.getElementById('jarStatus');
    var countEl = document.getElementById('reasonCount');
    var todayEl = document.getElementById('todayReason');
    var addInput = document.getElementById('customReasonInput');
    var addBtn = document.getElementById('addReasonBtn');
    var customListEl = document.getElementById('customReasons');
    if (!jarEl) return;

    var user = 'Unknown';
    try {
      user = localStorage.getItem('charlotte-user') || 'Unknown';
    } catch (e) {}

    var reasons = [];
    var pulls = loadPullCount(storage);
    var lastIndex = -1;
    var busy = false;
    // Whether the first load has settled, which load is newest, and
    // whether the jar itself loaded — a slow first response must
    // not overwrite a newer save, and in fallback mode (the load
    // failed) adding is off: the page only has the thirty starters
    // then, so a save would be checked against the wrong jar.
    var loaded = false;
    var loadToken = 0;
    var online = false;
    // Which reason had the keyboard focus, so a re-render can put it
    // back — taking a reason out destroys its own × button.
    var focusedId = null;

    function setStatus(message, isError) {
      if (!statusEl) return;
      statusEl.textContent = message || '';
      statusEl.classList.toggle('error', Boolean(isError));
    }

    function refreshButtons() {
      if (pullBtn) pullBtn.disabled = busy || !loaded;
      if (againBtn) againBtn.disabled = busy;
      if (addBtn) addBtn.disabled = busy || !loaded || !online;
      if (jarEl) jarEl.setAttribute('aria-disabled', String(busy || !loaded));
    }

    function setBusy(value) {
      busy = value;
      refreshButtons();
    }

    function renderCount() {
      if (!countEl) return;
      countEl.textContent = !loaded
        ? 'Loading the jar…'
        : pulls + (pulls === 1 ? ' reason pulled' : ' reasons pulled') + ' · ' + reasons.length + ' reasons in the jar';
    }

    function renderToday() {
      if (!todayEl) return;
      // Today's reason comes from the thirty the jar came with, not
      // from the whole jar: the pick is hash % length, so any add or
      // removal would move it during the day, and the two of you
      // could see different reasons.
      var today = reasonForDate(seedReasonObjects(), dateKey());
      todayEl.textContent = today ? today.text : '';
    }

    // The reasons the two of you added, newest last, with a way to
    // take your own back out. The thirty the jar came with are not
    // listed — they are in the jar already. Who added each one is
    // shown on the chip itself, not only in a tooltip — touch and
    // keyboard users cannot see a tooltip.
    function renderAddedList() {
      if (!customListEl) return;
      customListEl.innerHTML = '';
      reasons.forEach(function (reason) {
        if (!reason.addedBy) return;
        var li = document.createElement('li');
        var span = document.createElement('span');
        span.textContent = reason.text;
        span.title = addedLabel(reason);
        li.appendChild(span);
        var by = document.createElement('span');
        by.className = 'reason-by';
        by.textContent = reason.addedBy;
        li.appendChild(by);
        if (canRemove(reason, user)) {
          var remove = document.createElement('button');
          remove.type = 'button';
          remove.className = 'remove-reason';
          remove.textContent = '×';
          remove.dataset.id = reason.id;
          remove.setAttribute('aria-label', 'Take out: ' + reason.text);
          remove.addEventListener('click', function () { onRemove(reason); });
          li.appendChild(remove);
        }
        customListEl.appendChild(li);
      });
    }

    function render() {
      renderCount();
      renderToday();
      renderAddedList();
      refreshButtons();
      if (focusedId && customListEl) {
        var again = customListEl.querySelector('[data-id="' + focusedId + '"]');
        if (again) {
          again.focus();
        } else if (statusEl) {
          // The chip is gone — the reason was taken out — so focus
          // the status instead, which also scrolls it into view on
          // a phone.
          statusEl.focus();
        }
        focusedId = null;
      }
    }

    function showSlip(reason) {
      slipTextEl.textContent = reason.text;
      slipEl.hidden = false;
      // Restart the pop animation on every pull.
      slipEl.classList.remove('pop');
      void slipEl.offsetWidth;
      slipEl.classList.add('pop');
      againBtn.hidden = false;
    }

    function pull() {
      if (busy) return;
      if (!loaded) {
        setStatus('Still loading the jar — one moment.', true);
        return;
      }
      if (!reasons.length) {
        setStatus('The jar is empty — add a reason below!', true);
        return;
      }
      var picked = pickReason(reasons, lastIndex);
      lastIndex = picked.index;
      pulls += 1;
      savePullCount(storage, pulls);
      renderCount();
      showSlip(picked.reason);
      setStatus('Here’s one for you. 🩷');
    }

    async function load() {
      var token = ++loadToken;
      try {
        const res = await fetch('/api/reasons-jar');
        const data = await res.json();
        // A newer load has taken over — this response is stale and
        // must not overwrite the newer list.
        if (token !== loadToken) return;
        if (!res.ok || !Array.isArray(data.reasons)) {
          throw new Error(data && data.error ? data.error : 'Could not load the reasons');
        }
        reasons = data.reasons;
        loaded = true;
        online = true;
        render();
      } catch (e) {
        if (token !== loadToken) return;
        online = false;
        loaded = true;
        if (!reasons.length) {
          // The jar still works offline: the thirty starter reasons
          // live in the page, so a pull and today's reason keep
          // working — only adding is off until the jar loads.
          reasons = seedReasonObjects();
          render();
          setStatus('Couldn’t reach the jar — showing the thirty it came with. Adding is off until it loads.', true);
        } else {
          // A reload after a failed save: keep the good list that
          // is already on screen. Replacing it with the starters
          // would make it look like the added reasons were lost.
          render();
          setStatus('Couldn’t refresh the jar — showing what was last saved.', true);
        }
      } finally {
        refreshButtons();
      }
    }

    async function post(body) {
      const res = await fetch('/api/reasons-jar', {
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

    // Taking a reason back out is one tap with no undo, so ask
    // first — the same confirm the bucket list and love coupons use.
    // The site dialog (window.siteDialog) is the only confirm on
    // the site — the browser's own confirm is swallowed in some web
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

    async function confirmRemove(reason) {
      var dialog = await ensureSiteDialog();
      if (!dialog || typeof dialog.confirm !== 'function') throw new Error('Could not load the site dialog');
      return dialog.confirm('Take “' + reason.text + '” back out of the jar?', {
        title: 'Take this reason out?',
        confirmText: 'Take it out',
        cancelText: 'Keep it',
        danger: true
      });
    }

    async function onRemove(reason) {
      if (busy) return;
      var confirmed;
      try {
        confirmed = await confirmRemove(reason);
      } catch (e) {
        setStatus('Could not ask first — please try again.', true);
        return;
      }
      if (!confirmed) return;
      setBusy(true);
      focusedId = reason.id;
      setStatus('Taking it out…');
      try {
        const data = await post({ action: 'remove', id: reason.id, by: user });
        reasons = data.reasons;
        render();
        setStatus('Taken out — the reason is gone from the jar.');
      } catch (e) {
        await load();
        setStatus(e.fromApi ? e.message : 'Could not save — please try again.', true);
      } finally {
        setBusy(false);
      }
    }

    pullBtn.addEventListener('click', pull);
    jarEl.addEventListener('click', pull);
    jarEl.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); pull(); }
    });
    againBtn.addEventListener('click', pull);

    addBtn.addEventListener('click', async function () {
      if (busy) return;
      if (!loaded) {
        setStatus('Still loading the jar — one moment.', true);
        return;
      }
      if (!online) {
        setStatus('Couldn’t reach the jar — adding is off until it loads.', true);
        return;
      }
      var checked = validateReason(reasons, addInput.value);
      if (!checked.ok) {
        setStatus(checked.error, true);
        return;
      }
      setBusy(true);
      setStatus('Adding your reason…');
      try {
        const data = await post({ action: 'add', text: checked.text, by: user });
        reasons = data.reasons;
        addInput.value = '';
        render();
        setStatus('Your reason is in the jar now! 🫙');
      } catch (err) {
        await load();
        setStatus(err.fromApi ? err.message : 'Could not save — please try again.', true);
      } finally {
        setBusy(false);
      }
    });
    addInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { e.preventDefault(); addBtn.click(); }
    });

    renderCount();
    load();
  })();
}
