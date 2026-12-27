import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import vm from 'node:vm';

const source = (await readFile(new URL('./sw.js', import.meta.url), 'utf8'))
  .replace('__PRECACHE_URLS__', '["/index.html","/assets/app.js"]')
  .replace('__CACHE_VERSION__', 'test');
const origin = 'https://example.test';

function worker() {
  const handlers = new Map(), stores = new Map();
  const notifications = [];
  const key = request => new URL(typeof request === 'string' ? request : request.url, origin).href;
  const caches = {
    async open(name) {
      if (!stores.has(name)) stores.set(name, new Map());
      const store = stores.get(name);
      return {
        async put(request, response) { store.set(key(request), response.clone()); },
        async match(request) { return store.get(key(request))?.clone(); },
        async addAll(requests) { for (const request of requests) store.set(key(request), new Response('shell')); }
      };
    },
    async keys() { return [...stores.keys()]; },
    async delete(name) { return stores.delete(name); }
  };
  let online = true;
  const self = {
    location: { origin }, addEventListener: (type, handler) => handlers.set(type, handler),
    skipWaiting: async () => {}, clients: { claim: async () => {} },
    registration: { showNotification: async (title, options) => notifications.push({ title, options }) }
  };
  const fetch = async () => {
    if (!online) throw new TypeError('offline');
    return new Response('{"runs":12}', { headers: { 'Content-Type': 'application/json' } });
  };
  vm.runInNewContext(source, { self, caches, fetch, Request, Response, Headers, URL, AbortController, setTimeout, clearTimeout });
  return {
    notifications,
    async push(data) {
      let pending;
      handlers.get('push')({ data: { json: () => data }, waitUntil: promise => { pending = promise; } });
      await pending;
    },
    setOnline(value) { online = value; },
    async request(path, options) {
      let result;
      handlers.get('fetch')({
        request: new Request(origin + path, options),
        respondWith(promise) { result = promise; }
      });
      return result;
    }
  };
}

test('public scorecard is network-first with a dated offline fallback', async () => {
  const sw = worker();
  assert.equal((await sw.request('/api/matches/demo/scorecard')).status, 200);
  sw.setOnline(false);
  const saved = await sw.request('/api/matches/demo/scorecard');
  assert.equal(saved.headers.get('X-Krikbuzz-Offline'), 'true');
  assert.ok(Date.parse(saved.headers.get('X-Krikbuzz-Cached-At')));
  assert.deepEqual(await saved.json(), { runs: 12 });
});

test('wicket push displays a notification with a stable tag', async () => {
  const sw = worker();
  await sw.push({ title: 'Wicket!', body: 'A wicket fell.', matchId: 'demo', seq: 42 });
  assert.equal(sw.notifications[0].title, 'Wicket!');
  assert.equal(sw.notifications[0].options.tag, 'wicket-demo-42');
  await sw.push({ title: 'Invalid' });
  assert.equal(sw.notifications.length, 1);
});

test('private endpoints and authenticated requests bypass the worker cache', async () => {
  const sw = worker();
  for (const path of ['/api/auth/login', '/api/matches/demo/chat', '/api/matches/demo/ask',
    '/api/matches/demo/predictions']) assert.equal(await sw.request(path), undefined);
  assert.equal(await sw.request('/api/matches/demo', { headers: { Authorization: 'Bearer test' } }), undefined);
  assert.equal(await sw.request('/api/matches/demo/scorecard', { method: 'POST' }), undefined);
});
