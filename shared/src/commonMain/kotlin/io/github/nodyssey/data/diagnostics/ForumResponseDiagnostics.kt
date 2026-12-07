package io.github.nodyssey.data.diagnostics

import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteConfig
import io.github.plaza.core.net.WebUrl
import io.github.plaza.core.net.isCapturedSecurityCheck
import io.github.plaza.core.net.isSiteSecurityCheckAnswer
import io.github.plaza.core.net.isUnlabelledSecurityCheck
import io.github.plaza.core.net.pageSummary
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.serialization.json.Json

enum class ForumRequestKind { POST, SEARCH }

/** Records only allowlisted facts about real forum reads. The search query is never stored. */
class ForumResponseDiagnostics(
    private val config: SiteConfig,
    private val clock: AppClock,
    private val save: (ForumRequestKind, PostResponseDiagnostic) -> Unit,
) {
    private val hosts = (config.sessionUrls + config.baseUrl).mapNotNull { WebUrl.parse(it)?.host?.lowercase() }.toSet()

    fun requestKind(method: String, url: String): ForumRequestKind? =
        if (method == "GET") WebUrl.parse(url)?.takeIf(::isForumUrl)?.path?.let(::kindOfPath) else null

    fun record(
        kind: ForumRequestKind,
        requestedUrl: String,
        finalUrl: String,
        statusCode: Int,
        header: (String) -> String?,
        bodySample: String,
        sampledBytes: Int,
        receivedCookieNames: List<String>,
        connection: ForumFailureConnection,
        /** The read's own id — see [io.github.plaza.core.net.REQUEST_ID_HEADER]. */
        requestKey: String? = null,
    ) {
        runCatchingExceptCancellation {
            val contentType = header("Content-Type")?.substringBefore(';')?.substringAfter('/')?.trim()?.lowercase()
            save(
                kind,
                PostResponseDiagnostic(
                    recordedAtMillis = clock.nowMillis(),
                    requestedUrl = safeAddress(requestedUrl),
                    requestKey = requestKey,
                    finalUrl = safeAddress(finalUrl),
                    statusCode = statusCode,
                    server = when (header("Server")?.lowercase()) {
                        "cloudflare" -> "cloudflare"
                        "nginx" -> "nginx"
                        null -> "missing"
                        else -> "other"
                    },
                    cfRay = header("CF-Ray")?.takeIf(CF_RAY::matches),
                    cfMitigated = header("CF-Mitigated").equals("challenge", ignoreCase = true),
                    contentType = when (contentType) {
                        "html", "json" -> contentType
                        "plain" -> "text"
                        else -> "other"
                    },
                    sampledBytes = sampledBytes,
                    bodyFeatures = bodyFeatures(statusCode, header("CF-Mitigated"), bodySample),
                    sentCookieNames = knownCookieNames(connection.sentCookieNames.orEmpty()),
                    receivedCookieNames = knownCookieNames(receivedCookieNames),
                    remoteAddress = connection.remoteAddress,
                    protocol = connection.protocol,
                    tlsVersion = connection.tlsVersion,
                    routeEchBytes = connection.routeEchBytes,
                    cfOriginMillis = header("Server-Timing")?.let { CF_ORIGIN.find(it) }?.groupValues?.get(1)?.toIntOrNull(),
                    connectionEngine = connection.engine,
                    availableCookieNames = connection.availableCookieNames?.let(::knownCookieNames),
                    // Never the page itself: its title and a short summary of its text, for a 403
                    // the edge answered without the origin — the one shape that names no reader.
                    pageSample = bodySample.takeIf {
                        "small-403" in bodyFeatures(statusCode, header("CF-Mitigated"), it) &&
                            (
                                isUnlabelledSecurityCheck(statusCode, it, header("Server"), header("Server-Timing"), header("CF-Mitigated")) ||
                                    isCapturedSecurityCheck(statusCode, it, config.markers)
                                )
                    }?.let(::pageSummary),
                ),
            )
        }
    }

    private fun bodyFeatures(statusCode: Int, cfMitigated: String?, body: String): List<String> = buildList {
        if (config.markers.challenge.any(body::contains)) add("cf-challenge")
        if (config.markers.edgeBlock.any(body::contains)) add("cf-block-page")
        if (body.contains("cf-error-details")) add("cf-error-page")
        CF_ERROR_CODE.find(body)?.let { add("cf-error-${it.groupValues[1]}") }
        if (body.contains("403 Forbidden") && body.contains("nginx")) add("nginx-forbidden")
        if (config.markers.usablePage.any(body::contains)) add("site-page")
        // The same decision the classifier makes — a waiting room's wording alone is not the
        // site's check, and the report must not say otherwise.
        if (isSiteSecurityCheckAnswer(statusCode, body, cfMitigated, config.markers)) add("site-security-check")
        if (body.contains("不支持iOS的应用内嵌浏览器", ignoreCase = true)) add("ios-webview-unsupported")
        if (statusCode == 403 && none { it.startsWith("cf-") || it.startsWith("site-") } && body.length <= PAGE_SAMPLE_CHARS) add("small-403")
    }

    private fun safeAddress(url: String): String {
        val parsed = WebUrl.parse(url)?.takeIf(::isForumUrl) ?: return "[external-host]/[redacted]"
        val defaultPort = if (parsed.scheme == "https") 443 else 80
        val port = if (parsed.port > 0 && parsed.port != defaultPort) ":${parsed.port}" else ""
        val path = parsed.path?.takeIf { kindOfPath(it) != null } ?: "/[redacted]"
        return "${parsed.scheme}://${parsed.host}$port$path"
    }

    private fun isForumUrl(url: WebUrl): Boolean =
        (url.scheme == "https" || url.scheme == "http") && url.userInfo == null && url.host?.lowercase() in hosts

    private fun kindOfPath(path: String): ForumRequestKind? = when {
        POST_PATH.matches(path) -> ForumRequestKind.POST
        path == "/search" -> ForumRequestKind.SEARCH
        else -> null
    }

    companion object {
        const val MAX_SAMPLE_BYTES = 32_768

        /** The size an unlabelled check page stays under — see [PostResponseDiagnostic.pageSample]. */
        const val PAGE_SAMPLE_CHARS = 4_096

        fun recentRecord(stored: String?, nowMillis: Long): PostResponseDiagnostic? =
            stored?.let { runCatchingExceptCancellation { Json.decodeFromString<PostResponseDiagnostic>(it) }.getOrNull() }
                ?.takeIf { nowMillis - it.recordedAtMillis <= MAX_AGE_MILLIS }

        fun encode(record: PostResponseDiagnostic): String = Json.encodeToString(record)

        fun cookieNames(header: String?): List<String> =
            knownCookieNames(header.orEmpty().split(';').map { it.substringBefore('=').trim() })

        fun responseCookieNames(header: String?): List<String> =
            header?.let { SET_COOKIE_NAME.findAll(it).map { match -> match.groupValues[1] }.toList() }.orEmpty()

        fun knownCookieNames(names: List<String>): List<String> =
            names.filter { it in COOKIE_NAMES || HMTI_COOKIE.matches(it) }.distinct().sorted()

        private const val MAX_AGE_MILLIS = 7L * 24 * 60 * 60 * 1_000
        private val POST_PATH = Regex("/post-[0-9]+-[0-9]+")
        private val CF_RAY = Regex("[a-fA-F0-9]{16}-[A-Z]{3}")
        private val COOKIE_NAMES = setOf("session", "token", "cf_clearance", "pjwt", "smac", "fog", "colorscheme", "__cf_bm", "_cfuvid")
        private val HMTI_COOKIE = Regex("^hmti_[A-Za-z0-9_]{0,32}$")
        private val SET_COOKIE_NAME = Regex("(?:^|,)\\s*([A-Za-z0-9_]+)=")
        private val CF_ERROR_CODE = Regex("""(?:cf-error-code">|data-translate="error">Error</span>\s*<span>)\s*(\d{3,4})\s*<""")
        private val CF_ORIGIN = Regex("""(?:^|,)\s*cfOrigin;dur=(\d+)\s*(?=[,;]|$)""")
    }
}

data class ForumFailureConnection(
    val sentCookieNames: List<String>? = null,
    val availableCookieNames: List<String>? = null,
    val remoteAddress: String? = null,
    val protocol: String? = null,
    val tlsVersion: String? = null,
    val routeEchBytes: Int? = null,
    val engine: String? = null,
)
