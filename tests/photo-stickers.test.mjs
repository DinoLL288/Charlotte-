import test from 'node:test';
import assert from 'node:assert/strict';
import {
  BACKGROUND_REMOVAL_URL,
  STICKER_DATA_URL_LIMIT,
  STICKER_SIZE_STEPS,
  askStickerStyle,
  dataUrlFits,
  downscaleSize,
  shouldFallbackToWholePhoto,
  sizeStepForAttempt,
  stickerNameFor,
} from '../assets/js/photo-stickers.js';

test('downscaleSize keeps the aspect ratio and never upscales', () => {
  assert.deepEqual(downscaleSize(4000, 3000, 512), { width: 512, height: 384 });
  assert.deepEqual(downscaleSize(3000, 4000, 512), { width: 384, height: 512 });
  assert.deepEqual(downscaleSize(512, 512, 512), { width: 512, height: 512 });
  assert.deepEqual(downscaleSize(200, 100, 512), { width: 200, height: 100 });
  assert.deepEqual(downscaleSize(100, 200, 512), { width: 100, height: 200 });
});

test('downscaleSize rounds to whole pixels and never returns zero', () => {
  const size = downscaleSize(3, 1000, 192);
  assert.equal(size.height, 192);
  assert.ok(size.width >= 1);
  assert.deepEqual(downscaleSize(0, 0, 512), { width: 1, height: 1 });
});

test('dataUrlFits enforces the sticker-import server limit', () => {
  assert.equal(dataUrlFits('data:image/webp;base64,AAAA'), true);
  assert.equal(dataUrlFits('x'.repeat(STICKER_DATA_URL_LIMIT)), true);
  assert.equal(dataUrlFits('x'.repeat(STICKER_DATA_URL_LIMIT + 1)), false);
  assert.equal(dataUrlFits('x'.repeat(100), 100), true);
  assert.equal(dataUrlFits('x'.repeat(101), 100), false);
  assert.equal(dataUrlFits(null), false);
  assert.equal(dataUrlFits(undefined), false);
});

test('sizeStepForAttempt walks the encode ladder down and then stops', () => {
  assert.deepEqual(STICKER_SIZE_STEPS, [512, 384, 256, 192]);
  assert.equal(sizeStepForAttempt(0), 512);
  assert.equal(sizeStepForAttempt(1), 384);
  assert.equal(sizeStepForAttempt(2), 256);
  assert.equal(sizeStepForAttempt(3), 192);
  assert.equal(sizeStepForAttempt(4), null);
  assert.equal(sizeStepForAttempt(-1), null);
});

test('stickerNameFor names the sticker after its album and date', () => {
  const name = stickerNameFor({ album: 'Beach day', uploadedAt: '2026-11-30T10:00:00.000Z' });
  assert.ok(name.startsWith('Beach day · '), name);
  assert.ok(name.includes('2026'), name);
  assert.ok(name.length <= 40, name);
});

test('stickerNameFor maps the built-in album names and falls back to Photo', () => {
  assert.ok(stickerNameFor({ album: 'General', uploadedAt: '2026-11-30T10:00:00.000Z' }).startsWith('Our memories · '));
  assert.equal(stickerNameFor({}), 'Photo');
  assert.equal(stickerNameFor({ album: '', uploadedAt: 'not a date' }), 'Photo');
});

test('stickerNameFor never exceeds the server name limit', () => {
  const name = stickerNameFor({ album: 'A very long album name that goes on and on', uploadedAt: '2026-11-30T10:00:00.000Z' });
  assert.ok(name.length <= 40, name);
});

test('a failed cutout falls back to the whole photo', () => {
  assert.equal(shouldFallbackToWholePhoto(new Error('model failed to load')), true);
  assert.equal(shouldFallbackToWholePhoto(new Error('inference failed')), true);
  assert.equal(shouldFallbackToWholePhoto(null), true);
  assert.equal(shouldFallbackToWholePhoto(undefined), true);
});

test('a deliberate cancel never falls back to a whole-photo sticker', () => {
  const cancelled = new Error('cancelled');
  cancelled.name = 'AbortError';
  assert.equal(shouldFallbackToWholePhoto(cancelled), false);
});

test('the cutout library loads from the jsDelivr ESM build', () => {
  // The plain dist file has bare imports (onnxruntime-web) that a browser
  // cannot resolve without an import map; the +esm build rewrites them.
  assert.equal(BACKGROUND_REMOVAL_URL, 'https://cdn.jsdelivr.net/npm/@imgly/background-removal@1.5.5/+esm');
});

test('askStickerStyle uses the choice dialog when it exists', async () => {
  const dialog = { choice: async () => 'cutout' };
  assert.equal(await askStickerStyle(dialog), 'cutout');
  const cancelled = { choice: async () => null };
  assert.equal(await askStickerStyle(cancelled), null);
});

test('askStickerStyle falls back to a confirm when choice() is missing (stale dialog.js)', async () => {
  const confirmed = { confirm: async () => true };
  assert.equal(await askStickerStyle(confirmed), 'whole');
  const declined = { confirm: async () => false };
  assert.equal(await askStickerStyle(declined), null);
});

test('askStickerStyle falls back to the whole photo when no dialog loaded at all', async () => {
  assert.equal(await askStickerStyle(undefined), 'whole');
  assert.equal(await askStickerStyle(null), 'whole');
  assert.equal(await askStickerStyle({}), 'whole');
});
