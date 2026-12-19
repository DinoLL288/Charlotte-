import test from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_SONGS,
  MAX_TITLE,
  MAX_ARTIST,
  MAX_NOTE,
  normalizePerson,
  isValidSong,
  normalizeSong,
  sortSongsNewest,
  formatSongDate
} from '../assets/js/our-songs.js';
import {
  normalizeSong as serverNormalizeSong
} from '../functions/api/our-songs.js';

const SONGS = [
  { id: 's1', title: 'First Song', artist: 'Singer One', note: 'Our first dance', from: 'Luke', at: '2026-12-18T10:00:00.000Z' },
  { id: 's2', title: 'Second Song', artist: 'Singer Two', note: '', from: 'Charlotte', at: '2026-12-19T10:00:00.000Z' },
  { id: 's3', title: 'Third Song', artist: 'Singer Three', note: 'For the drive', from: 'Luke', at: '2026-12-17T10:00:00.000Z' }
];

test('the limits are 100 songs, 120 title/artist, 200 note', function () {
  assert.equal(MAX_SONGS, 100);
  assert.equal(MAX_TITLE, 120);
  assert.equal(MAX_ARTIST, 120);
  assert.equal(MAX_NOTE, 200);
});

test('isValidSong needs a title, an artist and a known person', function () {
  assert.equal(isValidSong('Song', 'Singer', 'Luke'), true);
  assert.equal(isValidSong('Song', 'Singer', 'Charlotte'), true);
  assert.equal(isValidSong('', 'Singer', 'Luke'), false);
  assert.equal(isValidSong('   ', 'Singer', 'Luke'), false);
  assert.equal(isValidSong('Song', '', 'Luke'), false);
  assert.equal(isValidSong('Song', '   ', 'Luke'), false);
  assert.equal(isValidSong('Song', 'Singer', 'Unknown'), false);
  assert.equal(isValidSong('Song', 'Singer', 'Alex'), false);
  assert.equal(isValidSong(null, 'Singer', 'Luke'), false);
  assert.equal(isValidSong('Song', null, 'Luke'), false);
});

test('normalizeSong keeps a good song and trims it', function () {
  const song = normalizeSong({
    id: 's9', title: '  My Song  ', artist: 'The Band', note: '  For us  ', from: 'Charlotte', at: '2026-12-19T00:00:00.000Z'
  });
  assert.deepEqual(song, {
    id: 's9', title: 'My Song', artist: 'The Band', note: 'For us', from: 'Charlotte', at: '2026-12-19T00:00:00.000Z'
  });
});

test('normalizeSong drops a song with no title, no artist or an unknown person', function () {
  assert.equal(normalizeSong({ id: 'a', title: '', artist: 'X', from: 'Luke', at: '' }), null);
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: '', from: 'Luke', at: '' }), null);
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: 'X', from: 'Alex', at: '' }), null);
  assert.equal(normalizeSong({ title: 'T', artist: 'X', from: 'Luke', at: '' }), null);
  assert.equal(normalizeSong(null), null);
  assert.equal(normalizeSong('nope'), null);
});

test('normalizeSong truncates over-long fields instead of cutting an emoji in half', function () {
  const long = '🎵'.repeat(150);
  const longer = '🎵'.repeat(250);
  const song = normalizeSong({ id: 'a', title: long, artist: 'X', note: longer, from: 'Luke', at: '' });
  assert.equal([...song.title].length, MAX_TITLE);
  assert.equal([...song.note].length, MAX_NOTE);
  // No half emoji survived the cut.
  assert.ok(!song.title.includes('\uFFFD'));
  assert.ok(!song.note.includes('\uFFFD'));
});

test('sortSongsNewest puts the newest dedication first', function () {
  assert.deepEqual(
    sortSongsNewest(SONGS).map(s => s.id),
    ['s2', 's1', 's3']
  );
  // The stored order does not matter — only the dates do.
  assert.deepEqual(
    sortSongsNewest([SONGS[2], SONGS[0], SONGS[1]]).map(s => s.id),
    ['s2', 's1', 's3']
  );
  // Songs with no usable date keep their stored order at the end.
  const mixed = [
    { id: 'u1', title: 'Undated', artist: 'X', note: '', from: 'Luke', at: '' },
    SONGS[0],
    { id: 'u2', title: 'Also undated', artist: 'Y', note: '', from: 'Charlotte', at: 'not a date' }
  ];
  assert.deepEqual(
    sortSongsNewest(mixed).map(s => s.id),
    ['s1', 'u1', 'u2']
  );
  // Junk entries are dropped, not rendered.
  assert.deepEqual(sortSongsNewest(null), []);
  assert.deepEqual(sortSongsNewest([{ id: 'bad', title: '', artist: 'X', from: 'Luke', at: '' }]), []);
});

test('formatSongDate shows a short Perth date, or nothing when there is none', function () {
  // 2026-12-19 10:00 UTC is 18:00 the same day in Perth.
  assert.equal(formatSongDate('2026-12-19T10:00:00.000Z'), '19 Dec 2026');
  // The Perth day turns over at 16:00 UTC: a minute either side
  // lands on a different date.
  assert.equal(formatSongDate('2026-12-18T15:59:00.000Z'), '18 Dec 2026');
  assert.equal(formatSongDate('2026-12-18T16:00:00.000Z'), '19 Dec 2026');
  assert.equal(formatSongDate(''), '');
  assert.equal(formatSongDate('not a date'), '');
  assert.equal(formatSongDate(null), '');
});

test('normalizeSong keeps a non-string date empty and an unparseable one as-is', function () {
  // A missing date is undated, not "now".
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: 'X', from: 'Luke' }).at, '');
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: 'X', from: 'Luke', at: 123 }).at, '');
  // An unparseable string is kept, and the sort treats it as undated.
  const song = normalizeSong({ id: 'a', title: 'T', artist: 'X', from: 'Luke', at: 'not a date' });
  assert.equal(song.at, 'not a date');
  assert.deepEqual(sortSongsNewest([song, SONGS[0]]).map(s => s.id), ['s1', 'a']);
});

test('normalizeSong drops non-string fields instead of coercing them', function () {
  assert.equal(normalizeSong({ id: 'a', title: 123, artist: 'X', from: 'Luke', at: '' }), null);
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: ['X'], from: 'Luke', at: '' }), null);
  // A non-string note becomes an empty note, not "[object Object]".
  assert.equal(normalizeSong({ id: 'a', title: 'T', artist: 'X', note: 42, from: 'Luke', at: '' }).note, '');
});

test('sortSongsNewest keeps the stored order when two songs share a time', function () {
  const tied = [
    { id: 'first', title: 'A', artist: 'X', note: '', from: 'Luke', at: '2026-12-19T10:00:00.000Z' },
    { id: 'second', title: 'B', artist: 'Y', note: '', from: 'Charlotte', at: '2026-12-19T10:00:00.000Z' }
  ];
  assert.deepEqual(sortSongsNewest(tied).map(s => s.id), ['first', 'second']);
  assert.deepEqual(sortSongsNewest([tied[1], tied[0]]).map(s => s.id), ['second', 'first']);
});
test('normalizePerson only accepts the two partners', function () {
  assert.equal(normalizePerson('Luke'), 'Luke');
  assert.equal(normalizePerson('Charlotte'), 'Charlotte');
  assert.equal(normalizePerson('Alex'), 'Unknown');
  assert.equal(normalizePerson(''), 'Unknown');
  assert.equal(normalizePerson(null), 'Unknown');
});

test('client and server normalisation agree on the same song', function () {
  // The two sides duplicate this logic, so pin that they agree —
  // a drift here once made undated songs look newest on every read.
  const inputs = [
    { id: 'a', title: 'T', artist: 'X', note: 'N', from: 'Luke', at: '2026-12-19T10:00:00.000Z' },
    { id: 'b', title: '  Spaced  ', artist: '  Band  ', note: '', from: 'Charlotte', at: '' },
    { id: 'c', title: 'T', artist: 'X', from: 'Luke' },
    { id: 'd', title: 'T', artist: 'X', from: 'Luke', at: 42 },
    { id: 'e', title: '', artist: 'X', from: 'Luke', at: '' },
    { id: 'f', title: 'T', artist: 'X', from: 'Alex', at: '' },
    { id: 'g', title: 'T', artist: 'X', note: 7, from: 'Luke', at: '' },
    null,
    'nope'
  ];
  for (const input of inputs) {
    assert.deepEqual(normalizeSong(input), serverNormalizeSong(input), `drift on ${JSON.stringify(input)}`);
  }
  // The one deliberate difference: the server rejects an over-long
  // stored value instead of truncating it, so a hand-edited file is
  // never quietly shortened on the next save. The client only ever
  // reads what the server already accepted, so it truncates for
  // display instead.
  const overLong = { id: 'h', title: '🎵'.repeat(150), artist: 'X', from: 'Luke', at: '' };
  assert.equal(serverNormalizeSong(overLong), null);
  assert.equal([...normalizeSong(overLong).title].length, MAX_TITLE);
});
