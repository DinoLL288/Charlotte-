// Fetch the photo library list and the video shelf in parallel.
//
// Both requests start before either one is awaited, so the slower of
// the two never holds up the grid. The gallery used to fetch the
// library, then wait for the video shelf, then wait for Google Photos
// to resolve its URLs, and only then show a single tile — several
// seconds of "loading…" on every visit, even though the B2 photos
// were already in hand after the first hop.
//
// A failing video shelf never fails the library list: its error is
// carried in videoResult.error, exactly as the old serial code did.
// A failing gallery request still rejects, so the caller can redirect
// to sign-in (401) or show the error, as before.
export async function fetchLibraryLists(fetchImpl) {
  const galleryRequest = fetchImpl('/api/gallery', { cache: 'no-store', credentials: 'same-origin' });
  const videosRequest = fetchImpl('/api/youtube-videos', { cache: 'no-store', credentials: 'same-origin' });
  // If the gallery request fails first, the video request must not
  // become an unhandled rejection while we never get to await it.
  videosRequest.catch(() => {});
  const galleryResponse = await galleryRequest;
  const galleryResult = await galleryResponse.json();
  let videoResponse = null;
  let videoResult = {};
  try {
    videoResponse = await videosRequest;
    videoResult = await videoResponse.json().catch(() => ({}));
  } catch (error) {
    videoResult.error = error.message || 'Our video shelf could not load.';
  }
  return { galleryResponse, galleryResult, videoResponse, videoResult };
}

// How many Google Photos get their URLs resolved first: roughly the
// first screenful of tiles. Those are the ones you can see, so they
// get real images first; the rest resolve in the background after.
export const VISIBLE_FIRST_COUNT = 12;

export function splitVisibleFirst(uniquePhotos, count = VISIBLE_FIRST_COUNT) {
  return { first: uniquePhotos.slice(0, count), rest: uniquePhotos.slice(count) };
}

// Resolve Google Photos URLs for the given photos via
// mediaItems:batchGet (50 at a time), setting each copy's url/fullUrl
// from the media item's baseUrl. Throws an Error carrying a `status`
// property on a bad response, so the caller can tell a 401 (reconnect)
// from any other failure.
export async function resolveGooglePhotoUrls(fetchImpl, token, photosToResolve, byMediaId) {
  for (let start = 0; start < photosToResolve.length; start += 50) {
    const batch = photosToResolve.slice(start, start + 50);
    const query = new URLSearchParams();
    batch.forEach(photo => query.append('mediaItemIds', photo.mediaItemId));
    const response = await fetchImpl(`https://photoslibrary.googleapis.com/v1/mediaItems:batchGet?${query}`, { headers: { authorization: `Bearer ${token}` } });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      const error = new Error(result.error?.message || 'Google Photos could not load our saved photos. Connect the shared account again.');
      error.status = response.status;
      throw error;
    }
    for (const entry of result.mediaItemResults || []) {
      const media = entry.mediaItem;
      const photo = batch.find(item => item.mediaItemId === media?.id);
      if (!photo || !media?.baseUrl) continue;
      byMediaId.get(media.id)?.forEach(copy => { copy.url = `${media.baseUrl}=w400-h400`; copy.fullUrl = `${media.baseUrl}=d`; });
    }
  }
  return photosToResolve.length;
}
