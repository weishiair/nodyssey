package io.github.nodyssey.core.net

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.data.dns.ConnectionFailure
import io.github.nodyssey.data.dns.DnsSource
import io.github.nodyssey.data.dns.DohConfig
import io.github.nodyssey.data.dns.DohProvider
import io.github.nodyssey.data.dns.EchStatus
import io.github.nodyssey.data.dns.OkHttpDnsResolutionTester
import io.github.nodyssey.data.dns.SmartRouteRegion
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.Address
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Route
import okio.ByteString.Companion.encodeUtf8
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SmartRouteTest {
    private val host = "www.nodeseek.com"
    private val request = Dns.Request(host)
    private val first = Dns.Record.IpAddress(host, InetAddress.getByName("192.0.2.1"))
    private val second = Dns.Record.IpAddress(host, InetAddress.getByName("192.0.2.2"))
    private val metadata = Dns.Record.ServiceMetadata(host, echConfigList = "ech".encodeUtf8())
    private val preferences = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("routes", Context.MODE_PRIVATE)
    private val config = MutableStateFlow(DohConfig())
    private val client = OkHttpClient()
    private val call = client.newCall(Request.Builder().url("https://$host/").build())
    private var network = 1L
    private var now = 100L
    private var queries = 0

    private fun TestScope.dns(answer: suspend (String) -> List<Dns.Record>): Pair<AppDns, SmartRoute> {
        val resolver = { spec: DohResolverSpec ->
            object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = error("lost HTTPS records")

                override fun newCall(request: Dns.Request) = AppDnsCall(backgroundScope, request) {
                    queries++
                    answer(spec.url)
                }
            }
        }
        val route = SmartRoute(backgroundScope, preferences, { now }, { network }, resolver)
        return AppDns(backgroundScope, config, resolver, smartRoute = route) to route
    }

    @Test
    fun `cold requests share a race and cancelling one leaves the other connected`() = runTest {
        var slowCancelled = false
        val (dns, _) = dns { url ->
            if (url == DohProvider.WEISHIAIR.url) {
                try {
                    awaitCancellation()
                } finally {
                    slowCancelled = true
                }
            }
            delay(10)
            listOf(second, metadata)
        }
        val cold = dns.newCall(request)
        val reader = async { cold.awaitRecords() }
        val other = async { dns.newCall(request).awaitRecords() }
        runCurrent()
        reader.cancel()
        runCurrent()
        assertFalse(slowCancelled)
        assertEquals(listOf(second, metadata), other.await())
        assertTrue(slowCancelled)
        assertEquals(2, queries)
    }

    @Test
    fun `a quick IP alone cannot displace an answer with matching ECH and disabling restores the single resolver`() = runTest {
        val (dns, _) = dns { url ->
            if (url == DohProvider.WEISHIAIR.url) return@dns listOf(first)
            delay(10)
            listOf(second, metadata)
        }
        lateinit var path: AppDns.Path
        assertEquals(listOf(second, metadata), dns.newCall(request) { path = it }.awaitRecords())
        assertEquals(SmartRouteRegion.JAPAN, path.route)
        assertFalse(path.cached)
        dns.newCall(request) { path = it }.awaitRecords()
        assertEquals(SmartRouteRegion.JAPAN, path.route)
        assertTrue(path.cached)
        assertEquals(listOf(first), dns.newCall(Dns.Request(host, 8443)).awaitRecords())
        assertEquals(listOf(first), dns.newCall(Dns.Request("other.example")).awaitRecords())
        config.value = config.value.copy(smartRoute = false)
        runCurrent()
        assertEquals(listOf(first), dns.newCall(request).awaitRecords())
    }

    @Test
    fun `strict DNS rejects combining IP and ECH from different providers`() = runTest {
        val (dns, _) = dns { url -> if (url == DohProvider.WEISHIAIR.url) listOf(first) else listOf(metadata) }
        val error = runCatching { dns.newCall(request).awaitRecords() }.exceptionOrNull()
        assertTrue(error is SmartRoute.MissingEchConfig)
    }

    @Test
    fun `connection probe preserves the forum listener and distinguishes missing ECH from no DNS reply`() = runTest {
        var hasAddress = true
        val (dns, route) = dns {
            if (!hasAddress) throw IOException("resolver unavailable")
            listOf(Dns.Record.IpAddress(host, InetAddress.getLoopbackAddress()))
        }
        val failures = mutableListOf<String>()
        val observer = object : EventListener() {
            override fun callFailed(call: Call, ioe: IOException) {
                failures += call.request().url.encodedPath
            }
        }
        val forum = client.newBuilder()
            .proxy(Proxy.NO_PROXY)
            .eventListenerFactory { route.create(it) + observer }
            .build()
        val tester = OkHttpDnsResolutionTester({ dns }, { forum }, "https://$host", AppDispatchers(), AppClock.System)
        val missing = tester.resolve().getOrThrow()
        assertEquals(DnsSource.DOH, missing.source)
        assertEquals(ConnectionFailure.ECH_CONFIG, missing.failure)
        assertEquals(false, missing.echConfig)
        assertEquals(EchStatus.NOT_ESTABLISHED, missing.ech)

        hasAddress = false
        val failed = tester.resolve().getOrThrow()
        assertEquals(ConnectionFailure.DNS, failed.failure)
        assertEquals(null, failed.echConfig)
        assertEquals(listOf("/cdn-cgi/trace", "/cdn-cgi/trace"), failures)
    }

    @Test
    fun `only the authenticated winner survives restart and a failed reconnect retires it`() = runTest {
        val (dns, route) = dns { listOf(first, second, metadata) }
        dns.newCall(request).awaitRecords()
        assertTrue(preferences.all.isEmpty())
        val listener = route.create(call)
        listener.dnsEnd(call, host, listOf(first.address, second.address))
        listener.connectionAcquired(call, connectedToSecond())
        val beforeRestart = queries
        val (restarted, restored) = dns { listOf(first, metadata) }
        assertEquals(listOf(second, first, metadata), restarted.newCall(request).awaitRecords())
        assertEquals(beforeRestart, queries)
        val reconnect = restored.create(call)
        reconnect.dnsEnd(call, host, listOf(second.address, first.address))
        reconnect.callFailed(call, IOException("handshake failed"))
        assertEquals(listOf(first, metadata), restarted.newCall(request).awaitRecords())
        assertTrue(queries > beforeRestart)
    }

    @Test
    fun `network changes and expiry each require a fresh answer`() = runTest {
        var ip = first
        val (dns, _) = dns { listOf(ip, metadata) }
        assertEquals(first, dns.newCall(request).awaitRecords().first())
        ip = second
        network++
        assertEquals(second, dns.newCall(request).awaitRecords().first())
        ip = first
        now += 30 * 60_000L
        assertEquals(first, dns.newCall(request).awaitRecords().first())
    }

    private fun connectedToSecond() = object : Connection {
        override fun route(): Route {
            val address = with(client) {
                Address(host, 443, dns, socketFactory, sslSocketFactory, hostnameVerifier, certificatePinner, proxyAuthenticator, proxy, protocols, connectionSpecs, proxySelector)
            }
            return Route(address, Proxy.NO_PROXY, InetSocketAddress(second.address, 443), metadata.echConfigList)
        }

        override fun protocol() = Protocol.HTTP_2

        override fun socket() = error("not used")

        override fun handshake() = error("not used")
    }
}
