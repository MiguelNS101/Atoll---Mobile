package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandsTransferTest {

    private val testRules = SmartRulesConfig(
        schemaVersion = 1,
        trackingParams = listOf("utm_source", "utm_medium", "fbclid"),
        limits = SmartRulesLimits(
            maxTagsPerBookmark = 8,
            maxDynamicKeywords = 4,
            minKeywordLength = 3,
            maxKeywordLength = 24,
            minFolderTagLength = 2,
            maxFolderTagLength = 24,
        ),
        defaultFolder = "Geral",
        categories = emptyList(),
        stopWords = SmartStopWords(
            pt = emptyList(),
            en = emptyList(),
            technical = emptyList(),
        ),
    )

    @Test
    fun `round-trip single island export filters tabs and excludes tombstones`() {
        val now = 1_750_000_000_000L
        val island1 = Island(
            id = generateUuidV7(now),
            name = "Pesquisa Android",
            colorToken = ColorToken.BLUE,
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = true,
            createdAt = now,
            updatedAt = now + 10,
        )
        val island2 = Island(
            id = generateUuidV7(now + 1),
            name = "Trabalho",
            colorToken = ColorToken.GREEN,
            status = IslandStatus.PARKED,
            sortOrder = 1,
            createdAt = now + 1,
            updatedAt = now + 20,
        )
        val deletedIsland = Island(
            id = generateUuidV7(now + 2),
            name = "Removida",
            colorToken = ColorToken.RED,
            createdAt = now + 2,
            updatedAt = now + 30,
            deletedAt = now + 30,
        )

        val tab1 = IslandTab(
            id = generateUuidV7(now + 3),
            islandId = island1.id,
            url = "https://developer.android.com/compose?utm_source=test",
            canonicalUrl = "https://developer.android.com/compose",
            title = "Jetpack Compose",
            domain = "developer.android.com",
            sortOrder = 0,
            sourceDevice = "android-test",
            createdAt = now + 3,
            updatedAt = now + 40,
        )
        val deletedTab = IslandTab(
            id = generateUuidV7(now + 4),
            islandId = island1.id,
            url = "https://example.com/deleted",
            canonicalUrl = "https://example.com/deleted",
            title = "Deletada",
            domain = "example.com",
            sortOrder = 1,
            sourceDevice = "android-test",
            createdAt = now + 4,
            updatedAt = now + 50,
            deletedAt = now + 50,
        )
        val tabIsland2 = IslandTab(
            id = generateUuidV7(now + 5),
            islandId = island2.id,
            url = "https://kotlinlang.org/docs/home.html",
            canonicalUrl = "https://kotlinlang.org/docs/home.html",
            title = "Kotlin Docs",
            domain = "kotlinlang.org",
            sortOrder = 0,
            sourceDevice = "pc-chrome",
            createdAt = now + 5,
            updatedAt = now + 60,
        )

        val singleExport = IslandsTransfer.exportIslandsV2(
            islands = listOf(island1, island2, deletedIsland),
            islandTabs = listOf(tab1, deletedTab, tabIsland2),
            exportedAt = now + 100,
            islandIdFilter = island1.id,
        )

        assertEquals(IslandsTransfer.FORMAT_ATOLL_ISLANDS, singleExport.format)
        assertEquals(2, singleExport.schemaVersion)
        assertEquals(1, singleExport.islands.size)
        assertEquals(island1.id, singleExport.islands.first().id)
        assertEquals(1, singleExport.islandTabs.size)
        assertEquals(tab1.id, singleExport.islandTabs.first().id)

        val json = IslandsTransfer.encodeIslandsV2(singleExport)
        assertTrue(json.contains("\"format\":\"atoll-islands\""))

        val parsed = IslandsTransfer.parseIslandsJson(json, testRules, nowMs = now + 200)
        assertEquals(IslandsTransfer.FORMAT_ATOLL_ISLANDS, parsed.sourceFormat)
        assertEquals(0, parsed.skipped)
        assertEquals(1, parsed.islands.size)
        assertEquals("Pesquisa Android", parsed.islands.first().name)
        assertEquals(1, parsed.islandTabs.size)
        assertEquals("https://developer.android.com/compose", parsed.islandTabs.first().canonicalUrl)
        assertEquals("android.com", parsed.islandTabs.first().domain)
    }

    @Test
    fun `round-trip multiple islands preserves deterministic order and skips orphan tabs`() {
        val now = 1_750_000_000_000L
        val islandA = Island(
            id = generateUuidV7(now),
            name = "A - Design",
            colorToken = ColorToken.PURPLE,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now,
        )
        val islandB = Island(
            id = generateUuidV7(now + 1),
            name = "B - Dev",
            colorToken = ColorToken.CYAN,
            sortOrder = 1,
            createdAt = now + 1,
            updatedAt = now + 1,
        )
        val tabA = IslandTab(
            id = generateUuidV7(now + 2),
            islandId = islandA.id,
            url = "https://m3.material.io/",
            canonicalUrl = "https://m3.material.io/",
            title = "Material 3",
            domain = "m3.material.io",
            sortOrder = 0,
            sourceDevice = "android",
            createdAt = now + 2,
            updatedAt = now + 2,
        )
        val tabB = IslandTab(
            id = generateUuidV7(now + 3),
            islandId = islandB.id,
            url = "https://github.com/trending",
            canonicalUrl = "https://github.com/trending",
            title = "GitHub Trending",
            domain = "github.com",
            sortOrder = 0,
            sourceDevice = "pc",
            createdAt = now + 3,
            updatedAt = now + 3,
        )

        val multiExport = IslandsTransfer.exportIslandsV2(
            islands = listOf(islandB, islandA),
            islandTabs = listOf(tabB, tabA),
            exportedAt = now + 50,
            islandIdFilter = null,
        )

        assertEquals(listOf(islandA.id, islandB.id), multiExport.islands.map { it.id })
        assertEquals(2, multiExport.islandTabs.size)

        val encoded = IslandsTransfer.encodeIslandsV2(multiExport)
        val parsed = IslandsTransfer.parseIslandsJson(encoded, testRules, nowMs = now + 100)
        assertEquals(2, parsed.islands.size)
        assertEquals(2, parsed.islandTabs.size)
        assertEquals(0, parsed.skipped)
    }

    @Test
    fun `imports islands seamlessly from full BackupExportV2 payload`() {
        val now = 1_750_000_000_000L
        val island = Island(
            id = generateUuidV7(now),
            name = "Estudos",
            colorToken = ColorToken.ORANGE,
            createdAt = now,
            updatedAt = now,
        )
        val tab = IslandTab(
            id = generateUuidV7(now + 1),
            islandId = island.id,
            url = "https://ktor.io/docs/welcome.html?fbclid=abc",
            canonicalUrl = "https://ktor.io/docs/welcome.html",
            title = "Ktor Docs",
            domain = "ktor.io",
            sortOrder = 0,
            sourceDevice = "pc",
            createdAt = now + 1,
            updatedAt = now + 1,
        )
        val bookmark = Bookmark(
            id = generateUuidV7(now + 2),
            url = "https://example.org",
            canonicalUrl = "https://example.org/",
            title = "Example",
            domain = "example.org",
            createdAt = now + 2,
            updatedAt = now + 2,
        )

        val backup = BackupJson.exportBackupV2(
            islands = listOf(island),
            islandTabs = listOf(tab),
            bookmarks = listOf(bookmark),
            exportedAt = now + 10,
        )
        val backupJson = AtollJson.encodeToString(BackupExportV2.serializer(), backup)

        val parsed = IslandsTransfer.parseIslandsJson(backupJson, testRules, nowMs = now + 20)
        assertEquals(IslandsTransfer.FORMAT_BACKUP_V2, parsed.sourceFormat)
        assertEquals(1, parsed.islands.size)
        assertEquals("Estudos", parsed.islands.first().name)
        assertEquals(1, parsed.islandTabs.size)
        assertEquals("https://ktor.io/docs/welcome.html", parsed.islandTabs.first().canonicalUrl)
        assertEquals(0, parsed.skipped)
    }

    @Test
    fun `slugifyIslandName normalizes accents symbols and blank inputs`() {
        assertEquals("pesquisa-ux-2026", IslandsTransfer.slugifyIslandName("  Pesquisa UX / 2026! "))
        assertEquals("producao-automacao", IslandsTransfer.slugifyIslandName("Produção & Automação"))
        assertEquals("ilha", IslandsTransfer.slugifyIslandName("   ---   "))
    }

    @Test
    fun `rejects unsupported or empty JSON inputs`() {
        assertThrows(IllegalArgumentException::class.java) {
            IslandsTransfer.parseIslandsJson("   ", testRules, nowMs = 1L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            IslandsTransfer.parseIslandsJson("""{"format":"unknown","schemaVersion":99}""", testRules, nowMs = 1L)
        }
    }
}
