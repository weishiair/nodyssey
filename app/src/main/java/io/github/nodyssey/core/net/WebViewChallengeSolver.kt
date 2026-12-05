package io.github.nodyssey.core.net

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.nodyssey.core.NodeSeekSite
import io.github.plaza.core.net.ChallengeSolution
import io.github.plaza.core.net.ChallengeSolver
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.PageMarkers
import io.github.plaza.core.net.WebViewRequestRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID
import kotlin.coroutines.resume

/**
 * [ChallengeSolver] on a WebView that is never attached to a window.
 *
 * It shares everything with the visible one that matters: the process's `CookieManager`, the default
 * UA, the proxy `ProxyController` applied, and the WebView profile the site's Service Worker — its
 * "network manager", which signs every request a page of the site sends — is registered in and
 * persists in. It loads only addresses on the site's own hosts and polls the document until it
 * carries the usable-page markers. Asked to fetch, it waits for that worker to control the page and
 * calls `fetch()` from inside it, so the request is signed the way the site expects, and hands the
 * raw answer back; the rendered DOM is not used, because the page has been hydrated by then.
 *
 * The view is kept for [WARM_MILLIS] after its last use, so a run of reads behind the site's check
 * costs one page load rather than one each. Calls are serialised; each runs on the main thread.
 */
class WebViewChallengeSolver(
    private val context: Context,
    private val markers: PageMarkers,
) : ChallengeSolver {
    private val mutex = Mutex()
    private val main = Handler(Looper.getMainLooper())
    private var warm: WebView? = null
    private var warmSession: WebViewRequestRoute.Session? = null
    private var warmReady = false
    private var pending: Pending? = null
    private val retire = Runnable { dropWarm() }

    private class Pending(val token: String, val url: String, val finish: (ChallengeSolution) -> Unit)

    override suspend fun solve(request: HttpRequest, fetch: Boolean): ChallengeSolution {
        if (!NodeSeekSite.isTrustedWebViewUrl(request.url)) return ChallengeSolution.NotSolved
        return mutex.withLock { withContext(Dispatchers.Main.immediate) { run(request.url, request.headers, fetch) } }
    }

    private suspend fun run(url: String, headers: Map<String, String>, fetch: Boolean): ChallengeSolution = suspendCancellableCoroutine { continuation ->
        main.removeCallbacks(retire)
        val startedAt = SystemClock.elapsedRealtime()
        var settled = false
        var committed = false
        var usableSince = 0L
        val token = UUID.randomUUID().toString()

        fun finish(result: ChallengeSolution) {
            if (settled) return
            settled = true
            pending = null
            CookieManager.getInstance().flush()
            if (result == ChallengeSolution.Unreachable) dropWarm() else main.postDelayed(retire, WARM_MILLIS)
            if (continuation.isActive) continuation.resume(result)
        }
        continuation.invokeOnCancellation { main.post { finish(ChallengeSolution.NotSolved) } }

        val view = warm ?: runCatching { create() }.getOrNull() ?: return@suspendCancellableCoroutine finish(ChallengeSolution.NotSolved)
        pending = Pending(token, url, ::finish)
        main.postDelayed({ finish(if (committed || warmReady) ChallengeSolution.NotSolved else ChallengeSolution.Unreachable) }, DEADLINE_MILLIS)

        fun poll() {
            if (settled) return
            view.evaluateJavascript(STATE_SCRIPT) { raw ->
                if (settled) return@evaluateJavascript
                val state = runCatching { JSONObject(JSONObject("{\"v\":$raw}").optString("v")) }.getOrNull()
                val html = state?.optString("h").orEmpty()
                if (html.contains("<body") && html.length > EMPTY_PAGE_CHARS) committed = true
                val usable = markers.usablePage.any(html::contains)
                val controlled = state?.optBoolean("c") == true
                val now = SystemClock.elapsedRealtime()
                if (usable && usableSince == 0L) usableSince = now
                when {
                    !usable -> main.postDelayed(::poll, POLL_MILLIS)

                    !fetch -> {
                        // Usable is enough to reuse; the worker only shortens the wait before a fetch.
                        warmReady = true
                        finish(ChallengeSolution.Solved(null))
                    }

                    controlled || now - usableSince > WORKER_GRACE_MILLIS -> {
                        warmReady = true
                        view.evaluateJavascript(fetchScript(url, headers, token), null)
                    }

                    else -> main.postDelayed(::poll, POLL_MILLIS)
                }
            }
        }

        if (fetch && warmReady) {
            // The warm page is already the site's and under its worker: no reload needed.
            view.evaluateJavascript(fetchScript(url, headers, token), null)
        } else {
            warmReady = false
            // A fetch needs a page of the site, not this address: an API answer never turns usable,
            // and the front page, loaded once, then serves every read that follows.
            view.loadUrl(if (fetch) NodeSeekSite.BASE_URL + "/" else url)
            main.postDelayed(::poll, POLL_MILLIS)
        }
        if (SystemClock.elapsedRealtime() - startedAt > DEADLINE_MILLIS) finish(ChallengeSolution.NotSolved)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun create(): WebView = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkImage = true
        CookieManager.getInstance().setAcceptCookie(true)
        // Every frame sees this object; only the page's own top frame ever holds a call's token.
        addJavascriptInterface(Bridge(), BRIDGE)
        WebViewRequestRoute.hookServiceWorkers()
        val session = WebViewRequestRoute.prepare(this)
        warmSession = session
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                session.intercept(request)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !NodeSeekSite.isTrustedWebViewUrl(request.url.toString())

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && error.errorCode in UNREACHABLE_ERRORS) {
                    main.post { pending?.finish?.invoke(ChallengeSolution.Unreachable) }
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                main.post {
                    if (warm === view) {
                        warm = null
                        warmSession = null
                    }
                    session.release()
                    warmReady = false
                    pending?.finish?.invoke(ChallengeSolution.NotSolved)
                    view.destroy()
                }
                return true
            }
        }
        warm = this
    }

    private inner class Bridge {
        @JavascriptInterface
        fun done(token: String, status: Int, finalUrl: String, headers: String, body: String) {
            main.post {
                val call = pending?.takeIf { it.token == token } ?: return@post
                val parsed = runCatching { JSONObject(headers) }.getOrNull()
                val map = parsed?.keys()?.asSequence()?.associate { it.lowercase() to parsed.getString(it) }.orEmpty()
                // A refused fetch means the warm page has lost its standing: reload next time.
                if (status == 403) warmReady = false
                // Where the fetch ended, not where it began: a followed redirect is how @mentions
                // resolve and how a signed-out /search is told from a result page.
                val landed = finalUrl.takeIf { it.isNotBlank() } ?: call.url
                call.finish(ChallengeSolution.Solved(HttpResponse(status, landed, map, body)))
            }
        }

        @JavascriptInterface
        fun failed(token: String) {
            main.post {
                val call = pending?.takeIf { it.token == token } ?: return@post
                warmReady = false
                call.finish(ChallengeSolution.Solved(null))
            }
        }
    }

    /**
     * Before the session changes hands: settle whatever is in flight as not solved and destroy the
     * page, so nothing started under the old account finishes — or writes a cookie — under the new.
     */
    suspend fun stop() = withContext(Dispatchers.Main.immediate) {
        pending?.finish?.invoke(ChallengeSolution.NotSolved)
        dropWarm()
    }

    private fun dropWarm() {
        main.removeCallbacks(retire)
        warmSession?.release()
        warmSession = null
        warm?.let {
            it.stopLoading()
            it.destroy()
        }
        warm = null
        warmReady = false
    }

    private companion object {
        const val DEADLINE_MILLIS = 20_000L
        const val POLL_MILLIS = 500L

        /** How long a usable page may go without its worker before fetching anyway. */
        const val WORKER_GRACE_MILLIS = 4_000L
        const val WARM_MILLIS = 5 * 60_000L
        const val EMPTY_PAGE_CHARS = 200
        const val BRIDGE = "NodysseyChallenge"

        val UNREACHABLE_ERRORS = setOf(
            WebViewClient.ERROR_HOST_LOOKUP,
            WebViewClient.ERROR_CONNECT,
            WebViewClient.ERROR_TIMEOUT,
            WebViewClient.ERROR_FAILED_SSL_HANDSHAKE,
            WebViewClient.ERROR_IO,
        )

        const val STATE_SCRIPT = "JSON.stringify({h: document.documentElement ? document.documentElement.outerHTML : '', " +
            "c: !!(navigator.serviceWorker && navigator.serviceWorker.controller)})"

        /** What a page may not set on a `fetch()`, or the browser sets better itself. */
        private val UNSENDABLE = setOf("cookie", "host", "user-agent", "accept-encoding", "content-length", "connection", "referer", "origin")

        /** The request's own headers ride along — `x-dynamic-sign`, `X-Requested-With`, `Accept`. */
        fun fetchScript(url: String, headers: Map<String, String>, token: String): String {
            val sendable = JSONObject(
                headers.filterKeys { name ->
                    val lower = name.lowercase()
                    lower !in UNSENDABLE && !lower.startsWith("sec-") && !lower.startsWith("proxy-")
                },
            )
            return """
            (function (t) {
              fetch(${JSONObject.quote(url)}, {credentials: 'include', cache: 'no-store', headers: $sendable})
                .then(function (r) {
                  var h = {}; r.headers.forEach(function (v, k) { h[k] = v; });
                  return r.text().then(function (b) { $BRIDGE.done(t, r.status, r.url, JSON.stringify(h), b); });
                })
                .catch(function () { $BRIDGE.failed(t); });
            })(${JSONObject.quote(token)});
            """.trimIndent()
        }
    }
}
