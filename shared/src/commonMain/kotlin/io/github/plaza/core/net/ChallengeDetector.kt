package io.github.plaza.core.net

import com.fleeksoft.ksoup.Ksoup

/**
 * A scraped forum sits behind Cloudflare, and some of its boards require a signed-in account. Both
 * failures come back as a 200-with-HTML rather than a useful status code, so the body has to be
 * inspected.
 *
 * Pure logic on purpose: it is covered by JVM unit tests against captured fixtures. What counts as
 * which failure is [markers], because only the site knows its own wording.
 */
class ChallengeDetector(private val markers: PageMarkers) {

    /**
     * Returns the reason this response is unusable, or `null` when it carries real content.
     *
     * [url] is the address that was requested, and it is here for one case: a challenge is cleared
     * by opening the refused address in a web view, and only the caller knows what that was. See
     * [SiteError.Cloudflare].
     */
    fun detect(html: String, statusCode: Int, headers: Map<String, String>, url: String): SiteError? {
        // Only parse when a restriction could match. A successful page can contain these words in
        // JS messages, a feed title, a quoted error or a signature. Searching the raw response made
        // every screen using that page report an expired session even though its bootstrap had a
        // signed-in user. Keep Cloudflare's checks on the original response: its markers are JS too.
        val restrictionCandidate = markers.loginRequired.any { html.contains(it) } ||
            markers.privatePost.any { html.contains(it) } ||
            markers.levelRequired.any { it.containsMatchIn(html) }
        val restrictionText = if (restrictionCandidate) restrictionText(html) else ""

        // Before the login markers, not after: see [PageMarkers.levelRequired] — the two refusals
        // can share a phrase, and only the more specific one carries a level to show.
        markers.levelRequired.firstNotNullOfOrNull { it.find(restrictionText) }?.let { match ->
            return SiteError.LevelRequired(match.groupValues.getOrNull(1)?.toIntOrNull())
        }

        // Beside the level wall and for the same reason: the page it arrives on is an ordinary
        // signed-in frame carrying `id="nsk-body"`, so anything checked after [markers.usablePage]
        // would never see it. Its 404 is invisible for the same reason.
        if (markers.privatePost.any { restrictionText.contains(it) }) return SiteError.PrivatePost

        if (markers.loginRequired.any { restrictionText.contains(it) }) return SiteError.LoginRequired

        // A normal page from a Cloudflare-fronted site also carries `Server: cloudflare`, so only an
        // explicit challenge signal counts — and real content always wins over a false positive.
        if (markers.usablePage.any { html.contains(it) }) return null

        val normalized = headers.mapKeys { it.key.lowercase() }
        // The header is the edge's own authoritative signal and always wins — over both security
        // checks below, because a response Cloudflare claims as its challenge is its challenge
        // whatever the body says.
        if (normalized["cf-mitigated"]?.lowercase() == "challenge") return SiteError.Cloudflare(url)

        // Before the challenge markers, not after: the page is the site's own rather than the
        // edge's, and it can embed a Turnstile script of its own, which the challenge markers below
        // would read as a wall there is no pass for. No status requirement — the edge serves it as
        // a bare 403, but the sentences are the site's and classify it wherever they arrive.
        if (isSiteSecurityCheck(html, markers)) return SiteError.SecurityCheck(url)

        if (markers.challenge.any { html.contains(it) }) return SiteError.Cloudflare(url)

        // After the Cloudflare checks, before the generic status handling: a 429 that carried a
        // challenge is Cloudflare's, everything else is the site's own throttle, and "HTTP 429" as a
        // screen title tells the reader nothing they can act on.
        if (statusCode == 429 || markers.rateLimit.any { html.contains(it) }) {
            return SiteError.RateLimited
        }

        // After the throttle, for the reason [PageMarkers.edgeBlock] gives: a 429 wears the same title.
        if (isEdgeBlock(statusCode, html, markers)) return SiteError.Cloudflare(url)

        // Last of the page-shape checks, because its wording is generic: a waiting page can be
        // anybody's, so it only counts once every more specific shape — Cloudflare's, the
        // throttle's, the block page's — has had its say. The guards are inside the function
        // itself, because the API path answers here without any of the ordering above.
        if (isGenericSiteSecurityCheck(statusCode, html, markers)) return SiteError.SecurityCheck(url)

        if (statusCode !in 200..299) return SiteError.Http(statusCode)

        return SiteError.Unparsable
    }

    private fun restrictionText(html: String): String {
        val document = Ksoup.parse(html)
        document.select("head, script, style, template, textarea").forEach { it.remove() }
        markers.restrictionIgnoredSelectors.forEach { selector ->
            document.select(selector).forEach { it.remove() }
        }
        return document.body().text()
    }
}

/**
 * Whether the edge refused the request with its own block page — see [CLOUDFLARE_BLOCK_MARKERS].
 *
 * Reported as [SiteError.Cloudflare], whose recovery is the one that helps: the refused address in
 * the web view. Not checked against [PageMarkers.usablePage]; both callers have done that first.
 */
fun isEdgeBlock(
    statusCode: Int,
    body: String,
    markers: PageMarkers,
): Boolean = statusCode == 403 && markers.edgeBlock.any(body::contains)

/**
 * Whether the body is the site's own browser security check — see [PageMarkers.siteSecurityCheck].
 *
 * Real content still wins: a page carrying the site's own frame is the site talking, whatever its
 * text discusses. Not checked against a status code — the check page is edge-served as a 403 but
 * the sentences classify it wherever they arrive, and requiring the status would only narrow the
 * test to the one serving measured today.
 */
fun isSiteSecurityCheck(body: String, markers: PageMarkers): Boolean =
    isHtmlAnswer(body) && markers.usablePage.none(body::contains) && markers.siteSecurityCheck.any(body::contains)

/**
 * The same test against the generic English wording — see [PageMarkers.siteSecurityCheckGeneric].
 *
 * Callers must run this only after every Cloudflare signal has been ruled out: the sentences are a
 * waiting room anybody can wear, including the edge itself.
 */
fun isGenericSiteSecurityCheck(statusCode: Int, body: String, markers: PageMarkers): Boolean =
    isHtmlAnswer(body) &&
        // The throttle and the block page both outrank the generic wording: a 429 can wear a
        // waiting room, and a WAF block page can quote one, and either shape is more specific than
        // "please wait" — so any of them present means this is not the site's own check.
        statusCode != 429 &&
        markers.rateLimit.none(body::contains) &&
        !isEdgeBlock(statusCode, body, markers) &&
        markers.usablePage.none(body::contains) &&
        markers.siteSecurityCheckGeneric.any(body::contains)
