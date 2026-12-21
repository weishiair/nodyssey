package io.github.nodyssey.data.proxy

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.core.net.WebViewProxyTunnel
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.BrowserHeadersInterceptor
import io.github.plaza.core.net.OkHttpTransport
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Android sockets use the process-wide SOCKS authenticator, which knows only the saved credentials.
 * Keep using the CONNECT adapter until per-socket SOCKS credentials are supported.
 */
class NetworkProxyConnectionTester(
    private val userAgent: String,
    private val acceptLanguage: String,
    private val dispatchers: AppDispatchers,
) : ProxyConnectionTester {
    override suspend fun test(config: ProxyConfig): Result<Unit> = runCatchingExceptCancellation {
        withContext(dispatchers.io) {
            WebViewProxyTunnel(config, onlyHost = URI(NodeSeekSite.BASE_URL).host).use { tunnel ->
                val client = OkHttpClient
                    .Builder()
                    .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", tunnel.port)))
                    .addInterceptor(BrowserHeadersInterceptor(userAgent, acceptLanguage))
                    .followRedirects(false)
                    .build()
                try {
                    NodeSeekJsonClient(OkHttpTransport(client), dispatchers)
                        .getJson(NodeSeekJsonClient.PATH_CATEGORIES)
                    Unit
                } catch (failure: SiteException) {
                    throw tunnel.connectionFailure ?: failure
                } finally {
                    client.connectionPool.evictAll()
                    client.dispatcher.executorService.shutdown()
                }
            }
        }
    }

    override fun classify(failure: Throwable): ProxyConnectionFailure = failure.toProxyConnectionFailure()
}

/**
 * Finds the actionable transport cause without exposing exception messages, which can contain a
 * private proxy hostname or destination URL.
 */
fun Throwable.toProxyConnectionFailure(): ProxyConnectionFailure {
    val causes = generateSequence(this) { it.cause }.toList()
    val diagnosed =
        causes.firstOrNull(Throwable::isSocksAuthenticationFailure)
            ?: causes.firstOrNull { it is UnknownHostException }
            ?: causes.firstOrNull { it is SocketTimeoutException || it is InterruptedIOException }
            ?: causes.firstOrNull { it is ConnectException }
            ?: causes.firstOrNull { it is SSLException }
            ?: causes.firstOrNull { it is SocketException }
            ?: causes.last()

    val kind =
        when {
            diagnosed.isSocksAuthenticationFailure() -> ProxyConnectionFailure.Kind.SOCKS_AUTHENTICATION

            diagnosed is UnknownHostException -> ProxyConnectionFailure.Kind.DNS

            diagnosed is SocketTimeoutException || diagnosed is InterruptedIOException ->
                ProxyConnectionFailure.Kind.TIMEOUT

            diagnosed is ConnectException || diagnosed is SocketException -> ProxyConnectionFailure.Kind.CONNECTION

            diagnosed is SSLException -> ProxyConnectionFailure.Kind.TLS

            else -> ProxyConnectionFailure.Kind.OTHER
        }
    return ProxyConnectionFailure(kind, diagnosed.javaClass.simpleName)
}

private fun Throwable.isSocksAuthenticationFailure(): Boolean =
    this is SocketException &&
        message.orEmpty().contains("SOCKS", ignoreCase = true) &&
        message.orEmpty().contains("auth", ignoreCase = true)
