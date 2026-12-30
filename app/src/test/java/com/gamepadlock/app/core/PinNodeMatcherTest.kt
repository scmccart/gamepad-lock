package com.gamepadlock.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinNodeMatcherTest {
    private fun node(
        index: Int,
        viewId: String? = null,
        text: String? = null,
        desc: String? = null,
        children: List<String> = emptyList(),
        pkg: String? = PinNodeMatcher.SYSTEM_UI_PACKAGE,
        clickable: Boolean = true,
        validBounds: Boolean = true,
    ) = NodeSnapshot(
        handleIndex = index,
        viewId = viewId,
        ownText = text,
        ownContentDescription = desc,
        descendantTexts = children,
        clickable = clickable,
        left = 100,
        top = 200,
        right = if (validBounds) 220 else 100,
        bottom = if (validBounds) 320 else 200,
        packageName = pkg,
    )

    @Test
    fun matchPinPad_matchesStandardAospSystemUiIds() {
        val nodes = (0..9).map { d ->
            node(index = d, viewId = "com.android.systemui:id/key$d")
        } + node(index = 10, viewId = "com.android.systemui:id/key_enter")

        val matched = PinNodeMatcher.matchPinPad(nodes)
        assertEquals(10, matched.digitCount)
        assertTrue(matched.hasEnter)
        assertTrue(matched.hasRequiredKeys("135790".toCharArray(), requireEnter = true))
        assertEquals(10, matched.keys[PinKey.ENTER]?.handleIndex)
    }

    @Test
    fun matchPinPad_matchesChildTextNumPadKey() {
        val nodes = listOf(
            node(index = 1, children = listOf("2", "ABC")),
            node(index = 2, children = listOf("7 PQRS")),
            node(index = 3, children = listOf("9, WXYZ")),
        )

        val matched = PinNodeMatcher.matchPinPad(nodes)
        assertEquals(1, matched.keys[PinKey.D2]?.handleIndex)
        assertEquals(2, matched.keys[PinKey.D7]?.handleIndex)
        assertEquals(3, matched.keys[PinKey.D9]?.handleIndex)
    }

    @Test
    fun matchPinPad_matchesContentDescriptionOnlyAndRejectsMultiDigitText() {
        val nodes = listOf(
            node(index = 1, desc = "4"),
            node(index = 2, text = "12"), // must NOT match digit 1
            node(index = 3, text = "100"), // must NOT match digit 1
        )

        val matched = PinNodeMatcher.matchPinPad(nodes)
        assertEquals(1, matched.keys[PinKey.D4]?.handleIndex)
        assertNull(matched.keys[PinKey.D1])
        assertEquals(1, matched.digitCount)
    }

    @Test
    fun matchPinPad_enterVariantsAndExclusions() {
        val okMatch = PinNodeMatcher.matchPinPad(
            listOf(
                node(index = 1, desc = "Delete"),
                node(index = 2, desc = "Backspace"),
                node(index = 3, text = "Emergency"),
                node(index = 4, text = "Cancel"),
                node(index = 5, desc = "OK"),
            ),
        )
        assertEquals(5, okMatch.keys[PinKey.ENTER]?.handleIndex)

        val confirmMatch = PinNodeMatcher.matchPinPad(
            listOf(node(index = 6, text = "Confirm")),
        )
        assertEquals(6, confirmMatch.keys[PinKey.ENTER]?.handleIndex)

        val enterMatch = PinNodeMatcher.matchPinPad(
            listOf(node(index = 7, desc = "Enter")),
        )
        assertEquals(7, enterMatch.keys[PinKey.ENTER]?.handleIndex)

        val excludedOnly = PinNodeMatcher.matchPinPad(
            listOf(
                node(index = 8, text = "Delete"),
                node(index = 9, text = "Emergency call"),
            ),
        )
        assertFalse(excludedOnly.hasEnter)
    }

    @Test
    fun matchPinPad_ignoresNonSystemUiAndHiddenNodes() {
        val matched = PinNodeMatcher.matchPinPad(
            listOf(
                node(index = 1, viewId = "com.example.app:id/key1", pkg = "com.example.app"),
                node(index = 2, viewId = "com.android.systemui:id/key2", validBounds = false),
                node(index = 3, viewId = "com.android.systemui:id/key3", clickable = false),
            ),
        )
        assertEquals(0, matched.digitCount)
        assertFalse(matched.hasEnter)
    }
}
