package com.gamepadlock.app.service

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.gamepadlock.app.core.NormalizedPoint
import com.gamepadlock.app.core.PinKey
import com.gamepadlock.app.core.PinPadLayout

class PinCalibrationOverlay(
    private val service: AccessibilityService,
    private val onSaved: (PinPadLayout) -> Unit,
    private val onCancelled: (String) -> Unit,
) {
    private val windowManager: WindowManager = service.getSystemService(WindowManager::class.java)
    private var promptView: LinearLayout? = null
    private var rootView: FrameLayout? = null
    private var stepIndex: Int = 0
    private val captured = LinkedHashMap<PinKey, NormalizedPoint>()

    // Track auto-docking away from the active keypad row, with manual Top/Bottom toggle per half.
    private var manualDockTop: Boolean? = null
    private var lastAutoDockTop: Boolean = false

    private lateinit var bannerView: LinearLayout
    private lateinit var promptText: TextView
    private lateinit var progressText: TextView
    private lateinit var undoControl: TextView
    private lateinit var skipEnterControl: TextView
    private lateinit var flipControl: TextView
    private lateinit var crosshairView: CrosshairView

    val isShowing: Boolean
        get() = promptView != null || rootView != null

    /**
     * Stage 1: Show a compact floating pill that does NOT block swiping up to reveal the PIN pad.
     */
    fun show(): Boolean {
        return showReadyPrompt()
    }

    fun showReadyPrompt(): Boolean {
        if (isShowing) return true

        val pillBackground = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(Color.argb(0xEE, 0x0B, 0x11, 0x20))
            setStroke(dp(1), Color.argb(0xBB, 0x38, 0xBD, 0xF8))
        }

        val pill = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pillBackground
            setPadding(dp(12), dp(8), dp(8), dp(8))
            isClickable = true
        }

        val label = TextView(service).apply {
            text = "Swipe up to PIN pad, then tap Start"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
        }

        val spacer = View(service)

        val startControl = createControl("Start", "#22C55E") {
            Log.i(TAG, "Calibration Stage 2 started")
            removePromptView()
            if (!beginCapture()) {
                // onCancelled already fired inside beginCapture()
            }
        }

        val cancelControl = createControl("✕", "#EF4444") {
            Log.i(TAG, "Calibration cancelled in Stage 1")
            dismiss()
            showToast("GamepadLock: Calibration cancelled.")
            onCancelled("Calibration cancelled.")
        }.apply {
            contentDescription = "Cancel calibration"
        }

        pill.addView(label)
        pill.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        pill.addView(startControl)
        pill.addView(cancelControl)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(16)
            horizontalMargin = 0.02f
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        return try {
            windowManager.addView(pill, params)
            promptView = pill
            Log.i(TAG, "Calibration Stage 1 prompt shown")
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to show Stage 1 prompt: ${t.javaClass.simpleName}")
            onCancelled("Could not show calibration prompt: ${t.javaClass.simpleName}")
            false
        }
    }

    /**
     * Stage 2: Show the full-screen touch-intercepting overlay with the slim auto-docking bar.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun beginCapture(): Boolean {
        if (rootView != null) return true

        val bounds = windowManager.currentWindowMetrics.bounds
        val displayWidth = bounds.width()
        val displayHeight = bounds.height()
        if (displayWidth <= 0 || displayHeight <= 0) {
            onCancelled("Invalid display bounds for calibration.")
            return false
        }

        stepIndex = 0
        captured.clear()

        val container = FrameLayout(service).apply {
            setBackgroundColor(Color.argb(0x36, 0x00, 0x00, 0x00))
            isClickable = true
            isFocusable = false
        }

        crosshairView = CrosshairView(service)
        container.addView(
            crosshairView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        bannerView = buildSlimBanner()
        lastAutoDockTop = shouldAutoDockTop(stepIndex)
        manualDockTop = null
        container.addView(bannerView, createBannerLayoutParams(dockTop = lastAutoDockTop))

        // Intercept all touches outside banner controls so taps NEVER pass through to Android's real PIN pad!
        container.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val currentBounds = windowManager.currentWindowMetrics.bounds
                val w = currentBounds.width()
                val h = currentBounds.height()
                if (w > 0 && h > 0) {
                    handleTap(event.rawX, event.rawY, w, h)
                }
            }
            true
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        return try {
            windowManager.addView(container, params)
            rootView = container
            updateUi()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to show Stage 2 overlay: ${t.javaClass.simpleName}")
            onCancelled("Could not show calibration overlay: ${t.javaClass.simpleName}")
            false
        }
    }

    fun dismiss() {
        removePromptView()
        val view = rootView ?: return
        rootView = null
        try {
            windowManager.removeView(view)
        } catch (_: Throwable) {
            // Already removed.
        }
    }

    private fun removePromptView() {
        val view = promptView ?: return
        promptView = null
        try {
            windowManager.removeView(view)
        } catch (_: Throwable) {
            // Already removed.
        }
    }

    private fun handleTap(rawX: Float, rawY: Float, displayWidth: Int, displayHeight: Int) {
        val key = PinKey.calibrationOrder.getOrNull(stepIndex) ?: return
        captured[key] = NormalizedPoint.fromPixel(rawX, rawY, displayWidth, displayHeight)
        crosshairView.setPoint(rawX, rawY)

        if (stepIndex >= PinKey.calibrationOrder.lastIndex) {
            finishAndSave(displayWidth, displayHeight)
        } else {
            stepIndex += 1
            updateUi()
        }
    }

    private fun finishAndSave(displayWidth: Int, displayHeight: Int) {
        val layout = PinPadLayout(
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            keys = LinkedHashMap(captured),
        )
        dismiss()
        Log.i(TAG, "Calibration saved for ${displayWidth}x$displayHeight (${layout.keys.size} keys)")
        showToast("GamepadLock: PIN pad calibrated! Unlock normally.")
        onSaved(layout)
    }

    private fun showToast(message: String) {
        try {
            Toast.makeText(service, message, Toast.LENGTH_SHORT).show()
        } catch (_: Throwable) {
            // Ignore toast failures on locked surfaces.
        }
    }

    private fun shouldAutoDockTop(index: Int): Boolean {
        // Keys 1-6 (indices 0..5) sit in the top half -> dock bar at bottom.
        // Keys 7-9, 0, Enter (indices 6..10) sit in the bottom half -> dock bar at top.
        return index >= TOP_HALF_KEY_COUNT
    }

    private fun currentDockTop(): Boolean = manualDockTop ?: shouldAutoDockTop(stepIndex)

    private fun createBannerLayoutParams(dockTop: Boolean): FrameLayout.LayoutParams {
        val gravity = (if (dockTop) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
        return FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            gravity,
        ).apply {
            val hMargin = dp(10)
            val topMargin = if (dockTop) dp(6) else 0
            val bottomMargin = if (dockTop) 0 else dp(6)
            setMargins(hMargin, topMargin, hMargin, bottomMargin)
        }
    }

    private fun applyBannerDock(dockTop: Boolean) {
        bannerView.layoutParams = createBannerLayoutParams(dockTop)
        flipControl.text = if (dockTop) "↓" else "↑"
        flipControl.contentDescription = if (dockTop) "Move bar to bottom" else "Move bar to top"
    }

    private fun updateUi() {
        val autoDockTop = shouldAutoDockTop(stepIndex)
        if (autoDockTop != lastAutoDockTop) {
            lastAutoDockTop = autoDockTop
            manualDockTop = null
        }

        val key = PinKey.calibrationOrder[stepIndex]
        val badgeLabel = if (key == PinKey.ENTER) "Enter" else key.promptLabel
        promptText.text = "Tap [ $badgeLabel ]"
        progressText.text = "${stepIndex + 1}/${PinKey.calibrationOrder.size}"

        undoControl.isEnabled = stepIndex > 0
        undoControl.alpha = if (stepIndex > 0) 1f else 0.35f
        skipEnterControl.visibility = if (key == PinKey.ENTER) View.VISIBLE else View.GONE
        applyBannerDock(currentDockTop())
    }

    private fun buildSlimBanner(): LinearLayout {
        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(Color.argb(0xEE, 0x0B, 0x11, 0x20))
            setStroke(dp(1), Color.argb(0x99, 0x38, 0xBD, 0xF8))
        }

        val banner = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            this.background = background
            setPadding(dp(12), dp(6), dp(8), dp(6))
            isClickable = true // Prevent taps on the bar itself from recording a PIN digit.
        }

        promptText = TextView(service).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            isSingleLine = true
        }

        progressText = TextView(service).apply {
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 12f
            isSingleLine = true
            setPadding(dp(8), 0, dp(8), 0)
        }

        val spacer = View(service)

        undoControl = createControl("Undo", "#38BDF8") {
            if (stepIndex > 0) {
                stepIndex -= 1
                val previousKey = PinKey.calibrationOrder[stepIndex]
                captured.remove(previousKey)
                updateUi()
            }
        }
        skipEnterControl = createControl("Skip", "#22C55E") {
            val bounds = windowManager.currentWindowMetrics.bounds
            finishAndSave(bounds.width(), bounds.height())
        }.apply {
            visibility = View.GONE
        }
        flipControl = createControl("↑", "#E2E8F0") {
            manualDockTop = !currentDockTop()
            applyBannerDock(currentDockTop())
        }
        val cancelControl = createControl("✕", "#EF4444") {
            Log.i(TAG, "Calibration cancelled in Stage 2")
            dismiss()
            showToast("GamepadLock: Calibration cancelled.")
            onCancelled("Calibration cancelled.")
        }.apply {
            contentDescription = "Cancel calibration"
        }

        banner.addView(promptText)
        banner.addView(progressText)
        banner.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        banner.addView(undoControl)
        banner.addView(skipEnterControl)
        banner.addView(flipControl)
        banner.addView(cancelControl)
        return banner
    }

    private fun createControl(label: String, colorHex: String, onClick: () -> Unit): TextView {
        return TextView(service).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(colorHex))
            gravity = Gravity.CENTER
            isSingleLine = true
            minWidth = dp(28)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            isClickable = true
            isFocusable = false
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int {
        return (value * service.resources.displayMetrics.density).toInt()
    }

    private class CrosshairView(service: AccessibilityService) : View(service) {
        private var pointX: Float? = null
        private var pointY: Float? = null
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22C55E")
            style = Paint.Style.FILL
        }

        fun setPoint(x: Float, y: Float) {
            pointX = x
            pointY = y
            invalidate()
            postDelayed({
                if (pointX == x && pointY == y) {
                    pointX = null
                    pointY = null
                    invalidate()
                }
            }, 600L)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = pointX ?: return
            val y = pointY ?: return
            canvas.drawCircle(x, y, 28f, ringPaint)
            canvas.drawCircle(x, y, 8f, dotPaint)
        }
    }

    companion object {
        private const val TAG = "GamepadLock"
        private const val TOP_HALF_KEY_COUNT = 6
    }
}
