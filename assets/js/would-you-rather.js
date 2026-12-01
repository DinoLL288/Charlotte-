// Would you rather — one shared question a day for Luke & Charlotte.
// The same question for both of them, picked from the date, so they
// can compare answers. Each picks A or B once a day; when both have
// picked, the page reveals whether they matched. A match earns each
// of them 2 tokens. Pure helpers are exported so tests can check the
// question picking, matching and streak logic without a DOM.
//
// Shared answers live in data/would-you-rather.json on GitHub, the
// same journal pattern as the plant (see functions/api/plant.js).

export const MATCH_TOKENS = 2;
export const LOCAL_KEY = 'would-you-rather-local';
export const AWARD_KEY = 'would-you-rather-awarded-';
export const MAX_STORED_DAYS = 120;
export const HISTORY_DAYS = 7;

// One question a day, same for both. Short, sweet and silly — nothing
// mean, nothing about kissing, nothing that needs knowing anyone else.
export const QUESTIONS = [
  { a: 'Eat pizza for every meal for a week', b: 'Eat ice cream for every meal for a week' },
  { a: 'Only ever drink bubble tea', b: 'Only ever drink milkshakes' },
  { a: 'Have breakfast for dinner every night', b: 'Have dinner for breakfast every morning' },
  { a: 'Never eat chocolate again', b: 'Never eat chips again' },
  { a: 'Cook every meal together', b: 'Get takeaway every meal together' },
  { a: 'Eat a whole cake by yourself', b: 'Share one tiny cupcake with each other' },
  { a: 'Always have popcorn at the movies', b: 'Always have lollies at the movies' },
  { a: 'Eat spaghetti with chopsticks forever', b: 'Eat rice with a fork forever' },
  { a: 'Have a personal chef', b: 'Have a personal driver' },
  { a: 'Only eat food that is pink', b: 'Only eat food that is blue' },
  { a: 'Live by the beach', b: 'Live in the mountains' },
  { a: 'Travel the world together', b: 'Stay home and be cosy together' },
  { a: 'Go on a road trip with no plan', b: 'Go on a holiday with every hour planned' },
  { a: 'Visit space for a day', b: 'Visit the bottom of the ocean for a day' },
  { a: 'Always travel by train', b: 'Always travel by plane' },
  { a: 'Live in a treehouse', b: 'Live in a houseboat' },
  { a: 'Have a holiday in the snow', b: 'Have a holiday in the sun' },
  { a: 'Explore a haunted house', b: 'Explore a deep cave' },
  { a: 'Fly', b: 'Be invisible' },
  { a: 'Read minds', b: 'See the future' },
  { a: 'Talk to animals', b: 'Speak every language' },
  { a: 'Teleport anywhere', b: 'Time travel anywhere' },
  { a: 'Have a pet dragon', b: 'Have a pet unicorn' },
  { a: 'Be super strong', b: 'Be super fast' },
  { a: 'Never need sleep', b: 'Never need to eat' },
  { a: 'Turn invisible every time you sneeze', b: 'Turn bright pink every time you laugh' },
  { a: 'Have a third eye', b: 'Have a second nose' },
  { a: 'Always know the time', b: 'Always know which way is north' },
  { a: 'Pause time whenever you want', b: 'Rewind time by 10 seconds whenever you want' },
  { a: 'Hear what animals are thinking', b: 'Hear what plants are thinking' },
  { a: 'Watch the sunrise together', b: 'Watch the sunset together' },
  { a: 'Slow dance in the kitchen', b: 'Slow dance in the rain' },
  { a: 'Have a picnic in the park', b: 'Have a movie night in a blanket fort' },
  { a: 'Get matching friendship bracelets', b: 'Get matching phone cases' },
  { a: 'Write each other a letter every week', b: 'Make each other a playlist every week' },
  { a: 'Hold hands everywhere you go', b: 'Always walk in step together' },
  { a: 'Have a secret handshake', b: 'Have a secret code word' },
  { a: 'Always sit on the same side of the table', b: 'Always sit opposite each other' },
  { a: 'Share one umbrella in the rain', b: 'Share one milkshake with two straws' },
  { a: 'Say goodnight in person every night', b: 'Say good morning in person every morning' },
  { a: 'Always be 10 minutes early', b: 'Always be 10 minutes late' },
  { a: 'Never use a phone again', b: 'Never watch TV again' },
  { a: 'Do all the cooking', b: 'Do all the cleaning' },
  { a: 'Have a robot that cleans', b: 'Have a robot that cooks' },
  { a: 'Wear the same outfit every day', b: 'Wear a different costume every day' },
  { a: 'Only whisper for a whole day', b: 'Only sing everything for a whole day' },
  { a: 'Always have wet socks', b: 'Always have an itchy nose' },
  { a: 'Talk like a pirate for a day', b: 'Walk backwards for a day' },
  { a: 'Laugh at every joke', b: 'Smile at every stranger' },
  { a: 'Know every song lyric', b: 'Know every movie quote' },
  { a: 'Never lose at board games', b: 'Never lose at video games' },
  { a: 'Be amazing at dancing', b: 'Be amazing at singing' },
  { a: 'Play one game forever', b: 'Play a new game every day' },
  { a: 'Always win at rock paper scissors', b: 'Always win at guessing games' },
  { a: 'Have a theme song play when you walk in', b: 'Have applause when you walk in' },
  { a: 'Be the funniest person in the room', b: 'Be the smartest person in the room' },
  { a: 'Make everyone laugh', b: 'Make everyone feel calm' },
  { a: 'Have a laugh like a dolphin', b: 'Have a sneeze like a foghorn' },
  { a: 'Have a puppy follow you everywhere', b: 'Have a kitten follow you everywhere' },
  { a: 'Swim with dolphins', b: 'Ride an elephant' },
  { a: 'Breathe underwater', b: 'Climb any tree' },
  { a: 'Have a garden full of sunflowers', b: 'Have a garden full of roses' },
  { a: 'Live with 10 dogs', b: 'Live with 10 cats' },
  { a: 'Understand what your pet is thinking', b: 'Have your pet understand what you are thinking' },
  { a: 'Always eat dessert first', b: 'Never eat dessert again' },
  { a: 'Have unlimited snacks', b: 'Have unlimited hugs' },
  { a: 'Always know what the other person is thinking', b: 'Always know what the other person is craving' },
  { a: 'Freeze time for a cuddle', b: 'Rewind a funny moment' },
  { a: 'Have a picnic on the moon', b: 'Have a picnic at the bottom of the sea' },
  { a: 'Always have your favourite song stuck in your head', b: 'Always have your favourite movie scene playing in your head' },
  { a: 'Give up your phone for a week', b: 'Give up your favourite food for a month' },
  { a: 'Spend a day at a theme park', b: 'Spend a day at the beach' },
];

// --- Pure helpers ---

// FNV-1a hash, the same idea as Our Word: a date always maps to the
// same question, so Luke and Charlotte get the same one each day.
export function hashString(str) {
  var hash = 0x811c9dc5;
  for (var i = 0; i < str.length; i++) {
    hash ^= str.charCodeAt(i);
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  return hash;
}

// The day's question, from a 'YYYY-MM-DD' key.
export function pickQuestionForDate(dateKey) {
  var index = hashString(dateKey) % QUESTIONS.length;
  return { index: index, a: QUESTIONS[index].a, b: QUESTIONS[index].b };
}

// Today's date in Perth, as YYYY-MM-DD.
export function perthToday(now) {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Australia/Perth',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).format(now || new Date());
}

var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

// '2026-12-02' -> '2 Dec 2026'.
export function formatDateKey(dateKey) {
  var parts = dateKey.split('-');
  if (parts.length !== 3) return dateKey;
  var month = MONTHS[Number(parts[1]) - 1];
  if (!month) return dateKey;
  return Number(parts[2]) + ' ' + month + ' ' + parts[0];
}

// Whole days since the epoch, for streak maths.
export function dayNumber(dateKey) {
  var parts = dateKey.split('-');
  return Math.floor(Date.UTC(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2])) / 86400000);
}

// 'YYYY-MM-DD' for a day number.
export function dateKeyForDayNumber(n) {
  var d = new Date(n * 86400000);
  var month = String(d.getUTCMonth() + 1).padStart(2, '0');
  var day = String(d.getUTCDate()).padStart(2, '0');
  return d.getUTCFullYear() + '-' + month + '-' + day;
}

export function defaultState() {
  return { days: {} };
}

// A state read from the server (or local storage) may be missing
// fields or hold junk; fill the gaps so the page never breaks. Only
// the last MAX_STORED_DAYS days are kept.
export function normalizeState(raw, today) {
  var state = defaultState();
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return state;
  if (!raw.days || typeof raw.days !== 'object' || Array.isArray(raw.days)) return state;
  var keys = Object.keys(raw.days).sort();
  var cutoff = today ? dateKeyForDayNumber(dayNumber(today) - MAX_STORED_DAYS) : null;
  for (var i = 0; i < keys.length; i++) {
    var key = keys[i];
    if (!/^\d{4}-\d{2}-\d{2}$/.test(key)) continue;
    if (cutoff && key < cutoff) continue;
    var entry = raw.days[key];
    if (!entry || typeof entry !== 'object' || Array.isArray(entry)) continue;
    var clean = {};
    for (var j = 0; j < 2; j++) {
      var person = j === 0 ? 'Luke' : 'Charlotte';
      if (entry[person] === 'a' || entry[person] === 'b') clean[person] = entry[person];
    }
    if (Object.keys(clean).length > 0) state.days[key] = clean;
  }
  return state;
}

// One day's picks, or null when nobody has picked yet.
export function dayEntry(state, dateKey) {
  if (!state || !state.days) return null;
  var entry = state.days[dateKey];
  return entry && typeof entry === 'object' ? entry : null;
}

export function hasPicked(entry, person) {
  return Boolean(entry && (entry[person] === 'a' || entry[person] === 'b'));
}

export function bothPicked(entry) {
  return hasPicked(entry, 'Luke') && hasPicked(entry, 'Charlotte');
}

// True when both picked the same option.
export function isMatch(entry) {
  return bothPicked(entry) && entry.Luke === entry.Charlotte;
}

// How many days in total ended in a match.
export function totalMatches(state) {
  if (!state || !state.days) return 0;
  var count = 0;
  for (var key in state.days) {
    if (isMatch(state.days[key])) count += 1;
  }
  return count;
}

// Consecutive matched days, counting back from today. If today is
// not a completed match yet, the streak starts from yesterday —
// today's unanswered question does not break it.
export function matchStreak(state, todayKey) {
  if (!state || !state.days) return 0;
  var n = dayNumber(todayKey);
  var entry = dayEntry(state, todayKey);
  if (!isMatch(entry)) n -= 1;
  var streak = 0;
  while (true) {
    var key = dateKeyForDayNumber(n);
    if (!isMatch(dayEntry(state, key))) break;
    streak += 1;
    n -= 1;
  }
  return streak;
}

// Past days with picks, newest first, skipping today, up to `count`.
export function historyEntries(state, todayKey, count) {
  if (!state || !state.days) return [];
  var limit = typeof count === 'number' ? count : HISTORY_DAYS;
  var keys = Object.keys(state.days).filter(function (k) { return k < todayKey; }).sort().reverse();
  var out = [];
  for (var i = 0; i < keys.length && out.length < limit; i++) {
    out.push({ date: keys[i], entry: state.days[keys[i]] });
  }
  return out;
}

// Friendly line for today's picks so far.
export function pickedLine(entry, user, today) {
  var other = user === 'Luke' ? 'Charlotte' : 'Luke';
  if (!entry) return 'Nobody has picked yet today — be the first!';
  if (hasPicked(entry, user) && !hasPicked(entry, other)) {
    return 'You picked — now waiting for ' + other + '…';
  }
  if (!hasPicked(entry, user) && hasPicked(entry, other)) {
    return other + ' already picked — your turn!';
  }
  if (bothPicked(entry)) {
    return isMatch(entry)
      ? 'You matched! Great minds think alike 💛'
      : 'Opposites today — you picked differently!';
  }
  return 'Nobody has picked yet today — be the first!';
}

// --- Page wiring (browser only) ---

if (typeof document !== 'undefined') {
  (function () {
    var questionEl = document.getElementById('wyrQuestion');
    var dateEl = document.getElementById('wyrDate');
    var optionA = document.getElementById('wyrOptionA');
    var optionB = document.getElementById('wyrOptionB');
    var statusEl = document.getElementById('wyrStatus');
    var revealEl = document.getElementById('wyrReveal');
    var historyEl = document.getElementById('wyrHistory');
    var matchesEl = document.getElementById('wyrMatches');
    var streakEl = document.getElementById('wyrStreak');
    var tokenEl = document.getElementById('wyrTokens');
    var noteEl = document.getElementById('previewNote');
    var confettiEl = document.getElementById('wyrConfetti');

    var user = 'Unknown';
    try { user = localStorage.getItem('charlotte-user') || 'Unknown'; } catch (e) {}
    user = (user === 'Luke' || user === 'Charlotte') ? user : 'Unknown';
    var other = user === 'Luke' ? 'Charlotte' : user === 'Charlotte' ? 'Luke' : 'the other one';

    var today = perthToday();
    var question = pickQuestionForDate(today);
    var state = defaultState();
    var demoMode = false;
    var tokenBalance = 0;

    function saveLocal() {
      try { localStorage.setItem(LOCAL_KEY, JSON.stringify(state)); } catch (e) {}
    }

    function loadLocal() {
      try {
        var raw = localStorage.getItem(LOCAL_KEY);
        return raw ? normalizeState(JSON.parse(raw), today) : null;
      } catch (e) {
        return null;
      }
    }

    function burstConfetti() {
      if (!confettiEl) return;
      var emojis = ['💛', '✨', '💛', '🎉', '💛', '✨'];
      for (var i = 0; i < 24; i++) {
        var s = document.createElement('span');
        s.textContent = emojis[i % emojis.length];
        s.style.left = Math.random() * 100 + '%';
        s.style.animationDuration = (1.6 + Math.random() * 1.4) + 's';
        s.style.fontSize = (0.9 + Math.random() * 0.9) + 'rem';
        confettiEl.appendChild(s);
        setTimeout(function (el) { el.remove(); }.bind(null, s), 3200);
      }
    }

    function render() {
      if (dateEl) dateEl.textContent = formatDateKey(today);
      if (questionEl) questionEl.textContent = 'Would you rather…';
      var entry = dayEntry(state, today);
      var mine = entry ? entry[user] : null;
      var theirs = entry && user !== 'Unknown' ? entry[other] : null;

      if (optionA) {
        optionA.querySelector('.wyr-option-text').textContent = question.a;
        optionA.disabled = Boolean(mine) || user === 'Unknown';
        optionA.classList.toggle('picked', mine === 'a');
        optionA.classList.toggle('revealed-match', Boolean(mine === 'a' && theirs === 'a'));
      }
      if (optionB) {
        optionB.querySelector('.wyr-option-text').textContent = question.b;
        optionB.disabled = Boolean(mine) || user === 'Unknown';
        optionB.classList.toggle('picked', mine === 'b');
        optionB.classList.toggle('revealed-match', Boolean(mine === 'b' && theirs === 'b'));
      }

      if (matchesEl) matchesEl.textContent = totalMatches(state);
      if (streakEl) streakEl.textContent = matchStreak(state, today);
      if (tokenEl) tokenEl.textContent = tokenBalance;

      if (statusEl) {
        statusEl.textContent = user === 'Unknown'
          ? 'Sign in to pick — the question is waiting for both of you.'
          : pickedLine(entry, user, today);
      }

      if (revealEl) {
        if (bothPicked(entry)) {
          var matched = isMatch(entry);
          revealEl.style.display = 'block';
          revealEl.innerHTML = '';
          var title = document.createElement('p');
          title.className = 'wyr-reveal-title';
          title.textContent = matched ? 'You matched! 💛' : 'Opposites today!';
          revealEl.appendChild(title);
          var line = document.createElement('p');
          line.className = 'wyr-reveal-line';
          var pickText = function (choice) { return choice === 'a' ? question.a : question.b; };
          line.textContent = matched
            ? 'You both picked “' + pickText(entry.Luke) + '” — great minds! +2 tokens each 🪙'
            : 'Luke picked “' + pickText(entry.Luke) + '” · Charlotte picked “' + pickText(entry.Charlotte) + '”';
          revealEl.appendChild(line);
        } else {
          revealEl.style.display = 'none';
          revealEl.innerHTML = '';
        }
      }

      if (historyEl) {
        historyEl.innerHTML = '';
        var past = historyEntries(state, today, HISTORY_DAYS);
        if (past.length === 0) {
          var empty = document.createElement('p');
          empty.className = 'wyr-history-empty';
          empty.textContent = 'No past questions yet — come back tomorrow to see how you did.';
          historyEl.appendChild(empty);
        } else {
          past.forEach(function (item) {
            var row = document.createElement('div');
            row.className = 'wyr-history-row';
            var q = pickQuestionForDate(item.date);
            var mark = document.createElement('span');
            mark.className = 'wyr-history-mark';
            mark.textContent = isMatch(item.entry) ? '💛' : '↔️';
            row.appendChild(mark);
            var body = document.createElement('div');
            body.className = 'wyr-history-body';
            var d = document.createElement('p');
            d.className = 'wyr-history-date';
            d.textContent = formatDateKey(item.date) + (isMatch(item.entry) ? ' · matched!' : ' · opposites');
            body.appendChild(d);
            var qq = document.createElement('p');
            qq.className = 'wyr-history-q';
            qq.textContent = q.a + '  OR  ' + q.b;
            body.appendChild(qq);
            var picks = document.createElement('p');
            picks.className = 'wyr-history-picks';
            picks.textContent = 'Luke: ' + (item.entry.Luke ? (item.entry.Luke === 'a' ? q.a : q.b) : '—') +
              ' · Charlotte: ' + (item.entry.Charlotte ? (item.entry.Charlotte === 'a' ? q.a : q.b) : '—');
            body.appendChild(picks);
            row.appendChild(body);
            historyEl.appendChild(row);
          });
        }
      }
    }

    function setStatus(text) {
      if (statusEl) statusEl.textContent = text || '';
    }

    function awardMatchTokens() {
      if (demoMode || user === 'Unknown') return;
      var flag = AWARD_KEY + today;
      try {
        if (localStorage.getItem(flag)) return;
      } catch (e) { return; }
      fetch('/api/question-room', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ action: 'playful-award', user: user, amount: MATCH_TOKENS })
      })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.state) {
            tokenBalance = j.state.tokens[user] || 0;
            if (tokenEl) tokenEl.textContent = tokenBalance;
            try { localStorage.setItem(flag, '1'); } catch (e) {}
          }
        })
        .catch(function () { /* The flag stays unset, so it retries next load. */ });
    }

    function afterPick() {
      var entry = dayEntry(state, today);
      render();
      if (isMatch(entry)) {
        burstConfetti();
        awardMatchTokens();
      }
    }

    function loadTokens() {
      if (user === 'Unknown') return;
      fetch('/api/question-room?view=playful-state', { cache: 'no-store' })
        .then(function (r) { return r.json(); })
        .then(function (s) {
          tokenBalance = (s.tokens && s.tokens[user]) || 0;
          if (tokenEl) tokenEl.textContent = tokenBalance;
        })
        .catch(function () {});
    }

    async function loadState() {
      try {
        var res = await fetch('/api/would-you-rather', { credentials: 'same-origin' });
        if (!res.ok) throw new Error('Would-you-rather API unavailable (' + res.status + ')');
        var data = await res.json();
        if (data.error) throw new Error(data.error);
        state = normalizeState(data, today);
        demoMode = false;
        if (noteEl) noteEl.style.display = 'none';
      } catch (e) {
        // Previews have no GitHub token, so the shared game cannot
        // load there: fall back to a per-device game so the page still
        // works to try out, and say so plainly.
        demoMode = true;
        state = loadLocal() || defaultState();
        if (noteEl) noteEl.style.display = 'block';
      }
      render();
      // A match completed on the other person's device still earns
      // this person's tokens when they next open the page.
      if (!demoMode && isMatch(dayEntry(state, today))) awardMatchTokens();
    }

    async function pick(choice) {
      if (user === 'Unknown') {
        setStatus('Sign in to pick — the question is waiting for both of you.');
        return;
      }
      var entry = dayEntry(state, today);
      if (hasPicked(entry, user)) {
        setStatus('You already picked today — come back tomorrow for a new question.');
        return;
      }
      if (optionA) optionA.disabled = true;
      if (optionB) optionB.disabled = true;
      setStatus('Saving your pick…');
      if (demoMode) {
        if (!state.days[today]) state.days[today] = {};
        state.days[today][user] = choice;
        saveLocal();
        afterPick();
        setStatus(pickedLine(dayEntry(state, today), user, today) + ' (Saved on this device only — the shared game lives on the live site.)');
        return;
      }
      try {
        var res = await fetch('/api/would-you-rather', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ action: 'pick', user: user, choice: choice })
        });
        var data = await res.json().catch(function () { return {}; });
        if (!res.ok) throw new Error(data.error || 'Could not save your pick');
        state = normalizeState(data, today);
        afterPick();
        setStatus(pickedLine(dayEntry(state, today), user, today));
      } catch (e) {
        setStatus(e.message || 'Could not save your pick — try again.');
        render();
      }
    }

    if (optionA) optionA.addEventListener('click', function () { pick('a'); });
    if (optionB) optionB.addEventListener('click', function () { pick('b'); });

    loadTokens();
    loadState();
  })();
}
