const CACHE_PREFIX = 'benobat-pwa-';
const CACHE_NAME = CACHE_PREFIX + 'v2';
const OFFLINE_URL = '/offline.html';

self.addEventListener('install', (event) => {
    event.waitUntil(
        caches.open(CACHE_NAME)
            .then((cache) => cache.add(new Request(OFFLINE_URL, { cache: 'reload' })))
            .then(() => self.skipWaiting())
    );
});

self.addEventListener('activate', (event) => {
    event.waitUntil(
        caches.keys()
            .then((keys) => Promise.all(
                keys.filter((key) => key.startsWith(CACHE_PREFIX) && key !== CACHE_NAME)
                    .map((key) => caches.delete(key))
            ))
            .then(() => self.clients.claim())
    );
});

self.addEventListener('fetch', (event) => {
    const req = event.request;
    if (req.method !== 'GET' || req.mode !== 'navigate') return;

    const url = new URL(req.url);
    if (url.origin !== self.location.origin) return;

    if (
        url.pathname.startsWith('/api/') ||
        url.pathname.startsWith('/media/')
    ) {
        return;
    }

    event.respondWith(fetch(req).catch(async () =>
        (await caches.match(OFFLINE_URL, { cacheName: CACHE_NAME })) ?? Response.error()
    ));
});

self.addEventListener('push', (event) => {
    let payload = {
        title: 'به‌نوبت',
        body: 'اعلان جدیدی دارید.',
        url: '/appointments'
    };

    if (event.data) {
        try {
            const parsed = event.data.json();
            payload = {
                title: parsed.title || payload.title,
                body: parsed.body || payload.body,
                url: parsed.url || payload.url,
                tag: parsed.tag || 'benobat-notification'
            };
        } catch {
            payload.body = event.data.text() || payload.body;
        }
    }

    event.waitUntil(
        self.registration.showNotification(payload.title, {
            body: payload.body,
            icon: '/icons/icon-192.png',
            badge: '/icons/icon-192.png',
            dir: 'rtl',
            lang: 'fa',
            tag: payload.tag || 'benobat-notification',
            data: { url: payload.url }
        })
    );
});

self.addEventListener('notificationclick', (event) => {
    event.notification.close();
    event.waitUntil(openNotification(event.notification.data?.url));
});

async function openNotification(path) {
    let target = new URL('/appointments', self.location.origin);
    try {
        const requested = new URL(path || target.href, self.location.origin);
        if (requested.origin === self.location.origin) target = requested;
    } catch { }

    const clients = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    const existing = clients.find(client => client.url === target.href);
    if (existing) return existing.focus();
    return self.clients.openWindow(target.href);
}
