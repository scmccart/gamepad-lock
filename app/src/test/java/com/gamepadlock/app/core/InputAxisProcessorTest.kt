package com.gamepadlock.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputAxisProcessorTest {
    @Test
    fun hatAxis_hysteresisPressesOnceAndReleasesCleanly() {
        val processor = InputAxisProcessor()

        // Below press threshold -> nothing
        assertTrue(processor.onMotionAxes(hatX = 0.4f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 100L).isEmpty())

        // Cross press threshold -> emits DPAD_RIGHT once
        assertEquals(
            listOf(GamepadButton.DPAD_RIGHT),
            processor.onMotionAxes(hatX = 0.6f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 200L),
        )

        // Still held above release threshold -> no repeat
        assertTrue(processor.onMotionAxes(hatX = 0.35f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 300L).isEmpty())

        // Drop below release threshold -> armed again
        assertTrue(processor.onMotionAxes(hatX = 0.1f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 400L).isEmpty())

        // Press again -> emits DPAD_RIGHT
        assertEquals(
            listOf(GamepadButton.DPAD_RIGHT),
            processor.onMotionAxes(hatX = 1.0f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 500L),
        )
    }

    @Test
    fun analogTriggers_emitL2AndR2OnRisingEdge() {
        val processor = InputAxisProcessor()

        assertEquals(
            listOf(GamepadButton.L2, GamepadButton.R2),
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0.8f, rightTrigger = 0.9f, eventTimeMs = 100L),
        )
        assertTrue(
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0.6f, rightTrigger = 0.4f, eventTimeMs = 200L).isEmpty(),
        )
        assertTrue(
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0.1f, rightTrigger = 0.1f, eventTimeMs = 300L).isEmpty(),
        )
        assertEquals(
            listOf(GamepadButton.L2),
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0.7f, rightTrigger = 0.0f, eventTimeMs = 400L),
        )
    }

    @Test
    fun crossSourceDedup_suppressesDuplicateHatAndDpadKeyWithinWindow() {
        val processor = InputAxisProcessor()

        assertTrue(processor.onKeyButton(GamepadButton.DPAD_UP, eventTimeMs = 1_000L))
        // Motion hat event within 60ms window is deduplicated
        assertTrue(
            processor.onMotionAxes(hatX = 0f, hatY = -1.0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 1_030L).isEmpty(),
        )
        // Release hat
        assertTrue(
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 1_100L).isEmpty(),
        )
        // After window passes, motion emits normally
        assertEquals(
            listOf(GamepadButton.DPAD_UP),
            processor.onMotionAxes(hatX = 0f, hatY = -1.0f, leftTrigger = 0f, rightTrigger = 0f, eventTimeMs = 1_150L),
        )
    }

    @Test
    fun crossSourceDedup_suppressesDuplicateTriggerAndKeyEvent() {
        val processor = InputAxisProcessor()

        assertEquals(
            listOf(GamepadButton.R2),
            processor.onMotionAxes(hatX = 0f, hatY = 0f, leftTrigger = 0f, rightTrigger = 1.0f, eventTimeMs = 2_000L),
        )
        assertFalse(processor.onKeyButton(GamepadButton.R2, eventTimeMs = 2_040L))
        assertTrue(processor.onKeyButton(GamepadButton.R2, eventTimeMs = 2_090L))
    }

    @Test
    fun exactTimestampDedup_preventsDualPipelineDelivery() {
        val processor = InputAxisProcessor()

        assertTrue(processor.onKeyButton(GamepadButton.BUTTON_A, eventTimeMs = 5_000L))
        assertFalse(processor.onKeyButton(GamepadButton.BUTTON_A, eventTimeMs = 5_000L))
        assertTrue(processor.onKeyButton(GamepadButton.BUTTON_A, eventTimeMs = 5_001L))
    }
}
