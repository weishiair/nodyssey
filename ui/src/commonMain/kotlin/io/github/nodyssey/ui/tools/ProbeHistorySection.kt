package io.github.nodyssey.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeResourceRecord
import io.github.nodyssey.ui.account.formatBytes
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_download
import io.github.nodyssey.ui.resources.probe_history_empty
import io.github.nodyssey.ui.resources.probe_history_gap
import io.github.nodyssey.ui.resources.probe_history_hours
import io.github.nodyssey.ui.resources.probe_history_latency
import io.github.nodyssey.ui.resources.probe_history_one_sample
import io.github.nodyssey.ui.resources.probe_history_title
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_upload
import io.github.plaza.core.TimeFormat
import io.github.plaza.designsys.component.AdaptiveSegmentedTabRow
import io.github.plaza.designsys.component.ChoiceSegments
import io.github.plaza.designsys.component.TabLabel
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private enum class ProbeChartMetric {
    CPU,
    MEMORY,
    DISK,
    DOWNLOAD,
    UPLOAD,
    LATENCY,
}

@Composable
internal fun ProbeHistorySection(
    panel: ProbePanel,
    node: ProbeNode,
    history: Map<ProbeHistoryKey, ProbeHistoryUiState>,
    revision: Int,
    onLoad: suspend (ProbePanel, ProbeNode, ProbeHistoryKey, Int) -> Unit,
) {
    var range by rememberSaveable { mutableStateOf(ProbeHistoryRange.ONE_HOUR) }
    var metric by rememberSaveable { mutableStateOf(ProbeChartMetric.CPU) }
    var targetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val kind = if (metric == ProbeChartMetric.LATENCY) ProbeHistoryKind.LATENCY else ProbeHistoryKind.RESOURCES
    val key = ProbeHistoryKey(panel.address, panel.kind, node.id, range, kind)
    LaunchedEffect(key, revision, retry) { onLoad(panel, node, key, revision) }

    val current = history[key]
    val layers = LocalPlazaLayers.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = layers.card),
        border = BorderStroke(1.dp, layers.cardBorder ?: layers.divider),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(Res.string.probe_history_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                ProbeChartMenu(
                    label = probeChartMetricLabel(metric),
                    choices = ProbeChartMetric.entries.map { probeChartMetricLabel(it) },
                    onSelect = { metric = ProbeChartMetric.entries[it] },
                )
            }
            val periods = ProbeHistoryRange.entries.map { stringResource(Res.string.probe_history_hours, it.hours) }
            AdaptiveSegmentedTabRow(
                tabs = periods.map { TabLabel(it) },
                selectedIndex = range.ordinal,
                onSelect = { range = ProbeHistoryRange.entries[it] },
                modifier = Modifier.fillMaxWidth(),
            ) {
                ChoiceSegments(periods, range.ordinal, onSelect = { range = ProbeHistoryRange.entries[it] })
            }

            val data = current?.data
            val error = current?.error
            if (error != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f)) { ProbeErrorText(error) }
                    TextButton(onClick = { retry++ }) { Text(stringResource(Res.string.action_retry)) }
                }
            }
            if (data == null) {
                Box(Modifier.fillMaxWidth().height(PlotHeight), contentAlignment = Alignment.Center) {
                    if (error == null) CircularProgressIndicator(Modifier.size(24.dp))
                }
                return@Column
            }

            val target = data.latency.firstOrNull { it.targetId == targetId } ?: data.latency.firstOrNull()
            if (target != null) {
                if (data.latency.size == 1) {
                    Text(target.name, style = MaterialTheme.typography.labelLarge)
                } else {
                    ProbeChartMenu(
                        label = target.name,
                        choices = data.latency.map { it.name },
                        onSelect = { targetId = data.latency[it].targetId },
                    )
                }
            }
            val points = remember(data, target, metric) {
                when (metric) {
                    ProbeChartMetric.LATENCY ->
                        target?.records.orEmpty().map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }

                    else -> data.resources.map { ProbeChartPoint(it.timestamp, it.valueFor(metric)) }
                }
            }
            ProbeLineChart(
                points = points,
                start = data.endAt - range.hours * 3_600_000L,
                end = data.endAt,
                metric = metric,
                interval = target?.intervalMillis ?: data.resourceIntervalMillis,
                refreshing = current.loading,
            )
        }
    }
}

@Composable
private fun ProbeChartMenu(label: String, choices: List<String>, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        FilledTonalButton(onClick = { expanded = true }, modifier = Modifier.widthIn(max = 176.dp)) {
            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEachIndexed { index, choice ->
                DropdownMenuItem(
                    text = { Text(choice) },
                    onClick = {
                        expanded = false
                        onSelect(index)
                    },
                )
            }
        }
    }
}

@Composable
private fun ProbeLineChart(
    points: List<ProbeChartPoint>,
    start: Long,
    end: Long,
    metric: ProbeChartMetric,
    interval: Long?,
    refreshing: Boolean,
) {
    val visible = remember(points, start, end) { points.filter { it.time in start..end } }
    val successful = remember(visible) { visible.filter { it.value != null } }
    if (successful.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(PlotHeight), contentAlignment = Alignment.Center) {
            Text(stringResource(Res.string.probe_history_empty), style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val latest = visible.last()
    var selected by remember(visible) { mutableStateOf<ProbeChartPoint?>(null) }
    val sample = selected ?: latest
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(sample.value?.let { chartValue(it, metric) } ?: "—", style = MaterialTheme.typography.headlineMedium)
            Text(
                TimeFormat.absolute(sample.time),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (refreshing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
    val links = remember(visible, interval) { probeChartLinks(visible, interval) }
    val ceiling = remember(successful, metric) {
        val highest = successful.maxOf { requireNotNull(it.value) }
        when {
            metric == ProbeChartMetric.CPU -> 100.0

            highest <= 0.0 -> 1.0

            else -> {
                val magnitude = 10.0.pow(floor(log10(highest)))
                val scaled = highest / magnitude
                when {
                    scaled <= 1.0 -> magnitude
                    scaled <= 2.0 -> 2 * magnitude
                    scaled <= 5.0 -> 5 * magnitude
                    else -> 10 * magnitude
                }
            }
        }
    }
    val color = MaterialTheme.colorScheme.primary
    val grid = LocalPlazaLayers.current.divider
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val showBridges = metric == ProbeChartMetric.LATENCY
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // Material 3 has no time-series chart. Cache the plot geometry by data and size so a tap only redraws the cursor.
        Box(
            Modifier.weight(1f).height(PlotHeight)
                .pointerInput(visible, start, end) {
                    detectTapGestures { position ->
                        val timestamp = start + ((position.x / size.width).coerceIn(0f, 1f) * (end - start)).toLong()
                        selected = visible.minByOrNull { abs(it.time - timestamp) }
                    }
                }
                .drawWithCache {
                    val padding = 3.dp.toPx()
                    val bottom = size.height - padding
                    fun xAt(time: Long) = (time - start).toDouble().div(end - start).toFloat() * size.width
                    fun yAt(value: Double) = bottom - (bottom - padding) * (value / ceiling).coerceIn(0.0, 1.0).toFloat()
                    val solids = Path()
                    val gaps = Path()
                    val shade = Path()
                    val joined = mutableSetOf<ProbeChartPoint>()
                    for (link in links) {
                        val fromX = xAt(link.from.time)
                        val toX = xAt(link.to.time)
                        val fromY = yAt(requireNotNull(link.from.value))
                        val toY = yAt(requireNotNull(link.to.value))
                        if (link.acrossGap) {
                            if (showBridges) {
                                gaps.moveTo(fromX, fromY)
                                gaps.lineTo(toX, toY)
                            }
                            continue
                        }
                        solids.moveTo(fromX, fromY)
                        solids.lineTo(toX, toY)
                        shade.moveTo(fromX, fromY)
                        shade.lineTo(toX, toY)
                        shade.lineTo(toX, bottom)
                        shade.lineTo(fromX, bottom)
                        shade.close()
                        joined.add(link.from)
                        joined.add(link.to)
                    }
                    val dots = successful.filterNot { it in joined }.map { Offset(xAt(it.time), yAt(requireNotNull(it.value))) }
                    val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val dashedStroke = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                    val area = Brush.verticalGradient(listOf(color.copy(alpha = 0.20f), color.copy(alpha = 0.02f)))
                    onDrawBehind {
                        for (y in listOf(padding, size.height / 2, bottom)) {
                            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                        }
                        drawPath(shade, area)
                        drawPath(solids, color, style = stroke)
                        if (showBridges) drawPath(gaps, color.copy(alpha = 0.75f), style = dashedStroke)
                        dots.forEach { drawCircle(color, 2.dp.toPx(), it) }
                        selected?.let {
                            val x = xAt(it.time)
                            drawLine(color, Offset(x, padding), Offset(x, bottom), 1.dp.toPx(), alpha = 0.5f)
                            it.value?.let { value -> drawCircle(color, 3.5.dp.toPx(), Offset(x, yAt(value))) }
                        }
                    }
                },
        )
        Column(Modifier.height(PlotHeight), verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
            Text(chartValue(ceiling, metric), style = MaterialTheme.typography.labelSmall, color = axis)
            Text(chartValue(ceiling / 2, metric), style = MaterialTheme.typography.labelSmall, color = axis)
            Text(chartValue(0.0, metric), style = MaterialTheme.typography.labelSmall, color = axis)
        }
    }
    val from = TimeFormat.absolute(start)
    val to = TimeFormat.absolute(end)
    val sameDay = from.substringBefore(' ') == to.substringBefore(' ')
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (sameDay) TimeFormat.clock(start) else from.substringBeforeLast(':'), style = MaterialTheme.typography.labelSmall, color = axis)
        Text(if (sameDay) TimeFormat.clock(end) else to.substringBeforeLast(':'), style = MaterialTheme.typography.labelSmall, color = axis)
    }
    val note = when {
        successful.size == 1 -> Res.string.probe_history_one_sample
        showBridges && links.any { it.acrossGap } -> Res.string.probe_history_gap
        else -> null
    }
    note?.let { Text(stringResource(it), style = MaterialTheme.typography.labelSmall, color = axis) }
}

private fun ProbeResourceRecord.valueFor(metric: ProbeChartMetric): Double? = when (metric) {
    ProbeChartMetric.CPU -> cpuPercent
    ProbeChartMetric.MEMORY -> memoryBytes?.toDouble()
    ProbeChartMetric.DISK -> diskBytes?.toDouble()
    ProbeChartMetric.DOWNLOAD -> downloadBytesPerSecond?.toDouble()
    ProbeChartMetric.UPLOAD -> uploadBytesPerSecond?.toDouble()
    ProbeChartMetric.LATENCY -> null
}

private fun chartValue(value: Double, metric: ProbeChartMetric): String = when (metric) {
    ProbeChartMetric.CPU -> "${value.roundToInt()}%"
    ProbeChartMetric.MEMORY, ProbeChartMetric.DISK -> formatBytes(value.toLong())
    ProbeChartMetric.DOWNLOAD, ProbeChartMetric.UPLOAD -> "${formatBytes(value.toLong())}/s"
    ProbeChartMetric.LATENCY -> "${value.roundToInt()} ms"
}

@Composable
private fun probeChartMetricLabel(metric: ProbeChartMetric): String = when (metric) {
    ProbeChartMetric.CPU -> "CPU"
    ProbeChartMetric.MEMORY -> stringResource(Res.string.probe_memory)
    ProbeChartMetric.DISK -> stringResource(Res.string.probe_disk)
    ProbeChartMetric.DOWNLOAD -> stringResource(Res.string.probe_download)
    ProbeChartMetric.UPLOAD -> stringResource(Res.string.probe_upload)
    ProbeChartMetric.LATENCY -> stringResource(Res.string.probe_history_latency)
}

private val PlotHeight = 158.dp
