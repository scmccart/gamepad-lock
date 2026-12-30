package com.gamepadlock.app.core

enum class UnlockMethod(val label: String) {
    AUTO("Auto (Smart Fallback)"),
    NODE_CLICK("Node Click (ACTION_CLICK)"),
    NODE_BOUNDS_TAP("Node Bounds Tap"),
    CALIBRATED_COORDINATES("Calibrated Coordinates"),
}

data class UnlockTimingConfig(
    val bouncerWaitTimeoutMs: Long = 3_000L,
    val bouncerSettleDelayMs: Long = 350L,
    val tapDurationMs: Long = 45L,
    val interKeyDelayMs: Long = 110L,
)
