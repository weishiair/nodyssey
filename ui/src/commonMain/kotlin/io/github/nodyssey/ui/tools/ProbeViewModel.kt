package io.github.nodyssey.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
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
import io.github.nodyssey.data.probe.ProbeListPreferences
import io.github.nodyssey.data.probe.ProbeListSort
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class ProbeEditorState(
    val panel: ProbePanel? = null,
    val busy: Boolean = false,
    val error: ProbeError? = null,
)

data class ProbeHistoryKey(
    val address: String,
    val provider: ProbeKind,
    val nodeId: String,
    val range: ProbeHistoryRange,
    val kind: ProbeHistoryKind,
    val authMode: ProbeAuthMode = ProbeAuthMode.PUBLIC,
)

data class ProbeCardLatencyKey(
    val panelId: String,
    val address: String,
    val kind: ProbeKind,
    val nodeId: String,
    val authMode: ProbeAuthMode = ProbeAuthMode.PUBLIC,
)

data class ProbeHistoryUiState(
    val revision: Int,
    val loading: Boolean = false,
    val data: ProbeHistory? = null,
    val error: ProbeError? = null,
)

data class ProbeUiState(
    val panels: List<ProbePanel>? = null,
    val listSort: ProbeListSort = ProbeListSort.PROBLEMS_FIRST,
    val compactOverride: Boolean? = null,
    val refreshing: Boolean = false,
    val userRefreshing: Boolean = false,
    val storageError: Boolean = false,
    val editor: ProbeEditorState? = null,
    val monitorLatencies: List<ProbeLatency> = emptyList(),
    val monitorLatenciesLoading: Boolean = false,
    val monitorLatencyError: ProbeError? = null,
    val history: Map<ProbeHistoryKey, ProbeHistoryUiState> = emptyMap(),
    val historyRevision: Int = 0,
    val cardLatencyHistory: Map<ProbeCardLatencyKey, List<ProbeLatencyHistory>> = emptyMap(),
    val cardLatencyFailed: Set<ProbeCardLatencyKey> = emptySet(),
)

/**
 * Shared by the panel list and the server detail screen. Both observe the same saved list; the
 * detail screen also loads on-demand Monitor latency measurements and time-series history.
 */
class ProbeViewModel(
    private val repository: ProbeRepository,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ViewModel() {
    private data class HistoryFetchKey(
        val address: String,
        val provider: ProbeKind,
        val nodeId: String,
        val range: ProbeHistoryRange,
        // CFSM serves both resources and latency from the same `/api/history/all` response.
        val kind: ProbeHistoryKind?,
        val revision: Int,
        val authMode: ProbeAuthMode = ProbeAuthMode.PUBLIC,
    ) {
        companion object {
            fun from(key: ProbeHistoryKey, revision: Int) = HistoryFetchKey(
                address = key.address,
                provider = key.provider,
                nodeId = key.nodeId,
                range = key.range,
                kind = if (key.provider == ProbeKind.CFSM) null else key.kind,
                revision = revision,
                authMode = key.authMode,
            )
        }
    }

    private val state = MutableStateFlow(ProbeUiState())
    val uiState: StateFlow<ProbeUiState> = state.asStateFlow()

    private val refreshMutex = Mutex()
    private val coordMutex = Mutex()
    private val prefsWriteMutex = Mutex()
    private val refreshSemaphore = Semaphore(MAX_CONCURRENT_PANEL_REFRESHES)
    private val cardSparklineSemaphore = Semaphore(MAX_CONCURRENT_CARD_SPARKLINES)
    private val cardSparklineLoadedAt = LinkedHashMap<ProbeCardLatencyKey, TimeMark>()
    private val cardSparklineInFlight = mutableMapOf<ProbeCardLatencyKey, CompletableDeferred<Boolean>>()
    private val historyInFlight = mutableMapOf<HistoryFetchKey, Job>()
    private val historyTokens = mutableMapOf<HistoryFetchKey, Long>()
    private var historyRequestSeq = 0L
    private var storedListPreferences = ProbeListPreferences()
    private var pendingSort: ProbeListSort? = null
    private var pendingCompactOverride: Boolean? = null
    private var panelStorageError = false
    private var failedSort: ProbeListSort? = null
    private var failedCompactOverride: Boolean? = null
    private var sortWriteSeq = 0L
    private var compactWriteSeq = 0L
    private var activeSortWrites = 0
    private var activeCompactWrites = 0
    private var pendingUserRefresh = false
    private var completedNodeRefresh = false
    private var observer: Job = observePanels()

    private val hasStorageError: Boolean
        get() = panelStorageError || failedSort != null || failedCompactOverride != null

    private fun observePanels(): Job = viewModelScope.launch {
        combine(repository.panels, repository.listPreferences) { panels, prefs -> panels to prefs }
            .catch {
                if (it is ProbeException && it.error == ProbeError.STORAGE) {
                    panelStorageError = true
                    state.update { current -> current.copy(storageError = true) }
                } else {
                    throw it
                }
            }
            .collect { (panels, prefs) ->
                panelStorageError = false
                storedListPreferences = prefs
                if (activeSortWrites == 0 && pendingSort == prefs.sort) pendingSort = null
                if (activeCompactWrites == 0 && pendingCompactOverride == prefs.compactOverride) {
                    pendingCompactOverride = null
                }
                val validKeys = buildSet {
                    panels.forEach { panel ->
                        panel.snapshot.nodes.forEach { node ->
                            add(ProbeCardLatencyKey(panel.id, panel.address, panel.kind, node.id, panel.authMode))
                        }
                    }
                }
                coordMutex.withLock {
                    cardSparklineLoadedAt.keys.retainAll(validKeys)
                }
                state.update { current ->
                    current.copy(
                        panels = panels,
                        listSort = pendingSort ?: prefs.sort,
                        compactOverride = pendingCompactOverride ?: prefs.compactOverride,
                        storageError = hasStorageError,
                        cardLatencyHistory = current.cardLatencyHistory.filterKeys { it in validKeys },
                        cardLatencyFailed = current.cardLatencyFailed.filterTo(mutableSetOf()) { it in validKeys },
                    )
                }
            }
    }

    fun setListSort(sort: ProbeListSort) {
        val token = ++sortWriteSeq
        activeSortWrites++
        pendingSort = sort
        failedSort = null
        state.update { it.copy(listSort = sort, storageError = hasStorageError) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    prefsWriteMutex.withLock {
                        if (token != sortWriteSeq) return@withLock
                        try {
                            repository.setListSort(sort)
                        } catch (failure: ProbeException) {
                            if (token == sortWriteSeq) {
                                pendingSort = null
                                if (failure.error == ProbeError.STORAGE) {
                                    failedSort = sort
                                }
                                state.update {
                                    it.copy(
                                        listSort = storedListPreferences.sort,
                                        storageError = hasStorageError,
                                    )
                                }
                            }
                        }
                    }
                } finally {
                    activeSortWrites--
                    if (activeSortWrites == 0 && pendingSort == storedListPreferences.sort) {
                        pendingSort = null
                    }
                }
            }
        }
    }

    fun setCompactOverride(compact: Boolean) {
        val token = ++compactWriteSeq
        activeCompactWrites++
        pendingCompactOverride = compact
        failedCompactOverride = null
        state.update { it.copy(compactOverride = compact, storageError = hasStorageError) }
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                try {
                    prefsWriteMutex.withLock {
                        if (token != compactWriteSeq) return@withLock
                        try {
                            repository.setCompactOverride(compact)
                        } catch (failure: ProbeException) {
                            if (token == compactWriteSeq) {
                                pendingCompactOverride = null
                                if (failure.error == ProbeError.STORAGE) {
                                    failedCompactOverride = compact
                                }
                                state.update {
                                    it.copy(
                                        compactOverride = storedListPreferences.compactOverride,
                                        storageError = hasStorageError,
                                    )
                                }
                            }
                        }
                    }
                } finally {
                    activeCompactWrites--
                    if (activeCompactWrites == 0 && pendingCompactOverride == storedListPreferences.compactOverride) {
                        pendingCompactOverride = null
                    }
                }
            }
        }
    }

    fun retryStorage() {
        val sortToRetry = failedSort
        val compactToRetry = failedCompactOverride
        val shouldRefreshPanels = panelStorageError || state.value.panels == null || !observer.isActive ||
            (sortToRetry == null && compactToRetry == null)
        sortToRetry?.let(::setListSort)
        compactToRetry?.let(::setCompactOverride)
        if (shouldRefreshPanels) refreshNow()
    }

    fun refreshNow(panelId: String? = null, nodeId: String? = null) {
        viewModelScope.launch { refresh(panelId, nodeId, userInitiated = true) }
    }

    suspend fun refresh(panelId: String? = null, nodeId: String? = null, userInitiated: Boolean = false) {
        val acquiredImmediately = refreshMutex.tryLock()
        if (!acquiredImmediately) {
            if (!userInitiated) return
            val queued = coordMutex.withLock {
                if (pendingUserRefresh) {
                    false
                } else {
                    pendingUserRefresh = true
                    state.update { it.copy(refreshing = true, userRefreshing = true) }
                    true
                }
            }
            if (!queued) return
            try {
                refreshMutex.lock()
            } catch (cancelled: Throwable) {
                withContext(NonCancellable) {
                    coordMutex.withLock {
                        pendingUserRefresh = false
                        state.update { it.copy(userRefreshing = false) }
                    }
                }
                throw cancelled
            }
        }

        try {
            if (!acquiredImmediately) {
                coordMutex.withLock { pendingUserRefresh = false }
            }
            val panels = repository.panels.first().filter { panelId == null || it.id == panelId }
            val shouldBumpHistory = nodeId != null && (userInitiated || completedNodeRefresh)
            if (nodeId != null) completedNodeRefresh = true
            var effectiveHistoryRevision = state.value.historyRevision
            if (panels.isNotEmpty() || userInitiated || shouldBumpHistory) {
                state.update { current ->
                    val nextRevision = if (shouldBumpHistory) current.historyRevision + 1 else current.historyRevision
                    effectiveHistoryRevision = nextRevision
                    current.copy(
                        refreshing = panels.isNotEmpty() || userInitiated,
                        userRefreshing = userInitiated || current.userRefreshing,
                        historyRevision = nextRevision,
                    )
                }
            }
            val monitorPanel = if (nodeId != null) {
                panels.firstOrNull { it.id == panelId && it.kind == ProbeKind.MONITOR }
            } else {
                null
            }
            val cachedMonitorNode = monitorPanel?.snapshot?.nodes?.firstOrNull { it.id == nodeId }
            coroutineScope {
                val panelJobs = panels.map { panel ->
                    async {
                        refreshSemaphore.withPermit {
                            repository.refresh(panel)
                        }
                    }
                }
                val latencyJob = if (monitorPanel != null && cachedMonitorNode != null) {
                    async { refreshMonitorLatencies(monitorPanel, cachedMonitorNode, effectiveHistoryRevision) }
                } else {
                    null
                }
                panelJobs.awaitAll()
                latencyJob?.await()
            }
            if (monitorPanel != null && cachedMonitorNode == null) {
                val refreshedPanel = repository.panels.first().firstOrNull { it.id == panelId && it.kind == ProbeKind.MONITOR }
                val refreshedNode = refreshedPanel?.snapshot?.nodes?.firstOrNull { it.id == nodeId }
                if (refreshedPanel != null && refreshedNode != null) {
                    refreshMonitorLatencies(refreshedPanel, refreshedNode, effectiveHistoryRevision)
                }
            }
            if (!observer.isActive) observer = observePanels()
            panelStorageError = false
            state.update { it.copy(storageError = hasStorageError) }
        } catch (_: ProbeException) {
            panelStorageError = true
            state.update { it.copy(storageError = true) }
        } finally {
            try {
                withContext(NonCancellable) {
                    coordMutex.withLock {
                        val keepUserSpinner = pendingUserRefresh
                        state.update { it.copy(refreshing = keepUserSpinner, userRefreshing = keepUserSpinner) }
                    }
                }
            } finally {
                refreshMutex.unlock()
            }
        }
    }

    private suspend fun refreshMonitorLatencies(panel: ProbePanel, node: ProbeNode, revision: Int) {
        val key = ProbeHistoryKey(
            address = panel.address,
            provider = panel.kind,
            nodeId = node.id,
            range = ProbeHistoryRange.ONE_HOUR,
            kind = ProbeHistoryKind.LATENCY,
        )
        state.update { it.copy(monitorLatenciesLoading = true) }
        try {
            loadHistory(panel, node, key, revision)
        } finally {
            state.update { current ->
                val stillLoading = current.history[key]?.let { it.revision == revision && it.loading } == true
                if (stillLoading) current else current.copy(monitorLatenciesLoading = false)
            }
        }
    }

    /**
     * Runs each `(key, revision)` history fetch on [viewModelScope] so switching tabs or ranges
     * never leaves a cancelled `LaunchedEffect` stuck at `loading = true`, and coalesces parallel
     * requests (including CFSM resource + latency queries sharing `/api/history/all`, and Monitor
     * detail 1H summary + chart queries). Same-revision errors are reused across dual entry points
     * unless [forceRefresh] is explicitly requested (e.g. clicking Retry).
     */
    suspend fun loadHistory(
        panel: ProbePanel,
        node: ProbeNode,
        key: ProbeHistoryKey,
        revision: Int,
        forceRefresh: Boolean = false,
    ) {
        val fetchKey = HistoryFetchKey.from(key, revision)
        val targetKeys = if (panel.kind == ProbeKind.CFSM) {
            listOf(
                key.copy(kind = ProbeHistoryKind.RESOURCES),
                key.copy(kind = ProbeHistoryKind.LATENCY),
            )
        } else {
            listOf(key)
        }
        val isMonitorOneHourLatency = panel.kind == ProbeKind.MONITOR &&
            key.range == ProbeHistoryRange.ONE_HOUR &&
            key.kind == ProbeHistoryKind.LATENCY

        val job: Job = coordMutex.withLock {
            val running = historyInFlight[fetchKey]
            if (running != null && running.isActive) {
                running
            } else {
                val cached = state.value.history[key]
                if (!forceRefresh && cached != null && cached.revision == revision && !cached.loading &&
                    (cached.data != null || cached.error != null)
                ) {
                    if (isMonitorOneHourLatency && cached.data != null &&
                        state.value.monitorLatencies.isEmpty() && cached.data.latency.isNotEmpty()
                    ) {
                        state.update { current ->
                            current.copy(
                                monitorLatencies = deriveLatenciesFromHistory(cached.data.latency),
                                monitorLatencyError = null,
                                monitorLatenciesLoading = false,
                            )
                        }
                    }
                    return
                }
                val token = ++historyRequestSeq
                historyTokens[fetchKey] = token
                state.update { current ->
                    val sameNode = current.history.filterKeys {
                        it.address == key.address && it.provider == key.provider && it.nodeId == key.nodeId && it.authMode == key.authMode
                    }
                    val updates = buildMap {
                        targetKeys.forEach { targetKey ->
                            val existing = sameNode[targetKey]
                            if ((existing?.revision ?: Int.MIN_VALUE) <= revision) {
                                put(targetKey, ProbeHistoryUiState(revision, loading = true, data = existing?.data))
                            }
                        }
                    }
                    current.copy(history = sameNode + updates)
                }
                viewModelScope.launch {
                    try {
                        val loaded = repository.history(panel, node, key.range, key.kind)
                        coordMutex.withLock {
                            if (historyTokens[fetchKey] != token) return@withLock
                            state.update { current ->
                                val sameNode = current.history.filterKeys {
                                    it.address == key.address && it.provider == key.provider && it.nodeId == key.nodeId && it.authMode == key.authMode
                                }
                                val updates = buildMap {
                                    targetKeys.forEach { targetKey ->
                                        val existing = sameNode[targetKey]
                                        if ((existing?.revision ?: Int.MIN_VALUE) <= revision) {
                                            put(targetKey, ProbeHistoryUiState(revision, loading = false, data = loaded))
                                        }
                                    }
                                }
                                val applyMonitor = isMonitorOneHourLatency && revision >= current.historyRevision
                                current.copy(
                                    history = sameNode + updates,
                                    monitorLatencies = if (applyMonitor) deriveLatenciesFromHistory(loaded.latency) else current.monitorLatencies,
                                    monitorLatencyError = if (applyMonitor) null else current.monitorLatencyError,
                                    monitorLatenciesLoading = if (applyMonitor) false else current.monitorLatenciesLoading,
                                )
                            }
                        }
                    } catch (failure: ProbeException) {
                        coordMutex.withLock {
                            if (historyTokens[fetchKey] != token) return@withLock
                            state.update { current ->
                                val sameNode = current.history.filterKeys {
                                    it.address == key.address && it.provider == key.provider && it.nodeId == key.nodeId && it.authMode == key.authMode
                                }
                                val updates = buildMap {
                                    targetKeys.forEach { targetKey ->
                                        val existing = sameNode[targetKey]
                                        if ((existing?.revision ?: Int.MIN_VALUE) <= revision) {
                                            put(
                                                targetKey,
                                                ProbeHistoryUiState(
                                                    revision = revision,
                                                    loading = false,
                                                    data = existing?.data,
                                                    error = failure.error,
                                                ),
                                            )
                                        }
                                    }
                                }
                                val applyMonitor = isMonitorOneHourLatency && revision >= current.historyRevision
                                current.copy(
                                    history = sameNode + updates,
                                    monitorLatencyError = if (applyMonitor) failure.error else current.monitorLatencyError,
                                    monitorLatenciesLoading = if (applyMonitor) false else current.monitorLatenciesLoading,
                                )
                            }
                        }
                    } finally {
                        withContext(NonCancellable) {
                            coordMutex.withLock {
                                if (historyTokens[fetchKey] == token) {
                                    historyInFlight.remove(fetchKey)
                                    historyTokens.remove(fetchKey)
                                    // Clear stuck loading flag if the job itself was cancelled before completing.
                                    state.update { current ->
                                        val patched = current.history.toMutableMap()
                                        var changed = false
                                        targetKeys.forEach { targetKey ->
                                            val entry = patched[targetKey]
                                            if (entry != null && entry.revision == revision && entry.loading) {
                                                patched[targetKey] = entry.copy(loading = false)
                                                changed = true
                                            }
                                        }
                                        if (changed) current.copy(history = patched) else current
                                    }
                                }
                            }
                        }
                    }
                }.also { historyInFlight[fetchKey] = it }
            }
        }
        job.join()
    }

    /**
     * Lazily loads 1-hour latency sparklines for currently visible overview cards (Komari nodes
     * reporting inline latencies, and online Monitor nodes). Keyed by panel address & kind,
     * throttled to [MAX_CONCURRENT_CARD_SPARKLINES], LRU-bounded in memory, and TTL-gated on a
     * monotonic clock from completion time.
     */
    suspend fun loadCardLatencySparklines(panel: ProbePanel, node: ProbeNode) {
        val eligible = node.online == true && when (panel.kind) {
            ProbeKind.KOMARI, ProbeKind.LITE -> node.latencies.isNotEmpty()
            ProbeKind.MONITOR -> true
            ProbeKind.CFSM -> false // CFSM already embeds recent 2h ping samples inside `/api/servers`.
        }
        if (!eligible) return
        val cacheKey = ProbeCardLatencyKey(panel.id, panel.address, panel.kind, node.id, panel.authMode)

        while (true) {
            val existing: CompletableDeferred<Boolean>?
            val owned: CompletableDeferred<Boolean>?
            coordMutex.withLock {
                val running = cardSparklineInFlight[cacheKey]
                if (running != null) {
                    existing = running
                    owned = null
                } else {
                    val lastLoaded = cardSparklineLoadedAt[cacheKey]
                    val hasCached = state.value.cardLatencyHistory.containsKey(cacheKey)
                    val failedPreviously = cacheKey in state.value.cardLatencyFailed
                    if (hasCached && !failedPreviously && lastLoaded != null && lastLoaded.elapsedNow() < CARD_SPARKLINE_TTL) {
                        // Touch recency for true LRU eviction while keeping the original TTL timestamp intact.
                        cardSparklineLoadedAt.remove(cacheKey)
                        cardSparklineLoadedAt[cacheKey] = lastLoaded
                        return
                    }
                    existing = null
                    owned = CompletableDeferred()
                    cardSparklineInFlight[cacheKey] = owned
                }
            }
            if (existing != null) {
                if (existing.await()) return
                continue
            }
            val signal = requireNotNull(owned)
            var finished = false
            try {
                val loaded = cardSparklineSemaphore.withPermit {
                    repository.history(panel, node, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
                }
                val stillCurrent = state.value.panels?.any { currentPanel ->
                    currentPanel.id == panel.id &&
                        currentPanel.address == panel.address &&
                        currentPanel.kind == panel.kind &&
                        currentPanel.authMode == panel.authMode &&
                        currentPanel.snapshot.nodes.any { it.id == node.id }
                } != false
                if (stillCurrent) {
                    val evictedKeys = coordMutex.withLock {
                        cardSparklineLoadedAt.remove(cacheKey)
                        cardSparklineLoadedAt[cacheKey] = timeSource.markNow()
                        val evicted = mutableListOf<ProbeCardLatencyKey>()
                        while (cardSparklineLoadedAt.size > MAX_CARD_SPARKLINE_ENTRIES) {
                            val oldest = cardSparklineLoadedAt.keys.first()
                            cardSparklineLoadedAt.remove(oldest)
                            evicted += oldest
                        }
                        evicted
                    }
                    state.update { current ->
                        val next = current.cardLatencyHistory.toMutableMap()
                        val nextFailed = current.cardLatencyFailed.toMutableSet()
                        evictedKeys.forEach { evicted ->
                            next.remove(evicted)
                            nextFailed.remove(evicted)
                        }
                        next[cacheKey] = loaded.latency
                        nextFailed.remove(cacheKey)
                        current.copy(cardLatencyHistory = next, cardLatencyFailed = nextFailed)
                    }
                }
                finished = true
                return
            } catch (_: ProbeException) {
                // Mark failed so Monitor overview cards dim stale latency rows instead of showing them as fresh.
                state.update { current ->
                    if (current.cardLatencyHistory.containsKey(cacheKey)) {
                        current.copy(cardLatencyFailed = current.cardLatencyFailed + cacheKey)
                    } else {
                        current
                    }
                }
                finished = true
                return
            } finally {
                try {
                    withContext(NonCancellable) {
                        coordMutex.withLock {
                            if (cardSparklineInFlight[cacheKey] === signal) {
                                cardSparklineInFlight.remove(cacheKey)
                            }
                        }
                    }
                } finally {
                    signal.complete(finished)
                }
            }
        }
    }

    fun openEditor(panel: ProbePanel? = null) {
        state.update { it.copy(editor = ProbeEditorState(panel)) }
    }

    fun closeEditor() {
        state.update { if (it.editor?.busy == true) it else it.copy(editor = null) }
    }

    fun savePanel(
        name: String,
        address: String,
        kind: ProbeKind,
        auth: ProbeAuthInput = ProbeAuthInput.KeepExisting,
    ) {
        editPanel { panel -> repository.save(panel?.id, name, address, kind, auth) }
    }

    fun removePanel() {
        editPanel { panel -> repository.remove(requireNotNull(panel).id) }
    }

    private fun editPanel(edit: suspend (ProbePanel?) -> Unit) {
        val editor = state.value.editor ?: return
        if (editor.busy) return
        state.update { it.copy(editor = editor.copy(busy = true, error = null)) }
        viewModelScope.launch {
            try {
                edit(editor.panel)
                state.update { it.copy(editor = null) }
            } catch (failure: ProbeException) {
                state.update { it.copy(editor = editor.copy(error = failure.error)) }
            }
        }
    }

    companion object {
        private const val MAX_CONCURRENT_PANEL_REFRESHES = 4
        private const val MAX_CONCURRENT_CARD_SPARKLINES = 2
        private const val MAX_CARD_SPARKLINE_ENTRIES = 64
        private val CARD_SPARKLINE_TTL = 60.seconds

        fun factory(repository: ProbeRepository) = viewModelFactory { initializer { ProbeViewModel(repository) } }
    }
}
