// The hub owns the main catalogue. This short list adds direct paths to pages
// that otherwise take a second hop through Games or the footer.
const extraPages = [
  ['profile', 'Settings', '⚙', 'Display, preferences and account'],
  ['stickers', 'Stickers', '🎨', 'Collect and place stickers'],
  ['discoveries', 'Discoveries', '✦', 'Tokens and hidden surprises'],
  ['original-heart', 'My first heart page', '♡', 'The original little heart'],
  ['color-tap', 'Color Tap', '🎨', 'Games · Colour matching'],
  ['hangman', 'Save the heart', '💌', 'Games · Guess the word'],
  ['ask-the-heart', 'Ask the heart', '🔮', 'Games'],
  ['plushie-claw', 'Plushie claw', '🧸', 'Games'],
  ['bubble-pop', 'Bubble popping', '🫧', 'Games'],
  ['ball-course', 'Ball course', '🎢', 'Games'],
  ['four-in-a-row', 'Four in a row', '🔴', 'Games · Connect four'],
  ['our-word', 'Our Word', '🔤', 'Games · Five letters'],
  ['know-me-quiz', 'Know me quiz', '🧠', 'Games'],
  ['date-bingo', 'Date bingo', '🎱', 'Games'],
  ['photo-hunt', 'Photo hunt', '📸', 'Games'],
  ['love-coupons', 'Love coupons', '🎟️', 'Games · Vouchers']
];

const aliases = {
  messages: 'message notes letters post inbox',
  gallery: 'pictures albums photos video camera memories',
  'our-life': 'films books recommendations awards cooking recipes projects',
  whiteboard: 'math maths school homework drawing draw study doodles',
  apart: 'quiet moon purple comfort',
  play: 'truth dare bingo nicknames clues',
  calendar: 'plans schedule events countdown next up together',
  'open-when': 'letters envelopes',
  mood: 'feelings check in',
  love: 'heart timer counter together',
  'our-songs': 'playlist music',
  journal: 'diary entry memories',
  wishes: 'stars sky',
  watch: 'movies youtube video',
  profile: 'avatar name size text motion'
};

export const ideas = {
  cosy: {
    5: [
      ['love', 'One photo, two memories', 'Open Our photos. Take turns pointing out one tiny detail you remember from that day.'],
      ['messages', 'A three-line note', 'Write three short lines. Something you noticed, something you loved and something you’re looking forward to.'],
      ['our-songs', 'A song for today', 'Pick a song that fits today. Tell each other which part made you think of them.']
    ],
    15: [
      ['gallery', 'Our tiny exhibition', 'Choose one photo each. Give it a title like it belongs in a gallery, then trade the stories behind the titles.'],
      ['story', 'The little things', 'Pick a month. Find a moment you both remember and tell each other what happened just before it.'],
      ['wishlist', 'A perfect slow morning', 'Imagine a morning with no plans. Choose a breakfast, a place and one thing to bring along.']
    ],
    30: [
      ['watch', 'A tiny film festival', 'Pick one short video each. Watch them together and give out an award for the best five seconds.'],
      ['our-life', 'Our cosy café', 'Design a two-person café menu. Pick a snack each, give them names and save your favourite recipe.'],
      ['bucket-list', 'Our next free afternoon', 'Each suggest a place you can reach for free. Choose one and plan a rainy-day backup.']
    ]
  },
  laugh: {
    5: [
      ['would-you-rather', 'Make a prediction', 'Guess the other person’s answer before picking your own. Explain your choice in exactly five words.'],
      ['whiteboard', 'One-line portraits', 'Draw each other without lifting your finger. Give the portraits very serious museum titles.'],
      ['daily-question', 'The wrong answer first', 'Give the silliest possible answer out loud. Then write your real one.']
    ],
    15: [
      ['two-truths', 'The plot twist', 'Pick one theme, like childhood or school trips. Mix one invented detail in with two true ones.'],
      ['four-in-a-row', 'Best of three', 'Choose ridiculous team names and play three quick rounds. The winner names your next snack.'],
      ['play', 'Make an us bingo card', 'Fill the squares with things you both do without noticing. Try to make each other laugh.']
    ],
    30: [
      ['question-night', 'A very official interview', 'Take turns being the host. After every answer, ask one completely unexpected follow-up.'],
      ['photo-hunt', 'A colour hunt', 'Pick a colour. Find three objects each and compare the strangest things you found.'],
      ['games', 'The tiny tournament', 'Pick a word game, a puzzle and a game neither of you knows. Swap who chooses each round.']
    ]
  },
  make: {
    5: [
      ['whiteboard', 'Finish my doodle', 'Draw three random lines. Let the other person turn them into something, then swap.'],
      ['wishes', 'Two little wishes', 'Make one wish for this week and one for a year from now. Give each a tiny name.'],
      ['journal', 'Six words each', 'Describe today in six words each. Put the two sentences together as a tiny journal entry.']
    ],
    15: [
      ['our-life', 'Invent an award', 'Pick a tiny moment that deserves a medal. Give it a name and write a one-sentence acceptance speech.'],
      ['whiteboard', 'Our dream room', 'One person draws the floor plan. The other adds the furniture, including one impossible object.'],
      ['our-songs', 'Soundtrack of us', 'Choose a song for the opening scene, a funny moment and the credits of a film about you two.']
    ],
    30: [
      ['journal', 'Our mini magazine', 'Write a headline for the week, choose a cover moment and add a quote each. Save it as one entry.'],
      ['our-life', 'A project for two', 'Think of something you’d like to learn together. Pick a tiny first step you can finish today.'],
      ['bucket-list', 'Build a day out', 'Each plan half a day. Agree on a budget and a meeting point, then reveal both halves together.']
    ]
  }
};

const normal = text => text.toLowerCase().normalize('NFKD').replace(/[’']/g, '').replace(/[^a-z0-9]+/g, ' ').trim();

export function findPages(pages, query) {
  const phrase = normal(query);
  const words = phrase.split(' ');
  return pages.map(page => {
    const title = normal(page.title);
    const keywords = normal([title, page.detail, page.key, aliases[page.key] || ''].join(' '));
    const score = !phrase ? 1 : title === phrase ? 5 : title.startsWith(phrase) ? 4 :
      title.includes(phrase) ? 3 : words.every(word => keywords.includes(word)) ? 2 : 0;
    return { page, score };
  }).filter(hit => hit.score).sort((a,b) => b.score - a.score).map(hit => hit.page);
}

function catalogue(doc) {
  const pages = new Map();
  for (const row of doc.querySelectorAll('a.calm-row[href]')) {
    if (row.hasAttribute('data-next-up')) continue;
    const href = row.getAttribute('href');
    const key = href.replace(/\.html$/, '');
    const title = row.querySelector('.calm-title')?.textContent.trim();
    if (!title || pages.has(key)) continue;
    pages.set(key, { key, title, href, icon: row.querySelector('.calm-icon')?.textContent || '✦',
      detail: row.querySelector('.calm-sub')?.textContent || '' });
  }
  for (const [key, title, icon, detail] of extraPages) {
    if (!pages.has(key)) pages.set(key, { key, title, icon, detail, href: key + '.html' });
  }
  return pages;
}

export function mountGuide(doc) {
  const get = id => doc.getElementById(id);
  const actions = get('hubActions');
  if (!actions || !get('findFeature').showModal) return;
  const pages = catalogue(doc);
  const finder = get('findFeature');
  const search = get('pageSearch');
  const results = get('finderResults');
  const chooser = get('togetherIdeas');
  const all = Array.from(pages.values());

  function displayResults() {
    const hits = findPages(all, search.value);
    get('finderCount').textContent = hits.length === 0 ? 'No pages found. Try “photos” or “games”.' :
      !search.value.trim() ? 'Browse · ' + hits.length :
      hits.length + (hits.length === 1 ? ' match' : ' matches');
    const fragment = doc.createDocumentFragment();
    for (const page of hits) {
      const link = doc.createElement('a');
      link.href = page.href;
      const icon = doc.createElement('span');
      icon.textContent = page.icon;
      icon.setAttribute('aria-hidden','true');
      const label = doc.createElement('strong');
      label.textContent = page.title;
      const hint = doc.createElement('small');
      hint.textContent = page.detail;
      label.append(hint);
      link.append(icon, label);
      fragment.append(link);
    }
    results.replaceChildren(fragment);
    results.scrollTop = 0;
  }

  function openSearch() {
    search.value = '';
    displayResults();
    finder.showModal();
    search.focus();
  }
  search.addEventListener('input',displayResults);
  search.addEventListener('keydown', event => {
    if (event.isComposing) return;
    if (event.key === 'Enter' && search.value.trim()) {
      event.preventDefault();
      results.querySelector('a')?.click();
    } else if (event.key === 'ArrowDown') {
      event.preventDefault();
      results.querySelector('a')?.focus();
    }
  });
  doc.addEventListener('keydown',event => {
    if (event.key !== '/' || event.defaultPrevented || event.ctrlKey || event.metaKey || event.altKey ||
        event.target.isContentEditable || event.target.closest?.('input,textarea,select,[role=textbox]') ||
        doc.querySelector('dialog[open]')) return;
    event.preventDefault();
    openSearch();
  });

  let pick = 0;
  function suggest() {
    const minutes = chooser.querySelector('[name=minutes]:checked').value;
    const mood = chooser.querySelector('[name=feeling]:checked').value;
    const options = ideas[mood][minutes];
    const [key, title, text] = options[pick % options.length];
    const page = pages.get(key);
    get('ideaName').textContent = title;
    get('ideaText').textContent = text;
    get('ideaGo').textContent = page ? page.title + ' →' : 'Back to the hub';
    get('ideaGo').href = page ? page.href : '#hubActions';
  }
  chooser.addEventListener('change', () => { pick = 0; suggest(); });
  get('ideaAgain').addEventListener('click', () => { pick++; suggest(); });
  get('openFinder').addEventListener('click',openSearch);
  get('openIdeas').addEventListener('click', () => { suggest(); chooser.showModal(); });
  for (const sheet of [finder,chooser]) {
    sheet.querySelector('.sheet-close').addEventListener('click', () => sheet.close());
    sheet.addEventListener('click',event => {
      if (event.target.closest('a')) sheet.close();
      if (event.target !== sheet) return;
      const box = sheet.getBoundingClientRect();
      if (event.clientX < box.left || event.clientX > box.right || event.clientY < box.top || event.clientY > box.bottom) sheet.close();
    });
  }
  actions.hidden = false;
}

if (typeof document !== 'undefined') mountGuide(document);
