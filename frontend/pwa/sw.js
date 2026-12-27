/* Vite replaces these placeholders with the complete build asset list and version. */
const VERSION = '__CACHE_VERSION__';
const SHELL = 'krikbuzz-shell-' + VERSION;
const PUBLIC = 'krikbuzz-score-v1';
const PRECACHE = __PRECACHE_URLS__;

self.addEventListener('install', event => {
  event.waitUntil((async () => {
    const cache = await caches.open(SHELL);
    await cache.addAll(PRECACHE.map(url => new Request(url, { cache: 'reload' })));
    // Prime the public data cache even on the first visit, before this worker
    // controls the page. A temporary API failure must not prevent shell install.
    await Promise.all(['/api/matches/demo', '/api/matches/demo/scorecard'].map(url =>
      scoreNetworkFirst(new Request(new URL(url, self.location.origin))).catch(() => {})));
    await self.skipWaiting();
  })());
});

self.addEventListener('activate', event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(key =>
      key.startsWith('krikbuzz-shell-') && key !== SHELL
    ).map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

function publicScore(url) {
  return /^\/api\/matches\/[^/]+(?:\/scorecard)?$/.test(url.pathname) && !url.search;
}

async function scoreNetworkFirst(request) {
  const cache = await caches.open(PUBLIC);
  try {
    // Scorecards are public. Never send credentials when populating this cache.
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 5000);
    let response;
    try {
      response = await fetch(new Request(request, {
        credentials: 'omit', cache: 'no-store', signal: controller.signal
      }));
    } finally { clearTimeout(timer); }
    if (response.status >= 500) {
      const saved = await cache.match(request);
      if (saved) return offlineResponse(saved);
    }
    if (response.ok && response.headers.get('content-type')?.includes('application/json')) {
      const headers = new Headers(response.headers);
      headers.set('X-Krikbuzz-Cached-At', new Date().toISOString());
      const stored = new Response(await response.clone().arrayBuffer(), {
        status: response.status, statusText: response.statusText, headers
      });
      await cache.put(request, stored).catch(() => {});
    }
    return response;
  } catch {
    const saved = await cache.match(request);
    if (!saved) return new Response(JSON.stringify({ error: 'OFFLINE' }), {
      status: 503, headers: { 'Content-Type': 'application/json' }
    });
    return offlineResponse(saved);
  }
}

async function offlineResponse(saved) {
  const headers = new Headers(saved.headers);
  headers.set('X-Krikbuzz-Offline', 'true');
  return new Response(await saved.arrayBuffer(), { status: saved.status, headers });
}

self.addEventListener('fetch', event => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== 'GET' || url.origin !== self.location.origin) return;
  // Only these public scorecard URLs are eligible. All other API requests pass through.
  if (publicScore(url) && !request.headers.has('Authorization')) {
    event.respondWith(scoreNetworkFirst(request));
    return;
  }
  if (url.pathname.startsWith('/api/') || url.pathname === '/ws') return;
  if (request.mode === 'navigate' && (url.pathname === '/' || url.pathname === '/index.html')) {
    event.respondWith((async () => {
      try { return await fetch(request); }
      catch { return (await (await caches.open(SHELL)).match('/index.html')) || Response.error(); }
    })());
    return;
  }
  if (PRECACHE.includes(url.pathname) && !url.search) {
    event.respondWith((async () => (await (await caches.open(SHELL)).match(url.pathname)) || fetch(request))());
  }
});

self.addEventListener('push', event => {
  let data;
  try { data = event.data?.json(); } catch { return; }
  if (!data || typeof data.title !== 'string' || !Number.isSafeInteger(data.seq)) return;
  event.waitUntil(self.registration.showNotification(data.title, {
    body: typeof data.body === 'string' ? data.body : 'A wicket fell.',
    icon: '/icon-192.png', tag: 'wicket-' + data.matchId + '-' + data.seq,
    data: { url: '/' }
  }));
});
self.addEventListener('notificationclick', event => {
  event.notification.close();
  event.waitUntil((async () => {
    const windows = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    const existing = windows.find(client => new URL(client.url).origin === self.location.origin);
    if (existing) return existing.focus();
    return self.clients.openWindow('/');
  })());
});
