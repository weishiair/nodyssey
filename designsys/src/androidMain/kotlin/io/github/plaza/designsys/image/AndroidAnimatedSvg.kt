package io.github.plaza.designsys.image

import android.graphics.Color
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import coil3.Image

/** AndroidSVG draws a still even when the source contains SMIL or CSS animation. */
class AndroidAnimatedSvg(
    still: Image,
    private val encoded: String,
) : Image by still,
    AnimatedSvgImage {
    override val size = still.size + encoded.length * 2L

    @Composable
    override fun Playback(modifier: Modifier, onReady: () -> Unit) {
        val ready by rememberUpdatedState(onReady)
        AndroidView(
            modifier = modifier,
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    settings.blockNetworkLoads = true
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    isFocusable = false
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            view.postVisualStateCallback(
                                0L,
                                object : WebView.VisualStateCallback() {
                                    override fun onComplete(requestId: Long) = ready()
                                },
                            )
                        }
                    }
                    // Keep user markup in image mode. The wrapper owns the document and never
                    // navigates to the remote image or inserts its XML into the page.
                    val document = """
                        <!doctype html>
                        <meta name="viewport" content="width=device-width,initial-scale=1">
                        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; img-src data:; style-src 'unsafe-inline'">
                        <body style="margin:0;overflow:hidden">
                        <img style="display:block;width:100%;height:auto" src="data:image/svg+xml;base64,$encoded">
                    """.trimIndent()
                    loadDataWithBaseURL(null, document, "text/html", "UTF-8", null)
                }
            },
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
            },
        )
    }
}
