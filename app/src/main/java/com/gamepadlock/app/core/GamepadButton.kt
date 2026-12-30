package com.gamepadlock.app.core

enum class ButtonLabelStyle {
    XBOX,
    NINTENDO,
}

enum class GamepadButton(val wireCode: String) {
    DPAD_UP("UP"),
    DPAD_DOWN("DOWN"),
    DPAD_LEFT("LEFT"),
    DPAD_RIGHT("RIGHT"),
    BUTTON_A("BTN_A"),
    BUTTON_B("BTN_B"),
    BUTTON_X("BTN_X"),
    BUTTON_Y("BTN_Y"),
    L1("L1"),
    R1("R1"),
    L2("L2"),
    R2("R2"),
    START("START"),
    SELECT("SELECT"),
    L3("L3"),
    R3("R3"),
    ;

    fun displayLabel(style: ButtonLabelStyle): String = when (this) {
        DPAD_UP -> "↑"
        DPAD_DOWN -> "↓"
        DPAD_LEFT -> "←"
        DPAD_RIGHT -> "→"
        BUTTON_A -> if (style == ButtonLabelStyle.NINTENDO) "B" else "A"
        BUTTON_B -> if (style == ButtonLabelStyle.NINTENDO) "A" else "B"
        BUTTON_X -> if (style == ButtonLabelStyle.NINTENDO) "Y" else "X"
        BUTTON_Y -> if (style == ButtonLabelStyle.NINTENDO) "X" else "Y"
        L1 -> "L1"
        R1 -> "R1"
        L2 -> "L2"
        R2 -> "R2"
        START -> "START"
        SELECT -> "SELECT"
        L3 -> "L3"
        R3 -> "R3"
    }

    companion object {
        private val byWireCode = entries.associateBy { it.wireCode }

        fun fromWireCode(code: String): GamepadButton? = byWireCode[code]
    }
}
