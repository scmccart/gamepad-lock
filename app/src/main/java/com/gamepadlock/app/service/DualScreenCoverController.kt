package com.gamepadlock.app.service

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView

class DualScreenCoverController(
    private val activityContext: Context,
) {
    private val displayManager: DisplayManager =
        activityContext.getSystemService(DisplayManager::class.java)
    private val presentations = HashMap<Int, Presentation>()
    private var started = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            if (started) coverIfSecondary(displayId)
        }

        override fun onDisplayRemoved(displayId: Int) {
            dismissPresentation(displayId)
        }

        override fun onDisplayChanged(displayId: Int) {
            if (started) coverIfSecondary(displayId)
        }
    }

    fun start() {
        if (started) return
        started = true
        displayManager.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        for (display in displayManager.displays) {
            coverIfSecondary(display.displayId)
        }
    }

    fun stop() {
        if (!started) return
        started = false
        displayManager.unregisterDisplayListener(displayListener)
        val ids = presentations.keys.toList()
        for (id in ids) {
            dismissPresentation(id)
        }
    }

    private fun coverIfSecondary(displayId: Int) {
        if (displayId == Display.DEFAULT_DISPLAY) return
        if (displayId in presentations) return
        val display = displayManager.getDisplay(displayId) ?: return
        if (display.state == Display.STATE_OFF) return

        try {
            val presentation = OledBlackCoverPresentation(activityContext, display)
            presentation.window?.apply {
                addFlags(
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                )
            }
            presentation.show()
            presentations[displayId] = presentation
        } catch (_: Throwable) {
            // Secondary display may not allow Presentation windows in transient lid states.
        }
    }

    private fun dismissPresentation(displayId: Int) {
        val presentation = presentations.remove(displayId) ?: return
        try {
            if (presentation.isShowing) {
                presentation.dismiss()
            }
        } catch (_: Throwable) {
            // Already detached.
        }
    }

    private class OledBlackCoverPresentation(
        outerContext: Context,
        display: Display,
    ) : Presentation(outerContext, display) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.BLACK)
            }
            val clock = TextClock(context).apply {
                format12Hour = "h:mm"
                format24Hour = "HH:mm"
                textSize = 44f
                setTextColor(Color.argb(0x2E, 0xE2, 0xE8, 0xF0)) // ~18% opacity OLED-safe clock
                gravity = Gravity.CENTER
            }
            val label = TextView(context).apply {
                text = "LOCKED  •  USE GAMEPAD ON PRIMARY SCREEN"
                textSize = 11f
                letterSpacing = 0.14f
                setTextColor(Color.argb(0x2E, 0x94, 0xA3, 0xB8))
                gravity = Gravity.CENTER
                setPadding(0, 12, 0, 0)
            }
            root.addView(clock)
            root.addView(label)
            setContentView(root)
        }
    }
}
