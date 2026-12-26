/* global self, caches, fetch, Request, URL, AbortController, setTimeout, clearTimeout, BUILD_ID, PRECACHE */
// BUILD_ID and PRECACHE are injected from the final Vite bundle.
const prefix = 'peoplehub-games-'
const cacheName = prefix + BUILD_ID
const files = new Set(PRECACHE)
const navigationTimeout = 4000

self.addEventListener('install', (event) => {
    event.waitUntil(
        caches.open(cacheName).then((cache) =>
            cache.addAll(
                PRECACHE.map(
                    (path) =>
                        new Request(path, {
                            cache: path.startsWith('/assets/') ? 'force-cache' : 'reload',
                        }),
                ),
            ),
        ),
    )
})

// Wait for old tabs to close before deleting their code-split chunks.
self.addEventListener('activate', (event) => {
    event.waitUntil(
        (async () => {
            const names = await caches.keys()
            await Promise.all(
                names
                    .filter((name) => name.startsWith(prefix) && name !== cacheName)
                    .map((name) => caches.delete(name)),
            )
            await self.clients.claim()
        })(),
    )
})

async function cached(request, path) {
    const cache = await caches.open(cacheName)
    return (await cache.match(path)) ?? fetch(request)
}

// Network first, but a stalled connection must not hold the page hostage.
async function navigate(request) {
    const abort = new AbortController()
    const timer = setTimeout(() => abort.abort(), navigationTimeout)
    try {
        return await fetch(request, { signal: abort.signal })
    } catch (error) {
        const cache = await caches.open(cacheName)
        const page = await cache.match('/index.html')
        if (page) return page
        throw error
    } finally {
        clearTimeout(timer)
    }
}

self.addEventListener('fetch', (event) => {
    const { request } = event
    const url = new URL(request.url)
    if (request.method !== 'GET' || url.origin !== self.location.origin) return
    if (request.mode === 'navigate') {
        if (!/^\/(index\.html|demo\/?|duo\/?|g\/[^/]+\/?)?$/.test(url.pathname)) return
        event.respondWith(navigate(request))
    } else if (files.has(url.pathname) && !url.search) {
        event.respondWith(cached(request, url.pathname))
    }
})
