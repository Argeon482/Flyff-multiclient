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

private const val MICRO_VIEWPORT_PX = 64

private val BLOCKED_AUDIO_EXTENSIONS = listOf(
    ".mp3", ".ogg", ".wav", ".m4a", ".flac", ".aac"
)

class WebViewSessionPool(
    context: Context
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val webViews = mutableMapOf<Int, WebView>()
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
     * Persistent container keeping all active WebViews attached and View.VISIBLE so Chromium
     * does not suspend WebSockets when switching tabs. Hidden background WebViews are shrunk
     * to 64x64px micro-viewports behind an opaque backdrop to slash VRAM & compositor heat.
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
                applySlotPerformance(slotConfig.slotIndex, slotConfig, performance)
                updateVisibilityAndSizing()
                return@post
            }

            val created = createIsolatedWebView(slotConfig, performance)
            webViews[slotConfig.slotIndex] = created
            val isViewed = slotConfig.slotIndex == viewedSlotIndex
            val useMicro = !isViewed && performance.microViewportBackground
            val lp = if (useMicro) {
                FrameLayout.LayoutParams(MICRO_VIEWPORT_PX, MICRO_VIEWPORT_PX)
            } else {
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            hostContainer.addView(created, lp)
            updateSlotState(slotConfig.slotIndex) {
                it.copy(
                    status = SlotStatus.LOADING,
                    currentUrl = slotConfig.url,
                    loadProgress = 10,
                    startedAtMs = System.currentTimeMillis(),
                    errorMessage = null,
                    isUsingIsolatedProfile = isMultiProfileSupported,
                    profileName = slotConfig.profileName,
                    isMicroViewport = useMicro,
                    isThermalPaused = false
                )
            }
            updateVisibilityAndSizing()
            created.loadUrl(slotConfig.url)
        }
    }

    fun stopSlot(slotIndex: Int, thermalPaused: Boolean = false) {
        mainHandler.post {
            val webView = webViews.remove(slotIndex)
            if (webView != null) {
                flushCookiesForSlot(slotIndex)
                hostContainer.removeView(webView)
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
                    isMicroViewport = false,
                    isThermalPaused = thermalPaused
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
                applyUserAgent(webView, slotConfig.desktopUserAgent)
                updateSlotState(slotIndex) {
                    it.copy(status = SlotStatus.LOADING, loadProgress = 10, errorMessage = null)
                }
                webView.reload()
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
                webView.reload()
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
            updateVisibilityAndSizing()
            allSlotConfigs.forEach { cfg ->
                lastSlotConfigs[cfg.slotIndex] = cfg
                if (webViews.containsKey(cfg.slotIndex)) {
                    applySlotPerformance(cfg.slotIndex, cfg, performance)
                }
            }
        }
    }

    fun setViewedSlot(slotIndex: Int?, allSlotConfigs: List<SlotConfig>) {
        mainHandler.post {
            viewedSlotIndex = slotIndex
            updateVisibilityAndSizing()
            allSlotConfigs.forEach { cfg ->
                if (webViews.containsKey(cfg.slotIndex)) {
                    applySlotPerformance(cfg.slotIndex, cfg, currentPerformance)
                }
            }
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
            webViews[slotIndex]?.let { wv ->
                wv.clearCache(true)
                wv.clearHistory()
                val targetUrl = lastSlotConfigs[slotIndex]?.url ?: return@let
                wv.loadUrl(targetUrl)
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
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            javaScriptCanOpenWindowsAutomatically = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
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
        val effectiveMicro = isBackground && performance.microViewportBackground

        applyNativeAudioMute(webView, effectiveMuted)

        val initScript = BrowserGovernorScript.buildDocumentStartScript(
            slotIndex = slotConfig.slotIndex,
            tickIntervalMs = effectiveTickMs,
            resolutionScale = performance.resolutionScale,
            skipDraw = effectiveSkipDraw,
            isBackground = isBackground,
            microViewport = effectiveMicro,
            coalesceTimers = performance.coalesceBackgroundTimers,
            muted = effectiveMuted,
            spoofVisibility = performance.spoofVisibility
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

    private fun injectGovernor(webView: WebView, slotIndex: Int) {
        val cfg = lastSlotConfigs[slotIndex] ?: return
        val perf = currentPerformance
        val isBackground = viewedSlotIndex != slotIndex
        val effectiveTickMs = computeTargetTickIntervalMs(slotIndex, perf)
        val effectiveSkipDraw = computeSkipDraw(slotIndex, perf)
        val effectiveMuted = perf.muteAllAudio || cfg.muted
        val effectiveMicro = isBackground && perf.microViewportBackground
        val script = BrowserGovernorScript.buildDocumentStartScript(
            slotIndex = slotIndex,
            tickIntervalMs = effectiveTickMs,
            resolutionScale = perf.resolutionScale,
            skipDraw = effectiveSkipDraw,
            isBackground = isBackground,
            microViewport = effectiveMicro,
            coalesceTimers = perf.coalesceBackgroundTimers,
            muted = effectiveMuted,
            spoofVisibility = perf.spoofVisibility
        )
        webView.evaluateJavascript(script, null)
    }

    private fun applySlotPerformance(
        slotIndex: Int,
        slotConfig: SlotConfig,
        performance: PerformanceConfig
    ) {
        val webView = webViews[slotIndex] ?: return
        val isBackground = viewedSlotIndex != slotIndex
        val effectiveTickMs = computeTargetTickIntervalMs(slotIndex, performance)
        val effectiveSkipDraw = computeSkipDraw(slotIndex, performance)
        val effectiveMuted = performance.muteAllAudio || slotConfig.muted
        val effectiveMicro = isBackground && performance.microViewportBackground
        val effectiveScale = if (!isBackground && performance.boostViewedTab) {
            performance.resolutionScale.coerceAtLeast(0.75f)
        } else {
            performance.resolutionScale
        }

        applyNativeAudioMute(webView, effectiveMuted)
        val updateJs = BrowserGovernorScript.buildUpdateCall(
            tickIntervalMs = effectiveTickMs,
            resolutionScale = effectiveScale,
            skipDraw = effectiveSkipDraw,
            isBackground = isBackground,
            microViewport = effectiveMicro,
            coalesceTimers = performance.coalesceBackgroundTimers,
            muted = effectiveMuted,
            spoofVisibility = performance.spoofVisibility
        )
        webView.evaluateJavascript(updateJs, null)

        updateSlotState(slotIndex) {
            it.copy(
                targetTickIntervalMs = effectiveTickMs,
                isSkippingDraw = effectiveSkipDraw,
                isMicroViewport = effectiveMicro
            )
        }
    }

    private fun computeTargetTickIntervalMs(slotIndex: Int, performance: PerformanceConfig): Long {
        return if (viewedSlotIndex == slotIndex && performance.boostViewedTab) {
            minOf(33L, performance.backgroundTickIntervalMs) // Boost viewed tab to >=30 FPS
        } else {
            performance.backgroundTickIntervalMs
        }
    }

    private fun computeSkipDraw(slotIndex: Int, performance: PerformanceConfig): Boolean {
        if (!performance.skipBackgroundWebGlDraw) return false
        return viewedSlotIndex != slotIndex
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

    private fun updateVisibilityAndSizing() {
        backdropView.elevation = 5f
        backdropView.bringToFront()
        val shrinkHidden = currentPerformance.microViewportBackground

        webViews.forEach { (slotIdx, wv) ->
            val isViewed = slotIdx == viewedSlotIndex
            val targetW = if (!isViewed && shrinkHidden) MICRO_VIEWPORT_PX else FrameLayout.LayoutParams.MATCH_PARENT
            val targetH = if (!isViewed && shrinkHidden) MICRO_VIEWPORT_PX else FrameLayout.LayoutParams.MATCH_PARENT
            val currentLp = wv.layoutParams
            if (currentLp == null || currentLp.width != targetW || currentLp.height != targetH) {
                wv.layoutParams = FrameLayout.LayoutParams(targetW, targetH)
            }

            wv.visibility = View.VISIBLE
            wv.elevation = if (isViewed) 10f else 0f
            wv.isClickable = isViewed
            wv.isFocusable = isViewed
            wv.isFocusableInTouchMode = isViewed
            wv.importantForAccessibility = if (isViewed) {
                View.IMPORTANT_FOR_ACCESSIBILITY_YES
            } else {
                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
            if (isViewed) {
                wv.bringToFront()
            }
        }
        hostContainer.requestLayout()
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
        fun onHeartbeat(reportedSlotId: Int, measuredFpsX10: Int, title: String) {
            val id = if (reportedSlotId in 1..SLOT_COUNT) reportedSlotId else slotId
            mainHandler.post {
                updateSlotState(id) { state ->
                    if (state.status == SlotStatus.IDLE) return@updateSlotState state
                    state.copy(
                        status = SlotStatus.ACTIVE,
                        measuredFpsX10 = measuredFpsX10.coerceAtLeast(0),
                        pageTitle = title.takeIf { it.isNotBlank() } ?: state.pageTitle,
                        lastHeartbeatMs = System.currentTimeMillis()
                    )
                }
            }
        }
    }
}
