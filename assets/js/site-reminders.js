/* Special-day reminders (shell only).
   - An in-app banner for the nearest special day, shown within a week of it (or
     the person's heads-up setting, whichever is longer).
   - A browser notification, once per reminder, when permission is granted and the
     person's reminder time has passed.
   Dates come from window.CHARLOTTE_LUKE_SPECIAL_DATES (special-dates.js).
   Preferences come from the 'charlotte-preferences' event and
   GET /api/question-room?view=preferences. Banner styles live in site-bundle.css. */

(() => {
  'use strict';

  const user = localStorage.getItem('charlotte-user');
  const dates = window.CHARLOTTE_LUKE_SPECIAL_DATES || [];
  if (!user || !dates.length) return;

  const CHECK_EVERY_MS = 60 * 1000;
  const BANNER_MIN_DAYS = 7;
  let preferences = { reminderLeadDays: 1, reminderTime: '09:00' };

  // The banner is created once and shown/hidden by check().
  const banner = document.createElement('a');
  banner.id = 'special-date-reminder';
  banner.hidden = true;
  banner.innerHTML = '<span class="special-date-icon"></span><span class="special-date-copy"><strong></strong><small></small></span><span aria-hidden="true">›</span>';
  document.body.append(banner);

  function upcoming() {
    const now = new Date();
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    return dates.map((item) => {
      const [month, day] = item.date.split('-').map(Number);
      let target = new Date(now.getFullYear(), month - 1, day);
      if (target < today) target = new Date(now.getFullYear() + 1, month - 1, day);
      return { ...item, target, days: Math.round((target - today) / 86400000) };
    }).sort((a, b) => a.days - b.days);
  }

  function showBanner(item) {
    const date = `${item.target.getFullYear()}-${String(item.target.getMonth() + 1).padStart(2, '0')}-${String(item.target.getDate()).padStart(2, '0')}`;
    const when = item.days === 0
      ? 'Today is our special day'
      : item.days === 1
        ? 'Tomorrow is our special day'
        : `Our special day is in ${item.days} days`;
    banner.href = `calendar.html#${date}`;
    banner.querySelector('.special-date-icon').textContent = item.icon;
    banner.querySelector('strong').textContent = `${when}: ${item.title}`;
    banner.querySelector('small').textContent = 'Our reminder is here whenever we open the site.';
    banner.hidden = false;
  }

  function check() {
    const now = new Date();
    const items = upcoming();
    const nearest = items[0];
    const lead = Number(preferences.reminderLeadDays) || 0;
    if (nearest && nearest.days <= Math.max(lead, BANNER_MIN_DAYS)) showBanner(nearest);
    else banner.hidden = true;

    if (!('Notification' in window) || Notification.permission !== 'granted') return;
    const [hour, minute] = (preferences.reminderTime || '09:00').split(':').map(Number);
    if (now.getHours() * 60 + now.getMinutes() < hour * 60 + minute) return;
    items.forEach((item) => {
      const offsets = [...new Set([0, lead])];
      if (!offsets.includes(item.days)) return;
      const key = `charlotte-reminder-shown-${user}-${item.id}-${item.target.getFullYear()}-${item.days}`;
      if (localStorage.getItem(key)) return;
      localStorage.setItem(key, 'shown');
      const description = item.days === 0 ? `${item.title} is today` : `${item.title} is in ${item.days} days`;
      try {
        new Notification(`${item.icon} ${description}`, { body: 'A little heads-up for our special day 💛', tag: key });
      } catch (error) {
        // A browser that refuses the notification should not log an error.
      }
    });
  }

  window.addEventListener('charlotte-preferences', (event) => {
    preferences = { ...preferences, ...(event.detail || {}) };
    check();
  });

  fetch('/api/question-room?view=preferences&user=' + encodeURIComponent(user), { cache: 'no-store' })
    .then((response) => (response.ok ? response.json() : null))
    .then((value) => { if (value) preferences = { ...preferences, ...value }; check(); })
    .catch(() => { check(); });

  check();
  setInterval(check, CHECK_EVERY_MS);
})();
