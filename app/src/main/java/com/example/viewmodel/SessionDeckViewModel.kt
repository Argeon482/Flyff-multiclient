package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppTab
import com.example.data.PerformanceConfig
import com.example.data.PowerPreset
import com.example.data.SessionDeckUiState
import com.example.data.SessionPreferencesRepository
import com.example.data.SlotConfig
import com.example.engine.DeviceTelemetryMonitor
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
    val sessionPool = WebViewSessionPool(appContext)
    private val telemetryMonitor = DeviceTelemetryMonitor(appContext)

    private val _uiState = MutableStateFlow(SessionDeckUiState())
    val uiState: StateFlow<SessionDeckUiState> = _uiState.asStateFlow()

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
                _uiState.update { current ->
                    current.copy(
                        slotConfigs = snap.configs,
                        performance = snap.perf,
                        slotStates = snap.runtimeStates,
                        telemetry = snap.telemetry,
                        isForegroundServiceRunning = snap.fgRunning
                    )
                }

                sessionPool.updatePerformanceConfig(snap.perf, snap.configs)
                syncForegroundService(snap.perf, snap.runtimeStates.values.count {
                    it.status == com.example.data.SlotStatus.ACTIVE ||
                        it.status == com.example.data.SlotStatus.LOADING
                })
                checkAutoThermalGuard(snap.perf, snap.telemetry.batteryTempCelsius, snap.telemetry.thermalSeverity)
            }
        }

        // 1-second clock ticker for live uptime counters and thermal status checks
        viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                _uiState.update { it.copy(nowMs = System.currentTimeMillis()) }
                if ((System.currentTimeMillis() / 1000L) % 5L == 0L) {
                    telemetryMonitor.refreshThermalStatus()
                }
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
        sessionPool.startSlot(config, state.performance)
        syncViewedWebView()
    }

    fun stopSlot(slotIndex: Int) {
        sessionPool.stopSlot(slotIndex)
        syncViewedWebView()
    }

    fun startAllSlots() {
        val state = _uiState.value
        // Stagger launches slightly (350ms) to avoid a sudden CPU/memory spike on phone
        viewModelScope.launch {
            state.slotConfigs.forEachIndexed { index, slot ->
                sessionPool.startSlot(slot, _uiState.value.performance)
                if (index < state.slotConfigs.lastIndex) {
                    delay(350L)
                }
            }
            syncViewedWebView()
        }
    }

    fun stopAllSlots() {
        (1..6).forEach { sessionPool.stopSlot(it) }
        SessionKeeperService.stop(appContext)
        syncViewedWebView()
    }

    fun reloadSlot(slotIndex: Int) {
        val config = _uiState.value.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        sessionPool.reloadSlot(slotIndex, config)
    }

    fun navigateSlotUrl(slotIndex: Int, rawUrl: String) {
        val normalized = SessionPreferencesRepository.normalizeUrl(rawUrl)
        val config = _uiState.value.slotConfigs.firstOrNull { it.slotIndex == slotIndex } ?: return
        val updated = config.copy(url = normalized)
        viewModelScope.launch {
            repository.saveSlotConfig(updated)
            sessionPool.loadUrlInSlot(slotIndex, normalized)
        }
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
            backgroundFpsCap = preset.fpsCap,
            resolutionScale = preset.resolutionScale,
            skipBackgroundWebGlDraw = preset.skipBackgroundDraw
        )
        savePerformance(updated)
        _uiState.update { it.copy(thermalGuardTriggered = false) }
    }

    fun cycleQuickPowerPreset() {
        val current = _uiState.value.performance.preset
        val next = when (current) {
            PowerPreset.ULTRA_ECO -> PowerPreset.ECO
            PowerPreset.ECO -> PowerPreset.LOW
            PowerPreset.LOW -> PowerPreset.BALANCED
            PowerPreset.BALANCED -> PowerPreset.INTERACTIVE
            PowerPreset.INTERACTIVE -> PowerPreset.ULTRA_ECO
        }
        selectPowerPreset(next)
    }

    fun updatePerformance(transform: (PerformanceConfig) -> PerformanceConfig) {
        savePerformance(transform(_uiState.value.performance))
    }

    fun toggleStealthMode(enabled: Boolean) {
        _uiState.update { it.copy(isStealthMode = enabled) }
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
        val activeViewerSlot = if (state.currentTab == AppTab.VIEWER && !state.isStealthMode) {
            state.selectedViewerSlot
        } else {
            null
        }
        sessionPool.setViewedSlot(activeViewerSlot, state.slotConfigs)
    }

    private fun syncForegroundService(performance: PerformanceConfig, onlineCount: Int) {
        if (performance.foregroundGuardEnabled && onlineCount > 0) {
            SessionKeeperService.startOrUpdate(
                context = appContext,
                onlineCount = onlineCount,
                modeLabel = "${performance.preset.displayName} (${performance.backgroundFpsCap} FPS)"
            )
        } else if (!performance.foregroundGuardEnabled || onlineCount == 0) {
            if (SessionKeeperService.isRunning.value) {
                SessionKeeperService.stop(appContext)
            }
        }
    }

    private fun checkAutoThermalGuard(
        perf: PerformanceConfig,
        tempCelsius: Float,
        thermalSeverity: Int
    ) {
        if (!perf.autoThermalGuard) return
        val isHot = tempCelsius >= 42.0f || thermalSeverity >= 2
        if (isHot && perf.preset != PowerPreset.ULTRA_ECO) {
            selectPowerPreset(PowerPreset.ULTRA_ECO)
            _uiState.update {
                it.copy(
                    thermalGuardTriggered = true,
                    snackbarMessage = "Thermal Guard engaged Ultra Eco (1 FPS) at ${"%.1f".format(tempCelsius)}°C"
                )
            }
        }
    }

    override fun onCleared() {
        telemetryMonitor.stop()
        sessionPool.flushAllCookies()
        sessionPool.destroyAll()
        SessionKeeperService.stop(appContext)
        super.onCleared()
    }

    private data class CombinedSnapshot(
        val configs: List<SlotConfig>,
        val perf: PerformanceConfig,
        val runtimeStates: Map<Int, com.example.data.SlotRuntimeState>,
        val telemetry: com.example.data.DeviceTelemetry,
        val fgRunning: Boolean
    )
}
