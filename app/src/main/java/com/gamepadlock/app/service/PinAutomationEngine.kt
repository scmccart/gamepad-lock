package com.gamepadlock.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import com.gamepadlock.app.core.MatchedPinPad
import com.gamepadlock.app.core.NodeSnapshot
import com.gamepadlock.app.core.PinKey
import com.gamepadlock.app.core.PinNodeMatcher
import com.gamepadlock.app.core.PinPadLayout
import com.gamepadlock.app.core.UnlockMethod
import com.gamepadlock.app.core.UnlockTimingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class PinUnlockResult(
    val attemptedEntry: Boolean,
    val succeededDispatch: Boolean,
    val message: String,
)

private data class LiveNodePair(
    val snapshot: NodeSnapshot,
    val node: AccessibilityNodeInfo,
)

class PinAutomationEngine {
    private var activeJob: Job? = null
    private val windowEvents = Channel<Unit>(Channel.CONFLATED)

    val isActive: Boolean
        get() = activeJob?.isActive == true

    fun notifyAccessibilityEvent() {
        if (isActive) {
            windowEvents.trySend(Unit)
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
    }

    fun startUnlock(
        scope: CoroutineScope,
        service: AccessibilityService,
        pinProvider: () -> CharArray?,
        pressEnterAfterPin: Boolean,
        method: UnlockMethod,
        timing: UnlockTimingConfig,
        calibrationProvider: (width: Int, height: Int) -> PinPadLayout?,
        onStatus: (PinUnlockPhase, String) -> Unit,
        onComplete: (PinUnlockResult) -> Unit,
    ) {
        cancel()
        activeJob = scope.launch {
            var pin: CharArray? = null
            try {
                onStatus(PinUnlockPhase.WAITING_FOR_BOUNCER, "Waiting for Android PIN pad…")
                pin = pinProvider()
                if (pin == null || pin.isEmpty()) {
                    val result = PinUnlockResult(
                        attemptedEntry = false,
                        succeededDispatch = false,
                        message = "Stored PIN could not be decrypted. Re-enter PIN in settings.",
                    )
                    onStatus(PinUnlockPhase.FAILED, result.message)
                    onComplete(result)
                    return@launch
                }

                val bounds = service.getSystemService(WindowManager::class.java)
                    .currentWindowMetrics.bounds
                val displayWidth = bounds.width()
                val displayHeight = bounds.height()

                val result = when (method) {
                    UnlockMethod.CALIBRATED_COORDINATES -> {
                        delay(timing.bouncerSettleDelayMs)
                        enterViaCalibration(
                            service = service,
                            pin = pin,
                            pressEnterAfterPin = pressEnterAfterPin,
                            timing = timing,
                            layout = calibrationProvider(displayWidth, displayHeight),
                            displayWidth = displayWidth,
                            displayHeight = displayHeight,
                            onStatus = onStatus,
                        )
                    }
                    UnlockMethod.NODE_CLICK,
                    UnlockMethod.NODE_BOUNDS_TAP -> {
                        val matched = waitForPinPad(
                            service = service,
                            pin = pin,
                            pressEnterAfterPin = pressEnterAfterPin,
                            timeoutMs = timing.bouncerWaitTimeoutMs,
                        )
                        if (matched == null) {
                            PinUnlockResult(
                                attemptedEntry = false,
                                succeededDispatch = false,
                                message = "SystemUI did not expose PIN keypad nodes. Try Calibrated Coordinates or Auto mode.",
                            )
                        } else {
                            delay(NODE_SETTLE_DELAY_MS)
                            enterViaFreshNodes(
                                service = service,
                                pin = pin,
                                pressEnterAfterPin = pressEnterAfterPin,
                                timing = timing,
                                useBoundsTapOnly = (method == UnlockMethod.NODE_BOUNDS_TAP),
                                onStatus = onStatus,
                            )
                        }
                    }
                    UnlockMethod.AUTO -> {
                        val matched = waitForPinPad(
                            service = service,
                            pin = pin,
                            pressEnterAfterPin = pressEnterAfterPin,
                            timeoutMs = AUTO_NODE_WAIT_MS,
                        )
                        if (matched != null) {
                            delay(NODE_SETTLE_DELAY_MS)
                            enterViaFreshNodes(
                                service = service,
                                pin = pin,
                                pressEnterAfterPin = pressEnterAfterPin,
                                timing = timing,
                                useBoundsTapOnly = false,
                                onStatus = onStatus,
                            )
                        } else {
                            val layout = calibrationProvider(displayWidth, displayHeight)
                            if (layout != null && layout.hasAllKeysForPin(pin, pressEnterAfterPin)) {
                                enterViaCalibration(
                                    service = service,
                                    pin = pin,
                                    pressEnterAfterPin = pressEnterAfterPin,
                                    timing = timing,
                                    layout = layout,
                                    displayWidth = displayWidth,
                                    displayHeight = displayHeight,
                                    onStatus = onStatus,
                                )
                            } else {
                                PinUnlockResult(
                                    attemptedEntry = false,
                                    succeededDispatch = false,
                                    message = "PIN keypad nodes hidden by SystemUI and no matching calibration saved. Calibrate PIN Pad in settings.",
                                )
                            }
                        }
                    }
                }

                onStatus(
                    if (result.succeededDispatch) PinUnlockPhase.SUCCEEDED else PinUnlockPhase.FAILED,
                    result.message,
                )
                onComplete(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (t: Throwable) {
                val msg = "PIN bridge error: ${t.javaClass.simpleName}"
                onStatus(PinUnlockPhase.FAILED, msg)
                onComplete(PinUnlockResult(attemptedEntry = false, succeededDispatch = false, message = msg))
            } finally {
                // Always zero decrypted PIN buffer immediately.
                pin?.fill('\u0000')
                activeJob = null
            }
        }
    }

    fun inspectCurrentNodes(service: AccessibilityService): String {
        val pairs = collectLiveNodes(service)
        val systemUiNodes = pairs.filter { it.snapshot.packageName == PinNodeMatcher.SYSTEM_UI_PACKAGE }
        val matched = PinNodeMatcher.matchPinPad(pairs.map { it.snapshot })
        val sampleIds = systemUiNodes
            .mapNotNull { it.snapshot.viewId }
            .distinct()
            .take(6)
            .joinToString(", ")
            .ifEmpty { "none" }
        return buildString {
            append("Total clickable nodes: ${pairs.size}, SystemUI nodes: ${systemUiNodes.size}. ")
            append(matched.diagnosticSummary())
            append(". Sample IDs: $sampleIds")
        }
    }

    private suspend fun waitForPinPad(
        service: AccessibilityService,
        pin: CharArray,
        pressEnterAfterPin: Boolean,
        timeoutMs: Long,
    ): MatchedPinPad? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val pairs = collectLiveNodes(service)
            val matched = PinNodeMatcher.matchPinPad(pairs.map { it.snapshot })
            if (matched.hasRequiredKeys(pin, pressEnterAfterPin)) {
                return matched
            }
            withTimeoutOrNull(POLL_INTERVAL_MS) {
                windowEvents.receive()
            }
        }
        return null
    }

    /**
     * Re-queries fresh nodes right before entering digits so node references are never stale.
     * Safety rule: never retries entering the PIN a second time in one attempt.
     */
    private suspend fun enterViaFreshNodes(
        service: AccessibilityService,
        pin: CharArray,
        pressEnterAfterPin: Boolean,
        timing: UnlockTimingConfig,
        useBoundsTapOnly: Boolean,
        onStatus: (PinUnlockPhase, String) -> Unit,
    ): PinUnlockResult {
        val pairs = collectLiveNodes(service)
        val matched = PinNodeMatcher.matchPinPad(pairs.map { it.snapshot })
        if (!matched.hasRequiredKeys(pin, pressEnterAfterPin)) {
            return PinUnlockResult(
                attemptedEntry = false,
                succeededDispatch = false,
                message = "PIN keypad changed before entry (${matched.diagnosticSummary()}).",
            )
        }

        val nodeByHandle = pairs.associate { it.snapshot.handleIndex to it.node }
        val keysToPress = buildKeySequence(pin, pressEnterAfterPin)
        onStatus(PinUnlockPhase.ENTERING_PIN, "Entering PIN via SystemUI nodes…")

        var enteredCount = 0
        for ((index, pinKey) in keysToPress.withIndex()) {
            val snapshot = matched.keys[pinKey]
                ?: return PinUnlockResult(
                    attemptedEntry = enteredCount > 0,
                    succeededDispatch = false,
                    message = "Missing node for key ${pinKey.promptLabel}.",
                )
            val liveNode = nodeByHandle[snapshot.handleIndex]

            val clicked = if (!useBoundsTapOnly && liveNode != null) {
                liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) ||
                    dispatchTap(service, snapshot.centerX, snapshot.centerY, timing.tapDurationMs)
            } else {
                dispatchTap(service, snapshot.centerX, snapshot.centerY, timing.tapDurationMs)
            }

            if (!clicked) {
                return PinUnlockResult(
                    attemptedEntry = enteredCount > 0,
                    succeededDispatch = false,
                    message = "Failed to tap key ${pinKey.promptLabel} (${enteredCount}/${keysToPress.size} entered).",
                )
            }
            enteredCount += 1
            if (index < keysToPress.lastIndex) {
                delay(timing.interKeyDelayMs)
            }
        }

        val modeLabel = if (useBoundsTapOnly) "node bounds tap" else "node click"
        return PinUnlockResult(
            attemptedEntry = true,
            succeededDispatch = true,
            message = "Dispatched $enteredCount keys via $modeLabel.",
        )
    }

    /**
     * Safety rule: never retries entering the PIN a second time in one attempt.
     */
    private suspend fun enterViaCalibration(
        service: AccessibilityService,
        pin: CharArray,
        pressEnterAfterPin: Boolean,
        timing: UnlockTimingConfig,
        layout: PinPadLayout?,
        displayWidth: Int,
        displayHeight: Int,
        onStatus: (PinUnlockPhase, String) -> Unit,
    ): PinUnlockResult {
        if (layout == null) {
            return PinUnlockResult(
                attemptedEntry = false,
                succeededDispatch = false,
                message = "No PIN pad calibration saved for ${displayWidth}×${displayHeight}.",
            )
        }
        if (!layout.hasAllKeysForPin(pin, pressEnterAfterPin)) {
            return PinUnlockResult(
                attemptedEntry = false,
                succeededDispatch = false,
                message = "Saved calibration is missing required digits or Enter key.",
            )
        }

        val keysToPress = buildKeySequence(pin, pressEnterAfterPin)
        onStatus(PinUnlockPhase.ENTERING_PIN, "Entering PIN via calibrated coordinates…")

        var enteredCount = 0
        for ((index, pinKey) in keysToPress.withIndex()) {
            val point = layout.resolvePixelPoint(pinKey, displayWidth, displayHeight)
                ?: return PinUnlockResult(
                    attemptedEntry = enteredCount > 0,
                    succeededDispatch = false,
                    message = "Calibration missing point for ${pinKey.promptLabel}.",
                )
            val tapped = dispatchTap(service, point.first, point.second, timing.tapDurationMs)
            if (!tapped) {
                return PinUnlockResult(
                    attemptedEntry = enteredCount > 0,
                    succeededDispatch = false,
                    message = "Gesture tap cancelled at key ${pinKey.promptLabel} (${enteredCount}/${keysToPress.size} entered).",
                )
            }
            enteredCount += 1
            if (index < keysToPress.lastIndex) {
                delay(timing.interKeyDelayMs)
            }
        }

        return PinUnlockResult(
            attemptedEntry = true,
            succeededDispatch = true,
            message = "Dispatched $enteredCount keys via calibrated coordinates.",
        )
    }

    private fun buildKeySequence(pin: CharArray, pressEnterAfterPin: Boolean): List<PinKey> {
        val sequence = ArrayList<PinKey>(pin.size + 1)
        for (ch in pin) {
            val key = PinKey.fromDigit(ch) ?: continue
            sequence.add(key)
        }
        if (pressEnterAfterPin) {
            sequence.add(PinKey.ENTER)
        }
        return sequence
    }

    private suspend fun dispatchTap(
        service: AccessibilityService,
        x: Float,
        y: Float,
        durationMs: Long,
    ): Boolean {
        val safeX = x.coerceAtLeast(0f)
        val safeY = y.coerceAtLeast(0f)
        val path = Path().apply {
            moveTo(safeX, safeY)
            lineTo(safeX, safeY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(20L, 200L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        return withTimeoutOrNull(GESTURE_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val dispatched = service.dispatchGesture(
                    gesture,
                    object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(true)
                        }

                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (cont.isActive) cont.resume(false)
                        }
                    },
                    null,
                )
                if (!dispatched && cont.isActive) {
                    cont.resume(false)
                }
            }
        } ?: false
    }

    private fun collectLiveNodes(service: AccessibilityService): List<LiveNodePair> {
        val roots = ArrayList<AccessibilityNodeInfo>()
        try {
            val interactiveWindows = service.windows.orEmpty()
            // Prefer SystemUI windows first so PIN bouncer nodes are scanned first.
            val sorted = interactiveWindows.sortedByDescending { window ->
                window.root?.packageName?.toString() == PinNodeMatcher.SYSTEM_UI_PACKAGE
            }
            for (window in sorted) {
                window.root?.let(roots::add)
            }
        } catch (_: Exception) {
            // Fallback to active window below.
        }
        if (roots.isEmpty()) {
            service.rootInActiveWindow?.let(roots::add)
        }

        val pairs = ArrayList<LiveNodePair>()
        val rect = Rect()
        var nextHandle = 0

        fun walk(node: AccessibilityNodeInfo?, depth: Int) {
            if (node == null || depth > MAX_TREE_DEPTH || pairs.size >= MAX_COLLECTED_NODES) return
            if (node.isVisibleToUser && node.isClickable) {
                node.getBoundsInScreen(rect)
                if (rect.right > rect.left && rect.bottom > rect.top) {
                    val descendants = ArrayList<String>(4)
                    collectDescendantTexts(node, descendants, maxDepth = 3)
                    val snapshot = NodeSnapshot(
                        handleIndex = nextHandle++,
                        viewId = node.viewIdResourceName,
                        ownText = node.text?.toString(),
                        ownContentDescription = node.contentDescription?.toString(),
                        descendantTexts = descendants,
                        clickable = true,
                        left = rect.left,
                        top = rect.top,
                        right = rect.right,
                        bottom = rect.bottom,
                        packageName = node.packageName?.toString(),
                    )
                    pairs.add(LiveNodePair(snapshot, node))
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                walk(node.getChild(i), depth + 1)
            }
        }

        for (root in roots) {
            walk(root, 0)
        }
        return pairs
    }

    private fun collectDescendantTexts(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        maxDepth: Int,
    ) {
        if (maxDepth <= 0 || out.size >= 6) return
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            child.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
            child.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let(out::add)
            if (out.size < 6) {
                collectDescendantTexts(child, out, maxDepth - 1)
            }
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 120L
        private const val AUTO_NODE_WAIT_MS = 1_800L
        private const val NODE_SETTLE_DELAY_MS = 150L
        private const val GESTURE_TIMEOUT_MS = 1_000L
        private const val MAX_TREE_DEPTH = 14
        private const val MAX_COLLECTED_NODES = 200
    }
}
