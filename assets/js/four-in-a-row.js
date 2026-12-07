// Four in a Row — a live game for Luke & Charlotte.
// Drop discs into the grid, first to four in a row wins. The shared
// game lives in the question room (see question-room-worker/index.js):
// the board, the turn, the wins tally and the disc colours are all
// server state, so a disc dropped on one phone lands on the other too.
// The room is the referee — only the player whose turn it is can
// drop, and only each player can change their own colour.
// Pure helpers are exported so tests can check the win detection
// without a DOM. If the room has not been updated with the live game
// yet, the page falls back to the old pass-and-play game on this
// phone only, so it never breaks.

export const ROWS = 6;
export const COLS = 7;
export const WIN_LENGTH = 4;
export const WIN_TOKENS = 5;
export const DRAW_TOKENS = 1;
export const WINS_KEY = 'four-in-a-row-wins';
export const COLOURS_KEY = 'four-in-a-row-colours';
export const DEFAULT_COLOURS = { Luke: '#2a78a8', Charlotte: '#e56b9d' };
export const LIVE_SESSION = '2000-01-03';

// Only a six-digit #rrggbb colour counts as a stored disc colour.
export function isValidHex(hex) {
  return typeof hex === 'string' && /^#[0-9a-fA-F]{6}$/.test(hex);
}

// Mix a #rrggbb colour toward white by amount (0 = unchanged, 1 = white),
// for the light top of a disc's gradient. Returns null for invalid input.
export function lightenHex(hex, amount) {
  if (!isValidHex(hex)) return null;
  var t = Math.max(0, Math.min(1, Number(amount) || 0));
  var out = '#';
  for (var i = 1; i < 7; i += 2) {
    var channel = parseInt(hex.slice(i, i + 2), 16);
    out += Math.round(channel + (255 - channel) * t).toString(16).padStart(2, '0');
  }
  return out;
}

export function defaultColours() {
  return { Luke: DEFAULT_COLOURS.Luke, Charlotte: DEFAULT_COLOURS.Charlotte };
}

export function loadColours(storage) {
  var colours = defaultColours();
  try {
    var raw = storage.getItem(COLOURS_KEY);
    if (!raw) return colours;
    var parsed = JSON.parse(raw);
    if (isValidHex(parsed.Luke)) colours.Luke = parsed.Luke;
    if (isValidHex(parsed.Charlotte)) colours.Charlotte = parsed.Charlotte;
  } catch (e) { /* fall back to defaults */ }
  return colours;
}

export function saveColours(storage, colours) {
  try {
    storage.setItem(COLOURS_KEY, JSON.stringify(colours));
  } catch (e) { /* Colours are a nice-to-have; keep playing if storage fails. */ }
}

// How long a disc takes to fall, in ms, for a drop of distancePx pixels.
// Short drops still take a beat so the motion reads; long drops cap out.
export function fallDurationMs(distancePx) {
  return Math.max(220, Math.min(700, Math.round(distancePx * 1.4)));
}

export const PLAYERS = [
  { name: 'Luke', disc: 'luke', emoji: '💙' },
  { name: 'Charlotte', disc: 'charlotte', emoji: '🩷' },
];

// --- Pure helpers ---

// A board is ROWS rows of COLS cells; each cell is null or a player name.
export function createBoard() {
  return Array.from({ length: ROWS }, function () {
    return Array(COLS).fill(null);
  });
}

// Lowest empty row in a column (row 0 is the top), or -1 when the column is full.
export function lowestEmptyRow(board, col) {
  if (col < 0 || col >= COLS) return -1;
  for (var row = ROWS - 1; row >= 0; row--) {
    if (!board[row][col]) return row;
  }
  return -1;
}

// Drop a disc; returns the row it landed on, or -1 when the column is full.
export function dropDisc(board, col, playerName) {
  var row = lowestEmptyRow(board, col);
  if (row < 0) return -1;
  board[row][col] = playerName;
  return row;
}

var DIRECTIONS = [
  [0, 1], // across
  [1, 0], // down
  [1, 1], // diagonal down-right
  [1, -1], // diagonal down-left
];

// Returns { player, cells } for the first four-in-a-row found, or null.
export function findWinner(board) {
  for (var row = 0; row < ROWS; row++) {
    for (var col = 0; col < COLS; col++) {
      var player = board[row][col];
      if (!player) continue;
      for (var d = 0; d < DIRECTIONS.length; d++) {
        var dr = DIRECTIONS[d][0];
        var dc = DIRECTIONS[d][1];
        var cells = [[row, col]];
        var ok = true;
        for (var step = 1; step < WIN_LENGTH; step++) {
          var r = row + dr * step;
          var c = col + dc * step;
          if (r < 0 || r >= ROWS || c < 0 || c >= COLS || board[r][c] !== player) {
            ok = false;
            break;
          }
          cells.push([r, c]);
        }
        if (ok) return { player: player, cells: cells };
      }
    }
  }
  return null;
}

export function isBoardFull(board) {
  for (var col = 0; col < COLS; col++) {
    if (lowestEmptyRow(board, col) >= 0) return false;
  }
  return true;
}

export function emptyWins() {
  return { Luke: 0, Charlotte: 0 };
}

export function loadWins(storage) {
  try {
    var raw = storage.getItem(WINS_KEY);
    if (!raw) return emptyWins();
    var parsed = JSON.parse(raw);
    return {
      Luke: Number(parsed.Luke) || 0,
      Charlotte: Number(parsed.Charlotte) || 0,
    };
  } catch (e) {
    return emptyWins();
  }
}

export function saveWins(storage, wins) {
  try {
    storage.setItem(WINS_KEY, JSON.stringify(wins));
  } catch (e) { /* Tally is a nice-to-have; keep playing if storage fails. */ }
}

// --- Page wiring (browser only) ---

if (typeof document !== 'undefined') {
  (function () {
    var boardEl = document.getElementById('fourBoard');
    if (!boardEl) return;

    var statusEl = document.getElementById('fourStatus');
    var turnEl = document.getElementById('fourTurn');
    var againBtn = document.getElementById('fourAgain');
    var resetTallyBtn = document.getElementById('fourResetTally');
    var lukeWinsEl = document.getElementById('lukeWins');
    var charlotteWinsEl = document.getElementById('charlotteWins');
    var tokenEl = document.getElementById('tokenCount');
    var dropRowEl = document.getElementById('fourDropRow');
    var confettiEl = document.getElementById('fourConfetti');
    var lukeColourEl = document.getElementById('fourColourLuke');
    var charlotteColourEl = document.getElementById('fourColourCharlotte');

    var user = 'Unknown';
    try { user = localStorage.getItem('charlotte-user') || 'Unknown'; } catch (e) {}
    var otherUser = user === 'Luke' ? 'Charlotte' : 'Luke';

    // Live game (server state) or local fallback (this phone only).
    var live = false;
    var serverState = null;
    var online = [];
    var awaiting = false;
    var seenMoves = -1;
    var lastGameId = '';
    var celebratedFor = '';
    var socket = null, pingTimer = null, reconnectTimer = null;

    // Local fallback state — today's pass-and-play behaviour.
    var board = createBoard();
    var current = 0; // index into PLAYERS
    var startingPlayer = 0; // alternates each new game so nobody always starts
    var over = false;
    var animating = false; // a disc is mid-fall; input waits for it to land
    var hoverCol = -1; // column currently showing the ghost preview
    var wins = loadWins(localStorage);
    var colours = loadColours(localStorage); // per-device disc colours
    var tokenBalance = 0;
    var pendingTokens = 0;
    var flushTimer = null;

    function updateTokenCount() {
      if (tokenEl) tokenEl.textContent = tokenBalance;
    }

    function flushTokens() {
      if (pendingTokens <= 0) return;
      var amount = pendingTokens;
      pendingTokens = 0;
      if (flushTimer) { clearTimeout(flushTimer); flushTimer = null; }
      // Tokens go to the winner's own account, not whoever holds the phone.
      var winner = flushTokens.winner || user;
      fetch('/api/question-room', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ action: 'playful-award', user: winner, amount: Math.min(amount, 50) }) })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.state && j.state.tokens && typeof j.state.tokens[user] !== 'undefined') {
            tokenBalance = j.state.tokens[user] || 0;
            updateTokenCount();
          }
        })
        .catch(function () { pendingTokens += amount; }); // re-queue on failure
    }

    function scheduleFlush() {
      if (flushTimer) clearTimeout(flushTimer);
      flushTimer = setTimeout(flushTokens, 800);
    }

    function awardTokensTo(playerName, n) {
      if (playerName === user) tokenBalance += n;
      pendingTokens += n;
      flushTokens.winner = playerName;
      updateTokenCount();
      scheduleFlush();
    }

    function loadTokens() {
      fetch('/api/question-room?view=playful-state', { cache: 'no-store' })
        .then(function (r) { return r.json(); })
        .then(function (s) { tokenBalance = (s.tokens && s.tokens[user]) || 0; updateTokenCount(); })
        .catch(function () {});
    }
    loadTokens();
    window.addEventListener('beforeunload', flushTokens);

    function renderWins() {
      if (lukeWinsEl) lukeWinsEl.textContent = wins.Luke;
      if (charlotteWinsEl) charlotteWinsEl.textContent = wins.Charlotte;
    }

    // Paint a disc (or ghost) in a player's chosen colour. The face is a
    // white heart so it reads on any colour, not just blue and pink.
    function paintDisc(disc, playerName) {
      disc.style.setProperty('--disc-base', colours[playerName]);
      disc.style.setProperty('--disc-light', lightenHex(colours[playerName], 0.5));
    }

    // Sync the colour pickers and the turn arrow colour to the current
    // disc colours, without repainting the board.
    function syncColourPickers() {
      if (lukeColourEl) lukeColourEl.value = colours.Luke;
      if (charlotteColourEl) charlotteColourEl.value = colours.Charlotte;
      updateTurnColour();
    }

    function applyColours() {
      syncColourPickers();
      renderBoard();
    }

    function updateTurnColour() {
      if (!dropRowEl) return;
      var turnName = live && serverState ? serverState.current : PLAYERS[current].name;
      dropRowEl.style.setProperty('--turn-colour', colours[turnName]);
    }

    function bindColourPicker(el, playerName) {
      if (!el) return;
      // Live preview while dragging; the server only hears about it on change.
      el.addEventListener('input', function () {
        colours[playerName] = el.value;
        if (!live) saveColours(localStorage, colours);
        syncColourPickers();
        renderBoard();
      });
      el.addEventListener('change', function () {
        if (!live) { saveColours(localStorage, colours); return; }
        if (playerName !== user) return; // only your own colour
        fetch('/api/question-room', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ action: 'four-in-a-row-colour', user: user, colour: el.value }) })
          .then(function (r) { return r.json(); })
          .then(function (j) { if (j && j.state) applyServerState(j.state); })
          .catch(function () {});
      });
    }
    bindColourPicker(lukeColourEl, 'Luke');
    bindColourPicker(charlotteColourEl, 'Charlotte');

    function renderBoard(falling) {
      boardEl.innerHTML = '';
      for (var row = 0; row < ROWS; row++) {
        for (var col = 0; col < COLS; col++) {
          var cell = document.createElement('button');
          cell.type = 'button';
          cell.className = 'four-cell';
          cell.dataset.col = String(col);
          cell.setAttribute('aria-label', 'Drop a disc in column ' + (col + 1));
          var owner = board[row][col];
          if (owner) {
            var disc = document.createElement('span');
            disc.className = 'four-disc four-disc-' + (owner === 'Luke' ? 'luke' : 'charlotte');
            disc.textContent = '🤍';
            paintDisc(disc, owner);
            if (falling && falling.row === row && falling.col === col) {
              disc.classList.add('four-disc-falling');
              disc.style.setProperty('--drop-from', falling.from + 'px');
              disc.style.animationDuration = falling.duration + 'ms';
            }
            cell.appendChild(disc);
          }
          boardEl.appendChild(cell);
        }
      }
    }

    // Pixels from the landing cell up to just above the top of the board,
    // measured in the current DOM before the board re-renders.
    function measureDropFrom(row, col) {
      var cell = boardEl.children[row * COLS + col];
      if (!cell) return -320;
      var cellRect = cell.getBoundingClientRect();
      var boardRect = boardEl.getBoundingClientRect();
      return -((cellRect.top - boardRect.top) + cellRect.height);
    }

    function clearColumnHover() {
      hoverCol = -1;
      var hovered = boardEl.querySelectorAll('.four-col-hover');
      for (var i = 0; i < hovered.length; i++) hovered[i].classList.remove('four-col-hover');
      var ghosts = boardEl.querySelectorAll('.four-ghost');
      for (var j = 0; j < ghosts.length; j++) ghosts[j].parentNode.removeChild(ghosts[j]);
    }

    // Ghost preview: a faint disc where the current player's disc would land,
    // plus a highlight down the whole column.
    function showColumnHover(col) {
      if (live) {
        if (!canPlay() || col === hoverCol) return;
      } else if (over || animating || col === hoverCol) return;
      clearColumnHover();
      hoverCol = col;
      var row = lowestEmptyRow(board, col);
      for (var r = 0; r < ROWS; r++) {
        var cell = boardEl.children[r * COLS + col];
        if (cell) cell.classList.add('four-col-hover');
      }
      if (row < 0) return;
      var target = boardEl.children[row * COLS + col];
      if (!target) return;
      var playerName = live && serverState ? serverState.current : PLAYERS[current].name;
      var player = PLAYERS.find(function (p) { return p.name === playerName; });
      var ghost = document.createElement('span');
      ghost.className = 'four-disc four-ghost four-disc-' + player.disc;
      ghost.textContent = '🤍';
      paintDisc(ghost, player.name);
      target.appendChild(ghost);
    }

    var CONFETTI_EMOJI = ['🎉', '✨', '💙', '🩷', '⭐', '💫'];
    function launchConfetti() {
      if (!confettiEl) return;
      confettiEl.innerHTML = '';
      for (var i = 0; i < 26; i++) {
        var piece = document.createElement('span');
        piece.textContent = CONFETTI_EMOJI[i % CONFETTI_EMOJI.length];
        piece.style.left = (Math.random() * 100).toFixed(1) + '%';
        piece.style.fontSize = (14 + Math.random() * 12).toFixed(0) + 'px';
        piece.style.animationDuration = (1.8 + Math.random() * 1.2).toFixed(2) + 's';
        piece.style.animationDelay = (Math.random() * 0.5).toFixed(2) + 's';
        confettiEl.appendChild(piece);
      }
      setTimeout(function () { if (confettiEl) confettiEl.innerHTML = ''; }, 3600);
    }

    function markWinningCells(cells) {
      (cells || []).forEach(function (pos) {
        var index = pos[0] * COLS + pos[1];
        var cell = boardEl.children[index];
        if (cell) cell.classList.add('four-win');
      });
    }

    // --- Live game ---

    function bothOnline() {
      return online.indexOf('Luke') >= 0 && online.indexOf('Charlotte') >= 0;
    }

    function canPlay() {
      return live && bothOnline() && serverState && !serverState.over && serverState.current === user && !awaiting;
    }

    function playerEmoji(name) {
      return name === 'Luke' ? '💙' : '🩷';
    }

    function setTurnText() {
      if (!turnEl) return;
      if (live && serverState) {
        var state = serverState;
        if (!bothOnline()) {
          turnEl.textContent = 'Waiting for ' + otherUser + '…';
          if (statusEl) statusEl.textContent = otherUser + ' needs this game open on their phone to play live together.';
        } else if (state.over) {
          turnEl.textContent = state.winner ? playerEmoji(state.winner) + ' ' + state.winner + ' wins! 🎉' : 'A draw! 🤝';
          if (statusEl) statusEl.textContent = state.winner ? state.winner + ' takes the game — ' + WIN_TOKENS + ' tokens for ' + state.winner + '. Tap Play again for a rematch.' : 'Board full, nobody got four. Tap Play again.';
        } else if (state.current === user) {
          turnEl.textContent = playerEmoji(user) + ' ' + user + ' — your turn';
          if (statusEl) statusEl.textContent = 'Your turn — tap a column to drop your disc.';
        } else {
          turnEl.textContent = playerEmoji(state.current) + ' ' + state.current + ' — their turn';
          if (statusEl) statusEl.textContent = 'Waiting for ' + state.current + ' to drop…';
        }
        turnEl.classList.remove('turn-pop');
        void turnEl.offsetWidth; // restart the pop animation
        turnEl.classList.add('turn-pop');
        return;
      }
      var player = PLAYERS[current];
      turnEl.textContent = player.emoji + ' ' + player.name + ' — your turn';
      turnEl.classList.remove('turn-pop');
      void turnEl.offsetWidth; // restart the pop animation
      turnEl.classList.add('turn-pop');
      updateTurnColour();
    }

    // Take the server's game as the truth: board, colours, tally, turn.
    // A disc that only just landed (a higher move count in the same
    // game) falls in with the animation instead of appearing.
    function applyServerState(state) {
      var isNewGame = !serverState || state.gameId !== lastGameId;
      var animate = false;
      if (isNewGame) {
        lastGameId = state.gameId;
        seenMoves = state.moves;
      } else if (state.moves > seenMoves) {
        animate = true;
        seenMoves = state.moves;
      }
      serverState = state;
      board = state.board.map(function (row) { return row.slice(); });
      colours = { Luke: state.colours.Luke, Charlotte: state.colours.Charlotte };
      wins = { Luke: state.wins.Luke, Charlotte: state.wins.Charlotte };
      over = state.over;
      syncColourPickers();
      var gameId = state.gameId;
      if (animate && state.lastMove) {
        var from = measureDropFrom(state.lastMove.row, state.lastMove.col);
        var duration = fallDurationMs(-from);
        renderBoard({ row: state.lastMove.row, col: state.lastMove.col, from: from, duration: duration });
        setTimeout(function () {
          if (serverState && serverState.gameId === gameId) {
            renderBoard();
            if (serverState.over) markWinningCells(serverState.winningCells);
          }
        }, duration);
      } else {
        renderBoard();
        if (state.over) markWinningCells(state.winningCells);
      }
      renderWins();
      if (againBtn) againBtn.style.display = state.over ? '' : 'none';
      if (state.over && state.winner) {
        var key = state.gameId + ':' + state.winner;
        if (celebratedFor !== key) {
          celebratedFor = key;
          launchConfetti();
        }
      }
      setTurnText();
    }

    async function loadLiveState() {
      try {
        var response = await fetch('/api/question-room?view=four-in-a-row', { cache: 'no-store' });
        var json = await response.json();
        if (!response.ok) throw new Error(json.error || 'Live game unavailable');
        live = true;
        online = Array.isArray(json.online) ? json.online : [];
        applyServerState(json);
        connect();
      } catch (error) {
        // The room has not been updated with the live game yet (or we are
        // offline): keep today's pass-and-play game on this phone only.
        live = false;
        if (statusEl) statusEl.textContent = 'Playing on this phone only for now — live play switches on once the room is updated.';
      }
    }

    function connect() {
      var protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
      socket = new WebSocket(protocol + '//' + location.host + '/api/question-room?user=' + encodeURIComponent(user) + '&sessionDate=' + LIVE_SESSION);
      socket.onmessage = function (event) {
        var message;
        try { message = JSON.parse(event.data); } catch (e) { return; }
        if (message.type === 'four-in-a-row' && message.state) {
          applyServerState(message.state);
        } else if (message.type === 'state' && message.sessionDate === LIVE_SESSION && Array.isArray(message.online)) {
          online = message.online;
          setTurnText();
        }
      };
      socket.onopen = function () {
        clearTimeout(reconnectTimer);
        pingTimer = setInterval(function () { if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'ping' })); }, 25000);
      };
      socket.onclose = function () {
        clearInterval(pingTimer);
        reconnectTimer = setTimeout(connect, 2500);
      };
    }

    async function playColumnLive(col) {
      if (!canPlay()) return;
      if (lowestEmptyRow(board, col) < 0) {
        if (statusEl) statusEl.textContent = 'That column is full — pick another one.';
        return;
      }
      awaiting = true;
      setTurnText();
      try {
        var response = await fetch('/api/question-room', {
          method: 'POST', headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ action: 'four-in-a-row-move', user: user, col: col })
        });
        var json = await response.json();
        if (!response.ok) throw new Error(json.error || 'Could not drop that disc.');
        if (json.tokens && typeof json.tokens[user] !== 'undefined') {
          tokenBalance = json.tokens[user];
          updateTokenCount();
        }
        applyServerState(json.state);
      } catch (error) {
        if (statusEl) statusEl.textContent = error.message;
      } finally {
        awaiting = false;
        setTurnText();
      }
    }

    async function newGameLive() {
      try {
        var response = await fetch('/api/question-room', {
          method: 'POST', headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ action: 'four-in-a-row-new', user: user })
        });
        var json = await response.json();
        if (!response.ok) throw new Error(json.error || 'Could not start a new game.');
        celebratedFor = '';
        applyServerState(json.state);
      } catch (error) {
        if (statusEl) statusEl.textContent = error.message;
      }
    }

    async function resetTallyLive() {
      try {
        var response = await fetch('/api/question-room', {
          method: 'POST', headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ action: 'four-in-a-row-reset-tally', user: user })
        });
        var json = await response.json();
        if (!response.ok) throw new Error(json.error || 'Could not reset the tally.');
        applyServerState(json.state);
        if (statusEl) statusEl.textContent = 'Tally wiped clean — fresh rivalry, same love.';
      } catch (error) {
        if (statusEl) statusEl.textContent = error.message;
      }
    }

    // --- Local fallback game (pass-and-play on this phone) ---

    function newGame() {
      board = createBoard();
      over = false;
      animating = false;
      clearColumnHover();
      if (confettiEl) confettiEl.innerHTML = '';
      startingPlayer = 1 - startingPlayer;
      current = startingPlayer;
      renderBoard();
      setTurnText();
      if (statusEl) statusEl.textContent = 'Tap a column to drop your disc. First to four in a row wins!';
      if (againBtn) againBtn.style.display = 'none';
    }

    function playColumn(col) {
      if (over || animating) return;
      var row = dropDisc(board, col, PLAYERS[current].name);
      if (row < 0) {
        if (statusEl) statusEl.textContent = 'That column is full — pick another one.';
        return;
      }
      clearColumnHover();
      var from = measureDropFrom(row, col);
      var duration = fallDurationMs(-from);
      renderBoard({ row: row, col: col, from: from, duration: duration });
      animating = true;
      setTimeout(function () {
        animating = false;
        afterLanding();
      }, duration);
    }

    // Runs once the dropped disc has landed: win, draw, or next turn.
    function afterLanding() {
      var winner = findWinner(board);
      if (winner) {
        over = true;
        markWinningCells(winner.cells);
        launchConfetti();
        var winnerPlayer = PLAYERS.find(function (p) { return p.name === winner.player; });
        wins[winner.player] += 1;
        saveWins(localStorage, wins);
        renderWins();
        awardTokensTo(winner.player, WIN_TOKENS);
        if (turnEl) turnEl.textContent = winnerPlayer.emoji + ' ' + winner.player + ' wins! 🎉';
        if (statusEl) statusEl.textContent = winner.player + ' takes the game — ' + WIN_TOKENS + ' tokens for ' + winner.player + '. Tap Play again for a rematch.';
        if (againBtn) againBtn.style.display = '';
        return;
      }
      if (isBoardFull(board)) {
        over = true;
        awardTokensTo(user, DRAW_TOKENS);
        if (turnEl) turnEl.textContent = 'A draw! 🤝';
        if (statusEl) statusEl.textContent = 'Board full, nobody got four. ' + DRAW_TOKENS + ' token for a hard-fought draw — tap Play again.';
        if (againBtn) againBtn.style.display = '';
        return;
      }
      current = 1 - current;
      setTurnText();
    }

    // Column drop buttons along the top.
    if (dropRowEl) {
      for (var col = 0; col < COLS; col++) {
        (function (c) {
          var b = document.createElement('button');
          b.type = 'button';
          b.className = 'four-drop';
          b.textContent = '▼';
          b.setAttribute('aria-label', 'Drop in column ' + (c + 1));
          b.addEventListener('click', function () { if (live) playColumnLive(c); else playColumn(c); });
          b.addEventListener('pointerenter', function () { showColumnHover(c); });
          b.addEventListener('pointerleave', clearColumnHover);
          b.addEventListener('focus', function () { showColumnHover(c); });
          b.addEventListener('blur', clearColumnHover);
          dropRowEl.appendChild(b);
        })(col);
      }
    }

    boardEl.addEventListener('click', function (event) {
      var target = event.target.closest ? event.target.closest('.four-cell') : null;
      if (!target) return;
      var col = Number(target.dataset.col);
      if (live) playColumnLive(col); else playColumn(col);
    });

    boardEl.addEventListener('pointerover', function (event) {
      var target = event.target.closest ? event.target.closest('.four-cell') : null;
      if (!target) return;
      showColumnHover(Number(target.dataset.col));
    });
    boardEl.addEventListener('pointerleave', clearColumnHover);

    if (againBtn) againBtn.addEventListener('click', function () { if (live) newGameLive(); else newGame(); });
    if (resetTallyBtn) {
      resetTallyBtn.addEventListener('click', function () {
        if (live) { resetTallyLive(); return; }
        wins = emptyWins();
        saveWins(localStorage, wins);
        renderWins();
        if (statusEl) statusEl.textContent = 'Tally wiped clean — fresh rivalry, same love.';
      });
    }

    renderWins();
    applyColours();
    setTurnText();
    loadLiveState();
  })();
}
