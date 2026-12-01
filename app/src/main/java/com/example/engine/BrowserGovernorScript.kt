package com.example.engine

object BrowserGovernorScript {

    fun buildDocumentStartScript(
        slotIndex: Int,
        tickIntervalMs: Long,
        resolutionScale: Float,
        skipDraw: Boolean,
        fullIpcFreeze: Boolean,
        isBackground: Boolean,
        headlessDetached: Boolean,
        coalesceTimers: Boolean,
        silentAudioAnchor: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean,
        fallbackViewportWidth: Int,
        fallbackViewportHeight: Int
    ): String = """
        (function() {
            if (window.__sessionDeckInstalled) {
                if (typeof window.__sessionDeckUpdateConfig === 'function') {
                    window.__sessionDeckUpdateConfig($tickIntervalMs, $resolutionScale, $skipDraw, $fullIpcFreeze, $isBackground, $headlessDetached, $coalesceTimers, $silentAudioAnchor, $muted, $spoofVisibility);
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
                fullIpcFreeze: $fullIpcFreeze,
                isBackground: $isBackground,
                headlessDetached: $headlessDetached,
                coalesceTimers: $coalesceTimers,
                silentAudioAnchor: $silentAudioAnchor,
                muted: $muted,
                spoofVisibility: $spoofVisibility
            };
            window.__sessionDeckConfig = cfg;

            var nativeSetTimeout = window.setTimeout.bind(window);
            var nativeClearTimeout = window.clearTimeout.bind(window);
            var nativeSetInterval = window.setInterval.bind(window);

            // Capture original viewport getters so active viewing is always 100% normal & clickable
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

            // 1. Dynamic devicePixelRatio: true native DPR when viewing, scaled only when backgrounded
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

            // 2. Viewport Spoofing (protects experimental detached mode from 0x0 reads)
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
            } catch (e) {}

            // 3. Shield ResizeObserver while detached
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

            // 4. WebSocket Watchdog Instrumentation (tracks live game sockets per slot)
            var wsState = {
                sockets: [],
                everConnected: false,
                lastMsgMs: 0
            };

            function countOpenSockets() {
                var open = 0;
                for (var i = wsState.sockets.length - 1; i >= 0; i--) {
                    var s = wsState.sockets[i];
                    if (!s || s.readyState === 3) {
                        wsState.sockets.splice(i, 1);
                    } else if (s.readyState === 1) {
                        open++;
                    }
                }
                return open;
            }

            try {
                var OrigWebSocket = window.WebSocket;
                if (typeof OrigWebSocket === 'function') {
                    var WrappedWebSocket = function(url, protocols) {
                        var ws = protocols !== undefined
                            ? new OrigWebSocket(url, protocols)
                            : new OrigWebSocket(url);
                        wsState.sockets.push(ws);
                        ws.addEventListener('open', function() {
                            wsState.everConnected = true;
                            wsState.lastMsgMs = Date.now();
                        });
                        ws.addEventListener('message', function() {
                            wsState.everConnected = true;
                            wsState.lastMsgMs = Date.now();
                        });
                        ws.addEventListener('close', function() {
                            countOpenSockets();
                        });
                        return ws;
                    };
                    WrappedWebSocket.prototype = OrigWebSocket.prototype;
                    WrappedWebSocket.CONNECTING = OrigWebSocket.CONNECTING;
                    WrappedWebSocket.OPEN = OrigWebSocket.OPEN;
                    WrappedWebSocket.CLOSING = OrigWebSocket.CLOSING;
                    WrappedWebSocket.CLOSED = OrigWebSocket.CLOSED;
                    window.WebSocket = WrappedWebSocket;
                }
            } catch (e) {}

            // 5. WebGL Context Hook (low-power + no MSAA + clean wake-state replay)
            var trackedGlContexts = [];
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
                        var ctx = origGetContext.call(this, type, patched);
                        if (ctx && !ctx.__sdTracked) {
                            ctx.__sdTracked = true;
                            ctx.__sdReplay = {
                                hasProgram: false, program: null,
                                hasFb: false, fbTarget: 0, fb: null,
                                hasVao: false, vao: null,
                                hasViewport: false, vp: null
                            };
                            trackedGlContexts.push(ctx);
                        }
                        return ctx;
                    }
                    return origGetContext.call(this, type, attrs);
                };
            } catch (e) {}

            // 6. Full WebGL State/IPC Freeze (~55 high-frequency void methods) + Wake Replay
            function patchWebGlProto(proto) {
                if (!proto || proto.__sdPatched) return;
                proto.__sdPatched = true;

                // Core draw & clear calls skipped whenever skipDraw is true
                var drawMethods = [
                    'drawElements', 'drawArrays', 'drawElementsInstanced', 'drawArraysInstanced',
                    'drawRangeElements', 'clear', 'clearColor', 'clearDepth', 'clearStencil',
                    'blitFramebuffer', 'generateMipmap', 'flush', 'finish',
                    'copyTexImage2D', 'copyTexSubImage2D', 'invalidateFramebuffer'
                ];
                drawMethods.forEach(function(name) {
                    var orig = proto[name];
                    if (typeof orig === 'function') {
                        proto[name] = function() {
                            if (cfg.isBackground && cfg.skipDraw) return;
                            return orig.apply(this, arguments);
                        };
                    }
                });

                // High-frequency state/uniform/buffer IPC calls skipped when fullIpcFreeze is true
                var ipcMethods = [
                    'uniform1f', 'uniform2f', 'uniform3f', 'uniform4f',
                    'uniform1i', 'uniform2i', 'uniform3i', 'uniform4i',
                    'uniform1ui', 'uniform2ui', 'uniform3ui', 'uniform4ui',
                    'uniform1fv', 'uniform2fv', 'uniform3fv', 'uniform4fv',
                    'uniform1iv', 'uniform2iv', 'uniform3iv', 'uniform4iv',
                    'uniform1uiv', 'uniform2uiv', 'uniform3uiv', 'uniform4uiv',
                    'uniformMatrix2fv', 'uniformMatrix3fv', 'uniformMatrix4fv',
                    'uniformMatrix2x3fv', 'uniformMatrix3x2fv', 'uniformMatrix2x4fv',
                    'uniformMatrix4x2fv', 'uniformMatrix3x4fv', 'uniformMatrix4x3fv',
                    'vertexAttrib1f', 'vertexAttrib2f', 'vertexAttrib3f', 'vertexAttrib4f',
                    'vertexAttribPointer', 'vertexAttribIPointer', 'vertexAttribDivisor',
                    'enableVertexAttribArray', 'disableVertexAttribArray',
                    'enable', 'disable', 'blendFunc', 'blendFuncSeparate',
                    'blendEquation', 'blendEquationSeparate', 'blendColor',
                    'depthFunc', 'depthMask', 'depthRange', 'colorMask',
                    'stencilFunc', 'stencilFuncSeparate', 'stencilOp', 'stencilOpSeparate', 'stencilMask',
                    'cullFace', 'frontFace', 'scissor', 'lineWidth', 'polygonOffset',
                    'activeTexture', 'bindTexture', 'bindSampler',
                    'bufferSubData', 'texSubImage2D', 'texSubImage3D'
                ];
                ipcMethods.forEach(function(name) {
                    var orig = proto[name];
                    if (typeof orig === 'function') {
                        proto[name] = function() {
                            if (cfg.isBackground && cfg.skipDraw && cfg.fullIpcFreeze) return;
                            return orig.apply(this, arguments);
                        };
                    }
                });

                // Structural bindings: record final value while frozen & replay once on wake!
                var origUseProgram = proto.useProgram;
                if (typeof origUseProgram === 'function') {
                    proto.__sdOrigUseProgram = origUseProgram;
                    proto.useProgram = function(program) {
                        if (this.__sdReplay) {
                            this.__sdReplay.hasProgram = true;
                            this.__sdReplay.program = program;
                        }
                        if (cfg.isBackground && cfg.skipDraw && cfg.fullIpcFreeze) return;
                        return origUseProgram.apply(this, arguments);
                    };
                }

                var origBindFb = proto.bindFramebuffer;
                if (typeof origBindFb === 'function') {
                    proto.__sdOrigBindFramebuffer = origBindFb;
                    proto.bindFramebuffer = function(target, fb) {
                        if (this.__sdReplay) {
                            this.__sdReplay.hasFb = true;
                            this.__sdReplay.fbTarget = target;
                            this.__sdReplay.fb = fb;
                        }
                        if (cfg.isBackground && cfg.skipDraw && cfg.fullIpcFreeze) return;
                        return origBindFb.apply(this, arguments);
                    };
                }

                var origBindVao = proto.bindVertexArray;
                if (typeof origBindVao === 'function') {
                    proto.__sdOrigBindVao = origBindVao;
                    proto.bindVertexArray = function(vao) {
                        if (this.__sdReplay) {
                            this.__sdReplay.hasVao = true;
                            this.__sdReplay.vao = vao;
                        }
                        if (cfg.isBackground && cfg.skipDraw && cfg.fullIpcFreeze) return;
                        return origBindVao.apply(this, arguments);
                    };
                }

                var origViewport = proto.viewport;
                if (typeof origViewport === 'function') {
                    proto.__sdOrigViewport = origViewport;
                    proto.viewport = function(x, y, w, h) {
                        if (this.__sdReplay) {
                            this.__sdReplay.hasViewport = true;
                            this.__sdReplay.vp = [x, y, w, h];
                        }
                        if (cfg.isBackground && cfg.skipDraw && cfg.fullIpcFreeze) return;
                        return origViewport.apply(this, arguments);
                    };
                }
            }

            function replayGlStateOnWake() {
                for (var i = 0; i < trackedGlContexts.length; i++) {
                    var ctx = trackedGlContexts[i];
                    if (!ctx || !ctx.__sdReplay) continue;
                    var r = ctx.__sdReplay;
                    try {
                        if (r.hasFb && ctx.__sdOrigBindFramebuffer) {
                            ctx.__sdOrigBindFramebuffer.call(ctx, r.fbTarget, r.fb);
                        }
                        if (r.hasProgram && ctx.__sdOrigUseProgram) {
                            ctx.__sdOrigUseProgram.call(ctx, r.program);
                        }
                        if (r.hasVao && ctx.__sdOrigBindVao) {
                            ctx.__sdOrigBindVao.call(ctx, r.vao);
                        }
                        if (r.hasViewport && r.vp && ctx.__sdOrigViewport) {
                            ctx.__sdOrigViewport.call(ctx, r.vp[0], r.vp[1], r.vp[2], r.vp[3]);
                        }
                    } catch (e) {}
                }
            }

            try {
                if (window.WebGLRenderingContext) patchWebGlProto(window.WebGLRenderingContext.prototype);
                if (window.WebGL2RenderingContext) patchWebGlProto(window.WebGL2RenderingContext.prototype);
            } catch (e) {}

            // 7. Anti-idle Page Visibility & Focus Spoof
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

            // 8. Staggered Sub-1-FPS & 0-FPS (30s) requestAnimationFrame Scheduler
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

            // 9. Conservative Background Timer Throttler (only clamps <50ms spin loops; never touches network timers)
            try {
                window.setInterval = function(fn, delay) {
                    var d = Number(delay) || 0;
                    var effectiveDelay = d;
                    if (cfg.isBackground && cfg.coalesceTimers && d < 50) {
                        effectiveDelay = 250;
                    }
                    var args = Array.prototype.slice.call(arguments, 2);
                    if (args.length > 0 && typeof fn === 'function') {
                        return nativeSetInterval(function() { fn.apply(window, args); }, effectiveDelay);
                    }
                    return nativeSetInterval(fn, effectiveDelay);
                };
            } catch (e) {}

            // 10. CSS Animation Freeze on Background Tabs
            function syncCssFreeze() {
                try {
                    var styleId = '__sd_css_freeze';
                    var existing = document.getElementById(styleId);
                    var shouldFreeze = cfg.isBackground && (cfg.coalesceTimers || cfg.fullIpcFreeze);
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

            // 11. Game Audio Silencer + Separate Silent WebAudio Anti-Freeze Anchor
            // Chromium refuses to intensively freeze pages with an active audio pipeline;
            // native WebViewCompat.setAudioMuted keeps speaker output 100% silent!
            var gameAudioContexts = [];
            var OrigAudioCtx = window.AudioContext || window.webkitAudioContext;
            var anchorCtx = null;

            function ensureSilentAudioAnchor() {
                if (!OrigAudioCtx) return;
                if (!cfg.silentAudioAnchor) {
                    if (anchorCtx && anchorCtx.state === 'running' && anchorCtx.suspend) {
                        anchorCtx.suspend().catch(function(){});
                    }
                    return;
                }
                try {
                    if (!anchorCtx) {
                        anchorCtx = new OrigAudioCtx();
                        var buf = anchorCtx.createBuffer(1, anchorCtx.sampleRate, anchorCtx.sampleRate);
                        var src = anchorCtx.createBufferSource();
                        src.buffer = buf;
                        src.loop = true;
                        var gain = anchorCtx.createGain();
                        gain.gain.value = 0.0001;
                        src.connect(gain);
                        gain.connect(anchorCtx.destination);
                        src.start(0);
                    }
                    if (anchorCtx.state === 'suspended' && anchorCtx.resume) {
                        anchorCtx.resume().catch(function(){});
                    }
                } catch (e) {}
            }

            if (OrigAudioCtx) {
                var WrappedAudioCtx = function() {
                    var ctx = new (Function.prototype.bind.apply(OrigAudioCtx, [null].concat(Array.prototype.slice.call(arguments))))();
                    gameAudioContexts.push(ctx);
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
                    for (var j = 0; j < gameAudioContexts.length; j++) {
                        var c = gameAudioContexts[j];
                        if (!c) continue;
                        if (cfg.muted && c.state === 'running' && c.suspend) {
                            c.suspend().catch(function(){});
                        } else if (!cfg.muted && c.state === 'suspended' && c.resume) {
                            c.resume().catch(function(){});
                        }
                    }
                } catch (e) {}
            }

            // Acquire a Web Lock if supported to further discourage Chromium tab freezing
            try {
                if (navigator.locks && navigator.locks.request && !window.__sdWebLockRequested) {
                    window.__sdWebLockRequested = true;
                    navigator.locks.request('session_deck_keep_alive_' + cfg.slotId, function() {
                        return new Promise(function() {});
                    }).catch(function() {});
                }
            } catch (e) {}

            // 12. Report Heartbeat + Live WebSocket Health
            function reportHeartbeat() {
                var now = Date.now();
                var cutoff = now - 10000;
                while (frameTimestamps.length > 0 && frameTimestamps[0] < cutoff) {
                    frameTimestamps.shift();
                }
                var fpsX10 = frameTimestamps.length;
                var openWs = countOpenSockets();
                var lastMsgAgeSec = wsState.lastMsgMs > 0
                    ? Math.max(0, Math.round((now - wsState.lastMsgMs) / 1000))
                    : -1;

                applyMuteToMedia();
                syncCssFreeze();
                ensureSilentAudioAnchor();

                if (window.SessionDeckBridge && typeof window.SessionDeckBridge.onHeartbeat === 'function') {
                    try {
                        window.SessionDeckBridge.onHeartbeat(
                            cfg.slotId,
                            fpsX10,
                            document.title || '',
                            openWs,
                            wsState.everConnected,
                            lastMsgAgeSec
                        );
                    } catch (e) {}
                }
            }

            // Native Foreground Service calls this every 5s so timers stay alive even when minimized!
            window.__sdNativeKeepAlivePump = function() {
                ensureSilentAudioAnchor();
                // If an rAF callback has been waiting longer than tickIntervalMs while minimized, flush it now
                if (batchTimerId !== null && Object.keys(queuedCallbacks).length > 0) {
                    var lastFrame = frameTimestamps.length > 0 ? frameTimestamps[frameTimestamps.length - 1] : 0;
                    if ((Date.now() - lastFrame) >= Math.max(1000, cfg.tickIntervalMs)) {
                        nativeClearTimeout(batchTimerId);
                        flushRafBatch();
                    }
                }
                reportHeartbeat();
            };

            // 13. Live runtime reconfiguration
            window.__sessionDeckUpdateConfig = function(
                tickIntervalMs,
                resScale,
                skipDraw,
                fullIpcFreeze,
                isBackground,
                headlessDetached,
                coalesceTimers,
                silentAudioAnchor,
                muted,
                spoofVisibility
            ) {
                if (!cfg.isBackground && isBackground) {
                    snapshotViewportIfReal();
                }

                var wakingUp = cfg.isBackground && !isBackground;
                var tickFaster = tickIntervalMs < cfg.tickIntervalMs;

                cfg.tickIntervalMs = tickIntervalMs;
                cfg.resScale = resScale;
                cfg.skipDraw = !!skipDraw;
                cfg.fullIpcFreeze = !!fullIpcFreeze;
                cfg.isBackground = !!isBackground;
                cfg.headlessDetached = !!headlessDetached;
                cfg.coalesceTimers = !!coalesceTimers;
                cfg.silentAudioAnchor = !!silentAudioAnchor;
                cfg.muted = !!muted;
                cfg.spoofVisibility = !!spoofVisibility;

                applyMuteToMedia();
                syncCssFreeze();
                ensureSilentAudioAnchor();

                if (wakingUp) {
                    replayGlStateOnWake();
                }

                if ((wakingUp || tickFaster) && batchTimerId !== null) {
                    nativeClearTimeout(batchTimerId);
                    batchTimerId = nativeSetTimeout(flushRafBatch, 16);
                }

                if (wakingUp) {
                    nativeSetTimeout(function() {
                        snapshotViewportIfReal();
                        try { window.dispatchEvent(new Event('resize')); } catch (e) {}
                    }, 80);
                }
            };

            nativeSetInterval(reportHeartbeat, 4000);
        })();
    """.trimIndent()

    fun buildUpdateCall(
        tickIntervalMs: Long,
        resolutionScale: Float,
        skipDraw: Boolean,
        fullIpcFreeze: Boolean,
        isBackground: Boolean,
        headlessDetached: Boolean,
        coalesceTimers: Boolean,
        silentAudioAnchor: Boolean,
        muted: Boolean,
        spoofVisibility: Boolean
    ): String =
        "if(window.__sessionDeckUpdateConfig){window.__sessionDeckUpdateConfig($tickIntervalMs,$resolutionScale,$skipDraw,$fullIpcFreeze,$isBackground,$headlessDetached,$coalesceTimers,$silentAudioAnchor,$muted,$spoofVisibility);}"

    const val NATIVE_PUMP_CALL: String =
        "if(window.__sdNativeKeepAlivePump){window.__sdNativeKeepAlivePump();}"
}
