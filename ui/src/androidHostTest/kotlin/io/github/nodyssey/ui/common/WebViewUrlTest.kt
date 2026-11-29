package io.github.nodyssey.ui.common

import io.github.plaza.core.net.SiteError
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WebViewUrlTest {
    private val fallback = "https://www.nodeseek.com/categories/tech?sortBy=replyTime&page=1"

    @Test
    fun `a challenge opens the address it refused`() {
        val url = "https://www.nodeseek.com/post-1088216-1"
        assertEquals(url, SiteError.Cloudflare(url).webViewUrl(fallback))
    }

    @Test
    fun `a security check on a page opens that page`() {
        val url = "https://www.nodeseek.com/categories/tech?sortBy=replyTime"
        assertEquals(url, SiteError.SecurityCheck(url).webViewUrl(fallback))
    }

    @Test
    fun `a security check on an api endpoint falls back to the readable page`() {
        val url = "https://www.nodeseek.com/api/threads/latest"
        assertEquals(fallback, SiteError.SecurityCheck(url).webViewUrl(fallback))
    }

    @Test
    fun `everything else falls back`() {
        assertEquals(fallback, SiteError.Http(403).webViewUrl(fallback))
        assertEquals(fallback, SiteError.Unparsable.webViewUrl(fallback))
    }
}
