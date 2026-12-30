package com.gamepadlock.app.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class ComboDigest(
    val hashHex: String,
    val saltHex: String,
    val length: Int,
)

object ComboHasher {
    const val MIN_COMBO_LENGTH = 4
    const val MAX_COMBO_LENGTH = 12

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val ITERATIONS = 10_000
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256

    private val secureRandom = SecureRandom()

    fun hash(buttons: List<GamepadButton>): ComboDigest {
        require(buttons.size in MIN_COMBO_LENGTH..MAX_COMBO_LENGTH) {
            "Combo length must be between $MIN_COMBO_LENGTH and $MAX_COMBO_LENGTH"
        }
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = deriveKey(buttons, salt)
        return ComboDigest(
            hashHex = derived.toHex(),
            saltHex = salt.toHex(),
            length = buttons.size,
        )
    }

    fun verify(buttons: List<GamepadButton>, digest: ComboDigest): Boolean {
        if (buttons.size != digest.length) return false
        if (buttons.size !in MIN_COMBO_LENGTH..MAX_COMBO_LENGTH) return false
        val salt = hexToBytes(digest.saltHex) ?: return false
        val expectedHash = hexToBytes(digest.hashHex) ?: return false
        val actualHash = deriveKey(buttons, salt)
        return MessageDigest.isEqual(actualHash, expectedHash)
    }

    private fun deriveKey(buttons: List<GamepadButton>, salt: ByteArray): ByteArray {
        val canonical = buttons.joinToString(separator = "|") { it.wireCode }
        val chars = canonical.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    private fun ByteArray.toHex(): String = buildString(size * 2) {
        for (byte in this@toHex) {
            val v = byte.toInt() and 0xFF
            append(HEX_CHARS[v ushr 4])
            append(HEX_CHARS[v and 0x0F])
        }
    }

    private fun hexToBytes(hex: String): ByteArray? {
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            val hi = hex[i * 2].digitToIntOrNull(16) ?: return null
            val lo = hex[i * 2 + 1].digitToIntOrNull(16) ?: return null
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
