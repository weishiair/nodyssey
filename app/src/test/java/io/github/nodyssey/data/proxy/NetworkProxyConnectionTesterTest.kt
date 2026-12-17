package io.github.nodyssey.data.proxy

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.AppProxySelector
import io.github.nodyssey.core.net.LiveProxyConfig
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI

class NetworkProxyConnectionTesterTest {
    @Test
    fun `a pending SOCKS probe uses the draft while ordinary traffic still reaches the saved HTTP proxy`() = runBlocking {
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, loopback).use { saved ->
            ServerSocket(0, 1, loopback).use { draft ->
                saved.soTimeout = 5000
                draft.soTimeout = 5000
                val original = ProxyConfig(enabled = true, host = "127.0.0.1", port = saved.localPort)
                val live = LiveProxyConfig(this, flowOf(original))
                yield()
                val client = OkHttpClient.Builder().proxySelector(AppProxySelector(live, ProxyClientKind.FORUM)).build()
                val tester = NetworkProxyConnectionTester("test", "en", AppDispatchers())
                val probe = async(Dispatchers.IO) {
                    tester.test(original.copy(type = ProxyType.SOCKS, port = draft.localPort, username = "b", password = "x"))
                }
                draft.accept().use { proxy ->
                    proxy.soTimeout = 5000
                    val input = proxy.getInputStream()
                    assertEquals(listOf(5, 1, 2), List(3) { input.read() })
                    proxy.getOutputStream().write(byteArrayOf(5, 2))
                    assertEquals(listOf(1, 1, 'b'.code, 1, 'x'.code), List(5) { input.read() })
                    val regular = async(Dispatchers.IO) {
                        val request = Request.Builder().url("http://forum.invalid/").build()
                        client.newCall(request).execute().use { it.code }
                    }
                    saved.accept().use { socket ->
                        socket.soTimeout = 5000
                        assertEquals("GET http://forum.invalid/ HTTP/1.1", socket.getInputStream().bufferedReader().readLine())
                        socket.getOutputStream().write("HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                    assertEquals(204, regular.await())
                    proxy.getOutputStream().write(byteArrayOf(1, 1))
                }
                val failure = checkNotNull(probe.await().exceptionOrNull())
                assertEquals(ProxyConnectionFailure.Kind.SOCKS_AUTHENTICATION, tester.classify(failure).kind)
            }
        }
    }

    @Test
    fun `HTTP probe tunnels the forum host through the draft without direct fallback`() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { draft ->
            draft.soTimeout = 5000
            val tester = NetworkProxyConnectionTester("test", "en", AppDispatchers())
            val probe = async(Dispatchers.IO) {
                tester.test(ProxyConfig(enabled = true, host = "127.0.0.1", port = draft.localPort))
            }
            draft.accept().use { socket ->
                socket.soTimeout = 5000
                val request = socket.getInputStream().bufferedReader().readLine()
                assertEquals("CONNECT ${URI(NodeSeekSite.BASE_URL).host}:443 HTTP/1.1", request)
                socket.getOutputStream().write("HTTP/1.1 403 Forbidden\r\n\r\n".toByteArray())
            }
            assertTrue(probe.await().isFailure)
        }
    }
}
