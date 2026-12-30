package com.gamepadlock.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinPadCalibrationTest {
    @Test
    fun serializeAndDeserialize_roundTripsFaithfully() {
        val original = PinPadLayout(
            displayWidth = 1920,
            displayHeight = 1080,
            keys = mapOf(
                PinKey.D1 to NormalizedPoint(0.25f, 0.50f),
                PinKey.D2 to NormalizedPoint(0.50f, 0.50f),
                PinKey.D0 to NormalizedPoint(0.50f, 0.85f),
                PinKey.ENTER to NormalizedPoint(0.75f, 0.85f),
            ),
        )

        val serialized = original.serialize()
        val restored = PinPadLayout.deserialize(serialized)

        assertNotNull(restored)
        assertEquals(original.displayWidth, restored!!.displayWidth)
        assertEquals(original.displayHeight, restored.displayHeight)
        assertEquals(original.keys.size, restored.keys.size)
        assertEquals(0.25f, restored.keys[PinKey.D1]!!.x, 0.0001f)
        assertEquals(0.85f, restored.keys[PinKey.ENTER]!!.y, 0.0001f)
    }

    @Test
    fun resolvePixelPoint_scalesAcrossThorAndPocketBlockResolutions() {
        val layout = PinPadLayout(
            displayWidth = 1920,
            displayHeight = 1080,
            keys = mapOf(
                PinKey.D5 to NormalizedPoint(0.5f, 0.5f),
                PinKey.D1 to NormalizedPoint.fromPixel(240f, 180f, 960, 720),
            ),
        )

        val thorTop = layout.resolvePixelPoint(PinKey.D5, 1920, 1080)!!
        assertEquals(960f, thorTop.first, 0.01f)
        assertEquals(540f, thorTop.second, 0.01f)

        val thorBottom = layout.resolvePixelPoint(PinKey.D5, 1240, 1080)!!
        assertEquals(620f, thorBottom.first, 0.01f)
        assertEquals(540f, thorBottom.second, 0.01f)

        val pocketBlock = layout.resolvePixelPoint(PinKey.D1, 960, 720)!!
        assertEquals(240f, pocketBlock.first, 0.01f)
        assertEquals(180f, pocketBlock.second, 0.01f)

        assertNull(layout.resolvePixelPoint(PinKey.D9, 960, 720))
    }

    @Test
    fun hasAllKeysForPin_respectsRequireEnterFlag() {
        val layoutWithoutEnter = PinPadLayout(
            displayWidth = 960,
            displayHeight = 720,
            keys = mapOf(
                PinKey.D1 to NormalizedPoint(0.2f, 0.4f),
                PinKey.D2 to NormalizedPoint(0.5f, 0.4f),
                PinKey.D3 to NormalizedPoint(0.8f, 0.4f),
                PinKey.D4 to NormalizedPoint(0.2f, 0.6f),
            ),
        )

        assertTrue(layoutWithoutEnter.hasAllKeysForPin("1234".toCharArray(), requireEnter = false))
        assertFalse(layoutWithoutEnter.hasAllKeysForPin("1234".toCharArray(), requireEnter = true))
        assertFalse(layoutWithoutEnter.hasAllKeysForPin("1235".toCharArray(), requireEnter = false))
    }

    @Test
    fun normalizedPoint_clampsOutOfBoundsPixels() {
        val point = NormalizedPoint.fromPixel(-50f, 1500f, 1000, 1000)
        assertEquals(0f, point.clampedX, 0.0001f)
        assertEquals(1f, point.clampedY, 0.0001f)
    }
}
