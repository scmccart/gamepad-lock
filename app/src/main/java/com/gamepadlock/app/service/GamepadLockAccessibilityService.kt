package com.gamepadlock.app.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.gamepadlock.app.LockScreenActivity
import com.gamepadlock.app.data.LockConfigRepository
import com.gamepadlock.app.input.GamepadInputNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class GamepadLockAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pinEngine = PinAutomationEngine()

    private lateinit var repository: LockConfigRepository
    private lateinit var keyguardManager: KeyguardManager
    private lateinit var unlockCurtain: UnlockCurtainOverlay
    private var calibrationOverlay: PinCalibrationOverlay? = null
    private var receiverRegistered = false
    private var unlockInFlight = false
    private var pendingScreenOffLaunch: Runnable? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> handleScreenOff()
                Intent.ACTION_SCREEN_ON -> handleScreenOn()
                Intent.ACTION_USER_PRESENT -> handleUserPresent()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        repository = LockConfigRepository.getInstance(this)
        keyguardManager = getSystemService(KeyguardManager::class.java)
        unlockCurtain = UnlockCurtainOverlay(this)
        LockSessionBridge.attachService(this)
        registerScreenReceiverIfNeeded()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // O(1) immediate return unless actively waiting for the SystemUI PIN bouncer.
        if (!pinEngine.isActive) return
        pinEngine.notifyAccessibilityEvent()
    }

    override fun onInterrupt() {
        cancelPinUnlock()
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        // Only intercept gamepad input while our lock screen is actively visible and unlocking hasn't started.
        if (!LockSessionBridge.isLockActivityVisible.value || unlockInFlight) {
            return false
        }
        val keyCode = event.keyCode
        val isBackFromGamepad =
            keyCode == KeyEvent.KEYCODE_BACK && GamepadInputNormalizer.isFromGamepad(event)
        if (!GamepadInputNormalizer.isGamepadKeyCode(keyCode) && !isBackFromGamepad) {
            return false
        }
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            GamepadInputNormalizer.keyCodeToButton(keyCode)?.let { button ->
                LockSessionBridge.emitForwardedKey(button, event.eventTime)
            }
        }
        return true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        serviceScope.cancel()
        super.onDestroy()
    }

    fun beginPinUnlock() {
        if (!::repository.isInitialized) return
        val snapshot = repository.settings.value
        unlockInFlight = true
        if (snapshot.coverKeypadDuringUnlock && ::unlockCurtain.isInitialized) {
            unlockCurtain.show()
        }
        pinEngine.startUnlock(
            scope = serviceScope,
            service = this,
            pinProvider = { repository.decryptPin() },
            pressEnterAfterPin = snapshot.pressEnterAfterPin,
            method = snapshot.unlockMethod,
            timing = snapshot.timingConfig,
            calibrationProvider = { w, h -> repository.getCalibrationLayout(w, h) },
            onStatus = { phase, msg ->
                Log.i(TAG, "PIN unlock phase=$phase: $msg")
                LockSessionBridge.setUnlockPhase(phase)
                LockSessionBridge.updateDiagnostic(msg)
            },
            onComplete = { result ->
                repository.recordDiagnostic(result.message)
                LockSessionBridge.updateDiagnostic(result.message)
                if (!result.succeededDispatch) {
                    unlockInFlight = false
                    if (::unlockCurtain.isInitialized) {
                        unlockCurtain.dismiss()
                    }
                } else if (::unlockCurtain.isInitialized) {
                    // Fallback in case the stored PIN is wrong and USER_PRESENT never fires.
                    unlockCurtain.dismissAfter(CURTAIN_POST_DISPATCH_TIMEOUT_MS)
                }
            },
        )
    }

    fun cancelPinUnlock() {
        pinEngine.cancel()
        unlockInFlight = false
        if (::unlockCurtain.isInitialized) {
            unlockCurtain.dismiss()
        }
        LockSessionBridge.setUnlockPhase(PinUnlockPhase.IDLE)
    }

    fun showCalibrationOverlay(): Boolean {
        dismissCalibrationOverlay()
        val overlay = PinCalibrationOverlay(
            service = this,
            onSaved = { layout ->
                repository.saveCalibrationLayout(layout)
                val msg = "Saved PIN pad calibration for ${layout.displayWidth}×${layout.displayHeight} (${layout.keys.size} keys)."
                repository.recordDiagnostic(msg)
                LockSessionBridge.emitCalibrationFinished(msg)
                calibrationOverlay = null
            },
            onCancelled = { reason ->
                repository.recordDiagnostic(reason)
                LockSessionBridge.emitCalibrationFinished(reason)
                calibrationOverlay = null
            },
        )
        val shown = overlay.show()
        if (shown) {
            calibrationOverlay = overlay
            LockSessionBridge.setCalibrationActive(true)
        }
        return shown
    }

    fun dismissCalibrationOverlay() {
        calibrationOverlay?.dismiss()
        calibrationOverlay = null
        LockSessionBridge.setCalibrationActive(false)
    }

    fun armCalibrationAndLock(): Boolean {
        LockSessionBridge.armCalibration(true)
        val locked = lockScreenNow()
        if (!locked) {
            LockSessionBridge.armCalibration(false)
        }
        return locked
    }

    fun lockScreenNow(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    }

    fun inspectNodesNow(): String {
        val summary = pinEngine.inspectCurrentNodes(this)
        if (::repository.isInitialized) {
            repository.recordDiagnostic(summary)
        }
        LockSessionBridge.updateDiagnostic(summary)
        return summary
    }

    private fun handleScreenOff() {
        Log.i(TAG, "ACTION_SCREEN_OFF (calibrationArmed=${LockSessionBridge.calibrationArmed.value})")
        cancelScheduledLaunch()
        cancelPinUnlock()
        dismissCalibrationOverlay()

        if (LockSessionBridge.calibrationArmed.value) return

        val snapshot = repository.settings.value
        if (!snapshot.enabled || !snapshot.isReadyToEnable) return

        val runnable = Runnable {
            if (keyguardManager.isKeyguardLocked) {
                launchLockScreen()
            }
        }
        pendingScreenOffLaunch = runnable
        mainHandler.postDelayed(runnable, SCREEN_OFF_LAUNCH_DELAY_MS)
    }

    private fun handleScreenOn() {
        Log.i(TAG, "ACTION_SCREEN_ON (calibrationArmed=${LockSessionBridge.calibrationArmed.value}, keyguardLocked=${keyguardManager.isKeyguardLocked})")
        cancelScheduledLaunch()

        if (LockSessionBridge.calibrationArmed.value) {
            LockSessionBridge.armCalibration(false)
            showCalibrationOverlay()
            return
        }

        val snapshot = repository.settings.value
        if (!snapshot.enabled || !snapshot.isReadyToEnable) return
        if (keyguardManager.isKeyguardLocked && !LockSessionBridge.isLockActivityVisible.value) {
            launchLockScreen()
        }
    }

    private fun handleUserPresent() {
        Log.i(TAG, "ACTION_USER_PRESENT")
        cancelScheduledLaunch()
        cancelPinUnlock()
        dismissCalibrationOverlay()
        LockSessionBridge.emitUserPresent()
    }

    private fun launchLockScreen() {
        val intent = Intent(this, LockScreenActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            )
        }
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            val msg = "Failed to launch lock screen: ${t.javaClass.simpleName}"
            Log.w(TAG, msg)
            repository.recordDiagnostic(msg)
            LockSessionBridge.updateDiagnostic(msg)
        }
    }

    private fun registerScreenReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun cancelScheduledLaunch() {
        pendingScreenOffLaunch?.let(mainHandler::removeCallbacks)
        pendingScreenOffLaunch = null
    }

    private fun cleanup() {
        cancelScheduledLaunch()
        cancelPinUnlock()
        dismissCalibrationOverlay()
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: IllegalArgumentException) {
                // Already unregistered.
            }
            receiverRegistered = false
        }
        LockSessionBridge.detachService(this)
    }

    companion object {
        private const val TAG = "GamepadLock"
        private const val SCREEN_OFF_LAUNCH_DELAY_MS = 150L
        private const val CURTAIN_POST_DISPATCH_TIMEOUT_MS = 1_500L
    }
}
