@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.plaza.core.net

import io.github.nodyssey.data.diagnostics.CLOUDFLARE_TRACE_PATH
import io.github.nodyssey.data.diagnostics.ForumFailureConnection
import io.github.nodyssey.data.diagnostics.ForumResponseDiagnostics
import io.github.nodyssey.data.dns.ConnectionFailure
import io.github.nodyssey.data.dns.DnsResolution
import io.github.nodyssey.data.dns.DnsSource
import io.github.nodyssey.data.dns.DohConfig
import io.github.nodyssey.data.dns.DohProvider
import io.github.nodyssey.data.dns.EchStatus
import io.github.nodyssey.data.dns.resolvesOverHttps
import io.github.nodyssey.data.dns.smartRouteRegion
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.ech.nodyssey_network_cancel
import io.github.plaza.core.net.ech.nodyssey_network_free
import io.github.plaza.core.net.ech.nodyssey_network_start
import io.github.plaza.core.net.ech.nodyssey_network_take
import io.github.plaza.core.toByteArray
import kotlinx.cinterop.toKString
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSURL
import platform.Foundation.NSURLSession
import kotlin.io.encoding.Base64

/**
 * A request selects a route after reading saved settings, including the first request after launch.
 * DoH-on uses app-owned DNS, TLS/ECH and connection pools. Proxy/off uses the existing URLSession.
 * Redirects stay here so each hop sees the correct native cookie jar; Rust never owns a second jar.
 */
class AppleEchTransport(
    private val fallback: HttpTransport,
    private val config: suspend () -> DohConfig,
    private val usesProxy: suspend () -> Boolean,
    private val userAgent: String,
    private val acceptLanguage: String,
    private val referer: String,
    private val sessionCookies: SessionCookies,
    private val byteSession: () -> NSURLSession,
    private val routeNetwork: suspend () -> AppleRouteNetwork,
    private val storage: NSHTTPCookieStorage = NSHTTPCookieStorage.sharedHTTPCookieStorage,
    private val forumResponses: ForumResponseDiagnostics? = null,
    private val followRedirects: Boolean = true,
) : HttpTransport {
    private val cookies = AppleCookieStore(storage)

    override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
        val settings = config()
        val diagnostics = forumResponses
        val kind = diagnostics?.requestKind(request.method, request.url)
        val encrypted = settings.resolvesOverHttps() && !usesProxy()
        val bytes = if (encrypted) executeEncrypted(request, settings, onUploadProgress, 32 * 1024 * 1024, kind != null) else null
        // URLSession owns its wire header. Sample the eligible cookies before it can apply Set-Cookie.
        val available = if (!encrypted && kind != null) ForumResponseDiagnostics.cookieNames(cookies.cookieHeader(request.url)) else null
        val response = bytes?.let { HttpResponse(it.code, it.url, it.headers, it.body.decodeToString()) }
            ?: fallback.execute(request, onUploadProgress)
        if (diagnostics != null && kind != null && response.code in 400..599) {
            val sample = response.body.take(ForumResponseDiagnostics.MAX_SAMPLE_BYTES).encodeToByteArray()
                .let { if (it.size > ForumResponseDiagnostics.MAX_SAMPLE_BYTES) it.copyOf(ForumResponseDiagnostics.MAX_SAMPLE_BYTES) else it }
            val connection = if (bytes == null) {
                ForumFailureConnection(availableCookieNames = available, engine = NativeTransportEngine.URL_SESSION.label)
            } else {
                ForumFailureConnection(
                    sentCookieNames = bytes.sentCookieNames,
                    remoteAddress = bytes.remoteAddress,
                    engine = NativeTransportEngine.RUST_ECH.label,
                )
            }
            diagnostics.record(
                kind = kind,
                requestedUrl = request.url,
                finalUrl = response.url,
                statusCode = response.code,
                header = response::header,
                bodySample = sample.decodeToString(),
                sampledBytes = sample.size,
                receivedCookieNames = ForumResponseDiagnostics.responseCookieNames(response.header("set-cookie")),
                connection = connection,
            )
        }
        return response
    }

    /** Null selects URLSession before the probe. A DoH or TLS failure never changes the route. */
    suspend fun probe(origin: String, host: String, clock: AppClock): DnsResolution? {
        val settings = config()
        if (!settings.resolvesOverHttps() || usesProxy()) return null
        val started = clock.nowMillis()
        val result = callNative(
            NativeEchInput(
                url = origin + CLOUDFLARE_TRACE_PATH,
                method = "GET",
                headers = listOf(listOf("User-Agent", userAgent), listOf("Cache-Control", "no-cache")),
                body = "",
                settings = settings.nativeSettings(),
                maxBody = 0,
                probe = true,
            ),
        )
        val facts = result.facts
        val lookup = facts.lookup
        val route = lookup?.takeIf { it.smart }?.resolver?.let { settings.smartRouteResolvers.getOrNull(it) }
        return DnsResolution(
            host = host,
            addresses = listOfNotNull(facts.ip),
            elapsedMillis = clock.nowMillis() - started,
            source = if (facts.stage == "CONFIG") DnsSource.UNKNOWN else DnsSource.DOH,
            ech = when {
                result.error == "ech_rejected" -> EchStatus.REJECTED
                facts.ech == "Accepted" -> EchStatus.ACCEPTED
                facts.ech == "Rejected" -> EchStatus.REJECTED
                facts.ech == "NotOffered" || facts.ech == "Grease" -> EchStatus.NOT_USED
                facts.ech == "NotEstablished" -> EchStatus.NOT_ESTABLISHED
                else -> EchStatus.UNKNOWN
            },
            provider = if (lookup?.smart == true) DohProvider.WEISHIAIR else lookup?.resolver?.let { settings.chain.getOrNull(it)?.preset },
            route = route?.let(::smartRouteRegion),
            cached = lookup?.cached == true,
            echConfig = lookup?.config,
            failure = when {
                result.error == "certificate_rejected" -> ConnectionFailure.CERTIFICATE
                facts.stage == "DNS" -> ConnectionFailure.DNS
                facts.stage == "ECH_CONFIG" -> ConnectionFailure.ECH_CONFIG
                facts.stage == "TCP" -> ConnectionFailure.TCP
                facts.stage == "TLS" -> ConnectionFailure.TLS
                facts.stage == "TIMEOUT" -> ConnectionFailure.TIMEOUT
                facts.stage == "HTTP" || facts.stage == "HTTP_BODY" -> ConnectionFailure.HTTP
                result.error != null -> ConnectionFailure.OTHER
                result.code !in 200..299 -> ConnectionFailure.HTTP
                else -> null
            },
            httpCode = result.code.takeIf { it != 0 },
            dnsMillis = lookup?.millis,
        )
    }

    private suspend fun DohConfig.nativeSettings(): NativeEchSettings {
        val smart = smartRouteResolvers.getOrNull(1)?.let { NativeSmartRoute(NativeEchResolver(it, emptyList()), routeNetwork()) }
        return NativeEchSettings(chain.map { NativeEchResolver(it.url, it.bootstrap) }, includeIPv6, smart)
    }

    suspend fun executeBytes(request: HttpRequest, onUploadProgress: UploadProgress? = null, maxBytes: Int = 32 * 1024 * 1024): AppleEchResponse {
        val settings = config()
        if (!settings.resolvesOverHttps() || usesProxy()) {
            require(request.method == "GET" && request.body == null)
            val response = byteSession().getBytes(request.url, maxBytes.toLong()) ?: throw SiteException(SiteError.Network)
            return AppleEchResponse(200, request.url, response.headers.toMap(), response.data.toByteArray())
        }
        return executeEncrypted(request, settings, onUploadProgress, maxBytes)
    }

    private suspend fun executeEncrypted(
        request: HttpRequest,
        settings: DohConfig,
        onUploadProgress: UploadProgress?,
        maxBytes: Int,
        observeFailure: Boolean = false,
    ): AppleEchResponse {
        var current = request
        repeat(MAX_REDIRECTS + 1) { hop ->
            sessionCookies.dropUnreplayable()
            val url = NSURL.URLWithString(current.url) ?: throw SiteException(SiteError.Network)
            val parsed = WebUrl.parse(current.url)
            if (parsed?.scheme != "https" || parsed.userInfo != null) throw SiteException(SiteError.Network)
            val headers = buildMap {
                put("User-Agent", userAgent)
                put("Accept-Language", acceptLanguage)
                if (hop == 0) put("Referer", referer)
                putAll(current.headers)
                // Read after every redirect, including cookies set by a successful credentials POST.
                if (keys.none { it.equals("Cookie", true) }) cookies.cookieHeader(current.url)?.let { put("Cookie", it) }
            }.toMutableMap()
            val body = current.body?.toNSData()?.toByteArray() ?: ByteArray(0)
            when (val payload = current.body) {
                is HttpBody.Text -> headers["Content-Type"] = payload.contentType
                is HttpBody.Multipart -> headers["Content-Type"] = "multipart/form-data; boundary=----NodysseyFormBoundary7MA4YWxkTrZu0gW"
                else -> Unit
            }
            val nativeSettings = settings.nativeSettings()
            val input = NativeEchInput(current.url, current.method, headers.map { listOf(it.key, it.value) }, Base64.encode(body), nativeSettings, maxBytes)
            val result = callNative(input)
            if (current.body != null) onUploadProgress?.invoke(1f)
            result.headers.filter { it[0].equals("set-cookie", true) }.forEach { cookies.setCookie(current.url, it[1]) }
            sessionCookies.dropUnreplayable()
            val responseHeaders = result.headers.groupBy({ it[0].lowercase() }, { it[1] }).mapValues { it.value.joinToString(",") }
            val location = responseHeaders["location"]
            if (!followRedirects || result.code !in REDIRECTS || location == null) {
                val sentCookieNames = if (observeFailure && result.code in 400..599) {
                    ForumResponseDiagnostics.cookieNames(headers.entries.firstOrNull { it.key.equals("Cookie", true) }?.value)
                } else {
                    null
                }
                return AppleEchResponse(result.code, current.url, responseHeaders, Base64.decode(result.body), result.facts.ip, sentCookieNames)
            }
            if (hop == MAX_REDIRECTS) throw SiteException(SiteError.Network)
            val target = NSURL.URLWithString(location, relativeToURL = url)?.absoluteURL?.absoluteString
                ?: throw SiteException(SiteError.Network)
            current = redirectRequest(current, target, result.code) ?: throw SiteException(SiteError.Network)
        }
        error("unreachable")
    }

    private suspend fun callNative(input: NativeEchInput): NativeEchOutput {
        val id = nodyssey_network_start(Json.encodeToString(input))
        if (id == 0uL) throw nativeFailure("CONFIG", "native_capacity_or_input", "NotEstablished")
        try {
            return withTimeout(40_000) {
                while (true) {
                    val pointer = nodyssey_network_take(id)
                    if (pointer != null) {
                        val text = try {
                            pointer.toKString()
                        } finally {
                            nodyssey_network_free(pointer)
                        }
                        val result = Json.decodeFromString<NativeEchOutput>(text)
                        if (!input.probe && result.error != null) throw nativeFailure(result.facts.stage, result.error, result.facts.ech)
                        return@withTimeout result
                    }
                    delay(25)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } finally {
            // Safe after completion too. Cancellation drops an in-flight request and its sensitive body.
            nodyssey_network_cancel(id)
        }
    }

    private fun nativeFailure(stage: String, reason: String, ech: String): SiteException = SiteException(
        SiteError.Network,
        diagnostics = TransportFailureDiagnostics(
            platformVersion = NSProcessInfo.processInfo.operatingSystemVersionString,
            errors = emptyList(),
            engine = NativeTransportEngine.RUST_ECH,
            connection = EncryptedConnectionDiagnostics.fromNative(stage, reason, ech),
        ),
    )

    private companion object {
        const val MAX_REDIRECTS = 10
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

data class AppleEchResponse(
    val code: Int,
    val url: String,
    val headers: Map<String, String>,
    val body: ByteArray,
    val remoteAddress: String? = null,
    internal val sentCookieNames: List<String>? = null,
)

@Serializable private data class NativeEchResolver(val url: String, val bootstrap: List<String>)

/** A path update retires the old connection pool even if the interface type did not change. */
@Serializable data class AppleRouteNetwork(val transport: String, val generation: Long, val directory: String)

@Serializable private data class NativeSmartRoute(val alternate: NativeEchResolver, val network: AppleRouteNetwork)

@Serializable private data class NativeEchSettings(val resolvers: List<NativeEchResolver>, val ipv6: Boolean, val smart: NativeSmartRoute?)

@Serializable private data class NativeEchInput(
    val url: String,
    val method: String,
    val headers: List<List<String>>,
    val body: String,
    val settings: NativeEchSettings,
    @kotlinx.serialization.SerialName("max_body") val maxBody: Int,
    val probe: Boolean = false,
)

@Serializable private data class NativeLookup(val resolver: Int?, val smart: Boolean, val cached: Boolean, val config: Boolean, val millis: Long?)

@Serializable private data class NativeEchFacts(val stage: String, val ech: String, val ip: String? = null, val lookup: NativeLookup? = null)

@Serializable private data class NativeEchOutput(val code: Int, val headers: List<List<String>>, val body: String, val error: String? = null, val facts: NativeEchFacts)
