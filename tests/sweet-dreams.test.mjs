import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_DREAMS,
  MAX_TEXT,
  FEELINGS,
  normalizePerson,
  normalizeFeeling,
  isValidDream,
  normalizeDream,
  sortDreamsNewest,
  formatDreamDate
} from '../assets/js/sweet-dreams.js';
import {
  normalizeDream as serverNormalizeDream
} from '../functions/api/sweet-dreams.js';

const DREAMS = [
  { id: 'd1', text: 'First dream', feeling: 'sweet', from: 'Luke', at: '2026-12-18T10:00:00.000Z' },
  { id: 'd2', text: 'Second dream', feeling: 'funny', from: 'Charlotte', at: '2026-12-19T10:00:00.000Z' },
  { id: 'd3', text: 'Third dream', feeling: 'weird', from: 'Luke', at: '2026-12-17T10:00:00.000Z' }
];

test('the limits are 100 dreams and 500 characters of dream', function () {
  assert.equal(MAX_DREAMS, 100);
  assert.equal(MAX_TEXT, 500);
});

test('the feelings are sweet, funny, weird and scary', function () {
  assert.deepEqual(FEELINGS, ['sweet', 'funny', 'weird', 'scary']);
  assert.equal(normalizeFeeling('sweet'), 'sweet');
  assert.equal(normalizeFeeling('scary'), 'scary');
  assert.equal(normalizeFeeling('happy'), null);
  assert.equal(normalizeFeeling(''), null);
  assert.equal(normalizeFeeling(null), null);
});

test('isValidDream needs some words, a feeling and a known person', function () {
  assert.equal(isValidDream('A dream', 'sweet', 'Luke'), true);
  assert.equal(isValidDream('A dream', 'scary', 'Charlotte'), true);
  assert.equal(isValidDream('', 'sweet', 'Luke'), false);
  assert.equal(isValidDream('   ', 'sweet', 'Luke'), false);
  assert.equal(isValidDream('A dream', 'happy', 'Luke'), false);
  assert.equal(isValidDream('A dream', '', 'Luke'), false);
  assert.equal(isValidDream('A dream', 'sweet', 'Unknown'), false);
  assert.equal(isValidDream('A dream', 'sweet', 'Alex'), false);
  assert.equal(isValidDream(null, 'sweet', 'Luke'), false);
  assert.equal(isValidDream('A dream', null, 'Luke'), false);
});

test('normalizeDream keeps a good dream and trims it', function () {
  const dream = normalizeDream({
    id: 'd9', text: '  Flying over the beach  ', feeling: 'sweet', from: 'Charlotte', at: '2026-12-19T00:00:00.000Z'
  });
  assert.deepEqual(dream, {
    id: 'd9', text: 'Flying over the beach', feeling: 'sweet', from: 'Charlotte', at: '2026-12-19T00:00:00.000Z'
  });
});

test('normalizeDream drops a dream with no words, no feeling or an unknown person', function () {
  assert.equal(normalizeDream({ id: 'a', text: '', feeling: 'sweet', from: 'Luke', at: '' }), null);
  assert.equal(normalizeDream({ id: 'a', text: 'T', feeling: 'happy', from: 'Luke', at: '' }), null);
  assert.equal(normalizeDream({ id: 'a', text: 'T', feeling: 'sweet', from: 'Alex', at: '' }), null);
  assert.equal(normalizeDream({ text: 'T', feeling: 'sweet', from: 'Luke', at: '' }), null);
  assert.equal(normalizeDream(null), null);
  assert.equal(normalizeDream('nope'), null);
});

test('normalizeDream truncates over-long text instead of cutting an emoji in half', function () {
  const long = '🌙'.repeat(600);
  const dream = normalizeDream({ id: 'a', text: long, feeling: 'weird', from: 'Luke', at: '' });
  assert.equal([...dream.text].length, MAX_TEXT);
  // No half emoji survived the cut.
  assert.ok(!dream.text.includes('\uFFFD'));
});

test('sortDreamsNewest puts the newest dream first', function () {
  assert.deepEqual(
    sortDreamsNewest(DREAMS).map(d => d.id),
    ['d2', 'd1', 'd3']
  );
  // The stored order does not matter — only the dates do.
  assert.deepEqual(
    sortDreamsNewest([DREAMS[2], DREAMS[0], DREAMS[1]]).map(d => d.id),
    ['d2', 'd1', 'd3']
  );
  // Dreams with no usable date keep their stored order at the end.
  const mixed = [
    { id: 'u1', text: 'Undated', feeling: 'sweet', from: 'Luke', at: '' },
    DREAMS[0],
    { id: 'u2', text: 'Also undated', feeling: 'funny', from: 'Charlotte', at: 'not a date' }
  ];
  assert.deepEqual(
    sortDreamsNewest(mixed).map(d => d.id),
    ['d1', 'u1', 'u2']
  );
  // Junk entries are dropped, not rendered.
  assert.deepEqual(sortDreamsNewest(null), []);
  assert.deepEqual(sortDreamsNewest([{ id: 'bad', text: '', feeling: 'sweet', from: 'Luke', at: '' }]), []);
});

test('formatDreamDate shows a short Perth date, or nothing when there is none', function () {
  // 2026-12-19 10:00 UTC is 18:00 the same day in Perth.
  assert.equal(formatDreamDate('2026-12-19T10:00:00.000Z'), '19 Dec 2026');
  // The Perth day turns over at 16:00 UTC: a minute either side
  // lands on a different date.
  assert.equal(formatDreamDate('2026-12-18T15:59:00.000Z'), '18 Dec 2026');
  assert.equal(formatDreamDate('2026-12-18T16:00:00.000Z'), '19 Dec 2026');
  assert.equal(formatDreamDate(''), '');
  assert.equal(formatDreamDate('not a date'), '');
  assert.equal(formatDreamDate(null), '');
});

test('normalizeDream keeps a non-string date empty and an unparseable one as-is', function () {
  // A missing date is undated, not "now".
  assert.equal(normalizeDream({ id: 'a', text: 'T', feeling: 'sweet', from: 'Luke' }).at, '');
  assert.equal(normalizeDream({ id: 'a', text: 'T', feeling: 'sweet', from: 'Luke', at: 123 }).at, '');
  // An unparseable string is kept, and the sort treats it as undated.
  const dream = normalizeDream({ id: 'a', text: 'T', feeling: 'sweet', from: 'Luke', at: 'not a date' });
  assert.equal(dream.at, 'not a date');
  assert.deepEqual(sortDreamsNewest([dream, DREAMS[0]]).map(d => d.id), ['d1', 'a']);
});

test('normalizeDream drops non-string fields instead of coercing them', function () {
  assert.equal(normalizeDream({ id: 'a', text: 123, feeling: 'sweet', from: 'Luke', at: '' }), null);
  assert.equal(normalizeDream({ id: 'a', text: 'T', feeling: ['sweet'], from: 'Luke', at: '' }), null);
});

test('sortDreamsNewest keeps the stored order when two dreams share a time', function () {
  const tied = [
    { id: 'first', text: 'A', feeling: 'sweet', from: 'Luke', at: '2026-12-19T10:00:00.000Z' },
    { id: 'second', text: 'B', feeling: 'funny', from: 'Charlotte', at: '2026-12-19T10:00:00.000Z' }
  ];
  assert.deepEqual(sortDreamsNewest(tied).map(d => d.id), ['first', 'second']);
  assert.deepEqual(sortDreamsNewest([tied[1], tied[0]]).map(d => d.id), ['second', 'first']);
});

test('normalizePerson only accepts the two partners', function () {
  assert.equal(normalizePerson('Luke'), 'Luke');
  assert.equal(normalizePerson('Charlotte'), 'Charlotte');
  assert.equal(normalizePerson('Alex'), 'Unknown');
  assert.equal(normalizePerson(''), 'Unknown');
  assert.equal(normalizePerson(null), 'Unknown');
});

test('client and server normalisation agree on the same dream', function () {
  // The two sides duplicate this logic, so pin that they agree —
  // a drift here once made undated songs look newest on every read.
  const inputs = [
    { id: 'a', text: 'T', feeling: 'sweet', from: 'Luke', at: '2026-12-19T10:00:00.000Z' },
    { id: 'b', text: '  Spaced  ', feeling: 'funny', from: 'Charlotte', at: '' },
    { id: 'c', text: 'T', feeling: 'weird', from: 'Luke' },
    { id: 'd', text: 'T', feeling: 'scary', from: 'Luke', at: 42 },
    { id: 'e', text: '', feeling: 'sweet', from: 'Luke', at: '' },
    { id: 'f', text: 'T', feeling: 'happy', from: 'Luke', at: '' },
    { id: 'g', text: 'T', feeling: 'sweet', from: 'Alex', at: '' },
    null,
    'nope'
  ];
  for (const input of inputs) {
    assert.deepEqual(normalizeDream(input), serverNormalizeDream(input), `drift on ${JSON.stringify(input)}`);
  }
  // The one deliberate difference: the server rejects an over-long
  // stored value instead of truncating it, so a hand-edited file is
  // never quietly shortened on the next save. The client only ever
  // reads what the server already accepted, so it truncates for
  // display instead.
  const overLong = { id: 'h', text: '🌙'.repeat(600), feeling: 'sweet', from: 'Luke', at: '' };
  assert.equal(serverNormalizeDream(overLong), null);
  assert.equal([...normalizeDream(overLong).text].length, MAX_TEXT);
});
