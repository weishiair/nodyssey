package io.github.nodyssey.ios

import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.proxy.ProxyConfig
import io.github.nodyssey.data.proxy.ProxyConnectionFailure
import io.github.nodyssey.data.proxy.ProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxyType
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.NSUrlSessionTransport
import io.github.plaza.core.net.ProxyRoute
import io.github.plaza.core.net.ProxyRouteType
import io.github.plaza.core.net.appleEphemeralUrlSession
import io.github.plaza.core.runCatchingExceptCancellation

internal fun ProxyConfig.toProxyRoute() = ProxyRoute(
    type = when (type) {
        ProxyType.HTTP -> ProxyRouteType.HTTP
        ProxyType.SOCKS -> ProxyRouteType.SOCKS
    },
    host = host,
    port = port,
    username = username,
    password = password,
)

/**
 * The public category list needs neither the account's cookies nor a signature.
 * NSUrlSessionTransport maps NSError to SiteError.Network before classification.
 */
class IosProxyConnectionTester(
    private val userAgent: String,
    private val acceptLanguage: String,
    private val dispatchers: AppDispatchers,
) : ProxyConnectionTester {
    override suspend fun test(config: ProxyConfig): Result<Unit> = runCatchingExceptCancellation {
        val session = appleEphemeralUrlSession(userAgent, acceptLanguage, proxy = config.toProxyRoute())
        try {
            NodeSeekJsonClient(NSUrlSessionTransport { session }, dispatchers)
                .getJson(NodeSeekJsonClient.PATH_CATEGORIES)
            Unit
        } finally {
            session.finishTasksAndInvalidate()
        }
    }

    override fun classify(failure: Throwable): ProxyConnectionFailure =
        ProxyConnectionFailure(
            kind = ProxyConnectionFailure.Kind.OTHER,
            // `simpleName` on Native is the class name without its package, the same thing
            // `javaClass.simpleName` gives the Android side.
            exceptionName = failure::class.simpleName ?: "Throwable",
        )
}
