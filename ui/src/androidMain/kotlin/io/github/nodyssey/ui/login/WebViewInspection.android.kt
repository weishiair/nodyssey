package io.github.nodyssey.ui.login

import android.webkit.WebView

internal actual val webViewInspectionTool: WebViewInspectionTool = WebViewInspectionTool.CHROME

internal actual fun applyWebViewInspection(enabled: Boolean) {
    WebView.setWebContentsDebuggingEnabled(enabled)
}
