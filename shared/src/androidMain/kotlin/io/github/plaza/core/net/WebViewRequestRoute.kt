package io.github.plaza.core.net

import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView

/**
 * Lets the app carry a web view's own requests on the app's network route.
 *
 * A web view resolves through the platform's DNS and offers ECH only when that DNS hands it an HTTPS
 * record, so on a network whose resolver lies about the forum it never reaches the site — while the
 * app's own stack, on 加密 DNS and ECH, does. The shell sets [interceptor] to send the forum's `GET`s
 * through that stack instead; every visible web view of the forum asks it from
 * `shouldInterceptRequest`, and [hookServiceWorkers] asks it for the requests the site's Service
 * Worker sends, which are the ones that worker has signed. A null answer leaves the request to the
 * web view, as before.
 *
 * Not everything can come this way. `shouldInterceptRequest` never sees a request body, so every
 * `POST` — signing in, replying, the worker's own `POST /edge-cgi/refract-challenge` — still leaves on
 * the web view's own DNS, as do Cloudflare's `/cdn-cgi/` and every third-party host the page loads.
 * On a network whose DNS lies about the forum those still fail; the page's own stall notice says so.
 */
object WebViewRequestRoute {
    const val UNBOUND_GENERATION = -1

    /**
     * Per-WebView route handle created by [prepare] and released when that WebView is torn down.
     * Binds every intercepted request from that view to the session generation active when it was
     * opened, so delayed requests arriving after an account change cannot pass under the new one.
     */
    class Session internal constructor(
        private val owner: Any?,
        private val generation: Int,
        private val onRelease: (() -> Unit)?,
    ) {
        @Volatile
        private var released = false

        fun intercept(request: WebResourceRequest?): WebResourceResponse? =
            request?.let { interceptForView(it, owner, if (released) UNBOUND_GENERATION else generation) }

        @Synchronized
        fun release() {
            if (released) return
            released = true
            onRelease?.invoke()
        }
    }

    private class Binding(
        val owner: Any,
        val open: (WebView) -> Int,
        val close: (Int) -> Unit,
        val intercept: (request: WebResourceRequest, fromWorker: Boolean, sessionGeneration: Int?) -> WebResourceResponse?,
    )

    @Volatile
    private var binding: Binding? = null

    private var serviceWorkersHooked = false

    /** Kept across container swaps: a web view's settings outlive the container that prepared them. */
    @Volatile
    private var preparer: ((WebView) -> Unit)? = null

    /** One container at a time: a rebuilt one replaces the last, whose client must not linger here. */
    fun bind(
        owner: Any,
        prepare: (WebView) -> Unit,
        open: (WebView) -> Int = { view ->
            prepare(view)
            UNBOUND_GENERATION
        },
        close: (Int) -> Unit = {},
        interceptor: (request: WebResourceRequest, fromWorker: Boolean, sessionGeneration: Int?) -> WebResourceResponse?,
    ) {
        preparer = prepare
        binding = Binding(owner, open, close, interceptor)
    }

    /** On every web view of the forum, on the main thread, before it loads anything. */
    fun prepare(view: WebView): Session {
        val current = binding
        if (current == null) {
            preparer?.invoke(view)
            return Session(owner = null, generation = UNBOUND_GENERATION, onRelease = null)
        }
        val gen = current.open(view)
        return Session(owner = current.owner, generation = gen, onRelease = { current.close(gen) })
    }

    /** Only the container that bound clears it — a late shutdown must not unbind its successor. */
    @Synchronized
    fun unbind(owner: Any) {
        if (binding?.owner === owner) binding = null
    }

    private fun interceptForView(request: WebResourceRequest, sessionOwner: Any?, sessionGeneration: Int): WebResourceResponse? {
        val current = binding ?: return null
        val effectiveGeneration = if (sessionOwner === current.owner) sessionGeneration else UNBOUND_GENERATION
        return current.intercept(request, false, effectiveGeneration)
    }

    fun intercept(request: WebResourceRequest?, fromWorker: Boolean = false): WebResourceResponse? =
        request?.let { binding?.intercept?.invoke(it, fromWorker, null) }

    /** Once per process, on the main thread, before the first page of the site loads. */
    fun hookServiceWorkers() {
        if (serviceWorkersHooked) return
        serviceWorkersHooked = true
        runCatching {
            ServiceWorkerController.getInstance().setServiceWorkerClient(
                object : ServiceWorkerClient() {
                    override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? = intercept(request, fromWorker = true)
                },
            )
        }
    }
}
