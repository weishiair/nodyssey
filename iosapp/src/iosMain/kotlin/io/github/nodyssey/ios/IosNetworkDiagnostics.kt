@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nodyssey.ios

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.diagnostics.CLOUDFLARE_TRACE_PATH
import io.github.nodyssey.data.diagnostics.DeviceIdentity
import io.github.nodyssey.data.diagnostics.EgressComparison
import io.github.nodyssey.data.diagnostics.EgressFailure
import io.github.nodyssey.data.diagnostics.EgressRead
import io.github.nodyssey.data.diagnostics.ForumRequestKind
import io.github.nodyssey.data.diagnostics.ForumResponseDiagnostics
import io.github.nodyssey.data.diagnostics.NetworkDiagnostics
import io.github.nodyssey.data.diagnostics.NetworkEnvironment
import io.github.nodyssey.data.diagnostics.NetworkTransport
import io.github.nodyssey.data.diagnostics.PostResponseDiagnostic
import io.github.nodyssey.data.diagnostics.ProbeResult
import io.github.nodyssey.data.diagnostics.ProbeTarget
import io.github.nodyssey.data.diagnostics.ProbeTiming
import io.github.nodyssey.data.diagnostics.ProxySummary
import io.github.nodyssey.data.diagnostics.SessionSummary
import io.github.nodyssey.data.diagnostics.compareEgress
import io.github.nodyssey.data.diagnostics.isTraceNavigation
import io.github.nodyssey.data.dns.DohConfig
import io.github.nodyssey.data.dns.resolvesOverHttps
import io.github.nodyssey.data.proxy.ProxyConfig
import io.github.nodyssey.data.proxy.ProxyConnectionFailure
import io.github.nodyssey.data.proxy.ProxyScope
import io.github.nodyssey.ui.login.trackWebViewInspection
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.TransportFailureCategory
import io.github.plaza.core.net.UserAgent
import io.github.plaza.core.net.WebUrl
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.readValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreGraphics.CGRectZero
import platform.Foundation.NSError
import platform.Foundation.NSHTTPCookie
import platform.Foundation.NSHTTPURLResponse
import platform.Foundation.NSLock
import platform.Foundation.NSURL
import platform.Foundation.NSURLRequest
import platform.Foundation.NSUserDefaults
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_cancel
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_uses_interface_type
import platform.UIKit.UIDevice
import platform.WebKit.WKNavigation
import platform.WebKit.WKNavigationAction
import platform.WebKit.WKNavigationActionPolicy
import platform.WebKit.WKNavigationDelegateProtocol
import platform.WebKit.WKNavigationResponse
import platform.WebKit.WKNavigationResponsePolicy
import platform.WebKit.WKWebView
import platform.WebKit.WKWebViewConfiguration
import platform.WebKit.WKWebsiteDataStore
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create
import kotlin.coroutines.resume
import kotlin.time.TimeSource

internal class IosNetworkDiagnostics(
    private val forum: HttpTransport,
    private val updates: HttpTransport,
    private val userAgent: UserAgent,
    private val updatesUrl: String,
    private val appVersion: String,
    private val proxyConfig: suspend () -> ProxyConfig,
    private val dohConfig: suspend () -> DohConfig,
    private val session: () -> SessionSummary,
    private val failures: IosForumFailureStore,
) : NetworkDiagnostics {
    override suspend fun environment(): NetworkEnvironment {
        val device = UIDevice.currentDevice
        val proxy = proxyConfig().takeIf { it.enabled && it.isUsable }
        val doh = dohConfig()
        val network = withTimeoutOrNull(1_000) { currentNetwork() }
        return NetworkEnvironment(
            device = DeviceIdentity(device.model, "${device.systemName} ${device.systemVersion}"),
            appVersion = appVersion,
            transport = network?.transport ?: NetworkTransport.OTHER,
            vpnActive = null,
            metered = network?.metered,
            proxy = proxy?.let {
                ProxySummary(it.type, it.host.trim().lowercase() in LOOPBACK, it.port, it.scope == ProxyScope.FORUM_ONLY)
            },
            dohServers = if (doh.resolvesOverHttps()) doh.chain else emptyList(),
            customTabsProvider = null,
            defaultBrowser = null,
            session = session().copy(webViewCookieNames = withTimeoutOrNull(1_000) { webViewCookieNames() }),
        )
    }

    override suspend fun probe(target: ProbeTarget): ProbeResult =
        runCatchingExceptCancellation {
            val start = TimeSource.Monotonic.markNow()
            val response = withTimeoutOrNull(25_000) {
                val (client, url) = when (target) {
                    ProbeTarget.FORUM -> forum to "${NodeSeekSite.BASE_URL}/"
                    ProbeTarget.UPDATES -> updates to updatesUrl
                }
                client.execute(HttpRequest(url, headers = mapOf("Cache-Control" to "no-cache")))
            } ?: return ProbeResult.Failed(ProxyConnectionFailure(ProxyConnectionFailure.Kind.TIMEOUT, "Timeout"))
            ProbeResult.Answered(
                response.code,
                ProbeTiming(null, null, null, null, start.elapsedNow().inWholeMilliseconds, response.body.encodeToByteArray().size.toLong()),
            )
        }.getOrElse { failure ->
            val details = (failure as? SiteException)?.diagnostics
            val kind = when (details?.category) {
                TransportFailureCategory.DNS -> ProxyConnectionFailure.Kind.DNS
                TransportFailureCategory.TIMEOUT -> ProxyConnectionFailure.Kind.TIMEOUT
                TransportFailureCategory.CONNECTION -> ProxyConnectionFailure.Kind.CONNECTION
                TransportFailureCategory.TLS, TransportFailureCategory.CERTIFICATE, TransportFailureCategory.ATS -> ProxyConnectionFailure.Kind.TLS
                else -> ProxyConnectionFailure.Kind.OTHER
            }
            ProbeResult.Failed(ProxyConnectionFailure(kind, details?.engine?.label ?: "iOS"))
        }

    override suspend fun recentPostFailure() = failures.read(ForumRequestKind.POST)
    override suspend fun recentSearchFailure() = failures.read(ForumRequestKind.SEARCH)
    override suspend fun clearPostFailure() = failures.clear(ForumRequestKind.POST)
    override suspend fun clearSearchFailure() = failures.clear(ForumRequestKind.SEARCH)

    /**
     * The two reads one after another, native first — the comparison is only worth the difference it
     * exposes, and concurrent reads would measure each other's contention.
     */
    override suspend fun egressComparison(): EgressComparison? {
        val native = nativeTraceRead()
        val webView = webViewTraceRead()
        return compareEgress(native, webView)
    }

    private suspend fun nativeTraceRead(): EgressRead {
        val url = NodeSeekSite.BASE_URL + CLOUDFLARE_TRACE_PATH
        val response = runCatchingExceptCancellation {
            withTimeoutOrNull(TRACE_TIMEOUT_MILLIS) {
                forum.execute(HttpRequest(url, headers = mapOf("Cache-Control" to "no-cache")))
            }
        }.getOrElse { return EgressRead.Failed(EgressFailure.NETWORK) }
            ?: return EgressRead.Failed(EgressFailure.TIMEOUT)
        return if (response.code in 200..299) {
            EgressRead.Body(response.body)
        } else {
            EgressRead.Failed(EgressFailure.HTTP, response.code)
        }
    }

    /**
     * The web-view half, inside a real `WKWebView` on the main thread — the same WebKit the sign-in
     * screen passes its checks with, which is the whole point of the comparison.
     */
    private suspend fun webViewTraceRead(): EgressRead =
        withTimeoutOrNull(TRACE_TIMEOUT_MILLIS) { webViewTraceOnMain() }
            ?: EgressRead.Failed(EgressFailure.TIMEOUT)

    private suspend fun webViewTraceOnMain(): EgressRead = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            lateinit var holder: IosTraceWebViewHolder
            holder = IosTraceWebViewHolder(userAgent) { result ->
                holder.finish()
                if (continuation.isActive) continuation.resume(result)
            }
            continuation.invokeOnCancellation { holder.finish() }
            holder.start(NodeSeekSite.BASE_URL + CLOUDFLARE_TRACE_PATH)
        }
    }

    private suspend fun webViewCookieNames(): List<String> = suspendCancellableCoroutine { continuation ->
        val hosts = NodeSeekSite.CONFIG.sessionUrls.mapNotNull { WebUrl.parse(it)?.host?.lowercase() }
        WKWebsiteDataStore.defaultDataStore().httpCookieStore.getAllCookies { cookies ->
            val names = cookies.orEmpty().filterIsInstance<NSHTTPCookie>().mapNotNull { cookie ->
                val domain = cookie.domain.trimStart('.').lowercase()
                cookie.name.takeIf { domain.isNotEmpty() && hosts.any { it == domain || it.endsWith(".$domain") } }
            }
            continuation.resume(ForumResponseDiagnostics.knownCookieNames(names))
        }
    }

    private suspend fun currentNetwork(): NetworkState? = suspendCancellableCoroutine { continuation ->
        val monitor = nw_path_monitor_create() ?: run {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        var delivered = false
        nw_path_monitor_set_update_handler(monitor) { path ->
            if (!delivered) {
                delivered = true
                nw_path_monitor_cancel(monitor)
                val transport = when {
                    path == null -> NetworkTransport.OTHER
                    nw_path_get_status(path) != nw_path_status_satisfied -> NetworkTransport.NONE
                    nw_path_uses_interface_type(path, nw_interface_type_wifi) -> NetworkTransport.WIFI
                    nw_path_uses_interface_type(path, nw_interface_type_cellular) -> NetworkTransport.CELLULAR
                    nw_path_uses_interface_type(path, nw_interface_type_wired) -> NetworkTransport.ETHERNET
                    else -> NetworkTransport.OTHER
                }
                continuation.resume(NetworkState(transport, path?.let { nw_path_is_expensive(it) }))
            }
        }
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("io.github.nodyssey.diagnostics.path", null))
        continuation.invokeOnCancellation { nw_path_monitor_cancel(monitor) }
        nw_path_monitor_start(monitor)
    }

    private data class NetworkState(val transport: NetworkTransport, val metered: Boolean?)

    private companion object {
        val LOOPBACK = setOf("127.0.0.1", "localhost", "::1", "[::1]")
        const val TRACE_TIMEOUT_MILLIS = 15_000L
    }
}

/**
 * One off-screen `WKWebView` trace read, held whole for the length of it.
 *
 * Strongly held on purpose: WebKit keeps its delegate weakly, so the delegate and the web view must
 * both be rooted here — dropping either mid-read is a read that never answers. [finish] tears the
 * pair down on every way out.
 */
private class IosTraceWebViewHolder(
    userAgent: UserAgent,
    private val deliver: (EgressRead) -> Unit,
) {
    private val delegate = Delegate()

    private val webView: WKWebView

    private var settled = false

    init {
        val configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = WKWebsiteDataStore.defaultDataStore()
        // No page scripts — the same setting the mail reader and the SVG rasterizer use. The body
        // read below is the app's own `evaluateJavaScript`, which is not content JavaScript and is
        // unaffected by it.
        configuration.defaultWebpagePreferences.allowsContentJavaScript = false
        webView = WKWebView(frame = CGRectZero.readValue(), configuration = configuration)
        if (!userAgent.isWebViewDefault) {
            webView.customUserAgent = userAgent.value
        }
        trackWebViewInspection(webView)
        webView.navigationDelegate = delegate
    }

    private var requestedUrl: String = ""

    fun start(url: String) {
        requestedUrl = url
        NSURL.URLWithString(url)?.let { webView.loadRequest(NSURLRequest(uRL = it)) }
            ?: finishWith(EgressRead.Failed(EgressFailure.UNAVAILABLE))
    }

    fun finish() {
        if (settled) return
        settled = true
        webView.stopLoading()
        webView.navigationDelegate = null
    }

    private fun finishWith(result: EgressRead) {
        if (settled) return
        deliver(result)
    }

    inner class Delegate :
        NSObject(),
        WKNavigationDelegateProtocol {
        override fun webView(
            webView: WKWebView,
            decidePolicyForNavigationAction: WKNavigationAction,
            decisionHandler: (WKNavigationActionPolicy) -> Unit,
        ) {
            // Nothing leaves the address the read asked for — a redirect or a script elsewhere is
            // not a trace, whatever it renders.
            val target = decidePolicyForNavigationAction.request.URL?.absoluteString
            val mainFrame = decidePolicyForNavigationAction.targetFrame?.mainFrame ?: true
            if (target != null && isTraceNavigation(requestedUrl, target)) {
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyAllow)
            } else {
                decisionHandler(WKNavigationActionPolicy.WKNavigationActionPolicyCancel)
                if (mainFrame) finishWith(EgressRead.Failed(EgressFailure.UNREADABLE))
            }
        }

        override fun webView(
            webView: WKWebView,
            decidePolicyForNavigationResponse: WKNavigationResponse,
            decisionHandler: (WKNavigationResponsePolicy) -> Unit,
        ) {
            val response = decidePolicyForNavigationResponse.response
            val status = (response as? NSHTTPURLResponse)?.statusCode?.toInt()
            // A document never commits before this policy allows it, so refusing an HTML page here
            // means no subresource of it is ever requested — which is the whole point, because a
            // WKWebView has no shouldInterceptRequest. Cloudflare's /cdn-cgi/trace answers
            // text/plain; anything dressed as a page is not a trace.
            when {
                !decidePolicyForNavigationResponse.forMainFrame ->
                    decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)

                status != null && status !in 200..299 -> {
                    decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
                    finishWith(EgressRead.Failed(EgressFailure.HTTP, status))
                }

                !isTraceNavigation(requestedUrl, response.URL?.absoluteString ?: "") -> {
                    decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
                    finishWith(EgressRead.Failed(EgressFailure.UNREADABLE))
                }

                !response.MIMEType.equals("text/plain", ignoreCase = true) -> {
                    decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyCancel)
                    finishWith(EgressRead.Failed(EgressFailure.UNREADABLE))
                }

                else -> decisionHandler(WKNavigationResponsePolicy.WKNavigationResponsePolicyAllow)
            }
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFinishNavigation: WKNavigation?) {
            val landed = webView.URL?.absoluteString
            if (landed == null || !isTraceNavigation(requestedUrl, landed)) {
                finishWith(EgressRead.Failed(EgressFailure.UNREADABLE))
                return
            }
            webView.evaluateJavaScript("document.body ? document.body.innerText : ''") { value, _ ->
                val text = value as? String
                if (text == null) {
                    finishWith(EgressRead.Failed(EgressFailure.UNREADABLE))
                } else {
                    finishWith(EgressRead.Body(text))
                }
            }
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailProvisionalNavigation: WKNavigation?, withError: NSError) {
            finishWith(EgressRead.Failed(EgressFailure.NETWORK))
        }

        @ObjCSignatureOverride
        override fun webView(webView: WKWebView, didFailNavigation: WKNavigation?, withError: NSError) {
            finishWith(EgressRead.Failed(EgressFailure.NETWORK))
        }
    }
}

internal class IosForumFailureStore(private val site: Site, private val clock: AppClock) {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val lock = NSLock()

    fun save(kind: ForumRequestKind, record: PostResponseDiagnostic) = locked {
        val key = key(kind)
        val previous = ForumResponseDiagnostics.recentRecord(defaults.stringForKey(key), clock.nowMillis())
        if (previous == null || previous.recordedAtMillis <= record.recordedAtMillis) {
            defaults.setObject(ForumResponseDiagnostics.encode(record), forKey = key)
        }
    }

    fun read(kind: ForumRequestKind): PostResponseDiagnostic? = locked {
        val key = key(kind)
        val stored = defaults.stringForKey(key) ?: return@locked null
        ForumResponseDiagnostics.recentRecord(stored, clock.nowMillis()).also { if (it == null) defaults.removeObjectForKey(key) }
    }

    fun clear(kind: ForumRequestKind) = locked { defaults.removeObjectForKey(key(kind)) }

    private fun key(kind: ForumRequestKind) = "forum-response-diagnostics-${site.storedValue}-${kind.name.lowercase()}"

    private inline fun <T> locked(block: () -> T): T {
        lock.lock()
        return try {
            block()
        } finally {
            lock.unlock()
        }
    }
}
