import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const html = fs.readFileSync(path.join(root, 'index.html'), 'utf8');

test('the plant has its own side section on the hub, not a row in Us', () => {
  assert.ok(html.includes('<aside class="plant-side"'), 'hub has no plant side section');
  assert.ok(html.includes('id="plantEmoji"'), 'plant panel has no emoji element');
  assert.ok(html.includes('id="plantStage"'), 'plant panel has no stage element');
  assert.ok(html.includes('id="waterBtn"'), 'plant panel has no water button');
  assert.ok(html.includes('id="plantProgressLabel"'), 'plant panel has no progress label');
  assert.ok(html.includes('id="wateredLine"'), 'plant panel has no watered line');
  assert.ok(html.includes('See our plant'), 'plant panel has no link to the plant page');
  assert.equal(
    (html.match(/class="calm-row" href="plant\.html"/g) || []).length,
    0,
    'the plant is still a row in the sections list'
  );
});

test('the hub loads the plant script so the side panel shows live state', () => {
  assert.ok(html.includes('assets/js/plant.js?v=1'), 'hub does not load plant.js');
});

test('the plant panel sits beside the sections on wide screens', () => {
  assert.ok(html.includes('.calm-layout'), 'hub has no calm-layout grid');
  assert.ok(
    html.includes('grid-template-columns: minmax(0, 1fr) 300px'),
    'side panel has no wide-screen column'
  );
  assert.ok(
    html.includes('.hub-side { grid-column: 2;'),
    'side column is not placed beside the sections'
  );
  assert.ok(
    html.indexOf('<aside class="plant-side"') > html.indexOf('<div class="hub-side">'),
    'plant panel is not inside the side column'
  );
});

test('the doors home still links to the plant', () => {
  const doors = html.slice(html.indexOf('id="main-doors"'));
  assert.ok(doors.includes('href="plant.html"'), 'doors home has no plant link');
});
