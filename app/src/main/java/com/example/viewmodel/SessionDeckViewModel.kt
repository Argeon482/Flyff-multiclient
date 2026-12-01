package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppTab
import com.example.data.PerformanceConfig
import com.example.data.PowerPreset
import com.example.data.SLOT_COUNT
import com.example.data.SessionDeckUiState
import com.example.data.SessionPreferencesRepository
import com.example.data.SlotConfig
import com.example.data.SlotRuntimeState
import com.example.data.SlotStatus
import com.example.data.formatTickRate
import com.example.engine.DeviceTelemetryMonitor
import com.example.engine.SessionPoolHolder
import com.example.engine.WebViewSessionPool
import com.example.service.SessionKeeperService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SessionDeckViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = SessionPreferencesRepository(appContext)
    val sessionPool: WebViewSessionPool = SessionPoolHolder.get(appContext)
    private val telemetryMonitor = DeviceTelemetryMonitor(appContext)

    private val _uiState = MutableStateFlow(SessionDeckUiState())
    val uiState: StateFlow<SessionDeckUiState> = _uiState.asStateFlow()

    private var lastShedActionMs = 0L
    private val lastAutoReconnectMs = mutableMapOf<Int, Long>()

    init {
        telemetryMonitor.start()

        viewModelScope.launch {
            combine(
                repository.slotConfigsFlow,
                repository.performanceConfigFlow,
                sessionPool.slotStates,
                telemetryMonitor.telemetry,
                SessionKeeperService.isRunning
            ) { configs, perf, runtimeStates, telemetry, fgRunning ->
                CombinedSnapshot(configs, perf, runtimeStates, telemetry, fgRunning)
            }.collect { snap ->
                val stage = evaluateThermalStage(
                    perf = snap.perf,
                    tempC = snap.telemetry.batteryTempCelsius,
                    severity = snap.telemetry.thermalSeverity,
                    currentStage = _uiState.value.thermalStage
                )
                val effectivePerf = applyThermalStageOverrides(snap.perf, stage)

                val prevStage = _uiState.value.thermalStage
                val stageToast = if (stage > prevStage && stage >= 1) {
                    val tempStr = "%.1f".format(snap.telemetry.batteryTempCelsius)
                    when (stage) {
                        1 -> "Thermal Guard Stage 1 ($tempStr°C): Deep Freeze 0.2 FPS + Full IPC Freeze"
                        2 -> "Thermal Guard Stage 2 ($tempStr°C): Deep Hibernation 0 FPS (30s) + Full IPC Freeze"
                        else -> "Thermal Guard Stage 3 ($tempStr°C): Emergency cooling engaged"
                    }
                } else {
                    null
                }

                _uiState.update { current ->
                    current.copy(
                        slotConfigs = snap.configs,
                        performance = snap.perf,
                        effectiveTickIntervalMs = effectivePerf.backgroundTickIntervalMs,
                        slotStates = snap.runtimeStates,
                        telemetry = snap.telemetry,
                        isForegroundServiceRunning = snap.fgRunning,
                        thermalStage = stage,
                        snackbarMessage = stageToast ?: current.snackbarMessage
                    )
                }

                sessionPool.updatePerformanceConfig(effectivePerf, snap.configs)
                handleThermalSlotShedding(
                    perf = snap.perf,
                    effectivePerf = effectivePerf,
                    stage = stage,
                    tempC = snap.telemetry.batteryTempCelsius,
                    configs = snap.configs,
                    runtimeStates = snap.runtimeStates
                )

                val onlineCount = snap.runtimeStates.values.count {
                    it.status == SlotStatus.ACTIVE || it.status == SlotStatus.LOADING
                }
                syncForegroundService(effectivePerf, onlineCount, snap.telemetry.batteryTempCelsius, stage)
            }
        }

        // 1-second clock ticker for live uptime counters, thermal checks, and WebSocket watchdog
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val now = System.currentTimeMillis()
                _uiState.update { it.copy(nowMs = now) }
                if ((now / 1000L) % 5L == 0L) {
                    telemetryMonitor.refreshThermalStatus()
                }
                checkWebSocketWatchdog(now)
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
        syncViewedWebView()
    }

    fun selectViewerSlot(slotIndex: Int, openViewer: Boolean = false) {
        _uiState.update {
            it.copy(
                selectedViewerSlot = slotIndex,
                currentTab = if (openViewer) AppTab.VIEWER else it.currentTab
            )
        }
        syncViewedWebView()
    }

    fun startSlot(slotIndex: Int) {
        val state = _uiState.value
        val config = state.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        val effective = applyThermalStageOverrides(state.performance, state.thermalStage)
        _uiState.update { it.copy(thermalPausedSlots = it.thermalPausedSlots - slotIndex) }
        sessionPool.startSlot(config, effective)
        syncViewedWebView()
    }

    fun stopSlot(slotIndex: Int) {
        _uiState.update { it.copy(thermalPausedSlots = it.thermalPausedSlots - slotIndex) }
        sessionPool.stopSlot(slotIndex, thermalPaused = false)
        syncViewedWebView()
    }

    fun startAllSlots() {
        val state = _uiState.value
        // Stagger startup by 550ms per slot to avoid an initial CPU/thermal turbo spike
        viewModelScope.launch {
            _uiState.update { it.copy(thermalPausedSlots = emptySet()) }
            state.slotConfigs.forEachIndexed { index, slot ->
                val cur = _uiState.value
                val effective = applyThermalStageOverrides(cur.performance, cur.thermalStage)
                sessionPool.startSlot(slot, effective)
                if (index < state.slotConfigs.lastIndex) {
                    delay(550L)
                }
            }
            syncViewedWebView()
        }
    }

    fun stopAllSlots() {
        _uiState.update { it.copy(thermalPausedSlots = emptySet()) }
        (1..SLOT_COUNT).forEach { sessionPool.stopSlot(it, thermalPaused = false) }
        SessionKeeperService.stop(appContext)
        syncViewedWebView()
    }

    fun reloadSlot(slotIndex: Int) {
        val config = _uiState.value.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        sessionPool.reloadSlot(slotIndex, config)
    }

    fun goBackInCurrentViewer(): Boolean {
        val state = _uiState.value
        if (state.currentTab != AppTab.VIEWER) return false
        return sessionPool.goBackInSlot(state.selectedViewerSlot)
    }

    fun toggleSlotMute(slotIndex: Int) {
        val config = _uiState.value.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        val updated = config.copy(muted = !config.muted)
        viewModelScope.launch {
            repository.saveSlotConfig(updated)
            sessionPool.updateSlotConfig(updated)
        }
    }

    fun toggleSlotDesktopUa(slotIndex: Int) {
        val config = _uiState.value.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        val updated = config.copy(desktopUserAgent = !config.desktopUserAgent)
        viewModelScope.launch {
            repository.saveSlotConfig(updated)
            sessionPool.updateSlotConfig(updated)
        }
    }

    fun openSlotConfigDialog(slotIndex: Int) {
        _uiState.update { it.copy(editingSlotIndex = slotIndex) }
    }

    fun closeSlotConfigDialog() {
        _uiState.update { it.copy(editingSlotIndex = null) }
    }

    fun saveSlotConfig(slotConfig: SlotConfig) {
        viewModelScope.launch {
            repository.saveSlotConfig(slotConfig)
            sessionPool.updateSlotConfig(slotConfig)
            _uiState.update {
                it.copy(
                    editingSlotIndex = null,
                    snackbarMessage = "Saved Slot ${slotConfig.slotIndex} (${slotConfig.name})"
                )
            }
        }
    }

    fun requestClearSlotCookies(slotIndex: Int) {
        _uiState.update { it.copy(clearingCookiesSlotIndex = slotIndex) }
    }

    fun cancelClearSlotCookies() {
        _uiState.update { it.copy(clearingCookiesSlotIndex = null) }
    }

    fun confirmClearSlotCookies() {
        val slotIndex = _uiState.value.clearingCookiesSlotIndex ?: return
        sessionPool.clearSlotCookies(slotIndex)
        _uiState.update {
            it.copy(
                clearingCookiesSlotIndex = null,
                snackbarMessage = "Cleared isolated cookies for Slot $slotIndex"
            )
        }
    }

    fun selectPowerPreset(preset: PowerPreset) {
        val updated = _uiState.value.performance.copy(
            preset = preset,
            backgroundTickIntervalMs = preset.tickIntervalMs,
            resolutionScale = preset.resolutionScale,
            skipBackgroundWebGlDraw = preset.skipBackgroundDraw,
            fullWebGlIpcFreeze = preset.fullWebGlIpcFreeze,
            headlessDetachBackground = preset.headlessDetachBackground,
            coalesceBackgroundTimers = preset.coalesceTimers,
            boostViewedTab = preset.boostViewedTabDefault
        )
        savePerformance(updated)
    }

    fun cycleQuickPowerPreset() {
        val current = _uiState.value.performance.preset
        val next = when (current) {
            PowerPreset.HIBERNATE -> PowerPreset.ARCTIC_PULSE
            PowerPreset.ARCTIC_PULSE -> PowerPreset.DEEP_FREEZE
            PowerPreset.DEEP_FREEZE -> PowerPreset.ULTRA_ECO
            PowerPreset.ULTRA_ECO -> PowerPreset.ECO
            PowerPreset.ECO -> PowerPreset.LOW
            PowerPreset.LOW -> PowerPreset.BALANCED
            PowerPreset.BALANCED -> PowerPreset.INTERACTIVE
            PowerPreset.INTERACTIVE -> PowerPreset.HIBERNATE
        }
        selectPowerPreset(next)
    }

    fun updatePerformance(transform: (PerformanceConfig) -> PerformanceConfig) {
        savePerformance(transform(_uiState.value.performance))
    }

    private var isPipMode = false

    fun toggleStealthMode(enabled: Boolean) {
        _uiState.update { it.copy(isStealthMode = enabled) }
        syncViewedWebView()
    }

    fun setPipMode(enabled: Boolean) {
        if (isPipMode == enabled) return
        isPipMode = enabled
        syncViewedWebView()
    }

    fun dismissSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun flushCookies() {
        sessionPool.flushAllCookies()
    }

    private fun savePerformance(config: PerformanceConfig) {
        viewModelScope.launch {
            repository.savePerformanceConfig(config)
        }
    }

    private fun syncViewedWebView() {
        val state = _uiState.value
        val activeViewerSlot = if (state.currentTab == AppTab.VIEWER && !state.isStealthMode && !isPipMode) {
            state.selectedViewerSlot
        } else {
            null
        }
        sessionPool.setViewedSlot(activeViewerSlot, state.slotConfigs)
    }

    /**
     * Hysteresis-backed 3-Stage Progressive Thermal Governor:
     * - Stage 0 (Cool): < target (exits stage 1 once cooled 1.0°C below target)
     * - Stage 1 (Warm): >= target or OS thermal MODERATE -> forces Deep Freeze (0.2 FPS + Full IPC Freeze)
     * - Stage 2 (Hot): >= target + 2.0°C or OS thermal SEVERE -> forces Deep Hibernation (0 FPS / 30s + Full IPC Freeze)
     * - Stage 3 (Critical): >= target + 3.5°C AND opt-in thermalAutoShedSlots -> pauses highest-numbered slots until cooled
     * Note: Never forces Experimental Headless Detach, so background sockets stay connected.
     */
    private fun evaluateThermalStage(
        perf: PerformanceConfig,
        tempC: Float,
        severity: Int,
        currentStage: Int
    ): Int {
        if (!perf.autoThermalGuard) return 0
        val target = perf.thermalTargetCelsius

        return when {
            perf.thermalAutoShedSlots && (tempC >= target + 3.5f || severity >= 4) -> 3
            tempC >= target + 2.0f || severity >= 3 -> 2
            tempC >= target || severity >= 2 -> 1
            // Hysteresis: hold current stage until temp drops 1.0°C below threshold to avoid flapping
            currentStage == 3 && tempC >= target + 2.0f -> 3
            currentStage >= 2 && tempC >= target + 1.0f -> 2
            currentStage >= 1 && tempC >= target - 1.0f -> 1
            else -> 0
        }
    }

    private fun applyThermalStageOverrides(
        base: PerformanceConfig,
        stage: Int
    ): PerformanceConfig = when (stage) {
        1 -> base.copy(
            backgroundTickIntervalMs = maxOf(base.backgroundTickIntervalMs, PowerPreset.DEEP_FREEZE.tickIntervalMs),
            resolutionScale = minOf(base.resolutionScale, 0.50f),
            skipBackgroundWebGlDraw = true,
            fullWebGlIpcFreeze = true,
            muteAllAudio = true
        )
        2, 3 -> base.copy(
            backgroundTickIntervalMs = maxOf(base.backgroundTickIntervalMs, PowerPreset.HIBERNATE.tickIntervalMs),
            resolutionScale = 0.50f,
            skipBackgroundWebGlDraw = true,
            fullWebGlIpcFreeze = true,
            muteAllAudio = true
        )
        else -> base
    }

    private fun checkWebSocketWatchdog(nowMs: Long) {
        val state = _uiState.value
        if (!state.performance.webSocketWatchdog) return

        state.slotStates.forEach { (slotIdx, runtime) ->
            if (runtime.status != SlotStatus.ACTIVE) return@forEach
            val droppedAt = runtime.wsDisconnectedSinceMs ?: return@forEach
            if (!runtime.wsEverConnected || runtime.wsOpenCount > 0) return@forEach
            if ((nowMs - droppedAt) < 12_000L) return@forEach

            val lastAttempt = lastAutoReconnectMs[slotIdx] ?: 0L
            if ((nowMs - lastAttempt) < 45_000L) return@forEach

            val cfg = state.slotConfigs.firstOrNull { it.slotIndex == slotIdx } ?: return@forEach
            lastAutoReconnectMs[slotIdx] = nowMs
            sessionPool.markAutoReconnected(slotIdx)
            sessionPool.reloadSlot(slotIdx, cfg)
            _uiState.update {
                it.copy(snackbarMessage = "Slot $slotIdx WebSocket dropped — auto-reconnecting")
            }
        }
    }

    private fun handleThermalSlotShedding(
        perf: PerformanceConfig,
        effectivePerf: PerformanceConfig,
        stage: Int,
        tempC: Float,
        configs: List<SlotConfig>,
        runtimeStates: Map<Int, SlotRuntimeState>
    ) {
        val now = System.currentTimeMillis()
        val paused = _uiState.value.thermalPausedSlots

        // Stage 3: pause highest-numbered active slot (6 then 5), max 1 every 30s
        if (stage == 3 && perf.thermalAutoShedSlots && (now - lastShedActionMs) >= 30_000L) {
            val victim = listOf(6, 5).firstOrNull { slotIdx ->
                val st = runtimeStates[slotIdx]?.status
                st == SlotStatus.ACTIVE || st == SlotStatus.LOADING
            }
            if (victim != null) {
                lastShedActionMs = now
                sessionPool.stopSlot(victim, thermalPaused = true)
                _uiState.update {
                    it.copy(
                        thermalPausedSlots = it.thermalPausedSlots + victim,
                        snackbarMessage = "Thermal Stage 3 (${"%.1f".format(tempC)}°C): Paused Slot $victim until cooled"
                    )
                }
            }
            return
        }

        // Auto-recover paused slots once phone has cooled below target + 1.0°C
        if (paused.isNotEmpty() && tempC <= (perf.thermalTargetCelsius + 1.0f) && (now - lastShedActionMs) >= 15_000L) {
            val restoreSlot = paused.minOrNull() ?: return
            val cfg = configs.firstOrNull { it.slotIndex == restoreSlot } ?: return
            lastShedActionMs = now
            sessionPool.startSlot(cfg, effectivePerf)
            _uiState.update {
                it.copy(
                    thermalPausedSlots = it.thermalPausedSlots - restoreSlot,
                    snackbarMessage = "Cooled to ${"%.1f".format(tempC)}°C: Resumed Slot $restoreSlot"
                )
            }
        }
    }

    private fun syncForegroundService(
        effectivePerf: PerformanceConfig,
        onlineCount: Int,
        tempC: Float,
        stage: Int
    ) {
        if (effectivePerf.foregroundGuardEnabled && onlineCount > 0) {
            val rateLabel = formatTickRate(effectivePerf.backgroundTickIntervalMs)
            val stageSuffix = if (stage > 0) " • S$stage" else ""
            SessionKeeperService.startOrUpdate(
                context = appContext,
                onlineCount = onlineCount,
                modeLabel = "$rateLabel • ${"%.1f".format(tempC)}°C$stageSuffix"
            )
        } else if (!effectivePerf.foregroundGuardEnabled || onlineCount == 0) {
            if (SessionKeeperService.isRunning.value) {
                SessionKeeperService.stop(appContext)
            }
        }
    }

    override fun onCleared() {
        telemetryMonitor.stop()
        sessionPool.flushAllCookies()
        // Keep singleton WebViewSessionPool alive if the Foreground Service is still guarding sessions!
        if (!SessionKeeperService.isRunning.value) {
            sessionPool.destroyAll()
        }
        super.onCleared()
    }

    private data class CombinedSnapshot(
        val configs: List<SlotConfig>,
        val perf: PerformanceConfig,
        val runtimeStates: Map<Int, SlotRuntimeState>,
        val telemetry: com.example.data.DeviceTelemetry,
        val fgRunning: Boolean
    )
}
