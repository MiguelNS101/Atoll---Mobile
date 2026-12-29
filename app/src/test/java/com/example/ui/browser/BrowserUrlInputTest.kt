package com.example.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlInputTest {

    @Test
    fun `prepends https scheme to bare domain inputs`() {
        assertEquals("https://github.com", resolveBrowserInputToUrl("github.com"))
        assertEquals("https://docs.rs/tokio/latest", resolveBrowserInputToUrl("  docs.rs/tokio/latest  "))
        assertEquals("https://developer.android.com/compose", resolveBrowserInputToUrl("developer.android.com/compose"))
    }

    @Test
    fun `preserves explicit http and https urls unchanged`() {
        assertEquals("https://docs.rs", resolveBrowserInputToUrl("https://docs.rs"))
        assertEquals("http://example.org/path?q=1", resolveBrowserInputToUrl("  http://example.org/path?q=1  "))
    }

    @Test
    fun `uses http scheme for localhost and ipv4 addresses`() {
        assertEquals("http://localhost:8080", resolveBrowserInputToUrl("localhost:8080"))
        assertEquals("http://192.168.1.10:8080/hub", resolveBrowserInputToUrl("192.168.1.10:8080/hub"))
    }

    @Test
    fun `converts search terms into a search engine query url`() {
        val resolved = resolveBrowserInputToUrl("receita bolo")
        assertTrue(resolved.startsWith("https://duckduckgo.com/?q="))
        assertEquals("https://duckduckgo.com/?q=receita+bolo", resolved)

        val singleWord = resolveBrowserInputToUrl("kotlin")
        assertEquals("https://duckduckgo.com/?q=kotlin", singleWord)
    }

    @Test
    fun `returns empty string for blank input and extracts compact host cleanly`() {
        assertEquals("", resolveBrowserInputToUrl("   "))
        assertEquals(
            "github.com",
            extractCompactHost("https://www.github.com/MiguelNS101/Atoll---Mobile"),
        )
        assertEquals(
            "docs.rs",
            extractCompactHost("https://docs.rs/serde?q=1#top"),
        )
    }
}
