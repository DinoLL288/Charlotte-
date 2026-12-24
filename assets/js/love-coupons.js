// Love coupons — a little book of promises either of them can
// give each other. Add a coupon for the other person, cash one in
// when they give it to you, and only the giver can take one back
// while it is still unused. Pure helpers are exported so tests can
// check them without a DOM.

// Can this person cash this coupon in? Only the other person can
// — your own coupons are promises you made, not ones you can spend
// yourself — and a coupon nobody has used yet.
export function canRedeem(coupon, user) {
  if (!coupon) return false;
  if (coupon.redeemedBy) return false;
  if (user !== 'Luke' && user !== 'Charlotte') return false;
  return coupon.from !== user;
}

// Can this person take this coupon back? Only the giver, and only
// while it is still unused — a redeemed coupon stays as a memory.
export function canRemove(coupon, user) {
  if (!coupon) return false;
  if (coupon.redeemedBy) return false;
  return coupon.from === user;
}

// How many coupons are still waiting to be cashed in.
export function countActive(coupons) {
  if (!Array.isArray(coupons)) return 0;
  return coupons.filter(function (coupon) { return Boolean(coupon) && !coupon.redeemedBy; }).length;
}

// How many have been cashed in.
export function countRedeemed(coupons) {
  if (!Array.isArray(coupons)) return 0;
  return coupons.filter(function (coupon) { return Boolean(coupon) && Boolean(coupon.redeemedBy); }).length;
}

// "From Luke · 24 Dec" — the date in Perth time, short and
// readable on a coupon card.
export function givenLabel(coupon) {
  if (!coupon || !coupon.from) return '';
  var label = 'From ' + coupon.from;
  if (coupon.createdAt) {
    var when = new Date(coupon.createdAt);
    if (!Number.isNaN(when.getTime())) {
      label += ' · ' + when.toLocaleDateString('en-AU', { timeZone: 'Australia/Perth', day: 'numeric', month: 'short' });
    }
  }
  return label;
}

// "Redeemed by Charlotte · 24 Dec".
export function redeemedLabel(coupon) {
  if (!coupon || !coupon.redeemedBy) return '';
  var label = 'Redeemed by ' + coupon.redeemedBy;
  if (coupon.redeemedAt) {
    var when = new Date(coupon.redeemedAt);
    if (!Number.isNaN(when.getTime())) {
      label += ' · ' + when.toLocaleDateString('en-AU', { timeZone: 'Australia/Perth', day: 'numeric', month: 'short' });
    }
  }
  return label;
}

if (typeof document !== 'undefined') {
  (function () {
    var formEl = document.getElementById('couponForm');
    var titleEl = document.getElementById('couponTitle');
    var noteEl = document.getElementById('couponNote');
    var emojiEl = document.getElementById('couponEmoji');
    var activeEl = document.getElementById('couponActive');
    var usedEl = document.getElementById('couponUsed');
    var countEl = document.getElementById('couponCount');
    var statusEl = document.getElementById('couponStatus');
    if (!activeEl) return;

    var user = 'Unknown';
    try {
      user = localStorage.getItem('charlotte-user') || 'Unknown';
    } catch (e) {}

    var coupons = [];
    var busy = false;
    // Whether the first load has settled, and which load is newest
    // — a slow first response must not overwrite a newer save.
    var loaded = false;
    var loadToken = 0;
    // Which coupon had the keyboard focus, so a re-render can put it back.
    var focusedId = null;

    function setStatus(message, isError) {
      if (!statusEl) return;
      statusEl.textContent = message || '';
      statusEl.classList.toggle('error', Boolean(isError));
    }

    // Buttons show the busy state: a save can take a while when it
    // retries, and extra taps during it are ignored silently.
    // The add button also stays off until the first load settles,
    // so a coupon added before the list arrives cannot be hidden
    // by the late response.
    function refreshButtons() {
      var submit = formEl ? formEl.querySelector('button[type="submit"]') : null;
      if (submit) submit.disabled = busy || !loaded;
      var cardButtons = document.querySelectorAll('.coupon-actions button');
      for (var i = 0; i < cardButtons.length; i++) {
        cardButtons[i].disabled = busy;
      }
    }

    function setBusy(value) {
      busy = value;
      refreshButtons();
    }

    function renderCoupon(coupon) {
      var card = document.createElement('li');
      card.className = 'coupon-card' + (coupon.redeemedBy ? ' used' : '');
      var emoji = document.createElement('span');
      emoji.className = 'coupon-emoji';
      emoji.textContent = coupon.emoji || '🎟️';
      var body = document.createElement('div');
      body.className = 'coupon-body';
      var title = document.createElement('strong');
      title.className = 'coupon-title';
      title.textContent = coupon.title;
      var note = document.createElement('p');
      note.className = 'coupon-note';
      note.textContent = coupon.note || '';
      var meta = document.createElement('span');
      meta.className = 'coupon-meta';
      meta.textContent = coupon.redeemedBy ? redeemedLabel(coupon) : givenLabel(coupon);
      body.append(title, note, meta);
      card.append(emoji, body);
      if (!coupon.redeemedBy) {
        var actions = document.createElement('div');
        actions.className = 'coupon-actions';
        if (canRedeem(coupon, user)) {
          var redeem = document.createElement('button');
          redeem.type = 'button';
          redeem.className = 'button';
          redeem.dataset.id = coupon.id;
          redeem.textContent = 'Redeem';
          redeem.addEventListener('click', function () { onAction(coupon, 'redeem'); });
          actions.appendChild(redeem);
        } else if (coupon.from === user) {
          var waiting = document.createElement('span');
          waiting.className = 'coupon-waiting';
          waiting.textContent = 'Waiting for them to cash it in';
          actions.appendChild(waiting);
        }
        if (canRemove(coupon, user)) {
          var remove = document.createElement('button');
          remove.type = 'button';
          remove.className = 'button secondary';
          remove.dataset.id = coupon.id;
          remove.textContent = 'Take back';
          remove.addEventListener('click', function () { onAction(coupon, 'remove'); });
          actions.appendChild(remove);
        }
        card.appendChild(actions);
      }
      return card;
    }

    function render() {
      var active = coupons.filter(function (coupon) { return !coupon.redeemedBy; });
      var used = coupons.filter(function (coupon) { return Boolean(coupon.redeemedBy); });
      if (countEl) {
        countEl.textContent = !loaded
          ? 'Loading the coupons…'
          : coupons.length
            ? countActive(coupons) + ' to cash in · ' + countRedeemed(coupons) + ' cashed in'
            : 'No coupons yet — add one above.';
      }
      if (active.length === 0) {
        var noneActive = document.createElement('li');
        noneActive.className = 'coupon-empty';
        noneActive.textContent = 'No coupons to cash in yet — add one above.';
        activeEl.replaceChildren(noneActive);
      } else {
        activeEl.replaceChildren(...active.map(renderCoupon));
      }
      if (used.length === 0) {
        var empty = document.createElement('li');
        empty.className = 'coupon-empty';
        empty.textContent = 'Nothing cashed in yet — the memories will land here.';
        usedEl.replaceChildren(empty);
      } else {
        usedEl.replaceChildren(...used.map(renderCoupon));
      }
      if (focusedId) {
        var again = activeEl.querySelector('[data-id="' + focusedId + '"]')
          || usedEl.querySelector('[data-id="' + focusedId + '"]');
        if (again) {
          again.focus();
        } else if (statusEl) {
          // The card is gone — a redeemed card has no buttons and a
          // removed card is not there at all — so focus the status
          // instead, which also scrolls it into view on a phone.
          statusEl.focus();
        }
        focusedId = null;
      }
      refreshButtons();
    }

    async function load() {
      var token = ++loadToken;
      try {
        const res = await fetch('/api/love-coupons');
        const data = await res.json();
        // A newer load has taken over — this response is stale and
        // must not overwrite the newer list.
        if (token !== loadToken) return;
        if (!res.ok || !Array.isArray(data.coupons)) {
          throw new Error(data && data.error ? data.error : 'Could not load the coupons');
        }
        coupons = data.coupons;
        loaded = true;
        render();
      } catch (e) {
        if (token !== loadToken) return;
        loaded = true;
        if (countEl) countEl.textContent = 'Couldn’t load the coupons';
        setStatus('Could not load the coupons — please try again.', true);
      } finally {
        refreshButtons();
      }
    }

    async function post(body) {
      const res = await fetch('/api/love-coupons', {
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

    // Cashing in or taking back is one tap with no undo, so ask
    // first — the same confirm the bucket list and our songs use.
    async function confirmAction(coupon, action) {
      var dialog = (typeof window !== 'undefined' && window.siteDialog) || null;
      if (!dialog) return true;
      if (action === 'redeem') {
        return dialog.confirm('Cash in “' + coupon.title + '”?', {
          title: 'Cash in this coupon?',
          confirmText: 'Cash it in',
          cancelText: 'Not yet'
        });
      }
      return dialog.confirm('Take back “' + coupon.title + '”?', {
        title: 'Take back this coupon?',
        confirmText: 'Take it back',
        cancelText: 'Keep it',
        danger: true
      });
    }

    async function onAction(coupon, action) {
      if (busy) return;
      var confirmed = await confirmAction(coupon, action);
      if (!confirmed) return;
      setBusy(true);
      focusedId = coupon.id;
      setStatus('Saving…');
      try {
        const data = await post({ action, id: coupon.id, by: user });
        coupons = data.coupons;
        render();
        if (action === 'redeem') {
          setStatus('Cashed in! Enjoy it 🎟️');
        } else {
          setStatus('Taken back — the coupon is gone from the book.');
        }
      } catch (e) {
        // The tap may have been refused because the partner cashed
        // the same coupon in first — reload, so the book shows what
        // is really saved instead of staying stale.
        await load();
        setStatus(e.fromApi ? e.message : 'Could not save — please try again.', true);
      } finally {
        setBusy(false);
      }
    }

    if (formEl) {
      formEl.addEventListener('submit', async function (e) {
        e.preventDefault();
        if (busy) return;
        if (!loaded) {
          setStatus('Still loading the coupons — one moment.', true);
          return;
        }
        var title = titleEl ? titleEl.value.trim() : '';
        if (!title) {
          setStatus('Give the coupon a title first.', true);
          if (titleEl) titleEl.focus();
          return;
        }
        setBusy(true);
        setStatus('Adding your coupon…');
        try {
          const data = await post({
            action: 'add',
            title,
            note: noteEl ? noteEl.value.trim() : '',
            emoji: emojiEl ? emojiEl.value : '🎟️',
            from: user
          });
          coupons = data.coupons;
          render();
          formEl.reset();
          setStatus('Added — it is in the book, waiting to be cashed in 🎟️');
        } catch (err) {
          await load();
          setStatus(err.fromApi ? err.message : 'Could not save — please try again.', true);
        } finally {
          setBusy(false);
        }
      });
    }

    refreshButtons();
    load();
  })();
}
