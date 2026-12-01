package io.github.nodyssey.ui.tools

import io.github.nodyssey.data.probe.ProbeHistory
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeRepository
import io.github.nodyssey.data.probe.ProbeSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class ProbeViewModelTest {
    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `user pull-to-refresh during a background refresh is queued instead of dropped and bumps history revision`() = runTest(mainDispatcher) {
        val bgStarted = CompletableDeferred<Unit>()
        val releaseBg = CompletableDeferred<Unit>()
        var refreshCalls = 0
        val panel = samplePanel(ProbeKind.KOMARI)
        val repo = FakeProbeRepository(
            initial = listOf(panel),
            onRefresh = {
                refreshCalls++
                if (refreshCalls == 1) {
                    bgStarted.complete(Unit)
                    releaseBg.await()
                }
            },
        )
        val viewModel = ProbeViewModel(repo)
        advanceUntilIdle()

        val bgJob = launch { viewModel.refresh(panel.id, "n1", userInitiated = false) }
        bgStarted.await()
        assertEquals(0, viewModel.uiState.value.historyRevision)

        // User pulls to refresh while background refresh holds the mutex.
        viewModel.refreshNow(panel.id, "n1")
        advanceUntilIdle()
        assertEquals(true, viewModel.uiState.value.userRefreshing)

        releaseBg.complete(Unit)
        bgJob.join()
        advanceUntilIdle()

        assertEquals(2, refreshCalls)
        assertEquals(1, viewModel.uiState.value.historyRevision)
        assertFalse(viewModel.uiState.value.refreshing)
        assertFalse(viewModel.uiState.value.userRefreshing)

        // Subsequent background tick also keeps history in sync.
        viewModel.refresh(panel.id, "n1", userInitiated = false)
        assertEquals(2, viewModel.uiState.value.historyRevision)
    }

    @Test
    fun `Monitor detail refresh runs panel refresh and latency query concurrently`() = runTest(mainDispatcher) {
        val panelStarted = CompletableDeferred<Unit>()
        val latencyStarted = CompletableDeferred<Unit>()
        val panel = samplePanel(ProbeKind.MONITOR)
        val repo = FakeProbeRepository(
            initial = listOf(panel),
            onRefresh = {
                panelStarted.complete(Unit)
                latencyStarted.await()
            },
            onMonitorLatencies = { _, _ ->
                latencyStarted.complete(Unit)
                panelStarted.await()
                listOf(ProbeLatency("Tokyo", 18, 0.0, targetId = 12L))
            },
        )
        val viewModel = ProbeViewModel(repo)
        advanceUntilIdle()

        viewModel.refresh(panel.id, "n1", userInitiated = false)

        assertEquals(listOf(ProbeLatency("Tokyo", 18, 0.0, targetId = 12L)), viewModel.uiState.value.monitorLatencies)
        assertFalse(viewModel.uiState.value.monitorLatenciesLoading)
    }

    @Test
    fun `card latency sparklines use monotonic TTL, isolate panel address changes, evict stale entries, and support Monitor`() =
        runTest(mainDispatcher) {
            var historyCalls = 0
            val timeSource = TestTimeSource()
            val panelA = samplePanel(ProbeKind.KOMARI).let { base ->
                val nodeWithLatencies = base.snapshot.nodes.single().copy(
                    latencies = listOf(ProbeLatency("联通", 168, 0.0, targetId = 1L)),
                )
                base.copy(snapshot = base.snapshot.copy(nodes = listOf(nodeWithLatencies)))
            }
            val panelB = panelA.copy(address = "https://other.example")
            val monitorPanel = samplePanel(ProbeKind.MONITOR).copy(id = "m1", address = "https://mon.example")

            val repo = FakeProbeRepository(
                initial = listOf(panelA, monitorPanel),
                onHistory = { panel, _, _, _ ->
                    historyCalls++
                    ProbeHistory(
                        endAt = 10_000L,
                        latency = listOf(
                            ProbeLatencyHistory(
                                targetId = 1L,
                                name = if (panel.address.contains("other")) "NewNet" else "联通",
                                records = listOf(ProbeLatencyRecord(9_000L, 168)),
                                intervalMillis = 60_000L,
                            ),
                        ),
                    )
                },
            )
            val viewModel = ProbeViewModel(repo, timeSource = timeSource)
            advanceUntilIdle()

            val node = panelA.snapshot.nodes.single()
            val keyA = ProbeCardLatencyKey(panelA.id, panelA.address, panelA.kind, node.id)
            viewModel.loadCardLatencySparklines(panelA, node)
            assertEquals(1, historyCalls)
            assertEquals(1, viewModel.uiState.value.cardLatencyHistory[keyA]?.size)

            // Within 60s monotonic TTL, repeated loads do not re-fetch.
            timeSource += 30.seconds
            viewModel.loadCardLatencySparklines(panelA, node)
            assertEquals(1, historyCalls)

            // After 60s monotonic TTL, a newer call refreshes.
            timeSource += 35.seconds
            viewModel.loadCardLatencySparklines(panelA, node)
            assertEquals(2, historyCalls)

            // Editing panel address evicts old key and isolates cache for new address.
            repo.panels.value = listOf(panelB, monitorPanel)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.cardLatencyHistory.containsKey(keyA))

            val keyB = ProbeCardLatencyKey(panelB.id, panelB.address, panelB.kind, node.id)
            viewModel.loadCardLatencySparklines(panelB, node)
            assertEquals(3, historyCalls)
            assertEquals("NewNet", viewModel.uiState.value.cardLatencyHistory[keyB]?.single()?.name)

            // Monitor overview cards without inline latencies also fetch sparklines lazily.
            val monNode = monitorPanel.snapshot.nodes.single()
            val monKey = ProbeCardLatencyKey(monitorPanel.id, monitorPanel.address, monitorPanel.kind, monNode.id)
            viewModel.loadCardLatencySparklines(monitorPanel, monNode)
            assertEquals(4, historyCalls)
            assertTrue(viewModel.uiState.value.cardLatencyHistory[monKey]?.isNotEmpty() == true)
        }

    private fun samplePanel(kind: ProbeKind) = ProbePanel(
        id = "p1",
        name = "Panel",
        address = "https://probe.example",
        kind = kind,
        snapshot = ProbeSnapshot(
            nodes = listOf(
                ProbeNode(
                    id = "n1",
                    name = "Node 1",
                    region = "HK",
                    group = null,
                    online = true,
                    sampledAt = 10_000L,
                    cpuPercent = 12.0,
                    memoryUsed = 500L,
                    memoryTotal = 1000L,
                    diskUsed = 500L,
                    diskTotal = 1000L,
                    downloadRate = 100L,
                    uploadRate = 50L,
                ),
            ),
            fetchedAt = 10_000L,
        ),
    )

    private class FakeProbeRepository(
        initial: List<ProbePanel>,
        private val onRefresh: suspend (ProbePanel) -> Unit = {},
        private val onMonitorLatencies: suspend (ProbePanel, ProbeNode) -> List<ProbeLatency> = { _, _ -> emptyList() },
        private val onHistory: suspend (ProbePanel, ProbeNode, ProbeHistoryRange, ProbeHistoryKind) -> ProbeHistory = { _, _, _, _ ->
            ProbeHistory(endAt = 10_000L)
        },
    ) : ProbeRepository {
        override val panels = MutableStateFlow(initial)

        override suspend fun save(id: String?, name: String, address: String, kind: ProbeKind) = Unit

        override suspend fun remove(id: String) = Unit

        override suspend fun refresh(panel: ProbePanel) = onRefresh(panel)

        override suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode) = onMonitorLatencies(panel, node)

        override suspend fun history(
            panel: ProbePanel,
            node: ProbeNode,
            range: ProbeHistoryRange,
            kind: ProbeHistoryKind,
        ) = onHistory(panel, node, range, kind)
    }
}
