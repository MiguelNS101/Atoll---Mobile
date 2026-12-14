package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UuidV7Test {

    @Test
    fun `generated UUIDv7 matches RFC 9562 format and rejects non-v7 UUIDs`() {
        val id = generateUuidV7(1_735_689_600_000L)
        assertTrue("Expected valid UUIDv7: $id", isValidUuidV7(id))
        assertEquals('7', id[14])
        assertTrue("Expected RFC 9562 variant nibble (8,9,a,b)", id[19] in setOf('8', '9', 'a', 'b'))

        // UUIDv4 should be rejected
        assertFalse(isValidUuidV7("550e8400-e29b-41d4-a716-446655440000"))
        assertFalse(isValidUuidV7("not-a-uuid"))
        assertFalse(isValidUuidV7(""))
    }

    @Test
    fun `1000 synchronous calls are strictly monotonically increasing and unique`() {
        val count = 1_000
        val fixedTimestamp = 1_735_689_600_123L
        val generated = List(count) { generateUuidV7(fixedTimestamp) }

        assertEquals(count, generated.toSet().size)
        for (i in generated.indices) {
            assertTrue("Invalid UUIDv7 at index $i: ${generated[i]}", isValidUuidV7(generated[i]))
            if (i > 0) {
                assertTrue(
                    "Expected strictly increasing order at $i: ${generated[i - 1]} < ${generated[i]}",
                    generated[i - 1] < generated[i],
                )
            }
        }
    }

    @Test
    fun `1000 synchronous wall-clock calls are strictly monotonically increasing`() {
        val count = 1_000
        val generated = List(count) { generateUuidV7() }

        assertEquals(count, generated.toSet().size)
        for (i in 1 until count) {
            assertTrue(
                "Expected strictly increasing wall-clock UUIDv7 at $i: ${generated[i - 1]} < ${generated[i]}",
                generated[i - 1] < generated[i],
            )
        }
    }
}
