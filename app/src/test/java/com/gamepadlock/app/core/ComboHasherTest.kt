package com.gamepadlock.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComboHasherTest {
    @Test
    fun hashAndVerify_validCombo_succeeds() {
        val combo = listOf(
            GamepadButton.DPAD_UP,
            GamepadButton.DPAD_UP,
            GamepadButton.DPAD_DOWN,
            GamepadButton.BUTTON_A,
        )
        val digest = ComboHasher.hash(combo)

        assertEquals(combo.size, digest.length)
        assertTrue(ComboHasher.verify(combo, digest))
    }

    @Test
    fun verify_wrongOrder_fails() {
        val combo = listOf(
            GamepadButton.DPAD_UP,
            GamepadButton.DPAD_DOWN,
            GamepadButton.DPAD_LEFT,
            GamepadButton.DPAD_RIGHT,
        )
        val wrongOrder = listOf(
            GamepadButton.DPAD_DOWN,
            GamepadButton.DPAD_UP,
            GamepadButton.DPAD_LEFT,
            GamepadButton.DPAD_RIGHT,
        )
        val digest = ComboHasher.hash(combo)

        assertFalse(ComboHasher.verify(wrongOrder, digest))
    }

    @Test
    fun verify_wrongButton_fails() {
        val combo = listOf(
            GamepadButton.L1,
            GamepadButton.R1,
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_Y,
        )
        val wrongButton = listOf(
            GamepadButton.L1,
            GamepadButton.R1,
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_A,
        )
        val digest = ComboHasher.hash(combo)

        assertFalse(ComboHasher.verify(wrongButton, digest))
    }

    @Test
    fun verify_wrongLength_fails() {
        val combo = listOf(
            GamepadButton.BUTTON_A,
            GamepadButton.BUTTON_B,
            GamepadButton.BUTTON_X,
            GamepadButton.BUTTON_Y,
        )
        val digest = ComboHasher.hash(combo)

        assertFalse(ComboHasher.verify(combo + GamepadButton.START, digest))
        assertFalse(ComboHasher.verify(combo.dropLast(1), digest))
    }

    @Test
    fun hash_sameCombo_generatesUniqueSaltsAndHashes() {
        val combo = listOf(
            GamepadButton.DPAD_LEFT,
            GamepadButton.DPAD_RIGHT,
            GamepadButton.BUTTON_B,
            GamepadButton.BUTTON_A,
        )
        val first = ComboHasher.hash(combo)
        val second = ComboHasher.hash(combo)

        assertNotEquals(first.saltHex, second.saltHex)
        assertNotEquals(first.hashHex, second.hashHex)
        assertTrue(ComboHasher.verify(combo, first))
        assertTrue(ComboHasher.verify(combo, second))
    }

    @Test(expected = IllegalArgumentException::class)
    fun hash_tooShort_throws() {
        ComboHasher.hash(
            listOf(
                GamepadButton.BUTTON_A,
                GamepadButton.BUTTON_B,
                GamepadButton.BUTTON_X,
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun hash_tooLong_throws() {
        ComboHasher.hash(List(ComboHasher.MAX_COMBO_LENGTH + 1) { GamepadButton.BUTTON_A })
    }
}
