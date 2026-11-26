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
                close() {}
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

            let lastTitle = document.title || '';
            let debounceTimer = null;
            const titleEl = document.querySelector('title');
            if (titleEl && typeof MutationObserver !== 'undefined') {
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
                observer.observe(titleEl, { childList: true, characterData: true, subtree: true });
            }
        })();
    """.trimIndent()
}
