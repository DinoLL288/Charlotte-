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
  const galleryRequest = fetchImpl('/api/gallery', {
    cache: 'no-store',
    credentials: 'same-origin',
  });
  const videosRequest = fetchImpl('/api/youtube-videos', {
    cache: 'no-store',
    credentials: 'same-origin',
  });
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

// ---------------------------------------------------------------------------
// Visible-first split
// ---------------------------------------------------------------------------

// How many Google Photos get their URLs resolved first: roughly the
// first screenful of tiles. Those are the ones you can see, so they
// get real images first; the rest resolve in the background after.
export const VISIBLE_FIRST_COUNT = 12;

export function splitVisibleFirst(uniquePhotos, count = VISIBLE_FIRST_COUNT) {
  return { first: uniquePhotos.slice(0, count), rest: uniquePhotos.slice(count) };
}

// ---------------------------------------------------------------------------
// Marking photos gone
// ---------------------------------------------------------------------------

// After the resolve passes have finished without an error, Google has
// answered for every photo it was asked about, and the B2 photos
// arrived with their URLs from the server. A photo with still no URL
// is one the site cannot display — a Google photo deleted there (which
// does not always come back as a NOT_FOUND entry), or a B2 entry with
// no file behind it. Mark every such photo gone so the grid drops it
// instead of leaving its tile spinning forever. Returns how many were
// marked. Only call it after a successful resolve: while the passes
// are still running, or when they failed, an empty URL just means
// "not loaded yet".
export function markPhotosWithoutUrlsGone(photos) {
  let marked = 0;
  for (const photo of photos) {
    if (!photo.url && !photo.gone) { photo.gone = true; marked += 1; }
  }
  return marked;
}

// ---------------------------------------------------------------------------
// The date a photo was taken
// ---------------------------------------------------------------------------

// A taken time is only trusted when it is strict ISO 8601 text: Date.parse
// also accepts loose strings ("Dec 24 2026", "2026/12/24") and rolls an
// impossible day (Feb 30) into March, so the shape and the calendar day
// are both checked here. The server applies the same rule and also
// rejects times in the future; the browser side does not, so a photo
// taken minutes ago is never dropped over clock skew.
const ISO_TAKEN_AT = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(\.\d+)?(Z|[+-]\d{2}:\d{2})$/;
const DAYS_IN_MONTH = [31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31];

export function isValidTakenAt(value) {
  if (typeof value !== 'string' || value.length > 100) return false;
  const match = ISO_TAKEN_AT.exec(value);
  if (!match) return false;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const hour = Number(match[4]);
  const minute = Number(match[5]);
  const second = Number(match[6]);
  if (month < 1 || month > 12 || hour > 23 || minute > 59 || second > 59) return false;
  const leap = year % 4 === 0 && (year % 100 !== 0 || year % 400 === 0);
  if (day < 1 || day > DAYS_IN_MONTH[month - 1] + (month === 2 && leap ? 1 : 0)) return false;
  return !Number.isNaN(Date.parse(value));
}

// The month a photo groups under, in Australia/Perth — the same zone
// its tile and lightbox dates render in. Deriving it from the device's
// local year and month instead would put a photo taken near midnight
// Perth time under a different month from the date shown on its tile.
const perthYearMonth = new Intl.DateTimeFormat('en-AU', { timeZone: 'Australia/Perth', year: 'numeric', month: '2-digit' });

export function groupKey(photo) {
  const date = photoDate(photo);
  if (!date) return 'undated';
  const parts = perthYearMonth.formatToParts(date);
  const year = parts.find(part => part.type === 'year')?.value;
  const month = parts.find(part => part.type === 'month')?.value;
  return year && month ? `${year}-${month}` : 'undated';
}

// The real time a photo was taken, from its own metadata (Google Photos
// mediaMetadata.creationTime, or takenAt stored on the photo record),
// falling back to when it was uploaded, then to the millisecond stamp
// some file names carry. Google usually supplies a creation time even
// for screenshots and downloads, so only old photos with no metadata
// at all fall back to the upload time.
export function photoDate(photo) {
  if (photo?.takenAt && !Number.isNaN(Date.parse(photo.takenAt))) {
    return new Date(photo.takenAt);
  }
  if (photo?.uploadedAt && !Number.isNaN(Date.parse(photo.uploadedAt))) {
    return new Date(photo.uploadedAt);
  }
  const stamp = Number((photo?.name || '').match(/^(\d{13})-/)?.[1]);
  return stamp ? new Date(stamp) : null;
}

// ---------------------------------------------------------------------------
// Entries for a just-uploaded photo
// ---------------------------------------------------------------------------

// Build the gallery entries for a photo that was just uploaded, from
// the details already in hand — no library reload needed. Mirrors the
// shape the server's photo list returns (see expandPhotos): one entry
// per album, with the image address Google already gave us for this
// photo, so its tile shows straight away and nothing else on the page
// has to load again.
export function buildUploadedPhotoEntries({ photoId, mediaItemId, baseUrl, fileName, size, contentType, uploadedBy, uploadedAt, takenAt, width, height, albums }) {
  const name = String(fileName || 'memory')
    .replace(/[\\/\u0000-\u001f]/g, '')
    .trim()
    .slice(0, 160) || 'memory';
  const list = Array.isArray(albums) ? albums : [];
  return list.map(album => ({
    id: photoId,
    path: `${photoId}::${album}`,
    name,
    album,
    albums: [...list],
    uploadedBy: uploadedBy || 'Unknown',
    uploadedAt: uploadedAt || new Date().toISOString(),
    takenAt: isValidTakenAt(takenAt) ? takenAt : null,
    caption: '',
    width: Number(width) || null,
    height: Number(height) || null,
    size,
    provider: 'google-photos',
    mediaItemId: mediaItemId || '',
    url: baseUrl ? `${baseUrl}=w400-h400` : '',
    fullUrl: baseUrl ? `${baseUrl}=d` : ''
  }));
}

// ---------------------------------------------------------------------------
// Resolving Google Photos URLs
// ---------------------------------------------------------------------------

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
    const response = await fetchImpl(
      `https://photoslibrary.googleapis.com/v1/mediaItems:batchGet?${query}`,
      { headers: { authorization: `Bearer ${token}` } },
    );
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      const error = new Error(
        result.error?.message
        || 'Google Photos could not load our saved photos. Connect the shared account again.',
      );
      error.status = response.status;
      throw error;
    }
    // Resolve every returned media item by id, as before.
    for (const entry of result.mediaItemResults || []) {
      const media = entry.mediaItem;
      const photo = batch.find(item => item.mediaItemId === media?.id);
      if (!photo || !media?.baseUrl) continue;
      byMediaId.get(media.id)?.forEach(copy => {
        copy.url = `${media.baseUrl}=w400-h400`;
        copy.fullUrl = `${media.baseUrl}=d`;
        // Google knows when the photo was actually taken: mediaMetadata
        // carries the camera's own time, so existing photos pick it up
        // here from the listing without needing a re-upload. A photo
        // without a usable taken time keeps falling back to its upload
        // time (see photoDate).
        const takenAt = media.mediaMetadata?.creationTime;
        if (isValidTakenAt(takenAt)) copy.takenAt = takenAt;
      });
    }
    // A result with no mediaItem belongs to the photo asked for at the
    // same position — batchGet answers in the order asked. NOT_FOUND,
    // or no status at all, means Google no longer has that photo: it
    // was deleted there. Mark every copy gone so the gallery stops
    // waiting on it instead of spinning forever. Any other per-item
    // error (permission, a transient failure) is not deletion, so
    // those photos keep waiting, exactly as before.
    (result.mediaItemResults || []).forEach((entry, index) => {
      if (entry.mediaItem?.baseUrl) return;
      const item = batch[index];
      if (!item) return;
      const gone = !entry.status || entry.status.code === 5;
      if (gone) {
        byMediaId.get(item.mediaItemId)?.forEach(copy => { copy.gone = true; });
      }
    });
  }
  return photosToResolve.length;
}
