package io.github.nodyssey.data.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EgressComparisonTest {
    private fun trace(ip: String, colo: String = "HKG", loc: String = "HK", http: String = "http/2", tls: String = "TLSv1.3") =
        "fl=abc\nh=www.nodeseek.com\nip=$ip\nts=123\nvisit_scheme=https\nuag=x\ncolo=$colo\nhttp=$http\nloc=$loc\ntls=$tls\nsni=plaintext\nwarp=off\n"

    @Test
    fun `a v4 trace parses with its fields`() {
        val comparison = compareEgress(EgressRead.Body(trace("203.0.113.7")), EgressRead.Body(trace("198.51.100.2")))
        val answered = comparison.native as EgressSide.Answered
        assertEquals(IpFamily.V4, answered.trace.ipFamily)
        assertEquals("HKG", answered.trace.colo)
        assertEquals("HK", answered.trace.country)
        assertEquals("http/2", answered.trace.httpVersion)
        assertEquals("TLSv1.3", answered.trace.tlsVersion)
    }

    @Test
    fun `a v6 trace parses its family`() {
        val comparison = compareEgress(EgressRead.Body(trace("2001:db8::1")), EgressRead.Body(trace("2001:db8::1")))
        assertEquals(IpFamily.V6, (comparison.native as EgressSide.Answered).trace.ipFamily)
    }

    @Test
    fun `invalid field values are dropped rather than carried`() {
        val comparison =
            compareEgress(
                EgressRead.Body(trace("203.0.113.7", colo = "hk1", loc = "HKG", http = "bogus", tls = "TLSv9.9")),
                EgressRead.Body(trace("203.0.113.7")),
            )
        val answered = comparison.native as EgressSide.Answered
        assertNull(answered.trace.colo)
        assertNull(answered.trace.country)
        assertNull(answered.trace.httpVersion)
        assertNull(answered.trace.tlsVersion)
    }

    @Test
    fun `same address is true when the raw ips match`() {
        val comparison = compareEgress(EgressRead.Body(trace("203.0.113.7")), EgressRead.Body(trace("203.0.113.7")))
        assertTrue(comparison.sameAddress == true)
    }

    @Test
    fun `same address is false when they differ`() {
        val comparison = compareEgress(EgressRead.Body(trace("203.0.113.7")), EgressRead.Body(trace("198.51.100.2")))
        assertEquals(false, comparison.sameAddress)
    }

    @Test
    fun `same address is null unless both sides parsed`() {
        val comparison = compareEgress(EgressRead.Failed(EgressFailure.TIMEOUT), EgressRead.Body(trace("203.0.113.7")))
        assertNull(comparison.sameAddress)
    }

    @Test
    fun `failures pass through with their status`() {
        val comparison = compareEgress(EgressRead.Failed(EgressFailure.HTTP, 403), EgressRead.Failed(EgressFailure.NETWORK))
        assertEquals(EgressSide.Failed(EgressFailure.HTTP, 403), comparison.native)
        assertEquals(EgressSide.Failed(EgressFailure.NETWORK), comparison.webView)
    }

    @Test
    fun `a body without a valid ip is unreadable`() {
        val comparison = compareEgress(EgressRead.Body("<html>Security Check</html>"), EgressRead.Body("ip=not-an-ip\n"))
        assertEquals(EgressSide.Failed(EgressFailure.UNREADABLE), comparison.native)
        assertEquals(EgressSide.Failed(EgressFailure.UNREADABLE), comparison.webView)
    }

    @Test
    fun `malformed addresses are unreadable rather than compared`() {
        val garbage =
            listOf(
                "999.1.1.1",
                "1.2.3",
                "1.2.3.4.5",
                "256.0.0.1",
                "not:an:ip",
                ":::",
                "1::2::3",
                "1:2:3:4:5:6:7:8:9",
                "12345::1",
                "fe80::1%eth0",
                "[2001:db8::1]",
                "2001:db8:",
            )
        garbage.forEach { ip ->
            val comparison = compareEgress(EgressRead.Body(trace(ip)), EgressRead.Body(trace("203.0.113.7")))
            assertEquals(EgressSide.Failed(EgressFailure.UNREADABLE), comparison.native)
            assertNull(comparison.sameAddress)
        }
    }

    @Test
    fun `valid v6 forms are recognised`() {
        listOf("2001:db8::1", "::1", "::", "1:2:3:4:5:6:7:8").forEach { ip ->
            val comparison = compareEgress(EgressRead.Body(trace(ip)), EgressRead.Body(trace("203.0.113.7")))
            assertEquals(IpFamily.V6, (comparison.native as EgressSide.Answered).trace.ipFamily)
        }
    }

    @Test
    fun `the v4 extremes are valid`() {
        listOf("0.0.0.0", "255.255.255.255").forEach { ip ->
            val comparison = compareEgress(EgressRead.Body(trace(ip)), EgressRead.Body(trace("203.0.113.7")))
            assertEquals(IpFamily.V4, (comparison.native as EgressSide.Answered).trace.ipFamily)
        }
    }

    @Test
    fun `the same v6 address in different case compares same`() {
        val comparison = compareEgress(EgressRead.Body(trace("2001:DB8::1")), EgressRead.Body(trace("2001:db8::1")))
        assertEquals(true, comparison.sameAddress)
    }

    @Test
    fun `an invalid ip on one side leaves the comparison null`() {
        val comparison = compareEgress(EgressRead.Body(trace("999.1.1.1")), EgressRead.Body(trace("203.0.113.7")))
        assertNull(comparison.sameAddress)
    }

    @Test
    fun `more malformed addresses are unreadable`() {
        listOf("1.2.3.4::", "١.١.١.١", "::1.2.3.4:5", "1:2:3:4:5:6:7:1.2.3.4", "1:2:3:4:5:6:7:8::").forEach { ip ->
            val comparison = compareEgress(EgressRead.Body(trace(ip)), EgressRead.Body(trace("203.0.113.7")))
            assertEquals(EgressSide.Failed(EgressFailure.UNREADABLE), comparison.native)
        }
    }

    @Test
    fun `the same v6 written out in full compares same`() {
        val comparison = compareEgress(EgressRead.Body(trace("2001:db8:0:0:0:0:0:1")), EgressRead.Body(trace("2001:db8::1")))
        assertEquals(true, comparison.sameAddress)
    }

    @Test
    fun `a v4-mapped v6 compares same as the v4 it names`() {
        val comparison = compareEgress(EgressRead.Body(trace("::ffff:1.2.3.4")), EgressRead.Body(trace("1.2.3.4")))
        assertEquals(true, comparison.sameAddress)
        assertEquals(IpFamily.V4, (comparison.native as EgressSide.Answered).trace.ipFamily)
    }

    @Test
    fun `a hex-spelled v4-mapped v6 compares same as the v4 it names`() {
        val comparison = compareEgress(EgressRead.Body(trace("::ffff:102:304")), EgressRead.Body(trace("1.2.3.4")))
        assertEquals(true, comparison.sameAddress)
    }

    @Test
    fun `only the asked-for address is a trace navigation`() {
        val requested = "https://www.nodeseek.com/cdn-cgi/trace"
        assertTrue(isTraceNavigation(requested, requested))
        assertTrue(isTraceNavigation(requested, requested + "#x"))
        assertFalse(isTraceNavigation(requested, "https://example.com/cdn-cgi/trace"))
        assertFalse(isTraceNavigation(requested, "http://www.nodeseek.com/cdn-cgi/trace"))
        assertFalse(isTraceNavigation(requested, "https://www.nodeseek.com/elsewhere"))
        assertFalse(isTraceNavigation(requested, "https://www.nodeseek.com/cdn-cgi/trace?x=1"))
    }
}
