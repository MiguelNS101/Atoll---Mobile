package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun `compares multi-digit patch and minor segments numerically`() {
        assertTrue(isRemoteVersionNewer(currentVersion = "1.2.2", remoteTag = "1.2.10"))
        assertFalse(isRemoteVersionNewer(currentVersion = "1.2.10", remoteTag = "1.2.2"))
        assertTrue(isRemoteVersionNewer(currentVersion = "1.9.9", remoteTag = "v2.0.0"))
        assertFalse(isRemoteVersionNewer(currentVersion = "v2.0.0", remoteTag = "1.9.9"))
    }

    @Test
    fun `treats leading v prefix as equal to bare version`() {
        assertEquals(SemVer(1, 0, 0), parseSemVer("v1.0.0"))
        assertEquals(parseSemVer("v1.0.0"), parseSemVer("1.0.0"))
        assertFalse(isRemoteVersionNewer(currentVersion = "1.0.0", remoteTag = "v1.0.0"))
        assertFalse(isRemoteVersionNewer(currentVersion = "v1.0.0", remoteTag = "1.0.0"))
    }

    @Test
    fun `parses versions with pre-release or build suffixes and rejects invalid strings`() {
        assertEquals(SemVer(1, 2, 10), parseSemVer("1.2.10-debug"))
        assertEquals(SemVer(3, 4, 5), parseSemVer("v3.4.5-rc.1+20261220"))
        assertEquals(SemVer(0, 2, 0), parseSemVer("v0.2"))

        assertTrue(isRemoteVersionNewer(currentVersion = "0.1.0-debug", remoteTag = "v0.1.1-release"))
        assertFalse(isRemoteVersionNewer(currentVersion = "1.2.10-debug", remoteTag = "v1.2.10"))

        assertNull(parseSemVer(""))
        assertNull(parseSemVer("latest"))
        assertNull(parseSemVer("v1"))
        assertFalse(isRemoteVersionNewer(currentVersion = "1.0.0", remoteTag = "invalid-tag"))
    }
}
