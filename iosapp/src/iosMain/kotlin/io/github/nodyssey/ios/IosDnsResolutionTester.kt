package io.github.nodyssey.ios

import io.github.nodyssey.data.dns.DnsResolution
import io.github.nodyssey.data.dns.DnsResolutionTester
import io.github.nodyssey.data.dns.DnsSource
import io.github.nodyssey.data.dns.EchStatus
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.AppleEchTransport
import io.github.plaza.core.net.remoteAddressOf
import io.github.plaza.core.runCatchingExceptCancellation
import platform.Foundation.NSURLSession

/** Probe the selected native transport and report its connected address; proxy/off keeps URLSession. */
class IosDnsResolutionTester(
    private val session: () -> NSURLSession,
    private val url: String,
    private val host: String,
    private val clock: AppClock,
    private val transport: () -> AppleEchTransport,
) : DnsResolutionTester {
    override suspend fun resolve(): Result<DnsResolution> =
        runCatchingExceptCancellation {
            transport().probe(url, host, clock)?.let { return@runCatchingExceptCancellation it }
            val started = clock.nowMillis()
            val address = session().remoteAddressOf(url)
            DnsResolution(
                host = host,
                addresses = listOfNotNull(address),
                elapsedMillis = clock.nowMillis() - started,
                source = DnsSource.SYSTEM,
                ech = EchStatus.UNKNOWN,
            )
        }
}
