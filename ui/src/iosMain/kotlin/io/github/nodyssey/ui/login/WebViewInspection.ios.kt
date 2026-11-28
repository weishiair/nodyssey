package io.github.nodyssey.ui.login

internal actual val webViewInspectionTool: WebViewInspectionTool = WebViewInspectionTool.SAFARI

/**
 * Nothing to apply globally: `WKWebView` inspectability is a per-instance property, so each web
 * view reads [WebViewInspection.enabled] when it is created — see `newWebView`.
 */
internal actual fun applyWebViewInspection(enabled: Boolean) = Unit
