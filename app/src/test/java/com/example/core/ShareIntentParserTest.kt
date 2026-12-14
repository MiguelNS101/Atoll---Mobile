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
}
