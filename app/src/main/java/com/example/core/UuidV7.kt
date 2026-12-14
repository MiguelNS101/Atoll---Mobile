package com.example.core

import java.security.SecureRandom

object UuidV7 {
    private val secureRandom = SecureRandom()
    private val uuidV7Regex = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-7[0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$",
    )
    private val hexChars = "0123456789abcdef".toCharArray()

    private var lastTimestampMs: Long = -1L
    private var lastSequence: Int = 0

    @Synchronized
    fun generate(timestampMs: Long = System.currentTimeMillis()): String {
        var effectiveTs = timestampMs.coerceAtLeast(0L)
        if (effectiveTs > lastTimestampMs) {
            lastTimestampMs = effectiveTs
            // Reserve headroom inside 12-bit rand_a counter for bursts within the same ms.
            lastSequence = secureRandom.nextInt(1024)
        } else {
            effectiveTs = lastTimestampMs
            lastSequence += 1
            if (lastSequence > 0x0FFF) {
                lastTimestampMs += 1L
                effectiveTs = lastTimestampMs
                lastSequence = 0
            }
        }

        val bytes = ByteArray(16)
        // 48-bit big-endian Unix timestamp in milliseconds
        bytes[0] = ((effectiveTs ushr 40) and 0xFFL).toByte()
        bytes[1] = ((effectiveTs ushr 32) and 0xFFL).toByte()
        bytes[2] = ((effectiveTs ushr 24) and 0xFFL).toByte()
        bytes[3] = ((effectiveTs ushr 16) and 0xFFL).toByte()
        bytes[4] = ((effectiveTs ushr 8) and 0xFFL).toByte()
        bytes[5] = (effectiveTs and 0xFFL).toByte()

        // Version 7 (0111) + 12-bit monotonic counter (rand_a)
        bytes[6] = (0x70 or ((lastSequence ushr 8) and 0x0F)).toByte()
        bytes[7] = (lastSequence and 0xFF).toByte()

        // 62-bit random tail + RFC 9562 variant (10xx)
        val tail = ByteArray(8)
        secureRandom.nextBytes(tail)
        tail[0] = ((tail[0].toInt() and 0x3F) or 0x80).toByte()
        System.arraycopy(tail, 0, bytes, 8, 8)

        return formatUuid(bytes)
    }

    fun isValid(value: String): Boolean = uuidV7Regex.matches(value)

    private fun formatUuid(bytes: ByteArray): String {
        val out = CharArray(36)
        var pos = 0
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) {
                out[pos++] = '-'
            }
            val v = bytes[i].toInt() and 0xFF
            out[pos++] = hexChars[v ushr 4]
            out[pos++] = hexChars[v and 0x0F]
        }
        return String(out)
    }
}

fun generateUuidV7(timestampMs: Long = System.currentTimeMillis()): String =
    UuidV7.generate(timestampMs)

fun isValidUuidV7(value: String): Boolean =
    UuidV7.isValid(value)
