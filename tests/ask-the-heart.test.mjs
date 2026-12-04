import test from 'node:test';
import assert from 'node:assert/strict';
import { ANSWERS, MOODS, pickAnswer, pushRecent } from '../assets/js/ask-the-heart.js';

test('answer list has 24 answers, 8 of each mood, all unique', () => {
  assert.equal(ANSWERS.length, 24);
  const texts = ANSWERS.map((a) => a.text);
  assert.equal(new Set(texts).size, texts.length, 'answers should be unique');
  for (const mood of MOODS) {
    const count = ANSWERS.filter((a) => a.mood === mood).length;
    assert.equal(count, 8, `expected 8 ${mood} answers, got ${count}`);
  }
  for (const answer of ANSWERS) {
    assert.equal(typeof answer.text, 'string');
    assert.ok(answer.text.length > 0, 'answer text should not be empty');
    assert.ok(MOODS.includes(answer.mood), `unknown mood: ${answer.mood}`);
  }
});

test('pickAnswer always returns an answer from the list', () => {
  for (let i = 0; i < 50; i++) {
    const picked = pickAnswer();
    assert.ok(ANSWERS.includes(picked.answer));
    assert.equal(ANSWERS[picked.index], picked.answer);
  }
  // Deterministic with an injected random source.
  assert.equal(pickAnswer(() => 0).index, 0);
  assert.equal(pickAnswer(() => 0.999).index, ANSWERS.length - 1);
});

test('pickAnswer never repeats the previous answer straight away', () => {
  for (let previous = 0; previous < ANSWERS.length; previous++) {
    const picked = pickAnswer(() => previous / ANSWERS.length, previous);
    assert.notEqual(picked.index, previous);
  }
});

test('pushRecent keeps only the newest three entries, newest first', () => {
  let recent = [];
  recent = pushRecent(recent, { q: 'one', a: 'Yes', mood: 'yes' }, 3);
  recent = pushRecent(recent, { q: 'two', a: 'No', mood: 'no' }, 3);
  recent = pushRecent(recent, { q: 'three', a: 'Maybe', mood: 'maybe' }, 3);
  recent = pushRecent(recent, { q: 'four', a: 'Yes', mood: 'yes' }, 3);
  assert.equal(recent.length, 3);
  assert.equal(recent[0].q, 'four');
  assert.equal(recent[2].q, 'two');
});
