package com.example.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.DeviceTelemetry
import com.example.data.ThermalTrend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.ArrayDeque

class DeviceTelemetryMonitor(private val context: Context) {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val tempHistory = ArrayDeque<Pair<Long, Float>>()

    private val _telemetry = MutableStateFlow(readInitialTelemetry())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private var registered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            updateFromIntent(intent)
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val stickyIntent = context.registerReceiver(batteryReceiver, filter)
        registered = true
        stickyIntent?.let { updateFromIntent(it) }
    }

    fun stop() {
        if (!registered) return
        runCatching { context.unregisterReceiver(batteryReceiver) }
        registered = false
    }

    fun refreshThermalStatus() {
        val (label, severity) = readThermalStatus()
        _telemetry.update { it.copy(thermalLabel = label, thermalSeverity = severity) }
    }

    private fun readInitialTelemetry(): DeviceTelemetry {
        val webViewVersion = runCatching {
            WebViewCompat.getCurrentWebViewPackage(context)?.versionName
        }.getOrNull() ?: "Chromium WebView"
        val multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val (thermalLabel, severity) = readThermalStatus()
        return DeviceTelemetry(
            webViewVersion = webViewVersion,
            multiProfileSupported = multiProfile,
            thermalLabel = thermalLabel,
            thermalSeverity = severity
        )
    }

    private fun updateFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else _telemetry.value.batteryPercent
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300)
        val tempC = tempTenths / 10f
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val (thermalLabel, severity) = readThermalStatus()
        val trend = recordAndComputeTrend(tempC)

        _telemetry.update {
            it.copy(
                batteryPercent = pct,
                batteryTempCelsius = tempC,
                isCharging = charging,
                thermalLabel = thermalLabel,
                thermalSeverity = severity,
                thermalTrend = trend
            )
        }
    }

    private fun recordAndComputeTrend(currentTemp: Float): ThermalTrend {
        val now = System.currentTimeMillis()
        tempHistory.addLast(now to currentTemp)
        // Keep last 90 seconds of temperature samples
        while (tempHistory.size > 2 && (now - tempHistory.first.first) > 90_000L) {
            tempHistory.removeFirst()
        }
        val baseline = tempHistory.firstOrNull()?.second ?: currentTemp
        val delta = currentTemp - baseline
        return when {
            delta <= -0.3f -> ThermalTrend.COOLING
            delta >= 0.3f -> ThermalTrend.HEATING
            else -> ThermalTrend.STEADY
        }
    }

    private fun readThermalStatus(): Pair<String, Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || powerManager == null) {
            return "Normal" to 0
        }
        return when (powerManager.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Nominal" to 0
            PowerManager.THERMAL_STATUS_LIGHT -> "Light" to 1
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate" to 2
            PowerManager.THERMAL_STATUS_SEVERE -> "Severe" to 3
            PowerManager.THERMAL_STATUS_CRITICAL,
            PowerManager.THERMAL_STATUS_EMERGENCY,
            PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical" to 4
            else -> "Nominal" to 0
        }
    }
}
