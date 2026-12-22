package com.example.ui.share

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareTargetsManifestTest {

    @Test
    fun `manifest exposes exactly two distinct text plain share targets with separate icons labels and flags`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            setPackage(context.packageName)
        }

        val resolved = pm.queryIntentActivities(shareIntent, PackageManager.MATCH_DEFAULT_ONLY)

        // 1. Exactly 2 Share Targets registered
        assertEquals(2, resolved.size)

        val bookmarkTarget = resolved.firstOrNull {
            it.activityInfo.name == ShareBookmarkActivity::class.java.name
        }
        val islandTarget = resolved.firstOrNull {
            it.activityInfo.name == ShareIslandActivity::class.java.name
        }

        assertNotNull("ShareBookmarkActivity must be registered as ACTION_SEND text/plain", bookmarkTarget)
        assertNotNull("ShareIslandActivity must be registered as ACTION_SEND text/plain", islandTarget)

        val bookmarkInfo = bookmarkTarget!!.activityInfo
        val islandInfo = islandTarget!!.activityInfo

        // 2. Distinct resolved labels
        val bookmarkLabel = bookmarkTarget.loadLabel(pm).toString()
        val islandLabel = islandTarget.loadLabel(pm).toString()
        assertEquals("Salvar Favorito", bookmarkLabel)
        assertEquals("Enviar para Ilha", islandLabel)
        assertNotEquals(bookmarkLabel, islandLabel)

        // 3. Distinct non-zero icon resources
        assertNotEquals("ShareBookmarkActivity icon must be set", 0, bookmarkInfo.icon)
        assertNotEquals("ShareIslandActivity icon must be set", 0, islandInfo.icon)
        assertNotEquals(
            "Share targets must have visually distinct icons",
            bookmarkInfo.icon,
            islandInfo.icon,
        )

        // 4. Both exported and excluded from recents
        assertTrue("ShareBookmarkActivity must be exported", bookmarkInfo.exported)
        assertTrue("ShareIslandActivity must be exported", islandInfo.exported)
        assertTrue(
            "ShareBookmarkActivity must set FLAG_EXCLUDE_FROM_RECENTS",
            (bookmarkInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0,
        )
        assertTrue(
            "ShareIslandActivity must set FLAG_EXCLUDE_FROM_RECENTS",
            (islandInfo.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS) != 0,
        )
    }

    @Test
    fun `manifest resolves exact same two share targets for ACTION_SEND_MULTIPLE text plain`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val sendMultipleIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/plain"
            setPackage(context.packageName)
        }

        val resolved = pm.queryIntentActivities(sendMultipleIntent, PackageManager.MATCH_DEFAULT_ONLY)

        assertEquals(2, resolved.size)

        val bookmarkTarget = resolved.firstOrNull {
            it.activityInfo.name == ShareBookmarkActivity::class.java.name
        }
        val islandTarget = resolved.firstOrNull {
            it.activityInfo.name == ShareIslandActivity::class.java.name
        }

        assertNotNull("ShareBookmarkActivity must be registered as ACTION_SEND_MULTIPLE text/plain", bookmarkTarget)
        assertNotNull("ShareIslandActivity must be registered as ACTION_SEND_MULTIPLE text/plain", islandTarget)

        assertEquals("Salvar Favorito", bookmarkTarget!!.loadLabel(pm).toString())
        assertEquals("Enviar para Ilha", islandTarget!!.loadLabel(pm).toString())
        assertNotEquals(bookmarkTarget.activityInfo.icon, islandTarget.activityInfo.icon)
    }

    @Test
    fun `extractSharedPayload reads ACTION_SEND_MULTIPLE and ClipData without duplicating extras`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/plain"
            putStringArrayListExtra(
                Intent.EXTRA_TEXT,
                arrayListOf(
                    "https://kotlinlang.org",
                    "https://developer.android.com",
                ),
            )
            putExtra(Intent.EXTRA_SUBJECT, "Pesquisa Android")
            clipData = android.content.ClipData.newPlainText(
                "links",
                "https://kotlinlang.org",
            ).apply {
                addItem(android.content.ClipData.Item("https://ktor.io"))
            }
        }

        val (texts, subject) = extractSharedPayload(intent, context)

        assertEquals("Pesquisa Android", subject)
        assertEquals(
            listOf(
                "https://kotlinlang.org",
                "https://developer.android.com",
                "https://ktor.io",
            ),
            texts,
        )
    }
}
