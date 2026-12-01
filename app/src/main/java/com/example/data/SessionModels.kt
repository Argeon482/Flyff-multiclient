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
    val microViewportBackground: Boolean,
    val coalesceTimers: Boolean,
    val boostViewedTabDefault: Boolean,
    val description: String
) {
    ARCTIC_PULSE(
        displayName = "Arctic Pulse",
        shortBadge = "0.1 FPS (10s) • 64px",
        tickIntervalMs = 10_000L,
        resolutionScale = 0.35f,
        skipBackgroundDraw = true,
        microViewportBackground = true,
        coalesceTimers = true,
        boostViewedTabDefault = false,
        description = "Maximum cooling. 1 staggered tick every 10s, 64px hidden tabs, full GPU & CSS freeze."
    ),
    DEEP_FREEZE(
        displayName = "Deep Freeze",
        shortBadge = "0.2 FPS (5s) • 64px",
        tickIntervalMs = 5_000L,
        resolutionScale = 0.35f,
        skipBackgroundDraw = true,
        microViewportBackground = true,
        coalesceTimers = true,
        boostViewedTabDefault = true,
        description = "Recommended for 6 AFK accounts. 1 tick every 5s, 64px background shrink, full WebGL freeze."
    ),
    ULTRA_ECO(
        displayName = "Ultra Eco",
        shortBadge = "0.5 FPS (2s) • 64px",
        tickIntervalMs = 2_000L,
        resolutionScale = 0.40f,
        skipBackgroundDraw = true,
        microViewportBackground = true,
        coalesceTimers = true,
        boostViewedTabDefault = true,
        description = "Very cool 2-second ticks with 64px hidden tabs and timer throttling."
    ),
    ECO(
        displayName = "Eco AFK",
        shortBadge = "1 FPS • 0.50x",
        tickIntervalMs = 1_000L,
        resolutionScale = 0.50f,
        skipBackgroundDraw = true,
        microViewportBackground = true,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "1 FPS heartbeat with frozen background GPU rendering."
    ),
    LOW(
        displayName = "Low Power",
        shortBadge = "5 FPS • 0.65x",
        tickIntervalMs = 200L,
        resolutionScale = 0.65f,
        skipBackgroundDraw = false,
        microViewportBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Light visuals with moderate CPU and GPU savings."
    ),
    BALANCED(
        displayName = "Balanced",
        shortBadge = "15 FPS • 0.80x",
        tickIntervalMs = 67L,
        resolutionScale = 0.80f,
        skipBackgroundDraw = false,
        microViewportBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Responsive enough for quick shop checks and buff refreshes."
    ),
    INTERACTIVE(
        displayName = "Interactive",
        shortBadge = "60 FPS • 1.0x",
        tickIntervalMs = 16L,
        resolutionScale = 1.0f,
        skipBackgroundDraw = false,
        microViewportBackground = false,
        coalesceTimers = false,
        boostViewedTabDefault = true,
        description = "Full speed for initial sign-in, positioning, and active play."
    );

    companion object {
        fun fromName(name: String?): PowerPreset =
            entries.firstOrNull { it.name == name } ?: DEEP_FREEZE
    }
}

fun formatTickRate(intervalMs: Long): String = when {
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
    val microViewportBackground: Boolean = PowerPreset.DEEP_FREEZE.microViewportBackground,
    val coalesceBackgroundTimers: Boolean = PowerPreset.DEEP_FREEZE.coalesceTimers,
    val blockAudioDownloads: Boolean = true,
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
    val isMicroViewport: Boolean = false,
    val isThermalPaused: Boolean = false,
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

    val thermalStageLabel: String
        get() = when (thermalStage) {
            1 -> "Stage 1: Deep Freeze"
            2 -> "Stage 2: Arctic Pulse"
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
