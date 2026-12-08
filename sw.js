// Service Worker for Charlotte & Luke
// Strategy: stale-while-revalidate for static assets, network-first for API.
// Two hard rules: never cache a failed response, and never serve stale API
// data as if it were fresh — an offline API call gets a clear 503, not an
// old answer. Navigation requests with no cached copy fall back to the
// offline page instead of a browser error.

const CACHE_NAME = 'charlotte-v36';
const OFFLINE_URL = '/offline.html';

// Static assets to precache — keep in sync with what pages actually load.
// The four source CSS files are still loaded directly by 16 pages, so they
// stay here alongside site-bundle.css (hub + 6 pages) until those pages
// are switched to the bundle alone.
const PRECACHE_ASSETS = [
  '/',
  '/index.html',
  '/app-shell',
  '/offline.html',
  '/widgets.html',
  '/site.webmanifest',
  '/apple-touch-icon.png',
  '/icons/icon-192.png',
  '/icons/icon-512.png',
  '/icons/icon-512-maskable.png',
  '/assets/css/theme.css?v=2',
  '/assets/css/site-polish.css',
  '/assets/css/site-theme.css',
  '/assets/css/motion.css',
  '/assets/css/site-bundle.css?v=2',
  '/assets/css/gallery-media.css',
  '/assets/css/surprises.css?v=2',
  '/assets/css/playful.css',
  '/assets/js/avatar.js?v=4',
  '/assets/js/together.js?v=1',
  '/assets/js/last-known.js?v=1',
  '/assets/js/dialog.js',
  '/assets/js/site-shell.js?v=12',
  '/assets/js/site-shell-guard.js',
  '/assets/js/site-frame.js',
  '/assets/js/site-theme.js?v=2',
  '/assets/js/site-reminders.js',
  '/assets/js/presence.js?v=2',
  '/assets/js/reactions.js',
  '/assets/js/motion.js',
  '/assets/js/surprises.js?v=3',
  '/assets/js/journey.js',
  '/assets/js/secrets.js',
  '/assets/js/special-dates.js',
  '/assets/js/playful.js',
  '/assets/js/gallery.js?v=10',
  '/assets/js/gallery-load.js?v=5',
  '/assets/js/photo-stickers.js?v=3',
  '/assets/js/google-photos.js?v=1',
  '/assets/js/gallery-videos.js',
  '/assets/js/vault.js',
  '/assets/js/stickers-overlay.js?v=3',
  '/assets/js/rules.js?v=1',
];

// Install: precache static assets. Each asset is added on its own so one
// missing file can never fail the whole precache.
self.addEventListener('install', event => {
  event.waitUntil(
    caches.open(CACHE_NAME).then(cache => {
      return Promise.allSettled(
        PRECACHE_ASSETS.map(url => cache.add(url).catch(err => {
          console.warn('Precache failed for', url, err);
        }))
      );
    })
  );
  self.skipWaiting();
});

// Activate: clean up old caches
self.addEventListener('activate', event => {
  event.waitUntil(
    caches.keys().then(keys => {
      return Promise.all(
        keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))
      );
    })
  );
  self.clients.claim();
});

function offlineJsonResponse() {
  return new Response(JSON.stringify({ error: 'Offline' }), {
    status: 503,
    headers: { 'content-type': 'application/json' }
  });
}

// Fetch: stale-while-revalidate for static, network-first for API
self.addEventListener('fetch', event => {
  const url = new URL(event.request.url);

  // Skip non-GET requests
  if (event.request.method !== 'GET') return;

  // Cloudflare redirects .html to the extensionless pretty URL. Following that
  // redirect inside a service worker breaks navigation in Chrome (ERR_FAILED),
  // so fetch the extensionless URL directly instead.
  // Cloudflare Pages canonicalizes `/index` to `/` with a 308. Fetching that
  // redirect as a controlled navigation can fail in some browsers (including
  // Opera). The root URL serves the same index.html without the redirect.
  const fetchTarget = url.pathname === '/index'
    ? new URL('/' + url.search + url.hash, url.origin).toString()
    : url.pathname.endsWith('.html')
    ? new URL(url.pathname.replace(/\.html$/i, '') + url.search + url.hash, url.origin).toString()
    : event.request.url;

  // Skip cross-origin requests (except known CDNs)
  if (url.origin !== location.origin) {
    // Allow ui-avatars.com through (profile pics)
    if (url.hostname === 'ui-avatars.com') {
      event.respondWith(
        caches.open(CACHE_NAME).then(cache => {
          return cache.match(event.request).then(cached => {
            const fetchPromise = fetch(fetchTarget).then(response => {
              if (response.ok) cache.put(event.request, response.clone());
              return response;
            }).catch(() => cached);
            return cached || fetchPromise;
          });
        })
      );
    }
    return;
  }

  // Let the browser handle .html URLs natively (Cloudflare redirects them to
  // the extensionless pretty URL). Intercepting the 308 in a service worker
  // breaks navigation in Chrome (ERR_FAILED).
  if (url.pathname.endsWith('.html')) return;

  // API requests: network-first, never cached. Shared data must never be
  // stale, so an offline API call gets a clear 503 instead of an old answer.
  if (url.pathname.startsWith('/api/')) {
    event.respondWith(
      fetch(fetchTarget).then(response => {
        if (!response.ok) return response;
        return response;
      }).catch(() => offlineJsonResponse())
    );
    return;
  }

  // Navigation requests: serve from cache when offline, and fall back to
  // the offline page when there is no cached copy of the page at all.
  const isNavigation = event.request.mode === 'navigate' ||
    (event.request.headers.get('accept') || '').includes('text/html');
  if (isNavigation) {
    // The app shell itself is precached and has no content of its own —
    // its inline login check still runs from a cached copy — so serve it
    // from the cache instantly and revalidate in the background. Every
    // top-level load then paints at once instead of waiting on the network.
    if (url.pathname === '/app-shell') {
      event.respondWith(
        caches.open(CACHE_NAME).then(cache => {
          return cache.match('/app-shell').then(cached => {
            const fetchPromise = fetch(fetchTarget).then(response => {
              if (response.ok) cache.put('/app-shell', response.clone());
              return response;
            }).catch(() => cached);
            return cached || fetchPromise;
          });
        })
      );
      return;
    }
    // Content pages: serve the cached copy instantly when there is one
    // (stale-while-revalidate), so a repeat visit paints at once instead
    // of waiting on the network, and revalidate in the background so
    // the next load is fresh. The pages themselves are mostly static
    // HTML — the live data comes from API calls, which stay
    // network-first — so at most one load can show the previous HTML.
    // No cached copy: fetch from the network, cache a good response,
    // and fall back to the offline page only when offline.
    event.respondWith(
      caches.open(CACHE_NAME).then(cache => {
        return cache.match(event.request).then(cached => {
          const fetchPromise = fetch(fetchTarget).then(response => {
            if (response.ok) cache.put(event.request, response.clone());
            return response;
          }).catch(() => cached || cache.match(OFFLINE_URL));
          return cached || fetchPromise;
        });
      })
    );
    return;
  }

  // Static assets: stale-while-revalidate. Only successful responses are
  // ever written to the cache.
  event.respondWith(
    caches.open(CACHE_NAME).then(cache => {
      return cache.match(event.request).then(cached => {
        const fetchPromise = fetch(fetchTarget).then(response => {
          if (response.ok) cache.put(event.request, response.clone());
          return response;
        }).catch(() => cached || new Response('Offline', { status: 503 }));
        return cached || fetchPromise;
      });
    })
  );
});
