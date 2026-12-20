package com.example.update

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleaseUpdaterTest {

    @Test
    fun `prioritizes release apk over debug apk and sends required GitHub headers`() = runTest {
        var capturedAccept: String? = null
        var capturedUserAgent: String? = null
        var capturedUrl: String? = null

        val mockEngine = MockEngine { request ->
            capturedAccept = request.headers[HttpHeaders.Accept]
            capturedUserAgent = request.headers[HttpHeaders.UserAgent]
            capturedUrl = request.url.toString()
            respond(
                content = """
                    {
                      "tag_name": "v1.4.0",
                      "body": "- Auto-updater\n- Faster LAN sync",
                      "html_url": "https://github.com/atoll/atoll-android/releases/tag/v1.4.0",
                      "assets": [
                        {
                          "name": "Atoll-android-v1.4.0-debug.apk",
                          "browser_download_url": "https://github.com/atoll/atoll-android/releases/download/v1.4.0/Atoll-android-v1.4.0-debug.apk",
                          "size": 42000000
                        },
                        {
                          "name": "Atoll-android-v1.4.0-release.apk",
                          "browser_download_url": "https://github.com/atoll/atoll-android/releases/download/v1.4.0/Atoll-android-v1.4.0-release.apk",
                          "size": 31000000
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val updater = GitHubReleaseUpdater(engine = mockEngine)
        try {
            val result = updater.checkForUpdate(
                repoSlug = "atoll/atoll-android",
                currentVersion = "1.3.9",
            )

            assertEquals("https://api.github.com/repos/atoll/atoll-android/releases/latest", capturedUrl)
            assertEquals(GitHubReleaseUpdater.GITHUB_ACCEPT_HEADER, capturedAccept)
            assertEquals(GitHubReleaseUpdater.USER_AGENT, capturedUserAgent)

            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val available = result as UpdateCheckResult.UpdateAvailable
            assertEquals("1.4.0", available.version)
            assertEquals("v1.4.0", available.tagName)
            assertTrue(available.apkUrl.endsWith("-release.apk"))
            assertEquals(31_000_000L, available.apkSizeBytes)
            assertTrue(available.releaseNotes.contains("Auto-updater"))
        } finally {
            updater.close()
        }
    }

    @Test
    fun `falls back to debug apk when release apk is absent`() = runTest {
        val mockEngine = MockEngine {
            respond(
                content = """
                    {
                      "tag_name": "v0.2.0",
                      "body": "Debug build",
                      "html_url": "https://github.com/atoll/atoll-android/releases/tag/v0.2.0",
                      "assets": [
                        {
                          "name": "checksums.txt",
                          "browser_download_url": "https://github.com/atoll/atoll-android/releases/download/v0.2.0/checksums.txt",
                          "size": 128
                        },
                        {
                          "name": "Atoll-android-v0.2.0-debug.apk",
                          "browser_download_url": "https://github.com/atoll/atoll-android/releases/download/v0.2.0/Atoll-android-v0.2.0-debug.apk",
                          "size": 45000000
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val updater = GitHubReleaseUpdater(engine = mockEngine)
        try {
            val result = updater.checkForUpdate("atoll/atoll-android", "0.1.0")
            assertTrue(result is UpdateCheckResult.UpdateAvailable)
            val available = result as UpdateCheckResult.UpdateAvailable
            assertTrue(available.apkUrl.endsWith("-debug.apk"))
        } finally {
            updater.close()
        }
    }

    @Test
    fun `returns UpToDate when remote release is equal or older`() = runTest {
        val mockEngine = MockEngine {
            respond(
                content = """
                    {
                      "tag_name": "v1.2.0",
                      "body": "Same release",
                      "html_url": "https://github.com/atoll/atoll-android/releases/tag/v1.2.0",
                      "assets": [
                        {
                          "name": "Atoll-android-v1.2.0-release.apk",
                          "browser_download_url": "https://github.com/atoll/atoll-android/releases/download/v1.2.0/Atoll-android-v1.2.0-release.apk",
                          "size": 30000000
                        }
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val updater = GitHubReleaseUpdater(engine = mockEngine)
        try {
            assertEquals(
                UpdateCheckResult.UpToDate,
                updater.checkForUpdate("atoll/atoll-android", "1.2.0"),
            )
            assertEquals(
                UpdateCheckResult.UpToDate,
                updater.checkForUpdate("atoll/atoll-android", "1.3.0"),
            )
        } finally {
            updater.close()
        }
    }

    @Test
    fun `handles 404 and GitHub API rate limit errors cleanly`() = runTest {
        val notFoundEngine = MockEngine {
            respond(
                content = """{"message":"Not Found"}""",
                status = HttpStatusCode.NotFound,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val rateLimitEngine = MockEngine {
            respond(
                content = """{"message":"API rate limit exceeded"}""",
                status = HttpStatusCode.Forbidden,
                headers = headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }

        val updater404 = GitHubReleaseUpdater(engine = notFoundEngine)
        val updater403 = GitHubReleaseUpdater(engine = rateLimitEngine)
        try {
            val res404 = updater404.checkForUpdate("atoll/missing-repo", "0.1.0")
            assertTrue(res404 is UpdateCheckResult.Error)
            assertTrue((res404 as UpdateCheckResult.Error).message.contains("404"))

            val res403 = updater403.checkForUpdate("atoll/atoll-android", "0.1.0")
            assertTrue(res403 is UpdateCheckResult.Error)
            assertTrue((res403 as UpdateCheckResult.Error).message.contains("403"))
        } finally {
            updater404.close()
            updater403.close()
        }
    }

    @Test
    fun `downloadApk cleans stale apks streams bytes and emits Completed`() = runTest {
        val fakeApkPayload = ByteArray(128 * 1024) { idx -> (idx % 251).toByte() }
        val mockEngine = MockEngine {
            respond(
                content = fakeApkPayload,
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf("application/vnd.android.package-archive"),
                    HttpHeaders.ContentLength to listOf(fakeApkPayload.size.toString()),
                ),
            )
        }

        val tempDir = Files.createTempDirectory("atoll-updater-test").toFile()
        val staleApk = File(tempDir, "old-version.apk").apply { writeText("stale") }
        val updater = GitHubReleaseUpdater(engine = mockEngine)
        try {
            val events = updater.downloadApk(
                apkUrl = "https://github.com/atoll/atoll-android/releases/download/v1.4.0/Atoll-android-v1.4.0-release.apk",
                targetDir = tempDir,
            ).toList()

            assertFalse("Stale APK must be deleted before download", staleApk.exists())
            assertTrue(events.any { it is ApkDownloadProgress.Downloading && it.percent == 100 })
            val completed = events.lastOrNull() as? ApkDownloadProgress.Completed
            assertTrue("Expected final Completed event", completed != null)
            assertEquals(GitHubReleaseUpdater.APK_FILENAME, completed!!.file.name)
            assertTrue(fakeApkPayload.contentEquals(completed.file.readBytes()))
        } finally {
            updater.close()
            tempDir.deleteRecursively()
        }
    }
}
