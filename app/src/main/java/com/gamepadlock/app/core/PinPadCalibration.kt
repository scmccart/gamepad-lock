package com.gamepadlock.app.core

enum class PinKey(val digitChar: Char?, val promptLabel: String) {
    D1('1', "1"),
    D2('2', "2"),
    D3('3', "3"),
    D4('4', "4"),
    D5('5', "5"),
    D6('6', "6"),
    D7('7', "7"),
    D8('8', "8"),
    D9('9', "9"),
    D0('0', "0"),
    ENTER(null, "Enter / OK"),
    ;

    companion object {
        val calibrationOrder: List<PinKey> = listOf(
            D1, D2, D3,
            D4, D5, D6,
            D7, D8, D9,
            D0, ENTER,
        )

        private val byDigit: Map<Char, PinKey> = entries
            .filter { it.digitChar != null }
            .associateBy { it.digitChar!! }

        fun fromDigit(ch: Char): PinKey? = byDigit[ch]
    }
}

data class NormalizedPoint(
    val x: Float,
    val y: Float,
) {
    init {
        require(x.isFinite() && y.isFinite()) { "NormalizedPoint coordinates must be finite" }
    }

    val clampedX: Float get() = x.coerceIn(0f, 1f)
    val clampedY: Float get() = y.coerceIn(0f, 1f)

    companion object {
        fun fromPixel(px: Float, py: Float, width: Int, height: Int): NormalizedPoint {
            require(width > 0 && height > 0) { "Display dimensions must be positive" }
            return NormalizedPoint(
                x = (px / width.toFloat()).coerceIn(0f, 1f),
                y = (py / height.toFloat()).coerceIn(0f, 1f),
            )
        }
    }
}

data class PinPadLayout(
    val displayWidth: Int,
    val displayHeight: Int,
    val keys: Map<PinKey, NormalizedPoint>,
) {
    fun resolvePixelPoint(key: PinKey, currentWidth: Int, currentHeight: Int): Pair<Float, Float>? {
        if (currentWidth <= 0 || currentHeight <= 0) return null
        val point = keys[key] ?: return null
        return Pair(
            point.clampedX * currentWidth.toFloat(),
            point.clampedY * currentHeight.toFloat(),
        )
    }

    fun hasAllKeysForPin(pin: CharArray, requireEnter: Boolean): Boolean {
        if (pin.isEmpty()) return false
        for (ch in pin) {
            val key = PinKey.fromDigit(ch) ?: return false
            if (key !in keys) return false
        }
        if (requireEnter && PinKey.ENTER !in keys) return false
        return true
    }

    fun serialize(): String {
        val header = "$displayWidth,$displayHeight"
        val entries = keys.entries
            .sortedBy { it.key.ordinal }
            .joinToString(separator = ";") { (key, pt) ->
                "${key.name}=${pt.clampedX},${pt.clampedY}"
            }
        return if (entries.isEmpty()) header else "$header;$entries"
    }

    companion object {
        fun deserialize(raw: String): PinPadLayout? {
            if (raw.isBlank()) return null
            val parts = raw.split(';')
            val header = parts.firstOrNull()?.split(',') ?: return null
            if (header.size != 2) return null
            val width = header[0].toIntOrNull() ?: return null
            val height = header[1].toIntOrNull() ?: return null
            if (width <= 0 || height <= 0) return null

            val keys = LinkedHashMap<PinKey, NormalizedPoint>()
            for (i in 1 until parts.size) {
                val entry = parts[i]
                if (entry.isBlank()) continue
                val kv = entry.split('=')
                if (kv.size != 2) return null
                val key = runCatching { PinKey.valueOf(kv[0]) }.getOrNull() ?: return null
                val coords = kv[1].split(',')
                if (coords.size != 2) return null
                val x = coords[0].toFloatOrNull() ?: return null
                val y = coords[1].toFloatOrNull() ?: return null
                if (!x.isFinite() || !y.isFinite()) return null
                keys[key] = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            return PinPadLayout(width, height, keys)
        }
    }
}
