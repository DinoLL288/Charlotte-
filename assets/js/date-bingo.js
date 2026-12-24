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
    var cardsPlayed = 0;
    var tokenBalance = 0;
    var pendingTokens = 0;
    var flushTimer = null;
    var retryTimer = null;
    var busy = false;
    // Which cell had the keyboard focus, so a re-render can put it back.
    var focusedIndex = null;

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
      // One award call pays at most 50; anything over that stays
      // queued for the next flush instead of being dropped.
      var amount = Math.min(pendingTokens, 50);
      pendingTokens -= amount;
      if (flushTimer) {
        clearTimeout(flushTimer);
        flushTimer = null;
      }
      fetch('/api/question-room', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        // keepalive so the award still goes out if the page is
        // closing right after a line is claimed.
        keepalive: true,
        body: JSON.stringify({
          action: 'playful-award',
          user: user,
          amount: amount
        })
      })
        .then(function (r) {
          if (!r.ok) throw new Error('Award failed');
          return r.json();
        })
        .then(function (j) {
          // An error reply is JSON too — it must not count as paid.
          if (!j || !j.state) throw new Error('Award failed');
          tokenBalance = j.state.tokens[user] || 0;
          updateTokenCount();
          if (pendingTokens > 0) scheduleFlush();
        })
        .catch(function () {
          // Nothing was paid: re-queue and try again shortly.
          pendingTokens += amount;
          scheduleRetry();
        });
    }

    function scheduleFlush() {
      if (flushTimer) clearTimeout(flushTimer);
      flushTimer = setTimeout(flushTokens, 800);
    }

    function scheduleRetry() {
      if (retryTimer) clearTimeout(retryTimer);
      retryTimer = setTimeout(flushTokens, 5000);
    }

    function addTokens(n) {
      tokenBalance += n;
      pendingTokens += n;
      updateTokenCount();
      // Pay straight away instead of waiting: a line is claimed on
      // the server first, and the award is a separate request — the
      // longer it waits, the more likely the page closes first.
      flushTokens();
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
      // Capture before the rebuild: removing the focused cell fires
      // its blur, which clears focusedIndex.
      var restoreFocus = focusedIndex;
      gridEl.replaceChildren();
      card.forEach(function (square, index) {
        var cell = document.createElement('button');
        cell.type = 'button';
        cell.dataset.index = index;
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
        cell.addEventListener('focus', function () { focusedIndex = index; });
        cell.addEventListener('blur', function () { focusedIndex = null; });
        gridEl.appendChild(cell);
      });
      // Re-rendering rebuilds every cell, so the keyboard focus
      // would be lost — put it back on the same square.
      if (restoreFocus !== null && gridEl.children[restoreFocus]) {
        gridEl.children[restoreFocus].focus();
      }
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
        // The card this page is showing, so a tap never lands on a
        // square from a newer card the partner dealt meanwhile.
        body: JSON.stringify({ ...body, cardsPlayed })
      });
      const data = await res.json().catch(function () { return {}; });
      if (!res.ok) throw new Error(data.error || 'Could not save — please try again');
      if (Number.isInteger(data.cardsPlayed)) cardsPlayed = data.cardsPlayed;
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
        // The page may be showing an old card — reload it, then show
        // the error, so the squares match what the server has.
        // A failed reload must not throw out of the catch.
        try { await load({ silent: true }); } catch (ignored) {}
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
        try { await load({ silent: true }); } catch (ignored) {}
        setStatus(e.message || 'Could not save — please try again', true);
      } finally {
        busy = false;
      }
    }

    async function load(options) {
      const silent = Boolean(options && options.silent);
      if (!silent) setStatus('Loading your card…');
      try {
        const res = await fetch('/api/date-bingo', { cache: 'no-store' });
        const data = await res.json();
        if (!res.ok) throw new Error(data.error || 'The bingo card could not load right now');
        card = Array.isArray(data.card) ? data.card : [];
        claimed = Array.isArray(data.claimed) ? data.claimed : [];
        if (Number.isInteger(data.cardsPlayed)) cardsPlayed = data.cardsPlayed;
        render();
        if (!silent) setStatus(card.length ? '' : 'No card yet — deal your first one below.');
      } catch (e) {
        if (!silent) {
          setStatus(e.message || 'The bingo card could not load right now', true);
          // The count still says "Loading your card…" from the page
          // markup — say plainly there is no card to show.
          if (countEl && card.length === 0) countEl.textContent = 'Card not loaded';
        }
        throw e;
      }
    }

    if (newCardBtn) newCardBtn.addEventListener('click', dealCard);
    if (dealBtn) dealBtn.addEventListener('click', dealCard);
    window.addEventListener('beforeunload', flushTokens);
    // The partner may have ticked squares or dealt a fresh card
    // while this page sat in the background — refresh on return.
    document.addEventListener('visibilitychange', function () {
      if (!document.hidden && !busy) load({ silent: true }).catch(function () {});
    });
    loadTokens();
    load().catch(function () {});
  })();
}
