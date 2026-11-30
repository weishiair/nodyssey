package io.github.nodyssey.data.diagnostics

import io.github.nodyssey.core.NodeSeekSite
import io.github.plaza.core.AppClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForumResponseDiagnosticsTest {
    @Test
    fun `failed search omits the query and keeps only known response and cookie features`() {
        val base = NodeSeekSite.CONFIG.baseUrl
        val url = "$base/search?q=private-query&sortBy=postTime"
        var saved: Pair<ForumRequestKind, PostResponseDiagnostic>? = null
        val diagnostics = ForumResponseDiagnostics(NodeSeekSite.CONFIG, AppClock { 1_234 }) { kind, record -> saved = kind to record }
        val kind = assertNotNull(diagnostics.requestKind("GET", url))
        val headers = mapOf("Server" to "cloudflare", "CF-Ray" to "a617b8fe99c5ae24-HKG", "Server-Timing" to "cfEdge;dur=2, cfOrigin;dur=0")

        diagnostics.record(
            kind = kind,
            requestedUrl = url,
            finalUrl = "$base/some-account-path?private-redirect=1",
            statusCode = 403,
            header = headers::get,
            bodySample = """<html><title>Blocked search: private-query</title><body>private-body 不支持iOS的应用内嵌浏览器</body></html>""",
            sampledBytes = 52,
            receivedCookieNames = ForumResponseDiagnostics.responseCookieNames("fog=secret-value; Expires=Tue, 01 Dec 2026 00:00:00 GMT, unlisted=secret"),
            connection = ForumFailureConnection(availableCookieNames = listOf("session", "cf_clearance", "unlisted")),
        )

        val (savedKind, record) = assertNotNull(saved)
        assertEquals(ForumRequestKind.SEARCH, savedKind)
        assertEquals("$base/search", record.requestedUrl)
        assertEquals("$base/[redacted]", record.finalUrl)
        assertEquals(403, record.statusCode)
        assertEquals("a617b8fe99c5ae24-HKG", record.cfRay)
        assertEquals(0, record.cfOriginMillis)
        assertEquals(listOf("site-security-check", "ios-webview-unsupported"), record.bodyFeatures)
        assertEquals(listOf("cf_clearance", "session"), record.availableCookieNames)
        assertEquals(listOf("fog"), record.receivedCookieNames)
        val encoded = ForumResponseDiagnostics.encode(record)
        assertFalse(listOf("private-query", "private-redirect", "private-body", "secret-value", "unlisted").any(encoded::contains))
        assertEquals(record, ForumResponseDiagnostics.recentRecord(encoded, nowMillis = 1_234))
        val legacy = encoded.dropLast(1) + ""","pageTitle":"private-query"}"""
        assertNull(ForumResponseDiagnostics.recentRecord(legacy, nowMillis = 1_234))
    }

    @Test
    fun `search classification excludes third party URLs and non-read requests`() {
        val base = NodeSeekSite.CONFIG.baseUrl
        val diagnostics = ForumResponseDiagnostics(NodeSeekSite.CONFIG, AppClock { 1_234 }) { _, _ -> }

        assertEquals(ForumRequestKind.POST, diagnostics.requestKind("GET", "$base/post-1088216-1"))
        assertNull(diagnostics.requestKind("POST", "$base/search?q=example"))
        assertNull(diagnostics.requestKind("GET", "https://example.org/search?q=example"))
        assertNull(diagnostics.requestKind("GET", "$base/api/search?q=example"))
    }

    @Test
    fun `a security check body carries the feature`() {
        var saved: PostResponseDiagnostic? = null
        val recording = ForumResponseDiagnostics(NodeSeekSite.CONFIG, AppClock { 1_234 }) { _, record -> saved = record }
        recording.record(
            kind = ForumRequestKind.POST,
            requestedUrl = "${NodeSeekSite.CONFIG.baseUrl}/post-1088216-1",
            finalUrl = "${NodeSeekSite.CONFIG.baseUrl}/post-1088216-1",
            statusCode = 403,
            header = { null },
            bodySample = "<html>正在进行安全检查 请稍候，我们正在验证您的浏览器请求是否合法。</html>",
            sampledBytes = 80,
            receivedCookieNames = emptyList(),
            connection = ForumFailureConnection(),
        )
        assertNotNull(saved).bodyFeatures.let { assertTrue("site-security-check" in it) }
    }

    @Test
    fun `the cookie allowlist keeps hmti and cloudflare cookies and drops the rest`() {
        val kept = ForumResponseDiagnostics.knownCookieNames(listOf("hmti_abc123", "hmti_", "__cf_bm", "_cfuvid", "session"))
        assertEquals(listOf("__cf_bm", "_cfuvid", "hmti_", "hmti_abc123", "session"), kept)
        val dropped = ForumResponseDiagnostics.knownCookieNames(listOf("randomcookie", "hmti_" + "x".repeat(40), "_cfuvid2", "hmti"))
        assertEquals(emptyList<String>(), dropped)
    }
    private fun featuresOf(
        statusCode: Int,
        body: String,
        cfMitigated: String? = null,
    ): List<String> {
        var saved: PostResponseDiagnostic? = null
        val recording = ForumResponseDiagnostics(NodeSeekSite.CONFIG, AppClock { 1_234 }) { _, record -> saved = record }
        val url = "${NodeSeekSite.CONFIG.baseUrl}/post-1088216-1"
        recording.record(
            kind = ForumRequestKind.POST,
            requestedUrl = url,
            finalUrl = url,
            statusCode = statusCode,
            header = { name -> if (name.equals("CF-Mitigated", ignoreCase = true)) cfMitigated else null },
            bodySample = body,
            sampledBytes = body.length,
            receivedCookieNames = emptyList(),
            connection = ForumFailureConnection(),
        )
        return saved!!.bodyFeatures
    }

    /** A throttle wearing the waiting room is the throttle, not the site's check. */
    @Test
    fun `a 429 with the generic wording is not a security check feature`() {
        assertFalse("site-security-check" in featuresOf(429, "<html>Please wait a moment...</html>"))
    }

    @Test
    fun `the throttle sentence with security check wording is not a security check feature`() {
        assertFalse("site-security-check" in featuresOf(200, "<html>每隔2秒可以操作一次 Security Check</html>"))
    }

    @Test
    fun `a block page with security check wording is the block page only`() {
        val features = featuresOf(403, "<html>Sorry, you have been blocked Security Check</html>")
        assertTrue("cf-block-page" in features)
        assertFalse("site-security-check" in features)
    }

    @Test
    fun `a challenge page with security check wording is the challenge only`() {
        val features = featuresOf(403, "<html>Security Check<input name=\"_cf_chl_opt\"></html>")
        assertTrue("cf-challenge" in features)
        assertFalse("site-security-check" in features)
    }

    @Test
    fun `the site's own sentences under the challenge header are not the feature`() {
        val features = featuresOf(403, "<html>正在进行安全检查</html>", cfMitigated = "challenge")
        assertFalse("site-security-check" in features)
    }

    @Test
    fun `the site's own sentences are the feature`() {
        assertTrue("site-security-check" in featuresOf(403, "<html>正在进行安全检查</html>"))
    }

    @Test
    fun `the english duck page is the feature`() {
        assertTrue("site-security-check" in featuresOf(403, "<html><h1>Security Check</h1><p>Please wait a moment...</p></html>"))
    }
}
