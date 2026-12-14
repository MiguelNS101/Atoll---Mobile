package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class VaultQueriesTest {

    private fun bookmark(
        id: String,
        url: String,
        title: String,
        domain: String,
        folderPath: String,
        tags: List<String> = emptyList(),
        notes: String = "",
        deletedAt: Long? = null,
    ): Bookmark = Bookmark(
        id = id,
        url = url,
        canonicalUrl = url,
        title = title,
        domain = domain,
        subdomain = "@",
        folderPath = folderPath,
        tags = tags,
        notes = notes,
        faviconUrl = null,
        isFavorite = false,
        aiCategorized = false,
        createdAt = 1_735_689_600_000L,
        updatedAt = 1_735_689_600_000L,
        deletedAt = deletedAt,
    )

    @Test
    fun `buildFolderTree preserves homonymous nested paths Trabalho-Dev-Android and Pessoal-Dev-Android`() {
        val bookmarks = listOf(
            bookmark("01941f2e-0001-7000-8000-000000000001", "https://developer.android.com/compose", "Compose", "android.com", "Trabalho/Dev/Android"),
            bookmark("01941f2e-0002-7000-8000-000000000002", "https://developer.android.com/room", "Room", "android.com", "Trabalho/Dev/Android"),
            bookmark("01941f2e-0003-7000-8000-000000000003", "https://docs.rs/axum", "Axum", "docs.rs", "Trabalho/Dev/Backend"),
            bookmark("01941f2e-0004-7000-8000-000000000004", "https://kotlinlang.org", "Kotlin", "kotlinlang.org", "Pessoal/Dev/Android"),
            bookmark("01941f2e-0005-7000-8000-000000000005", "https://example.com/deleted", "Deleted", "example.com", "Trabalho/Dev/Android", deletedAt = 1_735_689_700_000L),
        )

        val tree = VaultQueries.buildFolderTree(bookmarks)
        assertEquals(listOf("Pessoal", "Trabalho"), tree.map { it.name })

        val pessoal = tree[0]
        assertEquals("Pessoal", pessoal.fullPath)
        assertEquals(0, pessoal.directCount)
        assertEquals(1, pessoal.totalCount)
        val pessoalAndroid = pessoal.children.single().children.single()
        assertEquals("Pessoal/Dev/Android", pessoalAndroid.fullPath)
        assertEquals(1, pessoalAndroid.directCount)
        assertEquals(1, pessoalAndroid.totalCount)

        val trabalho = tree[1]
        assertEquals("Trabalho", trabalho.fullPath)
        assertEquals(0, trabalho.directCount)
        assertEquals(3, trabalho.totalCount)
        val trabalhoDev = trabalho.children.single()
        assertEquals("Trabalho/Dev", trabalhoDev.fullPath)
        assertEquals(listOf("Android", "Backend"), trabalhoDev.children.map { it.name })
        assertEquals("Trabalho/Dev/Android", trabalhoDev.children[0].fullPath)
        assertEquals(2, trabalhoDev.children[0].directCount)
        assertEquals("Trabalho/Dev/Backend", trabalhoDev.children[1].fullPath)
        assertEquals(1, trabalhoDev.children[1].directCount)
    }

    @Test
    fun `aggregateDomains and aggregateTags sort by count DESC then key ASC`() {
        val bookmarks = listOf(
            bookmark("01941f2e-0011-7000-8000-000000000011", "https://github.com/a", "A", "github.com", "Dev", listOf("kotlin", "dev")),
            bookmark("01941f2e-0012-7000-8000-000000000012", "https://github.com/b", "B", "github.com", "Dev", listOf("android", "dev")),
            bookmark("01941f2e-0013-7000-8000-000000000013", "https://docs.rs/c", "C", "docs.rs", "Dev", listOf("rust", "dev")),
            bookmark("01941f2e-0014-7000-8000-000000000014", "https://android.com/d", "D", "android.com", "Dev", listOf("android")),
            bookmark("01941f2e-0015-7000-8000-000000000015", "https://android.com/del", "Del", "android.com", "Dev", listOf("android"), deletedAt = 1L),
        )

        val domains = VaultQueries.aggregateDomains(bookmarks)
        assertEquals(
            listOf(
                FacetCount("github.com", 2),
                FacetCount("android.com", 1),
                FacetCount("docs.rs", 1),
            ),
            domains,
        )

        val tags = VaultQueries.aggregateTags(bookmarks)
        assertEquals(
            listOf(
                FacetCount("dev", 3),
                FacetCount("android", 2),
                FacetCount("kotlin", 1),
                FacetCount("rust", 1),
            ),
            tags,
        )
    }

    @Test
    fun `searchAllEntities performs accent-insensitive search across islands, tabs, and bookmark notes`() {
        val videoIsland = Island(
            id = "01941f2e-0100-7000-8000-000000000100",
            name = "Edição de Vídeo",
            colorToken = ColorToken.PURPLE,
            icon = "video",
            status = IslandStatus.ACTIVE,
            sortOrder = 0,
            isPinned = true,
            createdAt = 1_735_689_600_000L,
            updatedAt = 1_735_689_600_000L,
            deletedAt = null,
        )
        val devIsland = Island(
            id = "01941f2e-0101-7000-8000-000000000101",
            name = "Engenharia",
            colorToken = ColorToken.BLUE,
            icon = "code",
            status = IslandStatus.ACTIVE,
            sortOrder = 1,
            isPinned = false,
            createdAt = 1_735_689_600_000L,
            updatedAt = 1_735_689_600_000L,
            deletedAt = null,
        )
        val deletedIsland = videoIsland.copy(
            id = "01941f2e-0102-7000-8000-000000000102",
            name = "Vídeo Deletado",
            deletedAt = 1_735_689_700_000L,
        )

        val tabInDevWithAccent = IslandTab(
            id = "01941f2e-0200-7000-8000-000000000200",
            islandId = devIsland.id,
            url = "https://example.com/talk",
            canonicalUrl = "https://example.com/talk",
            title = "Gravação de Vídeo da Arquitetura",
            domain = "example.com",
            faviconUrl = null,
            sortOrder = 0,
            isPinned = false,
            sourceDevice = "pc-linux",
            createdAt = 1_735_689_600_000L,
            updatedAt = 1_735_689_600_000L,
            deletedAt = null,
        )

        val bmWithNotes = bookmark(
            id = "01941f2e-0300-7000-8000-000000000300",
            url = "https://kotlinlang.org/docs",
            title = "Documentação Oficial",
            domain = "kotlinlang.org",
            folderPath = "Estudos",
            tags = listOf("kotlin"),
            notes = "Assistir vídeo introdutório antes da sprint",
        )

        val result = VaultQueries.searchAllEntities(
            query = "video",
            islands = listOf(videoIsland, devIsland, deletedIsland),
            islandTabs = listOf(tabInDevWithAccent),
            bookmarks = listOf(bmWithNotes),
        )

        assertEquals(listOf(videoIsland.id), result.islands.map { it.id })
        assertEquals(1, result.islandTabs.size)
        val tabHit = result.islandTabs.single()
        assertNotNull(tabHit)
        assertEquals(tabInDevWithAccent.id, tabHit.tab.id)
        assertEquals(devIsland.name, tabHit.islandName)
        assertEquals(devIsland.colorToken, tabHit.islandColorToken)
        assertEquals(listOf(bmWithNotes.id), result.bookmarks.map { it.id })
    }
}
