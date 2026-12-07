package io.github.nodyssey.data.diagnostics

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.REQUEST_ID_HEADER
import io.github.plaza.core.runCatchingExceptCancellation
import okhttp3.Interceptor
import okhttp3.Response
import java.net.Proxy

internal class PostResponseDiagnosticStore(
    private val preferences: SharedPreferences,
    private val clock: AppClock,
) {
    @Synchronized
    fun save(record: PostResponseDiagnostic, kind: ForumRequestKind = ForumRequestKind.POST) {
        val key = key(kind)
        if (read(kind)?.recordedAtMillis?.let { it > record.recordedAtMillis } == true) return
        preferences.edit { putString(key, ForumResponseDiagnostics.encode(record)) }
    }

    @Synchronized
    fun read(kind: ForumRequestKind = ForumRequestKind.POST): PostResponseDiagnostic? {
        val key = key(kind)
        val stored = preferences.getString(key, null) ?: return null
        return ForumResponseDiagnostics.recentRecord(stored, clock.nowMillis()).also {
            if (it == null) preferences.edit { remove(key) }
        }
    }

    /**
     * Stamps the recovery outcome onto the record the same refusal just wrote — only that one: a
     * record another read has written since, even of the same address, is not this recovery's to
     * mark. [requestKey] is the read's [REQUEST_ID_HEADER].
     */
    @Synchronized
    fun noteRecovery(step: String, requestKey: String, kind: ForumRequestKind = ForumRequestKind.POST) {
        val record = read(kind)
            ?.takeIf { it.requestKey == requestKey && clock.nowMillis() - it.recordedAtMillis < RECOVERY_WINDOW_MILLIS }
            ?: return
        preferences.edit { putString(key(kind), ForumResponseDiagnostics.encode(record.copy(recovery = step))) }
    }

    @Synchronized
    fun clear(kind: ForumRequestKind = ForumRequestKind.POST) = preferences.edit { remove(key(kind)) }

    private companion object {
        const val RECOVERY_WINDOW_MILLIS = 60_000L
    }

    private fun key(kind: ForumRequestKind) = when (kind) {
        ForumRequestKind.POST -> "last_failure"
        ForumRequestKind.SEARCH -> "last_search_failure"
    }
}

/** Records decompressed error features and the final hop's actual Cookie names and route. */
internal class PostResponseDiagnosticsInterceptor(private val diagnostics: ForumResponseDiagnostics) : Interceptor {
    val connectionInterceptor = Interceptor { chain ->
        chain.request().tag(WireTrace::class.java)?.let { trace ->
            val connection = chain.connection()
            trace.connection = ForumFailureConnection(
                sentCookieNames = ForumResponseDiagnostics.cookieNames(chain.request().header("Cookie")),
                remoteAddress = connection?.route()?.takeIf { it.proxy.type() == Proxy.Type.DIRECT }?.socketAddress?.address?.hostAddress,
                protocol = connection?.protocol()?.toString(),
                tlsVersion = connection?.handshake()?.tlsVersion?.javaName,
                routeEchBytes = connection?.route()?.echConfigList?.size ?: 0,
            )
        }
        chain.proceed(chain.request())
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        // The read's id is for the record only; it never reaches the wire.
        val requestId = chain.request().header(REQUEST_ID_HEADER)
        val request = chain.request().newBuilder().removeHeader(REQUEST_ID_HEADER).build()
        val kind = diagnostics.requestKind(request.method, request.url.toString()) ?: return chain.proceed(request)
        val trace = WireTrace()
        val response = chain.proceed(request.newBuilder().tag(WireTrace::class.java, trace).build())
        if (response.code in 400..599) {
            runCatchingExceptCancellation {
                val sample = response.peekBody(ForumResponseDiagnostics.MAX_SAMPLE_BYTES.toLong())
                val sampledBytes = sample.contentLength().toInt()
                diagnostics.record(
                    kind = kind,
                    requestedUrl = request.url.toString(),
                    finalUrl = response.request.url.toString(),
                    statusCode = response.code,
                    header = { response.header(it) },
                    bodySample = sample.string(),
                    sampledBytes = sampledBytes,
                    receivedCookieNames = response.headers.values("Set-Cookie").map { it.substringBefore('=').trim() },
                    connection = trace.connection,
                    requestKey = requestId,
                )
            }
        }
        return response
    }

    private class WireTrace {
        var connection = ForumFailureConnection()
    }
}
