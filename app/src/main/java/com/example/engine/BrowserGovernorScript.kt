package com.example.engine

object BrowserGovernorScript {

    fun buildDocumentStartScript(
        slotIndex: Int,
        targetFps: Int,
        resolutionScale: Float,
        skipDraw: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String = """
        (function() {
            if (window.__sessionDeckInstalled) {
                if (typeof window.__sessionDeckUpdateConfig === 'function') {
                    window.__sessionDeckUpdateConfig($targetFps, $resolutionScale, $skipDraw, $muted, $spoofVisibility);
                }
                return;
            }
            window.__sessionDeckInstalled = true;

            var origDpr = window.devicePixelRatio || 1;
            var cfg = {
                slotId: $slotIndex,
                targetFps: $targetFps,
                resScale: $resolutionScale,
                skipDraw: $skipDraw,
                muted: $muted,
                spoofVisibility: $spoofVisibility
            };
            window.__sessionDeckConfig = cfg;

            // 1. Dynamic devicePixelRatio downscaling to drastically cut WebGL fragment load
            try {
                Object.defineProperty(window, 'devicePixelRatio', {
                    configurable: true,
                    get: function() {
                        if (cfg.resScale >= 0.99) return origDpr;
                        return Math.max(0.35, Math.min(origDpr, cfg.resScale));
                    }
                });
            } catch (e) {}

            // 2. Anti-idle Page Visibility & Focus Spoof so background tabs never sleep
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

            // 3. Real FPS Governor + Background Keep-Alive Ticker
            var origRAF = window.requestAnimationFrame ? window.requestAnimationFrame.bind(window) : null;
            var origCAF = window.cancelAnimationFrame ? window.cancelAnimationFrame.bind(window) : null;
            var nextRafId = 1;
            var activeTimers = Object.create(null);
            var frameCounter = 0;
            var lastFpsSample = Date.now();
            var measuredFps = 0;

            window.requestAnimationFrame = function(callback) {
                if (typeof callback !== 'function') return 0;
                var fps = Math.max(1, Math.min(60, cfg.targetFps || 2));
                if (fps >= 55 && origRAF && !cfg.skipDraw) {
                    return origRAF(function(ts) {
                        frameCounter++;
                        callback(ts);
                    });
                }
                var id = nextRafId++;
                var intervalMs = Math.max(16, Math.round(1000 / fps));
                var timerId = setTimeout(function() {
                    delete activeTimers[id];
                    frameCounter++;
                    try {
                        callback(performance.now());
                    } catch (err) {}
                }, intervalMs);
                activeTimers[id] = timerId;
                return id;
            };

            window.cancelAnimationFrame = function(id) {
                if (activeTimers[id] !== undefined) {
                    clearTimeout(activeTimers[id]);
                    delete activeTimers[id];
                    return;
                }
                if (origCAF) {
                    try { origCAF(id); } catch (e) {}
                }
            };

            // 4. WebGL Background Draw Skipper (drops background GPU shader load to ~0%)
            function patchWebGlProto(proto) {
                if (!proto || proto.__sdPatched) return;
                proto.__sdPatched = true;
                var methods = [
                    'drawElements',
                    'drawArrays',
                    'drawElementsInstanced',
                    'drawArraysInstanced',
                    'drawRangeElements'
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

            // 5. Audio Silencer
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

            // 6. Live runtime reconfiguration without reloading or disconnecting game sockets
            window.__sessionDeckUpdateConfig = function(targetFps, resScale, skipDraw, muted, spoofVisibility) {
                var scaleChanged = Math.abs(cfg.resScale - resScale) > 0.02;
                cfg.targetFps = targetFps;
                cfg.resScale = resScale;
                cfg.skipDraw = !!skipDraw;
                cfg.muted = !!muted;
                cfg.spoofVisibility = !!spoofVisibility;
                applyMuteToMedia();
                if (scaleChanged) {
                    try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                }
            };

            // 7. Periodic native telemetry heartbeat (every 2.5s)
            setInterval(function() {
                var now = Date.now();
                var elapsed = Math.max(1, (now - lastFpsSample) / 1000);
                measuredFps = Math.round(frameCounter / elapsed);
                frameCounter = 0;
                lastFpsSample = now;
                applyMuteToMedia();
                if (window.SessionDeckBridge && typeof window.SessionDeckBridge.onHeartbeat === 'function') {
                    try {
                        window.SessionDeckBridge.onHeartbeat(
                            cfg.slotId,
                            measuredFps,
                            document.title || ''
                        );
                    } catch (e) {}
                }
            }, 2500);
        })();
    """.trimIndent()

    fun buildUpdateCall(
        targetFps: Int,
        resolutionScale: Float,
        skipDraw: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String =
        "if(window.__sessionDeckUpdateConfig){window.__sessionDeckUpdateConfig($targetFps,$resolutionScale,$skipDraw,$muted,$spoofVisibility);}"
}
