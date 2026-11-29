package io.github.nodyssey.ui.login

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Remote debugging of the in-app web view from a connected computer — chrome://inspect on Android,
 * Mac Safari's 开发 menu on iOS.
 *
 * Session-only on purpose, and deliberately never persisted: an inspectable web view exposes the
 * logged-in page — session cookies and all — to whatever computer the phone is connected to, so the
 * switch must not survive into a run nobody remembers turning on. It lives behind 网络自检 because
 * that is the screen a reader is already on when a "passes in the browser, refused in the app"
 * report needs this.
 */
object WebViewInspection {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun setEnabled(value: Boolean) {
        _enabled.value = value
        applyWebViewInspection(value)
    }
}

/** Which browser inspects this platform's web view, or NONE where there is nothing to inspect with. */
enum class WebViewInspectionTool { CHROME, SAFARI, NONE }

internal expect val webViewInspectionTool: WebViewInspectionTool

/** Applies the platform half of the switch. On iOS it reaches every tracked web view — see `trackWebViewInspection`. */
internal expect fun applyWebViewInspection(enabled: Boolean)
