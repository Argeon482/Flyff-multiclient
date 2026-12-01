package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.PerformanceConfig
import com.example.data.SLOT_COUNT
import com.example.data.SlotConfig
import com.example.data.SlotRuntimeState
import com.example.data.SlotStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.ByteArrayInputStream

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private val BLOCKED_AUDIO_EXTENSIONS = listOf(
    ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac"
)

class WebViewSessionPool(
    context: Context
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val webViews = mutableMapOf<Int, WebView>()
    private val loadedSlots = mutableSetOf<Int>()
    private val pendingDetachRunnables = mutableMapOf<Int, Runnable>()
    private val lastSlotConfigs = mutableMapOf<Int, SlotConfig>()
    @Volatile
    private var currentPerformance = PerformanceConfig()
    private var viewedSlotIndex: Int? = null

    val isMultiProfileSupported: Boolean =
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    private val _slotStates = MutableStateFlow(
        (1..SLOT_COUNT).associateWith { idx ->
            SlotRuntimeState(
                slotIndex = idx,
                isUsingIsolatedProfile = isMultiProfileSupported,
                profileName = "slot_$idx"
            )
        }
    )
    val slotStates: StateFlow<Map<Int, SlotRuntimeState>> = _slotStates.asStateFlow()

    /**
     * Persistent full-size host container.
     * - Active viewed slot is attached at MATCH_PARENT (100% normal browser, native scale).
     * - When Headless Detach is ON (default), background WebViews are completely removed from
     *   hostContainer after initial page load so Android frees their GPU compositor surfaces!
     * - When Headless Detach is OFF (fallback), background WebViews stay attached at full
     *   MATCH_PARENT behind backdropView (never shrunk to 64x64) with WebGL frozen.
     */
    val hostContainer: FrameLayout = object : FrameLayout(appContext) {
        override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
            if (viewedSlotIndex == null) return false
            return super.dispatchTouchEvent(ev)
        }
    }.apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(Color.parseColor("#090D12"))
    }

    private val backdropView: View = View(appContext).apply {
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        setBackgroundColor(Color.parseColor("#090D12"))
        elevation = 5f
        isClickable = false
        isFocusable = false
    }

    init {
        hostContainer.addView(backdropView)
    }

    fun startSlot(slotConfig: SlotConfig, performance: PerformanceConfig) {
        mainHandler.post {
            currentPerformance = performance
            lastSlotConfigs[slotConfig.slotIndex] = slotConfig
            val existing = webViews[slotConfig.slotIndex]
            if (existing != null) {
                syncAttachmentAndPerformance()
                return@post
            }

            cancelPendingDetach(slotConfig.slotIndex)
            loadedSlots.remove(slotConfig.slotIndex)

            val created = createIsolatedWebView(slotConfig, performance)
            webViews[slotConfig.slotIndex] = created

            // Always attach initially at full MATCH_PARENT so login/auto-login initializes at real screen scale!
            attachWebViewIfNeeded(created)

            updateSlotState(slotConfig.slotIndex) {
                it.copy(
                    status = SlotStatus.LOADING,
                    currentUrl = slotConfig.url,
                    loadProgress = 10,
                    startedAtMs = System.currentTimeMillis(),
                    errorMessage = null,
                    isUsingIsolatedProfile = isMultiProfileSupported,
                    profileName = slotConfig.profileName,
                    isHeadlessDetached = false,
                    isThermalPaused = false
                )
            }
            syncAttachmentAndPerformance()
            created.loadUrl(slotConfig.url)
        }
    }

    fun stopSlot(slotIndex: Int, thermalPaused: Boolean = false) {
        mainHandler.post {
            cancelPendingDetach(slotIndex)
            loadedSlots.remove(slotIndex)
            val webView = webViews.remove(slotIndex)
            if (webView != null) {
                flushCookiesForSlot(slotIndex)
                if (webView.parent === hostContainer) {
                    hostContainer.removeView(webView)
                }
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.removeJavascriptInterface("SessionDeckBridge")
                webView.destroy()
            }
            updateSlotState(slotIndex) {
                it.copy(
                    status = SlotStatus.IDLE,
                    loadProgress = 0,
                    measuredFpsX10 = 0,
                    startedAtMs = null,
                    lastHeartbeatMs = null,
                    errorMessage = null,
                    canGoBack = false,
                    isSkippingDraw = false,
                    isFullIpcFrozen = false,
                    isHeadlessDetached = false,
                    isThermalPaused = thermalPaused,
                    wsOpenCount = 0,
                    wsEverConnected = false,
                    lastWsMessageMs = null,
                    wsDisconnectedSinceMs = null
                )
            }
        }
    }

    fun reloadSlot(slotIndex: Int, slotConfig: SlotConfig) {
        mainHandler.post {
            lastSlotConfigs[slotIndex] = slotConfig
            val webView = webViews[slotIndex]
            if (webView == null) {
                startSlot(slotConfig, currentPerformance)
            } else {
                cancelPendingDetach(slotIndex)
                loadedSlots.remove(slotIndex)
                // Re-attach briefly at full size while reloading so viewport initializes cleanly
                attachWebViewIfNeeded(webView)
                applyUserAgent(webView, slotConfig.desktopUserAgent)
                updateSlotState(slotIndex) {
                    it.copy(
                        status = SlotStatus.LOADING,
                        loadProgress = 10,
                        errorMessage = null,
                        isHeadlessDetached = false,
                        wsOpenCount = 0,
                        wsDisconnectedSinceMs = null
                    )
                }
                syncAttachmentAndPerformance()
                webView.reload()
            }
        }
    }

    fun markAutoReconnected(slotIndex: Int) {
        mainHandler.post {
            updateSlotState(slotIndex) {
                it.copy(
                    autoReconnectCount = it.autoReconnectCount + 1,
                    wsDisconnectedSinceMs = null
                )
            }
        }
    }

    /**
     * Invoked every 5 seconds by SessionKeeperService while the app is minimized.
     * Pumping evaluateJavascript wakes Chromium's Blink main thread from native Java so
     * WebSockets and throttled timers stay alive without needing the screen open.
     */
    fun pumpNativeKeepAlive() {
        mainHandler.post {
            webViews.values.forEach { wv ->
                runCatching {
                    wv.evaluateJavascript(BrowserGovernorScript.NATIVE_PUMP_CALL, null)
                }
            }
        }
    }

    fun goBackInSlot(slotIndex: Int): Boolean {
        val webView = webViews[slotIndex] ?: return false
        return if (webView.canGoBack()) {
            webView.goBack()
            true
        } else {
            false
        }
    }

    fun updateSlotConfig(slotConfig: SlotConfig) {
        mainHandler.post {
            val previous = lastSlotConfigs[slotConfig.slotIndex]
            lastSlotConfigs[slotConfig.slotIndex] = slotConfig
            val webView = webViews[slotConfig.slotIndex] ?: return@post

            applySlotPerformance(slotConfig.slotIndex, slotConfig, currentPerformance)
            if (previous != null && previous.desktopUserAgent != slotConfig.desktopUserAgent) {
                applyUserAgent(webView, slotConfig.desktopUserAgent)
                reloadSlot(slotConfig.slotIndex, slotConfig)
            } else if (previous != null && previous.url != slotConfig.url) {
                webView.loadUrl(slotConfig.url)
            }
        }
    }

    fun updatePerformanceConfig(
        performance: PerformanceConfig,
        allSlotConfigs: List<SlotConfig>
    ) {
        mainHandler.post {
            currentPerformance = performance
            allSlotConfigs.forEach { cfg ->
                lastSlotConfigs[cfg.slotIndex] = cfg
            }
            syncAttachmentAndPerformance()
        }
    }

    fun setViewedSlot(slotIndex: Int?, allSlotConfigs: List<SlotConfig>) {
        mainHandler.post {
            viewedSlotIndex = slotIndex
            allSlotConfigs.forEach { cfg ->
                lastSlotConfigs[cfg.slotIndex] = cfg
            }
            syncAttachmentAndPerformance()
        }
    }

    fun clearSlotCookies(slotIndex: Int) {
        mainHandler.post {
            val profileName = "slot_$slotIndex"
            if (isMultiProfileSupported) {
                runCatching {
                    val profile = ProfileStore.getInstance().getProfile(profileName)
                    profile?.cookieManager?.removeAllCookies(null)
                    profile?.cookieManager?.flush()
                    profile?.webStorage?.deleteAllData()
                }
            } else {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            val cfg = lastSlotConfigs[slotIndex]
            if (webViews.containsKey(slotIndex) && cfg != null) {
                webViews[slotIndex]?.apply {
                    clearCache(true)
                    clearHistory()
                }
                reloadSlot(slotIndex, cfg)
            }
        }
    }

    fun flushAllCookies() {
        mainHandler.post {
            (1..SLOT_COUNT).forEach { flushCookiesForSlot(it) }
        }
    }

    fun destroyAll() {
        mainHandler.post {
            val keys = webViews.keys.toList()
            keys.forEach { stopSlot(it) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createIsolatedWebView(
        slotConfig: SlotConfig,
        performance: PerformanceConfig
    ): WebView {
        val webView = WebView(appContext)
        val profileName = slotConfig.profileName

        // CRITICAL: setProfile must run immediately after WebView creation before touching settings or URLs.
        if (isMultiProfileSupported) {
            runCatching {
                WebViewCompat.setProfile(webView, profileName)
            }
        }

        val cookieManager = getCookieManagerForSlot(webView)
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.setBackgroundColor(Color.parseColor("#090D12"))
        // Set normal 100% default scale so login pages never zoom awkwardly
        webView.setInitialScale(0)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            // loadWithOverviewMode = false prevents distorted zoom jumps when switching tabs
            loadWithOverviewMode = false
            builtInZoomControls = true
            displayZoomControls = false
            cacheMode = WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            allowFileAccess = false
            allowContentAccess = false
            if (WebViewFeature.isFeatureSupported(WebViewFeature.OFF_SCREEN_PRERASTER)) {
                runCatching { WebSettingsCompat.setOffscreenPreRaster(this, false) }
            }
        }
        applyUserAgent(webView, slotConfig.desktopUserAgent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }

        val isBackground = viewedSlotIndex != slotConfig.slotIndex
        val effectiveTickMs = computeTargetTickIntervalMs(slotConfig.slotIndex, performance)
        val effectiveSkipDraw = computeSkipDraw(slotConfig.slotIndex, performance)
        val effectiveMuted = performance.muteAllAudio || slotConfig.muted
        val (vpW, vpH) = computeLogicalViewportDp()

        applyNativeAudioMute(webView, effectiveMuted)

        val initScript = BrowserGovernorScript.buildDocumentStartScript(
            slotIndex = slotConfig.slotIndex,
            tickIntervalMs = effectiveTickMs,
            resolutionScale = performance.resolutionScale,
            skipDraw = effectiveSkipDraw,
            fullIpcFreeze = effectiveSkipDraw && performance.fullWebGlIpcFreeze,
            isBackground = isBackground,
            headlessDetached = false,
            coalesceTimers = performance.coalesceBackgroundTimers,
            silentAudioAnchor = performance.silentAudioAnchor,
            muted = effectiveMuted,
            spoofVisibility = performance.spoofVisibility,
            fallbackViewportWidth = vpW,
            fallbackViewportHeight = vpH
        )

        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
                WebViewCompat.addDocumentStartJavaScript(webView, initScript, setOf("*"))
            }
        }

        webView.addJavascriptInterface(
            SlotJsBridge(slotConfig.slotIndex),
            "SessionDeckBridge"
        )

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                updateSlotState(slotConfig.slotIndex) { state ->
                    state.copy(
                        loadProgress = newProgress,
                        status = if (newProgress >= 90 && state.status == SlotStatus.LOADING) {
                            SlotStatus.ACTIVE
                        } else {
                            state.status
                        }
                    )
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank()) {
                    updateSlotState(slotConfig.slotIndex) { it.copy(pageTitle = title) }
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (currentPerformance.blockAudioDownloads && request != null) {
                    val path = request.url?.path?.lowercase() ?: ""
                    if (BLOCKED_AUDIO_EXTENSIONS.any { ext -> path.endsWith(ext) }) {
                        return WebResourceResponse(
                            "audio/mpeg",
                            "UTF-8",
                            204,
                            "No Content",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                updateSlotState(slotConfig.slotIndex) {
                    it.copy(
                        status = SlotStatus.LOADING,
                        currentUrl = url ?: it.currentUrl,
                        errorMessage = null,
                        canGoBack = view?.canGoBack() ?: false
                    )
                }
                if (view != null) {
                    injectGovernor(view, slotConfig.slotIndex)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                loadedSlots.add(slotConfig.slotIndex)
                if (view != null) {
                    injectGovernor(view, slotConfig.slotIndex)
                }
                flushCookiesForSlot(slotConfig.slotIndex)
                updateSlotState(slotConfig.slotIndex) {
                    it.copy(
                        status = SlotStatus.ACTIVE,
                        currentUrl = url ?: it.currentUrl,
                        pageTitle = view?.title?.takeIf { t -> t.isNotBlank() } ?: it.pageTitle,
                        loadProgress = 100,
                        lastHeartbeatMs = System.currentTimeMillis(),
                        canGoBack = view?.canGoBack() ?: false
                    )
                }
                // Give initial scripts 1.5s to finish layout/auto-login at full size, then detach if in background
                scheduleDetachIfBackground(slotConfig.slotIndex, delayMs = 1500L)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                if (request?.isForMainFrame == true) {
                    updateSlotState(slotConfig.slotIndex) {
                        it.copy(
                            status = SlotStatus.ERROR,
                            errorMessage = error?.description?.toString() ?: "Connection error"
                        )
                    }
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val idx = slotConfig.slotIndex
                val recoveredCfg = lastSlotConfigs[idx] ?: slotConfig
                stopSlot(idx)
                mainHandler.postDelayed({
                    startSlot(recoveredCfg, currentPerformance)
                }, 1500L)
                return true
            }
        }

        return webView
    }

    private fun scheduleDetachIfBackground(slotIndex: Int, delayMs: Long) {
        cancelPendingDetach(slotIndex)
        if (viewedSlotIndex == slotIndex || !currentPerformance.headlessDetachBackground) return
        val runnable = Runnable {
            pendingDetachRunnables.remove(slotIndex)
            if (viewedSlotIndex != slotIndex && currentPerformance.headlessDetachBackground) {
                syncAttachmentAndPerformance()
            }
        }
        pendingDetachRunnables[slotIndex] = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun cancelPendingDetach(slotIndex: Int) {
        pendingDetachRunnables.remove(slotIndex)?.let { mainHandler.removeCallbacks(it) }
    }

    private fun attachWebViewIfNeeded(webView: WebView) {
        val fullParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        if (webView.parent !== hostContainer) {
            (webView.parent as? ViewGroup)?.removeView(webView)
            hostContainer.addView(webView, fullParams)
        } else {
            val lp = webView.layoutParams
            if (lp == null || lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != ViewGroup.LayoutParams.MATCH_PARENT) {
                webView.layoutParams = fullParams
            }
        }
    }

    private fun syncAttachmentAndPerformance() {
        backdropView.elevation = 5f
        backdropView.bringToFront()
        val detachEnabled = currentPerformance.headlessDetachBackground

        webViews.forEach { (slotIdx, wv) ->
            val cfg = lastSlotConfigs[slotIdx] ?: return@forEach
            val isViewed = slotIdx == viewedSlotIndex
            val isLoaded = loadedSlots.contains(slotIdx)

            if (isViewed) {
                cancelPendingDetach(slotIdx)
                // Seamlessly re-attach at 100% normal full screen without reloading!
                attachWebViewIfNeeded(wv)
                wv.visibility = View.VISIBLE
                wv.elevation = 10f
                wv.isClickable = true
                wv.isFocusable = true
                wv.isFocusableInTouchMode = true
                wv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                wv.bringToFront()
                wv.requestLayout()
                wv.invalidate()
                applySlotPerformance(slotIdx, cfg, currentPerformance, willBeDetached = false)
            } else if (detachEnabled && isLoaded) {
                // Step 1: Activate JS viewport/ResizeObserver/webglcontextlost spoof BEFORE detaching!
                applySlotPerformance(slotIdx, cfg, currentPerformance, willBeDetached = true)
                // Step 2: Completely detach WebView from Android Window -> frees GPU hardware surface!
                if (wv.parent === hostContainer) {
                    hostContainer.removeView(wv)
                }
            } else {
                // Fallback attached mode (or still completing initial page load): full MATCH_PARENT behind backdrop
                attachWebViewIfNeeded(wv)
                wv.visibility = View.VISIBLE
                wv.elevation = 0f
                wv.isClickable = false
                wv.isFocusable = false
                wv.isFocusableInTouchMode = false
                wv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                applySlotPerformance(slotIdx, cfg, currentPerformance, willBeDetached = false)
            }
        }
        hostContainer.requestLayout()
    }

    private fun injectGovernor(webView: WebView, slotIndex: Int) {
        val cfg = lastSlotConfigs[slotIndex] ?: return
        val perf = currentPerformance
        val isBackground = viewedSlotIndex != slotIndex
        val isDetached = isBackground && perf.headlessDetachBackground && (webView.parent !== hostContainer)
        val effectiveTickMs = computeTargetTickIntervalMs(slotIndex, perf)
        val effectiveSkipDraw = computeSkipDraw(slotIndex, perf)
        val effectiveMuted = perf.muteAllAudio || cfg.muted
        val (vpW, vpH) = computeLogicalViewportDp()

        val script = BrowserGovernorScript.buildDocumentStartScript(
            slotIndex = slotIndex,
            tickIntervalMs = effectiveTickMs,
            resolutionScale = perf.resolutionScale,
            skipDraw = effectiveSkipDraw,
            fullIpcFreeze = effectiveSkipDraw && perf.fullWebGlIpcFreeze,
            isBackground = isBackground,
            headlessDetached = isDetached,
            coalesceTimers = perf.coalesceBackgroundTimers,
            silentAudioAnchor = perf.silentAudioAnchor,
            muted = effectiveMuted,
            spoofVisibility = perf.spoofVisibility,
            fallbackViewportWidth = vpW,
            fallbackViewportHeight = vpH
        )
        webView.evaluateJavascript(script, null)
    }

    private fun applySlotPerformance(
        slotIndex: Int,
        slotConfig: SlotConfig,
        performance: PerformanceConfig,
        willBeDetached: Boolean = (viewedSlotIndex != slotIndex && performance.headlessDetachBackground && loadedSlots.contains(slotIndex))
    ) {
        val webView = webViews[slotIndex] ?: return
        val isBackground = viewedSlotIndex != slotIndex
        val effectiveTickMs = computeTargetTickIntervalMs(slotIndex, performance)
        val effectiveSkipDraw = computeSkipDraw(slotIndex, performance)
        val effectiveFullIpcFreeze = effectiveSkipDraw && performance.fullWebGlIpcFreeze
        val effectiveMuted = performance.muteAllAudio || slotConfig.muted
        val effectiveScale = if (!isBackground) 1.0f else performance.resolutionScale

        applyNativeAudioMute(webView, effectiveMuted)
        val updateJs = BrowserGovernorScript.buildUpdateCall(
            tickIntervalMs = effectiveTickMs,
            resolutionScale = effectiveScale,
            skipDraw = effectiveSkipDraw,
            fullIpcFreeze = effectiveFullIpcFreeze,
            isBackground = isBackground,
            headlessDetached = willBeDetached,
            coalesceTimers = performance.coalesceBackgroundTimers,
            silentAudioAnchor = performance.silentAudioAnchor,
            muted = effectiveMuted,
            spoofVisibility = performance.spoofVisibility
        )
        webView.evaluateJavascript(updateJs, null)

        updateSlotState(slotIndex) {
            it.copy(
                targetTickIntervalMs = effectiveTickMs,
                isSkippingDraw = effectiveSkipDraw,
                isFullIpcFrozen = effectiveFullIpcFreeze,
                isHeadlessDetached = willBeDetached
            )
        }
    }

    private fun computeLogicalViewportDp(): Pair<Int, Int> {
        val dm = appContext.resources.displayMetrics
        val density = dm.density.coerceAtLeast(1f)
        val wPx = if (hostContainer.width > 100) hostContainer.width else dm.widthPixels
        val hPx = if (hostContainer.height > 100) hostContainer.height else dm.heightPixels
        return ((wPx / density).toInt().coerceAtLeast(360)) to ((hPx / density).toInt().coerceAtLeast(640))
    }

    private fun computeTargetTickIntervalMs(slotIndex: Int, performance: PerformanceConfig): Long {
        // Active viewed slot ALWAYS runs smoothly for effortless login & interaction!
        if (viewedSlotIndex == slotIndex) {
            return if (performance.boostViewedTab) 16L else minOf(33L, performance.backgroundTickIntervalMs)
        }
        return performance.backgroundTickIntervalMs
    }

    private fun computeSkipDraw(slotIndex: Int, performance: PerformanceConfig): Boolean {
        if (viewedSlotIndex == slotIndex) return false
        return performance.skipBackgroundWebGlDraw
    }

    private fun applyUserAgent(webView: WebView, desktop: Boolean) {
        webView.settings.userAgentString = if (desktop) {
            DESKTOP_USER_AGENT
        } else {
            WebSettings.getDefaultUserAgent(appContext)
        }
    }

    private fun applyNativeAudioMute(webView: WebView, muted: Boolean) {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MUTE_AUDIO)) {
            runCatching { WebViewCompat.setAudioMuted(webView, muted) }
        }
    }

    private fun getCookieManagerForSlot(webView: WebView): CookieManager {
        return if (isMultiProfileSupported) {
            runCatching { WebViewCompat.getProfile(webView).cookieManager }
                .getOrElse { CookieManager.getInstance() }
        } else {
            CookieManager.getInstance()
        }
    }

    private fun flushCookiesForSlot(slotIndex: Int) {
        if (isMultiProfileSupported) {
            runCatching {
                ProfileStore.getInstance().getProfile("slot_$slotIndex")?.cookieManager?.flush()
            }
        } else {
            runCatching { CookieManager.getInstance().flush() }
        }
    }

    private fun updateSlotState(
        slotIndex: Int,
        transform: (SlotRuntimeState) -> SlotRuntimeState
    ) {
        _slotStates.update { current ->
            val old = current[slotIndex] ?: SlotRuntimeState(slotIndex = slotIndex)
            current + (slotIndex to transform(old))
        }
    }

    private inner class SlotJsBridge(private val slotId: Int) {
        @JavascriptInterface
        fun onHeartbeat(
            reportedSlotId: Int,
            measuredFpsX10: Int,
            title: String,
            wsOpenCount: Int,
            wsEverConnected: Boolean,
            lastWsMsgAgeSec: Int
        ) {
            val id = if (reportedSlotId in 1..SLOT_COUNT) reportedSlotId else slotId
            val now = System.currentTimeMillis()
            mainHandler.post {
                updateSlotState(id) { state ->
                    if (state.status == SlotStatus.IDLE) return@updateSlotState state
                    val openSockets = wsOpenCount.coerceAtLeast(0)
                    val everConn = state.wsEverConnected || wsEverConnected || openSockets > 0
                    val lastMsgMs = if (lastWsMsgAgeSec >= 0) {
                        now - (lastWsMsgAgeSec * 1000L)
                    } else {
                        state.lastWsMessageMs
                    }
                    val disconnectedSince = when {
                        openSockets > 0 -> null
                        everConn && state.wsDisconnectedSinceMs == null -> now
                        everConn -> state.wsDisconnectedSinceMs
                        else -> null
                    }
                    state.copy(
                        status = SlotStatus.ACTIVE,
                        measuredFpsX10 = measuredFpsX10.coerceAtLeast(0),
                        pageTitle = title.takeIf { it.isNotBlank() } ?: state.pageTitle,
                        lastHeartbeatMs = now,
                        wsOpenCount = openSockets,
                        wsEverConnected = everConn,
                        lastWsMessageMs = lastMsgMs,
                        wsDisconnectedSinceMs = disconnectedSince
                    )
                }
            }
        }
    }
}
