package io.github.nodyssey.ui.login

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.ui.common.describedAsLoading
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_open_in_external_browser
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.proxy_webview_unavailable
import io.github.nodyssey.ui.resources.security_check_stalled
import io.github.nodyssey.ui.resources.webview_load_failed
import io.github.nodyssey.ui.resources.webview_unreachable
import io.github.plaza.core.net.UserAgent
import io.github.plaza.core.net.WebViewRequestRoute
import io.github.plaza.core.net.isGenericSiteSecurityCheck
import io.github.plaza.core.net.isSiteSecurityCheck
import io.github.plaza.core.net.resolveUserAgent
import io.github.plaza.designsys.component.PlazaBackHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.stringResource
import kotlin.coroutines.resume

/**
 * Stateful entry point: turns a [WebViewGoal] into the cookie condition the screen watches for.
 *
 * The turning is [webViewPolicy], in `commonMain` — none of what a goal decides is about Android, and
 * the iOS actual asks the same question.
 */
@Composable
actual fun WebViewRoute(
    url: String,
    title: String,
    goal: WebViewGoal,
    session: SessionRepository,
    userAgent: UserAgent,
    onOpenExternal: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
    isBound: (suspend () -> Boolean)?,
) {
    if (!NodeSeekSite.isTrustedWebViewUrl(url)) {
        // A restored or malformed navigation key must fail closed. Authentication WebViews are never
        // allowed to become a general browser merely because a string reached the back stack.
        LaunchedEffect(url) {
            onOpenExternal(url)
            onClose()
        }
        return
    }

    val baseline = remember { session.peek() }
    val policy = remember(goal, session, baseline, isBound) { webViewPolicy(goal, session, baseline, isBound) }

    DisposableEffect(Unit) {
        // Publishing happens here and nowhere else. The whole session change — cache invalidation, the
        // feed reload — lands after this screen is gone, so nothing fires a request at NodeSeek while
        // the user is still working through a Cloudflare challenge.
        onDispose { session.sync() }
    }

    WebViewScreen(
        url = url,
        title = title,
        userAgent = userAgent,
        onOpenExternal = onOpenExternal,
        onClose = onClose,
        onCheckGoal = policy.onCheckGoal,
        pollIntervalMillis = policy.pollIntervalMillis,
        isInScope = policy.isInScope,
        canLeaveToBrowser = policy.canLeaveToBrowser,
        onPageReadyScript = policy.onPageReadyScript,
        modifier = modifier,
    )
}

/**
 * The escape hatch for everything a plain HTTP client cannot do: signing in and clearing a
 * Cloudflare challenge. Cookies land in the shared [CookieManager], so closing this screen leaves
 * the rest of the app authenticated without any copying.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun WebViewScreen(
    url: String,
    title: String,
    onClose: () -> Unit,
    onOpenExternal: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Left alone when it is already the WebView's own — see [resolveUserAgent]. Overriding the UA
     * string is what stops Chromium reporting matching UA client hints, which is what made Cloudflare
     * re-challenge forever.
     */
    userAgent: UserAgent? = null,
    /**
     * Polled while the page is open; true once the cookie this screen was opened for has arrived, at
     * which point the screen closes itself.
     *
     * Polling rather than a callback because there is nothing to hook: NodeSeek signs in over an XHR,
     * so no navigation happens, `onPageFinished` never fires, and [CookieManager] has no listener.
     */
    onCheckGoal: (suspend () -> Boolean)? = null,
    /** How often [onCheckGoal] is asked. */
    pollIntervalMillis: Long = GOAL_POLL_MILLIS,
    /**
     * Which main-frame navigations belong to this screen. Everything else is a link the user
     * followed out, and is handed to the browser.
     */
    isInScope: (String) -> Boolean = NodeSeekSite::isTrustedWebViewUrl,
    /**
     * Run against every page this screen loads, once it has finished.
     *
     * The one caller is 一键登录, which uses it to press the site's own button — see
     * [io.github.nodyssey.core.OneTapSignIn.triggerScript], which is also where the guard against
     * running twice lives, because `onPageFinished` fires more than once per errand.
     */
    onPageReadyScript: String? = null,
    /** Whether the toolbar offers a way out to a real browser; see the caller for why it is not always. */
    canLeaveToBrowser: Boolean = false,
    sessionCapture: WebSessionCapture? = null,
    /** Successful verification may continue an errand; manually closing it still cancels it. */
    onGoalReached: (() -> Unit)? = null,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var webViewSession by remember { mutableStateOf<WebViewRequestRoute.Session?>(null) }
    var popup by remember { mutableStateOf<Pair<WebView, WebViewRequestRoute.Session>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    // Where the user actually is, not where they came in — they may have followed links since, and
    // the handoff to the browser should carry the page they are looking at.
    var currentUrl by remember { mutableStateOf(url) }

    // Back dismisses the popup first — it is the topmost thing on screen, and the page underneath is
    // still where the user was.
    PlazaBackHandler(enabled = popup != null) { popup = null }
    PlazaBackHandler(enabled = popup == null && canGoBack) { webView?.goBack() }

    // Held the way [checkGoal] is: the `AndroidView` factory below runs once, so a value read
    // directly would be the one this screen was first composed with.
    val readyScript by rememberUpdatedState(onPageReadyScript)
    val autoReturn = onCheckGoal != null
    val checkGoal by rememberUpdatedState(onCheckGoal)
    val goalReached by rememberUpdatedState(onGoalReached ?: onClose)
    val openExternal by rememberUpdatedState(onOpenExternal)
    val staysHere by rememberUpdatedState(isInScope)
    val capture by rememberUpdatedState(sessionCapture)

    LaunchedEffect(webView, sessionCapture != null) {
        val view = webView ?: return@LaunchedEffect
        var prepared = false
        while (capture != null) {
            delay(GOAL_POLL_MILLIS)
            val current = capture ?: return@LaunchedEffect
            if (!current.isOrigin(view.url.orEmpty())) continue
            if (!prepared) {
                prepared = view.evaluateResult(current.prepareScript) == "true"
            } else {
                val result = view.evaluateResult(current.readScript) ?: continue
                val token = runCatching { Json.decodeFromString<String?>(result) }.getOrNull()
                if (!token.isNullOrBlank()) current.onToken(token)
            }
        }
    }

    // The site's own security check, met on a 管理 page: say so once it has stalled long enough to
    // be the in-app-browser case the iOS page names. Once the check lets the page through the page
    // stays — the reader opened it to read, and while the check stands the screen they came from
    // would only be refused again — and only the notice goes.
    var checkStalled by remember { mutableStateOf(false) }
    LaunchedEffect(webView, canLeaveToBrowser) {
        val view = webView ?: return@LaunchedEffect
        if (!canLeaveToBrowser) return@LaunchedEffect
        val markers = NodeSeekSite.CONFIG.markers
        var checkSince: Long? = null
        while (true) {
            delay(SECURITY_CHECK_POLL_MILLIS)
            val raw = view.evaluateResult(PAGE_READ_SCRIPT) ?: continue
            val html = runCatching { Json.decodeFromString<String?>(raw) }.getOrNull().orEmpty()
            val onCheck = isSiteSecurityCheck(html, markers) || isGenericSiteSecurityCheck(200, html, markers)
            when {
                onCheck -> {
                    val since = checkSince ?: System.currentTimeMillis().also { checkSince = it }
                    checkStalled = System.currentTimeMillis() - since > SECURITY_CHECK_STALL_MILLIS
                }

                checkSince != null && markers.usablePage.any(html::contains) -> {
                    checkSince = null
                    checkStalled = false
                }
            }
        }
    }

    // A page that never drew anything: on a network whose DNS answers the site with an address that
    // goes nowhere, the web view waits on the connection with nothing to show and no error to raise.
    var unreachable by remember { mutableStateOf(false) }
    LaunchedEffect(webView) {
        val view = webView ?: return@LaunchedEffect
        val since = System.currentTimeMillis()
        while (true) {
            delay(SECURITY_CHECK_POLL_MILLIS)
            val raw = view.evaluateResult(PAGE_READ_SCRIPT) ?: continue
            val html = runCatching { Json.decodeFromString<String?>(raw) }.getOrNull().orEmpty()
            val drew = html.length > BLANK_PAGE_CHARS
            unreachable = !drew && System.currentTimeMillis() - since > UNREACHABLE_STALL_MILLIS
            if (drew) return@LaunchedEffect
        }
    }

    LaunchedEffect(autoReturn) {
        if (!autoReturn) return@LaunchedEffect
        while (true) {
            delay(pollIntervalMillis)
            if (checkGoal?.invoke() == true) {
                delay(GOAL_SETTLE_MILLIS)
                goalReached()
                return@LaunchedEffect
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(Res.string.action_close),
                        )
                    }
                },
                actions = {
                    if (canLeaveToBrowser) {
                        IconButton(onClick = { openExternal(currentUrl) }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ExitToApp,
                                contentDescription =
                                stringResource(Res.string.action_open_in_external_browser),
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (LocalWebViewNetworkState.current) {
                WebViewNetworkState.Applying -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    return@Box
                }

                WebViewNetworkState.Unavailable -> {
                    Text(stringResource(Res.string.proxy_webview_unavailable))
                    return@Box
                }

                WebViewNetworkState.Ready -> Unit
            }
            if (unreachable && !checkStalled) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(1f),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.webview_unreachable), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { openExternal(currentUrl) }) { Text(stringResource(Res.string.action_open_in_external_browser)) }
                    }
                }
            }
            if (checkStalled) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(1f),
                ) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.security_check_stalled), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { openExternal(currentUrl) }) { Text(stringResource(Res.string.action_open_in_external_browser)) }
                    }
                }
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        webViewSession = configureForNodeSeek(
                            userAgent = userAgent,
                            staysHere = { staysHere(it) },
                            openExternal = { openExternal(it) },
                            onPageLoaded = { view ->
                                loading = false
                                loadFailed = false
                                canGoBack = view.canGoBack()
                                view.url?.let { currentUrl = it }
                                readyScript?.let { view.evaluateJavascript(it, null) }
                            },
                            onPageLoadStarted = {
                                loading = true
                                loadFailed = false
                            },
                            onPageLoadFailed = {
                                loading = false
                                loadFailed = true
                            },
                            onOpenPopup = { child, childSession ->
                                popup?.second?.release()
                                popup = child to childSession
                            },
                            onClosePopup = { popup = null },
                            onBlockedNavigation = { openExternal(it) },
                        )
                        loadUrl(url)
                        webView = this
                    }
                },
                onRelease = { view ->
                    // Last chance to persist, and the only place the WebView gets torn down — one
                    // undestroyed WebView holds on to its whole rendering stack.
                    webViewSession?.release()
                    webViewSession = null
                    CookieManager.getInstance().flush()
                    webView = null
                    view.stopLoading()
                    view.destroy()
                },
            )
            // The popup window, when the page opened one. Telegram's login widget is the reason this
            // exists: it authorises in a `window.open` child and posts the result back to its opener,
            // so a WebView that quietly turns that into a same-window navigation loses the opener and
            // the binding never lands. Drawn over the page it belongs to, and dismissed by the same
            // `window.close()` the widget already calls.
            popup?.let { (child, childSession) ->
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { child },
                    onRelease = { view ->
                        childSession.release()
                        CookieManager.getInstance().flush()
                        view.stopLoading()
                        view.destroy()
                    },
                )
            }
            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .describedAsLoading(),
                )
            }
            if (loadFailed) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(Res.string.webview_load_failed))
                    TextButton(
                        onClick = {
                            loadFailed = false
                            loading = true
                            webView?.reload()
                        },
                    ) { Text(stringResource(Res.string.action_retry)) }
                }
            }
        }
    }
}

private suspend fun WebView.evaluateResult(script: String): String? = suspendCancellableCoroutine { continuation ->
    evaluateJavascript(script) { value ->
        if (continuation.isActive) continuation.resume(value)
    }
}

/**
 * The one place a WebView on this screen is configured — the page itself and any popup it opens.
 *
 * Shared rather than copied because a popup with weaker settings is a security hole and a popup with
 * different ones is a bug: the Telegram authorisation window needs the same cookie jar, the same user
 * agent and the same idea of which hosts belong here as the page that opened it.
 */
@SuppressLint("SetJavaScriptEnabled")
private fun WebView.configureForNodeSeek(
    userAgent: UserAgent?,
    staysHere: (String) -> Boolean,
    openExternal: (String) -> Unit,
    onPageLoaded: (WebView) -> Unit,
    onPageLoadStarted: () -> Unit,
    onPageLoadFailed: () -> Unit,
    onOpenPopup: (WebView, WebViewRequestRoute.Session) -> Unit,
    onClosePopup: () -> Unit,
    /**
     * What happens to a navigation that reached `onPageStarted` without passing [staysHere] — see
     * the override below for how one gets there. The page hands the URL to the browser; a popup
     * additionally closes itself, because a popup with nothing to show is not a screen to leave up.
     */
    onBlockedNavigation: (String) -> Unit,
): WebViewRequestRoute.Session {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.safeBrowsingEnabled = true
    // Off by default, which makes Android silently rewrite `window.open` into a same-window
    // navigation. `setJavaScriptCanOpenWindowsAutomatically` stays off: a popup is allowed because
    // the user tapped something, not because a script felt like it.
    settings.setSupportMultipleWindows(true)
    if (userAgent != null && !userAgent.isWebViewDefault) {
        settings.userAgentString = userAgent.value
    }
    val cookies = CookieManager.getInstance()
    cookies.setAcceptCookie(true)
    // Turnstile runs in an iframe served from challenges.cloudflare.com, so its cookies are
    // third-party ones. Block them and the checkbox never sticks.
    cookies.setAcceptThirdPartyCookies(this, true)
    // Cloudflare's interactive challenge expects a host that can answer for popups and console
    // output. Without one, some challenge variants silently restart.
    webChromeClient = object : WebChromeClient() {
        override fun onCreateWindow(
            view: WebView?,
            isDialog: Boolean,
            isUserGesture: Boolean,
            resultMsg: android.os.Message?,
        ): Boolean {
            val host = view ?: return false
            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
            val child = WebView(host.context)
            val childSession = child.configureForNodeSeek(
                userAgent = userAgent,
                staysHere = staysHere,
                openExternal = openExternal,
                // A popup carries no progress bar and cannot go back; only the page owns those.
                onPageLoaded = {},
                onPageLoadStarted = {},
                onPageLoadFailed = {},
                onOpenPopup = onOpenPopup,
                onClosePopup = onClosePopup,
                // A blocked popup closes as well as handing off: unlike the page, there is nothing
                // underneath it to keep showing.
                onBlockedNavigation = { url ->
                    onClosePopup()
                    openExternal(url)
                },
            )
            onOpenPopup(child, childSession)
            transport.webView = child
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView?) {
            onClosePopup()
        }
    }
    WebViewRequestRoute.hookServiceWorkers()
    val routeSession = WebViewRequestRoute.prepare(this)
    webViewClient = object : WebViewClient() {
        // 加密 DNS and ECH for the site's own requests — see [WebViewRequestRoute].
        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
            routeSession.intercept(request)

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean {
            val target = request?.url?.toString() ?: return true
            if (!request.isForMainFrame || staysHere(target)) {
                return false
            }
            // User-controlled links and redirects leave the authenticated WebView. It retains
            // JavaScript and third-party cookies solely for NodeSeek login and Cloudflare
            // challenge pages.
            view?.post { openExternal(target) }
            return true
        }

        /**
         * The whitelist [shouldOverrideUrlLoading] enforces, applied to the navigations that never
         * pass through it.
         *
         * There is exactly one of those that matters: the *first* load of a popup. When a page calls
         * `window.open(url)`, the URL travels through the `WebViewTransport` in `onCreateWindow` and
         * the child starts loading it without ever consulting the child's `WebViewClient` — a
         * documented WebView quirk, and on a screen with no address bar it is a phishing surface: any
         * script that survives onto the page could open a look-alike sign-in form from any host and
         * nothing on screen would say so. This override is the same `staysHere` question asked at the
         * point the platform actually announces the load. For the main page it is a no-op safety net —
         * everything reaching it already passed the client — and `about:blank` is let through because
         * that is what a popup shows in the moment before its opener scripts it somewhere real.
         */
        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
            if (url == null || url == "about:blank") return
            if (staysHere(url)) {
                onPageLoadStarted()
                return
            }
            view?.stopLoading()
            onBlockedNavigation(url)
        }

        override fun onPageFinished(view: WebView?, url: String?) {
            view?.let(onPageLoaded)
            // Persist immediately: the user may leave right after logging in.
            CookieManager.getInstance().flush()
        }

        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: android.webkit.WebResourceError?,
        ) {
            if (request?.isForMainFrame == true) onPageLoadFailed()
        }
    }
    return routeSession
}

private const val SECURITY_CHECK_POLL_MILLIS = 1_000L

/** Long past a slow page's first paint, short of the minutes a dead route takes to time out. */
private const val UNREACHABLE_STALL_MILLIS = 10_000L

/** An empty document is `<html><head></head><body></body></html>`; anything drawn is longer. */
private const val BLANK_PAGE_CHARS = 200

/** Long enough for the check to finish on a WebView that can pass it, which takes a few seconds. */
private const val SECURITY_CHECK_STALL_MILLIS = 12_000L

private const val PAGE_READ_SCRIPT = "document.documentElement ? document.documentElement.outerHTML : ''"
