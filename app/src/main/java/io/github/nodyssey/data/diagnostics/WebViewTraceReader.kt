package io.github.nodyssey.data.diagnostics

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.nodyssey.ui.login.WebViewNetworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

/**
 * The web-view half of 出口对比 — the forum's `/cdn-cgi/trace` read inside a real [WebView], so the
 * answer describes the same Chromium the app's escape hatch passes its checks with.
 *
 * An off-screen WebView rather than the sign-in screen's: nothing here is interactive, and drawing
 * it would only put a blank page in front of the diagnostics screen. Everything happens on the main
 * thread because everything about a WebView has to, and the instance is destroyed there on every
 * way out — an undestroyed WebView holds its whole rendering stack.
 */
internal class WebViewTraceReader(
    private val context: Context,
    private val networkState: () -> StateFlow<WebViewNetworkState>,
) {

    /**
     * Reads [url] over the same route as the in-app browser. Reapplying the proxy cancels the current
     * read, and the wait for the new route shares the read's deadline.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun read(url: String): EgressRead =
        withTimeoutOrNull(TIMEOUT_MILLIS) {
            withContext(Dispatchers.Main.immediate) {
                networkState().transformLatest { state ->
                    when (state) {
                        WebViewNetworkState.Applying -> Unit
                        WebViewNetworkState.Ready -> emit(readOnMain(url))
                        WebViewNetworkState.Unavailable -> emit(EgressRead.Failed(EgressFailure.UNAVAILABLE))
                    }
                }.first()
            }
        } ?: EgressRead.Failed(EgressFailure.TIMEOUT)

    private suspend fun readOnMain(url: String): EgressRead =
        suspendCancellableCoroutine { continuation ->
            var webView: WebView? = null
            var settled = false

            fun finish(result: EgressRead, rendererGone: Boolean = false) {
                if (settled) return
                settled = true
                webView?.let { view ->
                    if (!rendererGone) view.stopLoading()
                    view.destroy()
                }
                webView = null
                if (continuation.isActive) continuation.resume(result)
            }

            try {
                @SuppressLint("SetJavaScriptEnabled")
                WebView(context.applicationContext).also { webView = it }.apply {
                    settings.javaScriptEnabled = true
                    // A trace served out of a cache describes nothing about the network it never
                    // touched — same rule the probes force.
                    settings.cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
                    // The read is one address and nothing else: no files, no content providers.
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                            finish(EgressRead.Failed(EgressFailure.UNAVAILABLE), rendererGone = true)
                            return true
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            // Nothing leaves the address the read asked for: a redirect or a script
                            // navigating elsewhere is not a trace, whatever it renders.
                            if (!isTraceNavigation(url, request.url.toString()) && request.isForMainFrame) {
                                finish(EgressRead.Failed(EgressFailure.UNREADABLE))
                            }
                            return true
                        }

                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                            // Every other resource — a tracker pixel, a script the check page pulls
                            // in — is blocked rather than followed off-site. Never finish here:
                            // this callback runs on a background thread.
                            if (!isTraceNavigation(url, request.url.toString())) {
                                return WebResourceResponse("text/plain", "UTF-8", ByteArrayInputStream(ByteArray(0)))
                            }
                            return null
                        }

                        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                            if (request.isForMainFrame) {
                                finish(EgressRead.Failed(EgressFailure.HTTP, errorResponse.statusCode))
                            }
                        }

                        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                            if (request.isForMainFrame) finish(EgressRead.Failed(EgressFailure.NETWORK))
                        }

                        override fun onPageFinished(view: WebView, finishedUrl: String) {
                            if (settled) return
                            if (!isTraceNavigation(url, finishedUrl)) {
                                finish(EgressRead.Failed(EgressFailure.UNREADABLE))
                                return
                            }
                            view.evaluateJavascript(BODY_READ_SCRIPT) { raw ->
                                val text = decodeJavascriptString(raw)
                                if (text == null) {
                                    finish(EgressRead.Failed(EgressFailure.UNREADABLE))
                                } else {
                                    finish(EgressRead.Body(text))
                                }
                            }
                        }
                    }
                    loadUrl(url)
                }
            } catch (exception: Exception) {
                // A device with no usable WebView at all — the read cannot happen here, which is a
                // different answer from the read failing.
                finish(EgressRead.Failed(EgressFailure.UNAVAILABLE))
            }

            continuation.invokeOnCancellation {
                // Cancellation resumes on the cancelling thread, but the teardown is the WebView's
                // own and belongs on main with everything else about it.
                CoroutineScope(Dispatchers.Main.immediate).launch {
                    if (settled) return@launch
                    settled = true
                    webView?.let { view ->
                        view.stopLoading()
                        view.destroy()
                    }
                    webView = null
                }
            }
        }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
        const val BODY_READ_SCRIPT = "document.body ? document.body.innerText : ''"
    }
}

/**
 * Decodes the JSON string literal `evaluateJavascript` hands back.
 *
 * The callback's argument is the result *as a JavaScript literal* — the text wrapped in quotes with
 * every control character escaped — so what arrives is not the body but an encoding of it. `"null"`
 * is what a missing result comes back as.
 */
internal fun decodeJavascriptString(raw: String?): String? {
    if (raw == null || raw == "null") return null
    if (raw.length < 2 || raw.first() != '"' || raw.last() != '"') return raw
    val out = StringBuilder()
    var index = 1
    val end = raw.length - 1
    while (index < end) {
        val char = raw[index]
        if (char != '\\') {
            out.append(char)
            index++
            continue
        }
        if (index + 1 >= end) return null
        when (val escaped = raw[index + 1]) {
            'n' -> out.append('\n')

            'r' -> out.append('\r')

            't' -> out.append('\t')

            'b' -> out.append('\b')

            'f' -> out.append('\u000C')

            '"', '\\', '/' -> out.append(escaped)

            'u' -> {
                if (index + 5 >= end + 1) return null
                val hex = raw.substring(index + 2, (index + 6).coerceAtMost(raw.length))
                val code = hex.toIntOrNull(16) ?: return null
                out.append(code.toChar())
                index += 4
            }

            else -> out.append(escaped)
        }
        index += 2
    }
    return out.toString()
}
