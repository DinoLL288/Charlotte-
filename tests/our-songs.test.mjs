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
  // Just after midnight UTC is still the same Perth day in the
  // morning — the date shown is the Perth date, not the UTC one.
  assert.equal(formatSongDate('2026-12-18T17:00:00.000Z'), '19 Dec 2026');
  assert.equal(formatSongDate(''), '');
  assert.equal(formatSongDate('not a date'), '');
  assert.equal(formatSongDate(null), '');
});

test('normalizePerson only accepts the two partners', function () {
  assert.equal(normalizePerson('Luke'), 'Luke');
  assert.equal(normalizePerson('Charlotte'), 'Charlotte');
  assert.equal(normalizePerson('Alex'), 'Unknown');
  assert.equal(normalizePerson(''), 'Unknown');
  assert.equal(normalizePerson(null), 'Unknown');
});
