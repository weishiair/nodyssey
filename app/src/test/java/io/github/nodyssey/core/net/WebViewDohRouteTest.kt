package io.github.nodyssey.core.net

import android.net.Uri
import android.webkit.WebResourceRequest
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class WebViewDohRouteTest {
    private fun request(url: String, method: String = "GET", cookie: String? = null, mainFrame: Boolean = true) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame() = mainFrame
        override fun isRedirect() = false
        override fun hasGesture() = false
        override fun getMethod() = method
        override fun getRequestHeaders(): Map<String, String> = listOfNotNull(cookie?.let { "Cookie" to it }).toMap()
    }

    // A client that cannot connect anywhere: each case must be decided before it is asked.
    private val unreachable = OkHttpClient.Builder().dns { throw java.net.UnknownHostException(it) }.build()

    // Set-Cookie off by default: handing one back needs a real web view, which a JVM test does not have.
    private fun answering(
        setsCookie: Boolean = false,
        cookies: List<String> = if (setsCookie) listOf("session=new; Path=/") else emptyList(),
        code: Int = 200,
        location: String? = null,
        onRequest: (Request) -> Unit = {},
    ) = OkHttpClient.Builder().addInterceptor { chain ->
        onRequest(chain.request())
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("OK")
            .apply {
                cookies.forEach { addHeader("Set-Cookie", it) }
                location?.let { header("Location", it) }
            }
            .body("<html></html>".toResponseBody("text/html; charset=utf-8".toMediaType()))
            .build()
    }.build()

    @Test
    fun `nothing is taken while encrypted dns is off`() {
        assertNull(WebViewDohRoute(answering(), cookieIntercept = { true }) { false }.intercept(request("https://www.nodeseek.com/post-1-1")))
    }

    @Test
    fun `site requests are aborted instead of handed back while an account change is paused`() {
        val route = WebViewDohRoute(answering(), cookieIntercept = { true }, paused = { true }) { false }
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/post-1-1"))?.statusCode)
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x", "POST"))?.statusCode)
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/cdn-cgi/challenge-platform/h/b"))?.statusCode)
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true)?.statusCode)
        assertNull(route.intercept(request("https://challenges.cloudflare.com/turnstile/v0/api.js")))
    }

    @Test
    fun `writes stay with the web view`() {
        assertNull(WebViewDohRoute(answering(), cookieIntercept = { true }) { true }.intercept(request("https://www.nodeseek.com/api/x", "POST")))
    }

    @Test
    fun `cloudflare's own paths and other hosts stay with the web view`() {
        val route = WebViewDohRoute(answering(), cookieIntercept = { true }) { true }
        assertNull(route.intercept(request("https://www.nodeseek.com/cdn-cgi/challenge-platform/h/b")))
        assertNull(route.intercept(request("https://challenges.cloudflare.com/turnstile/v0/api.js")))
    }

    @Test
    fun `a request the app route cannot make is handed back to the web view`() {
        assertNull(WebViewDohRoute(unreachable, cookieIntercept = { true }) { true }.intercept(request("https://www.nodeseek.com/post-1-1")))
    }

    @Test
    fun `without the web view's own cookie choice nothing is forwarded`() {
        var asked = false
        val route = WebViewDohRoute(answering { asked = true }, cookieIntercept = { false }, readCookies = { "session=x" }) { true }
        assertNull(route.intercept(request("https://www.nodeseek.com/post-1-1", cookie = "session=x")))
        assertFalse(asked)
    }

    @Test
    fun `a worker request the web view could not equip stays with the web view`() {
        var asked = false
        val route = WebViewDohRoute(answering { asked = true }, cookieIntercept = { true }) { true }
        route.openSession()
        assertNull(route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true))
        assertFalse(asked)
    }

    @Test
    fun `the web view's own choice goes out, even its choice of none`() {
        var sent: Request? = null
        val route = WebViewDohRoute(answering { sent = it }, cookieIntercept = { true }, readCookies = { "session=chosen" }) { true }
        assertNotNull(route.intercept(request("https://www.nodeseek.com/api/x", cookie = "session=chosen")))
        assertEquals("session=chosen", sent?.header("Cookie"))
        route.intercept(request("https://www.nodeseek.com/api/x"))
        assertNull(sent?.header("Cookie"))
    }

    @Test
    fun `an answer that arrives after a stop writes no cookie`() {
        val written = mutableListOf<String>()
        lateinit var route: WebViewDohRoute
        val stopper = AtomicReference<Thread>()
        route = WebViewDohRoute(
            answering(setsCookie = true) {
                stopper.set(thread { runBlocking { route.stop() } })
                Thread.sleep(100)
            },
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
        ) { true }
        val answer = route.intercept(request("https://www.nodeseek.com/post-1-1"))
        stopper.get().join(5_000)
        assertEquals(emptyList<String>(), written)
        assertEquals(503, answer?.statusCode)
    }

    @Test
    fun `an answer goes back only once its cookies are written`() {
        val pending = LinkedBlockingQueue<() -> Unit>()
        var url: String? = null
        val route = WebViewDohRoute(answering(setsCookie = true), cookieIntercept = { true }, writeCookies = { at, _, done ->
            url = at
            pending.put(done)
        }) { true }
        val reader = thread { route.intercept(request("https://www.nodeseek.com/post-1-1")) }
        val done = requireNotNull(pending.poll(5, TimeUnit.SECONDS))
        Thread.sleep(200)
        assertTrue(reader.isAlive)
        done()
        reader.join(5_000)
        assertFalse(reader.isAlive)
        assertEquals("https://www.nodeseek.com/post-1-1", url)
    }

    @Test
    fun `a stop waits until the store confirms the write`() {
        val pending = LinkedBlockingQueue<() -> Unit>()
        val route = WebViewDohRoute(answering(setsCookie = true), cookieIntercept = { true }, writeCookies = { _, _, done -> pending.put(done) }) { true }
        val reader = thread { route.intercept(request("https://www.nodeseek.com/post-1-1")) }
        val done = requireNotNull(pending.poll(5, TimeUnit.SECONDS))
        val stopped = AtomicBoolean(false)
        val stopper = thread {
            runBlocking { route.stop() }
            stopped.set(true)
        }
        Thread.sleep(200)
        assertFalse(stopped.get())
        done()
        stopper.join(5_000)
        reader.join(5_000)
        assertTrue(stopped.get())
    }

    @Test
    fun `a stop with nothing unconfirmed returns at once`() {
        val route = WebViewDohRoute(answering(setsCookie = true), cookieIntercept = { true }, writeCookies = { _, _, done -> done() }) { true }
        route.intercept(request("https://www.nodeseek.com/post-1-1"))
        val started = System.nanoTime()
        runBlocking { route.stop() }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 300)
    }

    @Test
    fun `a stop fails instead of returning while a cookie write stays unconfirmed`() {
        val pending = LinkedBlockingQueue<() -> Unit>()
        val route = WebViewDohRoute(answering(setsCookie = true), cookieIntercept = { true }, writeCookies = { _, _, done -> pending.put(done) }) { true }
        val reader = thread { route.intercept(request("https://www.nodeseek.com/post-1-1")) }
        val done = requireNotNull(pending.poll(5, TimeUnit.SECONDS))
        var timedOut = false
        try {
            runBlocking { route.stop(timeoutMillis = 150) }
        } catch (_: TimeoutCancellationException) {
            timedOut = true
        } finally {
            done()
            reader.join(5_000)
        }
        assertTrue(timedOut)
    }

    @Test
    fun `a response carrying a partitioned cookie is handed back to the web view`() {
        val written = mutableListOf<String>()
        val route = WebViewDohRoute(
            answering(cookies = listOf("session=new; Path=/", "__Host-p=1; Secure; Path=/; partitioned")),
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
        ) { true }
        assertNull(route.intercept(request("https://www.nodeseek.com/post-1-1")))
        assertEquals(emptyList<String>(), written)
    }

    @Test
    fun `a cookie merely named Partitioned is still committed normally`() {
        val written = mutableListOf<String>()
        val route = WebViewDohRoute(
            answering(cookies = listOf("Partitioned=1; Path=/")),
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
        ) { true }
        assertNotNull(route.intercept(request("https://www.nodeseek.com/post-1-1")))
        assertEquals(listOf("Partitioned=1; Path=/"), written)
    }

    @Test
    fun `a cancelled call after invalidate is aborted instead of handed back to the web view`() {
        lateinit var route: WebViewDohRoute
        val failing = OkHttpClient.Builder().addInterceptor {
            route.invalidate()
            throw java.io.IOException("Canceled")
        }.build()
        route = WebViewDohRoute(failing, cookieIntercept = { true }) { true }
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/post-1-1"))?.statusCode)
    }

    @Test
    fun `a partitioned cookie response after stop is aborted instead of handed back`() {
        val written = mutableListOf<String>()
        lateinit var route: WebViewDohRoute
        val stopper = AtomicReference<Thread>()
        route = WebViewDohRoute(
            answering(cookies = listOf("__Host-p=1; Secure; Path=/; Partitioned")) {
                stopper.set(thread { runBlocking { route.stop() } })
                Thread.sleep(100)
            },
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
        ) { true }
        val answer = route.intercept(request("https://www.nodeseek.com/post-1-1"))
        stopper.get().join(5_000)
        assertEquals(503, answer?.statusCode)
        assertEquals(emptyList<String>(), written)
    }

    @Test
    fun `a non-main-frame redirect after stop is aborted instead of handed back`() {
        lateinit var route: WebViewDohRoute
        val stopper = AtomicReference<Thread>()
        route = WebViewDohRoute(
            answering(code = 302, location = "https://www.nodeseek.com/next") {
                stopper.set(thread { runBlocking { route.stop() } })
                Thread.sleep(100)
            },
            cookieIntercept = { true },
        ) { true }
        val answer = route.intercept(request("https://www.nodeseek.com/api/x", mainFrame = false))
        stopper.get().join(5_000)
        assertEquals(503, answer?.statusCode)
    }

    @Test
    fun `a delayed request from a web view opened before an account switch is aborted even after resume`() {
        var asked = false
        val route = WebViewDohRoute(answering { asked = true }, cookieIntercept = { true }) { true }
        val oldSession = route.openSession()
        runBlocking { route.stop() }
        // Even after a brand-new WebView opens for the new account, the old view's token stays rejected.
        val newSession = route.openSession()
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/post-1-1"), sessionGeneration = oldSession)?.statusCode)
        assertFalse(asked)
        assertNotNull(route.intercept(request("https://www.nodeseek.com/post-1-1"), sessionGeneration = newSession))
        assertTrue(asked)
    }

    @Test
    fun `a delayed service worker request after an account switch is aborted until a new web view opens`() {
        var asked = false
        val route = WebViewDohRoute(answering { asked = true }, cookieIntercept = { true }) { true }
        val first = route.openSession()
        runBlocking { route.stop() }
        // Account switch finished (not paused), no WebView open under the new account yet.
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true)?.statusCode)
        assertFalse(asked)
        // Releasing the old session has no effect on the new generation; closing the new session blocks worker traffic again.
        route.close(first)
        val second = route.openSession()
        assertNull(route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true))
        route.close(second)
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true)?.statusCode)
    }

    @Test
    fun `a delayed request carrying a previous account's session cookie is aborted`() {
        var asked = false
        var liveCookies = "session=accountB; pjwt=tokenB"
        val route = WebViewDohRoute(
            answering { asked = true },
            cookieIntercept = { true },
            readCookies = { liveCookies },
        ) { true }
        route.openSession()
        // Account A -> Account B mismatch.
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x", cookie = "session=accountA"), fromWorker = true)?.statusCode)
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x", cookie = "pjwt=tokenA"))?.statusCode)
        // Account A -> signed out mismatch.
        liveCookies = ""
        assertEquals(503, route.intercept(request("https://www.nodeseek.com/api/x", cookie = "session=accountA"))?.statusCode)
        assertFalse(asked)
        // Matching session cookie (even with a rotated non-session cookie like __cf_bm) still forwards.
        liveCookies = "session=accountB; __cf_bm=fresh"
        assertNotNull(route.intercept(request("https://www.nodeseek.com/api/x", cookie = "session=accountB; __cf_bm=older")))
        assertTrue(asked)
    }

    @Test
    fun `a worker answer to a request without a session cookie writes no account cookie`() {
        val written = mutableListOf<String>()
        val route = WebViewDohRoute(
            answering(cookies = listOf("session=other; Path=/", "pjwt=other; Path=/", "cf_clearance=ok; Path=/")),
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
            readCookies = { "session=current" },
        ) { true }
        route.workerCookiesForTest()
        route.openSession()
        assertNotNull(route.intercept(request("https://www.nodeseek.com/api/x"), fromWorker = true))
        assertEquals(listOf("cf_clearance=ok; Path=/"), written)
    }

    @Test
    fun `a worker answer to a request carrying the current session writes every cookie`() {
        val written = mutableListOf<String>()
        val route = WebViewDohRoute(
            answering(cookies = listOf("session=rotated; Path=/", "cf_clearance=ok; Path=/")),
            cookieIntercept = { true },
            writeCookies = { _, cookies, done ->
                written += cookies
                done()
            },
            readCookies = { "session=current" },
        ) { true }
        route.workerCookiesForTest()
        route.openSession()
        assertNotNull(route.intercept(request("https://www.nodeseek.com/api/x", cookie = "session=current"), fromWorker = true))
        assertEquals(listOf("session=rotated; Path=/", "cf_clearance=ok; Path=/"), written)
    }
}
