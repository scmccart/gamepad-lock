package com.gamepadlock.app

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.gamepadlock.app.core.ComboHasher
import com.gamepadlock.app.core.ComboMatcher
import com.gamepadlock.app.core.GamepadButton
import com.gamepadlock.app.core.InputAxisProcessor
import com.gamepadlock.app.core.LockInputState
import com.gamepadlock.app.core.UnlockStatus
import com.gamepadlock.app.data.LockConfigRepository
import com.gamepadlock.app.input.GamepadInputNormalizer
import com.gamepadlock.app.service.DualScreenCoverController
import com.gamepadlock.app.service.LockSessionBridge
import com.gamepadlock.app.service.PinUnlockPhase
import com.gamepadlock.app.ui.lock.LockScreenUi
import com.gamepadlock.app.ui.lock.LockScreenUiModel
import com.gamepadlock.app.ui.theme.GamepadLockTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LockScreenActivity : ComponentActivity() {
    private lateinit var repository: LockConfigRepository
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var dualScreenCover: DualScreenCoverController

    private val axisProcessor = InputAxisProcessor()
    private val inputNormalizer = GamepadInputNormalizer(axisProcessor)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val timeFormat = SimpleDateFormat("h:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

    private var matcher: ComboMatcher? = null
    private var isPreview = false
    private var keyguardDismissInFlight = false
    private var batteryReceiverRegistered = false

    private var timeText by mutableStateOf("")
    private var dateText by mutableStateOf("")
    private var batteryPercent by mutableIntStateOf(100)
    private var isCharging by mutableStateOf(false)
    private var lastButtonLabel by mutableStateOf<String?>(null)
    private var statusNote by mutableStateOf("")
    private var inputState by mutableStateOf(
        LockInputState(
            enteredCount = 0,
            expectedLength = ComboHasher.MIN_COMBO_LENGTH,
            failedAttempts = 0,
            cooldownRemainingMs = 0L,
            status = UnlockStatus.IDLE,
        ),
    )

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) {
                batteryPercent = (level * 100) / scale
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        applyImmersiveMode()

        // Block hardware/gesture Back from dismissing the lock screen.
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (isPreview) finishWithoutAnimation()
                }
            },
        )

        repository = LockConfigRepository.getInstance(this)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        dualScreenCover = DualScreenCoverController(this)

        isPreview = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)

        updateClock()
        setupMatcher()
        registerBatteryReceiver()
        observeBridgeEvents()
        startTicker()

        setContent {
            GamepadLockTheme {
                val unlockPhase by LockSessionBridge.unlockPhase.collectAsState()
                LockScreenUi(
                    model = LockScreenUiModel(
                        timeText = timeText,
                        dateText = dateText,
                        batteryPercent = batteryPercent,
                        isCharging = isCharging,
                        inputState = inputState,
                        unlockPhase = unlockPhase,
                        statusNote = statusNote,
                        isPreview = isPreview,
                        calibrationMode = false,
                        lastButtonLabel = lastButtonLabel,
                    ),
                    onUsePinFallback = { requestSystemPinFallback() },
                    onDismissPreview = { finishWithoutAnimation() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isPreview = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)
        keyguardDismissInFlight = false
        statusNote = ""
        inputNormalizer.reset()
        setupMatcher()
    }

    override fun onResume() {
        super.onResume()
        applyImmersiveMode()
        LockSessionBridge.setLockActivityVisible(true)
        if (!isPreview && repository.settings.value.coverSecondaryDisplay) {
            dualScreenCover.start()
        }
    }

    override fun onPause() {
        LockSessionBridge.setLockActivityVisible(false)
        super.onPause()
    }

    override fun onDestroy() {
        LockSessionBridge.setLockActivityVisible(false)
        dualScreenCover.stop()
        if (batteryReceiverRegistered) {
            try {
                unregisterReceiver(batteryReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
            batteryReceiverRegistered = false
        }
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isBackFromGamepad =
            event.keyCode == KeyEvent.KEYCODE_BACK && GamepadInputNormalizer.isFromGamepad(event)
        if (GamepadInputNormalizer.isGamepadKeyCode(event.keyCode) || isBackFromGamepad) {
            val button = inputNormalizer.fromKeyEvent(event)
            if (button != null) {
                handleGamepadButton(button)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val buttons = inputNormalizer.fromMotionEvent(event)
        if (buttons.isNotEmpty()) {
            for (button in buttons) {
                handleGamepadButton(button)
            }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun setupMatcher() {
        val digest = repository.getComboDigest()
        if (digest == null) {
            statusNote = "No gamepad combo configured yet."
            if (!isPreview) {
                requestSystemPinFallback()
            }
            return
        }
        val newMatcher = ComboMatcher(digest)
        matcher = newMatcher
        inputState = newMatcher.snapshot(System.currentTimeMillis())
    }

    private fun handleGamepadButton(button: GamepadButton) {
        if (keyguardDismissInFlight) return
        val currentMatcher = matcher ?: return

        val labelStyle = repository.settings.value.buttonLabelStyle
        lastButtonLabel = button.displayLabel(labelStyle)
        val next = currentMatcher.onButton(button, System.currentTimeMillis())
        inputState = next

        when (next.status) {
            UnlockStatus.ENTERING -> {
                statusNote = ""
                triggerHaptic(HapticKind.TICK)
            }
            UnlockStatus.WRONG_COMBO -> {
                statusNote = "Attempt ${next.failedAttempts}/${ComboMatcher.MAX_ATTEMPTS_BEFORE_SYSTEM_FALLBACK}"
                triggerHaptic(HapticKind.ERROR)
            }
            UnlockStatus.COOLDOWN -> {
                statusNote = "Cooldown active"
                triggerHaptic(HapticKind.ERROR)
            }
            UnlockStatus.FALLBACK_TO_SYSTEM_PIN -> {
                statusNote = "Opening Android PIN pad…"
                triggerHaptic(HapticKind.ERROR)
                requestSystemPinFallback()
            }
            UnlockStatus.MATCHED -> {
                statusNote = ""
                triggerHaptic(HapticKind.UNLOCK)
                handleComboMatched()
            }
            UnlockStatus.IDLE -> Unit
        }
    }

    private fun handleComboMatched() {
        if (isPreview) {
            statusNote = "Combo verified! Closing preview…"
            mainHandler.postDelayed({ finishWithoutAnimation() }, 900L)
            return
        }

        if (!keyguardManager.isKeyguardLocked) {
            finishWithoutAnimation()
            return
        }

        keyguardDismissInFlight = true
        if (!keyguardManager.isKeyguardSecure) {
            dismissKeyguard(armAutomation = false)
        } else {
            val armed = LockSessionBridge.requestPinUnlock()
            if (!armed) {
                statusNote = "Accessibility service disconnected — enter PIN manually"
            }
            dismissKeyguard(armAutomation = armed)
        }
    }

    private fun requestSystemPinFallback() {
        if (keyguardDismissInFlight) return
        LockSessionBridge.cancelPinUnlock()
        if (!keyguardManager.isKeyguardLocked) {
            finishWithoutAnimation()
            return
        }
        keyguardDismissInFlight = true
        dismissKeyguard(armAutomation = false)
    }

    private fun dismissKeyguard(armAutomation: Boolean) {
        keyguardManager.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    LockSessionBridge.cancelPinUnlock()
                    finishWithoutAnimation()
                }

                override fun onDismissCancelled() {
                    if (armAutomation) {
                        LockSessionBridge.cancelPinUnlock()
                    }
                    keyguardDismissInFlight = false
                    matcher?.resetForNewLock()
                    matcher?.let { inputState = it.snapshot(System.currentTimeMillis()) }
                    val diag = LockSessionBridge.lastDiagnostic.value
                    statusNote = if (armAutomation && diag.isNotBlank() && diag != "No diagnostics yet.") {
                        diag
                    } else {
                        ""
                    }
                }

                override fun onDismissError() {
                    if (armAutomation) {
                        LockSessionBridge.cancelPinUnlock()
                    }
                    keyguardDismissInFlight = false
                    matcher?.resetForNewLock()
                    matcher?.let { inputState = it.snapshot(System.currentTimeMillis()) }
                    statusNote = "Could not open Android PIN pad."
                }
            },
        )
    }

    private fun observeBridgeEvents() {
        lifecycleScope.launch {
            LockSessionBridge.forwardedKeys.collect { forwarded ->
                if (!keyguardDismissInFlight) {
                    if (axisProcessor.onKeyButton(forwarded.button, forwarded.eventTimeMs)) {
                        handleGamepadButton(forwarded.button)
                    }
                }
            }
        }
        lifecycleScope.launch {
            LockSessionBridge.userPresentSignal.collect {
                if (!isPreview) {
                    finishWithoutAnimation()
                }
            }
        }
    }

    private fun startTicker() {
        lifecycleScope.launch {
            while (true) {
                updateClock()
                matcher?.let { current ->
                    val ticked = current.onTick(System.currentTimeMillis())
                    if (ticked != inputState) {
                        inputState = ticked
                        if (ticked.status == UnlockStatus.IDLE && statusNote == "Cooldown active") {
                            statusNote = ""
                        }
                    }
                }
                delay(1_000L)
            }
        }
    }

    private fun updateClock() {
        val now = Date()
        timeText = timeFormat.format(now)
        dateText = dateFormat.format(now)
    }

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = ContextCompat.registerReceiver(
            this,
            batteryReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        if (sticky != null) {
            batteryReceiver.onReceive(this, sticky)
        }
        batteryReceiverRegistered = true
    }

    private fun applyImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun triggerHaptic(kind: HapticKind) {
        if (!repository.settings.value.hapticFeedback) return
        val vibratorManager = getSystemService(VibratorManager::class.java) ?: return
        val vibrator = vibratorManager.defaultVibrator
        if (!vibrator.hasVibrator()) return
        val effect = when (kind) {
            HapticKind.TICK -> VibrationEffect.createOneShot(18L, 110)
            HapticKind.UNLOCK -> VibrationEffect.createWaveform(longArrayOf(0L, 28L, 45L, 40L), -1)
            HapticKind.ERROR -> VibrationEffect.createWaveform(longArrayOf(0L, 60L, 40L, 60L), -1)
        }
        vibrator.vibrate(effect)
    }

    private fun finishWithoutAnimation() {
        dualScreenCover.stop()
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    private enum class HapticKind {
        TICK,
        UNLOCK,
        ERROR,
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "com.gamepadlock.app.EXTRA_PREVIEW_MODE"
    }
}
