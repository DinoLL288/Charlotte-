// Reasons jar — a jar full of reasons why. Pull one out whenever you
// need a reminder. Pure helpers are exported so tests can check the
// picking and date logic without a DOM.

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

export const CUSTOM_KEY = 'reasons-jar-custom';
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
// same index.
export function hashString(str) {
  var h = 5381;
  for (var i = 0; i < str.length; i++) {
    h = ((h << 5) + h + str.charCodeAt(i)) >>> 0;
  }
  return h;
}

// Today’s reason: the same for both of you on the same day, so you can
// share it.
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

// Every reason in the jar: the built-in ones plus your own.
export function allReasons(custom) {
  return DEFAULT_REASONS.concat(custom || []);
}

export function loadCustomReasons(storage) {
  try {
    var raw = storage.getItem(CUSTOM_KEY);
    if (!raw) return [];
    var parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(function (r) { return typeof r === 'string' && r.trim(); }).slice(0, MAX_CUSTOM_REASONS);
  } catch (e) { return []; }
}

export function saveCustomReasons(storage, list) {
  try { storage.setItem(CUSTOM_KEY, JSON.stringify(list)); } catch (e) {}
}

// Add a reason of your own. Returns { ok, list } or { ok: false, error }.
export function addCustomReason(list, text) {
  var clean = (text || '').trim();
  if (!clean) return { ok: false, error: 'Type a reason first!' };
  if (clean.length > MAX_REASON_LENGTH) return { ok: false, error: 'Keep it under 120 characters.' };
  if (allReasons(list).some(function (r) { return r.toLowerCase() === clean.toLowerCase(); })) {
    return { ok: false, error: 'That reason is already in the jar!' };
  }
  if (list.length >= MAX_CUSTOM_REASONS) return { ok: false, error: 'The jar is full (50 of your own) — remove one first.' };
  return { ok: true, list: list.concat([clean]) };
}

export function removeCustomReason(list, index) {
  if (index < 0 || index >= list.length) return list.slice();
  var next = list.slice();
  next.splice(index, 1);
  return next;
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

    var customReasons = loadCustomReasons(storage);
    var pulls = loadPullCount(storage);
    var lastIndex = -1;

    function renderCount() {
      countEl.textContent = pulls + (pulls === 1 ? ' reason pulled' : ' reasons pulled') + ' · ' + allReasons(customReasons).length + ' reasons in the jar';
    }

    function renderToday() {
      todayEl.textContent = reasonForDate(allReasons(customReasons), dateKey()) || '';
    }

    function renderCustomList() {
      customListEl.innerHTML = '';
      customReasons.forEach(function (reason, i) {
        var li = document.createElement('li');
        var span = document.createElement('span');
        span.textContent = reason;
        var remove = document.createElement('button');
        remove.type = 'button';
        remove.className = 'remove-reason';
        remove.textContent = '×';
        remove.setAttribute('aria-label', 'Remove ' + reason);
        remove.addEventListener('click', function () {
          customReasons = removeCustomReason(customReasons, i);
          saveCustomReasons(storage, customReasons);
          renderCustomList();
          renderCount();
          renderToday();
        });
        li.appendChild(span);
        li.appendChild(remove);
        customListEl.appendChild(li);
      });
    }

    function showSlip(reason) {
      slipTextEl.textContent = reason;
      slipEl.hidden = false;
      // Restart the pop animation on every pull.
      slipEl.classList.remove('pop');
      void slipEl.offsetWidth;
      slipEl.classList.add('pop');
      againBtn.hidden = false;
    }

    function pull() {
      var reasons = allReasons(customReasons);
      if (!reasons.length) {
        statusEl.textContent = 'The jar is empty — add a reason below!';
        return;
      }
      var picked = pickReason(reasons, lastIndex);
      lastIndex = picked.index;
      pulls += 1;
      savePullCount(storage, pulls);
      renderCount();
      showSlip(picked.reason);
      statusEl.textContent = 'Here’s one for you. 🩷';
    }

    pullBtn.addEventListener('click', pull);
    jarEl.addEventListener('click', pull);
    jarEl.addEventListener('keydown', function (e) {
      if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); pull(); }
    });
    againBtn.addEventListener('click', pull);

    addBtn.addEventListener('click', function () {
      var result = addCustomReason(customReasons, addInput.value);
      if (!result.ok) {
        statusEl.textContent = result.error;
        return;
      }
      customReasons = result.list;
      saveCustomReasons(storage, customReasons);
      addInput.value = '';
      renderCustomList();
      renderCount();
      renderToday();
      statusEl.textContent = 'Your reason is in the jar now! 🫙';
    });
    addInput.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { e.preventDefault(); addBtn.click(); }
    });

    renderCount();
    renderToday();
    renderCustomList();
  })();
}
