package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.SLOT_COUNT
import com.example.data.SessionDeckUiState
import com.example.data.SlotStatus
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.MintPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StealthOledOverlay(
    uiState: SessionDeckUiState,
    onExitStealth: () -> Unit
) {
    // Gentle anti-burn-in pixel shift every 45 seconds
    val shiftBucket = ((uiState.nowMs / 45_000L) % 5L).toInt()
    val shiftOffset = remember(shiftBucket) {
        when (shiftBucket) {
            0 -> IntOffset(0, 0)
            1 -> IntOffset(14, -18)
            2 -> IntOffset(-16, 12)
            3 -> IntOffset(12, 20)
            else -> IntOffset(-12, -14)
        }
    }
    val clockText = remember(uiState.nowMs / 1000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(uiState.nowMs))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onExitStealth() },
                    onLongPress = { onExitStealth() }
                )
            }
            .testTag("stealth_oled_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .offset { shiftOffset }
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = clockText,
                style = MaterialTheme.typography.displaySmall,
                color = Color(0xFF5A6B7C)
            )

            Text(
                text = "${uiState.onlineCount} / $SLOT_COUNT ONLINE  •  ${com.example.data.formatTickRate(uiState.effectiveTickIntervalMs)}  •  ${"%.1f".format(uiState.telemetry.batteryTempCelsius)}°C ${uiState.telemetry.thermalTrend.arrow}  •  ${uiState.telemetry.batteryPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF475768)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                (1..SLOT_COUNT).forEach { slotIndex ->
                    val status = uiState.slotStates[slotIndex]?.status ?: SlotStatus.IDLE
                    val dotColor = when (status) {
                        SlotStatus.ACTIVE -> MintPrimary.copy(alpha = 0.55f)
                        SlotStatus.LOADING -> AmberTertiary.copy(alpha = 0.55f)
                        SlotStatus.ERROR -> Color(0xFF993B3B)
                        SlotStatus.IDLE -> Color(0xFF1F2730)
                    }
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.action_exit_stealth),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF33414F)
            )
        }
    }
}
