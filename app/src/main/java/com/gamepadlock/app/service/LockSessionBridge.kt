package com.gamepadlock.app.service

import com.gamepadlock.app.core.GamepadButton
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

enum class PinUnlockPhase {
    IDLE,
    WAITING_FOR_BOUNCER,
    ENTERING_PIN,
    SUCCEEDED,
    FAILED,
}

data class ForwardedGamepadKey(
    val button: GamepadButton,
    val eventTimeMs: Long,
)

object LockSessionBridge {
    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _isLockActivityVisible = MutableStateFlow(false)
    val isLockActivityVisible: StateFlow<Boolean> = _isLockActivityVisible.asStateFlow()

    private val _unlockPhase = MutableStateFlow(PinUnlockPhase.IDLE)
    val unlockPhase: StateFlow<PinUnlockPhase> = _unlockPhase.asStateFlow()

    private val _calibrationActive = MutableStateFlow(false)
    val calibrationActive: StateFlow<Boolean> = _calibrationActive.asStateFlow()

    private val _calibrationArmed = MutableStateFlow(false)
    val calibrationArmed: StateFlow<Boolean> = _calibrationArmed.asStateFlow()

    private val _lastDiagnostic = MutableStateFlow("No diagnostics yet.")
    val lastDiagnostic: StateFlow<String> = _lastDiagnostic.asStateFlow()

    private val _forwardedKeys = MutableSharedFlow<ForwardedGamepadKey>(extraBufferCapacity = 16)
    val forwardedKeys: SharedFlow<ForwardedGamepadKey> = _forwardedKeys.asSharedFlow()

    private val _userPresentSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val userPresentSignal: SharedFlow<Unit> = _userPresentSignal.asSharedFlow()

    private val _calibrationFinishedSignal = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val calibrationFinishedSignal: SharedFlow<String> = _calibrationFinishedSignal.asSharedFlow()

    private var serviceRef: WeakReference<GamepadLockAccessibilityService>? = null

    fun attachService(service: GamepadLockAccessibilityService) {
        serviceRef = WeakReference(service)
        _serviceConnected.value = true
    }

    fun detachService(service: GamepadLockAccessibilityService) {
        if (serviceRef?.get() === service) {
            serviceRef = null
            _serviceConnected.value = false
            _calibrationActive.value = false
            _calibrationArmed.value = false
            _unlockPhase.value = PinUnlockPhase.IDLE
        }
    }

    fun setLockActivityVisible(visible: Boolean) {
        _isLockActivityVisible.value = visible
    }

    fun setUnlockPhase(phase: PinUnlockPhase) {
        _unlockPhase.value = phase
    }

    fun setCalibrationActive(active: Boolean) {
        _calibrationActive.value = active
    }

    fun armCalibration(armed: Boolean) {
        _calibrationArmed.value = armed
    }

    fun updateDiagnostic(message: String) {
        _lastDiagnostic.value = message
    }

    fun emitForwardedKey(button: GamepadButton, eventTimeMs: Long) {
        _forwardedKeys.tryEmit(ForwardedGamepadKey(button, eventTimeMs))
    }

    fun emitUserPresent() {
        _unlockPhase.value = PinUnlockPhase.IDLE
        _userPresentSignal.tryEmit(Unit)
    }

    fun emitCalibrationFinished(message: String) {
        _calibrationActive.value = false
        _calibrationArmed.value = false
        _lastDiagnostic.value = message
        _calibrationFinishedSignal.tryEmit(message)
    }

    fun requestPinUnlock(): Boolean {
        val service = serviceRef?.get() ?: return false
        service.beginPinUnlock()
        return true
    }

    fun cancelPinUnlock() {
        serviceRef?.get()?.cancelPinUnlock()
        _unlockPhase.value = PinUnlockPhase.IDLE
    }

    fun showCalibrationOverlay(): Boolean {
        val service = serviceRef?.get() ?: return false
        return service.showCalibrationOverlay()
    }

    fun dismissCalibrationOverlay() {
        serviceRef?.get()?.dismissCalibrationOverlay()
    }

    fun armCalibrationAndLock(): Boolean {
        val service = serviceRef?.get() ?: return false
        return service.armCalibrationAndLock()
    }

    fun inspectNodesNow(): String {
        val service = serviceRef?.get()
            ?: return "Accessibility service is not connected."
        return service.inspectNodesNow()
    }

    fun lockScreenNow(): Boolean {
        val service = serviceRef?.get() ?: return false
        return service.lockScreenNow()
    }
}
