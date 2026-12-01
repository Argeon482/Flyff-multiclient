package com.example.engine

object BrowserGovernorScript {

    fun buildDocumentStartScript(
        slotIndex: Int,
        tickIntervalMs: Long,
        resolutionScale: Float,
        skipDraw: Boolean,
        isBackground: Boolean,
        headlessDetached: Boolean,
        coalesceTimers: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean,
        fallbackViewportWidth: Int,
        fallbackViewportHeight: Int
    ): String = """
        (function() {
            if (window.__sessionDeckInstalled) {
                if (typeof window.__sessionDeckUpdateConfig === 'function') {
                    window.__sessionDeckUpdateConfig($tickIntervalMs, $resolutionScale, $skipDraw, $isBackground, $headlessDetached, $coalesceTimers, $muted, $spoofVisibility);
                }
                return;
            }
            window.__sessionDeckInstalled = true;

            var origDpr = window.devicePixelRatio || 1;
            var spoofW = Math.max(360, $fallbackViewportWidth);
            var spoofH = Math.max(640, $fallbackViewportHeight);

            var cfg = {
                slotId: $slotIndex,
                tickIntervalMs: $tickIntervalMs,
                resScale: $resolutionScale,
                skipDraw: $skipDraw,
                isBackground: $isBackground,
                headlessDetached: $headlessDetached,
                coalesceTimers: $coalesceTimers,
                muted: $muted,
                spoofVisibility: $spoofVisibility
            };
            window.__sessionDeckConfig = cfg;

            var nativeSetTimeout = window.setTimeout.bind(window);
            var nativeClearTimeout = window.clearTimeout.bind(window);
            var nativeSetInterval = window.setInterval.bind(window);

            // Capture original viewport getters so active viewing is 100% real and untouched
            var origInnerW = Object.getOwnPropertyDescriptor(window, 'innerWidth');
            var origInnerH = Object.getOwnPropertyDescriptor(window, 'innerHeight');
            var origOuterW = Object.getOwnPropertyDescriptor(window, 'outerWidth');
            var origOuterH = Object.getOwnPropertyDescriptor(window, 'outerHeight');
            var origClientW = Object.getOwnPropertyDescriptor(Element.prototype, 'clientWidth');
            var origClientH = Object.getOwnPropertyDescriptor(Element.prototype, 'clientHeight');

            function readRealW() {
                try {
                    var w = origInnerW && origInnerW.get ? origInnerW.get.call(window) : 0;
                    if (w > 100) { spoofW = w; return w; }
                } catch (e) {}
                return spoofW;
            }

            function readRealH() {
                try {
                    var h = origInnerH && origInnerH.get ? origInnerH.get.call(window) : 0;
                    if (h > 100) { spoofH = h; return h; }
                } catch (e) {}
                return spoofH;
            }

            function snapshotViewportIfReal() {
                readRealW();
                readRealH();
            }

            // 1. Dynamic devicePixelRatio:
            // CRITICAL: ALWAYS return true native origDpr when viewing so login UI is 100% normal & clickable!
            // Only downscale DPR when tab is in the background!
            try {
                Object.defineProperty(window, 'devicePixelRatio', {
                    configurable: true,
                    get: function() {
                        if (!cfg.isBackground) return origDpr;
                        if (cfg.resScale >= 0.99) return origDpr;
                        return Math.max(0.5, Math.min(origDpr, origDpr * cfg.resScale));
                    }
                });
            } catch (e) {}

            // 2. Full Viewport & Canvas Dimension Spoofing when Headless Detached
            // Prevents the game from ever seeing 0x0 dimensions when Android removes the WebView surface!
            try {
                Object.defineProperty(window, 'innerWidth', {
                    configurable: true,
                    get: function() {
                        if (cfg.isBackground && cfg.headlessDetached) return spoofW;
                        return readRealW();
                    }
                });
                Object.defineProperty(window, 'innerHeight', {
                    configurable: true,
                    get: function() {
                        if (cfg.isBackground && cfg.headlessDetached) return spoofH;
                        return readRealH();
                    }
                });
                Object.defineProperty(window, 'outerWidth', {
                    configurable: true,
                    get: function() {
                        if (cfg.isBackground && cfg.headlessDetached) return spoofW;
                        var w = origOuterW && origOuterW.get ? origOuterW.get.call(window) : 0;
                        return w > 100 ? w : spoofW;
                    }
                });
                Object.defineProperty(window, 'outerHeight', {
                    configurable: true,
                    get: function() {
                        if (cfg.isBackground && cfg.headlessDetached) return spoofH;
                        var h = origOuterH && origOuterH.get ? origOuterH.get.call(window) : 0;
                        return h > 100 ? h : spoofH;
                    }
                });

                if (origClientW && origClientW.get) {
                    Object.defineProperty(Element.prototype, 'clientWidth', {
                        configurable: true,
                        get: function() {
                            var real = origClientW.get.call(this);
                            if (cfg.isBackground && cfg.headlessDetached && real === 0 && (this === document.documentElement || this === document.body || this.tagName === 'CANVAS')) {
                                return spoofW;
                            }
                            return real;
                        }
                    });
                }
                if (origClientH && origClientH.get) {
                    Object.defineProperty(Element.prototype, 'clientHeight', {
                        configurable: true,
                        get: function() {
                            var real = origClientH.get.call(this);
                            if (cfg.isBackground && cfg.headlessDetached && real === 0 && (this === document.documentElement || this === document.body || this.tagName === 'CANVAS')) {
                                return spoofH;
                            }
                            return real;
                        }
                    });
                }

                var origGetRect = Element.prototype.getBoundingClientRect;
                Element.prototype.getBoundingClientRect = function() {
                    var rect = origGetRect.call(this);
                    if (cfg.isBackground && cfg.headlessDetached && rect.width === 0 && rect.height === 0 && (this.tagName === 'CANVAS' || this === document.documentElement || this === document.body)) {
                        return {
                            x: 0, y: 0, top: 0, left: 0,
                            right: spoofW, bottom: spoofH,
                            width: spoofW, height: spoofH,
                            toJSON: function() { return this; }
                        };
                    }
                    return rect;
                };
            } catch (e) {}

            // 3. Shield ResizeObserver while detached so game engine never reacts to 0x0 surface teardown
            try {
                if (typeof window.ResizeObserver === 'function') {
                    var OrigResizeObserver = window.ResizeObserver;
                    window.ResizeObserver = function(callback) {
                        return new OrigResizeObserver(function(entries, observer) {
                            if (cfg.isBackground && cfg.headlessDetached) return;
                            return callback(entries, observer);
                        });
                    };
                    window.ResizeObserver.prototype = OrigResizeObserver.prototype;
                }
            } catch (e) {}

            // 4. Force low-power & no-MSAA WebGL context + shield webglcontextlost while detached
            try {
                var origGetContext = HTMLCanvasElement.prototype.getContext;
                HTMLCanvasElement.prototype.getContext = function(type, attrs) {
                    var t = String(type || '').toLowerCase();
                    if (t === 'webgl' || t === 'webgl2' || t === 'experimental-webgl') {
                        var patched = {};
                        if (attrs && typeof attrs === 'object') {
                            for (var k in attrs) {
                                if (Object.prototype.hasOwnProperty.call(attrs, k)) {
                                    patched[k] = attrs[k];
                                }
                            }
                        }
                        patched.antialias = false;
                        patched.powerPreference = 'low-power';
                        patched.preserveDrawingBuffer = false;
                        patched.desynchronized = false;

                        if (!this.__sdContextShielded) {
                            this.__sdContextShielded = true;
                            this.addEventListener('webglcontextlost', function(ev) {
                                if (cfg.isBackground || cfg.headlessDetached) {
                                    try { ev.preventDefault(); } catch (e) {}
                                    try { ev.stopImmediatePropagation(); } catch (e) {}
                                }
                            }, true);
                        }
                        return origGetContext.call(this, type, patched);
                    }
                    return origGetContext.call(this, type, attrs);
                };
            } catch (e) {}

            // 5. Anti-idle Page Visibility & Focus Spoof + Background Resize Suppression
            try {
                var origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'hidden');
                var origVisDesc = Object.getOwnPropertyDescriptor(Document.prototype, 'visibilityState');
                var origHasFocus = document.hasFocus ? document.hasFocus.bind(document) : function() { return true; };

                Object.defineProperty(document, 'hidden', {
                    configurable: true,
                    get: function() {
                        if (cfg.spoofVisibility) return false;
                        return origHiddenDesc && origHiddenDesc.get ? origHiddenDesc.get.call(document) : false;
                    }
                });
                Object.defineProperty(document, 'webkitHidden', {
                    configurable: true,
                    get: function() {
                        if (cfg.spoofVisibility) return false;
                        return origHiddenDesc && origHiddenDesc.get ? origHiddenDesc.get.call(document) : false;
                    }
                });
                Object.defineProperty(document, 'visibilityState', {
                    configurable: true,
                    get: function() {
                        if (cfg.spoofVisibility) return 'visible';
                        return origVisDesc && origVisDesc.get ? origVisDesc.get.call(document) : 'visible';
                    }
                });
                Object.defineProperty(document, 'webkitVisibilityState', {
                    configurable: true,
                    get: function() {
                        if (cfg.spoofVisibility) return 'visible';
                        return origVisDesc && origVisDesc.get ? origVisDesc.get.call(document) : 'visible';
                    }
                });
                document.hasFocus = function() {
                    return cfg.spoofVisibility ? true : origHasFocus();
                };
            } catch (e) {}

            var blockedAlways = {
                'visibilitychange': true,
                'webkitvisibilitychange': true,
                'pagehide': true,
                'blur': true,
                'freeze': true
            };

            function wrapAddEventListener(target) {
                if (!target || !target.addEventListener) return;
                var origAdd = target.addEventListener;
                target.addEventListener = function(type, listener, options) {
                    var lower = String(type).toLowerCase();
                    if (cfg.spoofVisibility && blockedAlways[lower]) {
                        return;
                    }
                    if (lower === 'resize' && typeof listener === 'function') {
                        var wrappedResize = function(ev) {
                            if (cfg.isBackground && cfg.headlessDetached) return;
                            return listener.call(this, ev);
                        };
                        return origAdd.call(this, type, wrappedResize, options);
                    }
                    return origAdd.call(this, type, listener, options);
                };
            }
            wrapAddEventListener(document);
            wrapAddEventListener(window);

            // 6. Staggered Sub-1-FPS requestAnimationFrame Scheduler
            // Runs at full native speed while viewing so login & gameplay feel 100% smooth;
            // staggers background ticks across slots 1..6 so CPU never hits turbo heat spikes.
            var origRAF = window.requestAnimationFrame ? window.requestAnimationFrame.bind(window) : null;
            var origCAF = window.cancelAnimationFrame ? window.cancelAnimationFrame.bind(window) : null;
            var nextRafId = 1;
            var queuedCallbacks = Object.create(null);
            var scheduledNativeIds = Object.create(null);
            var batchTimerId = null;
            var frameTimestamps = [];

            function recordFrame() {
                var now = Date.now();
                frameTimestamps.push(now);
                var cutoff = now - 10000;
                while (frameTimestamps.length > 0 && frameTimestamps[0] < cutoff) {
                    frameTimestamps.shift();
                }
            }

            function flushRafBatch() {
                batchTimerId = null;
                var snapshot = queuedCallbacks;
                queuedCallbacks = Object.create(null);
                var keys = Object.keys(snapshot);
                if (keys.length === 0) return;
                recordFrame();
                var ts = performance.now();
                for (var i = 0; i < keys.length; i++) {
                    var cb = snapshot[keys[i]];
                    if (typeof cb === 'function') {
                        try { cb(ts); } catch (err) {}
                    }
                }
            }

            function computeStaggeredDelay(intervalMs) {
                if (intervalMs < 400) return Math.max(16, intervalMs);
                var now = Date.now();
                var phase = Math.round(((cfg.slotId - 1) / 6) * intervalMs);
                var rem = (now - phase) % intervalMs;
                if (rem < 0) rem += intervalMs;
                var wait = intervalMs - rem;
                return wait < 120 ? (wait + intervalMs) : wait;
            }

            window.requestAnimationFrame = function(callback) {
                if (typeof callback !== 'function') return 0;
                // When user is actively viewing this tab, use native requestAnimationFrame for buttery login/UI!
                if (!cfg.isBackground && origRAF && cfg.tickIntervalMs <= 35 && !cfg.skipDraw) {
                    var nativeId = origRAF(function(ts) {
                        delete scheduledNativeIds[nativeId];
                        recordFrame();
                        callback(ts);
                    });
                    scheduledNativeIds[nativeId] = true;
                    return nativeId;
                }
                var intervalMs = Math.max(16, cfg.tickIntervalMs || 5000);
                var id = nextRafId++;
                queuedCallbacks[id] = callback;
                if (batchTimerId === null) {
                    var delay = computeStaggeredDelay(intervalMs);
                    batchTimerId = nativeSetTimeout(flushRafBatch, delay);
                }
                return id;
            };

            window.cancelAnimationFrame = function(id) {
                if (queuedCallbacks[id] !== undefined) {
                    delete queuedCallbacks[id];
                    return;
                }
                if (scheduledNativeIds[id] && origCAF) {
                    delete scheduledNativeIds[id];
                    try { origCAF(id); } catch (e) {}
                }
            };

            // 7. Background JS Timer Coalescer (only active when tab is in background)
            try {
                window.setInterval = function(fn, delay) {
                    var d = Number(delay) || 0;
                    var effectiveDelay = d;
                    if (cfg.isBackground && cfg.coalesceTimers && d < 250) {
                        effectiveDelay = Math.max(d, 750);
                    }
                    var args = Array.prototype.slice.call(arguments, 2);
                    if (args.length > 0 && typeof fn === 'function') {
                        return nativeSetInterval(function() { fn.apply(window, args); }, effectiveDelay);
                    }
                    return nativeSetInterval(fn, effectiveDelay);
                };

                window.setTimeout = function(fn, delay) {
                    var d = Number(delay) || 0;
                    var effectiveDelay = d;
                    if (cfg.isBackground && cfg.coalesceTimers && d >= 10 && d < 150) {
                        effectiveDelay = Math.max(d, 400);
                    }
                    var args = Array.prototype.slice.call(arguments, 2);
                    if (args.length > 0 && typeof fn === 'function') {
                        return nativeSetTimeout(function() { fn.apply(window, args); }, effectiveDelay);
                    }
                    return nativeSetTimeout(fn, effectiveDelay);
                };
            } catch (e) {}

            // 8. Full WebGL GPU Pipeline Freeze on Background Tabs
            function patchWebGlProto(proto) {
                if (!proto || proto.__sdPatched) return;
                proto.__sdPatched = true;
                var methods = [
                    'drawElements',
                    'drawArrays',
                    'drawElementsInstanced',
                    'drawArraysInstanced',
                    'drawRangeElements',
                    'clear',
                    'blitFramebuffer',
                    'generateMipmap',
                    'flush',
                    'finish',
                    'copyTexImage2D',
                    'copyTexSubImage2D'
                ];
                methods.forEach(function(name) {
                    var orig = proto[name];
                    if (typeof orig === 'function') {
                        proto[name] = function() {
                            if (cfg.isBackground && cfg.skipDraw) return;
                            return orig.apply(this, arguments);
                        };
                    }
                });
            }
            try {
                if (window.WebGLRenderingContext) patchWebGlProto(window.WebGLRenderingContext.prototype);
                if (window.WebGL2RenderingContext) patchWebGlProto(window.WebGL2RenderingContext.prototype);
            } catch (e) {}

            // 9. CSS Animation & Transition Freeze on Background Tabs
            function syncCssFreeze() {
                try {
                    var styleId = '__sd_css_freeze';
                    var existing = document.getElementById(styleId);
                    var shouldFreeze = cfg.isBackground && cfg.coalesceTimers;
                    if (shouldFreeze && !existing && document.head) {
                        var style = document.createElement('style');
                        style.id = styleId;
                        style.textContent = '*, *::before, *::after { animation-duration: 0.001ms !important; animation-iteration-count: 1 !important; transition-duration: 0.001ms !important; }';
                        document.head.appendChild(style);
                    } else if (!shouldFreeze && existing && existing.parentNode) {
                        existing.parentNode.removeChild(existing);
                    }
                } catch (e) {}
            }

            // 10. Audio Silencer
            var audioContexts = [];
            var OrigAudioCtx = window.AudioContext || window.webkitAudioContext;
            if (OrigAudioCtx) {
                var WrappedAudioCtx = function() {
                    var ctx = new (Function.prototype.bind.apply(OrigAudioCtx, [null].concat(Array.prototype.slice.call(arguments))))();
                    audioContexts.push(ctx);
                    if (cfg.muted && ctx.suspend) {
                        try { ctx.suspend(); } catch (e) {}
                    }
                    return ctx;
                };
                WrappedAudioCtx.prototype = OrigAudioCtx.prototype;
                try {
                    window.AudioContext = WrappedAudioCtx;
                    if (window.webkitAudioContext) window.webkitAudioContext = WrappedAudioCtx;
                } catch (e) {}
            }

            function applyMuteToMedia() {
                try {
                    var media = document.querySelectorAll('audio, video');
                    for (var i = 0; i < media.length; i++) {
                        media[i].muted = !!cfg.muted;
                    }
                    for (var j = 0; j < audioContexts.length; j++) {
                        var c = audioContexts[j];
                        if (!c) continue;
                        if (cfg.muted && c.state === 'running' && c.suspend) {
                            c.suspend().catch(function(){});
                        } else if (!cfg.muted && c.state === 'suspended' && c.resume) {
                            c.resume().catch(function(){});
                        }
                    }
                } catch (e) {}
            }

            // 11. Live runtime reconfiguration (entering headless detach OR waking up seamlessly)
            window.__sessionDeckUpdateConfig = function(
                tickIntervalMs,
                resScale,
                skipDraw,
                isBackground,
                headlessDetached,
                coalesceTimers,
                muted,
                spoofVisibility
            ) {
                // Capture real viewport before going background/detached
                if (!cfg.isBackground && isBackground) {
                    snapshotViewportIfReal();
                }

                var wakingUp = cfg.isBackground && !isBackground;
                var tickFaster = tickIntervalMs < cfg.tickIntervalMs;

                cfg.tickIntervalMs = tickIntervalMs;
                cfg.resScale = resScale;
                cfg.skipDraw = !!skipDraw;
                cfg.isBackground = !!isBackground;
                cfg.headlessDetached = !!headlessDetached;
                cfg.coalesceTimers = !!coalesceTimers;
                cfg.muted = !!muted;
                cfg.spoofVisibility = !!spoofVisibility;

                applyMuteToMedia();
                syncCssFreeze();

                // When waking a detached tab into Viewer, immediately fire any pending frame & trigger clean repaint!
                if ((wakingUp || tickFaster) && batchTimerId !== null) {
                    nativeClearTimeout(batchTimerId);
                    batchTimerId = nativeSetTimeout(flushRafBatch, 16);
                }

                if (wakingUp) {
                    nativeSetTimeout(function() {
                        snapshotViewportIfReal();
                        try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                    }, 100);
                }
            };

            // 12. Native heartbeat telemetry reporter (every 4s)
            nativeSetInterval(function() {
                var now = Date.now();
                var cutoff = now - 10000;
                while (frameTimestamps.length > 0 && frameTimestamps[0] < cutoff) {
                    frameTimestamps.shift();
                }
                var fpsX10 = frameTimestamps.length;
                applyMuteToMedia();
                syncCssFreeze();
                if (window.SessionDeckBridge && typeof window.SessionDeckBridge.onHeartbeat === 'function') {
                    try {
                        window.SessionDeckBridge.onHeartbeat(
                            cfg.slotId,
                            fpsX10,
                            document.title || ''
                        );
                    } catch (e) {}
                }
            }, 4000);
        })();
    """.trimIndent()

    fun buildUpdateCall(
        tickIntervalMs: Long,
        resolutionScale: Float,
        skipDraw: Boolean,
        isBackground: Boolean,
        headlessDetached: Boolean,
        coalesceTimers: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String =
        "if(window.__sessionDeckUpdateConfig){window.__sessionDeckUpdateConfig($tickIntervalMs,$resolutionScale,$skipDraw,$isBackground,$headlessDetached,$coalesceTimers,$muted,$spoofVisibility);}"
}
