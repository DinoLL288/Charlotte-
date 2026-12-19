// Know me quiz — "How well do you know me?" Each person answers
// multiple-choice questions about the other person and is scored
// against the answers the other person set for themselves. A question
// the about-person has not answered yet is skipped, never guessed at.
// A perfect score earns 5 tokens, once per person per about-person,
// through the same playful-award call would-you-rather uses.
// Pure helpers are exported so tests can check them without a DOM.

export const PERFECT_TOKENS = 5;
export const AWARD_KEY = 'know-me-quiz-awarded-';

export const STARTER_QUESTIONS = [
  { id: 'q-luke-colour', text: "What is Luke's favourite colour?", options: ['Red', 'Blue', 'Green', 'Purple'], about: 'Luke' },
  { id: 'q-luke-holiday', text: "What is Luke's dream holiday?", options: ['Beach resort', 'Mountain cabin', 'City adventure', 'Road trip'], about: 'Luke' },
  { id: 'q-luke-food', text: "What is Luke's favourite food?", options: ['Pizza', 'Pasta', 'Sushi', 'Burgers'], about: 'Luke' },
  { id: 'q-luke-song', text: "What kind of song is Luke's go-to right now?", options: ['Something pop', 'Something K-pop', 'Something chill', 'Something old-school'], about: 'Luke' },
  { id: 'q-charlotte-movie', text: "What is Charlotte's favourite kind of movie?", options: ['A comedy', 'A romance', 'An action film', 'An animated film'], about: 'Charlotte' },
  { id: 'q-charlotte-pizza', text: "What is Charlotte's best pizza topping?", options: ['Pepperoni', 'Ham & pineapple', 'Mushroom', 'Extra cheese'], about: 'Charlotte' },
  { id: 'q-charlotte-pet', text: "What is Charlotte's dream pet?", options: ['Dog', 'Cat', 'Rabbit', 'Axolotl'], about: 'Charlotte' },
  { id: 'q-charlotte-season', text: "What is Charlotte's favourite season?", options: ['Summer', 'Autumn', 'Winter', 'Spring'], about: 'Charlotte' }
];

export function normalizePerson(value) {
  return value === 'Luke' || value === 'Charlotte' ? value : 'Unknown';
}

export function isOptionIndex(value) {
  return Number.isInteger(value) && value >= 0 && value <= 3;
}

// Questions about one person, in store order.
export function questionsAbout(questions, about) {
  const list = Array.isArray(questions) ? questions : [];
  return list.filter(q => q && q.about === about);
}

// Questions the about-person has answered — the only ones a quiz
// can ask. The rest are skipped, with a note saying so.
export function answeredQuestions(questions, answers, about) {
  const mine = answers && typeof answers === 'object' ? answers[about] || {} : {};
  return questionsAbout(questions, about).filter(q => isOptionIndex(mine[q.id]));
}

export function unansweredQuestions(questions, answers, about) {
  const mine = answers && typeof answers === 'object' ? answers[about] || {} : {};
  return questionsAbout(questions, about).filter(q => !isOptionIndex(mine[q.id]));
}

// Score a set of picks against the about-person's stored answers.
// Only answered questions count; unanswered ones are never scored.
export function scorePicks(questions, answers, about, picks) {
  const asked = answeredQuestions(questions, answers, about);
  const mine = answers && typeof answers === 'object' ? answers[about] || {} : {};
  let score = 0;
  for (const q of asked) {
    if (picks && picks[q.id] === mine[q.id]) score += 1;
  }
  return { score, total: asked.length };
}

// Best score per (user, about) pair, newest attempt winning a tie
// on the score — retakes count, but only the best is kept.
export function bestScores(attempts) {
  const best = {};
  const list = Array.isArray(attempts) ? attempts : [];
  for (const a of list) {
    if (!a || normalizePerson(a.user) === 'Unknown' || normalizePerson(a.about) === 'Unknown') continue;
    if (a.user === a.about) continue;
    if (!Number.isInteger(a.score) || !Number.isInteger(a.total) || a.total <= 0) continue;
    if (a.score < 0 || a.score > a.total) continue;
    const key = `${a.user}|${a.about}`;
    if (!best[key] || a.score > best[key].score) {
      best[key] = { user: a.user, about: a.about, score: a.score, total: a.total, at: a.at || null };
    }
  }
  return best;
}

// Is this question valid to add — text plus exactly four options,
// all non-empty, about the person adding it?
export function isValidQuestion(text, options, about, by) {
  if (normalizePerson(about) === 'Unknown' || normalizePerson(by) === 'Unknown') return false;
  if (about !== by) return false;
  if (typeof text !== 'string' || text.trim() === '') return false;
  if (!Array.isArray(options) || options.length !== 4) return false;
  return options.every(o => typeof o === 'string' && o.trim() !== '');
}

function escapeHtml(value) {
  return String(value == null ? '' : value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// --- Browser wiring: set my answers, add a question, take the quiz. ---
if (typeof document !== 'undefined' && typeof fetch !== 'undefined') {
  (function initKnowMeQuiz() {
    const user = localStorage.getItem('charlotte-user') || 'Unknown';
    const other = user === 'Luke' ? 'Charlotte' : user === 'Charlotte' ? 'Luke' : 'Unknown';

    const myAnswersEl = document.getElementById('quizMyAnswers');
    const myStatusEl = document.getElementById('quizMyStatus');
    const addForm = document.getElementById('quizAddForm');
    const addStatusEl = document.getElementById('quizAddStatus');
    const takeButtonsEl = document.getElementById('quizTakeButtons');
    const takeSectionEl = document.getElementById('quizTake');
    const takeTitleEl = document.getElementById('quizTakeTitle');
    const takeNoteEl = document.getElementById('quizTakeNote');
    const takeFormEl = document.getElementById('quizTakeForm');
    const takeQuestionsEl = document.getElementById('quizTakeQuestions');
    const takeStatusEl = document.getElementById('quizTakeStatus');
    const takeSubmitEl = document.getElementById('quizTakeSubmit');
    const resultEl = document.getElementById('quizResult');
    const scoresEl = document.getElementById('quizScores');
    const tokenEl = document.getElementById('quizTokens');
    if (!myAnswersEl || !takeButtonsEl) return;

    let store = { questions: [], answers: { Luke: {}, Charlotte: {} }, attempts: [] };
    let quizAbout = null;
    let tokenBalance = 0;

    function loadTokens() {
      if (user === 'Unknown') return;
      const LK = (typeof window !== 'undefined' && window.CharlotteLastKnown) || null;
      if (LK) {
        LK.loadJson('/api/question-room?view=playful-state', 'playful-tokens', {
          onData: function (state) {
            tokenBalance = (state.tokens && state.tokens[user]) || 0;
            if (tokenEl) tokenEl.textContent = tokenBalance;
          },
          onOffline: function () {}
        });
        return;
      }
      fetch('/api/question-room?view=playful-state', { cache: 'no-store' })
        .then(function (r) { return r.json(); })
        .then(function (s) {
          tokenBalance = (s.tokens && s.tokens[user]) || 0;
          if (tokenEl) tokenEl.textContent = tokenBalance;
        })
        .catch(function () {});
    }

    // A perfect score earns 5 tokens, once per person per
    // about-person — the same playful-award call and once-only flag
    // would-you-rather uses. If the call fails the flag stays unset,
    // so it retries the next time a perfect score lands.
    function awardPerfectTokens(about) {
      if (user === 'Unknown') return;
      const flag = AWARD_KEY + user + '-' + about;
      try {
        if (localStorage.getItem(flag)) return;
      } catch (e) { return; }
      fetch('/api/question-room', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ action: 'playful-award', user: user, amount: PERFECT_TOKENS })
      })
        .then(function (r) { return r.json(); })
        .then(function (j) {
          if (j && j.state) {
            tokenBalance = j.state.tokens[user] || 0;
            if (tokenEl) tokenEl.textContent = tokenBalance;
            try { localStorage.setItem(flag, '1'); } catch (e) {}
          }
        })
        .catch(function () { /* Flag stays unset, so it retries next time. */ });
    }

    function renderMyAnswers() {
      if (user === 'Unknown') {
        myAnswersEl.innerHTML = '<p class="muted">Sign in first, then set your answers here.</p>';
        return;
      }
      const mine = questionsAbout(store.questions, user);
      const mySet = (store.answers && store.answers[user]) || {};
      if (!mine.length) {
        myAnswersEl.innerHTML = '<p class="muted">No questions about you yet — add one below.</p>';
        return;
      }
      myAnswersEl.innerHTML = mine.map(function (q) {
        const picked = mySet[q.id];
        const buttons = q.options.map(function (opt, i) {
          const selected = picked === i ? ' aria-pressed="true" class="option selected"' : ' class="option"';
          return `<button type="button"${selected} data-qid="${escapeHtml(q.id)}" data-index="${i}">${escapeHtml(opt)}</button>`;
        }).join('');
        const state = isOptionIndex(picked)
          ? `<p class="muted">Your answer: ${escapeHtml(q.options[picked])}</p>`
          : '<p class="muted">Not answered yet — tap your answer below.</p>';
        return `<article class="quiz-question"><h3>${escapeHtml(q.text)}</h3><div class="options">${buttons}</div>${state}</article>`;
      }).join('');
      myAnswersEl.querySelectorAll('button.option').forEach(function (btn) {
        btn.addEventListener('click', async function () {
          const qid = btn.getAttribute('data-qid');
          const index = Number(btn.getAttribute('data-index'));
          btn.disabled = true;
          if (myStatusEl) myStatusEl.textContent = 'Saving your answer…';
          try {
            await post({ action: 'answer', about: user, by: user, id: qid, optionIndex: index });
            if (myStatusEl) myStatusEl.textContent = 'Saved — that is the answer the quiz scores against.';
          } catch (e) {
            if (myStatusEl) myStatusEl.textContent = e.message || 'Could not save it';
          } finally {
            btn.disabled = false;
          }
        });
      });
    }

    function renderScores() {
      const best = bestScores(store.attempts);
      const pairs = [
        { user: 'Luke', about: 'Charlotte' },
        { user: 'Charlotte', about: 'Luke' }
      ];
      if (!scoresEl) return;
      scoresEl.innerHTML = pairs.map(function (pair) {
        const entry = best[`${pair.user}|${pair.about}`];
        const text = entry
          ? `${entry.score}/${entry.total}`
          : 'No quiz taken yet';
        const who = pair.user === user ? `${pair.user} (you)` : pair.user;
        return `<div class="score-card"><p class="score-who">${escapeHtml(who)} on ${escapeHtml(pair.about)}</p><p class="score-value">${escapeHtml(text)}</p></div>`;
      }).join('');
    }

    function renderTakeButtons() {
      if (user === 'Unknown' || other === 'Unknown') {
        takeButtonsEl.innerHTML = '<p class="muted">Sign in first, then pick who the quiz is about.</p>';
        return;
      }
      takeButtonsEl.innerHTML =
        `<button class="button" type="button" data-about="Charlotte">Answer about Charlotte</button>` +
        `<button class="button" type="button" data-about="Luke">Answer about Luke</button>`;
      takeButtonsEl.querySelectorAll('button[data-about]').forEach(function (btn) {
        btn.addEventListener('click', function () { startQuiz(btn.getAttribute('data-about')); });
      });
    }

    function startQuiz(about) {
      quizAbout = about;
      if (resultEl) resultEl.innerHTML = '';
      const asked = answeredQuestions(store.questions, store.answers, about);
      const skipped = unansweredQuestions(store.questions, store.answers, about);
      if (takeTitleEl) takeTitleEl.textContent = `How well do you know ${about}?`;
      if (takeNoteEl) {
        takeNoteEl.textContent = skipped.length
          ? `${about} hasn't answered ${skipped.length} question${skipped.length === 1 ? '' : 's'} yet — ${skipped.length === 1 ? 'it is' : 'they are'} skipped for now: ${skipped.map(q => q.text).join('; ')}`
          : '';
      }
      if (!asked.length) {
        if (takeQuestionsEl) takeQuestionsEl.innerHTML = `<p class="muted">${escapeHtml(about)} hasn't answered any questions yet — ask them to set their answers first.</p>`;
        if (takeSubmitEl) takeSubmitEl.hidden = true;
      } else {
        if (takeQuestionsEl) {
          takeQuestionsEl.innerHTML = asked.map(function (q, qi) {
            const buttons = q.options.map(function (opt, i) {
              return `<label class="option"><input type="radio" name="q-${escapeHtml(q.id)}" value="${i}" required> ${escapeHtml(opt)}</label>`;
            }).join('');
            return `<fieldset class="quiz-question"><legend>${qi + 1}. ${escapeHtml(q.text)}</legend><div class="options">${buttons}</div></fieldset>`;
          }).join('');
        }
        if (takeSubmitEl) takeSubmitEl.hidden = false;
      }
      if (takeSectionEl) takeSectionEl.hidden = false;
      if (takeStatusEl) takeStatusEl.textContent = '';
      if (takeSectionEl) takeSectionEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

    function render() {
      renderMyAnswers();
      renderScores();
      renderTakeButtons();
    }

    async function load() {
      try {
        const res = await fetch('/api/know-me-quiz', { cache: 'no-store' });
        const json = await res.json();
        if (!res.ok) throw new Error(json.error || 'Could not load the quiz');
        store = {
          questions: Array.isArray(json.questions) ? json.questions : [],
          answers: json.answers || { Luke: {}, Charlotte: {} },
          attempts: Array.isArray(json.attempts) ? json.attempts : []
        };
      } catch (e) {
        myAnswersEl.innerHTML = `<p class="muted">The quiz could not load — ${escapeHtml(e.message || 'it may need the live site, not this preview.')}</p>`;
        return;
      }
      render();
    }

    async function post(payload) {
      const res = await fetch('/api/know-me-quiz', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify(payload)
      });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json.error || 'Could not save');
      if (Array.isArray(json.questions)) store.questions = json.questions;
      if (json.answers) store.answers = json.answers;
      if (Array.isArray(json.attempts)) store.attempts = json.attempts;
      render();
      return json;
    }

    if (addForm) {
      addForm.addEventListener('submit', async function (event) {
        event.preventDefault();
        const text = document.getElementById('quizAddText').value.trim();
        const options = [1, 2, 3, 4].map(function (n) {
          return document.getElementById('quizAddOption' + n).value.trim();
        });
        const answerIndex = Number(document.getElementById('quizAddAnswer').value);
        if (!isValidQuestion(text, options, user, user)) {
          if (addStatusEl) addStatusEl.textContent = 'Write a question with four options first.';
          return;
        }
        if (!isOptionIndex(answerIndex)) {
          if (addStatusEl) addStatusEl.textContent = 'Pick which option is your answer.';
          return;
        }
        const submit = addForm.querySelector('button[type="submit"]');
        if (submit) submit.disabled = true;
        if (addStatusEl) addStatusEl.textContent = 'Adding your question…';
        try {
          await post({ action: 'add-question', about: user, by: user, text, options, optionIndex: answerIndex });
          addForm.reset();
          if (addStatusEl) addStatusEl.textContent = 'Question added — and your answer is set.';
        } catch (e) {
          if (addStatusEl) addStatusEl.textContent = e.message || 'Could not add it';
        } finally {
          if (submit) submit.disabled = false;
        }
      });
    }

    if (takeFormEl) {
      takeFormEl.addEventListener('submit', async function (event) {
        event.preventDefault();
        if (!quizAbout) return;
        const asked = answeredQuestions(store.questions, store.answers, quizAbout);
        const picks = {};
        let missing = 0;
        for (const q of asked) {
          const picked = takeFormEl.querySelector(`input[name="q-${q.id}"]:checked`);
          if (!picked) { missing += 1; continue; }
          picks[q.id] = Number(picked.value);
        }
        if (missing) {
          if (takeStatusEl) takeStatusEl.textContent = `Answer all ${asked.length} questions first — ${missing} left.`;
          return;
        }
        if (takeSubmitEl) takeSubmitEl.disabled = true;
        if (takeStatusEl) takeStatusEl.textContent = 'Checking your answers…';
        try {
          const json = await post({ action: 'attempt', user, about: quizAbout, picks });
          const score = json.score;
          const total = json.total;
          const perfect = score === total && total > 0;
          if (perfect) awardPerfectTokens(quizAbout);
          if (resultEl) {
            resultEl.innerHTML = `<p class="score-value">${escapeHtml(score)}/${escapeHtml(total)}</p>` +
              `<p>${perfect ? `Perfect score — you know ${escapeHtml(quizAbout)} so well! +${PERFECT_TOKENS} tokens 🪙` : `You got ${escapeHtml(score)} out of ${escapeHtml(total)} about ${escapeHtml(quizAbout)}.`}</p>` +
              `<button class="button secondary" type="button" id="quizRetake">Take it again</button>`;
            const retake = document.getElementById('quizRetake');
            if (retake) retake.addEventListener('click', function () { startQuiz(quizAbout); });
          }
          if (takeStatusEl) takeStatusEl.textContent = '';
        } catch (e) {
          if (takeStatusEl) takeStatusEl.textContent = e.message || 'Could not save your score';
        } finally {
          if (takeSubmitEl) takeSubmitEl.disabled = false;
        }
      });
    }

    loadTokens();
    load();
  })();
}
