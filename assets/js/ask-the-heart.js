// Ask the heart — a Magic 8-ball style fortune teller for yes/no questions.
// Think of a question (or type it in), tap the big heart, and it answers
// with something sweet, silly, or straight from the heart.
//
// The pure logic is exported so tests/ask-the-heart.test.mjs can check it
// without a browser. The DOM wiring at the bottom only runs in a browser.

export const ANSWERS = [
  // Yes — the heart is sure.
  { text: 'Yes — a thousand times yes 💕', mood: 'yes' },
  { text: 'The heart says yes, no doubt about it', mood: 'yes' },
  { text: 'Absolutely. Go for it!', mood: 'yes' },
  { text: 'Yes! And the stars agree ⭐', mood: 'yes' },
  { text: 'Without a doubt — the heart is sure', mood: 'yes' },
  { text: 'Yes, and you already knew that 😉', mood: 'yes' },
  { text: 'All signs point to yes', mood: 'yes' },
  { text: 'Yes — hold hands and do it', mood: 'yes' },
  // Maybe — the heart is still deciding.
  { text: 'Maybe… ask again when the stars are out ✨', mood: 'maybe' },
  { text: 'The heart is still thinking — ask again soon', mood: 'maybe' },
  { text: 'Could go either way. Flip a coin? 🪙', mood: 'maybe' },
  { text: 'Hmm… try asking again after a snack', mood: 'maybe' },
  { text: 'Not sure yet — the heart wants a second opinion', mood: 'maybe' },
  { text: 'Maybe, but only if you both agree', mood: 'maybe' },
  { text: 'The heart says: ask again tomorrow', mood: 'maybe' },
  { text: 'Possibly! The future is still deciding', mood: 'maybe' },
  // No — the heart has spoken (kindly).
  { text: 'Nope — nice try 😄', mood: 'no' },
  { text: 'The heart says no this time', mood: 'no' },
  { text: 'Not today, sorry!', mood: 'no' },
  { text: 'Hmm, the heart is shaking its head', mood: 'no' },
  { text: 'No — but something better is coming', mood: 'no' },
  { text: 'The answer is no. The heart has spoken', mood: 'no' },
  { text: 'Probably not… but never say never', mood: 'no' },
  { text: 'No, and the heart is giggling about it', mood: 'no' },
];

export const MOODS = ['yes', 'maybe', 'no'];

// Picks a random answer. Pass the index of the previous answer and it will
// not repeat it straight away (there is always another answer to pick).
// `random` is injectable so tests can be deterministic.
export function pickAnswer(random, previousIndex) {
  const r = random || Math.random;
  if (ANSWERS.length === 0) return null;
  if (ANSWERS.length === 1) return { answer: ANSWERS[0], index: 0 };
  let index = Math.floor(r() * ANSWERS.length);
  if (typeof previousIndex === 'number' && index === previousIndex) {
    index = (index + 1) % ANSWERS.length;
  }
  return { answer: ANSWERS[index], index };
}

// Keeps the recent-answers list to the newest `max` entries.
export function pushRecent(recent, entry, max) {
  const list = Array.isArray(recent) ? recent.slice() : [];
  list.unshift(entry);
  return list.slice(0, max || 3);
}

// ---- Browser wiring below: only runs where `document` exists. ----

if (typeof document !== 'undefined') {
  const questionEl = document.getElementById('questionInput');
  const heartBtn = document.getElementById('heartBtn');
  const answerEl = document.getElementById('answerText');
  const statusEl = document.getElementById('status');
  const askedEl = document.getElementById('askedCount');
  const recentEl = document.getElementById('recentList');
  const askAgainBtn = document.getElementById('askAgainBtn');

  let asked = 0;
  let recent = [];
  let previousIndex = -1;
  let thinking = false;

  try { asked = parseInt(localStorage.getItem('ask-the-heart-asked') || '0', 10) || 0; } catch (e) { asked = 0; }
  try { recent = JSON.parse(localStorage.getItem('ask-the-heart-recent') || '[]') || []; } catch (e) { recent = []; }
  if (!Array.isArray(recent)) recent = [];

  function renderRecent() {
    if (!recentEl) return;
    recentEl.innerHTML = '';
    if (recent.length === 0) {
      const li = document.createElement('li');
      li.className = 'recent-empty';
      li.textContent = 'Nothing asked yet — the heart is waiting.';
      recentEl.appendChild(li);
      return;
    }
    recent.forEach(function (entry) {
      const li = document.createElement('li');
      li.className = 'recent-item mood-' + entry.mood;
      const q = document.createElement('span');
      q.className = 'recent-q';
      q.textContent = entry.q ? '“' + entry.q + '”' : 'A secret question';
      const a = document.createElement('span');
      a.className = 'recent-a';
      a.textContent = entry.a;
      li.appendChild(q);
      li.appendChild(a);
      recentEl.appendChild(li);
    });
  }

  function saveState() {
    try {
      localStorage.setItem('ask-the-heart-asked', String(asked));
      localStorage.setItem('ask-the-heart-recent', JSON.stringify(recent));
    } catch (e) {}
  }

  function ask() {
    if (thinking) return;
    thinking = true;
    heartBtn.disabled = true;
    askAgainBtn.disabled = true;
    answerEl.textContent = '…';
    answerEl.className = 'answer thinking';
    statusEl.textContent = 'The heart is thinking…';
    heartBtn.classList.add('shaking');

    const question = (questionEl.value || '').trim().slice(0, 140);

    setTimeout(function () {
      heartBtn.classList.remove('shaking');
      const picked = pickAnswer(Math.random, previousIndex);
      previousIndex = picked.index;
      asked += 1;
      recent = pushRecent(recent, { q: question, a: picked.answer.text, mood: picked.answer.mood }, 3);
      saveState();

      askedEl.textContent = String(asked);
      answerEl.textContent = picked.answer.text;
      answerEl.className = 'answer revealed mood-' + picked.answer.mood;
      statusEl.textContent = question
        ? 'The heart has answered your question.'
        : 'The heart has answered. Ask another any time.';
      heartBtn.disabled = false;
      askAgainBtn.disabled = false;
      askAgainBtn.textContent = 'Ask another ↻';
      questionEl.value = '';
      questionEl.focus();
      renderRecent();
      thinking = false;
    }, 900);
  }

  askedEl.textContent = String(asked);
  renderRecent();

  heartBtn.addEventListener('click', ask);
  askAgainBtn.addEventListener('click', function () {
    questionEl.focus();
    ask();
  });
  questionEl.addEventListener('keydown', function (event) {
    if (event.key === 'Enter') {
      event.preventDefault();
      ask();
    }
  });
}
