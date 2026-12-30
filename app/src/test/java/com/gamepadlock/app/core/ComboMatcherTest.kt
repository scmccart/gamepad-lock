package com.gamepadlock.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ComboMatcherTest {
    private val secret = listOf(
        GamepadButton.DPAD_UP,
        GamepadButton.DPAD_DOWN,
        GamepadButton.BUTTON_A,
        GamepadButton.BUTTON_B,
    )
    private val digest = ComboDigest(hashHex = "dummy", saltHex = "dummy", length = secret.size)

    private fun createMatcher(): ComboMatcher {
        return ComboMatcher(digest) { candidate, _ -> candidate == secret }
    }

    @Test
    fun progressiveEntryAndMatch_resetsFailures() {
        val matcher = createMatcher()
        // Trigger one failure first
        val wrong = listOf(
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_X,
        )
        wrong.forEachIndexed { idx, btn ->
            matcher.onButton(btn, idx * 100L)
        }
        assertEquals(1, matcher.snapshot(500L).failedAttempts)

        // Now enter valid combo
        assertEquals(UnlockStatus.ENTERING, matcher.onButton(GamepadButton.DPAD_UP, 1_000L).status)
        assertEquals(1, matcher.snapshot(1_000L).enteredCount)
        assertEquals(UnlockStatus.ENTERING, matcher.onButton(GamepadButton.DPAD_DOWN, 1_100L).status)
        assertEquals(UnlockStatus.ENTERING, matcher.onButton(GamepadButton.BUTTON_A, 1_200L).status)
        val matched = matcher.onButton(GamepadButton.BUTTON_B, 1_300L)

        assertEquals(UnlockStatus.MATCHED, matched.status)
        assertEquals(0, matched.failedAttempts)
        assertEquals(0, matched.enteredCount)
    }

    @Test
    fun idleTimeout_clearsStalePartialBuffer() {
        val matcher = createMatcher()
        matcher.onButton(GamepadButton.DPAD_UP, 1_000L)
        matcher.onButton(GamepadButton.DPAD_DOWN, 1_200L)
        assertEquals(2, matcher.snapshot(1_200L).enteredCount)

        val afterTick = matcher.onTick(1_200L + ComboMatcher.IDLE_BUFFER_RESET_MS + 1L)
        assertEquals(0, afterTick.enteredCount)
        assertEquals(UnlockStatus.IDLE, afterTick.status)

        // Stale prefix must not carry over even if onTick was not called first.
        matcher.onButton(GamepadButton.DPAD_UP, 10_000L)
        matcher.onButton(GamepadButton.DPAD_DOWN, 10_100L)
        val next = matcher.onButton(GamepadButton.BUTTON_A, 10_100L + ComboMatcher.IDLE_BUFFER_RESET_MS + 5L)
        assertEquals(1, next.enteredCount)
        assertEquals(UnlockStatus.ENTERING, next.status)
    }

    @Test
    fun fiveFailures_triggerCooldownAndIgnoreInputUntilExpired() {
        val matcher = createMatcher()
        var now = 0L
        repeat(4) {
            repeat(4) {
                now += 100L
                matcher.onButton(GamepadButton.L1, now)
            }
            assertEquals(UnlockStatus.WRONG_COMBO, matcher.snapshot(now).status)
        }

        // 5th wrong attempt triggers cooldown
        repeat(4) {
            now += 100L
            matcher.onButton(GamepadButton.L1, now)
        }
        val cooldownState = matcher.snapshot(now)
        assertEquals(UnlockStatus.COOLDOWN, cooldownState.status)
        assertEquals(5, cooldownState.failedAttempts)
        assertEquals(ComboMatcher.COOLDOWN_DURATION_MS, cooldownState.cooldownRemainingMs)

        // Inputs during cooldown stay blocked
        val blocked = matcher.onButton(GamepadButton.DPAD_UP, now + 5_000L)
        assertEquals(UnlockStatus.COOLDOWN, blocked.status)
        assertEquals(0, blocked.enteredCount)
        assertEquals(5_000L, blocked.cooldownRemainingMs)

        // After cooldown expires, input resumes
        val afterCooldown = matcher.onButton(
            GamepadButton.DPAD_UP,
            now + ComboMatcher.COOLDOWN_DURATION_MS + 1L,
        )
        assertEquals(UnlockStatus.ENTERING, afterCooldown.status)
        assertEquals(1, afterCooldown.enteredCount)
    }

    @Test
    fun tenFailures_triggerSystemPinFallback() {
        val matcher = createMatcher()
        var now = 0L
        for (attempt in 1..10) {
            if (attempt == 6) {
                now += ComboMatcher.COOLDOWN_DURATION_MS + 50L
            }
            repeat(4) {
                now += 100L
                matcher.onButton(GamepadButton.R1, now)
            }
        }
        val state = matcher.snapshot(now)
        assertEquals(UnlockStatus.FALLBACK_TO_SYSTEM_PIN, state.status)
        assertEquals(10, state.failedAttempts)
    }
}
