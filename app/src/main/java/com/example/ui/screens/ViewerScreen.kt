package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SessionDeckUiState
import com.example.data.SlotRuntimeState
import com.example.data.SlotStatus
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CoralError
import com.example.ui.theme.MintPrimary

@Composable
fun ViewerOverlayChrome(
    uiState: SessionDeckUiState,
    onHeaderHeightMeasured: (Int) -> Unit,
    onSelectSlot: (Int) -> Unit,
    onStartSlot: (Int) -> Unit,
    onStopSlot: (Int) -> Unit,
    onReloadSlot: (Int) -> Unit,
    onToggleMute: (Int) -> Unit,
    onToggleDesktopUa: (Int) -> Unit,
    onToggleBoostViewed: () -> Unit,
    onConfigureSlot: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedIndex = uiState.selectedViewerSlot
    val slotConfig = uiState.slotConfigs.firstOrNull { it.slotIndex == selectedIndex }
        ?: uiState.slotConfigs.first()
    val slotRuntime = uiState.slotStates[selectedIndex]
        ?: SlotRuntimeState(slotIndex = selectedIndex)
    val isRunning = slotRuntime.status == SlotStatus.ACTIVE || slotRuntime.status == SlotStatus.LOADING
    val effectiveMuted = uiState.performance.muteAllAudio || slotConfig.muted

    Column(modifier = modifier.fillMaxSize()) {
        // Opaque Compact Top Chrome (Slot Switcher + Action Controls)
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onHeaderHeightMeasured(it.height) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 6.dp)
            ) {
                // 6-Slot Quick Pill Switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    uiState.slotConfigs.forEach { cfg ->
                        val st = uiState.slotStates[cfg.slotIndex]?.status ?: SlotStatus.IDLE
                        val isSelected = cfg.slotIndex == selectedIndex
                        val dotColor = when (st) {
                            SlotStatus.ACTIVE -> MintPrimary
                            SlotStatus.LOADING -> AmberTertiary
                            SlotStatus.ERROR -> CoralError
                            SlotStatus.IDLE -> MaterialTheme.colorScheme.outline
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            border = if (isSelected) {
                                BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectSlot(cfg.slotIndex) }
                                .testTag("viewer_slot_pill_${cfg.slotIndex}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                                Text(
                                    text = "${cfg.slotIndex}: ${cfg.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))

                // Active Slot Compact Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (isRunning) "LIVE • ${com.example.data.formatTickRate(slotRuntime.targetTickIntervalMs)}" else "IDLE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        Text(
                            text = slotRuntime.currentUrl
                                .removePrefix("https://")
                                .removePrefix("http://"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onToggleBoostViewed,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("viewer_boost_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = "Toggle active tab 30 FPS boost",
                                tint = if (uiState.performance.boostViewedTab) {
                                    MintPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        IconButton(
                            onClick = { onToggleMute(selectedIndex) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("viewer_mute_button")
                        ) {
                            Icon(
                                imageVector = if (effectiveMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                contentDescription = stringResource(R.string.cd_mute),
                                tint = if (effectiveMuted) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MintPrimary
                                }
                            )
                        }

                        IconButton(
                            onClick = { onToggleDesktopUa(selectedIndex) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("viewer_desktop_ua_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DesktopWindows,
                                contentDescription = stringResource(R.string.cd_desktop_ua),
                                tint = if (slotConfig.desktopUserAgent) {
                                    MintPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        IconButton(
                            onClick = { onReloadSlot(selectedIndex) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("viewer_reload_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.cd_reload)
                            )
                        }

                        if (isRunning) {
                            IconButton(
                                onClick = { onStopSlot(selectedIndex) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("viewer_stop_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = stringResource(R.string.cd_stop_slot),
                                    tint = CoralError
                                )
                            }
                        }

                        IconButton(
                            onClick = { onConfigureSlot(selectedIndex) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("viewer_config_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.cd_settings)
                            )
                        }
                    }
                }

                if (slotRuntime.status == SlotStatus.LOADING) {
                    LinearProgressIndicator(
                        progress = { (slotRuntime.loadProgress / 100f).coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                    )
                }
            }
        }

        // Viewport area: transparent pass-through when running (reveals Layer 0 live WebView!),
        // or opaque launch card when stopped.
        if (!isRunning) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(28.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Cookie,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.viewer_empty_title, selectedIndex),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "${slotConfig.name} • Profile ${slotConfig.profileName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = stringResource(R.string.viewer_empty_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = { onStartSlot(selectedIndex) },
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("viewer_start_slot_button")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("${stringResource(R.string.action_start_slot)} Slot $selectedIndex")
                        }
                    }
                }
            }
        }
    }
}
