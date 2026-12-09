package io.github.nodyssey.ui.tools

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import io.github.nodyssey.data.probe.DefaultProbeRepository
import io.github.nodyssey.data.probe.ProbeAuthInput
import io.github.nodyssey.data.probe.ProbeAuthMode
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeException
import io.github.nodyssey.data.probe.ProbeHistory
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeListPreferences
import io.github.nodyssey.data.probe.ProbeListSort
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeRepository
import io.github.nodyssey.data.probe.ProbeResourceRecord
import io.github.nodyssey.data.probe.ProbeSnapshot
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okio.IOException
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
    fun `Monitor detail refresh runs panel refresh and 1H latency history concurrently without duplicate ping calls`() = runTest(mainDispatcher) {
        val panelStarted = CompletableDeferred<Unit>()
        val latencyStarted = CompletableDeferred<Unit>()
        var historyCalls = 0
        val panel = samplePanel(ProbeKind.MONITOR)
        val repo = FakeProbeRepository(
            initial = listOf(panel),
            onRefresh = {
                panelStarted.complete(Unit)
                latencyStarted.await()
            },
            onHistory = { _, _, _, _ ->
                historyCalls++
                latencyStarted.complete(Unit)
                panelStarted.await()
                ProbeHistory(
                    endAt = 10_000L,
                    latency = listOf(
                        ProbeLatencyHistory(
                            targetId = 12L,
                            name = "Tokyo",
                            records = listOf(ProbeLatencyRecord(9_000L, 18)),
                            intervalMillis = 60_000L,
                            lossPercent = 35.5,
                        ),
                    ),
                )
            },
        )
        val viewModel = ProbeViewModel(repo)
        advanceUntilIdle()

        viewModel.refresh(panel.id, "n1", userInitiated = false)

        assertEquals(1, historyCalls)
        assertEquals(listOf(ProbeLatency("Tokyo", 18, 35.5, targetId = 12L)), viewModel.uiState.value.monitorLatencies)
        assertFalse(viewModel.uiState.value.monitorLatenciesLoading)
        val key = ProbeHistoryKey(panel.address, panel.kind, "n1", ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        assertEquals(1, viewModel.uiState.value.history[key]?.data?.latency?.size)

        // Second entry point (preload/chart) at same revision reuses cached result with zero extra HTTP calls.
        viewModel.loadHistory(panel, panel.snapshot.nodes.single(), key, revision = viewModel.uiState.value.historyRevision)
        assertEquals(1, historyCalls)
    }

    @Test
    fun `same-revision fast failure is reused across dual entry points until explicit retry`() = runTest(mainDispatcher) {
        var calls = 0
        var shouldFail = true
        val panel = samplePanel(ProbeKind.MONITOR)
        val node = panel.snapshot.nodes.single()
        val repo = FakeProbeRepository(
            initial = listOf(panel),
            onHistory = { _, _, _, _ ->
                calls++
                if (shouldFail) throw ProbeException(ProbeError.ACCESS)
                ProbeHistory(
                    endAt = 10_000L,
                    latency = listOf(ProbeLatencyHistory(12L, "Tokyo", listOf(ProbeLatencyRecord(9_000L, 18)), 60_000L, 0.0)),
                )
            },
        )
        val viewModel = ProbeViewModel(repo)
        advanceUntilIdle()

        val key = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        viewModel.refresh(panel.id, node.id, userInitiated = false)
        assertEquals(1, calls)
        assertEquals(ProbeError.ACCESS, viewModel.uiState.value.history[key]?.error)

        // Second entry point arriving after fast failure at the same revision reuses the error without re-fetching.
        viewModel.loadHistory(panel, node, key, revision = viewModel.uiState.value.historyRevision, forceRefresh = false)
        assertEquals(1, calls)

        // Explicit retry forces a fresh fetch and succeeds.
        shouldFail = false
        viewModel.loadHistory(panel, node, key, revision = viewModel.uiState.value.historyRevision, forceRefresh = true)
        assertEquals(2, calls)
        assertEquals(null, viewModel.uiState.value.history[key]?.error)
        assertEquals(1, viewModel.uiState.value.history[key]?.data?.latency?.size)
    }

    @Test
    fun `cancelling a history caller mid-flight never sticks loading true and CFSM shares one history call`() = runTest(mainDispatcher) {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var calls = 0
        val panel = samplePanel(ProbeKind.CFSM)
        val node = panel.snapshot.nodes.single()
        val repo = FakeProbeRepository(
            initial = listOf(panel),
            onHistory = { _, _, _, _ ->
                calls++
                started.complete(Unit)
                release.await()
                ProbeHistory(
                    endAt = 10_000L,
                    resources = listOf(ProbeResourceRecord(9_000L, 12.0, 500L, 500L, 100L, 50L)),
                    latency = listOf(
                        ProbeLatencyHistory(1L, "CT", listOf(ProbeLatencyRecord(9_000L, 42)), intervalMillis = null),
                    ),
                )
            },
        )
        val viewModel = ProbeViewModel(repo)
        advanceUntilIdle()

        val resKey = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
        val latKey = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)

        val firstCaller = launch { viewModel.loadHistory(panel, node, resKey, revision = 0) }
        started.await()
        assertTrue(viewModel.uiState.value.history[resKey]?.loading == true)

        // Simulate user switching away (cancelling first LaunchedEffect) and switching back on same revision.
        firstCaller.cancel()
        val reentryCaller = launch { viewModel.loadHistory(panel, node, resKey, revision = 0) }
        val latencyPreload = launch { viewModel.loadHistory(panel, node, latKey, revision = 0) }
        release.complete(Unit)
        reentryCaller.join()
        latencyPreload.join()
        advanceUntilIdle()

        assertEquals(1, calls)
        assertFalse(viewModel.uiState.value.history[resKey]?.loading == true)
        assertFalse(viewModel.uiState.value.history[latKey]?.loading == true)
        assertEquals(1, viewModel.uiState.value.history[resKey]?.data?.resources?.size)
        assertEquals(1, viewModel.uiState.value.history[latKey]?.data?.latency?.size)
    }

    @Test
    fun `card latency sparklines use monotonic TTL, true LRU recency, failure stale tracking, and Monitor support`() =
        runTest(mainDispatcher) {
            var historyCalls = 0
            var failNext = false
            val timeSource = TestTimeSource()
            val panelA = samplePanel(ProbeKind.KOMARI).let { base ->
                val nodes = (1..66).map { i ->
                    base.snapshot.nodes.single().copy(
                        id = "n$i",
                        name = "Node $i",
                        latencies = listOf(ProbeLatency("联通", 168, 0.0, targetId = 1L)),
                    )
                }
                base.copy(snapshot = base.snapshot.copy(nodes = nodes))
            }
            val panelB = panelA.copy(address = "https://other.example")
            val monitorPanel = samplePanel(ProbeKind.MONITOR).copy(id = "m1", address = "https://mon.example")

            val repo = FakeProbeRepository(
                initial = listOf(panelA, monitorPanel),
                onHistory = { panel, _, _, _ ->
                    historyCalls++
                    if (failNext) throw ProbeException(ProbeError.NETWORK)
                    ProbeHistory(
                        endAt = 10_000L,
                        latency = listOf(
                            ProbeLatencyHistory(
                                targetId = 1L,
                                name = if (panel.address.contains("other")) "NewNet" else "联通",
                                records = listOf(ProbeLatencyRecord(9_000L, 168)),
                                intervalMillis = 60_000L,
                                lossPercent = 0.0,
                            ),
                        ),
                    )
                },
            )
            val viewModel = ProbeViewModel(repo, timeSource = timeSource)
            advanceUntilIdle()

            val node1 = panelA.snapshot.nodes[0]
            val node2 = panelA.snapshot.nodes[1]
            val key1 = ProbeCardLatencyKey(panelA.id, panelA.address, panelA.kind, node1.id)
            val key2 = ProbeCardLatencyKey(panelA.id, panelA.address, panelA.kind, node2.id)
            viewModel.loadCardLatencySparklines(panelA, node1)
            assertEquals(1, historyCalls)
            assertEquals(1, viewModel.uiState.value.cardLatencyHistory[key1]?.size)

            // Within 60s monotonic TTL, repeated load does not re-fetch and refreshes LRU recency.
            timeSource += 30.seconds
            viewModel.loadCardLatencySparklines(panelA, node1)
            assertEquals(1, historyCalls)

            // Fill remaining 63 slots (n2..n64), touch n1 within TTL, then insert n65 -> n2 is evicted, n1 survives!
            for (i in 1 until 64) {
                viewModel.loadCardLatencySparklines(panelA, panelA.snapshot.nodes[i])
            }
            viewModel.loadCardLatencySparklines(panelA, node1) // touch n1 recency (still within 60s TTL)
            viewModel.loadCardLatencySparklines(panelA, panelA.snapshot.nodes[64]) // 65th item triggers eviction
            assertTrue(viewModel.uiState.value.cardLatencyHistory.containsKey(key1))
            assertFalse(viewModel.uiState.value.cardLatencyHistory.containsKey(key2))

            // Original TTL timestamp on n1 was preserved -> after +35s (total 65s), n1 refreshes.
            timeSource += 35.seconds
            val callsBeforeRefresh = historyCalls
            viewModel.loadCardLatencySparklines(panelA, node1)
            assertEquals(callsBeforeRefresh + 1, historyCalls)

            // Failed refresh marks key stale until a later call succeeds.
            timeSource += 65.seconds
            failNext = true
            viewModel.loadCardLatencySparklines(panelA, node1)
            assertTrue(key1 in viewModel.uiState.value.cardLatencyFailed)
            failNext = false
            viewModel.loadCardLatencySparklines(panelA, node1)
            assertFalse(key1 in viewModel.uiState.value.cardLatencyFailed)

            // Editing panel address evicts old key and isolates cache for new address.
            repo.panelsFlow.value = listOf(panelB, monitorPanel)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.cardLatencyHistory.containsKey(key1))

            val keyB = ProbeCardLatencyKey(panelB.id, panelB.address, panelB.kind, node1.id)
            viewModel.loadCardLatencySparklines(panelB, node1)
            assertEquals("NewNet", viewModel.uiState.value.cardLatencyHistory[keyB]?.single()?.name)

            // Monitor overview cards without inline latencies also fetch sparklines lazily.
            val monNode = monitorPanel.snapshot.nodes.single()
            val monKey = ProbeCardLatencyKey(monitorPanel.id, monitorPanel.address, monitorPanel.kind, monNode.id)
            viewModel.loadCardLatencySparklines(monitorPanel, monNode)
            assertTrue(viewModel.uiState.value.cardLatencyHistory[monKey]?.isNotEmpty() == true)
        }

    @Test
    fun `Lite loads card latency sparklines and drops stale cache when auth mode changes`() =
        runTest(mainDispatcher) {
            val node = samplePanel(ProbeKind.LITE).snapshot.nodes.single().copy(
                latencies = listOf(ProbeLatency("Guangzhou CT", 13, 0.0, targetId = 12L, routeLine = "CN2 GIA")),
            )
            val publicPanel = samplePanel(ProbeKind.LITE).copy(
                authMode = ProbeAuthMode.PUBLIC,
                snapshot = ProbeSnapshot(listOf(node), 10_000L),
            )
            var savedAuth: ProbeAuthInput? = null
            var historyCalls = 0
            val repo = FakeProbeRepository(
                initial = listOf(publicPanel),
                onSave = { _, _, _, _, auth -> savedAuth = auth },
                onHistory = { panel, _, _, _ ->
                    historyCalls++
                    ProbeHistory(
                        endAt = 10_000L,
                        latency = listOf(
                            ProbeLatencyHistory(
                                targetId = 12L,
                                name = if (panel.authMode == ProbeAuthMode.SESSION) "AuthSeries" else "PublicSeries",
                                records = listOf(ProbeLatencyRecord(9_000L, 13)),
                                intervalMillis = 60_000L,
                            ),
                        ),
                    )
                },
            )
            val viewModel = ProbeViewModel(repo)
            advanceUntilIdle()

            val publicKey = ProbeCardLatencyKey(publicPanel.id, publicPanel.address, ProbeKind.LITE, node.id, ProbeAuthMode.PUBLIC)
            viewModel.loadCardLatencySparklines(publicPanel, node)
            assertEquals("PublicSeries", viewModel.uiState.value.cardLatencyHistory[publicKey]?.single()?.name)
            assertEquals(1, historyCalls)

            // Switching the panel from PUBLIC to SESSION must evict the old key and allow a fresh load under SESSION.
            val authPanel = publicPanel.copy(authMode = ProbeAuthMode.SESSION)
            repo.panelsFlow.value = listOf(authPanel)
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.cardLatencyHistory.containsKey(publicKey))

            val authKey = ProbeCardLatencyKey(authPanel.id, authPanel.address, ProbeKind.LITE, node.id, ProbeAuthMode.SESSION)
            viewModel.loadCardLatencySparklines(authPanel, node)
            assertEquals("AuthSeries", viewModel.uiState.value.cardLatencyHistory[authKey]?.single()?.name)
            assertEquals(2, historyCalls)

            viewModel.openEditor(authPanel)
            val authInput = ProbeAuthInput.ApiKey("lite-api-key")
            viewModel.savePanel("Lite", authPanel.address, ProbeKind.LITE, authInput)
            advanceUntilIdle()
            assertEquals(authInput, savedAuth)
        }

    @Test
    fun `list sort and compact preferences persist across view models and retry storage errors`() =
        runTest(mainDispatcher) {
            val writeStarted = CompletableDeferred<Unit>()
            val releaseWrite = CompletableDeferred<Unit>()
            var failWrite = false
            var refreshCalls = 0
            val panel = samplePanel(ProbeKind.LITE)
            val repo = FakeProbeRepository(
                initial = listOf(panel),
                onRefresh = { refreshCalls++ },
                onSetListSort = { sort, store ->
                    if (failWrite) throw ProbeException(ProbeError.STORAGE)
                    if (sort == ProbeListSort.PANEL_ORDER) {
                        writeStarted.complete(Unit)
                        releaseWrite.await()
                    }
                    store.value = store.value.copy(sort = sort)
                },
                onSetCompactOverride = { compact, store ->
                    if (failWrite) throw ProbeException(ProbeError.STORAGE)
                    store.value = store.value.copy(compactOverride = compact)
                },
            )
            val firstVm = ProbeViewModel(repo)
            advanceUntilIdle()
            assertEquals(ProbeListSort.PROBLEMS_FIRST, firstVm.uiState.value.listSort)
            assertEquals(null, firstVm.uiState.value.compactOverride)

            // Optimistic update must hold while disk write is in flight even if panels emit concurrently.
            firstVm.setListSort(ProbeListSort.PANEL_ORDER)
            assertEquals(ProbeListSort.PANEL_ORDER, firstVm.uiState.value.listSort)
            writeStarted.await()
            repo.panelsFlow.value = listOf(panel.copy(name = "Panel Refreshed"))
            advanceUntilIdle()
            assertEquals(ProbeListSort.PANEL_ORDER, firstVm.uiState.value.listSort)

            releaseWrite.complete(Unit)
            firstVm.setCompactOverride(true)
            advanceUntilIdle()
            assertEquals(ProbeListSort.PANEL_ORDER, firstVm.uiState.value.listSort)
            assertEquals(true, firstVm.uiState.value.compactOverride)

            // Re-entering the screen creates a fresh ViewModel and restores both persisted choices immediately.
            val reopenedVm = ProbeViewModel(repo)
            advanceUntilIdle()
            assertEquals(ProbeListSort.PANEL_ORDER, reopenedVm.uiState.value.listSort)
            assertEquals(true, reopenedVm.uiState.value.compactOverride)

            // Storage write failures roll back to the last persisted preference and keep storageError across panel ticks.
            failWrite = true
            reopenedVm.setListSort(ProbeListSort.CPU)
            reopenedVm.setCompactOverride(false)
            advanceUntilIdle()
            assertEquals(ProbeListSort.PANEL_ORDER, reopenedVm.uiState.value.listSort)
            assertEquals(true, reopenedVm.uiState.value.compactOverride)
            assertTrue(reopenedVm.uiState.value.storageError)

            repo.panelsFlow.value = listOf(panel.copy(name = "Panel Tick"))
            advanceUntilIdle()
            assertTrue(reopenedVm.uiState.value.storageError)

            // Retrying from the storage banner retries the failed preference saves instead of only refreshing panels.
            failWrite = false
            reopenedVm.retryStorage()
            advanceUntilIdle()
            assertEquals(ProbeListSort.CPU, reopenedVm.uiState.value.listSort)
            assertEquals(false, reopenedVm.uiState.value.compactOverride)
            assertEquals(ProbeListPreferences(sort = ProbeListSort.CPU, compactOverride = false), repo.listPreferences.value)
            assertFalse(reopenedVm.uiState.value.storageError)
            assertEquals(0, refreshCalls)
        }

    @Test
    fun `panel storage read failure terminates observer so retry recovers instead of staying stuck loading`() =
        runTest(mainDispatcher) {
            val panel = samplePanel(ProbeKind.LITE)
            var failPanelsRead = true
            val repo = FakeProbeRepository(
                initial = listOf(panel),
                initialPreferences = ProbeListPreferences(sort = ProbeListSort.PANEL_ORDER, compactOverride = true),
                panelsSource = { backing ->
                    flow {
                        if (failPanelsRead) throw ProbeException(ProbeError.STORAGE)
                        backing.collect { emit(it) }
                    }
                },
            )
            val viewModel = ProbeViewModel(repo)
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.panels)
            assertTrue(viewModel.uiState.value.storageError)

            failPanelsRead = false
            viewModel.retryStorage()
            advanceUntilIdle()
            assertEquals(listOf(panel), viewModel.uiState.value.panels)
            assertEquals(ProbeListSort.PANEL_ORDER, viewModel.uiState.value.listSort)
            assertEquals(true, viewModel.uiState.value.compactOverride)
            assertFalse(viewModel.uiState.value.storageError)
        }

    @Test
    fun `queued preference writes survive ViewModel clearing and never overwrite a reopened ViewModel selection`() =
        runTest(mainDispatcher) {
            val firstWriteStarted = CompletableDeferred<Unit>()
            val releaseFirstWrite = CompletableDeferred<Unit>()
            var updateCalls = 0
            val backingStore = object : DataStore<Preferences> {
                override val data = MutableStateFlow(emptyPreferences())
                private val mutex = Mutex()

                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = mutex.withLock {
                    updateCalls++
                    if (updateCalls == 1) {
                        firstWriteStarted.complete(Unit)
                        releaseFirstWrite.await()
                    }
                    transform(data.value).also { data.value = it }
                }
            }
            val repo = DefaultProbeRepository(
                dataStore = backingStore,
                http = object : HttpTransport {
                    override suspend fun execute(request: HttpRequest, onUploadProgress: ((Float) -> Unit)?) =
                        HttpResponse(200, request.url, emptyMap(), "")
                },
                clock = AppClock { 10_000L },
                dispatchers = AppDispatchers(mainDispatcher, mainDispatcher, mainDispatcher),
            )

            // First screen queues sort and compact updates while the first DataStore edit is in flight, then navigates back.
            val oldStore = ViewModelStore()
            val oldViewModel = ViewModelProvider.create(oldStore, ProbeViewModel.factory(repo))[ProbeViewModel::class]
            advanceUntilIdle()
            oldViewModel.setListSort(ProbeListSort.PANEL_ORDER)
            firstWriteStarted.await()
            oldViewModel.setListSort(ProbeListSort.CPU)
            oldViewModel.setCompactOverride(true)
            oldStore.clear()

            // Reopening the screen and choosing NAME must beat the old screen's queued CPU write while preserving compact=true.
            val newStore = ViewModelStore()
            val newViewModel = ViewModelProvider.create(newStore, ProbeViewModel.factory(repo))[ProbeViewModel::class]
            newViewModel.setListSort(ProbeListSort.NAME)

            releaseFirstWrite.complete(Unit)
            advanceUntilIdle()
            assertEquals(
                ProbeListPreferences(sort = ProbeListSort.NAME, compactOverride = true),
                repo.listPreferences.first(),
            )
            assertEquals(ProbeListSort.NAME, newViewModel.uiState.value.listSort)
            assertEquals(true, newViewModel.uiState.value.compactOverride)
            newStore.clear()
        }

    @Test
    fun `preference read IOException surfaces storage error and refresh restores saved preferences`() =
        runTest(mainDispatcher) {
            var failRead = true
            val savedPrefs = preferencesOf(
                stringPreferencesKey("list-sort") to ProbeListSort.PANEL_ORDER.name,
                booleanPreferencesKey("compact-override") to true,
            )
            val flakyStore = object : DataStore<Preferences> {
                private val state = MutableStateFlow(savedPrefs)

                override val data: Flow<Preferences>
                    get() = flow {
                        if (failRead) throw IOException("simulated preference read error")
                        state.collect { emit(it) }
                    }

                override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                    transform(state.value).also { state.value = it }
            }
            val repo = DefaultProbeRepository(
                dataStore = flakyStore,
                http = object : HttpTransport {
                    override suspend fun execute(request: HttpRequest, onUploadProgress: ((Float) -> Unit)?) =
                        HttpResponse(200, request.url, emptyMap(), "")
                },
                clock = AppClock { 10_000L },
                dispatchers = AppDispatchers(mainDispatcher, mainDispatcher, mainDispatcher),
            )
            val viewModel = ProbeViewModel(repo)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.storageError)

            failRead = false
            viewModel.refreshNow()
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.storageError)
            assertEquals(ProbeListSort.PANEL_ORDER, viewModel.uiState.value.listSort)
            assertEquals(true, viewModel.uiState.value.compactOverride)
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
        initialPreferences: ProbeListPreferences = ProbeListPreferences(),
        private val panelsSource: (MutableStateFlow<List<ProbePanel>>) -> Flow<List<ProbePanel>> = { it },
        private val onSave: suspend (String?, String, String, ProbeKind, ProbeAuthInput) -> Unit = { _, _, _, _, _ -> },
        private val onRefresh: suspend (ProbePanel) -> Unit = {},
        private val onMonitorLatencies: suspend (ProbePanel, ProbeNode) -> List<ProbeLatency> = { _, _ -> emptyList() },
        private val onHistory: suspend (ProbePanel, ProbeNode, ProbeHistoryRange, ProbeHistoryKind) -> ProbeHistory = { _, _, _, _ ->
            ProbeHistory(endAt = 10_000L)
        },
        private val onSetListSort: suspend (ProbeListSort, MutableStateFlow<ProbeListPreferences>) -> Unit = { sort, store ->
            store.value = store.value.copy(sort = sort)
        },
        private val onSetCompactOverride: suspend (Boolean, MutableStateFlow<ProbeListPreferences>) -> Unit = { compact, store ->
            store.value = store.value.copy(compactOverride = compact)
        },
    ) : ProbeRepository {
        val panelsFlow = MutableStateFlow(initial)
        override val panels: Flow<List<ProbePanel>>
            get() = panelsSource(panelsFlow)
        override val listPreferences = MutableStateFlow(initialPreferences)

        override suspend fun save(
            id: String?,
            name: String,
            address: String,
            kind: ProbeKind,
            auth: ProbeAuthInput,
        ) = onSave(id, name, address, kind, auth)

        override suspend fun remove(id: String) = Unit

        override suspend fun refresh(panel: ProbePanel) = onRefresh(panel)

        override suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode) = onMonitorLatencies(panel, node)

        override suspend fun history(
            panel: ProbePanel,
            node: ProbeNode,
            range: ProbeHistoryRange,
            kind: ProbeHistoryKind,
        ) = onHistory(panel, node, range, kind)

        override suspend fun setListSort(sort: ProbeListSort) = onSetListSort(sort, listPreferences)

        override suspend fun setCompactOverride(compact: Boolean) = onSetCompactOverride(compact, listPreferences)
    }
}
