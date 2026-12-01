package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.sessionDeckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "session_deck_prefs"
)

class SessionPreferencesRepository(private val context: Context) {

    private object Keys {
        val PRESET = stringPreferencesKey("power_preset_v4")
        val BG_TICK_MS = longPreferencesKey("bg_tick_interval_ms_v4")
        val RES_SCALE = floatPreferencesKey("res_scale_v4")
        val SKIP_BG_DRAW = booleanPreferencesKey("skip_bg_draw")
        val FULL_WEBGL_IPC = booleanPreferencesKey("full_webgl_ipc_freeze")
        val HEADLESS_DETACH = booleanPreferencesKey("headless_detach_exp_v4")
        val COALESCE_TIMERS = booleanPreferencesKey("coalesce_bg_timers_v4")
        val BLOCK_AUDIO = booleanPreferencesKey("block_audio_downloads")
        val SILENT_AUDIO_ANCHOR = booleanPreferencesKey("silent_audio_anchor")
        val WS_WATCHDOG = booleanPreferencesKey("ws_watchdog")
        val AUTO_PIP = booleanPreferencesKey("auto_enter_pip")
        val BOOST_VIEWED = booleanPreferencesKey("boost_viewed")
        val MUTE_ALL = booleanPreferencesKey("mute_all")
        val SPOOF_VISIBILITY = booleanPreferencesKey("spoof_visibility")
        val THERMAL_GUARD = booleanPreferencesKey("thermal_guard")
        val THERMAL_TARGET_C = floatPreferencesKey("thermal_target_c")
        val THERMAL_AUTO_SHED = booleanPreferencesKey("thermal_auto_shed")
        val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
        val FG_GUARD = booleanPreferencesKey("fg_guard")
        val DARK_THEME = booleanPreferencesKey("dark_theme")

        fun slotName(index: Int) = stringPreferencesKey("slot_${index}_name")
        fun slotUrl(index: Int) = stringPreferencesKey("slot_${index}_url")
        fun slotMuted(index: Int) = booleanPreferencesKey("slot_${index}_muted")
        fun slotDesktopUa(index: Int) = booleanPreferencesKey("slot_${index}_desktop_ua")
    }

    val performanceConfigFlow: Flow<PerformanceConfig> =
        context.sessionDeckDataStore.data.map { prefs ->
            val preset = PowerPreset.fromName(prefs[Keys.PRESET])
            PerformanceConfig(
                preset = preset,
                backgroundTickIntervalMs = prefs[Keys.BG_TICK_MS] ?: preset.tickIntervalMs,
                resolutionScale = prefs[Keys.RES_SCALE] ?: preset.resolutionScale,
                skipBackgroundWebGlDraw = prefs[Keys.SKIP_BG_DRAW] ?: preset.skipBackgroundDraw,
                fullWebGlIpcFreeze = prefs[Keys.FULL_WEBGL_IPC] ?: preset.fullWebGlIpcFreeze,
                headlessDetachBackground = prefs[Keys.HEADLESS_DETACH] ?: false,
                coalesceBackgroundTimers = prefs[Keys.COALESCE_TIMERS] ?: false,
                blockAudioDownloads = prefs[Keys.BLOCK_AUDIO] ?: true,
                silentAudioAnchor = prefs[Keys.SILENT_AUDIO_ANCHOR] ?: true,
                webSocketWatchdog = prefs[Keys.WS_WATCHDOG] ?: true,
                autoEnterPipOnMinimize = prefs[Keys.AUTO_PIP] ?: false,
                boostViewedTab = prefs[Keys.BOOST_VIEWED] ?: preset.boostViewedTabDefault,
                muteAllAudio = prefs[Keys.MUTE_ALL] ?: true,
                spoofVisibility = prefs[Keys.SPOOF_VISIBILITY] ?: true,
                autoThermalGuard = prefs[Keys.THERMAL_GUARD] ?: true,
                thermalTargetCelsius = prefs[Keys.THERMAL_TARGET_C] ?: 38.0f,
                thermalAutoShedSlots = prefs[Keys.THERMAL_AUTO_SHED] ?: false,
                keepScreenAwake = prefs[Keys.KEEP_AWAKE] ?: true,
                foregroundGuardEnabled = prefs[Keys.FG_GUARD] ?: true,
                useDarkTheme = prefs[Keys.DARK_THEME] ?: true
            )
        }

    val slotConfigsFlow: Flow<List<SlotConfig>> =
        context.sessionDeckDataStore.data.map { prefs ->
            (1..SLOT_COUNT).map { index ->
                SlotConfig(
                    slotIndex = index,
                    name = prefs[Keys.slotName(index)]?.takeIf { it.isNotBlank() } ?: "Character $index",
                    url = prefs[Keys.slotUrl(index)]?.takeIf { it.isNotBlank() } ?: DEFAULT_GAME_URL,
                    muted = prefs[Keys.slotMuted(index)] ?: true,
                    desktopUserAgent = prefs[Keys.slotDesktopUa(index)] ?: false
                )
            }
        }

    suspend fun savePerformanceConfig(config: PerformanceConfig) {
        context.sessionDeckDataStore.edit { prefs ->
            prefs[Keys.PRESET] = config.preset.name
            prefs[Keys.BG_TICK_MS] = config.backgroundTickIntervalMs
            prefs[Keys.RES_SCALE] = config.resolutionScale
            prefs[Keys.SKIP_BG_DRAW] = config.skipBackgroundWebGlDraw
            prefs[Keys.FULL_WEBGL_IPC] = config.fullWebGlIpcFreeze
            prefs[Keys.HEADLESS_DETACH] = config.headlessDetachBackground
            prefs[Keys.COALESCE_TIMERS] = config.coalesceBackgroundTimers
            prefs[Keys.BLOCK_AUDIO] = config.blockAudioDownloads
            prefs[Keys.SILENT_AUDIO_ANCHOR] = config.silentAudioAnchor
            prefs[Keys.WS_WATCHDOG] = config.webSocketWatchdog
            prefs[Keys.AUTO_PIP] = config.autoEnterPipOnMinimize
            prefs[Keys.BOOST_VIEWED] = config.boostViewedTab
            prefs[Keys.MUTE_ALL] = config.muteAllAudio
            prefs[Keys.SPOOF_VISIBILITY] = config.spoofVisibility
            prefs[Keys.THERMAL_GUARD] = config.autoThermalGuard
            prefs[Keys.THERMAL_TARGET_C] = config.thermalTargetCelsius
            prefs[Keys.THERMAL_AUTO_SHED] = config.thermalAutoShedSlots
            prefs[Keys.KEEP_AWAKE] = config.keepScreenAwake
            prefs[Keys.FG_GUARD] = config.foregroundGuardEnabled
            prefs[Keys.DARK_THEME] = config.useDarkTheme
        }
    }

    suspend fun saveSlotConfig(slot: SlotConfig) {
        val sanitizedUrl = normalizeUrl(slot.url)
        val sanitizedName = slot.name.trim().ifEmpty { "Character ${slot.slotIndex}" }
        context.sessionDeckDataStore.edit { prefs ->
            prefs[Keys.slotName(slot.slotIndex)] = sanitizedName
            prefs[Keys.slotUrl(slot.slotIndex)] = sanitizedUrl
            prefs[Keys.slotMuted(slot.slotIndex)] = slot.muted
            prefs[Keys.slotDesktopUa(slot.slotIndex)] = slot.desktopUserAgent
        }
    }

    companion object {
        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return DEFAULT_GAME_URL
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }
    }
}
