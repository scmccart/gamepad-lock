package com.gamepadlock.app.data

import android.content.Context
import android.content.SharedPreferences
import com.gamepadlock.app.core.ButtonLabelStyle
import com.gamepadlock.app.core.ComboDigest
import com.gamepadlock.app.core.ComboHasher
import com.gamepadlock.app.core.GamepadButton
import com.gamepadlock.app.core.PinPadLayout
import com.gamepadlock.app.core.UnlockMethod
import com.gamepadlock.app.core.UnlockTimingConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockSettingsSnapshot(
    val enabled: Boolean = false,
    val hasCombo: Boolean = false,
    val comboLength: Int = 0,
    val hasPin: Boolean = false,
    val pinLength: Int = 0,
    val pressEnterAfterPin: Boolean = true,
    val unlockMethod: UnlockMethod = UnlockMethod.AUTO,
    val buttonLabelStyle: ButtonLabelStyle = ButtonLabelStyle.XBOX,
    val coverSecondaryDisplay: Boolean = true,
    val coverKeypadDuringUnlock: Boolean = true,
    val swapDualScreenUi: Boolean = false,
    val hapticFeedback: Boolean = true,
    val interKeyDelayMs: Long = 110L,
    val bouncerSettleDelayMs: Long = 350L,
    val calibrationCount: Int = 0,
    val calibrationSummary: String = "Not calibrated",
    val lastDiagnostic: String = "No diagnostics recorded yet.",
) {
    val isReadyToEnable: Boolean get() = hasCombo && hasPin

    val timingConfig: UnlockTimingConfig
        get() = UnlockTimingConfig(
            bouncerSettleDelayMs = bouncerSettleDelayMs,
            interKeyDelayMs = interKeyDelayMs,
        )
}

class LockConfigRepository private constructor(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSnapshot())
    val settings: StateFlow<LockSettingsSnapshot> = _settings.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        val effective = enabled && readSnapshot().isReadyToEnable
        prefs.edit().putBoolean(KEY_ENABLED, effective).apply()
        refresh()
    }

    fun saveCombo(buttons: List<GamepadButton>) {
        val digest = ComboHasher.hash(buttons)
        prefs.edit()
            .putString(KEY_COMBO_HASH, digest.hashHex)
            .putString(KEY_COMBO_SALT, digest.saltHex)
            .putInt(KEY_COMBO_LENGTH, digest.length)
            .apply()
        refresh()
    }

    fun clearCombo() {
        prefs.edit()
            .remove(KEY_COMBO_HASH)
            .remove(KEY_COMBO_SALT)
            .remove(KEY_COMBO_LENGTH)
            .putBoolean(KEY_ENABLED, false)
            .apply()
        refresh()
    }

    fun getComboDigest(): ComboDigest? {
        val hash = prefs.getString(KEY_COMBO_HASH, null) ?: return null
        val salt = prefs.getString(KEY_COMBO_SALT, null) ?: return null
        val length = prefs.getInt(KEY_COMBO_LENGTH, 0)
        if (length !in ComboHasher.MIN_COMBO_LENGTH..ComboHasher.MAX_COMBO_LENGTH) return null
        return ComboDigest(hashHex = hash, saltHex = salt, length = length)
    }

    fun verifyCombo(buttons: List<GamepadButton>): Boolean {
        val digest = getComboDigest() ?: return false
        return ComboHasher.verify(buttons, digest)
    }

    fun savePin(pin: CharArray) {
        require(pin.isNotEmpty() && pin.all { it in '0'..'9' }) {
            "PIN must contain digits only"
        }
        val blob = KeystoreCipher.encrypt(pin)
        prefs.edit()
            .putString(KEY_PIN_IV, blob.ivBase64)
            .putString(KEY_PIN_CIPHER, blob.ciphertextBase64)
            .putInt(KEY_PIN_LENGTH, pin.size)
            .apply()
        refresh()
    }

    fun clearPin() {
        prefs.edit()
            .remove(KEY_PIN_IV)
            .remove(KEY_PIN_CIPHER)
            .remove(KEY_PIN_LENGTH)
            .putBoolean(KEY_ENABLED, false)
            .apply()
        refresh()
    }

    fun decryptPin(): CharArray? {
        val iv = prefs.getString(KEY_PIN_IV, null) ?: return null
        val cipher = prefs.getString(KEY_PIN_CIPHER, null) ?: return null
        return KeystoreCipher.decrypt(EncryptedBlob(ivBase64 = iv, ciphertextBase64 = cipher))
    }

    fun setPressEnterAfterPin(pressEnter: Boolean) {
        prefs.edit().putBoolean(KEY_PRESS_ENTER, pressEnter).apply()
        refresh()
    }

    fun setUnlockMethod(method: UnlockMethod) {
        prefs.edit().putString(KEY_UNLOCK_METHOD, method.name).apply()
        refresh()
    }

    fun setButtonLabelStyle(style: ButtonLabelStyle) {
        prefs.edit().putString(KEY_LABEL_STYLE, style.name).apply()
        refresh()
    }

    fun setCoverSecondaryDisplay(cover: Boolean) {
        prefs.edit().putBoolean(KEY_COVER_SECONDARY, cover).apply()
        refresh()
    }

    fun setCoverKeypadDuringUnlock(cover: Boolean) {
        prefs.edit().putBoolean(KEY_COVER_KEYPAD_DURING_UNLOCK, cover).apply()
        refresh()
    }

    fun setSwapDualScreenUi(swap: Boolean) {
        prefs.edit().putBoolean(KEY_SWAP_DUAL_UI, swap).apply()
        refresh()
    }

    fun setHapticFeedback(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
        refresh()
    }

    fun setInterKeyDelayMs(delayMs: Long) {
        prefs.edit().putLong(KEY_INTER_KEY_DELAY, delayMs.coerceIn(50L, 400L)).apply()
        refresh()
    }

    fun setBouncerSettleDelayMs(delayMs: Long) {
        prefs.edit().putLong(KEY_BOUNCER_SETTLE_DELAY, delayMs.coerceIn(100L, 1200L)).apply()
        refresh()
    }

    fun saveCalibrationLayout(layout: PinPadLayout) {
        val existing = loadCalibrationMap().toMutableMap()
        val key = dimensionKey(layout.displayWidth, layout.displayHeight)
        existing[key] = layout.serialize()
        prefs.edit()
            .putStringSet(KEY_CALIBRATIONS, existing.entries.map { "${it.key}|${it.value}" }.toSet())
            .apply()
        refresh()
    }

    fun getCalibrationLayout(width: Int, height: Int): PinPadLayout? {
        val map = loadCalibrationMap()
        val exact = map[dimensionKey(width, height)]?.let(PinPadLayout::deserialize)
        if (exact != null) return exact

        // Fall back to matching aspect ratio / orientation if resolution slightly changed.
        val wantLandscape = width >= height
        return map.values
            .mapNotNull(PinPadLayout::deserialize)
            .firstOrNull { (it.displayWidth >= it.displayHeight) == wantLandscape }
    }

    fun clearCalibrationLayouts() {
        prefs.edit().remove(KEY_CALIBRATIONS).apply()
        refresh()
    }

    fun recordDiagnostic(message: String) {
        val safe = message.take(500)
        prefs.edit().putString(KEY_LAST_DIAGNOSTIC, safe).apply()
        refresh()
    }

    private fun refresh() {
        _settings.value = readSnapshot()
    }

    private fun readSnapshot(): LockSettingsSnapshot {
        val hasCombo = getComboDigest() != null
        val comboLength = if (hasCombo) prefs.getInt(KEY_COMBO_LENGTH, 0) else 0
        val hasPin = prefs.getString(KEY_PIN_IV, null) != null &&
            prefs.getString(KEY_PIN_CIPHER, null) != null
        val pinLength = if (hasPin) prefs.getInt(KEY_PIN_LENGTH, 0) else 0
        val calibrations = loadCalibrationMap().values.mapNotNull(PinPadLayout::deserialize)
        val calibrationSummary = if (calibrations.isEmpty()) {
            "Not calibrated"
        } else {
            calibrations.joinToString(", ") {
                val enterFlag = if (com.gamepadlock.app.core.PinKey.ENTER in it.keys) "+Enter" else ""
                "${it.displayWidth}×${it.displayHeight} (${it.keys.size} keys$enterFlag)"
            }
        }
        val method = prefs.getString(KEY_UNLOCK_METHOD, null)
            ?.let { runCatching { UnlockMethod.valueOf(it) }.getOrNull() }
            ?: UnlockMethod.AUTO
        val labelStyle = prefs.getString(KEY_LABEL_STYLE, null)
            ?.let { runCatching { ButtonLabelStyle.valueOf(it) }.getOrNull() }
            ?: ButtonLabelStyle.XBOX
        val ready = hasCombo && hasPin
        val enabled = prefs.getBoolean(KEY_ENABLED, false) && ready

        return LockSettingsSnapshot(
            enabled = enabled,
            hasCombo = hasCombo,
            comboLength = comboLength,
            hasPin = hasPin,
            pinLength = pinLength,
            pressEnterAfterPin = prefs.getBoolean(KEY_PRESS_ENTER, true),
            unlockMethod = method,
            buttonLabelStyle = labelStyle,
            coverSecondaryDisplay = prefs.getBoolean(KEY_COVER_SECONDARY, true),
            coverKeypadDuringUnlock = prefs.getBoolean(KEY_COVER_KEYPAD_DURING_UNLOCK, true),
            swapDualScreenUi = prefs.getBoolean(KEY_SWAP_DUAL_UI, false),
            hapticFeedback = prefs.getBoolean(KEY_HAPTICS, true),
            interKeyDelayMs = prefs.getLong(KEY_INTER_KEY_DELAY, 110L).coerceIn(50L, 400L),
            bouncerSettleDelayMs = prefs.getLong(KEY_BOUNCER_SETTLE_DELAY, 350L).coerceIn(100L, 1200L),
            calibrationCount = calibrations.size,
            calibrationSummary = calibrationSummary,
            lastDiagnostic = prefs.getString(KEY_LAST_DIAGNOSTIC, "No diagnostics recorded yet.")
                ?: "No diagnostics recorded yet.",
        )
    }

    private fun loadCalibrationMap(): Map<String, String> {
        val rawSet = prefs.getStringSet(KEY_CALIBRATIONS, null) ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (entry in rawSet) {
            val idx = entry.indexOf('|')
            if (idx <= 0 || idx >= entry.lastIndex) continue
            result[entry.substring(0, idx)] = entry.substring(idx + 1)
        }
        return result
    }

    private fun dimensionKey(width: Int, height: Int): String = "${width}x$height"

    companion object {
        private const val PREFS_NAME = "gamepadlock_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_COMBO_HASH = "combo_hash"
        private const val KEY_COMBO_SALT = "combo_salt"
        private const val KEY_COMBO_LENGTH = "combo_length"
        private const val KEY_PIN_IV = "pin_iv"
        private const val KEY_PIN_CIPHER = "pin_cipher"
        private const val KEY_PIN_LENGTH = "pin_length"
        private const val KEY_PRESS_ENTER = "press_enter_after_pin"
        private const val KEY_UNLOCK_METHOD = "unlock_method"
        private const val KEY_LABEL_STYLE = "button_label_style"
        private const val KEY_COVER_SECONDARY = "cover_secondary_display"
        private const val KEY_COVER_KEYPAD_DURING_UNLOCK = "cover_keypad_during_unlock"
        private const val KEY_SWAP_DUAL_UI = "swap_dual_screen_ui"
        private const val KEY_HAPTICS = "haptic_feedback"
        private const val KEY_INTER_KEY_DELAY = "inter_key_delay_ms"
        private const val KEY_BOUNCER_SETTLE_DELAY = "bouncer_settle_delay_ms"
        private const val KEY_CALIBRATIONS = "pin_calibrations"
        private const val KEY_LAST_DIAGNOSTIC = "last_diagnostic"

        @Volatile
        private var instance: LockConfigRepository? = null

        fun getInstance(context: Context): LockConfigRepository {
            return instance ?: synchronized(this) {
                instance ?: LockConfigRepository(context).also { instance = it }
            }
        }
    }
}
