package com.example.data

const val DEFAULT_GAME_URL = "https://universe.flyff.com/play"
const val SLOT_COUNT = 6

enum class AppTab {
    DECK,
    VIEWER,
    POWER
}

enum class PowerPreset(
    val displayName: String,
    val shortBadge: String,
    val fpsCap: Int,
    val resolutionScale: Float,
    val skipBackgroundDraw: Boolean,
    val description: String
) {
    ULTRA_ECO(
        displayName = "Ultra Eco",
        shortBadge = "1 FPS • 0.35x",
        fpsCap = 1,
        resolutionScale = 0.35f,
        skipBackgroundDraw = true,
        description = "Minimum heat & battery drain. Keeps game ticks & sockets alive at 1 FPS."
    ),
    ECO(
        displayName = "Eco AFK",
        shortBadge = "2 FPS • 0.50x",
        fpsCap = 2,
        resolutionScale = 0.50f,
        skipBackgroundDraw = true,
        description = "Recommended for 6 AFK accounts. Ultra-cool with smooth reconnects."
    ),
    LOW(
        displayName = "Low Power",
        shortBadge = "5 FPS • 0.65x",
        fpsCap = 5,
        resolutionScale = 0.65f,
        skipBackgroundDraw = false,
        description = "Light background visuals with strong GPU & CPU savings."
    ),
    BALANCED(
        displayName = "Balanced",
        shortBadge = "15 FPS • 0.80x",
        fpsCap = 15,
        resolutionScale = 0.80f,
        skipBackgroundDraw = false,
        description = "Responsive enough for quick shop checks and buff refreshes."
    ),
    INTERACTIVE(
        displayName = "Interactive",
        shortBadge = "60 FPS • 1.0x",
        fpsCap = 60,
        resolutionScale = 1.0f,
        skipBackgroundDraw = false,
        description = "Full speed for initial sign-in, positioning, and active play."
    );

    companion object {
        fun fromName(name: String?): PowerPreset =
            entries.firstOrNull { it.name == name } ?: ECO
    }
}

data class PerformanceConfig(
    val preset: PowerPreset = PowerPreset.ECO,
    val backgroundFpsCap: Int = PowerPreset.ECO.fpsCap,
    val resolutionScale: Float = PowerPreset.ECO.resolutionScale,
    val skipBackgroundWebGlDraw: Boolean = PowerPreset.ECO.skipBackgroundDraw,
    val boostViewedTab: Boolean = true,
    val muteAllAudio: Boolean = true,
    val spoofVisibility: Boolean = true,
    val autoThermalGuard: Boolean = true,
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
    val measuredFps: Int = 0,
    val isUsingIsolatedProfile: Boolean = true,
    val profileName: String = "slot_$slotIndex",
    val startedAtMs: Long? = null,
    val lastHeartbeatMs: Long? = null,
    val targetFpsApplied: Int = PowerPreset.ECO.fpsCap,
    val isSkippingDraw: Boolean = false,
    val errorMessage: String? = null,
    val canGoBack: Boolean = false
)

data class DeviceTelemetry(
    val batteryPercent: Int = 100,
    val batteryTempCelsius: Float = 30.0f,
    val isCharging: Boolean = false,
    val thermalLabel: String = "Nominal",
    val thermalSeverity: Int = 0,
    val webViewVersion: String = "System WebView",
    val multiProfileSupported: Boolean = true
)

data class SessionDeckUiState(
    val currentTab: AppTab = AppTab.DECK,
    val selectedViewerSlot: Int = 1,
    val slotConfigs: List<SlotConfig> = defaultSlotConfigs(),
    val slotStates: Map<Int, SlotRuntimeState> = defaultSlotStates(),
    val performance: PerformanceConfig = PerformanceConfig(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val isStealthMode: Boolean = false,
    val isForegroundServiceRunning: Boolean = false,
    val thermalGuardTriggered: Boolean = false,
    val editingSlotIndex: Int? = null,
    val clearingCookiesSlotIndex: Int? = null,
    val nowMs: Long = System.currentTimeMillis(),
    val snackbarMessage: String? = null
) {
    val onlineCount: Int
        get() = slotStates.values.count {
            it.status == SlotStatus.ACTIVE || it.status == SlotStatus.LOADING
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
