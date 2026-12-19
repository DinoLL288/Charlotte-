import test from 'node:test';
import assert from 'node:assert/strict';
import {
  PERFECT_TOKENS,
  STARTER_QUESTIONS,
  normalizePerson,
  isOptionIndex,
  questionsAbout,
  answeredQuestions,
  unansweredQuestions,
  scorePicks,
  bestScores,
  isValidQuestion
} from '../assets/js/know-me-quiz.js';

const QUESTIONS = STARTER_QUESTIONS;
const ANSWERS = {
  Luke: { 'q-luke-colour': 1, 'q-luke-holiday': 0, 'q-luke-food': 2 },
  Charlotte: { 'q-charlotte-movie': 3 }
};

test('the starter set is 8 questions, 4 about each person, each with 4 options', function () {
  assert.equal(QUESTIONS.length, 8);
  assert.equal(questionsAbout(QUESTIONS, 'Luke').length, 4);
  assert.equal(questionsAbout(QUESTIONS, 'Charlotte').length, 4);
  for (const q of QUESTIONS) {
    assert.equal(q.options.length, 4);
    assert.ok(q.options.every(o => typeof o === 'string' && o.trim() !== ''));
  }
  assert.equal(new Set(QUESTIONS.map(q => q.id)).size, 8);
});

test('a perfect score is worth 5 tokens', function () {
  assert.equal(PERFECT_TOKENS, 5);
});

test('isOptionIndex only accepts 0 to 3', function () {
  assert.equal(isOptionIndex(0), true);
  assert.equal(isOptionIndex(3), true);
  assert.equal(isOptionIndex(4), false);
  assert.equal(isOptionIndex(-1), false);
  assert.equal(isOptionIndex('1'), false);
  assert.equal(isOptionIndex(null), false);
});

test('answered and unanswered questions split on whether the about-person set an answer', function () {
  assert.deepEqual(
    answeredQuestions(QUESTIONS, ANSWERS, 'Luke').map(q => q.id),
    ['q-luke-colour', 'q-luke-holiday', 'q-luke-food']
  );
  assert.deepEqual(
    unansweredQuestions(QUESTIONS, ANSWERS, 'Luke').map(q => q.id),
    ['q-luke-song']
  );
  assert.deepEqual(
    answeredQuestions(QUESTIONS, ANSWERS, 'Charlotte').map(q => q.id),
    ['q-charlotte-movie']
  );
  // No answers at all: everything is unanswered, nothing is asked.
  assert.equal(answeredQuestions(QUESTIONS, { Luke: {}, Charlotte: {} }, 'Luke').length, 0);
  assert.equal(unansweredQuestions(QUESTIONS, { Luke: {}, Charlotte: {} }, 'Luke').length, 4);
});

test('scoring only counts questions the about-person answered', function () {
  const picks = {
    'q-luke-colour': 1,
    'q-luke-holiday': 2,
    'q-luke-food': 2,
    // Picking the unanswered song question must not count either way.
    'q-luke-song': 0
  };
  assert.deepEqual(scorePicks(QUESTIONS, ANSWERS, 'Luke', picks), { score: 2, total: 3 });
  assert.deepEqual(
    scorePicks(QUESTIONS, ANSWERS, 'Luke', { 'q-luke-colour': 1, 'q-luke-holiday': 0, 'q-luke-food': 2 }),
    { score: 3, total: 3 }
  );
  assert.deepEqual(scorePicks(QUESTIONS, ANSWERS, 'Luke', {}), { score: 0, total: 3 });
});

test('best scores keep only the best per (user, about) pair and allow retakes', function () {
  const attempts = [
    { user: 'Luke', about: 'Charlotte', score: 1, total: 4, at: '2026-12-19T00:00:00.000Z' },
    { user: 'Luke', about: 'Charlotte', score: 3, total: 4, at: '2026-12-19T01:00:00.000Z' },
    { user: 'Luke', about: 'Charlotte', score: 2, total: 4, at: '2026-12-19T02:00:00.000Z' },
    { user: 'Charlotte', about: 'Luke', score: 4, total: 4, at: '2026-12-19T03:00:00.000Z' }
  ];
  const best = bestScores(attempts);
  assert.deepEqual(best['Luke|Charlotte'], { user: 'Luke', about: 'Charlotte', score: 3, total: 4, at: '2026-12-19T01:00:00.000Z' });
  assert.deepEqual(best['Charlotte|Luke'], { user: 'Charlotte', about: 'Luke', score: 4, total: 4, at: '2026-12-19T03:00:00.000Z' });
  // A later worse retake never lowers the best.
  assert.equal(bestScores([...attempts, { user: 'Charlotte', about: 'Luke', score: 0, total: 4 }])['Charlotte|Luke'].score, 4);
  // Junk attempts are ignored, not kept.
  assert.deepEqual(bestScores([{ user: 'Luke', about: 'Luke', score: 4, total: 4 }]), {});
  assert.deepEqual(bestScores([{ user: 'Luke', about: 'Charlotte', score: 5, total: 4 }]), {});
  assert.deepEqual(bestScores(null), {});
});

test('a custom question is only valid with text, four options, about yourself', function () {
  const options = ['One', 'Two', 'Three', 'Four'];
  assert.equal(isValidQuestion('What is my favourite?', options, 'Luke', 'Luke'), true);
  assert.equal(isValidQuestion('What is my favourite?', options, 'Luke', 'Charlotte'), false);
  assert.equal(isValidQuestion('   ', options, 'Luke', 'Luke'), false);
  assert.equal(isValidQuestion('What?', ['One', 'Two', 'Three'], 'Luke', 'Luke'), false);
  assert.equal(isValidQuestion('What?', ['One', 'Two', '', 'Four'], 'Luke', 'Luke'), false);
  assert.equal(isValidQuestion('What?', options, 'Unknown', 'Unknown'), false);
});

test('normalizePerson only knows Luke and Charlotte', function () {
  assert.equal(normalizePerson('Luke'), 'Luke');
  assert.equal(normalizePerson('Charlotte'), 'Charlotte');
  assert.equal(normalizePerson('luke'), 'Unknown');
  assert.equal(normalizePerson(null), 'Unknown');
});
