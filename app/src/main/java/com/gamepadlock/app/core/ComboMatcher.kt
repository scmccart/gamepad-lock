package com.gamepadlock.app.core

enum class UnlockStatus {
    IDLE,
    ENTERING,
    MATCHED,
    WRONG_COMBO,
    COOLDOWN,
    FALLBACK_TO_SYSTEM_PIN,
}

data class LockInputState(
    val enteredCount: Int,
    val expectedLength: Int,
    val failedAttempts: Int,
    val cooldownRemainingMs: Long,
    val status: UnlockStatus,
)

class ComboMatcher(
    private val digest: ComboDigest,
    private val verifier: (List<GamepadButton>, ComboDigest) -> Boolean = ComboHasher::verify,
) {
    private val buffer = ArrayList<GamepadButton>(digest.length)
    private var lastInputMs: Long = Long.MIN_VALUE
    private var failedAttempts: Int = 0
    private var cooldownUntilMs: Long = 0L
    private var currentStatus: UnlockStatus = UnlockStatus.IDLE

    fun onButton(button: GamepadButton, nowMs: Long): LockInputState {
        if (nowMs < cooldownUntilMs) {
            currentStatus = UnlockStatus.COOLDOWN
            return snapshot(nowMs)
        }
        if (currentStatus == UnlockStatus.COOLDOWN) {
            cooldownUntilMs = 0L
            currentStatus = UnlockStatus.IDLE
        }
        if (currentStatus == UnlockStatus.MATCHED) {
            return snapshot(nowMs)
        }
        if (buffer.isNotEmpty() && lastInputMs != Long.MIN_VALUE && nowMs - lastInputMs > IDLE_BUFFER_RESET_MS) {
            buffer.clear()
        }

        lastInputMs = nowMs
        buffer.add(button)

        if (buffer.size < digest.length) {
            currentStatus = UnlockStatus.ENTERING
            return snapshot(nowMs)
        }

        val matched = verifier(buffer, digest)
        buffer.clear()

        if (matched) {
            failedAttempts = 0
            cooldownUntilMs = 0L
            currentStatus = UnlockStatus.MATCHED
            return snapshot(nowMs)
        }

        failedAttempts += 1
        currentStatus = when {
            failedAttempts >= MAX_ATTEMPTS_BEFORE_SYSTEM_FALLBACK -> {
                UnlockStatus.FALLBACK_TO_SYSTEM_PIN
            }
            failedAttempts % MAX_ATTEMPTS_BEFORE_COOLDOWN == 0 -> {
                cooldownUntilMs = nowMs + COOLDOWN_DURATION_MS
                UnlockStatus.COOLDOWN
            }
            else -> UnlockStatus.WRONG_COMBO
        }
        return snapshot(nowMs)
    }

    fun onTick(nowMs: Long): LockInputState {
        if (cooldownUntilMs > 0L && nowMs >= cooldownUntilMs) {
            cooldownUntilMs = 0L
            if (currentStatus == UnlockStatus.COOLDOWN) {
                currentStatus = UnlockStatus.IDLE
            }
        }
        if (buffer.isNotEmpty() && lastInputMs != Long.MIN_VALUE && nowMs - lastInputMs > IDLE_BUFFER_RESET_MS) {
            buffer.clear()
            if (currentStatus == UnlockStatus.ENTERING) {
                currentStatus = UnlockStatus.IDLE
            }
        }
        return snapshot(nowMs)
    }

    fun resetForNewLock() {
        buffer.clear()
        lastInputMs = Long.MIN_VALUE
        cooldownUntilMs = 0L
        currentStatus = UnlockStatus.IDLE
    }

    fun snapshot(nowMs: Long): LockInputState {
        val remaining = (cooldownUntilMs - nowMs).coerceAtLeast(0L)
        return LockInputState(
            enteredCount = buffer.size,
            expectedLength = digest.length,
            failedAttempts = failedAttempts,
            cooldownRemainingMs = remaining,
            status = currentStatus,
        )
    }

    companion object {
        const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 5
        const val MAX_ATTEMPTS_BEFORE_SYSTEM_FALLBACK = 10
        const val COOLDOWN_DURATION_MS = 10_000L
        const val IDLE_BUFFER_RESET_MS = 4_000L
    }
}
