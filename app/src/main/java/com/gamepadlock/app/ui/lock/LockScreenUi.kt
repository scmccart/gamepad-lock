package com.gamepadlock.app.ui.lock

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepadlock.app.core.LockInputState
import com.gamepadlock.app.core.UnlockStatus
import com.gamepadlock.app.service.PinUnlockPhase
import com.gamepadlock.app.ui.theme.GamepadColors

data class LockScreenUiModel(
    val timeText: String,
    val dateText: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val inputState: LockInputState,
    val unlockPhase: PinUnlockPhase,
    val statusNote: String,
    val isPreview: Boolean,
    val calibrationMode: Boolean,
    val lastButtonLabel: String?,
)

@Composable
fun LockScreenUi(
    model: LockScreenUiModel,
    onUsePinFallback: () -> Unit,
    onDismissPreview: () -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(GamepadColors.Background)
            .padding(horizontal = 24.dp, vertical = 18.dp),
    ) {
        val isWideLandscape = maxWidth > maxHeight && maxWidth >= 480.dp
        val isCompactHeight = maxHeight < 420.dp
        val columnGap = if (maxWidth < 600.dp) 20.dp else 32.dp

        if (isWideLandscape) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ClockAndBatteryColumn(
                    model = model,
                    compact = isCompactHeight,
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(columnGap))
                UnlockPanelColumn(
                    model = model,
                    compact = isCompactHeight,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 36.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ClockAndBatteryColumn(
                    model = model,
                    compact = isCompactHeight,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(if (isCompactHeight) 18.dp else 36.dp))
                UnlockPanelColumn(
                    model = model,
                    compact = isCompactHeight,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Bottom corner subtle touch controls
        if (model.isPreview) {
            Surface(
                modifier = Modifier.align(Alignment.TopCenter),
                color = GamepadColors.SurfaceVariant,
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GamepadColors.Primary.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = "PREVIEW MODE  •  Press your combo to test",
                    color = GamepadColors.Primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                )
            }
            TextButton(
                onClick = onDismissPreview,
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                Text(
                    text = "Exit Preview",
                    color = GamepadColors.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        } else if (!model.calibrationMode) {
            Surface(
                onClick = onUsePinFallback,
                color = GamepadColors.Surface.copy(alpha = 0.85f),
                shape = RoundedCornerShape(999.dp),
                border = BorderStroke(1.dp, GamepadColors.Border),
                modifier = Modifier.align(Alignment.BottomEnd),
            ) {
                Text(
                    text = "Use PIN",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ClockAndBatteryColumn(
    model: LockScreenUiModel,
    compact: Boolean,
    horizontalAlignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = horizontalAlignment,
    ) {
        Text(
            text = model.timeText,
            color = GamepadColors.TextPrimary,
            fontSize = if (compact) 46.sp else 64.sp,
            fontWeight = FontWeight.Thin,
            fontFamily = FontFamily.SansSerif,
            letterSpacing = (-1).sp,
        )
        Text(
            text = model.dateText,
            color = GamepadColors.TextSecondary,
            fontSize = if (compact) 13.sp else 16.sp,
            fontWeight = FontWeight.Normal,
        )
        Spacer(modifier = Modifier.height(if (compact) 8.dp else 14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (model.isCharging) {
                    Icons.Rounded.BatteryChargingFull
                } else {
                    Icons.Rounded.BatteryStd
                },
                contentDescription = "Battery",
                tint = when {
                    model.isCharging -> GamepadColors.Success
                    model.batteryPercent <= 15 -> GamepadColors.Error
                    else -> GamepadColors.TextSecondary
                },
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "${model.batteryPercent}%",
                color = GamepadColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun UnlockPanelColumn(
    model: LockScreenUiModel,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val state = model.inputState
    val accentColor by animateColorAsState(
        targetValue = when {
            model.calibrationMode -> GamepadColors.Primary
            state.status == UnlockStatus.MATCHED || model.unlockPhase == PinUnlockPhase.SUCCEEDED ->
                GamepadColors.Success
            state.status == UnlockStatus.WRONG_COMBO ||
                state.status == UnlockStatus.FALLBACK_TO_SYSTEM_PIN ||
                model.unlockPhase == PinUnlockPhase.FAILED -> GamepadColors.Error
            state.status == UnlockStatus.COOLDOWN -> GamepadColors.Warning
            else -> GamepadColors.Primary
        },
        animationSpec = tween(durationMillis = 180),
        label = "accentColor",
    )

    val headline = when {
        model.calibrationMode -> "Opening Android PIN pad…"
        model.unlockPhase == PinUnlockPhase.WAITING_FOR_BOUNCER -> "Opening PIN pad…"
        model.unlockPhase == PinUnlockPhase.ENTERING_PIN -> "Unlocking…"
        state.status == UnlockStatus.MATCHED && model.isPreview -> "Combo Matched!"
        state.status == UnlockStatus.MATCHED -> "Unlocked"
        state.status == UnlockStatus.COOLDOWN -> {
            val seconds = ((state.cooldownRemainingMs + 999L) / 1000L).coerceAtLeast(1L)
            "Try again in ${seconds}s"
        }
        state.status == UnlockStatus.FALLBACK_TO_SYSTEM_PIN -> "Too many attempts — use PIN"
        state.status == UnlockStatus.WRONG_COMBO -> "Wrong combo"
        state.status == UnlockStatus.ENTERING -> "Entering combo…"
        else -> "Enter gamepad combo"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (compact) 48.dp else 64.dp)
                .clip(CircleShape)
                .background(accentColor.copy(alpha = 0.14f)),
        ) {
            Icon(
                imageVector = when {
                    state.status == UnlockStatus.MATCHED || model.unlockPhase == PinUnlockPhase.SUCCEEDED ->
                        Icons.Rounded.LockOpen
                    state.status == UnlockStatus.COOLDOWN ||
                        state.status == UnlockStatus.FALLBACK_TO_SYSTEM_PIN ->
                        Icons.Rounded.WarningAmber
                    else -> Icons.Rounded.Lock
                },
                contentDescription = headline,
                tint = accentColor,
                modifier = Modifier.size(if (compact) 24.dp else 32.dp),
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 10.dp else 16.dp))

        Text(
            text = headline,
            color = GamepadColors.TextPrimary,
            fontSize = if (compact) 16.sp else 19.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(if (compact) 12.dp else 18.dp))

        ComboDotsRow(
            enteredCount = if (state.status == UnlockStatus.MATCHED) {
                state.expectedLength
            } else {
                state.enteredCount
            },
            expectedLength = state.expectedLength,
            activeColor = accentColor,
            compact = compact,
        )

        if (model.statusNote.isNotBlank()) {
            Spacer(modifier = Modifier.height(if (compact) 8.dp else 12.dp))
            Text(
                text = model.statusNote,
                color = GamepadColors.TextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@Composable
private fun ComboDotsRow(
    enteredCount: Int,
    expectedLength: Int,
    activeColor: Color,
    compact: Boolean,
) {
    val total = expectedLength.coerceAtLeast(1)
    val baseSize: Dp = when {
        total >= 10 -> if (compact) 10.dp else 12.dp
        else -> if (compact) 12.dp else 14.dp
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (total >= 10) 7.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until total) {
            val filled = i < enteredCount
            val dotSize by animateDpAsState(
                targetValue = if (filled) baseSize + 2.dp else baseSize,
                animationSpec = tween(durationMillis = 120),
                label = "dotSize",
            )
            val dotColor by animateColorAsState(
                targetValue = if (filled) activeColor else GamepadColors.Border,
                animationSpec = tween(durationMillis = 120),
                label = "dotColor",
            )
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
    }
}
