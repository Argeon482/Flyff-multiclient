package com.example.data

const val DEFAULT_GAME_URL = "https://universe.flyff.com/play"
const val SLOT_COUNT = 6

enum class AppTab {
    DECK,
    VIEWER,
    POWER
}

enum class ThermalTrend(val arrow: String, val label: String) {
    COOLING("↓", "Cooling"),
    STEADY("→", "Steady"),
    HEATING("↑", "Heating")
}

enum class PowerPreset(
    val displayName: String,
    val shortBadge: String,
    val tickIntervalMs: Long,
    val resolutionScale: Float,
    val skipBackgroundDraw: Boolean,
    val fullWebGlIpcFreeze: Boolean,
    val headlessDetachBackground: Boolean,
    val coalesceTimers: Boolean,
    val boostViewedTabDefault: Boolean,
    val description: String
) {
    HIBERNATE(
        displayName = "Deep Hibernation",
        shortBadge = "0 FPS (30s) • Zero-IPC",
        tickIntervalMs = 30_000L,
        resolutionScale = 0.50f,
        skipBackgroundDraw = true,
        fullWebGlIpcFreeze = true,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Lowest possible CPU heat. 1 staggered tick per 30s + full WebGL state/IPC freeze while views stay attached for stable sockets."
    ),
    ARCTIC_PULSE(
        displayName = "Arctic Pulse",
        shortBadge = "0.1 FPS (10s) • Zero-IPC",
        tickIntervalMs = 10_000L,
        resolutionScale = 0.50f,
        skipBackgroundDraw = true,
        fullWebGlIpcFreeze = true,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Ultra-cool 10-second staggered ticks with full WebGL IPC freeze and attached stability."
    ),
    DEEP_FREEZE(
        displayName = "Deep Freeze",
        shortBadge = "0.2 FPS (5s) • Zero-IPC",
        tickIntervalMs = 5_000L,
        resolutionScale = 0.65f,
        skipBackgroundDraw = true,
        fullWebGlIpcFreeze = true,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Recommended balance for 6 AFK accounts. 1 tick per 5s, full WebGL IPC freeze, normal login when viewed."
    ),
    ULTRA_ECO(
        displayName = "Ultra Eco",
        shortBadge = "0.5 FPS (2s) • Zero-IPC",
        tickIntervalMs = 2_000L,
        resolutionScale = 0.70f,
        skipBackgroundDraw = true,
        fullWebGlIpcFreeze = true,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Cool 2-second ticks with full WebGL IPC freeze for tighter server heartbeat tolerances."
    ),
    ECO(
        displayName = "Eco AFK",
        shortBadge = "1 FPS • Zero-IPC",
        tickIntervalMs = 1_000L,
        resolutionScale = 0.80f,
        skipBackgroundDraw = true,
        fullWebGlIpcFreeze = true,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "1 FPS heartbeat with frozen background WebGL state & draw calls."
    ),
    LOW(
        displayName = "Low Power",
        shortBadge = "5 FPS • Light",
        tickIntervalMs = 200L,
        resolutionScale = 0.85f,
        skipBackgroundDraw = false,
        fullWebGlIpcFreeze = false,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Light background visuals with 5 FPS cap."
    ),
    BALANCED(
        displayName = "Balanced",
        shortBadge = "15 FPS • Smooth",
        tickIntervalMs = 67L,
        resolutionScale = 0.90f,
        skipBackgroundDraw = false,
        fullWebGlIpcFreeze = false,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Responsive enough for quick shop checks and buff refreshes."
    ),
    INTERACTIVE(
        displayName = "Interactive",
        shortBadge = "60 FPS • Full",
        tickIntervalMs = 16L,
        resolutionScale = 1.0f,
        skipBackgroundDraw = false,
        fullWebGlIpcFreeze = false,
        headlessDetachBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Full speed on all tabs for active multi-client play."
    );

    companion object {
        fun fromName(name: String?): PowerPreset =
            entries.firstOrNull { it.name == name } ?: DEEP_FREEZE
    }
}

fun formatTickRate(intervalMs: Long): String = when {
    intervalMs >= 25_000L -> "0 FPS (30s)"
    intervalMs >= 9_500L -> "0.1 FPS"
    intervalMs >= 4_500L -> "0.2 FPS"
    intervalMs >= 1_800L -> "0.5 FPS"
    intervalMs >= 900L -> "1 FPS"
    intervalMs >= 450L -> "2 FPS"
    intervalMs >= 180L -> "5 FPS"
    intervalMs >= 90L -> "10 FPS"
    intervalMs >= 55L -> "15 FPS"
    intervalMs >= 28L -> "30 FPS"
    else -> "60 FPS"
}

fun formatMeasuredFps(fpsX10: Int): String {
    if (fpsX10 <= 0) return "0.0 FPS"
    return if (fpsX10 < 10) {
        "0.${fpsX10} FPS"
    } else {
        "${fpsX10 / 10} FPS"
    }
}

data class PerformanceConfig(
    val preset: PowerPreset = PowerPreset.DEEP_FREEZE,
    val backgroundTickIntervalMs: Long = PowerPreset.DEEP_FREEZE.tickIntervalMs,
    val resolutionScale: Float = PowerPreset.DEEP_FREEZE.resolutionScale,
    val skipBackgroundWebGlDraw: Boolean = PowerPreset.DEEP_FREEZE.skipBackgroundDraw,
    val fullWebGlIpcFreeze: Boolean = PowerPreset.DEEP_FREEZE.fullWebGlIpcFreeze,
    val headlessDetachBackground: Boolean = false,
    val coalesceBackgroundTimers: Boolean = false,
    val blockAudioDownloads: Boolean = true,
    val silentAudioAnchor: Boolean = true,
    val webSocketWatchdog: Boolean = true,
    val autoEnterPipOnMinimize: Boolean = false,
    val boostViewedTab: Boolean = true,
    val muteAllAudio: Boolean = true,
    val spoofVisibility: Boolean = true,
    val autoThermalGuard: Boolean = true,
    val thermalTargetCelsius: Float = 38.0f,
    val thermalAutoShedSlots: Boolean = false,
    val keepScreenAwake: Boolean = true,
    val foregroundGuardEnabled: Boolean = true,
    val useDarkTheme: Boolean = true
)

data class SlotConfig(
    val slotIndex: Int,
    val name: String,
    val url: String = DEFAULT_GAME_URL,
    val muted: Boolean = true,
    val desktopUserAgent: Boolean = false
) {
    val profileName: String
        get() = "slot_$slotIndex"
}

enum class SlotStatus {
    IDLE,
    LOADING,
    ACTIVE,
    ERROR
}

data class SlotRuntimeState(
    val slotIndex: Int,
    val status: SlotStatus = SlotStatus.IDLE,
    val pageTitle: String = "",
    val currentUrl: String = DEFAULT_GAME_URL,
    val loadProgress: Int = 0,
    val measuredFpsX10: Int = 0,
    val isUsingIsolatedProfile: Boolean = true,
    val profileName: String = "slot_$slotIndex",
    val startedAtMs: Long? = null,
    val lastHeartbeatMs: Long? = null,
    val targetTickIntervalMs: Long = PowerPreset.DEEP_FREEZE.tickIntervalMs,
    val isSkippingDraw: Boolean = false,
    val isFullIpcFrozen: Boolean = false,
    val isHeadlessDetached: Boolean = false,
    val isThermalPaused: Boolean = false,
    val wsOpenCount: Int = 0,
    val wsEverConnected: Boolean = false,
    val lastWsMessageMs: Long? = null,
    val wsDisconnectedSinceMs: Long? = null,
    val autoReconnectCount: Int = 0,
    val errorMessage: String? = null,
    val canGoBack: Boolean = false
)

data class DeviceTelemetry(
    val batteryPercent: Int = 100,
    val batteryTempCelsius: Float = 30.0f,
    val isCharging: Boolean = false,
    val thermalLabel: String = "Nominal",
    val thermalSeverity: Int = 0,
    val thermalTrend: ThermalTrend = ThermalTrend.STEADY,
    val webViewVersion: String = "System WebView",
    val multiProfileSupported: Boolean = true
)

data class SessionDeckUiState(
    val currentTab: AppTab = AppTab.DECK,
    val selectedViewerSlot: Int = 1,
    val slotConfigs: List<SlotConfig> = defaultSlotConfigs(),
    val slotStates: Map<Int, SlotRuntimeState> = defaultSlotStates(),
    val performance: PerformanceConfig = PerformanceConfig(),
    val effectiveTickIntervalMs: Long = PerformanceConfig().backgroundTickIntervalMs,
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val isStealthMode: Boolean = false,
    val isForegroundServiceRunning: Boolean = false,
    val thermalStage: Int = 0,
    val thermalPausedSlots: Set<Int> = emptySet(),
    val editingSlotIndex: Int? = null,
    val clearingCookiesSlotIndex: Int? = null,
    val nowMs: Long = System.currentTimeMillis(),
    val snackbarMessage: String? = null
) {
    val onlineCount: Int
        get() = slotStates.values.count {
            it.status == SlotStatus.ACTIVE || it.status == SlotStatus.LOADING
        }

    val wsLiveCount: Int
        get() = slotStates.values.count { it.wsOpenCount > 0 }

    val thermalStageLabel: String
        get() = when (thermalStage) {
            1 -> "Stage 1: Deep Freeze"
            2 -> "Stage 2: Hibernate 30s"
            3 -> "Stage 3: Slot Shedding"
            else -> "Cool"
        }
}

fun defaultSlotConfigs(): List<SlotConfig> = (1..SLOT_COUNT).map { index ->
    SlotConfig(
        slotIndex = index,
        name = "Character $index",
        url = DEFAULT_GAME_URL,
        muted = true,
        desktopUserAgent = false
    )
}

fun defaultSlotStates(): Map<Int, SlotRuntimeState> = (1..SLOT_COUNT).associateWith { index ->
    SlotRuntimeState(slotIndex = index)
}
