/* Offline support: the app shell is cached; data.json is always fetched fresh
   when online and falls back to the last copy when offline. */
const CACHE = "briefing-v4";
const SHELL = ["./", "index.html", "manifest.json", "icon-192.png", "icon-512.png"];

self.addEventListener("install", e => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener("activate", e => {
  e.waitUntil(caches.keys()
    .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
    .then(() => self.clients.claim()));
});

self.addEventListener("fetch", e => {
  const req = e.request;
  if (req.method !== "GET") return;
  const url = new URL(req.url);

  // Same-origin pages and data: network first, cache as fallback.
  if (url.origin === location.origin) {
    const key = url.pathname.endsWith("data.json") ? "data.json" : req;
    e.respondWith(
      fetch(req, { cache: "no-cache" }).then(res => {
        if (res.ok) { const copy = res.clone(); caches.open(CACHE).then(c => c.put(key, copy)); }
        return res;
      }).catch(() => caches.match(key).then(r => {
        if (!r) return caches.match("index.html");
        // mark cached answers so the app can say it is offline
        const h = new Headers(r.headers); h.set("X-From-Cache", "1");
        return r.blob().then(b => new Response(b, { status: 200, headers: h }));
      }))
    );
    return;
  }

  // Google Fonts: cache first.
  if (url.hostname.endsWith("fonts.googleapis.com") || url.hostname.endsWith("fonts.gstatic.com")) {
    e.respondWith(caches.match(req).then(hit => hit || fetch(req).then(res => {
      const copy = res.clone(); caches.open(CACHE).then(c => c.put(req, copy)); return res;
    })));
  }
});
