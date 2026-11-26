package com.antigravity.remote

object NotificationBridgeScript {
    val BRIDGE_JS: String = """
        (function() {
            if (window.__agBridgeInstalled) return;
            window.__agBridgeInstalled = true;

            const native = window.AntigravityNative;
            if (!native) return;

            function resolveAlertUrl(opts) {
                try {
                    if (opts && opts.data && typeof opts.data.url === 'string' && opts.data.url.trim()) {
                        return new URL(opts.data.url, window.location.href).href;
                    }
                } catch (_) {}
                return window.location.href || '';
            }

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
                        native.onWebNotification(this.title, this.body, this.tag, resolveAlertUrl(opts));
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

            try {
                if (typeof ServiceWorkerRegistration !== 'undefined' && ServiceWorkerRegistration.prototype) {
                    ServiceWorkerRegistration.prototype.showNotification = function(title, options) {
                        const opts = options || {};
                        try {
                            native.onWebNotification(
                                String(title || 'Antigravity Remote'),
                                String(opts.body || ''),
                                String(opts.tag || ''),
                                resolveAlertUrl(opts)
                            );
                        } catch (_) {}
                        return Promise.resolve();
                    };
                }
            } catch (_) {}

            // Audio chime hook for in-page notification sounds
            try {
                if (typeof HTMLAudioElement !== 'undefined' && HTMLAudioElement.prototype && typeof HTMLAudioElement.prototype.play === 'function') {
                    const origPlay = HTMLAudioElement.prototype.play;
                    let lastAudioMs = 0;
                    HTMLAudioElement.prototype.play = function() {
                        const now = Date.now();
                        if (now - lastAudioMs > 10000) {
                            lastAudioMs = now;
                            try {
                                native.onDomAlert('Antigravity Remote', 'تنبيه جديد من الـ Agent', 'audio_chime', window.location.href || '');
                            } catch (_) {}
                        }
                        return origPlay.apply(this, arguments);
                    };
                }
            } catch (_) {}

            function startObservers() {
                let lastTitle = document.title || '';
                let titleTimer = null;
                const titleEl = document.querySelector('title') || document.head;
                if (titleEl && typeof MutationObserver !== 'undefined') {
                    const titleObs = new MutationObserver(() => {
                        const current = document.title || '';
                        if (current === lastTitle) return;
                        lastTitle = current;
                        clearTimeout(titleTimer);
                        titleTimer = setTimeout(() => {
                            if (/^\(\d+\)|approval|action|waiting|complete|done/i.test(current)) {
                                try {
                                    native.onTitleAlert(current, window.location.href || '');
                                } catch (_) {}
                            }
                        }, 2000);
                    });
                    titleObs.observe(titleEl, { childList: true, characterData: true, subtree: true });
                }

                const body = document.body || document.documentElement;
                if (!body || typeof MutationObserver === 'undefined') return;

                const approvalRegex = /^(approve|allow|accept|proceed|run command|confirm|reject|deny|موافقة|سماح)$/i;
                const approvalContainsRegex = /(approve|allow|run command|proceed with|needs your approval|waiting for approval)/i;
                const busyRegex = /^(stop|cancel|abort|إيقاف|إلغاء)$/i;

                let lastApprovalSig = '';
                let lastApprovalMs = 0;
                let wasBusy = false;
                let busyStartTextLen = 0;
                let idleTimer = null;
                let scanTimer = null;

                function isVisible(el) {
                    if (!el) return false;
                    const style = window.getComputedStyle(el);
                    if (style.display === 'none' || style.visibility === 'hidden' || style.opacity === '0') return false;
                    const rect = el.getBoundingClientRect();
                    return rect.width > 0 && rect.height > 0;
                }

                function inspectAgentDom() {
                    const buttons = document.querySelectorAll('button, [role="button"]');
                    let isBusyNow = !!document.querySelector('[aria-busy="true"], [role="progressbar"]');
                    let approvalText = '';

                    for (let i = 0; i < buttons.length; i++) {
                        const btn = buttons[i];
                        if (!isVisible(btn)) continue;
                        const label = (btn.innerText || btn.textContent || btn.getAttribute('aria-label') || '').trim();
                        if (!label || label.length > 60) continue;

                        if (busyRegex.test(label)) {
                            isBusyNow = true;
                        }
                        if (!approvalText && (approvalRegex.test(label) || approvalContainsRegex.test(label))) {
                            const container = btn.closest('section, article, div[class], form') || btn.parentElement;
                            const snippet = container ? (container.innerText || '').replace(/\s+/g, ' ').trim().slice(0, 140) : label;
                            approvalText = label + ' :: ' + snippet;
                        }
                    }

                    const now = Date.now();
                    if (approvalText) {
                        if (approvalText !== lastApprovalSig || (now - lastApprovalMs) > 20000) {
                            lastApprovalSig = approvalText;
                            lastApprovalMs = now;
                            const bodyMsg = approvalText.split(' :: ')[1] || approvalText;
                            try {
                                native.onDomAlert('Antigravity: مطلوب موافقتك', bodyMsg, 'dom_approval', window.location.href || '');
                            } catch (_) {}
                        }
                    }

                    const curLen = (document.body && document.body.innerText) ? document.body.innerText.length : 0;
                    if (isBusyNow) {
                        if (!wasBusy) {
                            wasBusy = true;
                            busyStartTextLen = curLen;
                        }
                        clearTimeout(idleTimer);
                        idleTimer = null;
                    } else if (wasBusy && !idleTimer) {
                        idleTimer = setTimeout(() => {
                            wasBusy = false;
                            idleTimer = null;
                            const endLen = (document.body && document.body.innerText) ? document.body.innerText.length : 0;
                            if (Math.abs(endLen - busyStartTextLen) > 12) {
                                try {
                                    native.onDomAlert('Antigravity: المهمة خلصت', 'الـ Agent أنهى الخطوة الحالية وجاهز للمتابعة', 'dom_complete', window.location.href || '');
                                } catch (_) {}
                            }
                        }, 2500);
                    }
                }

                const domObs = new MutationObserver(() => {
                    if (scanTimer) return;
                    scanTimer = setTimeout(() => {
                        scanTimer = null;
                        try { inspectAgentDom(); } catch (_) {}
                    }, 1200);
                });
                domObs.observe(body, { childList: true, subtree: true, attributes: true, attributeFilter: ['aria-busy', 'disabled', 'class'] });
            }

            if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', startObservers, { once: true });
            } else {
                startObservers();
            }
        })();
    """.trimIndent()

    private fun escapeJsString(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\'' -> sb.append("\\'")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun buildOpenChatScript(conversationId: String?, chatTitle: String?): String {
        val cid = escapeJsString(conversationId.orEmpty().trim())
        val title = escapeJsString(chatTitle.orEmpty().trim())
        return """
            (function() {
                var cid = "$cid";
                var chatTitle = "$title";
                if (!cid && !chatTitle) return;
                if (cid && window.location.href && window.location.href.indexOf(cid) !== -1) return;

                function norm(s) {
                    return (s || '').replace(/\s+/g, ' ').trim().toLowerCase();
                }

                function isVisible(el) {
                    if (!el) return false;
                    var r = el.getBoundingClientRect();
                    return r.width > 0 && r.height > 0;
                }

                function tryFindAndClick() {
                    if (cid) {
                        var byId = document.querySelector(
                            'a[href*="' + cid + '"], [data-conversation-id="' + cid + '"], [data-id="' + cid + '"]'
                        );
                        if (byId) {
                            byId.click();
                            return true;
                        }
                    }

                    var target = norm(chatTitle);
                    if (target) {
                        var nodes = document.querySelectorAll('a, button, [role="button"], [role="listitem"], [role="option"], li');
                        var best = null;
                        for (var i = 0; i < nodes.length; i++) {
                            var el = nodes[i];
                            if (!isVisible(el)) continue;
                            var txt = norm(el.innerText || el.textContent);
                            if (!txt || txt.length > target.length + 40) continue;
                            if (txt === target) {
                                el.click();
                                return true;
                            }
                            if (!best && target.length >= 10 && (txt.indexOf(target) === 0 || target.indexOf(txt) === 0)) {
                                best = el;
                            }
                        }
                        if (best) {
                            best.click();
                            return true;
                        }
                    }
                    return false;
                }

                if (tryFindAndClick()) return;

                var openedDrawer = false;
                var drawerBtn = document.querySelector(
                    'button[aria-label*="menu" i], button[aria-label*="sidebar" i], button[aria-label*="chat" i], button[aria-label*="history" i], button[aria-label*="drawer" i], button[aria-label*="navigation" i]'
                );
                if (drawerBtn && isVisible(drawerBtn)) {
                    drawerBtn.click();
                    openedDrawer = true;
                }

                var attempts = 0;
                var timer = setInterval(function() {
                    attempts++;
                    if (tryFindAndClick() || attempts >= 12) {
                        clearInterval(timer);
                    } else if (!openedDrawer && attempts === 2) {
                        var btn = document.querySelector(
                            'button[aria-label*="menu" i], button[aria-label*="sidebar" i], button[aria-label*="chat" i], button[aria-label*="history" i], button[aria-label*="drawer" i], button[aria-label*="navigation" i]'
                        );
                        if (btn && isVisible(btn)) {
                            btn.click();
                            openedDrawer = true;
                        }
                    }
                }, 600);
            })();
        """.trimIndent()
    }
}
