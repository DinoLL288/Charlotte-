import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const read = (rel) => fs.readFileSync(path.join(root, rel), 'utf8');

const pages = [
  'calendar.html',
  'timeline.html',
  'milestones.html',
  'advent.html',
  'apart.html',
  'our-life.html',
];

// ---------- Slice 6 wiring: the six reworked pages ----------

test('every slice page loads the shared bundle once and no other shared sheet', () => {
  for (const page of pages) {
    const html = read(page);
    assert.equal(
      (html.match(/site-bundle\.css\?v=5/g) || []).length, 1,
      `${page} should load site-bundle.css?v=5 exactly once`,
    );
    assert.ok(!html.includes('assets/css/theme.css'), `${page} should not load theme.css`);
    assert.ok(!html.includes('assets/css/site-polish.css'), `${page} should not load site-polish.css directly`);
    assert.ok(!html.includes('assets/css/motion.css'), `${page} should not load motion.css directly`);
  }
});

test('calendar page loads its slice scripts and keeps its ids', () => {
  const html = read('calendar.html');
  assert.ok(html.includes('<script src="assets/js/special-dates.js">'), 'calendar should load special-dates.js');
  assert.ok(html.includes('assets/js/roster-scan-ui.js?v=1'), 'calendar should load roster-scan-ui.js?v=1');
  assert.ok(html.includes('assets/js/next-up.js?v=6'), 'calendar should load next-up.js?v=6');
  assert.ok(html.includes('assets/js/journey.js?v=2'), 'calendar should load journey.js?v=2');
  for (const id of ['monthLabel', 'weekdayRow', 'daysGrid', 'eventModal', 'eventTitle',
    'eventDate', 'eventStart', 'eventEnd', 'eventFor', 'eventRepeat', 'eventTime',
    'saveEvent', 'deleteEvent', 'cancelEvent', 'feedLink', 'feedStatus', 'callHistory',
    'rosterFile', 'rosterStatus', 'rosterPreview', 'saveRosterShifts', 'nowLabel']) {
    assert.ok(html.includes(`id="${id}"`), `calendar is missing #${id}`);
  }
  // Inline styles are classes now, except the delete button, whose display
  // the script toggles.
  assert.ok(html.includes('class="top-bar top-bar-right"'), 'calendar TikTok link bar should use .top-bar-right');
  assert.ok(html.includes('class="modal-title"'), 'calendar modal title should use .modal-title');
  assert.ok(html.includes('class="feed-status"'), 'calendar feed status should use .feed-status');
  assert.ok(html.includes('tool-actions-spaced'), 'calendar tool actions should use .tool-actions-spaced');
  assert.ok(html.includes('class="calendar-tools tools-below"'), 'calendar roster section should use .tools-below');
  assert.ok(html.includes('id="deleteEvent" type="button" style="display:none;"'),
    'delete button must still start hidden via its inline style (the script toggles it)');
});

test('timeline page keeps one style block and its ids', () => {
  const html = read('timeline.html');
  assert.equal((html.match(/<style>/g) || []).length, 1,
    'timeline should have a single merged <style> block');
  assert.ok(html.includes('assets/js/google-photos.js?v=1'), 'timeline should load google-photos.js?v=1');
  for (const id of ['momentForm', 'momentTitle', 'momentDate', 'momentBody', 'photoPick',
    'choosePhoto', 'clearPhoto', 'connectGooglePhotos', 'photoPickerModal', 'photoPickerGrid',
    'photoPickerStatus', 'timeline', 'momentCount', 'status', 'addMoment']) {
    assert.ok(html.includes(`id="${id}"`), `timeline is missing #${id}`);
  }
  // The merged scroll-performance rules keep their original order: the
  // 0 200px intrinsic size comes first, the 0 120px override second.
  const first = html.indexOf('contain-intrinsic-size: 0 200px');
  const second = html.indexOf('contain-intrinsic-size: 0 120px');
  assert.ok(first !== -1 && second !== -1 && first < second,
    'timeline content-visibility override order changed');
});

test('milestones page loads milestones.js and keeps its ids', () => {
  const html = read('milestones.html');
  assert.ok(html.includes('<script src="assets/js/milestones.js?v=1">'), 'milestones should load milestones.js?v=1');
  assert.ok(html.includes('assets/js/journey.js?v=2'), 'milestones should load journey.js?v=2');
  for (const id of ['daysTogether', 'nextMilestone', 'nextMilestoneText', 'nextMilestoneBar',
    'nextMilestoneFill', 'statsGrid']) {
    assert.ok(html.includes(`id="${id}"`), `milestones is missing #${id}`);
  }
  assert.ok(html.includes('id="nextMilestoneBar" style="display:none"'),
    'next milestone bar should still start hidden');
});

test('advent page loads its slice script and tags its shared scripts', () => {
  const html = read('advent.html');
  assert.ok(html.includes('<script type="module" src="assets/js/advent.js?v=1">'),
    'advent should load advent.js?v=1 as a module');
  assert.ok(html.includes('<script src="assets/js/avatar.js?v=6">'),
    'advent should load the tagged avatar.js?v=6 like every other page');
  assert.ok(html.includes('<script src="assets/js/dialog.js?v=2">'),
    'advent should load the tagged dialog.js?v=2 like every other page');
  for (const id of ['adventGrid', 'adventOpened', 'adventTokens', 'adventDate', 'adventStatus']) {
    assert.ok(html.includes(`id="${id}"`), `advent is missing #${id}`);
  }
});

test('apart page keeps its quiet-days ids and calm theme', () => {
  const html = read('apart.html');
  for (const id of ['apartForm', 'fromDate', 'untilDate', 'apartNote', 'saveApart', 'formStatus',
    'entries', 'entryCount', 'statusCard', 'statusEyebrow', 'statusTitle', 'statusText',
    'quietDayCount']) {
    assert.ok(html.includes(`id="${id}"`), `apart is missing #${id}`);
  }
  assert.ok(html.includes('body.quiet-active'), 'apart should keep its quiet-active theme');
  assert.ok(html.includes("fetch('/api/apart'"), 'apart should still talk to /api/apart');
  assert.ok(html.includes("fetch('/api/profile?user='"), 'apart should still load author avatars');
});

test('our-life page keeps one style block and its four lists', () => {
  const html = read('our-life.html');
  assert.equal((html.match(/<style>/g) || []).length, 1,
    'our-life should have a single merged <style> block');
  for (const id of ['list-recipes', 'list-shelf', 'list-awards', 'list-projects', 'pageStatus']) {
    assert.ok(html.includes(`id="${id}"`), `our-life is missing #${id}`);
  }
  // The card sticker rule still hides the default star before the override
  // adds it back — same cascade order as the three original blocks.
  const hidden = html.indexOf('.card:before { display: none; }');
  const star = html.indexOf('.card:before { content: "✧"');
  assert.ok(hidden !== -1 && star !== -1 && hidden < star,
    'our-life card :before override order changed');
  assert.ok(html.includes("fetch('/api/heart'"), 'our-life should still talk to /api/heart');
});
