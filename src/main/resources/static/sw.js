const cacheName = 'weygo-public-v3'
const assets = ['/offline.html', '/css/weygo.css', '/images/weygo.svg',
    '/images/icon-180.png', '/images/icon-192.png', '/images/icon-512.png', '/pwa.js']

self.addEventListener('install', event => {
    event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(assets)))
})

self.addEventListener('activate', event => {
    event.waitUntil((async () => {
        for (const name of await caches.keys()) {
            if (name.startsWith('weygo-public-') && name !== cacheName) await caches.delete(name)
        }
        await self.clients.claim()
    })())
})

// Never persist session pages, API calls, map tiles or form submissions.
self.addEventListener('fetch', event => {
    const request = event.request
    const url = new URL(request.url)
    if (request.method !== 'GET' || url.origin !== self.location.origin || url.pathname.startsWith('/api/')) return
    if (request.mode === 'navigate') {
        event.respondWith(fetch(request).catch(() => caches.match('/offline.html', {cacheName})))
    } else if (!url.search && assets.includes(url.pathname)) {
        event.respondWith(fetch(request).catch(() => caches.match(request, {cacheName})))
    }
})
