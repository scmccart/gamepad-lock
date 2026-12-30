package com.gamepadlock.app.core

data class NodeSnapshot(
    val handleIndex: Int,
    val viewId: String?,
    val ownText: String?,
    val ownContentDescription: String?,
    val descendantTexts: List<String>,
    val clickable: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val packageName: String?,
) {
    val hasValidBounds: Boolean get() = right > left && bottom > top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class MatchedPinPad(
    val keys: Map<PinKey, NodeSnapshot>,
) {
    val digitCount: Int get() = keys.keys.count { it.digitChar != null }
    val hasEnter: Boolean get() = PinKey.ENTER in keys

    fun hasRequiredKeys(pin: CharArray, requireEnter: Boolean): Boolean {
        if (pin.isEmpty()) return false
        for (ch in pin) {
            val key = PinKey.fromDigit(ch) ?: return false
            if (key !in keys) return false
        }
        if (requireEnter && PinKey.ENTER !in keys) return false
        return true
    }

    fun diagnosticSummary(): String {
        val digits = keys.keys
            .filter { it.digitChar != null }
            .mapNotNull { it.digitChar }
            .sorted()
            .joinToString("")
        val enterStatus = if (hasEnter) "yes" else "no"
        return "Matched $digitCount/10 digits [${digits.ifEmpty { "none" }}], Enter: $enterStatus"
    }
}

object PinNodeMatcher {
    const val SYSTEM_UI_PACKAGE = "com.android.systemui"

    private val EXCLUDED_ENTER_TERMS = listOf(
        "delete",
        "backspace",
        "emergency",
        "cancel",
        "clear",
    )

    private val ENTER_WORDS = setOf(
        "enter",
        "ok",
        "confirm",
        "submit",
        "done",
    )

    private val DIGIT_ID_MAP: Map<String, PinKey> = buildMap {
        for (d in 0..9) {
            val key = PinKey.fromDigit('0' + d) ?: continue
            put(":id/key$d", key)
            put(":id/digit_$d", key)
        }
    }

    private val ENTER_ID_SUFFIXES = listOf(
        ":id/key_enter",
        ":id/key_ok",
        ":id/pin_ok_button",
        ":id/confirm_button",
    )

    fun matchPinPad(nodes: List<NodeSnapshot>): MatchedPinPad {
        val candidates = nodes.filter { node ->
            node.clickable &&
                node.hasValidBounds &&
                (node.packageName == null || node.packageName == SYSTEM_UI_PACKAGE)
        }

        val matched = LinkedHashMap<PinKey, NodeSnapshot>()

        // Priority 1: View ID match
        for (node in candidates) {
            val key = matchByViewId(node.viewId) ?: continue
            matched.putIfAbsent(key, node)
        }

        // Priority 2: Semantic match for any keys still missing
        for (node in candidates) {
            val key = matchBySemantics(node) ?: continue
            matched.putIfAbsent(key, node)
        }

        return MatchedPinPad(matched)
    }

    private fun matchByViewId(viewId: String?): PinKey? {
        if (viewId.isNullOrBlank()) return null
        val lower = viewId.lowercase()
        for ((suffix, key) in DIGIT_ID_MAP) {
            if (lower.endsWith(suffix)) return key
        }
        if (ENTER_ID_SUFFIXES.any { lower.endsWith(it) }) {
            return PinKey.ENTER
        }
        return null
    }

    private fun matchBySemantics(node: NodeSnapshot): PinKey? {
        val labels = buildList {
            node.ownContentDescription?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            node.ownText?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            for (text in node.descendantTexts) {
                text.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
        if (labels.isEmpty()) return null

        // Check digit matches first using strict single-digit rules so "12" never matches "1".
        for (label in labels) {
            matchSingleDigitLabel(label)?.let { return it }
        }

        // Check Enter/OK matches against own description/text first, then descendants.
        val combinedLower = labels.joinToString(" ").lowercase()
        if (EXCLUDED_ENTER_TERMS.any { combinedLower.contains(it) }) {
            return null
        }
        for (label in labels) {
            val words = label.lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.isNotEmpty() }
            if (words.any { it in ENTER_WORDS }) {
                return PinKey.ENTER
            }
        }
        return null
    }

    private fun matchSingleDigitLabel(label: String): PinKey? {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.length == 1 && trimmed[0] in '0'..'9') {
            return PinKey.fromDigit(trimmed[0])
        }
        val first = trimmed[0]
        if (first in '0'..'9' && trimmed.length >= 2) {
            val second = trimmed[1]
            // Accept "2 ABC", "2, ABC", "2\nABC", etc., while rejecting "12", "100", "2nd".
            if (second == ' ' || second == ',' || second == '\n' || second == '\t' || second == ':') {
                return PinKey.fromDigit(first)
            }
        }
        return null
    }
}
