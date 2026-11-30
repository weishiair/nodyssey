package io.github.nodyssey.data.imagehost

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NodeImageAuthCookieJarTest {
    @Test
    fun `stores and replays cookies strictly for https api nodeimage host and clears on close`() {
        val jar = NodeImageAuthCookieJar()
        val apiUrl = "https://api.nodeimage.com/api/auth/verify".toHttpUrl()
        val statusUrl = "https://api.nodeimage.com/api/user/status".toHttpUrl()
        val otherUrl = "https://www.nodeseek.com/api/cAuth".toHttpUrl()
        val httpApiUrl = "http://api.nodeimage.com/api/user/status".toHttpUrl()

        val sessionCookie = Cookie.parse(apiUrl, "ni_session=abc123; Path=/; HttpOnly; Secure")!!
        val foreignCookie = Cookie.parse(otherUrl, "forum_session=secret; Path=/")!!

        jar.saveFromResponse(apiUrl, listOf(sessionCookie))
        jar.saveFromResponse(otherUrl, listOf(foreignCookie))

        assertEquals(listOf("ni_session" to "abc123"), jar.loadForRequest(statusUrl).map { it.name to it.value })
        assertTrue(jar.loadForRequest(otherUrl).isEmpty())
        assertTrue(jar.loadForRequest(httpApiUrl).isEmpty())

        jar.clear()
        assertTrue(jar.loadForRequest(statusUrl).isEmpty())
    }
}
