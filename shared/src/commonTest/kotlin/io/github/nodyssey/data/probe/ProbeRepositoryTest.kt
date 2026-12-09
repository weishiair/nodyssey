package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.core.html.Fixtures
import io.github.nodyssey.data.security.SecretCipher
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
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
import okio.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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
            listOf(ProbeLatency("Tokyo", 23, 2.5, targetId = 1L), ProbeLatency("Singapore", null, 100.0, targetId = 2L)),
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
            listOf(ProbeLatency("Tokyo", null, 35.5, targetId = 12L), ProbeLatency("Singapore", 0, 0.0, targetId = 14L)),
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
        assertEquals(35.5, tokyo.lossPercent)
        assertEquals(
            listOf(ProbeLatencyRecord(1_794_289_980_000L, 37), ProbeLatencyRecord(1_794_290_040_000L, null)),
            tokyo.records,
        )
        assertEquals(listOf(ProbeLatencyRecord(1_794_290_040_000L, 0)), ping.latency.last().records)
        assertEquals(0.0, ping.latency.last().lossPercent)
    }

    @Test
    fun `CFSM scales units and reads freshness and history for visible nodes`() = runTest {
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
    fun `Turnstile JSON 403 requests manual verification without saving the panel`() = runTest {
        val transport = RecordingTransport(httpResponse("""{"error":"Turnstile verification required"}""", 403))
        val repo = Fixture(this, transport).repository()
        val failure = assertFailsWith<ProbeException> { repo.save(null, "", "cf.example", ProbeKind.CFSM) }
        assertEquals(ProbeError.TURNSTILE_REQUIRED, failure.error)
        assertTrue(repo.panels.first().isEmpty())
    }

    @Test
    fun `concurrent refreshes on the same panel coalesce and stale panel callers still persist fresh data after a failure`() = runTest {
        val firstRefreshStarted = CompletableDeferred<Unit>()
        val allowFirstRefresh = CompletableDeferred<Unit>()
        var refreshRequests = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                refreshRequests++
                return when (refreshRequests) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        firstRefreshStarted.complete(Unit)
                        allowFirstRefresh.await()
                        httpResponse("<html>Bad gateway</html>", 502)
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"Fresh","online":true}]}""")
                }
            }
        }
        val fixture = Fixture(this, transport)
        val repo = fixture.repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        // Two concurrent refreshes of the exact same panel config coalesce to one network request.
        val firstJob = launch { repo.refresh(initial) }
        firstRefreshStarted.await()
        val coalescedJob = launch { repo.refresh(initial) }
        allowFirstRefresh.complete(Unit)
        firstJob.join()
        coalescedJob.join()
        assertEquals(2, refreshRequests)
        assertEquals(ProbeError.NETWORK, repo.panels.first().single().refreshError)

        // Another caller holding the pre-error snapshot still succeeds and clears refreshError.
        fixture.now += 15_000L
        repo.refresh(initial)
        val updated = repo.panels.first().single()
        assertNull(updated.refreshError)
        assertEquals("Fresh", updated.snapshot.nodes.single().name)
        assertEquals(fixture.now, updated.snapshot.fetchedAt)
    }

    @Test
    fun `Komari connections are not double-counted with connections_udp`() = runTest {
        val nodesJson = """{"status":"success","data":[{"uuid":"a","name":"A"},{"uuid":"b","name":"B"}]}"""
        val latestJson = """{
            "jsonrpc":"2.0","id":1,
            "result":{
                "a":{"online":true,"connections":120,"connections_udp":30},
                "b":{"online":true,"connections_udp":18}
            }
        }"""
        val transport = RecordingTransport(httpResponse(nodesJson), httpResponse(latestJson))
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Komari", "k.example", ProbeKind.KOMARI)

        val nodes = repo.panels.first().single().snapshot.nodes.associateBy { it.id }
        assertEquals(120, nodes.getValue("a").connectionCount)
        assertEquals(18, nodes.getValue("b").connectionCount)
    }

    @Test
    fun `Monitor preserves top-level hardware and cumulative traffic when offline metrics is null`() = runTest {
        val monitorJson = """{"nodes":[{
            "id":7,"name":"OfflineBox","online":false,"metrics":null,
            "cpu_name":"AMD EPYC 7763","swap_total":2147483648,
            "total_rx":5000000000,"total_tx":3000000000
        }]}"""
        val transport = RecordingTransport(httpResponse(monitorJson))
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Mon", "m.example", ProbeKind.MONITOR)

        val node = repo.panels.first().single().snapshot.nodes.single()
        assertEquals(false, node.online)
        assertEquals("AMD EPYC 7763", node.cpuName)
        assertEquals(2_147_483_648L, node.swapTotal)
        assertEquals(5_000_000_000L, node.netTotalIn)
        assertEquals(3_000_000_000L, node.netTotalOut)
    }

    @Test
    fun `CFSM honors sysConfig visibility flags and rejects missing or future timestamps and non-finite metrics`() = runTest {
        val cfsmJson = """{
            "sysConfig":{"show_price":false,"show_expire":false,"show_tf":false},
            "servers":[
                {
                    "id":"missing-ts","name":"MissingTs","cpu":12.0,
                    "price":99,"currency":"CNY","billing_cycle":"year",
                    "expire_date":"2027-01-01","traffic_limit":500,
                    "net_rx_monthly":1000,"net_tx_monthly":2000
                },
                {
                    "id":"future-ts","name":"FutureTs","last_updated":1800000180,
                    "load_avg":"bad, Infinity, 0.75","cpu":10.5
                },
                {
                    "id":"edge-ok","name":"EdgeOk","last_updated":1799999760,
                    "cpu":15.0
                },
                {
                    "id":"edge-stale","name":"EdgeStale","last_updated":1799999759,
                    "cpu":15.0
                }
            ]
        }"""
        val transport = RecordingTransport(httpResponse(cfsmJson))
        val fixture = Fixture(this, transport).apply { now = 1_800_000_060_000L }
        val repo = fixture.repository()
        repo.save(null, "CF", "cf.example", ProbeKind.CFSM)

        val nodes = repo.panels.first().single().snapshot.nodes.associateBy { it.id }
        val missing = nodes.getValue("missing-ts")
        assertEquals(false, missing.online)
        assertNull(missing.plan)
        assertNull(missing.trafficIn)
        assertNull(missing.trafficOut)

        val future = nodes.getValue("future-ts")
        assertEquals(false, future.online)
        assertNull(future.load1)
        assertNull(future.load5)
        assertEquals(0.75, future.load15)

        assertEquals(true, nodes.getValue("edge-ok").online)
        assertEquals(false, nodes.getValue("edge-stale").online)
    }

    @Test
    fun `classifies Cloudflare challenges and distinguishes Komari errors from invalid IPv6`() = runTest {
        val transport = RecordingTransport(
            httpResponse("<html>Blocked</html>", 403, headers = mapOf("cf-mitigated" to "challenge")),
            httpResponse("<html>Wait</html>", 503, headers = mapOf("cf-mitigated" to "CHALLENGE")),
            httpResponse(KOMARI_NODES),
            httpResponse("""{"jsonrpc":"2.0","id":1,"error":{"code":-32040,"message":"Unauthorized"}}"""),
            httpResponse("""{"nodes":[]}"""),
        )
        val repo = Fixture(this, transport).repository()

        for (bad in listOf("https://[abc]", "https://[2001:db8:::1]", "https://[2001:db8::gggg]", "https://[192.0.2.1::]")) {
            assertEquals(ProbeError.ADDRESS, assertFailsWith<ProbeException> { repo.save(null, "", bad, ProbeKind.MONITOR) }.error)
        }
        assertTrue(transport.requests.isEmpty())

        assertEquals(ProbeError.CHALLENGE, assertFailsWith<ProbeException> { repo.save(null, "", "cf1.example", ProbeKind.CFSM) }.error)
        assertEquals(ProbeError.CHALLENGE, assertFailsWith<ProbeException> { repo.save(null, "", "cf2.example", ProbeKind.CFSM) }.error)
        assertEquals(ProbeError.ACCESS, assertFailsWith<ProbeException> { repo.save(null, "", "k.example", ProbeKind.KOMARI) }.error)

        // Valid IPv6 literal succeeds address validation and hits transport.
        repo.save(null, "IPv6", "https://[2001:db8::1]:8443", ProbeKind.MONITOR)
        assertEquals("https://[2001:db8::1]:8443", repo.panels.first().single().address)
    }

    @Test
    fun `Monitor history derives default bucket interval when step is omitted`() = runTest {
        val transport = RecordingTransport(
            httpResponse(MONITOR_NODES),
            httpResponse("""{"metrics":[{"ts":1794290040,"cpu":12.0}]}"""),
            httpResponse("""{"metrics":[],"ping":[{"task_id":12,"ts":1794290040,"latency":20}],"probes":{"12":"Tokyo"}}"""),
            httpResponse("""{"metrics":[{"ts":1794290040,"cpu":15.0}]}"""),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val panel = repo.panels.first().single()
        val node = panel.snapshot.nodes.last()

        val resources24h = repo.history(panel, node, ProbeHistoryRange.ONE_DAY, ProbeHistoryKind.RESOURCES)
        assertEquals(480_000L, resources24h.resourceIntervalMillis)

        val ping24h = repo.history(panel, node, ProbeHistoryRange.ONE_DAY, ProbeHistoryKind.LATENCY)
        assertEquals(480_000L, ping24h.latency.single().intervalMillis)

        val resources1h = repo.history(panel, node, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
        assertEquals(60_000L, resources1h.resourceIntervalMillis)
    }

    @Test
    fun `same-config save cannot be overwritten by a stale refresh paused before DataStore write`() = runTest {
        val refreshFetched = CompletableDeferred<Unit>()
        val allowRefreshWrite = CompletableDeferred<Unit>()
        var requestCount = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requestCount++
                return when (requestCount) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        // Refresh A fetches stale data, then pauses before committing to DataStore.
                        refreshFetched.complete(Unit)
                        allowRefreshWrite.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"StaleRefresh","online":false}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"SavedFresh","online":true}]}""")
                }
            }
        }
        val fixture = Fixture(this, transport)
        val repo = fixture.repository()
        repo.save(null, "Original", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        val staleRefresh = launch { repo.refresh(initial) }
        refreshFetched.await()

        // User renames panel keeping exact same address & kind and saves fresh data.
        repo.save(initial.id, "Renamed", "probe.example", ProbeKind.MONITOR)
        allowRefreshWrite.complete(Unit)
        staleRefresh.join()

        val stored = repo.panels.first().single()
        assertEquals("Renamed", stored.name)
        assertEquals("SavedFresh", stored.snapshot.nodes.single().name)
        assertNull(stored.refreshError)
    }

    @Test
    fun `coalesced refresh waiter receives storage error and takes over when owner is cancelled`() = runTest {
        val refreshStarted = CompletableDeferred<Unit>()
        val allowRefresh = CompletableDeferred<Unit>()
        var requests = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requests++
                return when (requests) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        refreshStarted.complete(Unit)
                        allowRefresh.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"AfterFail","online":true}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"TakeoverFresh","online":true}]}""")
                }
            }
        }
        var failWrite = false
        val fixture = Fixture(this, transport, onBeforeUpdate = { if (failWrite) throw IOException("disk full") })
        val repo = fixture.repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        // Part 1: owner hits DataStore IOException -> waiter ALSO receives ProbeError.STORAGE.
        failWrite = true
        var ownerError: ProbeError? = null
        var waiterError: ProbeError? = null
        val ownerJob = launch {
            ownerError = assertFailsWith<ProbeException> { repo.refresh(initial) }.error
        }
        refreshStarted.await()
        val waiterJob = launch {
            waiterError = assertFailsWith<ProbeException> { repo.refresh(initial) }.error
        }
        allowRefresh.complete(Unit)
        ownerJob.join()
        waiterJob.join()
        assertEquals(ProbeError.STORAGE, ownerError)
        assertEquals(ProbeError.STORAGE, waiterError)

        // Part 2: owner cancels mid-flight -> active waiter takes over and commits fresh data.
        failWrite = false
        val secondStarted = CompletableDeferred<Unit>()
        val neverComplete = CompletableDeferred<Unit>()
        var secondAttempt = 0
        val takeoverTransport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                secondAttempt++
                return when (secondAttempt) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        secondStarted.complete(Unit)
                        neverComplete.await()
                        httpResponse(MONITOR_NODES)
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"TakeoverFresh","online":true}]}""")
                }
            }
        }
        val repo2 = Fixture(this, takeoverTransport).repository()
        repo2.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val panel2 = repo2.panels.first().single()
        val cancelledOwner = launch { repo2.refresh(panel2) }
        secondStarted.await()
        val activeWaiter = launch { repo2.refresh(panel2) }
        testScheduler.runCurrent()
        assertEquals(2, secondAttempt)
        cancelledOwner.cancel()
        activeWaiter.join()
        assertEquals(3, secondAttempt)
        assertEquals("TakeoverFresh", repo2.panels.first().single().snapshot.nodes.single().name)
    }

    @Test
    fun `cancelling save or refresh immediately after DataStore commit keeps epoch advanced and notifies waiters Done`() = runTest {
        // Part 1: cancelling save right after DataStore write still advances configEpochs so a stale refresh skips.
        val staleRefreshStarted = CompletableDeferred<Unit>()
        val allowStaleRefresh = CompletableDeferred<Unit>()
        var requests = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requests++
                return when (requests) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        staleRefreshStarted.complete(Unit)
                        allowStaleRefresh.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"StaleAfterCancel","online":false}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"CommittedSave","online":true}]}""")
                }
            }
        }
        var cancelSaveJob: kotlinx.coroutines.Job? = null
        var commits = 0
        val repo = Fixture(
            scope = this,
            transport = transport,
            onAfterUpdate = {
                commits++
                if (commits == 2) cancelSaveJob?.cancel()
            },
        ).repository()
        repo.save(null, "Original", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        val staleRefresh = launch { repo.refresh(initial) }
        staleRefreshStarted.await()

        val saveJob = launch { repo.save(initial.id, "Renamed", "probe.example", ProbeKind.MONITOR) }
        cancelSaveJob = saveJob
        saveJob.join()

        allowStaleRefresh.complete(Unit)
        staleRefresh.join()

        val stored = repo.panels.first().single()
        assertEquals("Renamed", stored.name)
        assertEquals("CommittedSave", stored.snapshot.nodes.single().name)

        // Part 2: cancelling refresh owner right after DataStore commit still publishes Done (no duplicate HTTP).
        val refreshHttpStarted = CompletableDeferred<Unit>()
        val allowRefreshHttp = CompletableDeferred<Unit>()
        var refreshRequests = 0
        val refreshTransport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                refreshRequests++
                return when (refreshRequests) {
                    1 -> httpResponse(MONITOR_NODES)

                    else -> {
                        refreshHttpStarted.complete(Unit)
                        allowRefreshHttp.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"CommittedOnce","online":true}]}""")
                    }
                }
            }
        }
        var cancelOwner: kotlinx.coroutines.Job? = null
        var refreshCommits = 0
        val repo2 = Fixture(
            scope = this,
            transport = refreshTransport,
            onAfterUpdate = {
                refreshCommits++
                if (refreshCommits == 2) cancelOwner?.cancel()
            },
        ).repository()
        repo2.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val panel2 = repo2.panels.first().single()

        val owner = launch { repo2.refresh(panel2) }
        cancelOwner = owner
        refreshHttpStarted.await()
        val waiter = launch { repo2.refresh(panel2) }
        testScheduler.runCurrent()
        allowRefreshHttp.complete(Unit)
        owner.join()
        waiter.join()

        assertEquals(2, refreshRequests)
        assertEquals("CommittedOnce", repo2.panels.first().single().snapshot.nodes.single().name)
    }

    @Test
    fun `failed save rolls back configEpochs so an in-flight refresh on the untouched config still commits`() = runTest {
        val refreshStarted = CompletableDeferred<Unit>()
        val allowRefresh = CompletableDeferred<Unit>()
        var requests = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requests++
                return when (requests) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        refreshStarted.complete(Unit)
                        allowRefresh.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"FreshAfterFailedSave","online":true}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"SavePayload","online":true}]}""")
                }
            }
        }
        var failSaveWrite = false
        val repo = Fixture(
            scope = this,
            transport = transport,
            onBeforeUpdate = {
                if (failSaveWrite) {
                    failSaveWrite = false
                    throw IOException("disk full on save")
                }
            },
        ).repository()
        repo.save(null, "Original", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        val inFlightRefresh = launch { repo.refresh(initial) }
        refreshStarted.await()

        // Save fails with STORAGE; epoch must roll back so inFlightRefresh can still commit.
        failSaveWrite = true
        assertEquals(
            ProbeError.STORAGE,
            assertFailsWith<ProbeException> { repo.save(initial.id, "Renamed", "probe.example", ProbeKind.MONITOR) }.error,
        )

        allowRefresh.complete(Unit)
        inFlightRefresh.join()

        val stored = repo.panels.first().single()
        assertEquals("Original", stored.name)
        assertEquals("FreshAfterFailedSave", stored.snapshot.nodes.single().name)
    }

    @Test
    fun `refresh registered during a failing save or remove cannot reuse the next epoch and overwrite a later save`() = runTest {
        // Case 1: save1 suspends in DataStore write -> refresh starts -> save1 fails -> refresh starts HTTP ->
        // save2 succeeds -> stale refresh returns and MUST NOT overwrite save2.
        val save1Writing = CompletableDeferred<Unit>()
        val releaseSave1 = CompletableDeferred<Unit>()
        val refreshInHttp = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        var httpCalls = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                httpCalls++
                return when (httpCalls) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> httpResponse("""{"nodes":[{"id":2,"name":"FailedSavePayload","online":true}]}""")

                    3 -> {
                        refreshInHttp.complete(Unit)
                        releaseRefresh.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"StaleRefresh","online":false}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"SecondSaveWins","online":true}]}""")
                }
            }
        }
        var writeCount = 0
        val repo = Fixture(
            scope = this,
            transport = transport,
            onBeforeUpdate = {
                writeCount++
                if (writeCount == 2) {
                    save1Writing.complete(Unit)
                    releaseSave1.await()
                    throw IOException("disk full during save1")
                }
            },
        ).repository()
        repo.save(null, "Original", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        val save1 = launch {
            assertEquals(
                ProbeError.STORAGE,
                assertFailsWith<ProbeException> { repo.save(initial.id, "FailedRename", "probe.example", ProbeKind.MONITOR) }.error,
            )
        }
        save1Writing.await()
        val interleavedRefresh = launch { repo.refresh(initial) }
        testScheduler.runCurrent()
        // Refresh must wait on writeMutex until save1 finishes/fails (no HTTP yet).
        assertEquals(2, httpCalls)

        releaseSave1.complete(Unit)
        save1.join()
        refreshInHttp.await()

        // Second save succeeds on the same address & kind, advancing the real epoch.
        repo.save(initial.id, "SecondSave", "probe.example", ProbeKind.MONITOR)
        releaseRefresh.complete(Unit)
        interleavedRefresh.join()

        val stored = repo.panels.first().single()
        assertEquals("SecondSave", stored.name)
        assertEquals("SecondSaveWins", stored.snapshot.nodes.single().name)

        // Case 2: remove suspends in DataStore write -> refresh queues -> remove fails -> later save wins.
        val removeWriting = CompletableDeferred<Unit>()
        val releaseRemove = CompletableDeferred<Unit>()
        val removeRefreshInHttp = CompletableDeferred<Unit>()
        val releaseRemoveRefresh = CompletableDeferred<Unit>()
        var removeHttpCalls = 0
        val removeTransport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                removeHttpCalls++
                return when (removeHttpCalls) {
                    1 -> httpResponse(MONITOR_NODES)

                    2 -> {
                        removeRefreshInHttp.complete(Unit)
                        releaseRemoveRefresh.await()
                        httpResponse("""{"nodes":[{"id":2,"name":"StaleAfterFailedRemove","online":false}]}""")
                    }

                    else -> httpResponse("""{"nodes":[{"id":2,"name":"SavedAfterFailedRemove","online":true}]}""")
                }
            }
        }
        var removeWrites = 0
        val repo2 = Fixture(
            scope = this,
            transport = removeTransport,
            onBeforeUpdate = {
                removeWrites++
                if (removeWrites == 2) {
                    removeWriting.complete(Unit)
                    releaseRemove.await()
                    throw IOException("disk full during remove")
                }
            },
        ).repository()
        repo2.save(null, "KeepMe", "probe.example", ProbeKind.MONITOR)
        val panel2 = repo2.panels.first().single()

        val failedRemove = launch {
            assertEquals(ProbeError.STORAGE, assertFailsWith<ProbeException> { repo2.remove(panel2.id) }.error)
        }
        removeWriting.await()
        val refreshDuringRemove = launch { repo2.refresh(panel2) }
        testScheduler.runCurrent()
        assertEquals(1, removeHttpCalls)

        releaseRemove.complete(Unit)
        failedRemove.join()
        removeRefreshInHttp.await()

        repo2.save(panel2.id, "SavedCleanly", "probe.example", ProbeKind.MONITOR)
        releaseRemoveRefresh.complete(Unit)
        refreshDuringRemove.join()

        val finalPanel = repo2.panels.first().single()
        assertEquals("SavedCleanly", finalPanel.name)
        assertEquals("SavedAfterFailedRemove", finalPanel.snapshot.nodes.single().name)
    }

    @Test
    fun `CFSM handles custom carriers and route windows with timeouts and bounded history`() = runTest {
        val visibleServersJson = """{
            "sysConfig":{
                "show_three_net_details":true,
                "custom_ct_name":"电信CN2",
                "custom_cu_name":"联通9929",
                "custom_cm_name":"移动CMI",
                "node_1_name":"日本软银"
            },
            "servers":[
                {
                    "id":"good-node","name":"Good","last_updated":1800000050,
                    "cpu":14.5,"ram_used":512,"ram_total":1024,
                    "ping_ct":42,"loss_ct":0,
                    "ping_cu":168,"loss_cu":2.5,
                    "ping_cm":null,"loss_cm":100,
                    "ping_bd":false,
                    "ping":[
                        {"ts":1800000000,"ct":40,"cu":165,"cm":30,"bd":false,"node_1":25},
                        {"ts":1800000025},
                        {"ts":1800000050,"ct":42,"cu":168,"cm":30,"bd":false,"node_1":28},
                        {"ts":1800000060}
                    ],
                    "loss":[
                        {"ts":1800000000,"node_1":0},
                        {"ts":1800000050,"node_1":5},
                        {"ts":1800000060}
                    ]
                },
                {
                    "id":"overflow-node","name":"Overflow","last_updated":1800000050,
                    "cpu":1e309,"ram_used":1e309,"ram_total":2048,
                    "traffic_limit":1e300,
                    "net_rx":9223372036854775808,
                    "tcp_conn":2147483648,"udp_conn":4
                },
                {
                    "id":"empty-window-node","name":"EmptyWindow","last_updated":1800000050,
                    "loss_ct":100,"ping_bd":false,
                    "ping":[{"ts":1800000000},{"ts":1800000060}],
                    "tcp_conn":-0.4,"udp_conn":4
                },
                {
                    "id":"fractional-conn-node","name":"FractionalConn","last_updated":1800000050,
                    "tcp_conn":2147483647.4,"udp_conn":0
                }
            ]
        }"""
        val hiddenServersJson = """{
            "sysConfig":{
                "show_three_net_details":false,
                "custom_ct_name":"隐藏自定义电信"
            },
            "servers":[
                {"id":"good-node","name":"Good","last_updated":1800000050,"ping_ct":42,"loss_ct":0}
            ]
        }"""
        // Cover all three upstream history states: explicit null (CM timeout), false (BD disabled), omitted (node_2).
        val historyJson = """[
            {"timestamp":1800000000,"cpu":1e309,"ping_ct":40,"loss_ct":0,"ping_cu":165,"loss_cu":0,"ping_cm":null,"ping_bd":false,"ping_node_1":25},
            {"timestamp":1800000060,"cpu":15.0,"ping_ct":44,"loss_ct":0,"ping_cu":170,"loss_cu":0,"ping_cm":null,"ping_bd":false,"ping_node_1":28}
        ]"""
        val transport = RecordingTransport(
            httpResponse(visibleServersJson),
            httpResponse(historyJson),
            httpResponse(hiddenServersJson),
            httpResponse(historyJson),
        )
        val fixture = Fixture(this, transport).apply { now = 1_800_000_060_000L }
        val repo = fixture.repository()
        repo.save(null, "CF", "cf.example", ProbeKind.CFSM)

        val panel = repo.panels.first().single()
        val nodes = panel.snapshot.nodes.associateBy { it.id }
        val good = nodes.getValue("good-node")
        assertEquals(listOf("电信CN2", "联通9929", "移动CMI", "日本软银"), good.latencies.map { it.target })
        assertEquals(listOf(1L, 2L, 3L, 5L), good.latencies.map { it.targetId })
        assertEquals(42, good.latencies[0].milliseconds)
        // Empty `{ts}` buckets are preserved as null gaps in recentSamples.
        assertEquals(listOf(40, null, 42, null), good.latencies[0].recentSamples.map { it.milliseconds })
        // Explicit `ping_cm: null` must NOT fall back to older inline `30 ms` while loss is 100%.
        assertNull(good.latencies[2].milliseconds)
        assertEquals(100.0, good.latencies[2].lossPercent)
        // Custom node_1 falls back to latest non-placeholder window bucket (skipping trailing `{ts}`).
        assertEquals(28, good.latencies[3].milliseconds)
        assertEquals(5.0, good.latencies[3].lossPercent)
        assertEquals(listOf(25, null, 28, null), good.latencies[3].recentSamples.map { it.milliseconds })

        val overflow = nodes.getValue("overflow-node")
        assertNull(overflow.cpuPercent)
        assertNull(overflow.memoryUsed)
        assertEquals(2_147_483_648L, overflow.memoryTotal)
        assertNull(overflow.plan?.trafficLimitBytes)
        assertNull(overflow.netTotalIn)
        // Out-of-range tcp_conn (2^31) must degrade total connectionCount to null instead of reporting partial udp_conn=4.
        assertNull(overflow.connectionCount)

        // All-empty `{ts}` inline window preserves placeholder timestamps for live-confirmed carriers, skips `false`,
        // and fractional connection counts (`-0.4`, `2147483647.4`) are rejected instead of rounded.
        val emptyWindow = nodes.getValue("empty-window-node")
        assertEquals(listOf("电信CN2"), emptyWindow.latencies.map { it.target })
        assertNull(emptyWindow.latencies.single().milliseconds)
        assertEquals(
            listOf(ProbeLatencyRecord(1_800_000_000_000L, null), ProbeLatencyRecord(1_800_000_060_000L, null)),
            emptyWindow.latencies.single().recentSamples,
        )
        assertNull(emptyWindow.connectionCount)
        assertNull(nodes.getValue("fractional-conn-node").connectionCount)

        // Single `/api/history/all` returns both resources & latency, preserves custom names and explicit-null CM,
        // while excluding disabled (`false`) BD and omitted node_2.
        val combinedHistory = repo.history(panel, good, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
        assertEquals(2, combinedHistory.resources.size)
        assertEquals(listOf("电信CN2", "联通9929", "移动CMI", "日本软银"), combinedHistory.latency.map { it.name })
        assertEquals(listOf(40, 44), combinedHistory.latency[0].records.map { it.milliseconds })
        assertEquals(listOf(null, null), combinedHistory.latency[2].records.map { it.milliseconds })

        // Cold-start history with a fresh repository (no in-memory cache) still keeps explicit-null CM and honors persisted snapshot names.
        repo.refresh(panel)
        val hiddenPanel = repo.panels.first().single()
        assertTrue(hiddenPanel.snapshot.nodes.single().latencies.isEmpty())
        assertEquals("CU", hiddenPanel.snapshot.latencyTargetNames[2L])
        val coldRepo = Fixture(this, RecordingTransport(httpResponse(historyJson))).repository()
        val coldHistory = coldRepo.history(hiddenPanel, hiddenPanel.snapshot.nodes.single(), ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertEquals(listOf("隐藏自定义电信", "CU", "CM", "Node 1"), coldHistory.latency.map { it.name })
        assertEquals(listOf(null, null), coldHistory.latency[2].records.map { it.milliseconds })
    }

    @Test
    fun `concurrent refresh arriving during DataStore commit still coalesces without issuing a second HTTP call`() = runTest {
        val commitStarted = CompletableDeferred<Unit>()
        val releaseCommit = CompletableDeferred<Unit>()
        var httpCalls = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                httpCalls++
                return when (httpCalls) {
                    1 -> httpResponse(MONITOR_NODES)
                    else -> httpResponse("""{"nodes":[{"id":2,"name":"CommittedOnce","online":true}]}""")
                }
            }
        }
        var writes = 0
        val repo = Fixture(
            scope = this,
            transport = transport,
            onBeforeUpdate = {
                writes++
                if (writes == 2) {
                    commitStarted.complete(Unit)
                    releaseCommit.await()
                }
            },
        ).repository()
        repo.save(null, "Lab", "probe.example", ProbeKind.MONITOR)
        val initial = repo.panels.first().single()

        val first = launch { repo.refresh(initial) }
        commitStarted.await()
        // Second refresh arrives while first refresh holds writeMutex during DataStore commit.
        val second = launch { repo.refresh(initial) }
        testScheduler.runCurrent()
        releaseCommit.complete(Unit)
        first.join()
        second.join()

        assertEquals(2, httpCalls)
        assertEquals("CommittedOnce", repo.panels.first().single().snapshot.nodes.single().name)
    }

    @Test
    fun `discarded stale CFSM refresh never pollutes accepted snapshot carrier names`() = runTest {
        val staleStarted = CompletableDeferred<Unit>()
        val allowStale = CompletableDeferred<Unit>()
        val oldResp = """{
            "sysConfig":{"show_three_net_details":true,"custom_ct_name":"旧电信"},
            "servers":[{"id":"n1","name":"N1","last_updated":1800000050,"ping_ct":40,"loss_ct":0}]
        }"""
        val newResp = """{
            "sysConfig":{"show_three_net_details":true,"custom_ct_name":"新电信"},
            "servers":[{"id":"n1","name":"N1","last_updated":1800000050,"ping_ct":35,"loss_ct":0}]
        }"""
        val histResp = """[{"timestamp":1800000050,"ping_ct":35,"loss_ct":0}]"""
        var calls = 0
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                if ("/api/history/all" in request.url) return httpResponse(histResp)
                calls++
                return when (calls) {
                    1 -> httpResponse(oldResp)

                    2 -> {
                        staleStarted.complete(Unit)
                        allowStale.await()
                        httpResponse(oldResp)
                    }

                    else -> httpResponse(newResp)
                }
            }
        }
        val fixture = Fixture(this, transport).apply { now = 1_800_000_060_000L }
        val repo = fixture.repository()
        repo.save(null, "CF", "cf.example", ProbeKind.CFSM)
        val initial = repo.panels.first().single()

        val staleRefresh = launch { repo.refresh(initial) }
        staleStarted.await()
        repo.save(initial.id, "CF Updated", "cf.example", ProbeKind.CFSM)
        allowStale.complete(Unit)
        staleRefresh.join()

        val accepted = repo.panels.first().single()
        val node = accepted.snapshot.nodes.single()
        assertEquals("新电信", node.latencies.single().target)
        val history = repo.history(accepted, node, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertEquals("新电信", history.latency.single().name)
    }

    @Test
    fun `Komari latency history preserves upstream task weight ordering`() = runTest {
        val pingHistory = """{
            "jsonrpc":"2.0","id":1,
            "result":{
                "tasks":[
                    {"id":9,"name":"Priority","interval":60},
                    {"id":2,"name":"Secondary","interval":60}
                ],
                "records":[
                    {"task_id":2,"time":"2026-11-10T06:48:00Z","value":50},
                    {"task_id":9,"time":"2026-11-10T06:48:00Z","value":20}
                ]
            }
        }"""
        val transport = RecordingTransport(
            httpResponse(KOMARI_NODES),
            httpResponse(Fixtures.load("probe/komari-latest.json")),
            httpResponse(pingHistory),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Komari", "k.example", ProbeKind.KOMARI)
        val panel = repo.panels.first().single()
        val history = repo.history(panel, panel.snapshot.nodes.first(), ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertEquals(listOf(9L, 2L), history.latency.map { it.targetId })
    }

    @Test
    fun `legacy cached JSON without newer optional fields decodes cleanly`() = runTest {
        val legacyJson = """[{
            "id":"legacy-1",
            "name":"Old Panel",
            "address":"https://old.example",
            "kind":"KOMARI",
            "snapshot":{
                "fetchedAt":1700000000000,
                "nodes":[{
                    "id":"n1",
                    "name":"Legacy Node",
                    "region":"HK",
                    "group":null,
                    "online":true,
                    "sampledAt":1699999990000,
                    "cpuPercent":11.0,
                    "memoryUsed":100,
                    "memoryTotal":1000,
                    "diskUsed":200,
                    "diskTotal":2000,
                    "downloadRate":50,
                    "uploadRate":25,
                    "latencies":[{"target":"Tokyo","milliseconds":32,"lossPercent":0.0}]
                }]
            }
        }]"""
        val transport = RecordingTransport(httpResponse("""{"nodes":[]}"""))
        val fixture = Fixture(this, transport, initial = preferencesOf(stringPreferencesKey("panels") to legacyJson))
        val panel = fixture.repository().panels.first().single()
        assertEquals("legacy-1", panel.id)
        val node = panel.snapshot.nodes.single()
        assertEquals("Legacy Node", node.name)
        assertNull(node.plan)
        assertEquals(listOf(ProbeLatency("Tokyo", 32, 0.0, targetId = null)), node.latencies)
        assertEquals(ProbeAuthMode.PUBLIC, panel.authMode)
    }

    @Test
    fun `Lite parses theme nodes decimal latencies bandwidth traffic reset day and return routes`() = runTest {
        val transport = RecordingTransport(
            httpResponse(Fixtures.load("probe/lite-nodes.json")),
            httpResponse(Fixtures.load("probe/lite-latest.json")),
            httpResponse(Fixtures.load("probe/lite-return-routes.json")),
            httpResponse(Fixtures.load("probe/komari-load-history.json")),
            httpResponse(Fixtures.load("probe/lite-ping-history.json")),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Lite Lab", "lite.example", ProbeKind.LITE, ProbeAuthInput.Public)

        val panel = repo.panels.first().single()
        assertEquals(ProbeKind.LITE, panel.kind)
        assertEquals(ProbeAuthMode.PUBLIC, panel.authMode)
        assertEquals(listOf("node-hk"), panel.snapshot.nodes.map { it.id })

        val hk = panel.snapshot.nodes.single()
        assertEquals("Hong Kong GIA", hk.name)
        assertEquals("1 Gbps", hk.bandwidth)
        assertEquals(listOf("CN2 GIA", "CMIN2"), hk.returnRouteLines)
        assertTrue(hk.suspectedBlocked)
        assertTrue(hk.suspectedBlockedHighConfidence)
        assertEquals(2147483648000L, hk.plan?.trafficLimitBytes)
        assertEquals(ProbeTrafficMode.MAX, hk.plan?.trafficMode)
        assertEquals(15, hk.plan?.trafficResetDay)
        assertEquals(
            listOf(
                ProbeLatency("Guangzhou CT", 13, 0.5, targetId = 12L, routeLine = "CN2 GIA"),
                ProbeLatency("Shanghai CM", 0, 0.0, targetId = 18L, routeLine = "CMIN2"),
                ProbeLatency("Beijing CU", null, 100.0, targetId = 24L, routeLine = null),
            ),
            hk.latencies,
        )

        val resources = repo.history(panel, hk, ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.RESOURCES)
        assertEquals(1, resources.resources.size)
        assertEquals(25.5, resources.resources.single().cpuPercent)

        val latency = repo.history(panel, hk, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertEquals(listOf(12L, 18L), latency.latency.map { it.targetId })
        assertEquals(2.5, latency.latency[0].lossPercent)
        assertEquals(listOf(24, null), latency.latency[0].records.map { it.milliseconds })
        assertEquals(listOf(0), latency.latency[1].records.map { it.milliseconds })
    }

    @Test
    fun `Lite gracefully degrades when public return routes method is unsupported on older servers`() = runTest {
        val transport = RecordingTransport(
            httpResponse(Fixtures.load("probe/lite-nodes.json")),
            httpResponse(Fixtures.load("probe/lite-latest.json")),
            httpResponse("""{"jsonrpc":"2.0","id":1,"error":{"code":-32601,"message":"Method not found"}}"""),
        )
        val repo = Fixture(this, transport).repository()
        repo.save(null, "Older Lite", "old-lite.example", ProbeKind.LITE, ProbeAuthInput.Public)

        val hk = repo.panels.first().single().snapshot.nodes.single()
        assertEquals("1 Gbps", hk.bandwidth)
        assertEquals(emptyList(), hk.returnRouteLines)
        assertFalse(hk.suspectedBlocked)
        assertEquals(listOf(13, 0, null), hk.latencies.map { it.milliseconds })
        assertTrue(hk.latencies.all { it.routeLine == null })
    }

    @Test
    fun `Lite password login encrypts only session token reveals hidden nodes touches session and clears on remove`() = runTest {
        val requests = mutableListOf<HttpRequest>()
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requests += request
                return when {
                    request.url.endsWith("/api/login") -> httpResponse(
                        body = """{"status":"success","message":"","data":{}}""",
                        headers = mapOf(
                            "set-cookie" to "other=foo; Path=/, session_token=tok-initial-123; Path=/; Max-Age=86400; HttpOnly; Secure",
                        ),
                    )

                    request.url.endsWith("/api/session/touch") -> httpResponse(
                        body = """{"status":"success","message":"","data":{}}""",
                        headers = mapOf("set-cookie" to "session_token=tok-rotated-456; Path=/; Max-Age=86400; HttpOnly"),
                    )

                    request.url.endsWith("/api/records/load?uuid=node-hidden&hours=1") -> httpResponse(
                        Fixtures.load("probe/komari-load-history.json"),
                    )

                    request.url.endsWith("/api/rpc2") -> {
                        val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                            .jsonObject["method"]!!.jsonPrimitive.content
                        when (method) {
                            "common:getMe" -> httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"admin"}}""")
                            "common:getNodes" -> httpResponse(Fixtures.load("probe/lite-nodes.json"))
                            "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))
                            "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))
                            else -> error("Unexpected RPC method: $method")
                        }
                    }

                    else -> error("Unexpected URL: ${request.url}")
                }
            }
        }

        val fixture = Fixture(this, transport, cipher = TestCipher())
        val repo = fixture.repository()
        repo.save(
            id = null,
            name = "Private Lite",
            address = "private-lite.example",
            kind = ProbeKind.LITE,
            auth = ProbeAuthInput.Password(username = "admin", password = "super-secret-password", twoFactorCode = "123456"),
        )

        val loginBody = Json.parseToJsonElement((requests.first().body as HttpBody.Text).content).jsonObject
        assertEquals("admin", loginBody["username"]?.jsonPrimitive?.content)
        assertEquals("super-secret-password", loginBody["password"]?.jsonPrimitive?.content)
        assertEquals("123456", loginBody["2fa_code"]?.jsonPrimitive?.content)

        val panel = repo.panels.first().single()
        assertEquals(ProbeAuthMode.SESSION, panel.authMode)
        assertEquals(listOf("node-hk", "node-hidden"), panel.snapshot.nodes.map { it.id })
        val hiddenNode = panel.snapshot.nodes[1]
        assertEquals("Internal Relay", hiddenNode.name)
        assertEquals(listOf("9929"), hiddenNode.returnRouteLines)
        assertFalse(hiddenNode.suspectedBlocked)
        assertFalse(hiddenNode.suspectedBlockedHighConfidence)

        val rawCredentialValues = fixture.rawCredentialStoreValues()
        assertTrue(rawCredentialValues.isNotEmpty())
        assertTrue(rawCredentialValues.all { it.startsWith(SecretCipher.MARKER) })
        assertTrue(rawCredentialValues.none { it.contains("super-secret-password") || it.contains("tok-initial-123") })
        assertTrue(
            fixture.rawPanelStoreValues().none {
                it.contains("super-secret-password") ||
                    it.contains("tok-initial-123") ||
                    it.contains("Internal Relay") ||
                    it.contains("Hong Kong GIA")
            },
        )

        assertEquals("session_token=tok-initial-123", requests[1].headers["Cookie"])

        fixture.now += 20L * 60L * 1_000L
        repo.refresh(panel)
        assertTrue(requests.any { it.url.endsWith("/api/session/touch") && it.headers["Cookie"] == "session_token=tok-initial-123" })

        repo.history(panel, hiddenNode, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
        assertEquals("session_token=tok-rotated-456", requests.last().headers["Cookie"])

        repo.remove(panel.id)
        assertNull(fixture.activeCredential(panel.id))
        assertTrue(fixture.rawCredentialStoreValues().isEmpty())
    }

    @Test
    fun `Lite auth classifies 2FA required disabled password login bad credentials and invalid API key`() = runTest {
        val repo2fa = Fixture(
            this,
            RecordingTransport(httpResponse("""{"status":"error","message":"2FA code is required"}""", code = 401)),
        ).repository()
        assertEquals(
            ProbeError.TWO_FACTOR_REQUIRED,
            assertFailsWith<ProbeException> {
                repo2fa.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.Password("admin", "pw"))
            }.error,
        )

        val repoDisabled = Fixture(
            this,
            RecordingTransport(httpResponse("""{"status":"error","message":"Password login is disabled"}""", code = 403)),
        ).repository()
        assertEquals(
            ProbeError.PASSWORD_LOGIN_DISABLED,
            assertFailsWith<ProbeException> {
                repoDisabled.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.Password("admin", "pw"))
            }.error,
        )

        val repoBadCreds = Fixture(
            this,
            RecordingTransport(httpResponse("""{"status":"error","message":"Invalid credentials"}""", code = 401)),
        ).repository()
        assertEquals(
            ProbeError.CREDENTIALS,
            assertFailsWith<ProbeException> {
                repoBadCreds.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.Password("admin", "wrong"))
            }.error,
        )

        val repoBadKey = Fixture(
            this,
            RecordingTransport(httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":false,"username":""}}""")),
        ).repository()
        assertEquals(
            ProbeError.CREDENTIALS,
            assertFailsWith<ProbeException> {
                repoBadKey.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("bad-api-key-1234"))
            }.error,
        )
        assertTrue(repoBadKey.panels.first().isEmpty())

        val repoAgentToken = Fixture(
            this,
            RecordingTransport(
                httpResponse(
                    """{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"sso_id":"client","sso_type":"client","username":"client","uuid":"node-hk"}}""",
                ),
            ),
        ).repository()
        assertEquals(
            ProbeError.CREDENTIALS,
            assertFailsWith<ProbeException> {
                repoAgentToken.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("agent-node-token"))
            }.error,
        )
        assertTrue(repoAgentToken.panels.first().isEmpty())

        val keyTransport = RecordingTransport(
            httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}"""),
            httpResponse(Fixtures.load("probe/lite-nodes.json")),
            httpResponse(Fixtures.load("probe/lite-latest.json")),
            httpResponse(Fixtures.load("probe/lite-return-routes.json")),
        )
        val keyFixture = Fixture(this, keyTransport, cipher = TestCipher())
        val keyRepo = keyFixture.repository()
        keyRepo.save(null, "Key Lite", "key.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("valid-api-key-9999"))

        val saved = keyRepo.panels.first().single()
        assertEquals(ProbeAuthMode.API_KEY, saved.authMode)
        assertEquals("Bearer valid-api-key-9999", keyTransport.requests[0].headers["Authorization"])
        assertEquals("Bearer valid-api-key-9999", keyTransport.requests[1].headers["Authorization"])
        assertNotNull(keyFixture.activeCredential(saved.id))
    }

    @Test
    fun `Lite KeepExisting never forwards a stored credential after changing panel address`() = runTest {
        val transport = RecordingTransport(
            httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}"""),
            httpResponse(Fixtures.load("probe/lite-nodes.json")),
            httpResponse(Fixtures.load("probe/lite-latest.json")),
            httpResponse(Fixtures.load("probe/lite-return-routes.json")),
            httpResponse(Fixtures.load("probe/lite-nodes.json")),
            httpResponse(Fixtures.load("probe/lite-latest.json")),
            httpResponse(Fixtures.load("probe/lite-return-routes.json")),
        )
        val fixture = Fixture(this, transport, cipher = TestCipher())
        val repo = fixture.repository()
        repo.save(null, "Site A", "a.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("secret-key-for-a"))
        val panel = repo.panels.first().single()

        repo.save(panel.id, "Site B", "b.example", ProbeKind.LITE, ProbeAuthInput.KeepExisting)
        val edited = repo.panels.first().single()
        assertEquals("https://b.example", edited.address)
        assertEquals(ProbeAuthMode.PUBLIC, edited.authMode)
        assertNull(fixture.activeCredential(edited.id))
        val siteBRequests = transport.requests.filter { it.url.startsWith("https://b.example") }
        assertTrue(siteBRequests.isNotEmpty())
        assertTrue(siteBRequests.all { it.headers["Authorization"] == null && it.headers["Cookie"] == null })
    }

    @Test
    fun `Lite authenticated refresh preserves cached snapshot instead of overwriting with guest nodes when credential expires`() = runTest {
        var sessionValid = true
        val methodsRequestedAfterExpiry = mutableListOf<String>()
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                if (request.url.endsWith("/api/login")) {
                    return httpResponse(
                        body = """{"status":"success","message":"","data":{}}""",
                        headers = mapOf("set-cookie" to "session_token=tok-live; Path=/; HttpOnly"),
                    )
                }
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                if (!sessionValid) methodsRequestedAfterExpiry += method
                return when (method) {
                    "common:getMe" -> httpResponse(
                        """{"jsonrpc":"2.0","id":1,"result":{"logged_in":$sessionValid,"username":${if (sessionValid) "\"admin\"" else "\"\""}}}""",
                    )

                    // Simulate a public site with hidden nodes: unauthenticated calls still get 200 OK with guest nodes.
                    "common:getNodes" -> httpResponse(
                        if (sessionValid) {
                            Fixtures.load("probe/lite-nodes.json")
                        } else {
                            """{"jsonrpc":"2.0","id":1,"result":{"node-hk":{"uuid":"node-hk","name":"Guest Only"}}}"""
                        },
                    )

                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))

                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))

                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val fixture = Fixture(this, transport, cipher = TestCipher())
        val repo = fixture.repository()
        repo.save(
            id = null,
            name = "Public+Hidden",
            address = "public-hidden.example",
            kind = ProbeKind.LITE,
            auth = ProbeAuthInput.Password("admin", "pw"),
        )
        val initial = repo.panels.first().single()
        assertEquals(listOf("node-hk", "node-hidden"), initial.snapshot.nodes.map { it.id })

        // Session expires server-side while the panel remains publicly reachable.
        sessionValid = false
        fixture.now += 60_000L
        repo.refresh(initial)

        val afterRefresh = repo.panels.first().single()
        assertEquals(ProbeError.ACCESS, afterRefresh.refreshError)
        assertEquals(initial.snapshot, afterRefresh.snapshot)
        assertEquals(listOf("common:getMe"), methodsRequestedAfterExpiry)

        // Editing metadata while keeping the expired session must also reject with ACCESS instead of saving guest nodes.
        val saveError = assertFailsWith<ProbeException> {
            repo.save(afterRefresh.id, "Renamed", afterRefresh.address, ProbeKind.LITE, ProbeAuthInput.KeepExisting)
        }
        assertEquals(ProbeError.ACCESS, saveError.error)
        assertEquals(initial.snapshot, repo.panels.first().single().snapshot)
    }

    @Test
    fun `Lite authenticated refresh history and KeepExisting fail with ACCESS when local credential is missing`() = runTest {
        val requests = mutableListOf<HttpRequest>()
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                requests += request
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                return when (method) {
                    "common:getMe" -> httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}""")
                    "common:getNodes" -> httpResponse(Fixtures.load("probe/lite-nodes.json"))
                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))
                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))
                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val fixture = Fixture(this, transport, cipher = TestCipher())
        val repo = fixture.repository()
        repo.save(null, "Key Site", "key.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("key-123"))
        val saved = repo.panels.first().single()
        assertEquals(listOf("node-hk", "node-hidden"), saved.snapshot.nodes.map { it.id })

        // Simulate restoring only the backed-up panel store on a new device without the excluded credential store.
        val restoredTransport = RecordingTransport(httpResponse("""{"jsonrpc":"2.0","id":1,"result":{}}"""))
        val restoredFixture = Fixture(
            scope = this,
            transport = restoredTransport,
            initial = fixture.panelStoreSnapshot(),
            cipher = TestCipher(),
        )
        val restoredRepo = restoredFixture.repository()
        val restoredPanel = restoredRepo.panels.first().single()
        assertEquals(ProbeAuthMode.API_KEY, restoredPanel.authMode)
        assertTrue(restoredPanel.snapshot.nodes.isEmpty())

        restoredRepo.refresh(restoredPanel)
        val afterRefresh = restoredRepo.panels.first().single()
        assertEquals(ProbeError.ACCESS, afterRefresh.refreshError)
        assertTrue(restoredTransport.requests.isEmpty())

        assertEquals(
            ProbeError.ACCESS,
            assertFailsWith<ProbeException> {
                restoredRepo.history(afterRefresh, saved.snapshot.nodes.first(), ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
            }.error,
        )
        assertEquals(
            ProbeError.ACCESS,
            assertFailsWith<ProbeException> {
                restoredRepo.save(afterRefresh.id, "Renamed", afterRefresh.address, ProbeKind.LITE, ProbeAuthInput.KeepExisting)
            }.error,
        )
        assertTrue(restoredTransport.requests.isEmpty())
    }

    @Test
    fun `authenticated Lite snapshots stay out of the backed-up panel store and clear when switching to public`() = runTest {
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                if (request.url == "https://public.example/api/nodes") {
                    return httpResponse(MONITOR_NODES)
                }
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                return when (method) {
                    "common:getMe" -> httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}""")
                    "common:getNodes" -> httpResponse(Fixtures.load("probe/lite-nodes.json"))
                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))
                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))
                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val fixture = Fixture(this, transport, cipher = TestCipher())
        val repo = fixture.repository()
        repo.save(null, "Public Monitor", "public.example", ProbeKind.MONITOR)
        repo.save(null, "Private Lite", "private.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("api-secret"))

        val panels = repo.panels.first()
        val authPanel = panels.single { it.kind == ProbeKind.LITE }
        assertEquals(listOf("node-hk", "node-hidden"), authPanel.snapshot.nodes.map { it.id })

        val backedUpJson = fixture.rawPanelStoreValues().joinToString("\n")
        assertTrue(backedUpJson.contains("Sampled"))
        assertFalse(backedUpJson.contains("node-hk"))
        assertFalse(backedUpJson.contains("Hong Kong GIA"))
        assertFalse(backedUpJson.contains("node-hidden"))
        assertFalse(backedUpJson.contains("Internal Relay"))
        assertFalse(backedUpJson.contains("CN2 GIA"))
        assertFalse(backedUpJson.contains("1 Gbps"))

        // Refreshing the authenticated panel keeps the updated snapshot out of the backed-up panel store too.
        fixture.now += 30_000L
        repo.refresh(authPanel)
        val refreshed = repo.panels.first().single { it.id == authPanel.id }
        assertEquals(fixture.now, refreshed.snapshot.fetchedAt)
        assertFalse(fixture.rawPanelStoreValues().joinToString("\n").contains("Internal Relay"))

        // Switching back to PUBLIC removes both the credential and the private snapshot from the credential store.
        repo.save(authPanel.id, "Now Public", authPanel.address, ProbeKind.LITE, ProbeAuthInput.Public)
        val switched = repo.panels.first().single { it.id == authPanel.id }
        assertEquals(ProbeAuthMode.PUBLIC, switched.authMode)
        assertEquals(listOf("node-hk"), switched.snapshot.nodes.map { it.id })
        assertTrue(fixture.rawCredentialStoreValues().isEmpty())
    }

    @Test
    fun `failed edit save preserves the existing credential and authenticated snapshot`() = runTest {
        var failNextPanelWrite = false
        val seenAuthHeaders = mutableListOf<String?>()
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                seenAuthHeaders += request.headers["Authorization"]
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                return when (method) {
                    "common:getMe" -> httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}""")

                    "common:getNodes" -> httpResponse(
                        if (request.headers["Authorization"] == "Bearer new-key-222") {
                            """{"jsonrpc":"2.0","id":1,"result":{"node-new":{"uuid":"node-new","name":"Replacement"}}}"""
                        } else {
                            Fixtures.load("probe/lite-nodes.json")
                        },
                    )

                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))

                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))

                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val fixture = Fixture(
            scope = this,
            transport = transport,
            onBeforeUpdate = {
                if (failNextPanelWrite) {
                    failNextPanelWrite = false
                    throw IOException("disk full")
                }
            },
            cipher = TestCipher(),
        )
        val repo = fixture.repository()
        repo.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("old-key-111"))
        val initial = repo.panels.first().single()
        assertEquals(listOf("node-hk", "node-hidden"), initial.snapshot.nodes.map { it.id })

        // Case 1: replacing credentials fails while persisting the panel list -> old credential & snapshot must be restored.
        failNextPanelWrite = true
        assertEquals(
            ProbeError.STORAGE,
            assertFailsWith<ProbeException> {
                repo.save(initial.id, "Lite New", initial.address, ProbeKind.LITE, ProbeAuthInput.ApiKey("new-key-222"))
            }.error,
        )
        assertEquals("old-key-111", fixture.activeCredential(initial.id)?.secret)
        assertEquals(initial.snapshot, repo.panels.first().single().snapshot)

        // Case 2: switching an authenticated panel back to PUBLIC fails -> old credential & snapshot stay intact.
        failNextPanelWrite = true
        assertEquals(
            ProbeError.STORAGE,
            assertFailsWith<ProbeException> {
                repo.save(initial.id, "Lite Public", initial.address, ProbeKind.LITE, ProbeAuthInput.Public)
            }.error,
        )
        assertEquals("old-key-111", fixture.activeCredential(initial.id)?.secret)
        assertEquals(ProbeAuthMode.API_KEY, repo.panels.first().single().authMode)
        assertEquals(initial.snapshot, repo.panels.first().single().snapshot)

        // Subsequent refresh still authenticates with the preserved original key.
        seenAuthHeaders.clear()
        fixture.now += 30_000L
        repo.refresh(repo.panels.first().single())
        assertTrue(seenAuthHeaders.isNotEmpty())
        assertTrue(seenAuthHeaders.all { it == "Bearer old-key-111" })
    }

    @Test
    fun `authenticated snapshot matches only the committed panel config and never leaks during staged edits`() = runTest {
        val commitEntered = CompletableDeferred<Unit>()
        val releaseCommit = CompletableDeferred<Unit>()
        var blockNextPanelWrite = false
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                return when (method) {
                    "common:getMe" -> httpResponse("""{"jsonrpc":"2.0","id":1,"result":{"logged_in":true,"username":"api_key"}}""")

                    "common:getNodes" -> httpResponse(
                        if (request.url.startsWith("https://b.example")) {
                            """{"jsonrpc":"2.0","id":1,"result":{"node-b":{"uuid":"node-b","name":"Site B Private"}}}"""
                        } else {
                            Fixtures.load("probe/lite-nodes.json")
                        },
                    )

                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))

                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))

                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val fixture = Fixture(
            scope = this,
            transport = transport,
            onBeforeUpdate = {
                if (blockNextPanelWrite) {
                    blockNextPanelWrite = false
                    commitEntered.complete(Unit)
                    releaseCommit.await()
                    throw IOException("commit failed after staging credential")
                }
            },
            cipher = TestCipher(),
        )
        val repo = fixture.repository()
        repo.save(null, "Site A", "a.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("key-a"))
        val initial = repo.panels.first().single()
        assertEquals(listOf("node-hk", "node-hidden"), initial.snapshot.nodes.map { it.id })

        // Stage an edit to Site B and pause before the panel store commits: readers must still see Site A's snapshot.
        blockNextPanelWrite = true
        val failedEdit = launch {
            assertEquals(
                ProbeError.STORAGE,
                assertFailsWith<ProbeException> {
                    repo.save(initial.id, "Site B", "b.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("key-b"))
                }.error,
            )
        }
        commitEntered.await()
        val duringStaging = repo.panels.first().single()
        assertEquals("https://a.example", duringStaging.address)
        assertEquals(listOf("node-hk", "node-hidden"), duringStaging.snapshot.nodes.map { it.id })

        releaseCommit.complete(Unit)
        failedEdit.join()

        val afterFailure = repo.panels.first().single()
        assertEquals("https://a.example", afterFailure.address)
        assertEquals(listOf("node-hk", "node-hidden"), afterFailure.snapshot.nodes.map { it.id })
        assertEquals("key-a", fixture.activeCredential(initial.id)?.secret)

        // Even if the active slot holds a snapshot recorded for a different origin, it is rejected rather than shown.
        val activeRevision = requireNotNull(fixture.activeRevision(initial.id))
        fixture.credentialStore.saveSnapshot(
            panelId = initial.id,
            revision = activeRevision,
            snapshot = StoredProbeSnapshot(
                origin = "https://other.example",
                kind = ProbeKind.LITE,
                authMode = ProbeAuthMode.API_KEY,
                snapshot = initial.snapshot,
            ),
        )
        assertTrue(repo.panels.first().single().snapshot.nodes.isEmpty())
    }

    @Test
    fun `Lite history distinguishes expired credentials from unsupported endpoints on hidden nodes`() = runTest {
        var loggedIn = true
        var failHistoryAsInvalidParams = false
        val transport = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                if (request.url.contains("/api/records/load")) {
                    return if (failHistoryAsInvalidParams) {
                        httpResponse("""{"status":"error","message":"UUID is required"}""", code = 400)
                    } else {
                        httpResponse(Fixtures.load("probe/komari-load-history.json"))
                    }
                }
                val method = Json.parseToJsonElement((request.body as HttpBody.Text).content)
                    .jsonObject["method"]!!.jsonPrimitive.content
                return when (method) {
                    "common:getMe" -> httpResponse(
                        """{"jsonrpc":"2.0","id":1,"result":{"logged_in":$loggedIn,"username":${if (loggedIn) "\"api_key\"" else "\"\""}}}""",
                    )

                    "common:getNodes" -> httpResponse(Fixtures.load("probe/lite-nodes.json"))

                    "common:getNodesLatestStatus" -> httpResponse(Fixtures.load("probe/lite-latest.json"))

                    "public:getPublicReturnRoutes" -> httpResponse(Fixtures.load("probe/lite-return-routes.json"))

                    "common:getRecords" -> if (failHistoryAsInvalidParams) {
                        httpResponse("""{"jsonrpc":"2.0","id":1,"error":{"code":-32602,"message":"UUID not found"}}""")
                    } else {
                        httpResponse(Fixtures.load("probe/lite-ping-history.json"))
                    }

                    else -> error("Unexpected RPC method: $method")
                }
            }
        }
        val repo = Fixture(this, transport, cipher = TestCipher()).repository()
        repo.save(null, "Lite", "lite.example", ProbeKind.LITE, ProbeAuthInput.ApiKey("key-123"))
        val panel = repo.panels.first().single()
        val hiddenNode = panel.snapshot.nodes.single { it.id == "node-hidden" }

        // Expired credential on a public site with hidden nodes: HTTP 400 / RPC -32602 must surface as ACCESS.
        loggedIn = false
        failHistoryAsInvalidParams = true
        assertEquals(
            ProbeError.ACCESS,
            assertFailsWith<ProbeException> {
                repo.history(panel, hiddenNode, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
            }.error,
        )
        assertEquals(
            ProbeError.ACCESS,
            assertFailsWith<ProbeException> {
                repo.history(panel, hiddenNode, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
            }.error,
        )

        // When the credential is still valid, HTTP 400 / RPC -32602 must stay UNSUPPORTED.
        loggedIn = true
        assertEquals(
            ProbeError.UNSUPPORTED,
            assertFailsWith<ProbeException> {
                repo.history(panel, hiddenNode, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
            }.error,
        )
        assertEquals(
            ProbeError.UNSUPPORTED,
            assertFailsWith<ProbeException> {
                repo.history(panel, hiddenNode, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
            }.error,
        )
    }

    @Test
    fun `list sort and compact preferences persist across instances and ignore unknown sort values`() = runTest {
        val transport = RecordingTransport(httpResponse(KOMARI_NODES), httpResponse(Fixtures.load("probe/komari-latest.json")))
        val fixture = Fixture(this, transport)
        val repo = fixture.repository()

        assertEquals(ProbeListPreferences(sort = ProbeListSort.PROBLEMS_FIRST, compactOverride = null), repo.listPreferences.first())

        repo.setListSort(ProbeListSort.PANEL_ORDER)
        repo.setCompactOverride(true)
        assertEquals(ProbeListPreferences(sort = ProbeListSort.PANEL_ORDER, compactOverride = true), repo.listPreferences.first())

        // Saving a panel rewrites panels JSON without disturbing persisted list preferences.
        repo.save(null, "Komari", "komari.example", ProbeKind.KOMARI)
        val reopened = Fixture(this, transport, initial = fixture.panelStoreSnapshot()).repository()
        assertEquals(ProbeListPreferences(sort = ProbeListSort.PANEL_ORDER, compactOverride = true), reopened.listPreferences.first())

        reopened.setCompactOverride(false)
        assertEquals(ProbeListPreferences(sort = ProbeListSort.PANEL_ORDER, compactOverride = false), reopened.listPreferences.first())

        val unknownSortPrefs = preferencesOf(stringPreferencesKey("list-sort") to "UNKNOWN_FUTURE_SORT")
        val fallbackRepo = Fixture(this, transport, initial = unknownSortPrefs).repository()
        assertEquals(ProbeListPreferences(sort = ProbeListSort.PROBLEMS_FIRST, compactOverride = null), fallbackRepo.listPreferences.first())
    }

    @Test
    fun `newer preference write supersedes queued earlier writes without losing independent preferences`() = runTest {
        val firstUpdateStarted = CompletableDeferred<Unit>()
        val releaseFirstUpdate = CompletableDeferred<Unit>()
        var updateCalls = 0
        val fixture = Fixture(
            scope = this,
            transport = RecordingTransport(httpResponse("")),
            onBeforeUpdate = {
                updateCalls++
                if (updateCalls == 1) {
                    firstUpdateStarted.complete(Unit)
                    releaseFirstUpdate.await()
                }
            },
        )
        val repo = fixture.repository()

        val firstSort = launch(start = CoroutineStart.UNDISPATCHED) { repo.setListSort(ProbeListSort.PANEL_ORDER) }
        firstUpdateStarted.await()
        val staleQueuedSort = launch(start = CoroutineStart.UNDISPATCHED) { repo.setListSort(ProbeListSort.CPU) }
        val queuedCompact = launch(start = CoroutineStart.UNDISPATCHED) { repo.setCompactOverride(true) }
        val newerSort = launch(start = CoroutineStart.UNDISPATCHED) { repo.setListSort(ProbeListSort.NAME) }

        releaseFirstUpdate.complete(Unit)
        firstSort.join()
        staleQueuedSort.join()
        queuedCompact.join()
        newerSort.join()

        assertEquals(
            ProbeListPreferences(sort = ProbeListSort.NAME, compactOverride = true),
            repo.listPreferences.first(),
        )
    }

    @Test
    fun `listPreferences surfaces storage error on IOException and recovers on re-collection`() = runTest {
        var failRead = true
        val saved = preferencesOf(
            stringPreferencesKey("list-sort") to ProbeListSort.PANEL_ORDER.name,
            booleanPreferencesKey("compact-override") to true,
        )
        val flakyStore = object : DataStore<Preferences> {
            override val data: Flow<Preferences>
                get() = flow {
                    if (failRead) throw IOException("transient read failure")
                    emit(saved)
                }

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = transform(saved)
        }
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = DefaultProbeRepository(
            dataStore = flakyStore,
            http = RecordingTransport(httpResponse("")),
            clock = AppClock { 10_000L },
            dispatchers = AppDispatchers(dispatcher, dispatcher, dispatcher),
        )

        assertEquals(
            ProbeError.STORAGE,
            assertFailsWith<ProbeException> { repo.listPreferences.first() }.error,
        )

        failRead = false
        assertEquals(
            ProbeListPreferences(sort = ProbeListSort.PANEL_ORDER, compactOverride = true),
            repo.listPreferences.first(),
        )
    }

    private class TestCipher : SecretCipher {
        override fun encrypt(plaintext: String): String = SecretCipher.MARKER + plaintext.reversed()

        override fun decrypt(stored: String): String =
            if (SecretCipher.isEncrypted(stored)) stored.removePrefix(SecretCipher.MARKER).reversed() else ""
    }

    @Test
    fun `CFSM separates JSON Turnstile denials from browser challenges`() = runTest {
        val transport = RecordingTransport(
            httpResponse("""{"error":"Turnstile verification required"}""", 403),
            httpResponse("<html>cf-chl-widget Cloudflare challenge</html>", 403),
        )
        val repository = Fixture(this, transport).repository()

        val jsonFailure = assertFailsWith<ProbeException> {
            repository.save(null, "", "json.example", ProbeKind.CFSM)
        }
        assertEquals(ProbeError.TURNSTILE_REQUIRED, jsonFailure.error)

        val browserFailure = assertFailsWith<ProbeException> {
            repository.save(null, "", "browser.example", ProbeKind.CFSM)
        }
        assertEquals(ProbeError.CHALLENGE, browserFailure.error)
        assertEquals(
            listOf("https://json.example/api/servers", "https://browser.example/api/servers"),
            transport.requests.map { it.url },
        )
    }

    @Test
    fun `CFSM rejects site keys with characters outside the Turnstile format`() = runTest {
        val transport = RecordingTransport(httpResponse("""{"turnstile_enabled":true,"turnstile_site_key":"not a site key"}"""))
        val repository = Fixture(this, transport).repository()

        val failure = assertFailsWith<ProbeException> {
            repository.loadTurnstileChallenge("cf.example", ProbeKind.CFSM)
        }

        assertEquals(ProbeError.UNSUPPORTED, failure.error)
    }

    @Test
    fun `CFSM Turnstile exchanges a real token and scopes its expiring proof to the panel origin`() = runTest {
        val servers = """{"servers":[{"id":"node-1","name":"Node","last_updated":1800000000}]}"""
        val transport = RecordingTransport(
            httpResponse("""{"turnstile_enabled":true,"turnstile_site_key":"site-key"}"""),
            httpResponse("""{"turnstile_enabled":true,"turnstile_verified":"server-proof"}"""),
            httpResponse(servers),
            httpResponse("[]"),
            httpResponse(servers),
            httpResponse(servers),
        )
        val fixture = Fixture(this, transport).apply { now = 1_800_000_000_000L }
        val repository = fixture.repository()

        val challenge = repository.loadTurnstileChallenge("CF.EXAMPLE:443/", ProbeKind.CFSM)
        assertEquals("https://cf.example", challenge.origin)
        assertEquals("site-key", challenge.siteKey)
        repository.submitTurnstileToken("https://Cf.Example/", ProbeKind.CFSM, "real-one-time-token")
        assertTrue(repository.panels.first().isEmpty())

        repository.save(null, "CF panel", "https://CF.EXAMPLE/", ProbeKind.CFSM)
        val panel = repository.panels.first().single()
        repository.history(panel, panel.snapshot.nodes.single(), ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.RESOURCES)

        repository.save(null, "Other panel", "other.example", ProbeKind.CFSM)

        assertEquals(
            listOf(
                "https://cf.example/api/config",
                "https://cf.example/api/config",
                "https://cf.example/api/servers",
                "https://cf.example/api/history/all?id=node-1&hours=6",
            ),
            transport.requests.take(4).map { it.url },
        )
        assertNull(transport.requests[0].headers["X-Turnstile-Token"])
        assertEquals("real-one-time-token", transport.requests[1].headers["X-Turnstile-Token"])
        assertEquals("server-proof", transport.requests[2].headers["X-Turnstile-Verified"])
        assertEquals("server-proof", transport.requests[3].headers["X-Turnstile-Verified"])
        assertNull(transport.requests[2].headers["X-Turnstile-Token"])
        assertNull(transport.requests[3].headers["X-Turnstile-Token"])
        assertNull(transport.requests[4].headers["X-Turnstile-Verified"])

        fixture.now += 3_600_001L
        repository.refresh(panel)
        assertNull(transport.requests[5].headers["X-Turnstile-Verified"])
    }

    private class Fixture(
        scope: TestScope,
        private val transport: HttpTransport,
        initial: Preferences = emptyPreferences(),
        private val onBeforeUpdate: suspend () -> Unit = {},
        private val onAfterUpdate: () -> Unit = {},
        cipher: SecretCipher? = null,
    ) {
        var now = 10_000L
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(initial)
            private val mutex = Mutex()

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = mutex.withLock {
                onBeforeUpdate()
                transform(data.value).also {
                    data.value = it
                    onAfterUpdate()
                }
            }
        }

        private val credDataStore = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            private val mutex = Mutex()

            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = mutex.withLock {
                transform(data.value).also { data.value = it }
            }
        }
        val credentialStore: ProbeCredentialStore = if (cipher != null) {
            DataStoreProbeCredentialStore(credDataStore, cipher)
        } else {
            InMemoryProbeCredentialStore()
        }

        fun rawCredentialStoreValues(): List<String> = credDataStore.data.value.asMap().values.map { it.toString() }

        fun rawPanelStoreValues(): List<String> = store.data.value.asMap().values.map { it.toString() }

        fun panelStoreSnapshot(): Preferences = store.data.value

        fun activeRevision(panelId: String): Long? {
            val raw = store.data.value[stringPreferencesKey("auth-revisions")] ?: return null
            return Json.decodeFromString<Map<String, Long>>(raw)[panelId]
        }

        suspend fun activeCredential(panelId: String): ProbeCredential? {
            val revision = activeRevision(panelId) ?: return null
            return credentialStore.read(panelId, revision)
        }

        fun repository() = DefaultProbeRepository(
            store,
            transport,
            AppClock { now },
            AppDispatchers(dispatcher, dispatcher, dispatcher),
            credentialStore,
        )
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
