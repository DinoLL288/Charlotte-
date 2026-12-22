import test from 'node:test';
import assert from 'node:assert/strict';
import { access } from 'node:fs/promises';
import { getGalleryUser, issueSession } from '../functions/api/_gallery-auth.js';
import { onRequestGet as galleryGet, onRequestPost as galleryPost, validTakenAt } from '../functions/api/gallery.js';
import { onRequestGet as vaultGet, onRequestPost as vaultPost } from '../functions/api/vault.js';
import { QuestionNightRoom } from '../question-room-worker/index.js';

const sessionSecret = 'test-gallery-session-secret-not-for-production';
const internalSecret = 'test-gallery-internal-secret-not-for-production';

function makeContext(storage) {
  let gate = Promise.resolve();
  return {
    storage: { get: async key => storage.get(key), put: async (key, value) => storage.set(key, value), delete: async key => storage.delete(key) },
    blockConcurrencyWhile(callback) {
      const previous = gate;
      let release;
      gate = new Promise(resolve => { release = resolve; });
      return previous.then(callback).finally(release);
    }
  };
}

const origin = 'https://charlotte-3ts.pages.dev';

function roomBinding(storage) {
  const room = new QuestionNightRoom(makeContext(storage), { GALLERY_INTERNAL_SECRET: internalSecret });
  return {
    idFromName: name => name,
    get: () => ({ fetch: (url, init) => room.fetch(new Request(url, init)) })
  };
}

function vaultEnv(storage) {
  return { GALLERY_SESSION_SECRET: sessionSecret, GALLERY_INTERNAL_SECRET: internalSecret, QUESTION_ROOM: roomBinding(storage) };
}

function validVault(overrides = {}) {
  return { version: 1, kdf: 'PBKDF2-SHA256', iterations: 310000, salt: 'A'.repeat(22), iv: 'B'.repeat(16), ciphertext: 'C'.repeat(120), ...overrides };
}

test('gallery sessions reject missing, modified, and unknown-user tokens', async () => {
  const noSession = new Request('https://charlotte-3ts.pages.dev/api/gallery');
  assert.equal(await getGalleryUser(noSession, { GALLERY_SESSION_SECRET: sessionSecret }), null);
  const valid = await issueSession('Luke', sessionSecret);
  const request = new Request('https://charlotte-3ts.pages.dev/api/gallery', { headers: { cookie: `gallery_session=${valid}` } });
  assert.equal(await getGalleryUser(request, { GALLERY_SESSION_SECRET: sessionSecret }), 'Luke');
  const [payload, signature] = valid.split('.');
  const tampered = `${payload}.${(signature[0] === 'A' ? 'B' : 'A')}${signature.slice(1)}`;
  const modified = new Request('https://charlotte-3ts.pages.dev/api/gallery', { headers: { cookie: `gallery_session=${tampered}` } });
  assert.equal(await getGalleryUser(modified, { GALLERY_SESSION_SECRET: sessionSecret }), null);
  const stranger = await issueSession('Mallory', sessionSecret);
  assert.equal(await getGalleryUser(new Request('https://charlotte-3ts.pages.dev', { headers: { cookie: `gallery_session=${stranger}` } }), { GALLERY_SESSION_SECRET: sessionSecret }), null);
});

test('private gallery APIs reject unauthenticated requests before storage access', async () => {
  const context = { request: new Request('https://charlotte-3ts.pages.dev/api/gallery'), env: {} };
  assert.equal((await galleryGet(context)).status, 401);
  const post = new Request('https://charlotte-3ts.pages.dev/api/gallery', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ action: 'create-upload' }) });
  assert.equal((await galleryPost({ request: post, env: {} })).status, 401);
});

test('valid gallery sessions cannot bypass missing B2 configuration', async () => {
  const token = await issueSession('Charlotte', sessionSecret);
  const request = new Request('https://charlotte-3ts.pages.dev/api/gallery', { headers: { cookie: `gallery_session=${token}` } });
  assert.equal((await galleryGet({ request, env: { GALLERY_SESSION_SECRET: sessionSecret } })).status, 503);
});

test('Durable Object metadata endpoint is secret-protected', async () => {
  const storage = new Map();
  const ctx = makeContext(storage);
  const room = new QuestionNightRoom(ctx, { GALLERY_INTERNAL_SECRET: internalSecret });
  const denied = await room.fetch(new Request('https://room.internal/internal/gallery', { method: 'GET' }));
  assert.equal(denied.status, 404);
  const allowed = await room.fetch(new Request('https://room.internal/internal/gallery', { method: 'GET', headers: { 'x-gallery-internal-secret': internalSecret } }));
  assert.equal(allowed.status, 200);
  assert.deepEqual((await allowed.json()).photos, []);
});

test('validTakenAt only stores strict ISO taken times', () => {
  assert.equal(validTakenAt('2026-11-24T10:00:00.000Z'), '2026-11-24T10:00:00.000Z');
  assert.equal(validTakenAt('2026-11-24T10:00:00+08:00'), '2026-11-24T10:00:00+08:00');
  assert.equal(validTakenAt('December 24, 2026'), null, 'Date.parse accepts this loose string');
  assert.equal(validTakenAt('2026/11/24 10:00:00'), null);
  assert.equal(validTakenAt('2026-02-30T10:00:00.000Z'), null, 'Feb 30 rolls into March under Date.parse');
  assert.equal(validTakenAt('2999-01-01T00:00:00.000Z'), null, 'a far-future taken time is not a photo');
  assert.equal(validTakenAt('x'.repeat(101)), null, 'an oversized value is dropped');
  assert.equal(validTakenAt(null), null);
  assert.equal(validTakenAt(1765092000000), null);
});

test('register-google-photo through the Pages function drops an invalid taken time', async () => {
  const storage = new Map();
  const env = {
    GALLERY_SESSION_SECRET: sessionSecret,
    GALLERY_INTERNAL_SECRET: internalSecret,
    QUESTION_ROOM: roomBinding(storage),
  };
  const token = await issueSession('Luke', sessionSecret);
  const headers = { cookie: `gallery_session=${token}`, origin, 'content-type': 'application/json' };
  const register = (mediaItemId, takenAt) => galleryPost({
    request: new Request(`${origin}/api/gallery`, { method: 'POST', headers, body: JSON.stringify({ action: 'register-google-photo', mediaItemId, name: 'beach.jpg', contentType: 'image/jpeg', size: 100, takenAt, albums: ['General'] }) }),
    env,
  });
  // Each still registers fine — only the taken time is dropped, never the photo.
  for (const [mediaItemId, takenAt] of [
    ['google-loose', 'December 24, 2026'],
    ['google-impossible', '2026-02-30T10:00:00.000Z'],
    ['google-future', '2999-01-01T00:00:00.000Z'],
    ['google-oversized', 'x'.repeat(101)],
  ]) assert.equal((await register(mediaItemId, takenAt)).status, 200, mediaItemId);
  const response = await galleryGet({ request: new Request(`${origin}/api/gallery`, { headers: { cookie: `gallery_session=${token}` } }), env });
  assert.equal(response.status, 200);
  const photos = (await response.json()).photos;
  assert.equal(photos.length, 4);
  assert.ok(photos.every(photo => photo.takenAt === null), 'no invalid taken time reaches the stored record');
});

test('gallery upload reservations are per-user, bounded, and complete idempotently', async () => {
  const storage = new Map();
  const ctx = makeContext(storage);
  const room = new QuestionNightRoom(ctx, { GALLERY_INTERNAL_SECRET: internalSecret });
  const post = body => room.fetch(new Request('https://room.internal/internal/gallery', { method: 'POST', headers: { 'content-type': 'application/json', 'x-gallery-internal-secret': internalSecret }, body: JSON.stringify(body) }));
  const id = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
  const objectKey = `photos/${id}.jpg`;
  const reserved = await post({ action: 'begin-upload', upload: { id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb', user: 'Luke', objectKey, size: 4, contentType: 'image/jpeg', albums: ['General'], name: 'test.jpg', uploadedAt: new Date().toISOString() } });
  assert.equal(reserved.status, 200);
  const complete = await post({ action: 'complete-upload', uploadId: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb', user: 'Luke', photo: { id, objectKey, size: 4, contentType: 'image/jpeg', name: 'test.jpg', width: null, height: null } });
  assert.equal(complete.status, 200);
  assert.equal((await complete.json()).photo.uploadedBy, 'Luke');
  const retry = await post({ action: 'complete-upload', uploadId: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb', user: 'Luke', photo: { id, objectKey, size: 4, contentType: 'image/jpeg' } });
  assert.equal(retry.status, 404);
  const list = await room.fetch(new Request('https://room.internal/internal/gallery', { method: 'GET', headers: { 'x-gallery-internal-secret': internalSecret } }));
  assert.equal((await list.json()).photos.length, 1);
});

test('gallery uploads keep the taken time from reservation to the stored photo', async () => {
  const storage = new Map();
  const ctx = makeContext(storage);
  const room = new QuestionNightRoom(ctx, { GALLERY_INTERNAL_SECRET: internalSecret });
  const post = body => room.fetch(new Request('https://room.internal/internal/gallery', { method: 'POST', headers: { 'content-type': 'application/json', 'x-gallery-internal-secret': internalSecret }, body: JSON.stringify(body) }));
  const id = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc';
  const objectKey = `photos/${id}.jpg`;
  const reserved = await post({ action: 'begin-upload', upload: { id: 'dddddddd-dddd-4ddd-8ddd-dddddddddddd', user: 'Charlotte', objectKey, size: 4, contentType: 'image/jpeg', albums: ['General'], name: 'beach.jpg', uploadedAt: '2026-12-07T10:00:00.000Z', takenAt: '2026-11-24T10:00:00.000Z' } });
  assert.equal(reserved.status, 200);
  const complete = await post({ action: 'complete-upload', uploadId: 'dddddddd-dddd-4ddd-8ddd-dddddddddddd', user: 'Charlotte', photo: { id, objectKey, size: 4, contentType: 'image/jpeg', name: 'beach.jpg', takenAt: '2026-11-24T10:00:00.000Z', width: null, height: null } });
  assert.equal(complete.status, 200);
  assert.equal((await complete.json()).photo.takenAt, '2026-11-24T10:00:00.000Z');
  const list = await room.fetch(new Request('https://room.internal/internal/gallery', { method: 'GET', headers: { 'x-gallery-internal-secret': internalSecret } }));
  assert.equal((await list.json()).photos[0].takenAt, '2026-11-24T10:00:00.000Z');
});

test('the gallery list returns the taken time and sorts by it', async () => {
  const storage = new Map();
  const env = {
    GALLERY_SESSION_SECRET: sessionSecret,
    GALLERY_INTERNAL_SECRET: internalSecret,
    QUESTION_ROOM: roomBinding(storage),
    B2_ENDPOINT: 'https://s3.us-west-000.backblazeb2.com',
    B2_REGION: 'us-west-000',
    B2_BUCKET_NAME: 'test-bucket',
    B2_APPLICATION_KEY_ID: 'test-key-id',
    B2_APPLICATION_KEY: 'test-key-secret',
  };
  const room = new QuestionNightRoom(makeContext(storage), { GALLERY_INTERNAL_SECRET: internalSecret });
  const post = body => room.fetch(new Request('https://room.internal/internal/gallery', { method: 'POST', headers: { 'content-type': 'application/json', 'x-gallery-internal-secret': internalSecret }, body: JSON.stringify(body) }));
  const token = await issueSession('Luke', sessionSecret);
  const headers = { cookie: `gallery_session=${token}`, origin, 'content-type': 'application/json' };
  // A: Google photo taken in November, uploaded in December — registered through the Pages function.
  const registered = await galleryPost({
    request: new Request(`${origin}/api/gallery`, { method: 'POST', headers, body: JSON.stringify({ action: 'register-google-photo', mediaItemId: 'google-A', name: 'beach.jpg', contentType: 'image/jpeg', size: 100, takenAt: '2026-11-24T10:00:00.000Z', albums: ['General'] }) }),
    env,
  });
  assert.equal(registered.status, 200);
  // B: B2 photo taken earlier in November.
  const bId = 'eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee';
  const bKey = `photos/${bId}.jpg`;
  assert.equal((await post({ action: 'begin-upload', upload: { id: 'ffffffff-ffff-4fff-8fff-ffffffffffff', user: 'Luke', objectKey: bKey, size: 4, contentType: 'image/jpeg', albums: ['General'], name: 'sunset.jpg', uploadedAt: '2026-12-06T10:00:00.000Z', takenAt: '2026-11-20T10:00:00.000Z' } })).status, 200);
  assert.equal((await post({ action: 'complete-upload', uploadId: 'ffffffff-ffff-4fff-8fff-ffffffffffff', user: 'Luke', photo: { id: bId, objectKey: bKey, size: 4, contentType: 'image/jpeg', name: 'sunset.jpg', takenAt: '2026-11-20T10:00:00.000Z', width: null, height: null } })).status, 200);
  // C: Google photo with no taken time — a screenshot.
  assert.equal((await post({ action: 'register-google-photo', photo: { id: '11111111-1111-4111-8111-111111111111', provider: 'google-photos', mediaItemId: 'google-C', name: 'screenshot.png', size: 100, contentType: 'image/png', uploadedAt: '2026-12-08T10:00:00.000Z', uploadedBy: 'Charlotte', albums: ['General'] } })).status, 200);

  const response = await galleryGet({ request: new Request(`${origin}/api/gallery`, { headers: { cookie: `gallery_session=${token}` } }), env });
  assert.equal(response.status, 200);
  const photos = (await response.json()).photos;
  assert.deepEqual(photos.map(photo => photo.name), ['screenshot.png', 'beach.jpg', 'sunset.jpg']);
  assert.equal(photos[0].takenAt, null);
  assert.equal(photos[1].takenAt, '2026-11-24T10:00:00.000Z');
  assert.equal(photos[2].takenAt, '2026-11-20T10:00:00.000Z');
});

test('repeatable migration seeds preserve originals and do not duplicate records', async () => {
  const storage = new Map();
  const ctx = makeContext(storage);
  const room = new QuestionNightRoom(ctx, { GALLERY_INTERNAL_SECRET: internalSecret });
  const keyHash = 'a'.repeat(64);
  const photo = { id: `legacy-${keyHash}`, objectKey: `photos/legacy/${keyHash}`, thumbnailObjectKey: `photos/thumbnails/${keyHash}.webp`, thumbnailSize: 20, thumbnailSha256: keyHash, album: 'Old Photos', name: 'old.jpeg', size: 100, contentType: 'image/jpeg', uploadedBy: 'Unknown', uploadedAt: new Date().toISOString(), sha256: keyHash, sourcePath: 'gallery/old.jpeg' };
  const post = () => room.fetch(new Request('https://room.internal/internal/gallery', { method: 'POST', headers: { 'content-type': 'application/json', 'x-gallery-internal-secret': internalSecret }, body: JSON.stringify({ action: 'seed-migration', photos: [photo] }) }));
  assert.equal((await (await post()).json()).added, 1);
  assert.equal((await (await post()).json()).added, 0);
  await access(new URL('../gallery/metadata.json', import.meta.url));
  const list = await room.fetch(new Request('https://room.internal/internal/gallery', { method: 'GET', headers: { 'x-gallery-internal-secret': internalSecret } }));
  assert.equal((await list.json()).photos.length, 1);
});

test('the shared safe requires sign-in and a same-origin request', async () => {
  assert.equal((await vaultGet({ request: new Request(`${origin}/api/vault`), env: {} })).status, 401);
  const token = await issueSession('Luke', sessionSecret);
  const env = { GALLERY_SESSION_SECRET: sessionSecret };
  assert.equal((await vaultGet({ request: new Request(`${origin}/api/vault`, { headers: { cookie: `gallery_session=${token}` } }), env })).status, 503);

  const post = headers => vaultPost({
    request: new Request(`${origin}/api/vault`, { method: 'POST', headers: { cookie: `gallery_session=${token}`, 'content-type': 'application/json', ...headers }, body: JSON.stringify({ action: 'save', vault: validVault() }) }),
    env
  });
  assert.equal((await post({})).status, 403);
  assert.equal((await post({ origin: 'https://example.com' })).status, 403);
});

test('the shared safe stores only the encrypted envelope and stamps the session user', async () => {
  const storage = new Map();
  const env = vaultEnv(storage);
  const token = await issueSession('Charlotte', sessionSecret);
  const headers = { cookie: `gallery_session=${token}`, origin, 'content-type': 'application/json' };
  const save = vault => vaultPost({ request: new Request(`${origin}/api/vault`, { method: 'POST', headers, body: JSON.stringify({ action: 'save', vault }) }), env });

  const payload = validVault({ updatedBy: 'Luke', updatedAt: '2000-01-01T00:00:00.000Z' });
  const first = await save(payload);
  assert.equal(first.status, 200);
  const firstVault = (await first.json()).vault;
  assert.equal(firstVault.updatedBy, 'Charlotte');
  assert.equal(firstVault.ciphertext, payload.ciphertext);
  assert.equal(firstVault.salt, payload.salt);
  assert.deepEqual(Object.keys(firstVault).sort(), ['ciphertext', 'createdAt', 'iterations', 'iv', 'kdf', 'salt', 'updatedAt', 'updatedBy', 'version']);

  const second = await save(validVault({ ciphertext: 'D'.repeat(64) }));
  const secondVault = (await second.json()).vault;
  assert.equal(secondVault.ciphertext, 'D'.repeat(64));
  assert.equal(secondVault.createdAt, firstVault.createdAt);

  const read = await vaultGet({ request: new Request(`${origin}/api/vault`, { headers: { cookie: `gallery_session=${token}` } }), env });
  assert.equal(read.status, 200);
  const readVault = (await read.json()).vault;
  assert.equal(readVault.ciphertext, 'D'.repeat(64));
  assert.equal(readVault.updatedBy, 'Charlotte');
  assert.equal(storage.get('sharedVault').kdf, 'PBKDF2-SHA256');

  const erase = await vaultPost({ request: new Request(`${origin}/api/vault`, { method: 'POST', headers, body: JSON.stringify({ action: 'erase' }) }), env });
  assert.equal(erase.status, 200);
  const after = await vaultGet({ request: new Request(`${origin}/api/vault`, { headers: { cookie: `gallery_session=${token}` } }), env });
  assert.equal(after.status, 200);
  assert.equal((await after.json()).vault, null);
});

test('the shared safe rejects malformed and oversized envelopes', async () => {
  const storage = new Map();
  const env = vaultEnv(storage);
  const token = await issueSession('Luke', sessionSecret);
  const headers = { cookie: `gallery_session=${token}`, origin, 'content-type': 'application/json' };
  const save = vault => vaultPost({ request: new Request(`${origin}/api/vault`, { method: 'POST', headers, body: JSON.stringify({ action: 'save', vault }) }), env });

  const invalid = [
    validVault({ version: 2 }),
    validVault({ kdf: 'scrypt' }),
    validVault({ iterations: 99999 }),
    validVault({ iterations: 2000001 }),
    validVault({ iterations: '310000' }),
    validVault({ salt: 'short' }),
    validVault({ salt: 'A'.repeat(65) }),
    validVault({ iv: 'B'.repeat(11) }),
    validVault({ ciphertext: 'C'.repeat(15) }),
    validVault({ ciphertext: 'not base64url!' }),
    validVault({ ciphertext: 'C'.repeat(90001) })
  ];
  for (const vault of invalid) assert.equal((await save(vault)).status, 400);
  assert.equal((await vaultPost({ request: new Request(`${origin}/api/vault`, { method: 'POST', headers, body: JSON.stringify({ action: 'rename' }) }), env })).status, 400);
  assert.equal(storage.has('sharedVault'), false);
});

