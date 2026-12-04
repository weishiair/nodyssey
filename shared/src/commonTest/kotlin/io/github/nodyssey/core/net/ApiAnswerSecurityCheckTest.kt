package io.github.nodyssey.core.net

import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ApiAnswerSecurityCheckTest {
    private val path = "/api/vote/info/1"
    private val url = "https://www.nodeseek.com/api/vote/info/1"
    private val blank = "<!DOCTYPE html><html><body><div id=\"app\"></div></body></html>"

    @Test
    fun `the wordless edge page on an api call is the site's check`() {
        val response = HttpResponse(403, url, mapOf("server" to "cloudflare", "server-timing" to "cfEdge;dur=372,cfOrigin;dur=0"), blank)
        assertEquals(SiteError.SecurityCheck(url), assertFailsWith<SiteException> { throwIfChallenge(path, response) }.error)
    }

    @Test
    fun `the captured check page on an api call is the site's check without server timing`() {
        val body = "<!DOCTYPE html><html><head><title>NodeSeek</title></head><body><p>security check</p></body></html>"
        val response = HttpResponse(403, url, emptyMap(), body)
        assertEquals(SiteError.SecurityCheck(url), assertFailsWith<SiteException> { throwIfChallenge(path, response) }.error)
    }

    @Test
    fun `a short 403 from the origin is left to the status handling`() {
        throwIfChallenge(path, HttpResponse(403, url, mapOf("server" to "cloudflare", "server-timing" to "cfOrigin;dur=120"), blank))
    }
}
