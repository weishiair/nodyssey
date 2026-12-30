package io.github.plaza.designsys.image

import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import coil3.Image
import java.io.ByteArrayInputStream

/** AndroidSVG draws a still even when the source contains SMIL or CSS animation. */
class AndroidAnimatedSvg(
    still: Image,
    private val source: ByteArray,
) : Image by still,
    AnimatedSvgImage {
    override val size = still.size + source.size

    @Composable
    override fun Playback(
        modifier: Modifier,
        onReady: () -> Unit,
        onFailed: () -> Unit,
        paused: Boolean,
    ) {
        val ready by rememberUpdatedState(onReady)
        val failed by rememberUpdatedState(onFailed)
        AndroidView(
            modifier = modifier,
            factory = { context ->
                var finished = false
                var checkAfterDraw = false
                object : WebView(context) {
                    override fun onDraw(canvas: Canvas) {
                        super.onDraw(canvas)
                        if (!checkAfterDraw || finished) return
                        finished = true
                        // Only a decoded image pushes the spacer beyond the viewport.
                        if (!canScrollVertically(1)) return failed()
                        ready()
                    }
                }.apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    isFocusable = false
                    isFocusableInTouchMode = false
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    isVerticalScrollBarEnabled = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                            if (request.isForMainFrame && request.url.toString() == SVG_BASE_URL) {
                                return WebResourceResponse("text/html", "utf-8", document.byteInputStream())
                            }
                            if (!request.isForMainFrame && request.url.toString() == SVG_URL) {
                                return WebResourceResponse("image/svg+xml", null, ByteArrayInputStream(source))
                            }
                            return WebResourceResponse("text/plain", "utf-8", null)
                        }

                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: WebResourceError,
                        ) {
                            if (!request.isForMainFrame && request.url.toString() != SVG_URL) return
                            finished = true
                            failed()
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            if (finished) return
                            view.postVisualStateCallback(
                                0L,
                                object : WebView.VisualStateCallback() {
                                    override fun onComplete(requestId: Long) {
                                        if (finished) return
                                        // WebView guarantees the updated content on the next draw.
                                        checkAfterDraw = true
                                        view.invalidate()
                                    }
                                },
                            )
                        }
                    }
                    loadUrl(SVG_BASE_URL)
                }
            },
            update = { view ->
                // Compose's layer alpha hides the pixels but leaves Chromium's view visible.
                if (paused && view.isVisible) {
                    view.visibility = View.INVISIBLE
                    view.onPause()
                }
                if (!paused && view.isInvisible) {
                    view.onResume()
                    view.visibility = View.VISIBLE
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.onPause()
                view.destroy()
            },
        )
    }

    // Keep untrusted markup in image mode, separate from the document.
    private val document
        get() = """
            <!doctype html>
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src 'self'; style-src 'unsafe-inline'">
            <body style="margin:0;font-size:0">
            <img alt="" style="display:block;width:100%;height:auto" src="$SVG_URL">
            <div style="padding-top:${50.0 * height / width}%"></div>
        """.trimIndent()

    private companion object {
        const val SVG_BASE_URL = "https://svg.invalid/"
        const val SVG_URL = "${SVG_BASE_URL}image.svg"
    }
}
