package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.SLOT_COUNT
import com.example.data.SessionDeckUiState
import com.example.data.SlotStatus
import com.example.data.formatTickRate
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanSecondary
import com.example.ui.theme.MintPrimary

/**
 * Ultra-lightweight dark OLED Picture-in-Picture mini status deck.
 * Renders cleanly above the attached WebView host container so MainActivity
 * remains officially resumed and Chromium never suspends WebSockets while minimized.
 */
@Composable
fun PipMiniDeck(
    uiState: SessionDeckUiState,
    modifier: Modifier = Modifier
) {
    val targetC = uiState.performance.thermalTargetCelsius
    val tempColor = when {
        uiState.telemetry.batteryTempCelsius >= targetC + 2f -> CoralError
        uiState.telemetry.batteryTempCelsius >= targetC -> AmberTertiary
        else -> MintPrimary
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF070A0F))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("pip_mini_deck"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE6EDF3),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${"%.1f".format(uiState.telemetry.batteryTempCelsius)}°C ${uiState.telemetry.thermalTrend.arrow}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tempColor,
                    maxLines = 1
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${uiState.onlineCount}/$SLOT_COUNT Online",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MintPrimary,
                    maxLines = 1
                )
                Text(
                    text = "${uiState.wsLiveCount} WS • ${formatTickRate(uiState.effectiveTickIntervalMs)}",
                    fontSize = 10.sp,
                    color = CyanSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 6 live slot status indicators
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF10161F))
                    .border(1.dp, Color(0xFF1F2A38), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                (1..SLOT_COUNT).forEach { slotIndex ->
                    val rt = uiState.slotStates[slotIndex]
                    val wsDropped = rt != null &&
                        rt.status == SlotStatus.ACTIVE &&
                        rt.wsEverConnected &&
                        rt.wsOpenCount == 0
                    val dotColor = when {
                        rt == null || rt.status == SlotStatus.IDLE -> Color(0xFF334155)
                        rt.status == SlotStatus.ERROR || wsDropped -> CoralError
                        rt.status == SlotStatus.LOADING -> AmberTertiary
                        rt.wsOpenCount > 0 -> MintPrimary
                        else -> CyanSecondary
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = "$slotIndex",
                            fontSize = 9.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }
            }
        }
    }
}
