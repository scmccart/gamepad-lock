package com.gamepadlock.app.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Opaque OLED-black pass-through overlay displayed via TYPE_ACCESSIBILITY_OVERLAY while the
 * Accessibility bridge taps the Android PIN pad underneath. Because it is a trusted Accessibility
 * overlay with FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE, both ACTION_CLICK and dispatchGesture
 * pass through to the SystemUI bouncer while visually hiding the keypad.
 */
class UnlockCurtainOverlay(
    private val service: AccessibilityService,
) {
    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var curtainView: LinearLayout? = null

    private val watchdogDismissRunnable = Runnable {
        if (curtainView != null) {
            Log.i(TAG, "Unlock curtain watchdog expired — dismissing")
            dismiss()
        }
    }

    private val delayedDismissRunnable = Runnable {
        if (curtainView != null) {
            Log.i(TAG, "Unlock curtain post-dispatch timer expired — dismissing")
            dismiss()
        }
    }

    val isShowing: Boolean
        get() = curtainView != null

    fun show(): Boolean {
        mainHandler.removeCallbacks(delayedDismissRunnable)
        mainHandler.removeCallbacks(watchdogDismissRunnable)
        if (curtainView != null) {
            mainHandler.postDelayed(watchdogDismissRunnable, MAX_VISIBLE_MS)
            return true
        }

        val container = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
        }

        val dotDrawable = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#22C55E"))
        }
        val dot = View(service).apply {
            background = dotDrawable
        }
        val dotParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
            marginEnd = dp(10)
        }

        val label = TextView(service).apply {
            text = "Unlocking…"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
        }

        container.addView(dot, dotParams)
        container.addView(label)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        return try {
            windowManager.addView(container, params)
            curtainView = container
            mainHandler.postDelayed(watchdogDismissRunnable, MAX_VISIBLE_MS)
            Log.i(TAG, "Unlock curtain shown")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to show unlock curtain: ${t.javaClass.simpleName}")
            false
        }
    }

    fun dismissAfter(delayMs: Long) {
        if (curtainView == null) return
        mainHandler.removeCallbacks(delayedDismissRunnable)
        mainHandler.postDelayed(delayedDismissRunnable, delayMs.coerceAtLeast(0L))
    }

    fun dismiss() {
        mainHandler.removeCallbacks(delayedDismissRunnable)
        mainHandler.removeCallbacks(watchdogDismissRunnable)
        val view = curtainView ?: return
        curtainView = null
        try {
            windowManager.removeView(view)
            Log.i(TAG, "Unlock curtain dismissed")
        } catch (_: Throwable) {
            // Already removed.
        }
    }

    private fun dp(value: Int): Int {
        return (value * service.resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val TAG = "GamepadLock"
        private const val MAX_VISIBLE_MS = 5_000L
    }
}
