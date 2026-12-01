import test from 'node:test';
import assert from 'node:assert/strict';

import { fetchLibraryLists } from '../assets/js/gallery-load.js';

function fakeResponse(body, { ok = true, status = 200 } = {}) {
  return { ok, status, json: async () => body };
}

function deferred() {
  let resolve;
  let reject;
  const promise = new Promise((res, rej) => { resolve = res; reject = rej; });
  return { promise, resolve, reject };
}

test('fetchLibraryLists starts both requests before either resolves', async () => {
  const gallery = deferred();
  const videos = deferred();
  const calls = [];
  const fetchStub = (url) => {
    calls.push(url);
    return url === '/api/gallery' ? gallery.promise : videos.promise;
  };
  const pending = fetchLibraryLists(fetchStub);
  assert.deepEqual(calls, ['/api/gallery', '/api/youtube-videos']);
  gallery.resolve(fakeResponse({ photos: [], folders: [] }));
  videos.resolve(fakeResponse({ videos: [] }));
  const { galleryResult, videoResult, videoResponse } = await pending;
  assert.deepEqual(galleryResult, { photos: [], folders: [] });
  assert.deepEqual(videoResult, { videos: [] });
  assert.equal(videoResponse.ok, true);
});

test('a failing video shelf does not fail the library list', async () => {
  const fetchStub = (url) => (url === '/api/gallery'
    ? Promise.resolve(fakeResponse({ photos: [], folders: [] }))
    : Promise.reject(new Error('video shelf down')));
  const { galleryResult, videoResult, videoResponse } = await fetchLibraryLists(fetchStub);
  assert.deepEqual(galleryResult, { photos: [], folders: [] });
  assert.equal(videoResult.error, 'video shelf down');
  assert.equal(videoResponse, null);
});

test('a failing gallery request rejects', async () => {
  const fetchStub = (url) => (url === '/api/gallery'
    ? Promise.reject(new Error('gallery down'))
    : Promise.resolve(fakeResponse({ videos: [] })));
  await assert.rejects(fetchLibraryLists(fetchStub), /gallery down/);
});

test('a failing gallery request rejects even when the video shelf also fails', async () => {
  const fetchStub = (url) => Promise.reject(new Error(`${url} down`));
  await assert.rejects(fetchLibraryLists(fetchStub), /\/api\/gallery down/);
});
