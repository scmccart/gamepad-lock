package com.gamepadlock.app.input

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.gamepadlock.app.core.GamepadButton
import com.gamepadlock.app.core.InputAxisProcessor
import kotlin.math.max

class GamepadInputNormalizer(
    private val axisProcessor: InputAxisProcessor = InputAxisProcessor(),
) {
    fun fromKeyEvent(event: KeyEvent): GamepadButton? {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return null
        val button = keyCodeToButton(event.keyCode) ?: return null
        return if (axisProcessor.onKeyButton(button, event.eventTime)) button else null
    }

    fun fromMotionEvent(event: MotionEvent): List<GamepadButton> {
        if (!isJoystickOrGamepadSource(event.source)) return emptyList()
        if (event.action != MotionEvent.ACTION_MOVE) return emptyList()

        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val leftTrigger = max(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE),
        )
        val rightTrigger = max(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS),
        )
        return axisProcessor.onMotionAxes(
            hatX = hatX,
            hatY = hatY,
            leftTrigger = leftTrigger,
            rightTrigger = rightTrigger,
            eventTimeMs = event.eventTime,
        )
    }

    fun reset() {
        axisProcessor.reset()
    }

    companion object {
        fun keyCodeToButton(keyCode: Int): GamepadButton? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> GamepadButton.DPAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> GamepadButton.DPAD_DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> GamepadButton.DPAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> GamepadButton.DPAD_RIGHT
            KeyEvent.KEYCODE_BUTTON_A -> GamepadButton.BUTTON_A
            KeyEvent.KEYCODE_BUTTON_B -> GamepadButton.BUTTON_B
            KeyEvent.KEYCODE_BUTTON_X -> GamepadButton.BUTTON_X
            KeyEvent.KEYCODE_BUTTON_Y -> GamepadButton.BUTTON_Y
            KeyEvent.KEYCODE_BUTTON_L1 -> GamepadButton.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> GamepadButton.R1
            KeyEvent.KEYCODE_BUTTON_L2 -> GamepadButton.L2
            KeyEvent.KEYCODE_BUTTON_R2 -> GamepadButton.R2
            KeyEvent.KEYCODE_BUTTON_START -> GamepadButton.START
            KeyEvent.KEYCODE_BUTTON_SELECT -> GamepadButton.SELECT
            KeyEvent.KEYCODE_BUTTON_THUMBL -> GamepadButton.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> GamepadButton.R3
            else -> null
        }

        fun isGamepadKeyCode(keyCode: Int): Boolean {
            return keyCodeToButton(keyCode) != null
        }

        fun isFromGamepad(event: KeyEvent): Boolean {
            val source = event.source
            return (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                (source and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD
        }

        fun isJoystickOrGamepadSource(source: Int): Boolean {
            return (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        }
    }
}
