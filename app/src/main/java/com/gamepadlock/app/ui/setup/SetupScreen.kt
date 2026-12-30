package com.gamepadlock.app.ui.setup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gamepadlock.app.core.ButtonLabelStyle
import com.gamepadlock.app.core.ComboHasher
import com.gamepadlock.app.core.GamepadButton
import com.gamepadlock.app.core.UnlockMethod
import com.gamepadlock.app.data.LockSettingsSnapshot
import com.gamepadlock.app.ui.theme.GamepadColors

data class SetupEnvironmentStatus(
    val accessibilityConnected: Boolean,
    val keyguardSecure: Boolean,
    val overlayGranted: Boolean,
    val isLowRamDevice: Boolean = false,
    val batteryUnrestricted: Boolean,
    val displayCount: Int,
)

data class SetupActions(
    val onToggleEnabled: (Boolean) -> Unit,
    val onStartRecording: () -> Unit,
    val onUndoRecordedButton: () -> Unit,
    val onClearRecordedButtons: () -> Unit,
    val onSaveRecordedCombo: () -> Unit,
    val onCancelRecording: () -> Unit,
    val onClearSavedCombo: () -> Unit,
    val onSavePin: (CharArray) -> Unit,
    val onClearPin: () -> Unit,
    val onTogglePressEnter: (Boolean) -> Unit,
    val onSelectUnlockMethod: (UnlockMethod) -> Unit,
    val onSelectLabelStyle: (ButtonLabelStyle) -> Unit,
    val onToggleCoverSecondary: (Boolean) -> Unit,
    val onToggleCoverKeypadDuringUnlock: (Boolean) -> Unit,
    val onToggleHaptics: (Boolean) -> Unit,
    val onChangeInterKeyDelay: (Long) -> Unit,
    val onChangeBouncerSettleDelay: (Long) -> Unit,
    val onStartCalibration: () -> Unit,
    val onClearCalibration: () -> Unit,
    val onOpenAccessibilitySettings: () -> Unit,
    val onOpenAppInfoSettings: () -> Unit,
    val onOpenOverlaySettings: () -> Unit,
    val onRequestBatteryUnrestricted: () -> Unit,
    val onTestPreview: () -> Unit,
    val onLockAndTest: () -> Unit,
    val onInspectNodes: () -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(
    settings: LockSettingsSnapshot,
    env: SetupEnvironmentStatus,
    recordingActive: Boolean,
    recordedButtons: List<GamepadButton>,
    feedbackMessage: String?,
    actions: SetupActions,
) {
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GamepadColors.Background)
            .systemBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header + Master Enable Switch
            SetupCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GamepadLock",
                            color = GamepadColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Offline gamepad bridge for your Android PIN",
                            color = GamepadColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    Switch(
                        checked = settings.enabled,
                        enabled = settings.isReadyToEnable,
                        onCheckedChange = actions.onToggleEnabled,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(
                        label = if (env.accessibilityConnected) "Bridge Active" else "Bridge Off",
                        ok = env.accessibilityConnected,
                    )
                    StatusChip(
                        label = if (env.keyguardSecure) "Android PIN Set" else "No System PIN",
                        ok = env.keyguardSecure,
                    )
                    StatusChip(
                        label = if (settings.hasCombo) "Combo (${settings.comboLength})" else "Combo Missing",
                        ok = settings.hasCombo,
                    )
                    StatusChip(
                        label = if (settings.hasPin) "PIN Stored (${settings.pinLength})" else "PIN Missing",
                        ok = settings.hasPin,
                    )
                    if (env.displayCount > 1) {
                        StatusChip(
                            label = "${env.displayCount} Displays Detected",
                            ok = true,
                        )
                    }
                }

                if (!feedbackMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = feedbackMessage,
                        color = GamepadColors.Primary,
                        fontSize = 12.sp,
                    )
                }
            }

            // Gamepad Combo Card
            SetupCard {
                SectionHeader(icon = Icons.Rounded.Gamepad, title = "Gamepad Combo")
                Text(
                    text = if (settings.hasCombo) {
                        "Saved ${settings.comboLength}-button combo (PBKDF2-HMAC-SHA256 hash)."
                    } else {
                        "Record ${ComboHasher.MIN_COMBO_LENGTH}–${ComboHasher.MAX_COMBO_LENGTH} button presses using D-pad, ABXY, shoulders, or Start/Select."
                    },
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = actions.onStartRecording,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GamepadColors.Primary,
                            contentColor = GamepadColors.OnPrimary,
                        ),
                    ) {
                        Text(if (settings.hasCombo) "Change Combo" else "Record Combo")
                    }
                    if (settings.hasCombo) {
                        OutlinedButton(onClick = actions.onClearSavedCombo) {
                            Text("Clear")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Face Button Labels",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.buttonLabelStyle == ButtonLabelStyle.XBOX,
                        onClick = { actions.onSelectLabelStyle(ButtonLabelStyle.XBOX) },
                        label = { Text("Xbox (A/B/X/Y)") },
                    )
                    FilterChip(
                        selected = settings.buttonLabelStyle == ButtonLabelStyle.NINTENDO,
                        onClick = { actions.onSelectLabelStyle(ButtonLabelStyle.NINTENDO) },
                        label = { Text("Nintendo (B/A/Y/X)") },
                    )
                }
            }

            // Android PIN Bridge Card
            SetupCard {
                SectionHeader(icon = Icons.Rounded.Key, title = "Android PIN Bridge")
                Text(
                    text = "Your PIN is encrypted locally with Android Keystore AES-GCM and only entered after your gamepad combo matches.",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { next ->
                            pinInput = next.filter { it in '0'..'9' }.take(12)
                            pinError = null
                        },
                        label = { Text(if (settings.hasPin) "Replace PIN" else "Android PIN") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        supportingText = pinError?.let { msg -> { Text(msg) } },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (pinInput.length < 4) {
                                pinError = "Enter at least 4 digits"
                            } else {
                                val chars = pinInput.toCharArray()
                                pinInput = ""
                                pinError = null
                                actions.onSavePin(chars)
                            }
                        },
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text("Save")
                    }
                }
                if (settings.hasPin) {
                    TextButton(onClick = actions.onClearPin) {
                        Text("Remove Stored PIN", color = GamepadColors.Error, fontSize = 12.sp)
                    }
                }

                ToggleRow(
                    title = "Press Enter after digits",
                    subtitle = "Turn off if your Android PIN auto-confirms on the last digit.",
                    checked = settings.pressEnterAfterPin,
                    onCheckedChange = actions.onTogglePressEnter,
                )

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Unlock Method",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (method in UnlockMethod.entries) {
                        FilterChip(
                            selected = settings.unlockMethod == method,
                            onClick = { actions.onSelectUnlockMethod(method) },
                            label = { Text(method.label, fontSize = 12.sp) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Calibration: ${settings.calibrationSummary}",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = actions.onStartCalibration,
                        enabled = env.accessibilityConnected && env.keyguardSecure,
                    ) {
                        Text("Calibrate PIN Pad")
                    }
                    if (settings.calibrationCount > 0) {
                        TextButton(onClick = actions.onClearCalibration) {
                            Text("Clear Calibration", color = GamepadColors.TextSecondary)
                        }
                    }
                }
            }

            // Permissions & Reliability Card
            SetupCard {
                SectionHeader(icon = Icons.Rounded.Security, title = "Permissions & Reliability")
                PermissionActionRow(
                    title = "Accessibility Service",
                    subtitle = if (env.accessibilityConnected) "Connected" else "Required to detect lock & enter PIN",
                    granted = env.accessibilityConnected,
                    buttonLabel = "Open",
                    onClick = actions.onOpenAccessibilitySettings,
                )
                Spacer(modifier = Modifier.height(6.dp))
                PermissionActionRow(
                    title = "Android 13 Restricted Settings",
                    subtitle = "If Accessibility is greyed out: App Info → ⋮ → Allow restricted settings",
                    granted = env.accessibilityConnected,
                    buttonLabel = "App Info",
                    onClick = actions.onOpenAppInfoSettings,
                )
                Spacer(modifier = Modifier.height(6.dp))
                PermissionActionRow(
                    title = "Display Over Other Apps",
                    subtitle = when {
                        env.isLowRamDevice -> "Not needed on Android Go / Low-RAM (Accessibility Service handles it)"
                        env.overlayGranted -> "Granted"
                        else -> "Recommended for reliable lock presentation"
                    },
                    granted = env.overlayGranted || env.isLowRamDevice,
                    buttonLabel = "Allow",
                    showButton = !env.isLowRamDevice,
                    onClick = actions.onOpenOverlaySettings,
                )
                Spacer(modifier = Modifier.height(6.dp))
                PermissionActionRow(
                    title = "Unrestricted Battery",
                    subtitle = if (env.batteryUnrestricted) "Granted" else "Prevents OS from killing the bridge service",
                    granted = env.batteryUnrestricted,
                    buttonLabel = "Allow",
                    onClick = actions.onRequestBatteryUnrestricted,
                )
            }

            // Handheld & Advanced Card
            SetupCard {
                SectionHeader(icon = Icons.Rounded.Tune, title = "Handheld & Advanced")
                ToggleRow(
                    title = "Cover PIN keypad while unlocking",
                    subtitle = "Hides the Android keypad behind a black \"Unlocking…\" screen during entry.",
                    checked = settings.coverKeypadDuringUnlock,
                    onCheckedChange = actions.onToggleCoverKeypadDuringUnlock,
                )
                ToggleRow(
                    title = "Cover secondary display (AYN Thor)",
                    subtitle = "Shows an OLED-black clock cover on the bottom screen while locked.",
                    checked = settings.coverSecondaryDisplay,
                    onCheckedChange = actions.onToggleCoverSecondary,
                )
                ToggleRow(
                    title = "Haptic feedback",
                    subtitle = "Subtle pulses for button entry, wrong combo, and unlock.",
                    checked = settings.hapticFeedback,
                    onCheckedChange = actions.onToggleHaptics,
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Inter-key delay: ${settings.interKeyDelayMs} ms",
                    color = GamepadColors.TextPrimary,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.interKeyDelayMs.toFloat(),
                    onValueChange = { actions.onChangeInterKeyDelay(it.toLong()) },
                    valueRange = 50f..350f,
                )

                Text(
                    text = "PIN pad settle delay: ${settings.bouncerSettleDelayMs} ms",
                    color = GamepadColors.TextPrimary,
                    fontSize = 12.sp,
                )
                Slider(
                    value = settings.bouncerSettleDelayMs.toFloat(),
                    onValueChange = { actions.onChangeBouncerSettleDelay(it.toLong()) },
                    valueRange = 150f..1000f,
                )

                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = actions.onTestPreview,
                        enabled = settings.hasCombo,
                    ) {
                        Text("Test Preview")
                    }
                    Button(
                        onClick = actions.onLockAndTest,
                        enabled = env.accessibilityConnected && settings.isReadyToEnable,
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Lock & Test")
                    }
                    OutlinedButton(
                        onClick = actions.onInspectNodes,
                        enabled = env.accessibilityConnected,
                    ) {
                        Text("Inspect PIN Nodes")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = GamepadColors.Background,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, GamepadColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text(
                            text = "Last Diagnostic",
                            color = GamepadColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = settings.lastDiagnostic,
                            color = GamepadColors.TextPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        tint = GamepadColors.Warning,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(top = 2.dp),
                    )
                    Text(
                        text = "After a full reboot, Android requires entering your PIN once by hand before third-party Accessibility services can start (Before-First-Unlock encryption).",
                        color = GamepadColors.TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // In-Activity modal Combo Recorder overlay (NOT a Dialog window, so MainActivity catches
        // BUTTON_B, hat D-pad axes, and analog triggers directly without Back closing a dialog!).
        if (recordingActive) {
            ComboRecorderOverlay(
                recordedButtons = recordedButtons,
                labelStyle = settings.buttonLabelStyle,
                onUndo = actions.onUndoRecordedButton,
                onClear = actions.onClearRecordedButtons,
                onSave = actions.onSaveRecordedCombo,
                onCancel = actions.onCancelRecording,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComboRecorderOverlay(
    recordedButtons: List<GamepadButton>,
    labelStyle: ButtonLabelStyle,
    onUndo: () -> Unit,
    onClear: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .clickable(enabled = true, onClick = {})
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = GamepadColors.Surface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, GamepadColors.Primary.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Gamepad,
                    contentDescription = null,
                    tint = GamepadColors.Primary,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Press Your Gamepad Combo",
                    color = GamepadColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Enter ${ComboHasher.MIN_COMBO_LENGTH}–${ComboHasher.MAX_COMBO_LENGTH} presses (${recordedButtons.size}/${ComboHasher.MAX_COMBO_LENGTH}). Back/B buttons are safely captured.",
                    color = GamepadColors.TextSecondary,
                    fontSize = 12.sp,
                )

                Spacer(modifier = Modifier.height(16.dp))
                if (recordedButtons.isEmpty()) {
                    Text(
                        text = "Waiting for gamepad input…",
                        color = GamepadColors.TextSecondary,
                        fontSize = 13.sp,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recordedButtons.forEach { button ->
                            Surface(
                                color = GamepadColors.SurfaceVariant,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, GamepadColors.Primary),
                            ) {
                                Text(
                                    text = button.displayLabel(labelStyle),
                                    color = GamepadColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onUndo,
                        enabled = recordedButtons.isNotEmpty(),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Backspace,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Undo")
                    }
                    OutlinedButton(
                        onClick = onClear,
                        enabled = recordedButtons.isNotEmpty(),
                    ) {
                        Text("Clear")
                    }
                    TextButton(onClick = onCancel) {
                        Text("Cancel", color = GamepadColors.TextSecondary)
                    }
                    Button(
                        onClick = onSave,
                        enabled = recordedButtons.size in ComboHasher.MIN_COMBO_LENGTH..ComboHasher.MAX_COMBO_LENGTH,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GamepadColors.Success,
                            contentColor = Color.Black,
                        ),
                    ) {
                        Text("Save Combo")
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = GamepadColors.Surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, GamepadColors.Border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content,
        )
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = GamepadColors.Primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            color = GamepadColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun StatusChip(label: String, ok: Boolean) {
    val color = if (ok) GamepadColors.Success else GamepadColors.Warning
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = GamepadColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                color = GamepadColors.TextSecondary,
                fontSize = 11.sp,
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionActionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    buttonLabel: String,
    showButton: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = if (showButton) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = if (granted) GamepadColors.Success else GamepadColors.Border,
                modifier = Modifier.size(18.dp),
            )
            Column {
                Text(
                    text = title,
                    color = GamepadColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    color = GamepadColors.TextSecondary,
                    fontSize = 11.sp,
                )
            }
        }
        if (showButton) {
            OutlinedButton(onClick = onClick) {
                Text(buttonLabel, fontSize = 12.sp)
            }
        }
    }
}
