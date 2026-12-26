// Site shell guard — runs on every content page, loaded in <head>.
//
// Five small jobs, each independent, each safe to skip when it cannot run:
//
//   1. Preview-only login bypass (preview hostnames only, never live).
//   2. Quiet Days: the calm site-wide mode, fetched from /api/apart.
//   3. Favicon, for pages that do not link one themselves.
//   4. Top-level redirect: a bare page load bounces into the app shell.
//   5. Service worker registration (top-level loads only).

// ---------- 1. Preview-only login bypass ----------
// Preview deployments do not get the production login secrets, so
// /api/auth/login always answers 503 there. On preview hostnames only
// — any *.pages.dev hostname EXCEPT the live charlotte-3ts.pages.dev —
// sign in locally as Luke so the preview can be reviewed without a
// password. This only sets the client-side flag the pages check; it
// does not issue a server session, touch the login API, or change
// anything on main / the live site.
(function () {
  try {
    var host = location.hostname || '';
    var isPreview = host !== 'charlotte-3ts.pages.dev' && host.endsWith('.pages.dev');
    window.__charlottePreviewBypass = isPreview;
    if (isPreview && !localStorage.getItem('charlotte-user')) {
      localStorage.setItem('charlotte-user', 'Luke');
    }
  } catch (error) { /* Keep the site working if storage is unavailable. */ }
})();

// ---------- 2. Quiet Days ----------
// Quiet Days preserves photo headers and control states. Only the shared surfaces change.
(function () {
  const root = document.documentElement;
  // A local display choice, independent of the shared Quiet Days signal.
  const calmKey = 'charlotte-calm-view';
  function applyCalm(on) {
    root.toggleAttribute('data-calm-view', on);
    const balls = document.getElementById('fidget-balls-toggle');
    if (on && balls?.getAttribute('aria-pressed') === 'true') balls.click();
    if (on) document.getElementById('sticker-palette')?.classList.remove('open');
  }
  try { applyCalm(localStorage.getItem(calmKey) === 'on'); } catch { /* Optional storage. */ }
  window.addEventListener('storage', event => {
    if (event.key === calmKey) applyCalm(event.newValue === 'on');
  });
  const byId = id => document.getElementById(id);
  const style = document.createElement('style');
  style.textContent = `
    html[data-quiet-days="on"] {
      --bg:#ede5fb; --surface:#fffbff; --surface-soft:#f3ecfc; --ink:#352449;
      --ink-soft:#5f4c74; --accent:#694695; --accent-ink:#442969; --accent-soft:#e9dcfa;
      --line:#ddcdeb; --line-strong:#bfa5dc; --gold-ink:#795525; --navy:#412759; --ocean:#73559a;
    }
    html[data-quiet-days="on"] body:not(.love-room) {
      background:radial-gradient(ellipse at 30% 0%,#fff8fcaa,transparent 64%),linear-gradient(145deg,#cbb2ed,#e7d8fc 45%,#d4c6f6) fixed!important;
      color:#352449;
    }
    html[data-quiet-days="on"] body:not(.love-room) :is(.card,.panel,.composer,.note,.gallery-toolbar,.story-card,.entry,.tool-card,.week-side,.plant-side,.wyr-side,.emoji-day-card,.stickers-link,.day:not(.today,.muted)) {
      background:linear-gradient(135deg,#fffcff,#f5efff)!important; border-color:#ffffffce;
      color:#38284f; box-shadow:0 8px 24px #44206810;
    }
    html[data-quiet-days="on"] :is(#main-calm,#pinnedSection) .calm-row:not(.is-pinned,.next-up) { background:#fcfaffed!important; }
    html[data-quiet-days="on"] :is(#main-calm,#pinnedSection) :is(.calm-title,.calm-section-title,.calm-sub),
    html[data-quiet-days="on"] .universe-page :is(.hero,.gallery-hero) :is(h1,p),
    html[data-quiet-days="on"] .universe-nav button:not(:hover,:focus-visible) { color:#493161!important; }
    html[data-quiet-days="on"] .page-hub .calm-icon { background:linear-gradient(145deg,#ffefd0,#e9dbfa)!important; }
    html[data-quiet-days="on"] :is(#addNote,#saveApart,#todayBtn,#emojiRainButton,#waterBtn,.share-button,.gallery-view-tabs button[aria-pressed=true],.universe-nav button:is(:hover,:focus-visible)) { background:#563675!important; color:white!important; }
    html[data-quiet-days="on"] #hero-calm .hub-hero-photo::after,
    html[data-quiet-days="on"] .love-room .backdrop-photo::after { background:linear-gradient(#25113c85,#4321638c 45%,#20112de8); }
    html[data-quiet-days="on"] :is(#hero-calm .together,.love-room .together-block) { background:#28133588; }
    html[data-quiet-days="on"] #heartFill stop:first-child { stop-color:#a786cf; }
    html[data-quiet-days="on"] #heartFill stop:nth-child(2) { stop-color:#724c97; }
    html[data-quiet-days="on"] #heartFill stop:nth-child(3) { stop-color:#35204d; }
    html[data-quiet-days="on"] #heartFill stop:last-child { stop-color:#885ca7; }
    body[data-chapter="quiet"] #littleTools { position:absolute; bottom:auto; top:14px; left:auto; right:72px; }
    body[data-chapter="quiet"] #littleTools #toolsPanel { top:52px; bottom:auto; right:0; }
    body[data-chapter="quiet"] #surpriseLayer { display:none; }
    @media(max-width:360px) {
      body[data-chapter="quiet"] .top-bar a.button { font-size:13px; padding:8px; }
      body[data-chapter="quiet"] #littleTools #toolsButton { padding-inline:10px; }
    }
    #quietBanner[hidden] { display:none!important; }
    #quietBanner:not([hidden]) { width:min(620px,calc(100% - 32px)); margin:16px auto; padding:14px 18px; border-radius:20px; border:1px solid #fff7; background:linear-gradient(110deg,#35224f,#694591); color:white; }
    #quietBanner .quiet-label { color:#ffebb7; }
    #quietBanner .quiet-detail { color:#fff; }
    #quietBanner .quiet-icon { color:#ffe6a2; font-size:2rem; }
    html[data-calm-view] body :is(#surpriseLayer,#fidgetSpinner,#stressBall,#global-sticker-layer,.journey-marker) { display:none!important; }
    html[data-calm-view] .page-hub #hero-calm { min-height:0; padding:82px 16px 48px; }
    html[data-calm-view] .page-hub #hero-calm h1 { font-size:clamp(2rem,7vw,3rem); }
    html[data-calm-view] .page-hub #hero-calm .together { margin:14px auto 0; padding:10px 8px; }
    html[data-calm-view] .page-hub :is(.hub-hero-sub,.together-since,.calm-arrow,.calm-sub) { display:none; }
    html[data-calm-view] .page-hub :is(#main-calm,#pinnedSection) .calm-row { min-height:60px; padding-block:8px; }
    html[data-calm-view] body :is(.hub-hero *,.hero *,.heart-button,.heart-button *,.spark,.hub-sheet,.calm-row,.backdrop-photo) {
      animation:none!important; transition:none!important;
    }
    html[data-calm-view] body .heart-button .spark { display:none!important; }
    #littleTools #calmChoice { display:grid; gap:3px; text-align:left; font:inherit; background:var(--guide-light,#ecf4fb); margin:4px 0; }
    #littleTools #calmChoice small { font-size:12px; line-height:1.4; font-weight:400; color:#425370; }
    #littleTools #calmChoice[aria-pressed=true] { background:#e9f4ef; color:#184a3c; }
    #littleTools :is(button,a):focus-visible { outline:3px solid #a0722c; outline-offset:1px; }
    #littleTools { position:fixed; z-index:2147483002; left:14px; bottom:calc(15px + env(safe-area-inset-bottom,0px)); text-align:left; font:600 14px system-ui,sans-serif; }
    #littleTools button,#littleTools a { display:flex; align-items:center; gap:8px; font:inherit; min-height:44px; margin:0; padding:10px 15px; text-decoration:none; cursor:pointer; border:0; border-radius:15px; background:none; color:#263b55; }
    #littleTools #toolsButton { border-radius:30px; border:1px solid #fff9; background:#133956; color:white; box-shadow:0 5px 18px #1a153c33; }
    html[data-quiet-days="on"] #littleTools #toolsButton { color:#ffedbe; background:#43285f; }
    #littleTools #toolsPanel { width:206px; padding:7px; background:#fffdfb; border:1px solid #fff; border-radius:22px; box-shadow:0 10px 40px #1b113944; position:absolute; bottom:54px; max-height:65svh; overflow:auto; }
    #littleTools #toolsPanel > * { width:100%; box-sizing:border-box; }
    #littleTools #toolsPanel :is(a,button):hover { background:var(--accent-soft,#edf3fa); }
    #littleTools [hidden],html.has-tools body :is(#tokenBadge,#fidget-balls-toggle,#sticker-palette-btn) { display:none!important; }
    html.has-tools #sticker-palette.open { bottom:76px!important; top:auto!important; left:12px!important; max-height:65svh; overflow:auto; }
  `;
  document.head.appendChild(style);

  function setupTools() {
    if (!document.body || byId('littleTools') || byId('loginForm')) return;
    const dock = document.createElement('div');
    dock.id = 'littleTools';
    dock.innerHTML = '<button type="button" id="toolsButton" aria-controls="toolsPanel" aria-expanded="false"></button><div id="toolsPanel" hidden><button id="calmChoice" type="button" aria-pressed="false"><span>Calm view</span><small>Less motion and clutter, just on this device.</small></button><a href="apart.html" id="quietLink">☾ Quiet days</a><button type="button" data-tool="sticker-palette-btn">✧ Stickers</button><button type="button" data-tool="fidget-balls-toggle">Fidget balls</button><button type="button" data-tool="shared-music-toggle">♫ Music</button><a id="tokensLink" href="discoveries.html">Tokens</a></div>';
    document.body.appendChild(dock);
    const button = byId('toolsButton'), panel = byId('toolsPanel');
    function music() {
      try { return window.parent.document.getElementById('shared-music-toggle'); }
      catch { return null; }
    }
    function target(id) { return id === 'shared-music-toggle' ? music() : byId(id); }
    function refresh() {
      const on = root.dataset.quietDays === 'on';
      const calm = root.hasAttribute('data-calm-view');
      byId('calmChoice').setAttribute('aria-pressed',String(calm));
      byId('calmChoice').querySelector('span').textContent = calm ? '✓  Calm view · On' : 'Calm view · Off';
      button.textContent = on ? '☾  Tools' : '✦  Tools';
      button.setAttribute('aria-label', on ? 'Tools, quiet days on' : 'Tools');
      byId('quietLink').textContent = on ? '☾  Quiet days · On' : '☾  Quiet days';
      const token = byId('tokenBadge');
      byId('tokensLink').hidden = !token;
      if (token) byId('tokensLink').textContent = '✧  ' + token.textContent;
      for (const item of panel.querySelectorAll('[data-tool]')) {
        const control = target(item.dataset.tool);
        item.hidden = !control || (calm && item.dataset.tool !== 'shared-music-toggle');
        if (control && item.dataset.tool === 'fidget-balls-toggle') item.textContent = control.textContent;
      }
    }
    function close() { panel.hidden = true; button.setAttribute('aria-expanded','false'); }
    button.onclick = () => {
      if (!panel.hidden) return close();
      refresh();
      panel.hidden = false;
      button.setAttribute('aria-expanded','true');
    };
    byId('calmChoice').onclick = () => {
      const on = !root.hasAttribute('data-calm-view');
      applyCalm(on);
      try { localStorage.setItem(calmKey,on ? 'on' : 'off'); } catch { /* Use this page only. */ }
      refresh();
    };
    dock.addEventListener('focusout', event => {
      if (event.relatedTarget && !dock.contains(event.relatedTarget)) close();
    });
    panel.onclick = e => {
      const action = e.target.closest('[data-tool]');
      if (!action) return;
      close();
      button.focus({ preventScroll:true });
      target(action.dataset.tool)?.click();
    };
    document.addEventListener('pointerdown', e => { if (!dock.contains(e.target)) close(); });
    document.addEventListener('keydown', e => {
      if (e.key === 'Escape' && !panel.hidden) { close(); button.focus(); }
    });
    // Keep the player's own close button available whenever playback UI is open.
    if (window.parent !== window) {
      try {
        const outer = window.parent.document;
        const rule = outer.createElement('style');
        rule.textContent = '#shared-music-toggle[aria-expanded="false"] {display:none!important}';
        const mount = () => outer.head.appendChild(rule);
        mount();
        window.addEventListener('pagehide', () => rule.remove());
        window.addEventListener('pageshow', mount);
      } catch { /* A cross-origin frame keeps its own music button. */ }
    }
    root.classList.add('has-tools');
    document.addEventListener('quiet-change',refresh);
    refresh();
  }
  document.addEventListener('DOMContentLoaded',setupTools,{once:true});

  function setQuietDays(entries) {
    const now = new Date();
    const today = [now.getFullYear(),String(now.getMonth()+1).padStart(2,'0'),String(now.getDate()).padStart(2,'0')].join('-');
    root.dataset.quietDays = entries.some(e => e && e.from <= today && today <= e.until) ? 'on' : 'off';
    document.dispatchEvent(new CustomEvent('quiet-change',{detail:entries}));
  }
  let revision = 0;
  document.addEventListener('quiet-saved',e=>{ revision++; setQuietDays(e.detail); });
  async function refreshQuietDays() {
    const request = ++revision;
    try {
      const response = await fetch('/api/apart',{cache:'no-store'});
      if (!response.ok) return;
      const data = await response.json();
      if (request === revision && Array.isArray(data.entries)) {
        setQuietDays(data.entries);
        return data;
      }
    } catch { /* Retain the last known state when offline. */ }
  }
  window.initialQuietDays = refreshQuietDays();
  window.setInterval(refreshQuietDays,60000);
})();

// ---------- 3. Favicon ----------
(function () {
  if (!document.querySelector('link[rel~="icon"]')) {
    var fav = document.createElement('link');
    fav.rel = 'icon';
    fav.href = '/assets/images/favicon.svg';
    fav.type = 'image/svg+xml';
    document.head.appendChild(fav);
  }
})();

// ---------- 4. Top-level redirect into the shell ----------
// A content page opened on its own (not inside the shell iframe) sends
// the browser to the shell on the clean URL — no .html, so no 308 hop
// to the extensionless form. The shell and login pages are left alone.
(function () {
  if (window.top !== window.self) return;
  var rawName = location.pathname.split('/').filter(Boolean).pop() || 'index';
  var name = rawName.replace(/\.html$/i, '') || 'index';
  if (name === 'app-shell' || name === 'login') return;
  var page = name + location.search + location.hash;
  location.replace('/app-shell?page=' + encodeURIComponent(page));
})();

// ---------- 5. Service worker ----------
// Registered once, with no version query — the worker updates itself
// whenever sw.js bytes change, and the cache name is bumped when the
// precache list changes. Never unregister here: tearing the worker
// down on every load forces a full precache reinstall each time.
// (The shell registers it immediately; the guard registers on load for
// top-level page loads that reach here first.)
if ('serviceWorker' in navigator && window.top === window.self) {
  window.addEventListener('load', function () {
    navigator.serviceWorker.register('/sw.js').catch(function () {});
  });
}
