// Open when… — sealed letters for the moments Luke can't be right there.
// The letter text lives here so tests can check it without a DOM; the page
// (open-when.html) renders the envelopes and the letter view from this data.
// Opened state is per user in localStorage, so each of us sees our own
// opened letters. These are Luke's own words, written 29 November 2026.

export const OPEN_WHEN_LETTERS = [
  {
    id: 'miss-me',
    emoji: '💌',
    title: 'Open when you miss me',
    body: [
      "I miss youuuu",
      "I miss talking to you, I miss being around you, I miss having you next to me and just being able to do things with you",
      "I think the thing I miss most is just having you there, even if we're not doing anything particularly interesting",
      "and when I see you again I'm giving you the biggest hug ever",
      "I love youuuuu",
    ],
    written: '29 November 2026',
  },
  {
    id: 'cant-sleep',
    emoji: '🌙',
    title: 'Open when you can’t sleep',
    body: [
      "Charlotteeeee",
      "go get yourself comfy, get some water if you need it, get your blankets all sorted and just relax for a bit",
      "you don't need to worry about anything right now, you can just rest",
      "and if you still can't sleep, just remember that I'm here and I love you",
      "and when you wake up tomorrow, GOOD MORNINGGGG",
      "I hope you slept well, I love you",
    ],
    written: '29 November 2026',
  },
  {
    id: 'bad-day',
    emoji: '🌧️',
    title: 'Open when you’re having a bad day',
    body: [
      "heyyyy",
      "I'm sorry you've had a bad day :(",
      "firstly, remember that you don't have to deal with everything at once",
      "take a little break, get comfortable, have something you enjoy and just give yourself some time",
      "and remember that you've gotten through bad days before, including days that probably felt impossible at the time",
      "you got through those, and you'll get through this one too",
      "I'm proud of you, always",
      "I love you",
    ],
    written: '29 November 2026',
  },
  {
    id: 'need-a-laugh',
    emoji: '😂',
    title: 'Open when you need a laugh',
    body: [
      "CHARLOTTE",
      "I HAVE A VERY IMPORTANT QUESTION",
      "if a fish has a birthday, does it get a birthday CAKE or a birthday FISH",
      "please consider this carefully",
      "anyway",
      "I love you and I hope this has successfully wasted at least 4 seconds of your time",
    ],
    written: '29 November 2026',
  },
  {
    id: 'need-courage',
    emoji: '💪',
    title: 'Open when you need courage',
    body: [
      "Charlotteeeee",
      "I know you can do this",
      "and I know that sometimes things can seem a lot harder than they actually are, especially when you're worried about how they're going to go",
      "but think about all the things you've already done that you were nervous about",
      "think about how much you've improved at maths, how much you've managed to overcome and all the things you've done even when you weren't particularly confident",
      "you've already proven that being scared of something doesn't mean you can't do it",
      "I believe in you",
      "and I'll always be proud of you, regardless of how things turn out",
      "I love you",
    ],
    written: '29 November 2026',
  },
  {
    id: 'amazing-day',
    emoji: '⭐',
    title: 'Open when something amazing happened',
    body: [
      "CHARLOTTEEEEE",
      "THAT'S SO GOOD",
      "I'M SO PROUD OF YOUUUU",
      "I hope you know how happy it makes me when things go well for you",
      "I want to hear EVERYTHING",
      "every little detail, every conversation, every funny thing that happened",
      "I want the entire story",
      "you deserve good days, and I hope you have many many more of them",
      "I love youuuu",
    ],
    written: '29 November 2026',
  },
  {
    id: 'far-apart',
    emoji: '🌏',
    title: 'Open when we feel far apart',
    body: [
      "even if we're not physically together, that doesn't change how much I love you",
      "I still want to hear about your day, I still want to talk to you, and I still want to know all the little things that happen",
      "distance doesn't change any of that",
      "and I can't wait until we can do things together again",
      "whether that's going somewhere, watching something, being silly, or literally just sitting next to each other doing absolutely nothing",
      "I love you, and I can't wait to see you again",
    ],
    written: '29 November 2026',
  },
  {
    id: 'special-day',
    emoji: '🎉',
    title: 'Open when it’s a special day',
    body: [
      "HAPPY SPECIAL DAYYYYY",
      "I hope you know how much you mean to me",
      "my favourite thing about you is honestly how much you care about the people you love",
      "you put so much thought into the little things, and you make me feel incredibly loved in ways I don't think you even realise",
      "I hope this year brings you happiness, confidence, lots of good memories, and plenty of things to be excited about",
      "I hope you get to achieve the things you want to achieve, and I hope you have so many reasons to be proud of yourself",
      "you deserve all of it",
      "I love you so so much Charlotte",
      "❤️",
    ],
    written: '29 November 2026',
  },
];

export function storageKeyFor(user) {
  return 'open-when-opened:' + (user || 'guest');
}

// Opened letters: { [letterId]: ISO date string }. Tolerates missing or
// corrupt stored data by starting fresh.
export function loadOpened(storage, user) {
  try {
    const raw = storage.getItem(storageKeyFor(user));
    if (!raw) return {};

    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return {};
    }

    const opened = {};
    Object.keys(parsed).forEach((id) => {
      if (typeof parsed[id] === 'string') {
        opened[id] = parsed[id];
      }
    });

    return opened;
  } catch (e) {
    return {};
  }
}

export function saveOpened(storage, user, opened) {
  try {
    storage.setItem(storageKeyFor(user), JSON.stringify(opened || {}));
  } catch (e) {
    // Storage full or unavailable (private mode): opened marks are
    // best-effort and the letters still open fine.
  }
}

// Pure: returns a new opened map with `id` marked opened at `now`.
export function markOpened(opened, id, now) {
  const next = Object.assign({}, opened || {});
  next[id] = (now instanceof Date ? now : new Date()).toISOString();
  return next;
}

// Pure: returns a new opened map with `id` removed, so the letter looks
// sealed again. An id that was never opened leaves the map unchanged.
export function unmarkOpened(opened, id) {
  const next = Object.assign({}, opened || {});
  delete next[id];
  return next;
}

// Who breaks the seal by opening a letter? Luke only ever opens his own
// words to read or edit them, so his opens never mark a letter opened.
export function shouldMarkOpened(user) {
  return user !== 'Luke';
}

export function openedCount(opened) {
  return Object.keys(opened || {}).length;
}

// '2026-11-27T…' -> '27 Nov 2026' (en-AU, short). Falls back to the raw
// value when it cannot be parsed.
export function formatOpenedDate(iso) {
  const date = new Date(iso || '');
  if (isNaN(date.getTime())) return String(iso || '');

  return date.toLocaleDateString('en-AU', {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}

export function escapeHtml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}
