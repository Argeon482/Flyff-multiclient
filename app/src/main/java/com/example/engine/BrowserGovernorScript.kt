package com.example.engine

object BrowserGovernorScript {

    fun buildDocumentStartScript(
        slotIndex: Int,
        tickIntervalMs: Long,
        resolutionScale: Float,
        skipDraw: Boolean,
        isBackground: Boolean,
        microViewport: Boolean,
        coalesceTimers: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String = """
        (function() {
            if (window.__sessionDeckInstalled) {
                if (typeof window.__sessionDeckUpdateConfig === 'function') {
                    window.__sessionDeckUpdateConfig($tickIntervalMs, $resolutionScale, $skipDraw, $isBackground, $microViewport, $coalesceTimers, $muted, $spoofVisibility);
                }
                return;
            }
            window.__sessionDeckInstalled = true;

            var origDpr = window.devicePixelRatio || 1;
            var cfg = {
                slotId: $slotIndex,
                tickIntervalMs: $tickIntervalMs,
                resScale: $resolutionScale,
                skipDraw: $skipDraw,
                isBackground: $isBackground,
                microViewport: $microViewport,
                coalesceTimers: $coalesceTimers,
                muted: $muted,
                spoofVisibility: $spoofVisibility
            };
            window.__sessionDeckConfig = cfg;

            // Keep direct references to native timers before any coalescing wrapper
            var nativeSetTimeout = window.setTimeout.bind(window);
            var nativeClearTimeout = window.clearTimeout.bind(window);
            var nativeSetInterval = window.setInterval.bind(window);
            var nativeClearInterval = window.clearInterval.bind(window);

            // 1. Dynamic devicePixelRatio downscaling to drastically cut WebGL fill-rate
            try {
                Object.defineProperty(window, 'devicePixelRatio', {
                    configurable: true,
                    get: function() {
                        if (cfg.isBackground && cfg.microViewport) return 0.35;
                        if (cfg.resScale >= 0.99) return origDpr;
                        return Math.max(0.35, Math.min(origDpr, cfg.resScale));
                    }
                });
            } catch (e) {}

            // 2. Force low-power & disable MSAA antialiasing on WebGL context creation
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
                        return origGetContext.call(this, type, patched);
                    }
                    return origGetContext.call(this, type, attrs);
                };
            } catch (e) {}

            // 3. Anti-idle Page Visibility & Focus Spoof so background tabs never sleep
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

            var blockedEvents = {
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
                    if (cfg.spoofVisibility && blockedEvents[String(type).toLowerCase()]) {
                        return;
                    }
                    return origAdd.call(this, type, listener, options);
                };
            }
            wrapAddEventListener(document);
            wrapAddEventListener(window);

            // 4. Staggered Sub-1-FPS requestAnimationFrame Scheduler
            // Spreads 6 slots evenly across the interval so CPU never hits turbo boost spikes!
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
                // Deterministic slot phase offset across slots 1..6
                var now = Date.now();
                var phase = Math.round(((cfg.slotId - 1) / 6) * intervalMs);
                var rem = (now - phase) % intervalMs;
                if (rem < 0) rem += intervalMs;
                var wait = intervalMs - rem;
                return wait < 120 ? (wait + intervalMs) : wait;
            }

            window.requestAnimationFrame = function(callback) {
                if (typeof callback !== 'function') return 0;
                var intervalMs = Math.max(16, cfg.tickIntervalMs || 5000);
                if (intervalMs <= 20 && origRAF && !cfg.skipDraw && !cfg.isBackground) {
                    var nativeId = origRAF(function(ts) {
                        delete scheduledNativeIds[nativeId];
                        recordFrame();
                        callback(ts);
                    });
                    scheduledNativeIds[nativeId] = true;
                    return nativeId;
                }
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

            // 5. Background JS Timer Coalescer (cuts CPU spin without touching >=250ms network heartbeats)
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
                    // Preserve 0ms micro-yields and >=150ms heartbeats; throttle rapid 1..149ms polling loops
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

            // 6. Full WebGL GPU Pipeline Freeze on Background Tabs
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
                            if (cfg.skipDraw) return;
                            return orig.apply(this, arguments);
                        };
                    }
                });
            }
            try {
                if (window.WebGLRenderingContext) patchWebGlProto(window.WebGLRenderingContext.prototype);
                if (window.WebGL2RenderingContext) patchWebGlProto(window.WebGL2RenderingContext.prototype);
            } catch (e) {}

            // 7. CSS Animation & Transition Freeze on Background Tabs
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

            // 8. Audio Silencer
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

            // 9. Live runtime reconfiguration without reloading or dropping sockets
            window.__sessionDeckUpdateConfig = function(
                tickIntervalMs,
                resScale,
                skipDraw,
                isBackground,
                microViewport,
                coalesceTimers,
                muted,
                spoofVisibility
            ) {
                var needsResize = (Math.abs(cfg.resScale - resScale) > 0.02) ||
                    (cfg.isBackground !== !!isBackground) ||
                    (cfg.microViewport !== !!microViewport);
                var tickFaster = tickIntervalMs < cfg.tickIntervalMs;

                cfg.tickIntervalMs = tickIntervalMs;
                cfg.resScale = resScale;
                cfg.skipDraw = !!skipDraw;
                cfg.isBackground = !!isBackground;
                cfg.microViewport = !!microViewport;
                cfg.coalesceTimers = !!coalesceTimers;
                cfg.muted = !!muted;
                cfg.spoofVisibility = !!spoofVisibility;

                applyMuteToMedia();
                syncCssFreeze();

                // If user just opened this tab (faster tick), wake up any waiting slow batch immediately!
                if (tickFaster && batchTimerId !== null) {
                    nativeClearTimeout(batchTimerId);
                    batchTimerId = nativeSetTimeout(flushRafBatch, 16);
                }

                if (needsResize) {
                    nativeSetTimeout(function() {
                        try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                    }, 60);
                }
            };

            // 10. Low-overhead native heartbeat reporter (every 4s using nativeSetInterval)
            nativeSetInterval(function() {
                var now = Date.now();
                var cutoff = now - 10000;
                while (frameTimestamps.length > 0 && frameTimestamps[0] < cutoff) {
                    frameTimestamps.shift();
                }
                // Tenths of FPS over rolling 10s window (e.g. 2 frames in 10s => 0.2 FPS => value 2)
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
        microViewport: Boolean,
        coalesceTimers: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String =
        "if(window.__sessionDeckUpdateConfig){window.__sessionDeckUpdateConfig($tickIntervalMs,$resolutionScale,$skipDraw,$isBackground,$microViewport,$coalesceTimers,$muted,$spoofVisibility);}"
}
