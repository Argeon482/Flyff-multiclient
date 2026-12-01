package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PerformanceConfig
import com.example.data.PowerPreset
import com.example.data.SessionDeckUiState
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.MintPrimary
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PowerScreen(
    uiState: SessionDeckUiState,
    onSelectPreset: (PowerPreset) -> Unit,
    onUpdatePerformance: ((PerformanceConfig) -> PerformanceConfig) -> Unit,
    onToggleForegroundService: (Boolean) -> Unit,
    onEnterStealthMode: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val perf = uiState.performance
    val telemetry = uiState.telemetry
    val tempColor = when {
        telemetry.batteryTempCelsius >= 42f -> CoralError
        telemetry.batteryTempCelsius >= 38f -> AmberTertiary
        else -> MintPrimary
    }
    val tempProgress = ((telemetry.batteryTempCelsius - 22f) / 26f).coerceIn(0.05f, 1f)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 640.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.power_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    // 1. Real Device Thermal & Battery Telemetry Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Thermostat,
                                        contentDescription = null,
                                        tint = tempColor
                                    )
                                    Text(
                                        text = stringResource(R.string.power_device_telemetry),
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = tempColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "${"%.1f".format(telemetry.batteryTempCelsius)}°C • ${telemetry.thermalLabel}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = tempColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            LinearProgressIndicator(
                                progress = { tempProgress },
                                color = tempColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Battery: ${telemetry.batteryPercent}%${if (telemetry.isCharging) " (Charging)" else ""}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "WebView ${telemetry.webViewVersion}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Text(
                                text = if (telemetry.multiProfileSupported) {
                                    "Multi-Profile Cookie Isolation: ACTIVE (6 independent jars)"
                                } else {
                                    "Multi-Profile Cookie Isolation unavailable — update Android System WebView."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (telemetry.multiProfileSupported) MintPrimary else AmberTertiary
                            )
                        }
                    }

                    // 2. Power Presets Section
                    Text(
                        text = stringResource(R.string.power_preset_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PowerPreset.entries.forEach { preset ->
                            val selected = perf.preset == preset
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectPreset(preset) }
                                    .testTag("power_preset_${preset.name.lowercase()}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = preset.displayName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer
                                            ) {
                                                Text(
                                                    text = preset.shortBadge,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = preset.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(start = 10.dp)
                                                .size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Fine-Tune Browser Throttling Controls
                    Text(
                        text = stringResource(R.string.power_fine_tune_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // FPS Cap chips
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.power_fps_cap_label),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${perf.backgroundFpsCap} FPS",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanSecondary
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(1, 2, 5, 10, 15, 30, 60).forEach { fps ->
                                        FilterChip(
                                            selected = perf.backgroundFpsCap == fps,
                                            onClick = {
                                                onUpdatePerformance { it.copy(backgroundFpsCap = fps) }
                                            },
                                            label = { Text("${fps} FPS") },
                                            modifier = Modifier.testTag("fps_chip_$fps")
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            // Resolution Scale Slider
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.power_resolution_scale_label),
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${(perf.resolutionScale * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CyanSecondary
                                    )
                                }
                                Slider(
                                    value = perf.resolutionScale,
                                    onValueChange = { raw ->
                                        val snapped = ((raw * 20).roundToInt() / 20f).coerceIn(0.35f, 1.0f)
                                        onUpdatePerformance { it.copy(resolutionScale = snapped) }
                                    },
                                    valueRange = 0.35f..1.0f,
                                    modifier = Modifier.testTag("resolution_scale_slider")
                                )
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            PowerToggleRow(
                                icon = Icons.Rounded.Memory,
                                title = stringResource(R.string.power_skip_bg_draw_title),
                                subtitle = stringResource(R.string.power_skip_bg_draw_desc),
                                checked = perf.skipBackgroundWebGlDraw,
                                testTag = "toggle_skip_bg_draw",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(skipBackgroundWebGlDraw = checked) }
                                }
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.BatterySaver,
                                title = stringResource(R.string.power_boost_active_title),
                                subtitle = stringResource(R.string.power_boost_active_desc),
                                checked = perf.boostViewedTab,
                                testTag = "toggle_boost_viewed",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(boostViewedTab = checked) }
                                }
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.VolumeOff,
                                title = stringResource(R.string.power_mute_all_title),
                                subtitle = stringResource(R.string.power_mute_all_desc),
                                checked = perf.muteAllAudio,
                                testTag = "toggle_mute_all",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(muteAllAudio = checked) }
                                }
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.Visibility,
                                title = stringResource(R.string.power_visibility_spoof_title),
                                subtitle = stringResource(R.string.power_visibility_spoof_desc),
                                checked = perf.spoofVisibility,
                                testTag = "toggle_visibility_spoof",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(spoofVisibility = checked) }
                                }
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.Thermostat,
                                title = stringResource(R.string.power_thermal_guard_title),
                                subtitle = stringResource(R.string.power_thermal_guard_desc),
                                checked = perf.autoThermalGuard,
                                testTag = "toggle_thermal_guard",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(autoThermalGuard = checked) }
                                }
                            )
                        }
                    }

                    // 4. Background Keep-Alive & OLED Saver Section
                    Text(
                        text = stringResource(R.string.power_background_section),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            PowerToggleRow(
                                icon = Icons.Rounded.Shield,
                                title = stringResource(R.string.power_fg_service_title),
                                subtitle = stringResource(R.string.power_fg_service_desc),
                                checked = perf.foregroundGuardEnabled,
                                testTag = "toggle_fg_service",
                                onCheckedChange = onToggleForegroundService
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.Bedtime,
                                title = stringResource(R.string.power_keep_screen_awake_title),
                                subtitle = stringResource(R.string.power_keep_screen_awake_desc),
                                checked = perf.keepScreenAwake,
                                testTag = "toggle_keep_awake",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(keepScreenAwake = checked) }
                                }
                            )

                            PowerToggleRow(
                                icon = Icons.Rounded.DarkMode,
                                title = "OLED Dark Theme",
                                subtitle = "Deep obsidian surfaces minimize AMOLED screen power draw.",
                                checked = perf.useDarkTheme,
                                testTag = "toggle_dark_theme",
                                onCheckedChange = { checked ->
                                    onUpdatePerformance { it.copy(useDarkTheme = checked) }
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Text(
                                text = stringResource(R.string.power_battery_tip),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = onEnterStealthMode,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("power_enter_stealth_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Bedtime,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.action_stealth_mode))
                                }

                                OutlinedButton(
                                    onClick = onOpenBatterySettings,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("open_battery_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Battery Settings")
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun PowerToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
