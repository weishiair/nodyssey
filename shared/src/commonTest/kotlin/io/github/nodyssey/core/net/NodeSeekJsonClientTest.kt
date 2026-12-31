package io.github.nodyssey.core.net

import io.github.nodyssey.core.NodeSeekSite
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.RecordingTransport
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.httpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * What the client does with an answer that is not JSON.
 *
 * The bug these hold the line against: an HTML body used to be classified as a Cloudflare challenge
 * outright, on the theory that only Cloudflare could be intercepting the call. NodeSeek's front end
 * is a single-page app, so an `/api` path its router does not recognise is answered with
 * `index.html` — the home page — and every screen that called it put 需要验证 over content that was
 * never behind a wall. 验证 then opened a web view on a site with no challenge in it, which showed
 * the reader the home page. 首页, 我的 and 通知 all did this at once, because all three ask an
 * endpoint through here.
 */
class NodeSeekJsonClientTest {
    private val dispatchers =
        AppDispatchers(io = Dispatchers.Unconfined, default = Dispatchers.Unconfined)

    private fun client(vararg answers: io.github.plaza.core.net.HttpResponse) =
        NodeSeekJsonClient(RecordingTransport(*answers), dispatchers)

    @Test
    fun `login diagnostics retain session cookie names across Expires commas and omit values`() = runTest {
        val response = client(
            httpResponse(
                body = """{"success":true}""",
                headers = mapOf("set-cookie" to "colorscheme=dark; Path=/,session=secret; Expires=Wed, 29 Oct 2036 00:00:00 GMT; Path=/,xsession=other-secret; Path=/"),
            ),
        ).sendJson("POST", NodeSeekJsonClient.PATH_ACCOUNT_SIGN_IN, "{}")
        assertEquals(listOf("session"), response.sessionCookieNames)
    }

    @Test
    fun `login diagnostics identify an API success with no session cookie`() = runTest {
        val response = client(httpResponse("""{"success":true}"""))
            .sendJson("POST", NodeSeekJsonClient.PATH_ACCOUNT_SIGN_IN, "{}")
        assertEquals(emptyList(), response.sessionCookieNames)
    }

    @Test
    fun `passes a JSON answer through`() = runTest {
        val body = client(httpResponse("""{"success":true}""")).getJson(PATH)

        assertEquals("""{"success":true}""", body)
    }

    @Test
    fun `a message mentioning a security check still loads`() = runTest {
        val body = """{"success":true,"data":[{"content":"Security Check"}]}"""

        assertEquals(body, client(httpResponse(body)).getJson(NodeSeekJsonClient.messageThreadPath(42)))
    }

    @Test
    fun `the site's HTML check on a JSON endpoint asks to open the browser`() = runTest {
        val error = errorFrom(
            httpResponse(body = "<html><head><title>Security Check</title></head></html>", code = 403),
        )

        assertEquals(SiteError.SecurityCheck(NodeSeekSite.BASE_URL + PATH), error.error)
    }

    @Test
    fun `the tagged header is a challenge`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = """{"success":false}""",
                code = 403,
                headers = mapOf("cf-mitigated" to "challenge"),
            ),
        )

        assertTrue(error.error is SiteError.Cloudflare)
    }

    /** The regression: the site's own shell, on a 200, with nothing of Cloudflare's about it. */
    @Test
    fun `the single-page shell is reported as itself rather than as a wall`() = runTest {
        val error = errorFrom(
            httpResponse("""<!DOCTYPE html><html><body><div id="nsk-body"></div></body></html>"""),
        )

        assertEquals(SiteError.Unparsable, error.error)
        assertTrue(error.detail?.contains(PATH) == true, "the endpoint is the diagnosis")
    }

    /**
     * The second half of the same bug, and the one that survived the first fix: Cloudflare injects
     * `/cdn-cgi/challenge-platform/` into ordinary 200s wherever JS detection is on, so the challenge
     * markers match pages that are not challenges. The site's own markers have to win — which is the
     * order `ChallengeDetector` has always used on the HTML path.
     */
    @Test
    fun `a site page carrying Cloudflare's detection script is still not a challenge`() = runTest {
        val error = errorFrom(
            httpResponse(
                """
                <!DOCTYPE html><html><head><title>NodeSeek</title>
                <script src="/cdn-cgi/challenge-platform/scripts/jsd/main.js"></script>
                </head><body><div id="nsk-body"></div></body></html>
                """.trimIndent(),
            ),
        )

        assertEquals(SiteError.Unparsable, error.error)
        assertTrue(error.detail?.contains("NodeSeek") == true, "the page names itself")
    }

    /**
     * The page the guard cannot save, because there is nothing of the site's in it: the origin's own
     * 503, which Cloudflare proxies with its detection script injected like any other body. Only a
     * marker list that names the interstitial's own paths tells the two apart — and a 503 is then
     * the status the caller should hear, with a 重试 that can actually work.
     */
    @Test
    fun `an origin 503 carrying the detection script is a 503 and not a challenge`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = """<html><head><title>503 Service Temporarily Unavailable</title></head>
                    <body><center>nginx</center>
                    <script>a.src='/cdn-cgi/challenge-platform/scripts/jsd/main.js';</script></body></html>""",
                code = 503,
            ),
        )

        assertEquals(SiteError.Http(503), error.error)
    }

    /** The real challenge has no site markers in it, so the guard never reaches it. */
    @Test
    fun `the challenge page is still a challenge with the guard in place`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = """<html><head><title>Just a moment...</title></head>
                    <script src="/cdn-cgi/challenge-platform/h/b.js"></script></html>""",
                code = 403,
            ),
        )

        assertTrue(error.error is SiteError.Cloudflare)
    }

    /**
     * A write the edge refused with its block page. The 403 used to reach the write's own 401/403
     * branch and come out as 请登录, sending a reader who was signed in all along to sign in again.
     */
    @Test
    fun `a write refused by cloudflare's block page asks for web verification`() = runTest {
        val blocked = httpResponse(
            body = """<html><head><title>Attention Required! | Cloudflare</title></head>
                <body><h1 data-translate="block_headline">Sorry, you have been blocked</h1></body></html>""",
            code = 403,
        )

        val error = try {
            client(blocked).postJson(PATH, "{}")
            throw AssertionError("expected the call to fail")
        } catch (exception: SiteException) {
            exception.error
        }

        assertEquals(SiteError.Cloudflare(NodeSeekSite.BASE_URL + PATH), error)
    }

    private suspend fun errorFrom(answer: io.github.plaza.core.net.HttpResponse): SiteException =
        try {
            client(answer).getJson(PATH)
            throw AssertionError("expected the call to fail")
        } catch (exception: SiteException) {
            exception
        }

    private companion object {
        /** Not one of the session-scoped families, whose 500 means something else entirely. */
        const val PATH = "/api/content/list-categories"
    }

    /** The generic English wording means nothing once the edge claims the answer as its own. */
    @Test
    fun `a security check body under the challenge header is cloudflare's`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = "<html><head><title>Security Check</title></head><body>Security Check</body></html>",
                code = 403,
                headers = mapOf("cf-mitigated" to "challenge"),
            ),
        )

        assertTrue(error.error is SiteError.Cloudflare)
    }

    /** The site's own Chinese sentences classify even embedded in an API answer. */
    @Test
    fun `the site's own security check is itself rather than a wall`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = "<html><body>正在进行安全检查 请稍候，我们正在验证您的浏览器请求是否合法。</body></html>",
                code = 403,
            ),
        )

        assertEquals(SiteError.SecurityCheck(NodeSeekSite.BASE_URL + PATH), error.error)
    }

    /** A 429 is the throttle whatever waiting-room wording the page wears — the API path names it Http. */
    @Test
    fun `a 429 carrying please wait a moment is the throttle and not the check`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = "<html><body>Please wait a moment...</body></html>",
                code = 429,
            ),
        )

        assertEquals(SiteError.Http(429), error.error)
    }

    /** The WAF block page is Cloudflare's even when it quotes the waiting room. */
    @Test
    fun `a block page carrying security check wording is cloudflare's`() = runTest {
        val error = errorFrom(
            httpResponse(
                body = "<html><body>Sorry, you have been blocked Security Check</body></html>",
                code = 403,
            ),
        )

        assertTrue(error.error is SiteError.Cloudflare)
    }

    /** A JSON payload quoting challenge markup is data, not an HTML interstitial. */
    @Test
    fun `json quoting cloudflare challenge markup is not misclassified as a challenge`() = runTest {
        val json = """{"success":true,"text":"/cdn-cgi/challenge-platform/h/b/orchestrate/chl_page/v1"}"""
        val result = client(httpResponse(body = json, code = 200)).getJson(PATH)

        assertEquals(json, result)
    }

    /** Leading UTF-8 BOM on an HTML challenge page still classifies as Cloudflare. */
    @Test
    fun `bom prefixed challenge html and padded cf-mitigated header still classify as cloudflare`() = runTest {
        val bomError = errorFrom(
            httpResponse(
                body = "\uFEFF<html><body>/cdn-cgi/challenge-platform/h/b/orchestrate/chl_page/v1</body></html>",
                code = 403,
            ),
        )
        assertTrue(bomError.error is SiteError.Cloudflare)

        val headerError = errorFrom(
            httpResponse(
                body = """{"error":"blocked"}""",
                code = 403,
                headers = mapOf("cf-mitigated" to " challenge "),
            ),
        )
        assertTrue(headerError.error is SiteError.Cloudflare)
    }
}
