(() => {
    const INSTALL_DISMISS_KEY = 'benobat-ios-install-dismissed-v1';

    function isIosDevice() {
        if (typeof navigator === 'undefined') return false;
        return /iPad|iPhone|iPod/.test(navigator.userAgent) ||
            (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1);
    }

    function isStandaloneMode() {
        if (typeof window === 'undefined') return false;
        return (window.matchMedia && window.matchMedia('(display-mode: standalone)').matches) ||
            window.navigator.standalone === true;
    }

    let installDismissed = false;
    try {
        installDismissed = localStorage.getItem(INSTALL_DISMISS_KEY) === 'true';
    } catch { }

    function updateDeviceAttributes() {
        const ios = isIosDevice();
        const standalone = isStandaloneMode();
        const root = document.documentElement;
        root.classList.toggle('is-ios', ios);
        root.classList.toggle('is-standalone', standalone);
        root.toggleAttribute('data-show-ios-install', ios && !standalone && !installDismissed);
    }

    updateDeviceAttributes();

    let workerRegistration;
    function registerWorker() {
        return workerRegistration ??= navigator.serviceWorker.register('/sw.js', { scope: '/' }).catch(error => {
            workerRegistration = null;
            throw error;
        });
    }

    if ('serviceWorker' in navigator) {
        const register = () => registerWorker().catch(() => {});
        if (document.readyState === 'complete') register();
        else window.addEventListener('load', register, { once: true });
    }

    // iOS Safari & standalone PWA suspend WebSockets when backgrounded.
    // Reconnect Blazor Server cleanly (or reload if the circuit expired) on resume.
    let reconnectAttemptInFlight = false;
    async function ensureBlazorConnected() {
        if (reconnectAttemptInFlight || !navigator.onLine || document.visibilityState !== 'visible') return;
        const modal = document.getElementById('components-reconnect-modal');
        if (modal?.classList.contains('components-reconnect-rejected')) {
            window.location.reload();
            return;
        }
        if (!modal?.classList.contains('components-reconnect-failed') || typeof window.Blazor?.reconnect !== 'function') return;

        reconnectAttemptInFlight = true;
        try {
            const ok = await window.Blazor.reconnect();
            if (!ok) window.location.reload();
        } catch {
            // A network error can be transient. Keep the current page and retry when online.
        } finally {
            reconnectAttemptInFlight = false;
        }
    }

    document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'visible') {
            setTimeout(ensureBlazorConnected, 250);
        }
    });
    window.addEventListener('pageshow', (event) => {
        if (event.persisted) {
            setTimeout(ensureBlazorConnected, 150);
        }
    });
    window.addEventListener('online', () => {
        setTimeout(ensureBlazorConnected, 250);
    });

    function urlBase64ToUint8Array(base64String) {
        const padding = '='.repeat((4 - (base64String.length % 4)) % 4);
        const base64 = (base64String + padding).replace(/-/g, '+').replace(/_/g, '/');
        const rawData = atob(base64);
        const outputArray = new Uint8Array(rawData.length);
        for (let i = 0; i < rawData.length; ++i) {
            outputArray[i] = rawData.charCodeAt(i);
        }
        return outputArray;
    }

    let pushRegistration;
    let applicationServerKey;
    const subscriptionActions = new WeakMap();

    function postSubscription(action, body) {
        return fetch('/api/v1/webpush/' + action, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            credentials: 'same-origin',
            redirect: 'error',
            body: JSON.stringify(body)
        });
    }

    async function enablePush() {
        try {
            // Call subscribe before awaiting anything so WebKit sees the button's activation.
            const sub = await pushRegistration.pushManager.subscribe({
                userVisibleOnly: true,
                applicationServerKey
            });
            const { endpoint, keys } = sub.toJSON();
            const response = await postSubscription('subscribe', { endpoint, p256dh: keys.p256dh, auth: keys.auth });
            return { ok: response.ok };
        } catch {
            return { ok: false, reason: Notification.permission === 'denied' ? 'denied' : 'error' };
        }
    }

    document.addEventListener('click', event => {
        if (event.target.closest?.('[data-ios-install-dismiss]')) {
            installDismissed = true;
            updateDeviceAttributes();
            try {
                localStorage.setItem(INSTALL_DISMISS_KEY, 'true');
            } catch { }
            return;
        }
        const button = event.target.closest?.('[data-web-push-enable]');
        if (button && !button.disabled && !subscriptionActions.has(button) && pushRegistration && applicationServerKey) {
            const action = enablePush();
            subscriptionActions.set(button, action);
            // Allow retries and release the promise even if the Blazor circuit was disconnected.
            setTimeout(() => {
                if (subscriptionActions.get(button) === action) subscriptionActions.delete(button);
            }, 60000);
        }
    }, true);

    window.beNobatPwa = {
        updateDeviceAttributes,
        getPushState: async () => {
            const requiresStandalone = isIosDevice() && !isStandaloneMode();
            const state = { supported: false, subscribed: false, requiresStandalone };
            if (requiresStandalone || !('Notification' in window) || !('serviceWorker' in navigator) || !('PushManager' in window)) return state;

            let timeout;
            try {
                const deadline = new Promise((_, reject) => {
                    timeout = setTimeout(() => reject(new Error('Web Push initialization timed out')), 8000);
                });
                return await Promise.race([initializePush(state), deadline]);
            } catch {
                return { ...state, failed: true };
            } finally {
                clearTimeout(timeout);
            }
        },
        subscribePush: async (button) => {
            const action = subscriptionActions.get(button);
            if (!action) return { ok: false };
            try {
                return await action;
            } finally {
                subscriptionActions.delete(button);
            }
        },
        unsubscribePush: async () => {
            if (!pushRegistration) return { ok: false };
            const sub = await pushRegistration.pushManager.getSubscription();
            if (!sub) return { ok: true };
            const response = await postSubscription('unsubscribe', { endpoint: sub.endpoint });
            if (!response.ok) return { ok: false };
            // The server has stopped delivery. Keep a reusable browser subscription if cleanup fails.
            await sub.unsubscribe().catch(() => {});
            return { ok: true };
        }
    };

    async function initializePush(state) {
        await registerWorker();
        const reg = await navigator.serviceWorker.ready;
        const [response, sub] = await Promise.all([
            fetch('/api/v1/webpush/public-key', { redirect: 'error' }),
            reg.pushManager.getSubscription()
        ]);
        if (!response.ok) throw new Error('Web Push key unavailable');
        const { publicKey } = await response.json();
        let subscribed = false;
        if (sub) {
            const status = await postSubscription('status', { endpoint: sub.endpoint });
            if (!status.ok) throw new Error('Web Push status unavailable');
            ({ subscribed } = await status.json());
        }
        applicationServerKey = urlBase64ToUint8Array(publicKey);
        pushRegistration = reg;
        return { ...state, supported: true, subscribed };
    }
})();
