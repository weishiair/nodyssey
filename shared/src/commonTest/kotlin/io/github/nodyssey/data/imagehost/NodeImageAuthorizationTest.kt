package io.github.nodyssey.data.imagehost

import io.github.nodyssey.core.NodeImageSite
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.UploadProgress
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val GRANT_URL = NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE
private const val VERIFY_URL = "https://api.nodeimage.com/api/auth/verify"
private const val STATUS_URL = "https://api.nodeimage.com/api/user/status"
private const val KEY_URL = "https://api.nodeimage.com/api/user/api-key"
private const val VALID_KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
private const val GRANT_BODY =
    """{"success":true,"links":["https://www.nodeimage.com/"],"data":{"uid":42,"name":"alice"},"wtf":98765,"sign":"sig-123"}"""
private const val EXPECTED_VERIFY_BODY =
    """{"data":{"uid":42,"name":"alice"},"wtf":98765,"sign":"sig-123"}"""

class NodeImageAuthorizationTest {
    @Test
    fun `one-tap connect exchanges cAuth grant, checks account, saves key and closes ephemeral session`() = runTest {
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val nodeImage = ScriptedTransport { req ->
            when (req.url) {
                VERIFY_URL -> HttpResponse(200, req.url, emptyMap(), """{"success":true}""")
                STATUS_URL -> HttpResponse(200, req.url, emptyMap(), """{"isAuthenticated":true,"userId":"42"}""")
                KEY_URL -> HttpResponse(200, req.url, emptyMap(), """{"api_key":"$VALID_KEY"}""")
                else -> error("Unexpected url: ${req.url}")
            }
        }
        var closed = 0
        val settings = FakeImageHostSettings().apply { select(ImageHostProvider.SMMS) }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = DefaultImageHostRepository(
            settings = settings,
            http = nodeImage,
            dispatchers = AppDispatchers(dispatcher, dispatcher),
            forumAuthorizationHttp = forum,
            createNodeImageAuthSession = {
                object : NodeImageAuthSession {
                    override val http: HttpTransport = nodeImage
                    override fun close() {
                        closed++
                    }
                }
            },
        )

        assertTrue(repository.supportsNodeImageAutoConnect)
        val saved = repository.connectNodeImage(expectedUid = 42L)

        assertEquals(ImageHostProvider.NODE_IMAGE, saved.provider)
        assertEquals(VALID_KEY, saved.token)
        assertEquals(ImageHostProvider.NODE_IMAGE, settings.selected.first())
        assertEquals(VALID_KEY, settings.config(ImageHostProvider.NODE_IMAGE).first().token)
        assertEquals(1, closed, "ephemeral session must be closed after connect")

        assertEquals(listOf(GRANT_URL), forum.requests.map(HttpRequest::url))
        assertEquals(NodeImageSite.NODESEEK_CONNECT_URL, forum.requests.single().headers["Referer"])
        assertEquals(listOf(VERIFY_URL, STATUS_URL, KEY_URL), nodeImage.requests.map(HttpRequest::url))
        val verify = nodeImage.requests.first()
        assertEquals("POST", verify.method)
        assertEquals(NodeImageSite.SITE_URL, verify.headers["Origin"])
        assertEquals(
            Json.parseToJsonElement(EXPECTED_VERIFY_BODY),
            Json.parseToJsonElement((verify.body as HttpBody.Text).content),
        )
    }

    @Test
    fun `untrusted grant target link is refused before opening any NodeImage session`() = runTest {
        var sessionCreated = false
        for (badLink in listOf("https://www.nodeimage.com.example.org/", "http://www.nodeimage.com/")) {
            val forum = ScriptedTransport { req ->
                HttpResponse(200, req.url, emptyMap(), GRANT_BODY.replace("https://www.nodeimage.com/", badLink))
            }
            val auth = NodeImageAuthorization(forum) {
                sessionCreated = true
                error("should not open session")
            }

            val error = assertFailsWith<ImageHostException> { auth.fetchApiKey(expectedUid = 42L) }
            assertEquals(ImageHostError.AuthorizationRejected, error.error)
            assertFalse(sessionCreated)
        }
    }

    @Test
    fun `forum sign-in, security check and Cloudflare failures map to recoverable SiteErrors`() = runTest {
        val cases = listOf(
            Triple(401, "{}", SiteError.LoginRequired),
            Triple(302, "", SiteError.LoginRequired),
            Triple(200, """{"success":false,"message":"login required"}""", SiteError.LoginRequired),
            Triple(468, "<html>verification</html>", SiteError.SecurityCheck(NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE)),
            Triple(
                403,
                """<html><title>Just a moment...</title><script src="/cdn-cgi/challenge-platform/h/g"></script></html>""",
                SiteError.Cloudflare(NodeImageSite.NODESEEK_CONNECT_URL),
            ),
        )
        for ((code, body, expected) in cases) {
            val forum = ScriptedTransport { req -> HttpResponse(code, req.url, emptyMap(), body) }
            val auth = NodeImageAuthorization(forum) { error("should not open NodeImage session") }
            val error = assertFailsWith<SiteException> { auth.fetchApiKey(expectedUid = 42L) }
            assertEquals(expected, error.error)
        }
    }

    @Test
    fun `mismatched NodeImage user id is rejected before fetching key and still closes session`() = runTest {
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val nodeImage = ScriptedTransport { req ->
            when (req.url) {
                VERIFY_URL -> HttpResponse(200, req.url, emptyMap(), """{"success":true}""")
                STATUS_URL -> HttpResponse(200, req.url, emptyMap(), """{"isAuthenticated":true,"userId":7}""")
                else -> error("key endpoint must not be called on mismatch")
            }
        }
        var closed = 0
        val auth = NodeImageAuthorization(forum) {
            object : NodeImageAuthSession {
                override val http: HttpTransport = nodeImage
                override fun close() {
                    closed++
                }
            }
        }

        val error = assertFailsWith<ImageHostException> { auth.fetchApiKey(expectedUid = 42L) }
        assertEquals(ImageHostError.AccountMismatch, error.error)
        assertEquals(1, closed)
    }

    @Test
    fun `redirected or unauthenticated NodeImage responses are rejected and session closes`() = runTest {
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val scenarios = listOf(
            HttpResponse(307, VERIFY_URL, mapOf("location" to "https://evil.example"), "{}"),
            HttpResponse(200, "https://evil.example", emptyMap(), """{"success":true}"""),
            HttpResponse(401, VERIFY_URL, emptyMap(), """{"error":"expired"}"""),
        )
        for (verifyAnswer in scenarios) {
            var closed = 0
            val nodeImage = ScriptedTransport { verifyAnswer }
            val auth = NodeImageAuthorization(forum) {
                object : NodeImageAuthSession {
                    override val http: HttpTransport = nodeImage
                    override fun close() {
                        closed++
                    }
                }
            }
            val error = assertFailsWith<ImageHostException> { auth.fetchApiKey(expectedUid = 42L) }
            assertEquals(ImageHostError.AuthorizationRejected, error.error)
            assertEquals(1, closed)
        }
    }

    @Test
    fun `implausible API key from NodeImage is rejected as Unparsable`() = runTest {
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val nodeImage = ScriptedTransport { req ->
            when (req.url) {
                VERIFY_URL -> HttpResponse(200, req.url, emptyMap(), """{"success":true}""")
                STATUS_URL -> HttpResponse(200, req.url, emptyMap(), """{"isAuthenticated":true,"userId":42}""")
                KEY_URL -> HttpResponse(200, req.url, emptyMap(), """{"api_key":"not-a-hex-key"}""")
                else -> error("unexpected")
            }
        }
        val auth = NodeImageAuthorization(forum) {
            object : NodeImageAuthSession {
                override val http: HttpTransport = nodeImage
            }
        }

        val error = assertFailsWith<ImageHostException> { auth.fetchApiKey(expectedUid = 42L) }
        assertEquals(ImageHostError.Unparsable, error.error)
    }

    @Test
    fun `stale session check prevents saving a fetched key`() = runTest {
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val nodeImage = ScriptedTransport { req ->
            when (req.url) {
                VERIFY_URL -> HttpResponse(200, req.url, emptyMap(), """{"success":true}""")
                STATUS_URL -> HttpResponse(200, req.url, emptyMap(), """{"isAuthenticated":true,"userId":42}""")
                KEY_URL -> HttpResponse(200, req.url, emptyMap(), """{"api_key":"$VALID_KEY"}""")
                else -> error("unexpected")
            }
        }
        var checks = 0
        var closed = 0
        val settings = FakeImageHostSettings()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = DefaultImageHostRepository(
            settings = settings,
            http = nodeImage,
            dispatchers = AppDispatchers(dispatcher, dispatcher),
            forumAuthorizationHttp = forum,
            createNodeImageAuthSession = {
                object : NodeImageAuthSession {
                    override val http: HttpTransport = nodeImage
                    override fun close() {
                        closed++
                    }
                }
            },
        )

        assertFailsWith<IllegalStateException> {
            repository.connectNodeImage(expectedUid = 42L) {
                if (++checks >= 5) throw IllegalStateException("account switched")
            }
        }
        assertEquals("", settings.config(ImageHostProvider.NODE_IMAGE).first().token)
        assertEquals(1, closed)
    }

    @Test
    fun `refused key persistence keeps existing key and does not switch selected host`() = runTest {
        val oldKey = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
        val forum = ScriptedTransport { req -> HttpResponse(200, req.url, emptyMap(), GRANT_BODY) }
        val nodeImage = ScriptedTransport { req ->
            when (req.url) {
                VERIFY_URL -> HttpResponse(200, req.url, emptyMap(), """{"success":true}""")
                STATUS_URL -> HttpResponse(200, req.url, emptyMap(), """{"isAuthenticated":true,"userId":42}""")
                KEY_URL -> HttpResponse(200, req.url, emptyMap(), """{"api_key":"$VALID_KEY"}""")
                else -> error("unexpected")
            }
        }
        val base = FakeImageHostSettings(ImageHostConfig(ImageHostProvider.NODE_IMAGE, token = oldKey)).apply {
            select(ImageHostProvider.SMMS)
        }
        val refusingSettings = object : ImageHostSettings by base {
            override suspend fun save(config: ImageHostConfig) = Unit
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = DefaultImageHostRepository(
            settings = refusingSettings,
            http = nodeImage,
            dispatchers = AppDispatchers(dispatcher, dispatcher),
            forumAuthorizationHttp = forum,
            createNodeImageAuthSession = {
                object : NodeImageAuthSession {
                    override val http: HttpTransport = nodeImage
                }
            },
        )

        repository.connectNodeImage(expectedUid = 42L)

        assertEquals(oldKey, refusingSettings.config(ImageHostProvider.NODE_IMAGE).first().token)
        assertEquals(ImageHostProvider.SMMS, refusingSettings.selected.first())
    }
}

private class ScriptedTransport(
    private val answer: suspend (HttpRequest) -> HttpResponse,
) : HttpTransport {
    val requests = mutableListOf<HttpRequest>()

    override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
        requests += request
        return answer(request)
    }
}
