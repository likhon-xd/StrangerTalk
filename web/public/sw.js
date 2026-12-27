const CACHE_NAME = "strangertalk-shell-v1";
const scopeUrl = new URL(self.registration.scope);
const offlineUrl = new URL("offline.html", scopeUrl);
const shellAssets = [
  offlineUrl.href,
  new URL("manifest.webmanifest", scopeUrl).href,
  new URL("favicon.svg", scopeUrl).href,
  new URL("icons/icon-192.png", scopeUrl).href,
  new URL("icons/icon-512.png", scopeUrl).href,
  new URL("icons/icon-maskable-512.png", scopeUrl).href,
];

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME)
      .then((cache) => cache.addAll(shellAssets))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(
        keys.filter((key) => key.startsWith("strangertalk-shell-") && key !== CACHE_NAME)
          .map((key) => caches.delete(key)),
      ))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const requestUrl = new URL(request.url);
  if (request.method !== "GET" || requestUrl.origin !== scopeUrl.origin) return;
  if (!requestUrl.pathname.startsWith(scopeUrl.pathname)) return;

  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request).catch(async () => {
        const cachedOffline = await caches.match(offlineUrl.href);
        return cachedOffline ?? Response.error();
      }),
    );
    return;
  }

  const isBuildAsset = requestUrl.pathname.startsWith(new URL("assets/", scopeUrl).pathname);
  const isAppIcon = requestUrl.pathname.startsWith(new URL("icons/", scopeUrl).pathname);
  if (!isBuildAsset && !isAppIcon) return;
  event.respondWith(
    caches.open(CACHE_NAME).then(async (cache) => {
      const cached = await cache.match(request);
      if (cached) return cached;
      const response = await fetch(request);
      if (response.ok) await cache.put(request, response.clone());
      return response;
    }),
  );
});
