package com.example.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SessionDeckUiState
import com.example.data.SlotConfig
import com.example.data.SlotRuntimeState
import com.example.data.SlotStatus
import com.example.data.formatMeasuredFps
import com.example.data.formatTickRate
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.MintPrimary

@Composable
fun DeckScreen(
    uiState: SessionDeckUiState,
    onStartAll: () -> Unit,
    onStopAll: () -> Unit,
    onCyclePowerPreset: () -> Unit,
    onEnterStealthMode: () -> Unit,
    onEnterPipMode: () -> Unit,
    onStartSlot: (Int) -> Unit,
    onStopSlot: (Int) -> Unit,
    onOpenSlot: (Int) -> Unit,
    onReloadSlot: (Int) -> Unit,
    onConfigureSlot: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val columns = if (maxWidth >= 660.dp) 3 else 2

            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(columns) }) {
                    DeckHeaderPanel(
                        uiState = uiState,
                        onStartAll = onStartAll,
                        onStopAll = onStopAll,
                        onCyclePowerPreset = onCyclePowerPreset,
                        onEnterStealthMode = onEnterStealthMode,
                        onEnterPipMode = onEnterPipMode
                    )
                }

                items(
                    items = uiState.slotConfigs,
                    key = { it.slotIndex }
                ) { slotConfig ->
                    val runtime = uiState.slotStates[slotConfig.slotIndex]
                        ?: SlotRuntimeState(slotIndex = slotConfig.slotIndex)
                    SessionSlotCard(
                        config = slotConfig,
                        runtime = runtime,
                        nowMs = uiState.nowMs,
                        onStart = { onStartSlot(slotConfig.slotIndex) },
                        onStop = { onStopSlot(slotConfig.slotIndex) },
                        onOpen = { onOpenSlot(slotConfig.slotIndex) },
                        onReload = { onReloadSlot(slotConfig.slotIndex) },
                        onConfigure = { onConfigureSlot(slotConfig.slotIndex) }
                    )
                }

                item(span = { GridItemSpan(columns) }) {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DeckHeaderPanel(
    uiState: SessionDeckUiState,
    onStartAll: () -> Unit,
    onStopAll: () -> Unit,
    onCyclePowerPreset: () -> Unit,
    onEnterStealthMode: () -> Unit,
    onEnterPipMode: () -> Unit
) {
    val targetC = uiState.performance.thermalTargetCelsius
    val tempColor = when {
        uiState.telemetry.batteryTempCelsius >= targetC + 2f -> CoralError
        uiState.telemetry.batteryTempCelsius >= targetC -> AmberTertiary
        else -> MintPrimary
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Brand & OLED Saver Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.deck_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (uiState.onlineCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Text(
                        text = stringResource(R.string.status_online_count, uiState.onlineCount),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (uiState.onlineCount > 0) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                FilledTonalIconButton(
                    onClick = onEnterPipMode,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("enter_pip_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.cd_pip_mode)
                    )
                }

                FilledTonalIconButton(
                    onClick = onEnterStealthMode,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("stealth_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = stringResource(R.string.cd_stealth_mode)
                    )
                }
            }
        }

        // Live Telemetry & Cooling Stage Strip
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (uiState.thermalStage >= 2) CoralError.copy(alpha = 0.55f)
                else if (uiState.thermalStage == 1) AmberTertiary.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                Color.Transparent,
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TelemetryChip(
                        icon = Icons.Rounded.Thermostat,
                        text = "${"%.1f".format(uiState.telemetry.batteryTempCelsius)}°C ${uiState.telemetry.thermalTrend.arrow}",
                        tint = tempColor
                    )

                    TelemetryChip(
                        icon = if (uiState.telemetry.isCharging) {
                            Icons.Rounded.BatteryChargingFull
                        } else {
                            Icons.Rounded.BatteryStd
                        },
                        text = "${uiState.telemetry.batteryPercent}%",
                        tint = CyanSecondary
                    )

                    TelemetryChip(
                        icon = Icons.Rounded.Cookie,
                        text = if (uiState.telemetry.multiProfileSupported) "6 Profiles" else "Shared",
                        tint = if (uiState.telemetry.multiProfileSupported) MintPrimary else AmberTertiary
                    )

                    TelemetryChip(
                        icon = Icons.Rounded.Shield,
                        text = if (uiState.isForegroundServiceRunning) "Guard ON" else "Standby",
                        tint = if (uiState.isForegroundServiceRunning) MintPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Active Thermal Stage alert banner when Stage 1–3 is protecting the phone
                if (uiState.thermalStage > 0) {
                    val stageTint = if (uiState.thermalStage >= 2) CoralError else AmberTertiary
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = stageTint.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AcUnit,
                                    contentDescription = null,
                                    tint = stageTint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Auto-Cooling: ${uiState.thermalStageLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = stageTint,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = formatTickRate(uiState.effectiveTickIntervalMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = stageTint
                            )
                        }
                    }
                }

                // Quick Controls: Start All / Stop All / Power Preset Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onStartAll,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("start_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_launch_all),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onStopAll,
                        enabled = uiState.onlineCount > 0 || uiState.thermalPausedSlots.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.8f)
                            .height(48.dp)
                            .testTag("stop_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_stop_all),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onCyclePowerPreset)
                            .testTag("cycle_power_preset_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AcUnit,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Column {
                                Text(
                                    text = uiState.performance.preset.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1
                                )
                                Text(
                                    text = formatTickRate(uiState.effectiveTickIntervalMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    tint: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun SessionSlotCard(
    config: SlotConfig,
    runtime: SlotRuntimeState,
    nowMs: Long,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpen: () -> Unit,
    onReload: () -> Unit,
    onConfigure: () -> Unit
) {
    val isRunning = runtime.status == SlotStatus.ACTIVE || runtime.status == SlotStatus.LOADING
    val accentColor = when {
        runtime.isThermalPaused -> AmberTertiary
        runtime.status == SlotStatus.ACTIVE -> MintPrimary
        runtime.status == SlotStatus.LOADING -> AmberTertiary
        runtime.status == SlotStatus.ERROR -> CoralError
        else -> MaterialTheme.colorScheme.outline
    }

    val pulseAlpha = if (runtime.status == SlotStatus.ACTIVE) {
        val transition = rememberInfiniteTransition(label = "slot_pulse_${config.slotIndex}")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dot_alpha"
        )
        alpha
    } else {
        1f
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isRunning || runtime.isThermalPaused) 1.2.dp else 1.dp,
            color = if (isRunning || runtime.isThermalPaused) {
                accentColor.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onOpen() }
            .testTag("slot_card_${config.slotIndex}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(
                        if (isRunning || runtime.isThermalPaused) accentColor.copy(alpha = 0.85f) else Color.Transparent
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .alpha(pulseAlpha)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = "0${config.slotIndex}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = config.profileName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onConfigure,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("slot_config_button_${config.slotIndex}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = config.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val wsDropped = runtime.status == SlotStatus.ACTIVE &&
                        runtime.wsEverConnected &&
                        runtime.wsOpenCount == 0
                    Text(
                        text = when {
                            runtime.isThermalPaused -> "Thermal Pause (Cooling)"
                            runtime.status == SlotStatus.IDLE -> stringResource(R.string.slot_state_idle)
                            runtime.status == SlotStatus.LOADING -> "${stringResource(R.string.slot_state_loading)} ${runtime.loadProgress}%"
                            runtime.status == SlotStatus.ACTIVE -> when {
                                wsDropped -> "WS Dropped • Reconnecting…"
                                runtime.wsOpenCount > 0 && runtime.isFullIpcFrozen -> "WS Live • Zero-IPC"
                                runtime.wsOpenCount > 0 -> "WS Live (${runtime.wsOpenCount})"
                                runtime.isHeadlessDetached -> "Detached (Exp)"
                                runtime.isFullIpcFrozen -> "Attached • Zero-IPC"
                                runtime.isSkippingDraw -> "Attached • GPU Frozen"
                                else -> stringResource(R.string.slot_state_active)
                            }
                            else -> runtime.errorMessage ?: stringResource(R.string.slot_state_error)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            wsDropped -> CoralError
                            runtime.wsOpenCount > 0 && runtime.status == SlotStatus.ACTIVE -> MintPrimary
                            runtime.isFullIpcFrozen && runtime.status == SlotStatus.ACTIVE -> CyanSecondary
                            else -> accentColor
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (runtime.status == SlotStatus.LOADING) {
                    LinearProgressIndicator(
                        progress = { (runtime.loadProgress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isRunning) {
                                val wsAgeSec = runtime.lastWsMessageMs?.let { ((nowMs - it) / 1000L).coerceAtLeast(0L) }
                                if (runtime.wsOpenCount > 0 && wsAgeSec != null) {
                                    "WS ${wsAgeSec}s • ${formatTickRate(runtime.targetTickIntervalMs)}"
                                } else if (runtime.measuredFpsX10 > 0) {
                                    formatMeasuredFps(runtime.measuredFpsX10)
                                } else {
                                    formatTickRate(runtime.targetTickIntervalMs)
                                }
                            } else {
                                "-- FPS"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatUptime(runtime.startedAtMs, nowMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRunning) {
                        Button(
                            onClick = onOpen,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("slot_open_button_${config.slotIndex}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.action_open_slot),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }

                        FilledTonalIconButton(
                            onClick = onReload,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("slot_reload_button_${config.slotIndex}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_reload),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        FilledTonalIconButton(
                            onClick = onStop,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("slot_stop_button_${config.slotIndex}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.cd_stop_slot),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Button(
                            onClick = onStart,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("slot_start_button_${config.slotIndex}")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (runtime.isThermalPaused) "Resume Now" else stringResource(R.string.action_start_slot),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatUptime(startedAtMs: Long?, nowMs: Long): String {
    if (startedAtMs == null) return "00:00:00"
    val totalSec = ((nowMs - startedAtMs) / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return "%02d:%02d:%02d".format(hrs, mins, secs)
}
