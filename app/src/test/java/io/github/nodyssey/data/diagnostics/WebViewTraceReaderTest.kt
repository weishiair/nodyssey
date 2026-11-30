package io.github.nodyssey.data.diagnostics

import android.app.Application
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.ui.login.WebViewNetworkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowWebView

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [TraceRecordingWebView::class])
class WebViewTraceReaderTest {
    private val dispatcher = StandardTestDispatcher()
    private val networkState = MutableStateFlow(WebViewNetworkState.Applying)
    private val reader by lazy {
        WebViewTraceReader(ApplicationProvider.getApplicationContext<Context>()) { networkState }
    }

    @Before
    fun setUp() {
        TraceRecordingWebView.requests.clear()
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `an unavailable proxy prevents the web view from loading the trace`() = runTest(dispatcher) {
        val probe = async { reader.read(TRACE_URL) }
        runCurrent()
        assertFalse(probe.isCompleted)
        assertTrue(TraceRecordingWebView.requests.isEmpty())

        networkState.value = WebViewNetworkState.Unavailable

        assertEquals(EgressRead.Failed(EgressFailure.UNAVAILABLE), probe.await())
        assertTrue(TraceRecordingWebView.requests.isEmpty())
    }

    @Test
    fun `the trace starts when the proxy is ready and stops when the proxy is reapplied`() = runTest(dispatcher) {
        val probe = async { reader.read(TRACE_URL) }
        runCurrent()

        networkState.value = WebViewNetworkState.Ready
        runCurrent()
        val webView = TraceRecordingWebView.requests.single()
        assertEquals(TRACE_URL, webView.lastLoadedUrl)

        networkState.value = WebViewNetworkState.Applying
        runCurrent()
        assertTrue(webView.wasDestroyCalled())
        assertFalse(probe.isCompleted)

        networkState.value = WebViewNetworkState.Unavailable
        assertEquals(EgressRead.Failed(EgressFailure.UNAVAILABLE), probe.await())
        assertEquals(listOf(webView), TraceRecordingWebView.requests)
    }

    @Test
    fun `a lost renderer destroys the web view and reports the trace is unavailable`() = runTest(dispatcher) {
        networkState.value = WebViewNetworkState.Ready
        val probe = async { reader.read(TRACE_URL) }
        runCurrent()
        val webView = TraceRecordingWebView.requests.single()
        val detail = object : RenderProcessGoneDetail() {
            override fun didCrash(): Boolean = true

            override fun rendererPriorityAtExit(): Int = WebView.RENDERER_PRIORITY_BOUND
        }

        assertTrue(webView.webViewClient.onRenderProcessGone(webView.view, detail))
        assertTrue(webView.wasDestroyCalled())
        assertEquals(EgressRead.Failed(EgressFailure.UNAVAILABLE), probe.await())
    }

    private companion object {
        const val TRACE_URL = "https://example.test/cdn-cgi/trace"
    }
}

@Implements(WebView::class)
class TraceRecordingWebView : ShadowWebView() {
    @RealObject
    lateinit var view: WebView
        private set

    @Implementation
    override fun loadUrl(url: String) {
        super.loadUrl(url)
        requests += this
    }

    companion object {
        val requests = mutableListOf<TraceRecordingWebView>()
    }
}
