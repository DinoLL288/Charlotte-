// Date bingo — a shared 5×5 card of cute things to do together.
// Tick a square when you've done it; finish a row, column or
// diagonal and the line is claimed for 5 tokens. Pure helpers are
// exported so tests can check them without a DOM.

export const LINE_TOKENS = 5;

// A line key ("row-2", "col-4", "diag-0") as words for the page.
export function lineLabel(key) {
  if (typeof key !== 'string') return '';
  if (key.startsWith('row-')) return 'Row ' + (Number(key.slice(4)) + 1);
  if (key.startsWith('col-')) return 'Column ' + (Number(key.slice(4)) + 1);
  if (key === 'diag-0') return 'Diagonal ↘';
  if (key === 'diag-1') return 'Diagonal ↙';
  return '';
}

// Can this person untick this square? Only the person who ticked
// it can — and the free square stays ticked.
export function canUntick(square, user) {
  if (!square || square.free) return false;
  if (!square.doneBy) return false;
  return square.doneBy === user;
}

// How many squares are ticked, free square included.
export function countDone(card) {
  if (!Array.isArray(card)) return 0;
  return card.filter(function (square) { return Boolean(square && square.doneBy); }).length;
}

if (typeof document !== 'undefined') {
  (function () {
    var gridEl = document.getElementById('bingoGrid');
    var statusEl = document.getElementById('bingoStatus');
    var countEl = document.getElementById('bingoCount');
    var linesEl = document.getElementById('bingoLines');
    var newCardBtn = document.getElementById('bingoNewCard');
    var dealBtn = document.getElementById('bingoDeal');
    var emptyEl = document.getElementById('bingoEmpty');
    var tokenEl = document.getElementById('tokenCount');
    if (!gridEl) return;

    var user = 'Unknown';
    try {
      user = localStorage.getItem('charlotte-user') || 'Unknown';
    } catch (e) {}

    var card = [];
    var claimed = [];
    var tokenBalance = 0;
    var pendingTokens = 0;
    var flushTimer = null;
    var busy = false;

    function setStatus(message, isError) {
      if (!statusEl) return;
      statusEl.textContent = message || '';
      statusEl.classList.toggle('error', Boolean(isError));
    }

    function updateTokenCount() {
      if (tokenEl) tokenEl.textContent = tokenBalance;
    }

    function flushTokens() {
      if (pendingTokens <= 0) return;
      var amount = pendingTokens;
      pendingTokens = 0;
      if (flushTimer) {
        clearTimeout(flushTimer);
        flushTimer = null;
      }
      fetch('/api/question-room', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          action: 'playful-award',
          user: user,
          amount: Math.min(amount, 50)
        })
      })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.state) {
            tokenBalance = j.state.tokens[user] || 0;
            updateTokenCount();
          }
        })
        .catch(function () {
          pendingTokens += amount;
        }); // re-queue on failure
    }

    function scheduleFlush() {
      if (flushTimer) clearTimeout(flushTimer);
      flushTimer = setTimeout(flushTokens, 800);
    }

    function addTokens(n) {
      tokenBalance += n;
      pendingTokens += n;
      updateTokenCount();
      scheduleFlush();
    }

    function loadTokens() {
      fetch('/api/question-room?view=playful-state', { cache: 'no-store' })
        .then(function (r) { return r.json(); })
        .then(function (s) {
          tokenBalance = (s.tokens && s.tokens[user]) || 0;
          updateTokenCount();
        })
        .catch(function () {});
    }

    function render() {
      gridEl.replaceChildren();
      card.forEach(function (square, index) {
        var cell = document.createElement('button');
        cell.type = 'button';
        cell.className = 'bingo-cell' + (square.doneBy ? ' done' : '') + (square.free ? ' free' : '');
        cell.setAttribute('aria-pressed', square.doneBy ? 'true' : 'false');
        cell.setAttribute('aria-label', square.text + (square.doneBy ? ' — done by ' + square.doneBy : ' — not done yet'));
        var emoji = document.createElement('span');
        emoji.className = 'bingo-emoji';
        emoji.textContent = square.emoji || '';
        var label = document.createElement('span');
        label.className = 'bingo-label';
        label.textContent = square.text;
        cell.append(emoji, label);
        if (square.doneBy && square.doneBy !== 'Free') {
          var by = document.createElement('span');
          by.className = 'bingo-by';
          by.textContent = square.doneBy;
          cell.appendChild(by);
        }
        cell.addEventListener('click', function () { onCell(index); });
        gridEl.appendChild(cell);
      });
      if (countEl) countEl.textContent = countDone(card) + ' of 25 done';
      if (linesEl) {
        linesEl.textContent = claimed.length
          ? 'Lines claimed: ' + claimed.map(lineLabel).join(', ') + ' — ' + (claimed.length * LINE_TOKENS) + ' tokens earned'
          : 'No lines claimed yet — finish a row, column or diagonal for 5 tokens.';
      }
      if (emptyEl) emptyEl.hidden = card.length > 0;
      if (newCardBtn) newCardBtn.hidden = card.length === 0;
    }

    async function postAction(body) {
      const res = await fetch('/api/date-bingo', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(body)
      });
      const data = await res.json().catch(function () { return {}; });
      if (!res.ok) throw new Error(data.error || 'Could not save — please try again');
      return data;
    }

    async function onCell(index) {
      if (busy) return;
      var square = card[index];
      if (!square) return;
      busy = true;
      try {
        if (square.doneBy) {
          if (!canUntick(square, user)) {
            setStatus(square.free
              ? 'The free square stays ticked — a hug is always done.'
              : 'Only ' + square.doneBy + ' can untick that one.', true);
            return;
          }
          const data = await postAction({ action: 'untick', index: index, by: user });
          card = data.card;
          claimed = data.claimed;
          render();
          setStatus('Unticked — no harm done.');
        } else {
          const data = await postAction({ action: 'tick', index: index, by: user });
          card = data.card;
          claimed = data.claimed;
          render();
          if (data.newLines && data.newLines.length) {
            addTokens(data.newLines.length * LINE_TOKENS);
            setStatus('Bingo! ' + data.newLines.map(lineLabel).join(' and ') + ' complete — +' + (data.newLines.length * LINE_TOKENS) + ' tokens! 🎉');
          } else {
            setStatus('Ticked! ' + (25 - countDone(card)) + ' squares to go.');
          }
        }
      } catch (e) {
        setStatus(e.message || 'Could not save — please try again', true);
      } finally {
        busy = false;
      }
    }

    async function dealCard() {
      if (busy) return;
      if (card.length) {
        const confirmed = await window.siteDialog.confirm(
          'Dealing a fresh card clears this one — every tick on it goes with it.',
          { title: 'Start a fresh card?', confirmText: 'Deal a new card', danger: true }
        );
        if (!confirmed) return;
      }
      busy = true;
      setStatus('Dealing a fresh card…');
      try {
        const data = await postAction({ action: 'new-card', by: user });
        card = data.card;
        claimed = data.claimed;
        render();
        setStatus('Fresh card dealt — 25 new things to do together!');
      } catch (e) {
        setStatus(e.message || 'Could not save — please try again', true);
      } finally {
        busy = false;
      }
    }

    async function load() {
      setStatus('Loading your card…');
      try {
        const res = await fetch('/api/date-bingo', { cache: 'no-store' });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'The bingo card could not load right now');
        card = Array.isArray(data.card) ? data.card : [];
        claimed = Array.isArray(data.claimed) ? data.claimed : [];
        render();
        setStatus(card.length ? '' : 'No card yet — deal your first one below.');
      } catch (e) {
        setStatus(e.message || 'The bingo card could not load right now', true);
      }
    }

    if (newCardBtn) newCardBtn.addEventListener('click', dealCard);
    if (dealBtn) dealBtn.addEventListener('click', dealCard);
    window.addEventListener('beforeunload', flushTokens);
    loadTokens();
    load();
  })();
}
