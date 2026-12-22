// Photo hunt — a shared list of 12 cute photo missions to do
// together. Tap a mission when you've done it and it is ticked
// with your name and the date; only the person who ticked a
// mission can untick it. Pure helpers are exported so tests can
// check them without a DOM.

// Can this person untick this mission? Only the person who
// ticked it can — and a mission nobody has done cannot be unticked.
export function canUntick(mission, user) {
  if (!mission) return false;
  if (!mission.doneBy) return false;
  return mission.doneBy === user;
}

// How many missions are ticked.
export function countDone(missions) {
  if (!Array.isArray(missions)) return 0;
  return missions.filter(function (mission) { return Boolean(mission && mission.doneBy); }).length;
}

// Is the whole hunt done? An empty list is not a finished hunt.
export function allDone(missions) {
  if (!Array.isArray(missions) || missions.length === 0) return false;
  return missions.every(function (mission) { return Boolean(mission && mission.doneBy); });
}

// "Done by Luke · 22 Dec" — the date in Perth time, short and
// readable on a mission row.
export function doneLabel(mission) {
  if (!mission || !mission.doneBy) return '';
  var label = 'Done by ' + mission.doneBy;
  if (mission.doneAt) {
    var when = new Date(mission.doneAt);
    if (!Number.isNaN(when.getTime())) {
      label += ' · ' + when.toLocaleDateString('en-AU', { timeZone: 'Australia/Perth', day: 'numeric', month: 'short' });
    }
  }
  return label;
}

if (typeof document !== 'undefined') {
  (function () {
    var listEl = document.getElementById('huntList');
    var countEl = document.getElementById('huntCount');
    var statusEl = document.getElementById('huntStatus');
    var doneEl = document.getElementById('huntDone');
    if (!listEl) return;

    var user = 'Unknown';
    try {
      user = localStorage.getItem('charlotte-user') || 'Unknown';
    } catch (e) {}

    var missions = [];
    var busy = false;
    // Which mission had the keyboard focus, so a re-render can put it back.
    var focusedId = null;

    function setStatus(message, isError) {
      if (!statusEl) return;
      statusEl.textContent = message || '';
      statusEl.classList.toggle('error', Boolean(isError));
    }

    function render() {
      var done = countDone(missions);
      if (countEl) countEl.textContent = missions.length
        ? done + ' of ' + missions.length + ' done'
        : 'Loading the hunt…';
      if (doneEl) doneEl.hidden = !allDone(missions);
      listEl.replaceChildren(...missions.map(function (mission) {
        var row = document.createElement('li');
        var button = document.createElement('button');
        button.type = 'button';
        button.className = 'hunt-mission' + (mission.doneBy ? ' done' : '');
        button.dataset.id = mission.id;
        if (mission.doneBy && !canUntick(mission, user)) {
          button.disabled = true;
          button.title = 'Done by ' + mission.doneBy + ' — only they can untick it';
        }
        var emoji = document.createElement('span');
        emoji.className = 'hunt-emoji';
        emoji.textContent = mission.emoji || '📸';
        var text = document.createElement('span');
        text.className = 'hunt-text';
        text.textContent = mission.text;
        var by = document.createElement('span');
        by.className = 'hunt-by';
        by.textContent = doneLabel(mission);
        button.append(emoji, text, by);
        button.addEventListener('click', function () { onTap(mission); });
        row.appendChild(button);
        return row;
      }));
      if (focusedId) {
        var again = listEl.querySelector('[data-id="' + focusedId + '"]');
        if (again) again.focus();
        focusedId = null;
      }
    }

    async function load() {
      try {
        const res = await fetch('/api/photo-hunt');
        const data = await res.json();
        if (!res.ok || !Array.isArray(data.missions)) {
          throw new Error(data && data.error ? data.error : 'Could not load the hunt');
        }
        missions = data.missions;
        render();
      } catch (e) {
        setStatus('Could not load the photo hunt — please try again.', true);
      }
    }

    async function onTap(mission) {
      if (busy) return;
      var wasDone = Boolean(mission.doneBy);
      if (wasDone && !canUntick(mission, user)) return;
      busy = true;
      focusedId = mission.id;
      setStatus('Saving…');
      try {
        const res = await fetch('/api/photo-hunt', {
          method: 'POST',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({
            action: wasDone ? 'untick' : 'tick',
            id: mission.id,
            by: user
          })
        });
        // A dropped connection or an error page is not JSON — read
        // it safely so a technical message never reaches the screen.
        const data = await res.json().catch(function () { return {}; });
        if (!res.ok || !data.ok) {
          const error = new Error(data.error || 'Could not save — please try again.');
          error.fromApi = true;
          throw error;
        }
        missions = data.missions;
        render();
        if (data.allDone) {
          setStatus('That’s the whole hunt — every mission done! 🎉');
        } else if (wasDone) {
          setStatus('Unticked — the mission is back on the hunt.');
        } else {
          setStatus('Done! Nice one 📸');
        }
      } catch (e) {
        // The tap may have been refused because the partner ticked
        // the same mission first — reload, so the row shows what is
        // really saved instead of staying stale.
        await load();
        setStatus(e.fromApi ? e.message : 'Could not save — please try again.', true);
      } finally {
        busy = false;
      }
    }

    load();
  })();
}
