package io.github.nodyssey.data.dns

import io.github.nodyssey.core.net.AppDns
import io.github.nodyssey.core.net.SmartRoute
import io.github.nodyssey.data.diagnostics.CLOUDFLARE_TRACE_PATH
import io.github.nodyssey.data.diagnostics.ProbeRecorder
import io.github.nodyssey.data.diagnostics.ProbeStage
import io.github.nodyssey.data.diagnostics.ProbeTraceRecorder
import io.github.nodyssey.data.diagnostics.traceSni
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.DownloadResponse
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.OkHttpTransport
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.InterruptedIOException
import java.security.cert.CertificateException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLPeerUnverifiedException

/** A fresh socket, but the same DNS chain, cached routes and TLS policy as a forum request. */
internal class OkHttpDnsResolutionTester(
    private val dns: suspend () -> AppDns,
    private val client: () -> OkHttpClient,
    private val origin: String,
    private val dispatchers: AppDispatchers,
    private val clock: AppClock,
) : DnsResolutionTester {
    override suspend fun resolve(): Result<DnsResolution> = withContext(dispatchers.io) {
        runCatchingExceptCancellation {
            val resolver = dns()
            val forum = client()
            val host = origin.toHttpUrl().host
            val trace = ProbeTraceRecorder.forClient(host, forum)
            val recorder = ProbeRecorder(trace)
            val path = AtomicReference(AppDns.Path(DnsSource.UNKNOWN))
            val observed = object : Dns by resolver {
                override fun newCall(request: Dns.Request): Dns.Call {
                    if (request.hostname != host) return resolver.newCall(request)
                    return resolver.newCall(request, path::set)
                }
            }
            val probe = forum.newBuilder()
                .connectionPool(ConnectionPool(0, 1, TimeUnit.NANOSECONDS))
                .dns(trace.observe(observed))
                .eventListenerFactory { forum.eventListenerFactory.create(it) + recorder }
                .cookieJar(CookieJar.NO_COOKIES)
                .followRedirects(false)
                .cache(null)
                .callTimeout(25, TimeUnit.SECONDS)
                .build()
            val request = HttpRequest(origin + CLOUDFLARE_TRACE_PATH, headers = mapOf("Cache-Control" to "no-cache"))
            val started = clock.nowMillis()
            val result = runCatchingExceptCancellation { OkHttpTransport(probe).download(request, maxBytes = 4_096) }
            val response = result.getOrNull()
            val snapshot = trace.snapshot()
            val answer = snapshot.dnsAnswers.singleOrNull()
            val route = path.get()
            val failure = result.fold(
                onSuccess = { if (it.code in 200..299) null else ConnectionFailure.HTTP },
                onFailure = { classifyFailure(snapshot.stage, it) },
            )
            DnsResolution(
                host = host,
                addresses = answer?.addresses.orEmpty(),
                elapsedMillis = clock.nowMillis() - started,
                source = route.source,
                provider = route.provider,
                route = route.route,
                cached = route.cached,
                dnsMillis = recorder.timing(0).dnsMillis,
                echConfig = when (failure) {
                    ConnectionFailure.ECH_CONFIG -> false
                    else -> answer?.let { it.echConfigBytes > 0 }
                },
                ech = when {
                    response != null -> response.traceEch(request.url, host)
                    snapshot.stage < ProbeStage.REQUEST -> EchStatus.NOT_ESTABLISHED
                    else -> EchStatus.UNKNOWN
                },
                failure = failure,
                httpCode = response?.code,
            )
        }
    }
}

/** A DNS record or a completed TLS handshake alone cannot prove that the edge accepted ECH. */
internal fun DownloadResponse.traceEch(expectedUrl: String, host: String): EchStatus {
    val contentType = headers.entries.find { it.key.equals("Content-Type", ignoreCase = true) }?.value?.substringBefore(';')
    if (url != expectedUrl || !contentType.equals("text/plain", ignoreCase = true)) return EchStatus.UNKNOWN
    val body = bytes?.decodeToString() ?: return EchStatus.UNKNOWN
    val target = body.lineSequence().map(String::trim).singleOrNull { it.startsWith("h=") }
    if (target != "h=$host") return EchStatus.UNKNOWN
    return when (traceSni(code, body)) {
        "encrypted" -> EchStatus.ACCEPTED
        "plaintext", "off" -> EchStatus.NOT_USED
        else -> EchStatus.UNKNOWN
    }
}

private fun classifyFailure(stage: ProbeStage, error: Throwable): ConnectionFailure {
    val causes = generateSequence(error) { it.cause }.toList()
    return when {
        causes.any { it is SmartRoute.MissingEchConfig } -> ConnectionFailure.ECH_CONFIG
        stage == ProbeStage.DNS -> ConnectionFailure.DNS
        causes.any { it is CertificateException || it is SSLPeerUnverifiedException } -> ConnectionFailure.CERTIFICATE
        stage == ProbeStage.TLS -> ConnectionFailure.TLS
        stage == ProbeStage.CONNECT -> ConnectionFailure.TCP
        causes.any { it is InterruptedIOException } -> ConnectionFailure.TIMEOUT
        stage >= ProbeStage.REQUEST -> ConnectionFailure.HTTP
        else -> ConnectionFailure.OTHER
    }
}
