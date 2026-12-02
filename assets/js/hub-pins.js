// Pin hub rows to the top — a little 📌 on every hub row. Tapping it
// moves that row into a Pinned section at the top of the hub; tapping
// again sends it back home, to its original spot in its section.
//
// Pins are per device, in localStorage: they are about how one person
// arranges their own hub, so pinning on your phone never rearranges
// the hub on the other person's phone. Pure helpers are exported so
// tests can check the pin maths without a DOM.

// The localStorage key holding the pinned row keys, in pin order.
export const PIN_STORAGE_KEY = 'charlotte-pinned-rows';

// Read the pinned keys: anything that is not a JSON array of
// non-empty strings is treated as no pins, so a corrupt or
// hand-edited value never breaks the hub.
export function readPins(storage) {
  try {
    const raw = storage.getItem(PIN_STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter(item => typeof item === 'string' && item.length > 0);
  } catch {
    return [];
  }
}

// Save the pinned keys. A storage failure (private mode, full) just
// means the pins do not stick — the row still moves for this visit.
export function savePins(storage, pins) {
  try {
    storage.setItem(PIN_STORAGE_KEY, JSON.stringify(pins));
  } catch {
    // Pins do not stick, exactly as if storage were unavailable.
  }
}

// Toggle one key: pinning appends it (first pinned stays first),
// unpinning drops it and leaves the rest in order.
export function togglePin(pins, key) {
  const at = pins.indexOf(key);
  if (at === -1) return [...pins, key];
  return pins.filter((_, index) => index !== at);
}

// Drop pinned keys for rows that no longer exist on the hub, so a
// removed page never leaves a phantom pin behind.
export function prunePins(pins, knownKeys) {
  const known = new Set(knownKeys);
  return pins.filter(key => known.has(key));
}

// --- Browser wiring: pin buttons, the Pinned section, move rows. ---
if (typeof document !== 'undefined' && typeof localStorage !== 'undefined') {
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
      const title = row.querySelector('.calm-title');
      return (title ? title.textContent : row.getAttribute('href') || 'this row').trim();
    }

    // Where each row lives when it is not pinned, so unpinning puts
    // it back in its original spot, in the original order, no matter
    // how many rows were pinned or unpinned in between.
    const home = new Map();
    rows.forEach((row, index) => {
      home.set(row, { parent: row.parentNode, index });
    });
    function restoreRow(row) {
      const place = home.get(row);
      if (!place) return;
      const siblings = Array.from(place.parent.querySelectorAll('.calm-row'));
      const after = siblings.find(other => (home.get(other)?.index ?? 0) > place.index);
      if (after) place.parent.insertBefore(row, after);
      else place.parent.appendChild(row);
    }

    let pins = prunePins(readPins(localStorage), rows.map(rowKey));
    savePins(localStorage, pins);

    function refreshSection() {
      pinnedSection.hidden = pins.length === 0;
    }

    function setPinned(row, pinned) {
      const button = row.querySelector('.pin-btn');
      row.classList.toggle('is-pinned', pinned);
      if (button) {
        button.setAttribute('aria-pressed', String(pinned));
        button.setAttribute('aria-label', (pinned ? 'Unpin ' : 'Pin ') + rowTitle(row) + (pinned ? '' : ' to the top'));
        button.title = pinned ? 'Unpin' : 'Pin to the top';
      }
    }

    function moveRow(row, pinned) {
      setPinned(row, pinned);
      if (pinned) pinnedRows.appendChild(row);
      else restoreRow(row);
      refreshSection();
    }

    rows.forEach(row => {
      const key = rowKey(row);
      if (!key) return;
      const button = document.createElement('span');
      button.className = 'pin-btn';
      button.setAttribute('role', 'button');
      button.tabIndex = 0;
      button.textContent = '📌';
      button.addEventListener('click', event => {
        // The button sits inside the row's link: stop the tap here or
        // it would follow the link instead of pinning.
        event.preventDefault();
        event.stopPropagation();
        pins = togglePin(pins, key);
        savePins(localStorage, pins);
        moveRow(row, pins.includes(key));
      });
      button.addEventListener('keydown', event => {
        if (event.key !== 'Enter' && event.key !== ' ') return;
        event.preventDefault();
        event.stopPropagation();
        pins = togglePin(pins, key);
        savePins(localStorage, pins);
        moveRow(row, pins.includes(key));
      });
      row.appendChild(button);
    });
    // Apply the saved pins in pin order, so the pinned section lists
    // them the way they were pinned, not in page order.
    pins.forEach(key => {
      const row = rows.find(candidate => rowKey(candidate) === key);
      if (row) moveRow(row, true);
    });
    refreshSection();
  })();
}
