// Pin hub rows to the top. Each row gets a 📌 button; pinning moves the row into
// the Pinned section at the top of the hub, and unpinning sends it back home.
//
// Pins are per device, in localStorage. They describe how one person arranges
// their own hub, so pinning on one phone never rearranges the hub on the other
// person's phone. The pure helpers are exported so tests can check the pin
// maths without a DOM.
//
// The pin button is NOT inside the row's link: each row is wrapped in a div
// and the button sits beside the link in that wrapper. A button inside a link
// still follows the link when tapped, because the click bubbles to the anchor.
// The wrapper is also what keeps the button safe when a row rewrites its own
// content — the Next up card replaces its innerHTML on every update.

// The localStorage key holding the pinned row keys, in pin order.
export const PIN_STORAGE_KEY = 'charlotte-pinned-rows';

// Read the pinned keys. Anything that is not a JSON array of non-empty
// strings is treated as no pins, so a corrupt or hand-edited value never
// breaks the hub.
export function readPins(storage) {
  try {
    const raw = storage.getItem(PIN_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((item) => typeof item === 'string' && item.length > 0);
  } catch {
    return [];
  }
}

// Save the pinned keys. A storage failure (private mode, full) just means
// the pins do not stick — the row still moves for this visit.
export function savePins(storage, pins) {
  try {
    storage.setItem(PIN_STORAGE_KEY, JSON.stringify(pins));
  } catch {
    // Pins do not stick, exactly as if storage were unavailable.
  }
}

// Toggle one key: pinning appends it (first pinned stays first), unpinning
// drops it and leaves the rest in order.
export function togglePin(pins, key) {
  const at = pins.indexOf(key);
  if (at === -1) return [...pins, key];
  return pins.filter((_, index) => index !== at);
}

// Drop pinned keys for rows that no longer exist on the hub, so a removed
// page never leaves a phantom pin behind.
export function prunePins(pins, knownKeys) {
  const known = new Set(knownKeys);
  return [...new Set(pins.filter((key) => known.has(key)))];
}

// Return a new list so an undo can restore the exact previous order.
export function shiftPin(pins, key, direction) {
  const from = pins.indexOf(key);
  const to = from + direction;
  if (from < 0 || to < 0 || to >= pins.length || Math.abs(direction) !== 1) return pins;
  const result = pins.slice();
  [result[from], result[to]] = [result[to], result[from]];
  return result;
}

// --- Browser wiring: pin buttons, the Pinned section, move rows. ---
if (typeof document !== 'undefined') {
  (function initHubPins() {
    const wrap = document.querySelector('.calm-wrap');
    const pinnedSection = document.getElementById('pinnedSection');
    const pinnedRows = document.getElementById('pinnedRows');
    if (!wrap || !pinnedSection || !pinnedRows) return;
    const rows = Array.from(wrap.querySelectorAll('.calm-row'));
    if (!rows.length) return;

    // A row's key is its link, except the Next up card: it shares
    // calendar.html with the Calendar row, so it carries its own id.
    function rowKey(row) {
      return row.dataset.pinId || row.getAttribute('href') || '';
    }
    function rowTitle(row) {
      // The Next up card's title is the live countdown text, which changes
      // as it loads — its pin label uses the steady name.
      if (row.dataset.pinId === 'next-up') return 'Next up together';
      const title = row.querySelector('.calm-title');
      return (title ? title.textContent : row.getAttribute('href') || 'this row').trim();
    }

    // Wrap each row so its pin button sits beside the link, not inside it,
    // and remember where each wrapper lives when it is not pinned —
    // unpinning puts it back in its original spot, in the original order,
    // no matter how many rows were pinned or unpinned in between.
    // Leave a stable marker even beside non-pinnable cards such as Photo of the day.
    const home = new Map();
    const wrappers = new Map();
    rows.forEach((row) => {
      const key = rowKey(row);
      // If two rows ever share a key, the second is skipped: pinning by key
      // could not tell them apart, so a second pin button would be broken.
      if (!key || wrappers.has(key)) return;
      const holder = document.createElement('div');
      holder.className = 'calm-row-wrap';
      holder.dataset.pinKey = key;
      row.parentNode.insertBefore(holder, row);
      holder.appendChild(row);
      row.classList.add('has-pin');
      wrappers.set(key, holder);
      const marker = document.createComment('home of ' + key);
      holder.parentNode.insertBefore(marker, holder);
      home.set(holder, marker);
    });
    function restoreRow(holder) {
      const marker = home.get(holder);
      marker.parentNode.insertBefore(holder, marker.nextSibling);
    }

    let storage;
    try { storage = localStorage; } catch { /* Storage blocked. Keep this visit usable. */ }
    let pins = prunePins(readPins(storage), rows.map(rowKey));
    savePins(storage, pins);
    const arrange = document.getElementById('arrangePins');
    const feedback = document.getElementById('pinFeedback');
    const message = document.getElementById('pinMessage');
    const undo = document.getElementById('undoPin');
    let arranging = false;
    let previous = null;
    let timer;

    function refreshSection() {
      pinnedSection.hidden = pins.length === 0;
      if (!arrange) return;
      arrange.hidden = pins.length < 2;
      if (pins.length < 2) arranging = false;
      arrange.setAttribute('aria-pressed', String(arranging));
      arrange.textContent = arranging ? 'Done' : 'Arrange';
      pinnedSection.classList.toggle('arranging', arranging);
      for (const [i, key] of pins.entries()) {
        const holder = wrappers.get(key);
        if (arranging && !holder.querySelector('.pin-order')) {
          addArrows(holder, holder.querySelector('.calm-row'), key);
        }
        for (const button of holder.querySelectorAll('[data-shift]')) {
          button.disabled = Number(button.dataset.shift) < 0 ? i === 0 : i === pins.length - 1;
        }
      }
    }

    function dismiss() {
      if (feedback) feedback.hidden = true;
      clearTimeout(timer);
      previous = null;
    }

    function notify(text, before, key) {
      if (!feedback) return;
      previous = { pins: before, key };
      feedback.hidden = false;
      message.textContent = text;
      clearTimeout(timer);
      timer = setTimeout(() => {
        if (!feedback.contains(document.activeElement)) dismiss();
      }, 8500);
    }
    feedback?.addEventListener('focusout', e => {
      if (!feedback.contains(e.relatedTarget)) dismiss();
    });
    undo?.addEventListener('click', () => {
      if (!previous) return;
      const { pins: before, key } = previous;
      pins = before;
      moveRow(key, pins.includes(key));
      for (const item of pins) pinnedRows.appendChild(wrappers.get(item));
      savePins(storage, pins);
      refreshSection();
      dismiss();
      const holder = wrappers.get(key);
      const target = arranging ? holder.querySelector('[data-shift]:enabled') : holder.querySelector('.pin-btn');
      target?.focus({preventScroll: true});
    });
    arrange?.addEventListener('click', () => {
      arranging = !arranging;
      refreshSection();
    });

    function addArrows(holder, row, key) {
      if (!arrange) return;
      const controls = document.createElement('div');
      controls.className = 'pin-order';
      for (const step of [-1, 1]) {
        const arrow = document.createElement('button');
        arrow.type = 'button';
        arrow.dataset.shift = String(step);
        arrow.textContent = step === -1 ? '↑' : '↓';
        arrow.setAttribute('aria-label', 'Move ' + rowTitle(row) + (step === -1 ? ' up' : ' down'));
        arrow.onclick = () => {
          const before = pins;
          pins = shiftPin(pins, key, step);
          if (before === pins) return;
          const neighbour = wrappers.get(before[before.indexOf(key) + step]);
          pinnedRows.insertBefore(holder, step < 0 ? neighbour : neighbour.nextSibling);
          savePins(storage, pins);
          refreshSection();
          (arrow.disabled ? controls.querySelector(':enabled') : arrow).focus({preventScroll:true});
          holder.scrollIntoView({block:'nearest'});
          notify(rowTitle(row) + ' · ' + (pins.indexOf(key)+1) + ' of ' + pins.length, before, key);
        };
        controls.appendChild(arrow);
      }
      holder.appendChild(controls);
    }

    function setPinned(row, holder, pinned) {
      const button = holder.querySelector('.pin-btn');
      row.classList.toggle('is-pinned', pinned);
      if (button) {
        button.setAttribute('aria-pressed', String(pinned));
        button.setAttribute('aria-label', (pinned ? 'Unpin ' : 'Pin ') + rowTitle(row) + (pinned ? '' : ' to the top'));
        button.title = pinned ? 'Unpin' : 'Pin to the top';
      }
    }

    function moveRow(key, pinned) {
      const holder = wrappers.get(key);
      const row = holder && holder.querySelector('.calm-row');
      if (!holder || !row) return;
      setPinned(row, holder, pinned);
      if (pinned) pinnedRows.appendChild(holder);
      else restoreRow(holder);
      refreshSection();
    }

    rows.forEach((row) => {
      const key = rowKey(row);
      const holder = wrappers.get(key);
      if (!key || !holder || holder.querySelector('.calm-row') !== row) return;
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'pin-btn';
      button.textContent = '📌';
      button.addEventListener('click', () => {
        const before = pins;
        pins = togglePin(pins, key);
        savePins(storage, pins);
        const pinned = pins.includes(key);
        moveRow(key, pinned);
        notify((pinned ? 'Pinned ' : 'Unpinned ') + rowTitle(row), before, key);
      });
      holder.appendChild(button);
      setPinned(row, holder, pins.includes(key));
    });
    // Apply the saved pins in pin order, so the pinned section lists them
    // the way they were pinned, not in page order.
    pins.forEach((key) => moveRow(key, true));
    refreshSection();
  })();
}
