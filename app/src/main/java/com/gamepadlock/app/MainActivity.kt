package com.gamepadlock.app

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gamepadlock.app.core.ComboHasher
import com.gamepadlock.app.core.GamepadButton
import com.gamepadlock.app.data.LockConfigRepository
import com.gamepadlock.app.input.GamepadInputNormalizer
import com.gamepadlock.app.service.LockSessionBridge
import com.gamepadlock.app.ui.setup.SetupActions
import com.gamepadlock.app.ui.setup.SetupEnvironmentStatus
import com.gamepadlock.app.ui.setup.SetupScreen
import com.gamepadlock.app.ui.theme.GamepadLockTheme

class MainActivity : ComponentActivity() {
    private lateinit var repository: LockConfigRepository
    private val inputNormalizer = GamepadInputNormalizer()

    private var recordingActive by mutableStateOf(false)
    private val recordedButtons = mutableStateListOf<GamepadButton>()
    private var feedbackMessage by mutableStateOf<String?>(null)
    private var keyguardSecure by mutableStateOf(false)
    private var overlayGranted by mutableStateOf(false)
    private var isLowRamDevice by mutableStateOf(false)
    private var batteryUnrestricted by mutableStateOf(false)
    private var displayCount by mutableIntStateOf(1)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = LockConfigRepository.getInstance(this)
        refreshEnvironmentStatus()

        val actions = SetupActions(
            onToggleEnabled = { enabled ->
                repository.setEnabled(enabled)
                feedbackMessage = if (enabled) "GamepadLock enabled." else "GamepadLock paused."
            },
            onStartRecording = {
                inputNormalizer.reset()
                recordedButtons.clear()
                recordingActive = true
                feedbackMessage = null
            },
            onUndoRecordedButton = {
                if (recordedButtons.isNotEmpty()) {
                    recordedButtons.removeAt(recordedButtons.lastIndex)
                }
            },
            onClearRecordedButtons = {
                recordedButtons.clear()
            },
            onSaveRecordedCombo = {
                if (recordedButtons.size in ComboHasher.MIN_COMBO_LENGTH..ComboHasher.MAX_COMBO_LENGTH) {
                    repository.saveCombo(recordedButtons.toList())
                    recordingActive = false
                    recordedButtons.clear()
                    feedbackMessage = "Gamepad combo saved securely."
                }
            },
            onCancelRecording = {
                recordingActive = false
                recordedButtons.clear()
            },
            onClearSavedCombo = {
                repository.clearCombo()
                feedbackMessage = "Gamepad combo cleared."
            },
            onSavePin = { chars ->
                try {
                    repository.savePin(chars)
                    feedbackMessage = "Android PIN encrypted and saved in Keystore."
                } catch (_: Exception) {
                    feedbackMessage = "Could not encrypt PIN in Android Keystore."
                } finally {
                    chars.fill('\u0000')
                }
            },
            onClearPin = {
                repository.clearPin()
                feedbackMessage = "Stored PIN removed."
            },
            onTogglePressEnter = { repository.setPressEnterAfterPin(it) },
            onSelectUnlockMethod = { repository.setUnlockMethod(it) },
            onSelectLabelStyle = { repository.setButtonLabelStyle(it) },
            onToggleCoverSecondary = { repository.setCoverSecondaryDisplay(it) },
            onToggleCoverKeypadDuringUnlock = { repository.setCoverKeypadDuringUnlock(it) },
            onToggleHaptics = { repository.setHapticFeedback(it) },
            onChangeInterKeyDelay = { repository.setInterKeyDelayMs(it) },
            onChangeBouncerSettleDelay = { repository.setBouncerSettleDelayMs(it) },
            onStartCalibration = {
                val ok = LockSessionBridge.armCalibrationAndLock()
                feedbackMessage = if (ok) {
                    "Screen locked — wake your device to calibrate over the PIN pad."
                } else {
                    "Enable the Accessibility Service first."
                }
            },
            onClearCalibration = {
                repository.clearCalibrationLayouts()
                feedbackMessage = "Saved PIN pad calibrations cleared."
            },
            onOpenAccessibilitySettings = {
                safeStartActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            },
            onOpenAppInfoSettings = {
                safeStartActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName"),
                    ),
                )
            },
            onOpenOverlaySettings = {
                safeStartActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName"),
                    ),
                )
            },
            onRequestBatteryUnrestricted = { requestIgnoreBatteryOptimizations() },
            onTestPreview = {
                val intent = Intent(this, LockScreenActivity::class.java).apply {
                    putExtra(LockScreenActivity.EXTRA_PREVIEW_MODE, true)
                }
                safeStartActivity(intent)
            },
            onLockAndTest = {
                if (!repository.settings.value.enabled && repository.settings.value.isReadyToEnable) {
                    repository.setEnabled(true)
                }
                if (!LockSessionBridge.lockScreenNow()) {
                    feedbackMessage = "Accessibility service is not connected."
                }
            },
            onInspectNodes = {
                val summary = LockSessionBridge.inspectNodesNow()
                feedbackMessage = summary
            },
        )

        setContent {
            GamepadLockTheme {
                val settings by repository.settings.collectAsState()
                val serviceConnected by LockSessionBridge.serviceConnected.collectAsState()

                SetupScreen(
                    settings = settings,
                    env = SetupEnvironmentStatus(
                        accessibilityConnected = serviceConnected,
                        keyguardSecure = keyguardSecure,
                        overlayGranted = overlayGranted,
                        isLowRamDevice = isLowRamDevice,
                        batteryUnrestricted = batteryUnrestricted,
                        displayCount = displayCount,
                    ),
                    recordingActive = recordingActive,
                    recordedButtons = recordedButtons,
                    feedbackMessage = feedbackMessage,
                    actions = actions,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshEnvironmentStatus()
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (recordingActive) {
            val isBackFromGamepad =
                event.keyCode == KeyEvent.KEYCODE_BACK && GamepadInputNormalizer.isFromGamepad(event)
            if (GamepadInputNormalizer.isGamepadKeyCode(event.keyCode) || isBackFromGamepad) {
                inputNormalizer.fromKeyEvent(event)?.let(::appendRecordedButton)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (recordingActive) {
            val buttons = inputNormalizer.fromMotionEvent(event)
            if (buttons.isNotEmpty()) {
                buttons.forEach(::appendRecordedButton)
                return true
            }
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun appendRecordedButton(button: GamepadButton) {
        if (recordedButtons.size < ComboHasher.MAX_COMBO_LENGTH) {
            recordedButtons.add(button)
        }
    }

    private fun refreshEnvironmentStatus() {
        val activityManager = getSystemService(ActivityManager::class.java)
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        val powerManager = getSystemService(PowerManager::class.java)
        val displayManager = getSystemService(DisplayManager::class.java)

        isLowRamDevice = activityManager?.isLowRamDevice == true
        keyguardSecure = keyguardManager?.isKeyguardSecure == true
        overlayGranted = Settings.canDrawOverlays(this)
        batteryUnrestricted = powerManager?.isIgnoringBatteryOptimizations(packageName) == true
        displayCount = displayManager?.displays?.size ?: 1
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        safeStartActivity(intent)
    }

    private fun safeStartActivity(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: Throwable) {
            feedbackMessage = "Could not open that system screen on this device."
        }
    }
}
