package com.example.lan

import com.example.ui.theme.ThemeRegistry
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileTransferStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `save list resolve and delete files cleanly inside sandbox`() {
        val storageDir = File(tempFolder.root, "atoll_transfers")
        val storage = FileTransferStorage(storageDir)

        val payload1 = "Conteúdo do relatório final".toByteArray(StandardCharsets.UTF_8)
        val meta1 = storage.saveFile("relatorio%20final.txt", ByteArrayInputStream(payload1))
        assertEquals("relatorio final.txt", meta1.name)
        assertEquals(payload1.size.toLong(), meta1.size)

        val payload2 = byteArrayOf(0x01, 0x02, 0x7F, -1, 0x42)
        val meta2 = storage.saveFile("backup+2026.bin", ByteArrayInputStream(payload2))
        assertEquals("backup+2026.bin", meta2.name)
        assertEquals(payload2.size.toLong(), meta2.size)

        // Ensure deterministic ordering by modified DESC
        File(storageDir, "relatorio final.txt").setLastModified(1_000_000L)
        File(storageDir, "backup+2026.bin").setLastModified(2_000_000L)

        val listed = storage.listFiles()
        assertEquals(2, listed.size)
        assertEquals("backup+2026.bin", listed[0].name)
        assertEquals("relatorio final.txt", listed[1].name)

        val resolved1 = storage.resolveReadableFile("relatorio final.txt")
        assertNotNull(resolved1)
        assertArrayEquals(payload1, resolved1!!.readBytes())

        val resolved2 = storage.resolveReadableFile("backup+2026.bin")
        assertNotNull(resolved2)
        assertArrayEquals(payload2, resolved2!!.readBytes())

        assertTrue(storage.deleteFile("relatorio final.txt"))
        assertFalse(storage.deleteFile("relatorio final.txt"))
        assertNull(storage.resolveReadableFile("relatorio final.txt"))
        assertEquals(1, storage.listFiles().size)
    }

    @Test
    fun `path traversal and invalid filenames are strictly rejected`() {
        val storageDir = File(tempFolder.root, "atoll_transfers")
        val storage = FileTransferStorage(storageDir)

        // Create an outside file that an attacker might try to read/delete
        val outsideSecret = File(tempFolder.root, "secret.txt").apply {
            writeText("TOP_SECRET")
        }
        assertTrue(outsideSecret.exists())

        val maliciousNames = listOf(
            "../../etc/passwd",
            "../secret.txt",
            "%2e%2e%2fsecret.txt",
            "..\\secret.txt",
            "subdir/file.txt",
            "subdir\\file.txt",
            ".",
            "..",
            "",
            "   ",
            "bad\u0000name.txt",
            "line\nbreak.txt",
            ".atoll_tmp_reserved.txt",
            "a".repeat(181) + ".txt",
        )

        for (bad in maliciousNames) {
            assertThrows(
                "Expected sanitizeFileName to reject '$bad'",
                IllegalArgumentException::class.java,
            ) {
                storage.sanitizeFileName(bad)
            }
            assertNull(
                "Expected resolveReadableFile to return null for '$bad'",
                storage.resolveReadableFile(bad),
            )
            assertFalse(
                "Expected deleteFile to return false for '$bad'",
                storage.deleteFile(bad),
            )
        }

        // Confirm outside file was completely untouched
        assertTrue(outsideSecret.exists())
        assertEquals("TOP_SECRET", outsideSecret.readText())
    }

    @Test
    fun `ThemeCssGenerator emits all 32 canonical css variables for all three themes`() {
        val themes = ThemeRegistry.loadThemesFromClassLoader(this::class.java.classLoader!!)
        assertEquals(3, themes.size)

        val requiredVars = listOf(
            "--atoll-bg:",
            "--atoll-surface:",
            "--atoll-surface-elevated:",
            "--atoll-primary:",
            "--atoll-on-primary:",
            "--atoll-secondary:",
            "--atoll-tertiary:",
            "--atoll-error:",
            "--atoll-text-primary:",
            "--atoll-text-muted:",
            "--atoll-border:",
            "--atoll-border-focus:",
            "--atoll-island-blue:",
            "--atoll-island-purple:",
            "--atoll-island-green:",
            "--atoll-island-orange:",
            "--atoll-island-red:",
            "--atoll-island-cyan:",
            "--atoll-island-pink:",
            "--atoll-island-yellow:",
            "--atoll-font-ui:",
            "--atoll-font-size:",
            "--atoll-heading-weight:",
            "--atoll-radius-card:",
            "--atoll-radius-btn:",
            "--atoll-radius-chip:",
            "--atoll-radius-input:",
            "--atoll-border-width:",
            "--atoll-elevation:",
            "--atoll-card-padding:",
            "--atoll-list-gap:",
            "--atoll-item-min-height:",
        )
        assertEquals(32, requiredVars.size)

        for (theme in themes) {
            val css = ThemeCssGenerator.generateCss(theme)
            assertTrue("CSS for ${theme.id} must declare :root", css.contains(":root {"))
            for (cssVar in requiredVars) {
                assertTrue(
                    "Theme ${theme.id} CSS missing $cssVar",
                    css.contains(cssVar),
                )
            }
            assertTrue(css.contains("--atoll-bg: ${theme.colors.background};"))
            assertTrue(css.contains("--atoll-primary: ${theme.colors.primary};"))
        }
    }

    @Test
    fun `NetworkIpResolver classifies Wi-Fi LAN and Tailscale CGNAT addresses accurately`() {
        assertEquals(
            NetworkAddressKind.WIFI_LAN,
            NetworkIpResolver.classify("wlan0", "192.168.1.42"),
        )
        assertEquals(
            NetworkAddressKind.WIFI_LAN,
            NetworkIpResolver.classify("wlan0", "10.0.0.15"),
        )
        assertEquals(
            NetworkAddressKind.TAILSCALE_VPN,
            NetworkIpResolver.classify("tun0", "100.100.12.34"),
        )
        assertEquals(
            NetworkAddressKind.TAILSCALE_VPN,
            NetworkIpResolver.classify("tailscale0", "100.64.0.1"),
        )
        assertEquals(
            NetworkAddressKind.OTHER,
            NetworkIpResolver.classify("rmnet0", "203.0.113.10"),
        )
    }
}
