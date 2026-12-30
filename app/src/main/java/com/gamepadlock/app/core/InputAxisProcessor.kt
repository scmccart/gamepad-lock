package com.gamepadlock.app.core

enum class InputSourceKind {
    KEY_EVENT,
    MOTION_AXIS,
}

class InputAxisProcessor(
    private val pressThreshold: Float = PRESS_THRESHOLD,
    private val releaseThreshold: Float = RELEASE_THRESHOLD,
    private val dedupWindowMs: Long = DEDUP_WINDOW_MS,
) {
    private var hatLeftDown = false
    private var hatRightDown = false
    private var hatUpDown = false
    private var hatDownDown = false
    private var lTriggerDown = false
    private var rTriggerDown = false

    private val lastEmittedByButton = HashMap<GamepadButton, Pair<InputSourceKind, Long>>()
    private val lastExactTimestampByButton = HashMap<GamepadButton, Long>()

    fun onKeyButton(button: GamepadButton, eventTimeMs: Long): Boolean {
        return acceptIfNotDuplicate(button, InputSourceKind.KEY_EVENT, eventTimeMs)
    }

    fun onMotionAxes(
        hatX: Float,
        hatY: Float,
        leftTrigger: Float,
        rightTrigger: Float,
        eventTimeMs: Long,
    ): List<GamepadButton> {
        val emitted = ArrayList<GamepadButton>(4)

        if (updateAxis(hatLeftDown, hatX <= -pressThreshold, hatX > -releaseThreshold).also { hatLeftDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.DPAD_LEFT, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.DPAD_LEFT)
            }
        }
        if (updateAxis(hatRightDown, hatX >= pressThreshold, hatX < releaseThreshold).also { hatRightDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.DPAD_RIGHT, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.DPAD_RIGHT)
            }
        }
        if (updateAxis(hatUpDown, hatY <= -pressThreshold, hatY > -releaseThreshold).also { hatUpDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.DPAD_UP, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.DPAD_UP)
            }
        }
        if (updateAxis(hatDownDown, hatY >= pressThreshold, hatY < releaseThreshold).also { hatDownDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.DPAD_DOWN, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.DPAD_DOWN)
            }
        }
        if (updateAxis(lTriggerDown, leftTrigger >= pressThreshold, leftTrigger < releaseThreshold).also { lTriggerDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.L2, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.L2)
            }
        }
        if (updateAxis(rTriggerDown, rightTrigger >= pressThreshold, rightTrigger < releaseThreshold).also { rTriggerDown = it.first }.second) {
            if (acceptIfNotDuplicate(GamepadButton.R2, InputSourceKind.MOTION_AXIS, eventTimeMs)) {
                emitted.add(GamepadButton.R2)
            }
        }

        return emitted
    }

    fun reset() {
        hatLeftDown = false
        hatRightDown = false
        hatUpDown = false
        hatDownDown = false
        lTriggerDown = false
        rTriggerDown = false
        lastEmittedByButton.clear()
        lastExactTimestampByButton.clear()
    }

    private fun updateAxis(currentlyDown: Boolean, pressed: Boolean, released: Boolean): Pair<Boolean, Boolean> {
        return when {
            !currentlyDown && pressed -> true to true
            currentlyDown && released -> false to false
            else -> currentlyDown to false
        }
    }

    private fun acceptIfNotDuplicate(
        button: GamepadButton,
        source: InputSourceKind,
        eventTimeMs: Long,
    ): Boolean {
        // Exact timestamp dedup handles dual delivery of the same KeyEvent across Activity + AccessibilityService.
        val lastExact = lastExactTimestampByButton[button]
        if (lastExact != null && lastExact == eventTimeMs) {
            return false
        }

        // Cross-source dedup prevents hat/trigger MotionEvents + DPAD/L2/R2 KeyEvents double-firing.
        val previous = lastEmittedByButton[button]
        if (previous != null && previous.first != source) {
            val delta = kotlin.math.abs(eventTimeMs - previous.second)
            if (delta <= dedupWindowMs) {
                return false
            }
        }

        lastExactTimestampByButton[button] = eventTimeMs
        lastEmittedByButton[button] = source to eventTimeMs
        return true
    }

    companion object {
        const val PRESS_THRESHOLD = 0.5f
        const val RELEASE_THRESHOLD = 0.25f
        const val DEDUP_WINDOW_MS = 60L
    }
}
