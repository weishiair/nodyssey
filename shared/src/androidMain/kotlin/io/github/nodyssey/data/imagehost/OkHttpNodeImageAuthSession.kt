package io.github.nodyssey.data.imagehost

import io.github.nodyssey.core.NodeImageSite
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.OkHttpTransport
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Ephemeral OkHttp session for one NodeImage cAuth exchange.
 *
 * Shares the base client's DNS, proxy, UA and connection pool while installing a fresh in-memory
 * cookie jar restricted strictly to `https://api.nodeimage.com` and disabling all redirects and
 * automatic retries.
 */
fun createOkHttpNodeImageAuthSession(baseClient: OkHttpClient): NodeImageAuthSession {
    val cookieJar = NodeImageAuthCookieJar()
    val client = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .cookieJar(cookieJar)
        .build()
    return object : NodeImageAuthSession {
        override val http: HttpTransport = OkHttpTransport(client)

        override fun close() {
            cookieJar.clear()
        }
    }
}

internal class NodeImageAuthCookieJar : CookieJar {
    private val cookies = linkedMapOf<CookieKey, Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!url.isHttps || !url.host.equals(NodeImageSite.API_HOST, ignoreCase = true)) return
        val now = System.currentTimeMillis()
        for (cookie in cookies) {
            val key = CookieKey(cookie.name, cookie.domain, cookie.path)
            if (cookie.expiresAt <= now || cookie.value.isEmpty()) {
                this.cookies.remove(key)
            } else {
                this.cookies[key] = cookie
            }
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!url.isHttps || !url.host.equals(NodeImageSite.API_HOST, ignoreCase = true)) return emptyList()
        val now = System.currentTimeMillis()
        val iterator = cookies.entries.iterator()
        val matching = mutableListOf<Cookie>()
        while (iterator.hasNext()) {
            val cookie = iterator.next().value
            if (cookie.expiresAt <= now) {
                iterator.remove()
            } else if (cookie.matches(url)) {
                matching += cookie
            }
        }
        return matching
    }

    @Synchronized
    fun clear() {
        cookies.clear()
    }

    private data class CookieKey(val name: String, val domain: String, val path: String)
}
