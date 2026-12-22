package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareIntentParserTest {

    private fun loadRules(): SmartRulesConfig {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("spec/smart-rules.json")) {
            "Missing spec/smart-rules.json on test classpath"
        }
        val text = stream.bufferedReader().use { it.readText() }
        return AtollJson.decodeFromString(SmartRulesConfig.serializer(), text)
    }

    @Test
    fun `extracts embedded url strips tracking params and trailing punctuation and uses residual text as title`() {
        val rules = loadRules()
        val parsed = parseSharedLink(
            sharedText = "Confere esse guia: https://docs.meusite.com.br/kotlin/?utm_source=x&fbclid=1!",
            sharedSubject = null,
            trackingParams = rules.trackingParams,
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("https://docs.meusite.com.br/kotlin/?utm_source=x&fbclid=1", parsed.rawUrl)
        assertEquals("https://docs.meusite.com.br/kotlin", parsed.normalized.canonicalUrl)
        assertEquals("meusite.com.br", parsed.normalized.domain)
        assertEquals("docs", parsed.normalized.subdomain)
        assertEquals("Confere esse guia", parsed.title)
        assertFalse(parsed.titleWasInferred)
    }

    @Test
    fun `prioritizes explicit sharedSubject over residual text when both are present`() {
        val rules = loadRules()
        val parsed = parseSharedLink(
            sharedText = "Texto residual qualquer https://developer.android.com/compose?utm_medium=social",
            sharedSubject = "  Guia Oficial Jetpack Compose  ",
            trackingParams = rules.trackingParams,
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("https://developer.android.com/compose", parsed.normalized.canonicalUrl)
        assertEquals("Guia Oficial Jetpack Compose", parsed.title)
        assertFalse(parsed.titleWasInferred)

        // When subject is identical to the URL itself, fall back to residual text
        val urlAsSubject = parseSharedLink(
            sharedText = "Artigo excelente — https://developer.android.com/compose",
            sharedSubject = "https://developer.android.com/compose",
            trackingParams = rules.trackingParams,
        )
        assertNotNull(urlAsSubject)
        assertEquals("Artigo excelente", urlAsSubject!!.title)
        assertFalse(urlAsSubject.titleWasInferred)
    }

    @Test
    fun `falls back to inferTitleFromUrl when only a url is shared`() {
        val rules = loadRules()
        val parsed = parseSharedLink(
            sharedText = "https://kotlinlang.org/docs/coroutines_overview/",
            sharedSubject = "   ",
            trackingParams = rules.trackingParams,
        )

        assertNotNull(parsed)
        parsed!!
        assertEquals("https://kotlinlang.org/docs/coroutines_overview", parsed.normalized.canonicalUrl)
        assertEquals("Coroutines overview — kotlinlang.org", parsed.title)
        assertTrue(parsed.titleWasInferred)
    }

    @Test
    fun `returns null when shared text contains no valid web link`() {
        val rules = loadRules()
        assertNull(parseSharedLink(null, "Qualquer assunto", rules.trackingParams))
        assertNull(parseSharedLink("   ", "Assunto", rules.trackingParams))
        assertNull(parseSharedLink("Apenas uma nota sem link nenhum!", "Nota", rules.trackingParams))
        assertNull(parseSharedLink("javascript:alert(1)", "Script", rules.trackingParams))
    }

    @Test
    fun `extracts four urls from chrome multiline block with alternating titles and strips utm_source`() {
        val rules = loadRules()
        val chromeBlock = """
            Guia Jetpack Compose
            https://developer.android.com/compose?utm_source=chrome_share&utm_medium=android
            Kotlin Coroutines — https://kotlinlang.org/docs/coroutines-overview.html?utm_source=newsletter!

            Documentação Ktor Client
            https://ktor.io/docs/client-create-new-application.html?utm_source=tabs_group
            https://github.com/JetBrains/kotlin?utm_source=android_tabs.
        """.trimIndent()

        val batch = parseSharedLinks(
            sharedTexts = listOf(chromeBlock),
            sharedSubject = null,
            trackingParams = rules.trackingParams,
        )

        assertNull(batch.suggestedGroupName)
        assertEquals(4, batch.links.size)

        assertEquals("https://developer.android.com/compose", batch.links[0].normalized.canonicalUrl)
        assertEquals("Guia Jetpack Compose", batch.links[0].title)
        assertFalse(batch.links[0].titleWasInferred)

        assertEquals("https://kotlinlang.org/docs/coroutines-overview.html", batch.links[1].normalized.canonicalUrl)
        assertEquals("Kotlin Coroutines", batch.links[1].title)
        assertFalse(batch.links[1].titleWasInferred)

        assertEquals("https://ktor.io/docs/client-create-new-application.html", batch.links[2].normalized.canonicalUrl)
        assertEquals("Documentação Ktor Client", batch.links[2].title)
        assertFalse(batch.links[2].titleWasInferred)

        assertEquals("https://github.com/JetBrains/kotlin", batch.links[3].normalized.canonicalUrl)
        assertTrue(batch.links[3].titleWasInferred)
    }

    @Test
    fun `deduplicates canonical urls across ACTION_SEND_MULTIPLE entries while preserving order`() {
        val rules = loadRules()
        val batch = parseSharedLinks(
            sharedTexts = listOf(
                "https://docs.python.org/3/library/asyncio.html?utm_source=share1",
                "Rust Book\nhttps://doc.rust-lang.org/book/",
                "Asyncio Docs — https://docs.python.org/3/library/asyncio.html?utm_campaign=dup",
            ),
            sharedSubject = null,
            trackingParams = rules.trackingParams,
        )

        assertEquals(2, batch.links.size)
        assertEquals("https://docs.python.org/3/library/asyncio.html", batch.links[0].normalized.canonicalUrl)
        // Duplicate entry with explicit title enriches previously inferred title without reordering
        assertEquals("Asyncio Docs", batch.links[0].title)
        assertFalse(batch.links[0].titleWasInferred)

        assertEquals("https://doc.rust-lang.org/book", batch.links[1].normalized.canonicalUrl)
        assertEquals("Rust Book", batch.links[1].title)
        assertFalse(batch.links[1].titleWasInferred)
    }

    @Test
    fun `sets suggestedGroupName from sharedSubject when multiple urls are shared`() {
        val rules = loadRules()
        val batch = parseSharedLinks(
            sharedTexts = listOf(
                "https://www.tomshardware.com/reviews/best-cpus",
                "https://www.techpowerup.com/gpu-specs/",
                "https://pcpartpicker.com/list/",
            ),
            sharedSubject = "Pesquisa PC",
            trackingParams = rules.trackingParams,
        )

        assertEquals(3, batch.links.size)
        assertEquals("Pesquisa PC", batch.suggestedGroupName)
    }
}
