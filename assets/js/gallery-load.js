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
