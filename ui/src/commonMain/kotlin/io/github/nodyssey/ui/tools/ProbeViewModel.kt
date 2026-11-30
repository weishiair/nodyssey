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
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeRepository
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
    val monitorLatencyError: ProbeError? = null,
    val history: Map<ProbeHistoryKey, ProbeHistoryUiState> = emptyMap(),
)

internal class ProbeViewModel(private val repository: ProbeRepository) : ViewModel() {
    private val state = MutableStateFlow(ProbeUiState())
    private val refreshMutex = Mutex()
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
        if (!refreshMutex.tryLock()) return
        try {
            val panels = repository.panels.first().filter { panelId == null || it.id == panelId }
            if (panels.isNotEmpty() || userInitiated) {
                state.update { it.copy(refreshing = true, userRefreshing = userInitiated) }
            }
            coroutineScope {
                panels.map { panel -> async { repository.refresh(panel) } }.awaitAll()
            }
            if (nodeId != null && panels.any { it.kind == ProbeKind.MONITOR }) {
                val panel = repository.panels.first().firstOrNull { it.id == panelId && it.kind == ProbeKind.MONITOR }
                val node = panel?.snapshot?.nodes?.firstOrNull { it.id == nodeId }
                if (panel != null && node != null) refreshMonitorLatencies(panel, node)
            }
            if (!observer.isActive) observer = observePanels()
            state.update { it.copy(storageError = false) }
        } catch (_: ProbeException) {
            state.update { it.copy(storageError = true) }
        } finally {
            state.update { it.copy(refreshing = false, userRefreshing = false) }
            refreshMutex.unlock()
        }
    }

    private suspend fun refreshMonitorLatencies(panel: ProbePanel, node: ProbeNode) {
        try {
            val latencies = repository.monitorLatencies(panel, node)
            state.update { it.copy(monitorLatencies = latencies, monitorLatencyError = null) }
        } catch (failure: ProbeException) {
            state.update { it.copy(monitorLatencyError = failure.error) }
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
        fun factory(repository: ProbeRepository) = viewModelFactory { initializer { ProbeViewModel(repository) } }
    }
}
