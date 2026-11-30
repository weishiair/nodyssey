@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.experimental.ExperimentalNativeApi::class)

package io.github.nodyssey.ui.login

import platform.Foundation.NSSelectorFromString
import platform.WebKit.WKWebView
import kotlin.native.ref.WeakReference

internal actual val webViewInspectionTool: WebViewInspectionTool = WebViewInspectionTool.SAFARI

/**
 * Every web view the session's inspection switch applies to, weakly held.
 *
 * Weak because nothing here may keep a web view alive: the screen owns it, and this list only
 * borrows it for as long as it exists. Entries are pruned on every use.
 */
private val trackedWebViews = mutableListOf<WeakReference<WKWebView>>()

/**
 * Puts a web view under the session's inspection switch: the current value now, and every later
 * toggle. Main thread only. Public because `:iosapp`'s diagnostics web view is tracked the same way.
 */
fun trackWebViewInspection(webView: WKWebView) {
    setInspectable(webView, WebViewInspection.enabled.value)
    trackedWebViews.removeAll { it.get() == null }
    trackedWebViews.add(WeakReference(webView))
}

/**
 * Applies the toggle to every web view still alive. Inspectability is a per-instance property on
 * iOS, so turning the switch off has to reach the pages that already exist — a web view created
 * while the switch was on must not stay inspectable after it is turned off.
 */
internal actual fun applyWebViewInspection(enabled: Boolean) {
    trackedWebViews.removeAll { it.get() == null }
    trackedWebViews.forEach { it.get()?.let { view -> setInspectable(view, enabled) } }
}

private fun setInspectable(webView: WKWebView, enabled: Boolean) {
    // iOS 16.4+ only — the app supports 15.x, where the property does not exist at all.
    if (webView.respondsToSelector(NSSelectorFromString("setInspectable:"))) {
        webView.inspectable = enabled
    }
}
