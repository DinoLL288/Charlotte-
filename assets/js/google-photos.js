// Shared Google Photos helper for pages that show our gallery photos.
//
// Google Photos baseUrls expire, so a photo's display URL can never be
// stored — it has to be resolved fresh on every page load, with the
// browser-held Google token. This module owns that token and the
// mediaItems:batchGet resolution, so gallery.html and timeline.html share
// one implementation instead of each keeping its own copy.
//
// The token lives only in memory: a fresh page load has no token until the
// user connects, exactly like the gallery page behaves.
(() => {
  const SCOPES = 'https://www.googleapis.com/auth/photoslibrary.appendonly https://www.googleapis.com/auth/photoslibrary.readonly.appcreateddata';

  let accessToken = '';
  let tokenExpiresAt = 0;
  let grantedScopes = '';
  let tokenClient = null;
  let clientIdPromise = null;
  let pendingRequest = null;

  function authMessage(code, detail) {
    switch (code) {
      case 'popup_closed': return 'Google sign-in was closed before it finished. Try Connect our shared Google Photos again.';
      case 'popup_failed_to_open': return 'This browser blocked Google’s sign-in window. Allow pop-ups for this site, then try again.';
      case 'access_denied': return 'Google did not allow access. Add the shared account (secretdino.ll27) as a test user on the OAuth consent screen, or submit the app for verification, then try again.';
      case 'invalid_scope': return 'The Google app is not allowed to use the Photos scopes yet. Add photoslibrary.appendonly and photoslibrary.readonly.appcreateddata to the OAuth consent screen, then try again.';
      case 'origin_mismatch': return 'This website is not an authorised JavaScript origin for the Google OAuth client. Add it in Google Cloud Console, then try again.';
      case 'idpiframe_initialization_failed': return 'Google sign-in could not start in this browser. Third-party cookies may be blocked for this site.';
      case 'interaction_required': return 'Google needs you to sign in again before it can connect our shared account.';
      default: return `Google sign-in did not finish${code ? ` (${code})` : ''}.${detail ? ` ${detail}` : ''}`;
    }
  }

  async function waitForGoogleIdentity() {
    for (let attempt = 0; attempt < 40; attempt++) {
      if (window.google?.accounts?.oauth2) return;
      await new Promise(resolve => setTimeout(resolve, 100));
    }
    throw new Error('Google sign-in did not load. Please refresh and try again.');
  }

  async function getClientId() {
    if (!clientIdPromise) {
      clientIdPromise = fetch('/api/youtube-config', { credentials: 'same-origin', cache: 'no-store' })
        .then(async response => {
          const config = await response.json().catch(() => ({}));
          if (!response.ok || !config.clientId) throw new Error(config.error || 'Google Photos sign-in is not configured yet.');
          return config.clientId;
        })
        .catch(error => { clientIdPromise = null; throw error; });
    }
    return clientIdPromise;
  }

  async function getTokenClient() {
    if (tokenClient) return tokenClient;
    await waitForGoogleIdentity();
    const clientId = await getClientId();
    if (!tokenClient) {
      tokenClient = google.accounts.oauth2.initTokenClient({
        client_id: clientId,
        scope: SCOPES,
        // Replaced for every request below. Keeping the handlers present means a
        // cancelled or blocked popup always rejects instead of hanging forever.
        callback: () => {},
        error_callback: () => {}
      });
    }
    return tokenClient;
  }

  async function getAccessToken(prompt = '', options = {}) {
    if (!options.force && accessToken && Date.now() < tokenExpiresAt - 60_000) return accessToken;
    if (pendingRequest) return pendingRequest;
    const client = await getTokenClient();
    let pending;
    pending = new Promise((resolve, reject) => {
      let settled = false;
      const timer = setTimeout(() => finish(reject, new Error('Google sign-in did not finish in time. Check that pop-ups are allowed, then try again.')), 120_000);
      function finish(settle, value) {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        if (pendingRequest === pending) pendingRequest = null;
        settle(value);
      }
      client.callback = response => {
        if (response?.error || !response?.access_token) { finish(reject, new Error(authMessage(response?.error, response?.error_description))); return; }
        accessToken = response.access_token;
        tokenExpiresAt = Date.now() + (Number(response.expires_in) || 3600) * 1000;
        grantedScopes = response.scope || '';
        finish(resolve, accessToken);
      };
      client.error_callback = error => finish(reject, new Error(authMessage(error?.type, error?.message)));
      try { client.requestAccessToken({ prompt }); }
      catch (error) { finish(reject, new Error(`Google sign-in could not start. ${error?.message || ''}`.trim())); }
    });
    pendingRequest = pending;
    return pending;
  }

  function isConnected() {
    return Boolean(accessToken) && Date.now() < tokenExpiresAt - 60_000;
  }

  function getGrantedScopes() {
    return grantedScopes;
  }

  // Forget the token. Callers clear any resolved photo URLs themselves.
  function reset() {
    accessToken = '';
    tokenExpiresAt = 0;
    grantedScopes = '';
  }

  // Resolve fresh display URLs for Google Photos entries (baseUrls expire,
  // so this runs on every page load). B2 entries already carry signed URLs
  // from /api/gallery and are left alone. Returns how many Google photos
  // were resolved. With allowPrompt false and no valid token it resolves
  // nothing and returns 0 instead of opening a sign-in popup.
  async function resolvePhotoUrls(photos, allowPrompt = false) {
    const googlePhotos = (photos || []).filter(photo => photo.provider === 'google-photos');
    const uniquePhotos = [...new Map(googlePhotos.map(photo => [photo.mediaItemId, photo])).values()];
    if (!uniquePhotos.length) return 0;
    if (!allowPrompt && !isConnected()) return 0;
    const token = await getAccessToken(allowPrompt ? 'consent' : '');
    const byMediaId = new Map();
    googlePhotos.forEach(photo => { if (!byMediaId.has(photo.mediaItemId)) byMediaId.set(photo.mediaItemId, []); byMediaId.get(photo.mediaItemId).push(photo); });
    for (let start = 0; start < uniquePhotos.length; start += 50) {
      const batch = uniquePhotos.slice(start, start + 50);
      const query = new URLSearchParams();
      batch.forEach(photo => query.append('mediaItemIds', photo.mediaItemId));
      const response = await fetch(`https://photoslibrary.googleapis.com/v1/mediaItems:batchGet?${query}`, { headers: { authorization: `Bearer ${token}` } });
      const result = await response.json().catch(() => ({}));
      if (!response.ok) {
        if (response.status === 401) reset();
        throw new Error(result.error?.message || 'Google Photos could not load our saved photos. Connect the shared account again.');
      }
      for (const entry of result.mediaItemResults || []) {
        const media = entry.mediaItem;
        const photo = batch.find(item => item.mediaItemId === media?.id);
        if (!photo || !media?.baseUrl) continue;
        byMediaId.get(media.id)?.forEach(copy => { copy.url = `${media.baseUrl}=w400-h400`; copy.fullUrl = `${media.baseUrl}=d`; });
      }
    }
    return uniquePhotos.length;
  }

  window.GooglePhotos = {
    SCOPES,
    getAccessToken,
    isConnected,
    getGrantedScopes,
    reset,
    resolvePhotoUrls,
    authMessage
  };

  // Warm up Google sign-in before the first click: the OAuth popup needs the
  // browser's user activation, so the click handler should not wait on network
  // requests before asking Google for the token.
  waitForGoogleIdentity().then(() => getTokenClient()).catch(() => {});
})();
