package io.github.nodyssey.core.net

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import io.github.nodyssey.core.NodeSeekSite
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * [io.github.plaza.core.net.WebViewRequestRoute]'s interceptor: the forum's `GET`s from the visible
 * web views, pages and the site's Service Worker alike, sent on [client] — the forum's DNS, ECH,
 * jar, pool and proxy, but none of its failure records, which belong to the app's own reads — while
 * [active] says 加密 DNS is in force.
 *
 * What the web view put on the request is kept, the worker's `refract-*` signature among it, except
 * what the client owns (its encodings, which it then decodes) and the
 * conditional headers, whose `304` no `WebResourceResponse` can carry. [client] must not follow
 * redirects: a page's is answered with a document that moves the page itself, and anything else's
 * is handed back to the web view — a worker fetching with `redirect: "manual"` has to see the 3xx,
 * and only the web view can show it one. `POST`s, `/cdn-cgi/` and other hosts never come here; see
 * [io.github.plaza.core.net.WebViewRequestRoute] for what that leaves on the system DNS.
 */
// WrongConstant only: androidx.webkit 1.18.0 leaves COOKIE_INTERCEPT out of the constants it lists
// for isFeatureSupported, though its own documentation names that very check before every use.
@SuppressLint("WrongConstant")
class WebViewDohRoute(
    /** Must carry no cookie jar: the web view decides which cookies go, as it would on its own route. */
    private val client: OkHttpClient,
    /**
     * Whether the web view hands each request the exact `Cookie` header it chose for it — SameSite,
     * partitions, a fetch's credentials mode ([WebViewFeature.COOKIE_INTERCEPT]). Without it nothing
     * is forwarded: no other source knows which cookies this one request should carry, so the web
     * view keeps it.
     */
    private val cookieIntercept: () -> Boolean = { WebViewFeature.isFeatureSupported(WebViewFeature.COOKIE_INTERCEPT) },
    /**
     * Writes an answer's non-partitioned `Set-Cookie` values into the web view's store and calls
     * `done` once the store has confirmed every one — see [commitToWebView]. Confirmed rather than
     * handed back with the answer: the web view applies a handed-back cookie after [intercept]
     * returns and never says when, and [stop] has to know. Any response carrying a `Partitioned`
     * cookie is handed back to the web view instead, because [CookieManager] has no partition key.
     */
    private val writeCookies: (url: String, cookies: List<String>, done: () -> Unit) -> Unit = ::commitToWebView,
    /**
     * Reads the live cookie header stored in the web view for [url], or `null` when the store is
     * unreachable. An empty string means the store currently holds no cookies for [url] (signed out),
     * so a delayed request carrying an old session cookie is still recognized as stale.
     */
    private val readCookies: (url: String) -> String? = ::readFromWebView,
    private val sessionCookieNames: Set<String> = SESSION_COOKIE_NAMES,
    /**
     * An account change is under way: refuse the site's requests with an empty error response
     * instead of returning null, because null would hand them back to Chromium's own network stack
     * during the switch.
     */
    private val paused: () -> Boolean = { false },
    /** 加密 DNS in force — see [stop]. */
    private val active: () -> Boolean,
) {
    private val inFlight = AtomicInteger()
    private val generation = AtomicInteger()

    /** Cookie writes begun and not yet confirmed by the store; [stop] waits for none. */
    private val unconfirmed = AtomicInteger()

    /** [paused], [active], open views and registration in one step, against [invalidate] / [stop]. */
    private val gate = Any()

    /** Open WebViews registered under the current [generation]; Service Worker traffic requires at least one. */
    private var openViewsGeneration = INVALID_GENERATION
    private var openViews = 0

    @Volatile
    private var workerCookies = false

    /** JVM tests have no WebView to switch the worker's cookie interception on in [prepare]. */
    internal fun workerCookiesForTest() {
        workerCookies = true
    }

    /** On every web view this route serves, before its first load — and once for the site's worker. */
    fun prepare(view: WebView) {
        if (!cookieIntercept() || !WebViewFeature.isFeatureSupported(WebViewFeature.COOKIE_INTERCEPT)) return
        WebSettingsCompat.setCookiesIncludedInShouldInterceptRequest(view.settings, true)
        if (!workerCookies && WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE)) {
            workerCookies = runCatching {
                ServiceWorkerControllerCompat.getInstance().serviceWorkerWebSettings.setIncludeCookiesOnShouldInterceptRequestEnabled(true)
            }.isSuccess
        }
    }

    /** Prepares [view] and binds it to the current generation so delayed requests expire on account switch. */
    fun open(view: WebView): Int {
        prepare(view)
        return openSession()
    }

    internal fun openSession(): Int = synchronized(gate) {
        if (paused()) return INVALID_GENERATION
        val current = generation.get()
        if (openViewsGeneration != current) {
            openViewsGeneration = current
            openViews = 0
        }
        openViews++
        current
    }

    /** Releases one WebView opened under [sessionGeneration]. */
    fun close(sessionGeneration: Int) {
        if (sessionGeneration < 0) return
        synchronized(gate) {
            if (openViewsGeneration == sessionGeneration && openViews > 0) openViews--
        }
    }

    fun intercept(
        request: WebResourceRequest,
        fromWorker: Boolean = false,
        sessionGeneration: Int? = null,
    ): WebResourceResponse? {
        val url = request.url.toString()
        if (!NodeSeekSite.isTrustedWebViewUrl(url)) return null
        val checkedAt = generation.get()
        val requestSessionCookies = extractSessionCookies(request.requestHeaders)
        val staleCookie = requestSessionCookies.isNotEmpty() && isStaleSessionCookie(url, requestSessionCookies)
        // Cloudflare's own machinery — its challenge, the trace 出口对比 reads — stays on the web
        // view's route, as the site's worker leaves it: a challenge split across two routes is one
        // that fails. Requests without WebView-selected cookies stay with the web view too.
        val canForward = request.method == "GET" &&
            !request.url.path.orEmpty().startsWith("/cdn-cgi/") &&
            cookieIntercept() &&
            (!fromWorker || workerCookies)
        // Checked and counted together: a request that saw the gate open is already counted when
        // [invalidate] or [stop] turns the generation, so [stop] waits for it; while an account
        // change is paused, or when a delayed request comes from an older generation / stale cookie
        // / closed-WebView Service Worker, it is aborted rather than handed back to the web view.
        val started = synchronized(gate) {
            val current = generation.get()
            if (paused() || staleCookie || current != checkedAt) return aborted()
            if (fromWorker) {
                if (openViewsGeneration != current || openViews <= 0) return aborted()
            } else if (sessionGeneration != null && sessionGeneration != current) {
                return aborted()
            }
            if (!canForward || !active()) return null
            inFlight.incrementAndGet()
            current
        }
        try {
            val outgoing = Request.Builder().url(url).apply {
                request.requestHeaders.forEach { (name, value) -> if (name.lowercase() !in DROPPED_REQUEST) header(name, value) }
            }.build()
            val response = runCatching { client.newCall(outgoing).execute() }.getOrNull()
                ?: return fallback(started)
            if (isStopped(started)) {
                response.close()
                return aborted()
            }
            val cookies = response.headers("Set-Cookie")
            // CookieManager.setCookie carries no request partition key; hand the request back to
            // the web view so partitioned cookies are stored in the original request's context —
            // unless an account change has started, in which case abort instead of letting the web
            // view re-issue the request across the switch.
            if (hasPartitionedCookie(cookies)) {
                response.close()
                return fallback(started)
            }
            val result = answer(response, request.isForMainFrame)
                ?: return fallback(started)
            // A worker request that carried no session cookie cannot be tied to any account: the
            // process-wide worker may have queued it before an account change. Its answer may not
            // write the shared session, so its account cookies are dropped and the rest kept.
            val writable = if (fromWorker && requestSessionCookies.isEmpty()) {
                cookies.filterNot { setCookieName(it) in sessionCookieNames }
            } else {
                cookies
            }
            // Before the answer goes back, as the web view's own stack would: whatever the page
            // loads next has to carry what this answer set.
            if (!commit(response.request.url.toString(), writable, started)) {
                runCatching { result.data?.close() }
                return aborted()
            }
            return result
        } finally {
            inFlight.decrementAndGet()
        }
    }

    /**
     * Turns the generation ahead of cancelling in-flight calls, so any call cancelled during an
     * account change sees the stop and aborts rather than falling back to the web view's network.
     */
    fun invalidate() {
        synchronized(gate) {
            generation.incrementAndGet()
            openViews = 0
            openViewsGeneration = INVALID_GENERATION
        }
    }

    /**
     * Before the session changes hands: nothing that started under the old account may set a cookie
     * under the new or fall back to the web view's own network stack. Turns the generation, so an
     * answer still out aborts without writing cookies, and returns once every answer in hand has
     * finished and every cookie write begun has been confirmed by the store; [paused] stays true
     * for the change itself, so nothing new starts or falls back until it is over. Throws
     * [kotlinx.coroutines.TimeoutCancellationException] if anything remains unconfirmed after
     * [timeoutMillis], aborting the account change instead of letting it replace cookies underneath.
     */
    suspend fun stop(timeoutMillis: Long = STOP_WAIT_MILLIS) {
        invalidate()
        withTimeout(timeoutMillis) { while (inFlight.get() > 0 || unconfirmed.get() > 0) delay(20) }
    }

    private fun isStopped(started: Int): Boolean = synchronized(gate) { paused() || generation.get() != started }

    private fun fallback(started: Int): WebResourceResponse? = if (isStopped(started)) aborted() else null

    private fun extractSessionCookies(headers: Map<String, String>): Map<String, Set<String>> {
        val raw = headers.entries.firstOrNull { (name, _) -> name.equals("Cookie", ignoreCase = true) }?.value
        if (raw.isNullOrBlank()) return emptyMap()
        return parseCookies(raw).filterKeys { it in sessionCookieNames }
    }

    private fun isStaleSessionCookie(url: String, requestSessionCookies: Map<String, Set<String>>): Boolean {
        val currentRaw = readCookies(url) ?: return false
        val current = parseCookies(currentRaw)
        return requestSessionCookies.any { (name, values) ->
            val live = current[name] ?: return@any true
            values.any { it !in live }
        }
    }

    private fun commit(url: String, cookies: List<String>, started: Int): Boolean {
        if (cookies.isEmpty()) return !isStopped(started)
        // Counted in the same step as the generation check, so [stop] either sees the write or the
        // write sees [stop]'s turn and never starts.
        val begun = synchronized(gate) {
            (!paused() && generation.get() == started).also { if (it) unconfirmed.incrementAndGet() }
        }
        if (!begun) return false
        val written = CountDownLatch(1)
        val confirmed = AtomicBoolean(false)
        val done = {
            if (confirmed.compareAndSet(false, true)) {
                unconfirmed.decrementAndGet()
                written.countDown()
            }
        }
        if (runCatching { writeCookies(url, cookies, done) }.isFailure) done()
        try {
            written.await(COMMIT_WAIT_MILLIS, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return true
    }

    private fun answer(response: Response, page: Boolean): WebResourceResponse? {
        if (response.code in 300..399) {
            val target = response.header("Location")?.let { response.request.url.resolve(it)?.toString() }
            response.close()
            if (!page || target == null) return null
            val html = "<!DOCTYPE html><script>location.replace(${JSONObject.quote(target)})</script>"
            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(html.toByteArray()))
        }
        val type = response.body.contentType()
        val headers = response.headers.names()
            .filter { it.lowercase() !in DROPPED_RESPONSE }
            .associateWith { name -> response.headers(name).joinToString(", ") }
        // 204 / 205 carry no body by definition; hand the web view an empty one and free the call.
        val body = if (response.code == 204 || response.code == 205) {
            response.close()
            ByteArrayInputStream(ByteArray(0))
        } else {
            response.body.byteStream()
        }
        return WebResourceResponse(
            type?.let { "${it.type}/${it.subtype}" } ?: "application/octet-stream",
            type?.charset()?.name(),
            response.code,
            response.message.ifEmpty { "OK" },
            headers,
            body,
        )
    }

    private companion object {
        const val INVALID_GENERATION = -1
        const val STOP_WAIT_MILLIS = 10_000L

        /** How long an answer waits for its cookies to be confirmed before it goes back regardless. */
        const val COMMIT_WAIT_MILLIS = 2_000L

        val SESSION_COOKIE_NAMES = NodeSeekSite.CONFIG.sessionCookieNames.toSet() + setOf("pjwt", "smac")

        /** The client's own encodings, and the validators whose 304 cannot be handed over. */
        val DROPPED_REQUEST = setOf(
            "accept-encoding",
            "host",
            "connection",
            "if-none-match",
            "if-modified-since",
            "if-match",
            "if-unmodified-since",
            "if-range",
        )

        /** Describe the wire, not the decoded body handed over; the cookies were written before it. */
        val DROPPED_RESPONSE = setOf("content-encoding", "content-length", "transfer-encoding", "set-cookie")

        fun aborted(): WebResourceResponse = WebResourceResponse(
            "text/plain",
            "utf-8",
            503,
            "Account Changing",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )

        fun hasPartitionedCookie(cookies: List<String>): Boolean = cookies.any { header ->
            header.split(';').drop(1).any { attr -> attr.substringBefore('=').trim().equals("Partitioned", ignoreCase = true) }
        }

        fun setCookieName(header: String): String = header.substringBefore(';').substringBefore('=').trim()

        fun parseCookies(header: String?): Map<String, Set<String>> {
            if (header.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, MutableSet<String>>()
            header.split(';').forEach { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val name = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (value.isNotEmpty()) result.getOrPut(name) { LinkedHashSet() }.add(value)
                }
            }
            return result
        }

        fun readFromWebView(url: String): String? =
            runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrNull()

        /**
         * On the main thread, because the store calls back only on a thread with a looper and a web
         * view's request thread has none; `done` once the last write has called back — or at once, if
         * the store cannot be reached, so nothing waits on a write that never began.
         */
        fun commitToWebView(url: String, cookies: List<String>, done: () -> Unit) {
            val posted = Handler(Looper.getMainLooper()).post {
                val store = runCatching { CookieManager.getInstance() }.getOrNull()
                if (store == null) {
                    done()
                    return@post
                }
                val left = AtomicInteger(cookies.size)
                cookies.forEach { cookie ->
                    val issued = runCatching {
                        store.setCookie(url, cookie) { if (left.decrementAndGet() == 0) done() }
                    }.isSuccess
                    if (!issued && left.decrementAndGet() == 0) done()
                }
            }
            if (!posted) done()
        }
    }
}
