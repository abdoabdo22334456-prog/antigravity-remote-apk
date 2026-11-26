package com.antigravity.remote

object NotificationBridgeScript {
    val BRIDGE_JS: String = """
        (function() {
            if (window.__agBridgeInstalled) return;
            window.__agBridgeInstalled = true;

            const native = window.AntigravityNative;
            if (!native) return;

            class BridgedNotification {
                constructor(title, options) {
                    const opts = options || {};
                    this.title = String(title || 'Antigravity Remote');
                    this.body = String(opts.body || '');
                    this.tag = String(opts.tag || '');
                    this.onclick = null;
                    this.onclose = null;
                    this.onerror = null;
                    this.onshow = null;
                    try {
                        native.onWebNotification(this.title, this.body, this.tag);
                    } catch (_) {}
                }
                static get permission() {
                    return 'granted';
                }
                static requestPermission(cb) {
                    if (typeof cb === 'function') {
                        try { cb('granted'); } catch (_) {}
                    }
                    return Promise.resolve('granted');
                }
                close() {
                    if (typeof this.onclose === 'function') {
                        try { this.onclose(); } catch (_) {}
                    }
                }
                addEventListener() {}
                removeEventListener() {}
            }

            try {
                Object.defineProperty(window, 'Notification', {
                    configurable: true,
                    writable: true,
                    value: BridgedNotification
                });
            } catch (_) {
                window.Notification = BridgedNotification;
            }

            // Polyfill navigator.permissions.query({ name: 'notifications' }) so web apps see granted status
            try {
                const grantedStatus = {
                    state: 'granted',
                    status: 'granted',
                    onchange: null,
                    addEventListener: function() {},
                    removeEventListener: function() {}
                };
                if (!navigator.permissions) {
                    Object.defineProperty(navigator, 'permissions', {
                        configurable: true,
                        value: {
                            query: function(desc) {
                                if (desc && desc.name === 'notifications') {
                                    return Promise.resolve(grantedStatus);
                                }
                                return Promise.resolve({ state: 'prompt', onchange: null, addEventListener: function() {}, removeEventListener: function() {} });
                            }
                        }
                    });
                } else if (typeof navigator.permissions.query === 'function') {
                    const origQuery = navigator.permissions.query.bind(navigator.permissions);
                    navigator.permissions.query = function(desc) {
                        if (desc && desc.name === 'notifications') {
                            return Promise.resolve(grantedStatus);
                        }
                        return origQuery(desc);
                    };
                }
            } catch (_) {}

            // Hook ServiceWorkerRegistration.prototype.showNotification when available
            try {
                if (typeof ServiceWorkerRegistration !== 'undefined' && ServiceWorkerRegistration.prototype) {
                    ServiceWorkerRegistration.prototype.showNotification = function(title, options) {
                        const opts = options || {};
                        try {
                            native.onWebNotification(
                                String(title || 'Antigravity Remote'),
                                String(opts.body || ''),
                                String(opts.tag || '')
                            );
                        } catch (_) {}
                        return Promise.resolve();
                    };
                }
            } catch (_) {}

            function attachTitleObserver() {
                let lastTitle = document.title || '';
                let debounceTimer = null;
                const titleEl = document.querySelector('title');
                const target = titleEl || document.head || document.documentElement;
                if (!target || typeof MutationObserver === 'undefined') return;

                const observer = new MutationObserver(() => {
                    const current = document.title || '';
                    if (current === lastTitle) return;
                    lastTitle = current;
                    clearTimeout(debounceTimer);
                    debounceTimer = setTimeout(() => {
                        if (/^\(\d+\)|approval|action|waiting|complete|done/i.test(current)) {
                            try {
                                native.onTitleAlert(current);
                            } catch (_) {}
                        }
                    }, 2000);
                });
                observer.observe(target, { childList: true, characterData: true, subtree: true });
            }

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', attachTitleObserver, { once: true });
            } else {
                attachTitleObserver();
            }
        })();
    """.trimIndent()
}
