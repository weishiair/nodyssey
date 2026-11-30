package io.github.nodyssey.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.ui.account.formatBytes
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_refresh
import io.github.nodyssey.ui.resources.probe_add
import io.github.nodyssey.ui.resources.probe_address
import io.github.nodyssey.ui.resources.probe_cached_at
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_download
import io.github.nodyssey.ui.resources.probe_edit
import io.github.nodyssey.ui.resources.probe_empty
import io.github.nodyssey.ui.resources.probe_error_access
import io.github.nodyssey.ui.resources.probe_error_address
import io.github.nodyssey.ui.resources.probe_error_format
import io.github.nodyssey.ui.resources.probe_error_network
import io.github.nodyssey.ui.resources.probe_error_storage
import io.github.nodyssey.ui.resources.probe_fastest_latency
import io.github.nodyssey.ui.resources.probe_last_sample
import io.github.nodyssey.ui.resources.probe_latency_empty
import io.github.nodyssey.ui.resources.probe_latency_title
import io.github.nodyssey.ui.resources.probe_live_readings
import io.github.nodyssey.ui.resources.probe_loss_hour
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_monitor_kind
import io.github.nodyssey.ui.resources.probe_name
import io.github.nodyssey.ui.resources.probe_no_data
import io.github.nodyssey.ui.resources.probe_no_nodes
import io.github.nodyssey.ui.resources.probe_node_missing
import io.github.nodyssey.ui.resources.probe_offline
import io.github.nodyssey.ui.resources.probe_online
import io.github.nodyssey.ui.resources.probe_online_count
import io.github.nodyssey.ui.resources.probe_remove
import io.github.nodyssey.ui.resources.probe_remove_prompt
import io.github.nodyssey.ui.resources.probe_test_and_save
import io.github.nodyssey.ui.resources.probe_title
import io.github.nodyssey.ui.resources.probe_updated_at
import io.github.nodyssey.ui.resources.probe_upload
import io.github.plaza.core.TimeFormat
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.BadgeChip
import io.github.plaza.designsys.component.BadgeTone
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.TopBarAction
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.round
import kotlin.math.roundToInt

@Composable
internal fun ProbeRoute(
    viewModel: ProbeViewModel,
    onBack: () -> Unit,
    onOpenNode: (panelId: String, nodeId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val panels = state.panels
    ProbeForegroundRefresh(viewModel)

    ProbePage(
        title = stringResource(Res.string.probe_title),
        onBack = onBack,
        refreshing = state.refreshing || (panels == null && !state.storageError),
        actions = listOf(
            probeRefreshAction(enabled = !state.refreshing && (panels.isNullOrEmpty().not() || state.storageError)) { viewModel.refreshNow() },
            TopBarAction(
                glass = GlassAction(stringResource(Res.string.probe_add), { viewModel.openEditor() }, symbol = "plus", enabled = panels != null),
                icon = Icons.Default.Add,
            ),
        ),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 260.dp),
            modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = ProbeContentWidth),
            contentPadding = PaddingValues(horizontal = LayerPageGutter, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (state.storageError) item(span = { GridItemSpan(maxLineSpan) }) { ProbeErrorText(ProbeError.STORAGE) }
            if (panels?.isEmpty() == true) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(stringResource(Res.string.probe_empty))
                        Button(onClick = { viewModel.openEditor() }) { Text(stringResource(Res.string.probe_add)) }
                    }
                }
            }
            panels.orEmpty().forEach { panel ->
                item(key = panel.id, span = { GridItemSpan(maxLineSpan) }) {
                    ProbePanelHeader(panel, onEdit = { viewModel.openEditor(panel) })
                }
                items(panel.snapshot.nodes, key = { node -> "${panel.id}:${node.id}" }) { node ->
                    ProbeNodeCard(node) { onOpenNode(panel.id, node.id) }
                }
            }
        }
    }
    state.editor?.let { editor ->
        ProbeEditor(
            editor,
            onDismiss = viewModel::closeEditor,
            onSave = viewModel::savePanel,
            onRemove = viewModel::removePanel,
        )
    }
}

@Composable
internal fun ProbeNodeRoute(viewModel: ProbeViewModel, panelId: String, nodeId: String, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val panel = state.panels?.firstOrNull { it.id == panelId }
    val node = panel?.snapshot?.nodes?.firstOrNull { it.id == nodeId }
    var historyRevision by rememberSaveable { mutableIntStateOf(0) }
    ProbeForegroundRefresh(viewModel, panelId, nodeId)

    ProbePage(
        title = node?.name ?: stringResource(Res.string.probe_title),
        onBack = onBack,
        refreshing = state.refreshing || (state.panels == null && !state.storageError),
        actions = listOf(
            probeRefreshAction(enabled = !state.refreshing && (panel != null || state.storageError)) {
                viewModel.refreshNow(panelId, nodeId)
                historyRevision++
            },
        ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = ProbeContentWidth)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LayerPageGutter, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (state.storageError) ProbeErrorText(ProbeError.STORAGE)
            if (state.panels != null && node == null) Text(stringResource(Res.string.probe_node_missing))
            if (panel != null && node != null) {
                val latencies = if (panel.kind == ProbeKind.KOMARI) node.latencies else state.monitorLatencies
                val overview: @Composable () -> Unit = { ProbeNodeReadings(panel, node) }
                val trend: @Composable () -> Unit = {
                    ProbeHistorySection(panel, node, state.history, historyRevision, viewModel::loadHistory)
                }
                val latency: @Composable () -> Unit = {
                    ProbeLatencySection(latencies, state.monitorLatencyError, state.refreshing)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 760.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            Column(Modifier.weight(0.37f), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                overview()
                                latency()
                            }
                            Box(Modifier.weight(0.63f)) { trend() }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            overview()
                            trend()
                            latency()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbeNodeCard(node: ProbeNode, onOpen: () -> Unit) {
    val layers = LocalPlazaLayers.current
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = layers.card),
        border = BorderStroke(1.dp, layers.cardBorder ?: layers.divider),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Column(Modifier.weight(1f)) {
                    Text(node.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val description = listOfNotNull(node.region, node.group).filter { it.isNotBlank() }.joinToString(" · ")
                    if (description.isNotEmpty()) {
                        Text(
                            description,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ProbeStatusBadge(node.online)
            }
            HorizontalDivider(color = layers.divider)
            val latency = node.latencies.mapNotNull { it.milliseconds }.minOrNull()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ProbeReading("CPU", probePercent(node.cpuPercent), Modifier.weight(1f))
                ProbeReading(
                    stringResource(Res.string.probe_memory),
                    probePercent(probeUsagePercent(node.memoryUsed, node.memoryTotal)),
                    Modifier.weight(1f),
                )
                if (latency != null) {
                    ProbeReading(stringResource(Res.string.probe_fastest_latency), "$latency ms", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ProbeNodeReadings(panel: ProbePanel, node: ProbeNode) {
    val layers = LocalPlazaLayers.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = layers.card),
        border = BorderStroke(1.dp, layers.cardBorder ?: layers.divider),
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.probe_live_readings),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                ProbeStatusBadge(node.online)
            }
            ProbeSnapshotLabel(panel)
            HorizontalDivider(color = layers.divider)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ProbeReading("CPU", probePercent(node.cpuPercent), Modifier.weight(1f))
                ProbeReading(
                    stringResource(Res.string.probe_memory),
                    probeCapacity(node.memoryUsed, node.memoryTotal),
                    Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ProbeReading(stringResource(Res.string.probe_disk), probeCapacity(node.diskUsed, node.diskTotal), Modifier.weight(1f))
                ProbeReading(
                    stringResource(Res.string.probe_last_sample),
                    node.sampledAt?.let { TimeFormat.absolute(it) } ?: EMPTY_METRIC,
                    Modifier.weight(1f),
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ProbeReading(stringResource(Res.string.probe_download), probeRate(node.downloadRate), Modifier.weight(1f))
                ProbeReading(stringResource(Res.string.probe_upload), probeRate(node.uploadRate), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProbeReading(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun ProbeStatusBadge(online: Boolean?) {
    BadgeChip(
        text = probeAvailability(online),
        tone = when (online) {
            true -> BadgeTone.Accent
            false -> BadgeTone.Warning
            null -> BadgeTone.Muted
        },
    )
}

@Composable
private fun ProbeLatencySection(latencies: List<ProbeLatency>, error: ProbeError?, refreshing: Boolean) {
    val layers = LocalPlazaLayers.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = layers.card),
        border = BorderStroke(1.dp, layers.cardBorder ?: layers.divider),
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(stringResource(Res.string.probe_latency_title), style = MaterialTheme.typography.titleMedium)
            if (error != null) ProbeErrorText(error)
            if (latencies.isEmpty() && error == null && !refreshing) {
                Text(stringResource(Res.string.probe_latency_empty), style = MaterialTheme.typography.bodySmall)
            }
            latencies.forEach { measurement ->
                HorizontalDivider(color = layers.divider)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Column(Modifier.weight(1f)) {
                        Text(measurement.target, style = MaterialTheme.typography.bodyMedium)
                        measurement.lossPercent?.let { loss ->
                            val rounded = round(loss * 100) / 100
                            val percent = if (loss > 0 && rounded == 0.0) "<0.01" else rounded.toString().removeSuffix(".0")
                            Text(
                                stringResource(Res.string.probe_loss_hour, "$percent%"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(measurement.milliseconds?.let { "$it ms" } ?: EMPTY_METRIC, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun ProbePanelHeader(panel: ProbePanel, onEdit: () -> Unit) {
    val nodes = panel.snapshot.nodes
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer),
    ) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(panel.name, style = MaterialTheme.typography.titleLarge)
                    Text(probeKindName(panel.kind), style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.probe_edit))
                }
            }
            Text(
                if (nodes.isEmpty()) {
                    stringResource(Res.string.probe_no_nodes)
                } else {
                    stringResource(Res.string.probe_online_count, nodes.count { it.online == true }, nodes.size)
                },
                style = MaterialTheme.typography.headlineSmall,
            )
            ProbeSnapshotLabel(panel)
        }
    }
}

@Composable
private fun ProbeSnapshotLabel(panel: ProbePanel) {
    val error = panel.refreshError
    Text(
        stringResource(
            if (error == null) Res.string.probe_updated_at else Res.string.probe_cached_at,
            TimeFormat.absolute(panel.snapshot.fetchedAt),
        ),
        style = MaterialTheme.typography.bodySmall,
    )
    if (error != null) ProbeErrorText(error)
}

@Composable
private fun ProbeEditor(
    editor: ProbeEditorState,
    onDismiss: () -> Unit,
    onSave: (name: String, address: String, kind: ProbeKind) -> Unit,
    onRemove: () -> Unit,
) {
    val panel = editor.panel
    var name by rememberSaveable(panel?.id) { mutableStateOf(panel?.name.orEmpty()) }
    var address by rememberSaveable(panel?.id) { mutableStateOf(panel?.address.orEmpty()) }
    var kind by rememberSaveable(panel?.id) { mutableStateOf(panel?.kind ?: ProbeKind.KOMARI) }
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    if (confirmRemove && panel != null) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(stringResource(Res.string.probe_remove)) },
            text = { Text(stringResource(Res.string.probe_remove_prompt, panel.name)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }) { Text(stringResource(Res.string.probe_remove)) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(Res.string.action_cancel)) } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (panel == null) Res.string.probe_add else Res.string.probe_edit)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    ProbeKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = { kind = option },
                            label = { Text(probeKindName(option)) },
                            enabled = !editor.busy,
                        )
                    }
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(Res.string.probe_address)) },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    enabled = !editor.busy,
                    singleLine = true,
                    isError = editor.error == ProbeError.ADDRESS,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.probe_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !editor.busy,
                    singleLine = true,
                )
                if (editor.busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                editor.error?.let { ProbeErrorText(it) }
                if (panel != null) {
                    TextButton(onClick = { confirmRemove = true }, enabled = !editor.busy) {
                        Text(stringResource(Res.string.probe_remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = address.isNotBlank() && !editor.busy, onClick = { onSave(name, address, kind) }) {
                Text(stringResource(Res.string.probe_test_and_save))
            }
        },
        dismissButton = {
            TextButton(enabled = !editor.busy, onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    )
}

@Composable
private fun ProbePage(
    title: String,
    onBack: () -> Unit,
    refreshing: Boolean,
    actions: List<TopBarAction>,
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = { AdaptiveTopBar(title = title, onBack = onBack, actions = actions, maxContentWidth = ProbeContentWidth) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            content()
            if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun ProbeForegroundRefresh(viewModel: ProbeViewModel, panelId: String? = null, nodeId: String? = null) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle, panelId, nodeId) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                viewModel.refresh(panelId, nodeId)
                delay(45_000)
            }
        }
    }
}

@Composable
private fun probeRefreshAction(enabled: Boolean, onRefresh: () -> Unit) = TopBarAction(
    glass = GlassAction(stringResource(Res.string.action_refresh), onRefresh, symbol = "arrow.clockwise", enabled = enabled),
    icon = Icons.Default.Refresh,
)

@Composable
internal fun ProbeErrorText(error: ProbeError) {
    Text(
        stringResource(
            when (error) {
                ProbeError.ADDRESS -> Res.string.probe_error_address
                ProbeError.ACCESS -> Res.string.probe_error_access
                ProbeError.UNSUPPORTED -> Res.string.probe_error_format
                ProbeError.NETWORK -> Res.string.probe_error_network
                ProbeError.STORAGE -> Res.string.probe_error_storage
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun probeKindName(kind: ProbeKind): String = when (kind) {
    ProbeKind.KOMARI -> "Komari"
    ProbeKind.MONITOR -> stringResource(Res.string.probe_monitor_kind)
}

@Composable
private fun probeAvailability(online: Boolean?): String = stringResource(
    when (online) {
        true -> Res.string.probe_online
        false -> Res.string.probe_offline
        null -> Res.string.probe_no_data
    },
)

private fun probePercent(percent: Double?): String = percent?.let { "${it.roundToInt()}%" } ?: EMPTY_METRIC

private fun probeUsagePercent(used: Long?, total: Long?): Double? {
    if (used == null || total == null || total <= 0) return null
    return used.toDouble() / total * 100
}

private fun probeRate(rate: Long?): String = rate?.let { "${formatBytes(it)}/s" } ?: EMPTY_METRIC

private fun probeCapacity(used: Long?, total: Long?): String {
    val usage = used?.let(::formatBytes) ?: EMPTY_METRIC
    return if (total == null) usage else "$usage / ${formatBytes(total)}"
}

private val ProbeContentWidth = 1040.dp

private const val EMPTY_METRIC = "—"
