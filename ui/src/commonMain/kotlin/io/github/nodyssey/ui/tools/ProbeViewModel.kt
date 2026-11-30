package io.github.nodyssey.ui.tools

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeException
import io.github.nodyssey.data.probe.ProbeHistory
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class ProbeEditorState(
    val panel: ProbePanel?,
    val busy: Boolean = false,
    val error: ProbeError? = null,
)

internal data class ProbeHistoryKey(
    val address: String,
    val provider: ProbeKind,
    val nodeId: String,
    val range: ProbeHistoryRange,
    val kind: ProbeHistoryKind,
)

internal data class ProbeHistoryUiState(
    val revision: Int,
    val loading: Boolean,
    val data: ProbeHistory? = null,
    val error: ProbeError? = null,
)

internal data class ProbeUiState(
    val panels: List<ProbePanel>? = null,
    val refreshing: Boolean = false,
    val userRefreshing: Boolean = false,
    val storageError: Boolean = false,
    val editor: ProbeEditorState? = null,
    val monitorLatencies: List<ProbeLatency> = emptyList(),
    val monitorLatenciesLoading: Boolean = false,
    val monitorLatencyError: ProbeError? = null,
    val historyRevision: Int = 0,
    val history: Map<ProbeHistoryKey, ProbeHistoryUiState> = emptyMap(),
    val cardLatencyHistory: Map<String, List<ProbeLatencyHistory>> = emptyMap(),
)

internal class ProbeViewModel(private val repository: ProbeRepository) : ViewModel() {
    private val state = MutableStateFlow(ProbeUiState())
    private val refreshMutex = Mutex()
    private val coordMutex = Mutex()
    private val refreshSemaphore = Semaphore(MAX_CONCURRENT_PANEL_REFRESHES)
    private val cardSparklineSemaphore = Semaphore(MAX_CONCURRENT_CARD_SPARKLINES)
    private val cardSparklineLoadedAt = mutableMapOf<String, Long>()
    private val cardSparklineInFlight = mutableSetOf<String>()
    private var pendingUserRefresh = false
    private var completedNodeRefresh = false
    val uiState = state.asStateFlow()

    private var observer = observePanels()

    private fun observePanels() = viewModelScope.launch {
        repository.panels.catch {
            if (it !is ProbeException) throw it
            state.update { current -> current.copy(storageError = true) }
        }.collect { panels ->
            state.update { it.copy(panels = panels) }
        }
    }

    fun refreshNow(panelId: String? = null, nodeId: String? = null) {
        viewModelScope.launch { refresh(panelId, nodeId, userInitiated = true) }
    }

    suspend fun refresh(panelId: String? = null, nodeId: String? = null, userInitiated: Boolean = false) {
        val acquiredImmediately = refreshMutex.tryLock()
        if (!acquiredImmediately) {
            if (!userInitiated) return
            val queued = coordMutex.withLock {
                if (state.value.userRefreshing || pendingUserRefresh) {
                    false
                } else {
                    pendingUserRefresh = true
                    state.update { it.copy(userRefreshing = true) }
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
            if (panels.isNotEmpty() || userInitiated || shouldBumpHistory) {
                state.update { current ->
                    current.copy(
                        refreshing = panels.isNotEmpty() || userInitiated,
                        userRefreshing = userInitiated || current.userRefreshing,
                        historyRevision = if (shouldBumpHistory) current.historyRevision + 1 else current.historyRevision,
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
                    async { refreshMonitorLatencies(monitorPanel, cachedMonitorNode) }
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
                    refreshMonitorLatencies(refreshedPanel, refreshedNode)
                }
            }
            if (!observer.isActive) observer = observePanels()
            state.update { it.copy(storageError = false) }
        } catch (_: ProbeException) {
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

    private suspend fun refreshMonitorLatencies(panel: ProbePanel, node: ProbeNode) {
        state.update { it.copy(monitorLatenciesLoading = true) }
        try {
            val latencies = repository.monitorLatencies(panel, node)
            state.update { it.copy(monitorLatencies = latencies, monitorLatencyError = null) }
        } catch (failure: ProbeException) {
            state.update { it.copy(monitorLatencyError = failure.error) }
        } finally {
            state.update { it.copy(monitorLatenciesLoading = false) }
        }
    }

    suspend fun loadHistory(panel: ProbePanel, node: ProbeNode, key: ProbeHistoryKey, revision: Int) {
        val cached = state.value.history[key]
        if (cached?.data != null && cached.revision == revision && !cached.loading && cached.error == null) return

        val loading = ProbeHistoryUiState(revision, loading = true, data = cached?.data)
        state.update { current ->
            val sameNode = current.history.filterKeys {
                it.address == key.address && it.provider == key.provider && it.nodeId == key.nodeId
            }
            current.copy(history = sameNode + (key to loading))
        }
        val finished = try {
            loading.copy(loading = false, data = repository.history(panel, node, key.range, key.kind))
        } catch (failure: ProbeException) {
            loading.copy(loading = false, error = failure.error)
        }
        state.update { current -> current.copy(history = current.history + (key to finished)) }
    }

    /**
     * Lazily loads 1-hour latency sparklines for currently visible overview cards that already
     * report inline latency targets (e.g. Komari three-carrier monitoring). Throttled and cached
     * in memory so scrolling never bursts the panel.
     */
    suspend fun loadCardLatencySparklines(panel: ProbePanel, node: ProbeNode) {
        if (panel.kind == ProbeKind.CFSM || node.online != true || node.latencies.isEmpty()) return
        val cacheKey = "${panel.id}:${node.id}"
        val fetchedAt = panel.snapshot.fetchedAt
        val shouldFetch = coordMutex.withLock {
            if (cacheKey in cardSparklineInFlight) {
                false
            } else {
                val previous = cardSparklineLoadedAt[cacheKey]
                val hasCached = state.value.cardLatencyHistory.containsKey(cacheKey)
                val stillFresh = hasCached && previous != null && (fetchedAt - previous) < CARD_SPARKLINE_TTL_MILLIS
                if (stillFresh) {
                    false
                } else {
                    cardSparklineInFlight.add(cacheKey)
                    true
                }
            }
        }
        if (!shouldFetch) return
        try {
            val loaded = cardSparklineSemaphore.withPermit {
                repository.history(panel, node, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
            }
            coordMutex.withLock {
                cardSparklineLoadedAt[cacheKey] = fetchedAt
            }
            state.update { current ->
                current.copy(cardLatencyHistory = current.cardLatencyHistory + (cacheKey to loaded.latency))
            }
        } catch (_: ProbeException) {
            // Card rows already render live latency & packet loss; retry quietly on a later refresh.
        } finally {
            withContext(NonCancellable) {
                coordMutex.withLock {
                    cardSparklineInFlight.remove(cacheKey)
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

    fun savePanel(name: String, address: String, kind: ProbeKind) {
        editPanel { panel -> repository.save(panel?.id, name, address, kind) }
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
        private const val CARD_SPARKLINE_TTL_MILLIS = 60_000L

        fun factory(repository: ProbeRepository) = viewModelFactory { initializer { ProbeViewModel(repository) } }
    }
}
