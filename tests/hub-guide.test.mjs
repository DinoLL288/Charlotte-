import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { findPages, ideas } from '../assets/js/hub-guide.js';
import { shiftPin, prunePins } from '../assets/js/hub-pins.js';

const file = name => new URL('../' + name, import.meta.url);
const read = name => readFileSync(file(name), 'utf8');
const hub = read('index.html');

test('every time and mood combination has three distinct ideas with real destinations', () => {
  const names = new Set();
  const source = read('assets/js/hub-guide.js');
  for (const mood of ['cosy','laugh','make']) {
    assert.ok(hub.includes('value="' + mood + '"'));
    for (const minutes of [5,15,30]) {
      assert.ok(hub.includes('value="' + minutes + '"'));
      const choices = ideas[mood][minutes];
      assert.equal(choices.length,3);
      for (const [key,name,description] of choices) {
        assert.ok(existsSync(file(key + '.html')),key);
        assert.ok(hub.includes('href="' + key + '.html"') || source.includes("['" + key + "',"),key);
        assert.ok(description && name);
        names.add(name);
      }
    }
  }
  assert.equal(names.size,27);
});

test('search matches aliases, descriptions and punctuation, prioritising exact titles', () => {
  const pages = [
    {key:'advent',title:'Advent calendar',detail:'Christmas'},
    {key:'calendar',title:'Calendar',detail:'Dates, plans and countdowns'},
    {key:'whiteboard',title:'Shared board',detail:'Draw together'},
    {key:'apart',title:'Quiet days',detail:'A little signal'},
    {key:'gallery',title:'Photos & videos',detail:'Our albums'}
  ];
  for (const [query, expected] of [
    [' CALENDAR ','calendar'],['ChRiStMas','advent'],['maths','whiteboard'],
    ['draw board','whiteboard'],['photos videos','gallery'],['moon','apart']
  ]) assert.equal(findPages(pages, query)[0].key,expected);
  assert.deepEqual(findPages(pages,'xxxmissing'),[]);
  assert.deepEqual(findPages(pages,''),pages);
});

test('pin moves preserve the previous order for undo and stop at the ends', () => {
  const pins = Object.freeze(['love','gallery','calendar']);
  const moved = shiftPin(pins,'gallery',-1);
  assert.deepEqual(moved,['gallery','love','calendar']);
  assert.deepEqual(shiftPin(moved,'gallery',1),pins);
  for (const [key,amount] of [['love',-1],['calendar',1],['unknown',1],['love',2]]) {
    assert.deepEqual(shiftPin(pins,key,amount),pins);
  }
  assert.deepEqual(prunePins(['gallery','gone','gallery','love'],pins),['gallery','love']);
});

test('month navigation handles long months, February, leap years and year boundaries', () => {
  const body = read('calendar.html').match(/function adjacentMonth\(date, step\) \{[\s\S]+?\n    \}/)[0];
  const month = new Function('return (' + body + ')')();
  for (let y = 2024; y < 2032; y++) {
    for (let m=0; m<12; m++) {
      const last = new Date(y,m+1,0);
      for (const step of [-1,1]) {
        const result = month(last,step);
        assert.equal(result.getFullYear()*12 + result.getMonth(),y*12+m+step);
        assert.equal(result.getDate(),1);
      }
    }
  }
});

test('hub navigation scripts have identical precache and page URLs', () => {
  const sw = read('sw.js');
  for (const name of ['hub-guide','hub-pins','hub-shell','back-to-top']) {
    const url = hub.match(new RegExp('src="(assets/js/'+name+'[.]js[?]v=[0-9]+)"'))[1];
    assert.ok(sw.includes("'/" + url + "'"),url);
  }
});
