package com.example.sync

import com.example.core.AtollJson
import com.example.core.SyncRecord
import com.example.core.SyncRecordEntityType
import com.example.sync.adapters.FirebaseAdapter
import com.example.sync.adapters.GistAdapter
import com.example.sync.adapters.LanSyncClientAdapter
import com.example.sync.adapters.SupabaseAdapter
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudAdaptersTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun `SupabaseAdapter handles snake_case push server_seq pull 401 refresh and clean pairing config`() = runBlocking {
        var pullAttempts = 0
        var refreshedCalled = false
        var pushedBody = ""

        val mockEngine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path.endsWith("/auth/v1/token") && request.url.parameters["grant_type"] == "refresh_token" -> {
                    refreshedCalled = true
                    respond(
                        content = """{"access_token":"fresh-jwt-token","refresh_token":"fresh-refresh"}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }

                path.endsWith("/rest/v1/vault_records") && request.method == HttpMethod.Post -> {
                    pushedBody = request.body.toByteArray().decodeToString()
                    assertEquals("resolution=merge-duplicates,return=minimal", request.headers["Prefer"])
                    respond(content = "", status = HttpStatusCode.Created, headers = jsonHeaders)
                }

                path.endsWith("/rest/v1/vault_records") && request.method == HttpMethod.Get -> {
                    pullAttempts++
                    if (pullAttempts == 1) {
                        respond(content = """{"message":"JWT expired"}""", status = HttpStatusCode.Unauthorized, headers = jsonHeaders)
                    } else {
                        assertEquals("Bearer fresh-jwt-token", request.headers[HttpHeaders.Authorization])
                        respond(
                            content = """[
                                {"id":"bm-1","entity_type":"bookmark","updated_at":5000,"deleted_at":null,"encrypted":false,"payload":"{\"title\":\"Hi\"}","server_seq":42}
                            ]""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    }
                }

                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }

        val adapter = SupabaseAdapter(engine = mockEngine)
        adapter.configure(
            mapOf(
                "url" to "https://demo.supabase.co",
                "anonKey" to "sb_anon_demo",
                "accessToken" to "expired-jwt",
                "refreshToken" to "valid-refresh",
            ),
        )

        // Pull hits 401 -> refreshes token -> retries and parses server_seq cursor
        val pull = adapter.pullDeltas(sinceCursor = "10")
        assertTrue(refreshedCalled)
        assertEquals(2, pullAttempts)
        assertEquals(1, pull.records.size)
        assertEquals("bm-1", pull.records.first().id)
        assertEquals("42", pull.nextCursor)

        // Push serializes snake_case columns
        adapter.pushDeltas(
            listOf(
                SyncRecord(
                    id = "isl-1",
                    entityType = SyncRecordEntityType.ISLAND,
                    updatedAt = 9_000L,
                    deletedAt = null,
                    encrypted = false,
                    payload = """{"name":"Dev"}""",
                ),
            ),
        )
        assertTrue(pushedBody.contains(""""entity_type":"island""""))
        assertTrue(pushedBody.contains(""""updated_at":9000"""))

        // Pairing config must NEVER contain credentials
        val pairing = adapter.exportPairingConfig()
        assertEquals(setOf("url", "anonKey"), pairing.config.keys)
        val uri = PairingUriCodec.encodePairingUri(pairing)
        assertTrue(uri.startsWith("atoll://pair?v=2&d=supabase&cfg="))
    }

    @Test
    fun `FirebaseAdapter encodes Firestore values refreshes on 401 and runs commit and runQuery`() = runBlocking {
        var commitAttempts = 0
        var refreshCalled = false
        var lastCommitBody = ""

        val mockEngine = MockEngine { request ->
            val url = request.url.toString()
            when {
                url.contains("securetoken.googleapis.com/v1/token") -> {
                    refreshCalled = true
                    respond(
                        content = """{"id_token":"fb-fresh-token","refresh_token":"fb-refresh-2","user_id":"uid-123"}""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }

                url.contains("documents:commit") -> {
                    commitAttempts++
                    if (commitAttempts == 1) {
                        respond(content = """{"error":"UNAUTHENTICATED"}""", status = HttpStatusCode.Unauthorized, headers = jsonHeaders)
                    } else {
                        lastCommitBody = request.body.toByteArray().decodeToString()
                        respond(content = """{"writeResults":[{}]}""", status = HttpStatusCode.OK, headers = jsonHeaders)
                    }
                }

                url.contains(":runQuery") -> {
                    respond(
                        content = """[
                            {
                              "document": {
                                "name": "projects/demo-proj/databases/(default)/documents/users/uid-123/vault_records/bm-fb-1",
                                "fields": {
                                  "id": {"stringValue": "bm-fb-1"},
                                  "entityType": {"stringValue": "bookmark"},
                                  "updatedAt": {"integerValue": "7777"},
                                  "deletedAt": {"nullValue": null},
                                  "encrypted": {"booleanValue": false},
                                  "payload": {"stringValue": "{\"title\":\"Firestore OK\"}"}
                                }
                              }
                            }
                        ]""",
                        status = HttpStatusCode.OK,
                        headers = jsonHeaders,
                    )
                }

                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }

        val adapter = FirebaseAdapter(engine = mockEngine)
        adapter.configure(
            mapOf(
                "projectId" to "demo-proj",
                "apiKey" to "demo-api-key",
                "idToken" to "expired-fb-token",
                "refreshToken" to "fb-refresh-1",
                "localId" to "uid-123",
            ),
        )

        adapter.pushDeltas(
            listOf(
                SyncRecord(
                    id = "bm-fb-1",
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = 7_777L,
                    deletedAt = null,
                    encrypted = false,
                    payload = """{"title":"Firestore OK"}""",
                ),
            ),
        )
        assertTrue(refreshCalled)
        assertEquals(2, commitAttempts)
        assertTrue(lastCommitBody.contains("users/uid-123/vault_records/bm-fb-1"))
        assertTrue(lastCommitBody.contains(""""integerValue":"7777""""))

        val pulled = adapter.pullDeltas(sinceCursor = "1000")
        assertEquals(1, pulled.records.size)
        assertEquals("bm-fb-1", pulled.records.first().id)
        assertEquals("7777", pulled.nextCursor)

        val pairing = adapter.exportPairingConfig()
        assertEquals(setOf("projectId", "apiKey"), pairing.config.keys)
    }

    @Test
    fun `GistAdapter supports ETag 304 caching LWW merge and private Gist creation`() = runBlocking {
        var patchPayload = ""
        var createdPublicFlag: Boolean? = null

        val mockEngine = MockEngine { request ->
            val path = request.url.encodedPath
            when {
                path == "/gists" && request.method == HttpMethod.Post -> {
                    val body = request.body.toByteArray().decodeToString()
                    createdPublicFlag = !body.contains(""""public":false""")
                    respond(
                        content = """{"id":"new-gist-999","files":{}}""",
                        status = HttpStatusCode.Created,
                        headers = jsonHeaders,
                    )
                }

                path == "/gists/gist-123" && request.method == HttpMethod.Get -> {
                    val ifNoneMatch = request.headers[HttpHeaders.IfNoneMatch]
                    if (ifNoneMatch == "\"etag-v1\"") {
                        respond(content = "", status = HttpStatusCode.NotModified, headers = jsonHeaders)
                    } else {
                        val snapshot = GistAdapter.GistVaultSnapshot(
                            schemaVersion = 2,
                            updatedAt = 2_000L,
                            records = listOf(
                                SyncRecord(
                                    id = "rec-keep",
                                    entityType = SyncRecordEntityType.BOOKMARK,
                                    updatedAt = 5_000L,
                                    deletedAt = null,
                                    encrypted = false,
                                    payload = """{"title":"Newer Remote"}""",
                                ),
                            ),
                        )
                        val contentEscaped = kotlinx.serialization.json.JsonPrimitive(
                            AtollJson.encodeToString(GistAdapter.GistVaultSnapshot.serializer(), snapshot),
                        ).toString()
                        respond(
                            content = """{"id":"gist-123","files":{"atoll-vault.v2.json":{"content":$contentEscaped,"truncated":false}}}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(
                                HttpHeaders.ContentType to listOf("application/json"),
                                HttpHeaders.ETag to listOf("\"etag-v1\""),
                            ),
                        )
                    }
                }

                path == "/gists/gist-123" && request.method == HttpMethod.Patch -> {
                    patchPayload = request.body.toByteArray().decodeToString()
                    respond(content = """{"id":"gist-123","files":{}}""", status = HttpStatusCode.OK, headers = jsonHeaders)
                }

                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }

        val adapter = GistAdapter(engine = mockEngine)
        val createdId = adapter.createVaultGist(githubToken = "ghp_test_token")
        assertEquals("new-gist-999", createdId)
        assertEquals(false, createdPublicFlag)

        adapter.configure(
            mapOf(
                "token" to "ghp_test_token",
                "gistId" to "gist-123",
                "filename" to "atoll-vault.v2.json",
            ),
        )

        // First pull gets ETag and 1 record
        val pull1 = adapter.pullDeltas(sinceCursor = null)
        assertEquals(1, pull1.records.size)
        assertEquals("\"etag-v1\"", pull1.nextCursor)

        // Second pull with same ETag returns 304 -> 0 records, preserves cursor
        val pull304 = adapter.pullDeltas(sinceCursor = pull1.nextCursor)
        assertTrue(pull304.records.isEmpty())
        assertEquals("\"etag-v1\"", pull304.nextCursor)

        // Push older record for rec-keep + new record rec-new -> LWW keeps newer rec-keep and adds rec-new
        adapter.pushDeltas(
            listOf(
                SyncRecord(
                    id = "rec-keep",
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = 1_000L, // older than remote 5_000L
                    deletedAt = null,
                    encrypted = false,
                    payload = """{"title":"Older Local"}""",
                ),
                SyncRecord(
                    id = "rec-new",
                    entityType = SyncRecordEntityType.ISLAND,
                    updatedAt = 6_000L,
                    deletedAt = null,
                    encrypted = false,
                    payload = """{"name":"Nova"}""",
                ),
            ),
        )
        assertTrue(patchPayload.contains("Newer Remote"))
        assertFalse(patchPayload.contains("Older Local"))
        assertTrue(patchPayload.contains("rec-new"))

        val pairing = adapter.exportPairingConfig()
        assertEquals(setOf("gistId", "filename"), pairing.config.keys)
    }

    @Test
    fun `LanSyncClientAdapter verifies PIN 401 to 200 pushes pulls and strips PIN from pairing`() = runBlocking {
        val mockEngine = MockEngine { request ->
            val path = request.url.encodedPath
            val pin = request.headers["x-auth-pin"]
            when {
                path == "/api/v2/meta" -> respond(
                    content = """{"app":"Atoll","version":2,"schemaVersion":2,"deviceName":"Desktop PC","deviceId":"pc-1","pinRequired":true,"activeThemeId":"clean_dark"}""",
                    status = HttpStatusCode.OK,
                    headers = jsonHeaders,
                )

                path == "/api/v2/auth/verify" -> {
                    if (pin == "4321") {
                        respond(content = """{"ok":true}""", status = HttpStatusCode.OK, headers = jsonHeaders)
                    } else {
                        respond(content = """{"error":"PIN inválido"}""", status = HttpStatusCode.Unauthorized, headers = jsonHeaders)
                    }
                }

                path == "/api/v2/sync/push" -> {
                    if (pin != "4321") {
                        respond(content = """{"error":"PIN inválido"}""", status = HttpStatusCode.Unauthorized, headers = jsonHeaders)
                    } else {
                        respond(content = """{"ok":true,"accepted":1}""", status = HttpStatusCode.OK, headers = jsonHeaders)
                    }
                }

                path == "/api/v2/sync/pull" -> {
                    if (pin != "4321") {
                        respond(content = """{"error":"PIN inválido"}""", status = HttpStatusCode.Unauthorized, headers = jsonHeaders)
                    } else {
                        respond(
                            content = """{"records":[{"id":"bm-lan","entityType":"bookmark","updatedAt":3000,"deletedAt":null,"encrypted":false,"payload":"{}"}],"nextCursor":"3000","hasMore":false}""",
                            status = HttpStatusCode.OK,
                            headers = jsonHeaders,
                        )
                    }
                }

                else -> respond(content = "{}", status = HttpStatusCode.NotFound, headers = jsonHeaders)
            }
        }

        val adapter = LanSyncClientAdapter(engine = mockEngine)
        adapter.configure(mapOf("baseUrl" to "http://192.168.1.90:8080", "pin" to "0000"))

        val failConn = adapter.testConnection()
        assertFalse(failConn.ok)
        assertTrue(failConn.message.contains("401"))

        adapter.configure(mapOf("baseUrl" to "http://192.168.1.90:8080", "pin" to "4321"))
        val okConn = adapter.testConnection()
        assertTrue(okConn.ok)
        assertTrue(okConn.message.contains("Desktop PC"))

        adapter.pushDeltas(
            listOf(
                SyncRecord(
                    id = "bm-lan",
                    entityType = SyncRecordEntityType.BOOKMARK,
                    updatedAt = 3_000L,
                    deletedAt = null,
                    encrypted = false,
                    payload = "{}",
                ),
            ),
        )
        val pulled = adapter.pullDeltas(sinceCursor = "0")
        assertEquals(1, pulled.records.size)
        assertEquals("3000", pulled.nextCursor)

        val pairing = adapter.exportPairingConfig()
        assertEquals(setOf("baseUrl"), pairing.config.keys)
        assertNotNull(PairingUriCodec.encodePairingUri(pairing))
    }
}
