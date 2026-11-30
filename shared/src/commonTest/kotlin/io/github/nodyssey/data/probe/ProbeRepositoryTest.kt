package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.github.nodyssey.core.html.Fixtures
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.RecordingTransport
import io.github.plaza.core.net.UploadProgress
import io.github.plaza.core.net.httpResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ProbeRepositoryTest {
    @Test
    fun `Komari joins reports by node ID and distinguishes missing reports from offline servers`() = runTest {
        val transport = RecordingTransport(httpResponse(KOMARI_NODES), httpResponse(Fixtures.load("probe/komari-latest.json")))
        val repository = Fixture(this, transport).repository()
        repository.save(null, "Lab", "PROBE.example/", ProbeKind.KOMARI)

        val panel = repository.panels.first().single()
        assertEquals("https://probe.example", panel.address)
        assertEquals(
            listOf("GET" to "https://probe.example/api/nodes", "POST" to "https://probe.example/api/rpc2"),
            transport.requests.map { it.method to it.url },
        )
        val nodes = panel.snapshot.nodes.associateBy { it.id }
        val online = nodes.getValue("first")
        assertEquals(true, online.online)
        assertEquals(12.5, online.cpuPercent)
        assertEquals(8_589_934_592L, online.memoryTotal)
        assertEquals(1024L, online.downloadRate)
        assertEquals(
            listOf(ProbeLatency("Tokyo", 23, 2.5), ProbeLatency("Singapore", null, 100.0)),
            online.latencies,
        )
        assertEquals(Instant.parse("2026-11-10T05:53:54.212837449Z").toEpochMilliseconds(), online.sampledAt)
        assertEquals(false, nodes.getValue("second").online)
        assertNull(nodes.getValue("third").online)
        assertNull(nodes.getValue("third").cpuPercent)
    }

    @Test
    fun `Monitor treats an online node without a sample as online and preserves zero readings`() = runTest {
        val transport = RecordingTransport(httpResponse(MONITOR_NODES))
        val repo = Fixture(this, transport).repository()
        repo.save(null, "", "https://probe.example:8443", ProbeKind.MONITOR)

        val panel = repo.panels.first().single()
        val (online, sampled) = panel.snapshot.nodes
        assertEquals("probe.example", panel.name)
        assertEquals("https://probe.example:8443/api/nodes", transport.request?.url)
        assertEquals(true, online.online)
        assertNull(online.cpuPercent)
        assertNull(online.sampledAt)
        assertEquals(false, sampled.online)
        assertEquals(0.0, sampled.cpuPercent)
        assertEquals(0L, sampled.downloadRate)
        assertEquals(8192L, sampled.uploadRate)
        assertEquals(1_794_290_034_000L, sampled.sampledAt)
    }

    @Test
    fun `Monitor uses the newest bucket for each target and keeps all-timeout buckets empty`() = runTest {
        val transport = RecordingTransport(
            httpResponse(MONITOR_NODES),
            httpResponse(Fixtures.load("probe/monitor-ping.json")),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)

        val panel = repo.panels.first().single()
        assertEquals(
            listOf(ProbeLatency("Tokyo", null, 35.5), ProbeLatency("Singapore", 0, 0.0)),
            repo.monitorLatencies(panel, panel.snapshot.nodes.last()),
        )
        assertEquals("https://probe.example/api/nodes/2/metrics?hours=1&series=ping", transport.last.url)
    }

    @Test
    fun `invalid addresses send no request and a private panel is never added`() = runTest {
        val transport = RecordingTransport(httpResponse("""{"message":"Private site is enabled"}""", 401))
        val repo = Fixture(this, transport).repository()
        for (address in listOf("http://probe.example", "https://user@probe.example", "https://probe.example/?key=x")) {
            assertEquals(ProbeError.ADDRESS, assertFailsWith<ProbeException> { repo.save(null, "", address, ProbeKind.KOMARI) }.error)
        }
        assertTrue(transport.requests.isEmpty())
        val denied = assertFailsWith<ProbeException> { repo.save(null, "", "probe.example", ProbeKind.KOMARI) }
        assertEquals(ProbeError.ACCESS, denied.error)
        assertTrue(repo.panels.first().isEmpty())
    }

    @Test
    fun `a failed refresh preserves the last saved snapshot and a later success clears the error`() = runTest {
        val transport = RecordingTransport(
            httpResponse(MONITOR_NODES),
            httpResponse("<html>Bad gateway</html>", 502),
            httpResponse("""{"nodes":[]}"""),
        )
        val fixture = Fixture(this, transport)
        val repo = fixture.repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val first = repo.panels.first().single()
        fixture.now += 30_000
        repo.refresh(first)

        val reopened = fixture.repository()
        val cached = reopened.panels.first().single()
        assertEquals(ProbeError.NETWORK, cached.refreshError)
        assertEquals(first.snapshot, cached.snapshot)

        reopened.refresh(cached)
        val fresh = reopened.panels.first().single()
        assertNull(fresh.refreshError)
        assertEquals(fixture.now, fresh.snapshot.fetchedAt)
        assertTrue(fresh.snapshot.nodes.isEmpty())
    }

    @Test
    fun `a refresh from the previous address cannot overwrite an edited panel`() = runTest {
        val refreshStarted = CompletableDeferred<Unit>()
        val allowRefresh = CompletableDeferred<Unit>()
        val transport = object : HttpTransport {
            private var firstRequest = true

            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                if (request.url == "https://new.example/api/nodes") {
                    return httpResponse("""{"nodes":[{"id":9,"name":"Replacement","online":true}]}""")
                }
                if (firstRequest) {
                    firstRequest = false
                    return httpResponse(MONITOR_NODES)
                }
                refreshStarted.complete(Unit)
                allowRefresh.await()
                return httpResponse("""{"nodes":[]}""")
            }
        }
        val repo = Fixture(this, transport).repository()
        repo.save(null, "", "probe.example", ProbeKind.MONITOR)
        val panel = repo.panels.first().single()
        val refresh = launch { repo.refresh(panel) }
        refreshStarted.await()
        repo.save(panel.id, "Moved", "new.example", ProbeKind.MONITOR)
        allowRefresh.complete(Unit)
        refresh.join()
        val updated = repo.panels.first().single()
        assertEquals("https://new.example", updated.address)
        assertEquals("Replacement", updated.snapshot.nodes.single().name)
    }

    @Test
    fun `Komari history reads byte units and keeps ping timeouts distinct from zero latency`() = runTest {
        val transport = RecordingTransport(
            httpResponse(KOMARI_NODES),
            httpResponse(Fixtures.load("probe/komari-latest.json")),
            httpResponse(Fixtures.load("probe/komari-load-history.json")),
            httpResponse(Fixtures.load("probe/komari-ping-history.json")),
        )
        val fixture = Fixture(this, transport)
        val repo = fixture.repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.KOMARI)
        val panel = repo.panels.first().single()
        val node = panel.snapshot.nodes.first()
        val resources = repo.history(panel, node, ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.RESOURCES)
        assertEquals("https://probe.example/api/records/load?uuid=first&hours=6", transport.last.url)
        assertEquals(fixture.now, resources.endAt)
        val recordedAt = Instant.parse("2026-11-10T06:48:00Z").toEpochMilliseconds()
        assertEquals(
            listOf(ProbeResourceRecord(recordedAt, 25.5, 4_294_967_296L, 9_020_552_704L, 120_165, 123_687)),
            resources.resources,
        )

        val ping = repo.history(panel, node, ProbeHistoryRange.ONE_DAY, ProbeHistoryKind.LATENCY)
        val rpc = Json.parseToJsonElement((transport.last.body as HttpBody.Text).content).jsonObject
        val params = rpc.getValue("params").jsonObject
        assertEquals("POST", transport.last.method)
        assertEquals("common:getRecords", rpc.getValue("method").jsonPrimitive.content)
        assertEquals("first", params.getValue("uuid").jsonPrimitive.content)
        assertEquals("ping", params.getValue("type").jsonPrimitive.content)
        assertEquals(24, params.getValue("hours").jsonPrimitive.int)
        assertEquals(
            listOf(ProbeLatencyRecord(recordedAt, 0), ProbeLatencyRecord(recordedAt + 60_000L, null)),
            ping.latency.single().records,
        )
        assertEquals("Tokyo", ping.latency.single().name)
        assertEquals(60_000L, ping.latency.single().intervalMillis)
    }

    @Test
    fun `Monitor history keeps time buckets and separates metrics from named ping targets`() = runTest {
        val transport = RecordingTransport(
            httpResponse(MONITOR_NODES),
            httpResponse(Fixtures.load("probe/monitor-resource-history.json")),
            httpResponse(Fixtures.load("probe/monitor-ping.json")),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val panel = repo.panels.first().single()
        val node = panel.snapshot.nodes.last()
        val resources = repo.history(panel, node, ProbeHistoryRange.ONE_DAY, ProbeHistoryKind.RESOURCES)
        assertEquals("https://probe.example/api/nodes/2/metrics?hours=24&points=180&series=metrics", transport.last.url)
        assertEquals(480_000L, resources.resourceIntervalMillis)
        assertEquals(
            listOf(ProbeResourceRecord(1_794_290_040_000L, 20.5, 6_442_450_944, 10_737_418_240, 4096, 0)),
            resources.resources,
        )

        val ping = repo.history(panel, node, ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.LATENCY)
        assertEquals("https://probe.example/api/nodes/2/metrics?hours=6&points=180&series=ping", transport.last.url)
        val tokyo = ping.latency.first()
        assertEquals("Tokyo", tokyo.name)
        assertEquals(60_000L, tokyo.intervalMillis)
        assertEquals(
            listOf(ProbeLatencyRecord(1_794_289_980_000L, 37), ProbeLatencyRecord(1_794_290_040_000L, null)),
            tokyo.records,
        )
        assertEquals(listOf(ProbeLatencyRecord(1_794_290_040_000L, 0)), ping.latency.last().records)
    }

    @Test
    fun `CFSM scales MB and GB units, filters hidden nodes, computes freshness and reads history`() = runTest {
        val transport = RecordingTransport(
            httpResponse(Fixtures.load("probe/cfsm-servers.json")),
            httpResponse(Fixtures.load("probe/cfsm-history.json")),
        )
        val fixture = Fixture(this, transport).apply { now = 1_800_000_060_000L }
        val repo = fixture.repository()
        repo.save(null, "CF Panel", "cf.example", ProbeKind.CFSM)

        val panel = repo.panels.first().single()
        assertEquals(listOf("node-stale", "node-hk"), panel.snapshot.nodes.map { it.id })
        val stale = panel.snapshot.nodes.first()
        val hk = panel.snapshot.nodes.last()
        assertEquals(false, stale.online)
        assertEquals(true, hk.online)
        assertEquals(18.5, hk.cpuPercent)
        assertEquals(537_395_200L, hk.memoryUsed)
        assertEquals(2_147_483_648L, hk.memoryTotal)
        assertEquals(16, hk.connectionCount)
        assertEquals(100_060L, hk.uptimeSeconds)
        assertEquals(0.40, hk.load1)
        assertEquals(listOf("vps", "relay"), hk.tags)
        assertEquals(99.0, hk.plan?.price)
        assertEquals(ProbeBillingCycle.Months(12), hk.plan?.cycle)
        assertEquals(536_870_912_000L, hk.plan?.trafficLimitBytes)
        assertEquals(ProbeTrafficMode.SUM, hk.plan?.trafficMode)
        assertEquals(1, hk.plan?.trafficResetDay)

        val history = repo.history(panel, hk, ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.RESOURCES)
        assertEquals("https://cf.example/api/history/all?id=node-hk&hours=6", transport.last.url)
        assertEquals(2, history.resources.size)
        assertEquals(536_870_912L, history.resources.first().memoryBytes)

        val latency = repo.history(panel, hk, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertTrue(latency.latency.isEmpty())
    }

    @Test
    fun `Turnstile 403 maps to challenge error without saving the panel`() = runTest {
        val transport = RecordingTransport(httpResponse("""{"error":"Turnstile verification required"}""", 403))
        val repo = Fixture(this, transport).repository()
        val failure = assertFailsWith<ProbeException> { repo.save(null, "", "cf.example", ProbeKind.CFSM) }
        assertEquals(ProbeError.CHALLENGE, failure.error)
        assertTrue(repo.panels.first().isEmpty())
    }

    private class Fixture(scope: TestScope, private val transport: HttpTransport) {
        var now = 10_000L
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            private val mutex = Mutex()

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = mutex.withLock {
                transform(data.value).also { data.value = it }
            }
        }

        fun repository() = DefaultProbeRepository(store, transport, AppClock { now }, AppDispatchers(dispatcher, dispatcher, dispatcher))
    }

    private companion object {
        const val KOMARI_NODES = """{"status":"success","data":[
            {"uuid":"first","name":"First","mem_total":8589934592},
            {"uuid":"second","name":"Second"},
            {"uuid":"third","name":"Third"}
        ]}"""
        const val MONITOR_NODES = """{"nodes":[
            {"id":1,"name":"No sample","online":true,"metrics":null},
            {"id":2,"name":"Sampled","online":false,"last_seen":1794290034,"metrics":{"cpu":0,"net_rx":0,"net_tx":8192}}
        ]}"""
    }
}
