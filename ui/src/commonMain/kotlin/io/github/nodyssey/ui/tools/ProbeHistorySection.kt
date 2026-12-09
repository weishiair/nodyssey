package io.github.nodyssey.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeResourceRecord
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_download
import io.github.nodyssey.ui.resources.probe_history_avg
import io.github.nodyssey.ui.resources.probe_history_drag_hint
import io.github.nodyssey.ui.resources.probe_history_empty
import io.github.nodyssey.ui.resources.probe_history_gap
import io.github.nodyssey.ui.resources.probe_history_latency
import io.github.nodyssey.ui.resources.probe_history_latest_sample
import io.github.nodyssey.ui.resources.probe_history_next_sample
import io.github.nodyssey.ui.resources.probe_history_one_sample
import io.github.nodyssey.ui.resources.probe_history_peak
import io.github.nodyssey.ui.resources.probe_history_prev_sample
import io.github.nodyssey.ui.resources.probe_history_range_short
import io.github.nodyssey.ui.resources.probe_history_title
import io.github.nodyssey.ui.resources.probe_latency_all_targets
import io.github.nodyssey.ui.resources.probe_latency_avg_short
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_upload
import io.github.nodyssey.ui.resources.probe_verify_turnstile
import io.github.plaza.core.TimeFormat
import io.github.plaza.designsys.component.AdaptiveSegmentedTabRow
import io.github.plaza.designsys.component.ChoiceSegments
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaChipDefaults
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.TabLabel
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.fadingEndEdge
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

internal enum class ProbeChartMetric {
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
    selectedMetric: ProbeChartMetric,
    onSelectMetric: (ProbeChartMetric) -> Unit,
    selectedRange: ProbeHistoryRange,
    onSelectRange: (ProbeHistoryRange) -> Unit,
    selectedLatencyTargetId: Long?,
    selectedLatencyTargetName: String?,
    compareAllLatencies: Boolean,
    duplicateLatencyNames: Set<String>? = null,
    onSelectCompareAllLatencies: () -> Unit,
    onSelectLatencyTarget: (targetId: Long?, targetName: String) -> Unit,
    onLoad: suspend (ProbePanel, ProbeNode, ProbeHistoryKey, Int, Boolean) -> Unit,
    onOpenTurnstile: ProbeTurnstileAction? = null,
) {
    val range = selectedRange
    val kind = if (selectedMetric == ProbeChartMetric.LATENCY) ProbeHistoryKind.LATENCY else ProbeHistoryKind.RESOURCES
    val key = ProbeHistoryKey(panel.address, panel.kind, node.id, range, kind, panel.authMode)
    var retry by remember(key, revision) { mutableIntStateOf(0) }
    val retryCurrent by rememberUpdatedState<() -> Unit> { retry++ }

    LaunchedEffect(key, revision, retry) {
        onLoad(panel, node, key, revision, retry > 0)
    }

    val current = history[key]
    val layers = LocalPlazaLayers.current
    val availableMetrics = ProbeChartMetric.entries

    LayerCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.probe_history_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            if (current?.loading == true && current.data != null) {
                PlazaSpinner(size = 16.dp, strokeWidth = 2.dp)
            }
        }

        val metricScroll = rememberScrollState()
        val chipBounds = remember { mutableStateMapOf<ProbeChartMetric, Pair<Int, Int>>() }
        val selectedChipBounds = chipBounds[selectedMetric]
        LaunchedEffect(selectedMetric, metricScroll.maxValue, metricScroll.viewportSize, selectedChipBounds) {
            val max = metricScroll.maxValue
            val viewport = metricScroll.viewportSize
            val bounds = selectedChipBounds ?: return@LaunchedEffect
            if (max == Int.MAX_VALUE || max <= 0 || viewport <= 0) return@LaunchedEffect
            val (left, right) = bounds
            val currentOffset = metricScroll.value
            val target = when {
                left < currentOffset -> left
                right > currentOffset + viewport -> (right - viewport).coerceAtMost(max)
                else -> currentOffset
            }
            if (target != currentOffset) metricScroll.animateScrollTo(target.coerceIn(0, max))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fadingEndEdge(metricScroll, length = 32.dp)
                .horizontalScroll(metricScroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            availableMetrics.forEach { option ->
                val selected = selectedMetric == option
                FilterChip(
                    selected = selected,
                    onClick = { onSelectMetric(option) },
                    modifier = Modifier.onGloballyPositioned { coords ->
                        val left = coords.positionInParent().x.roundToInt()
                        val right = left + coords.size.width
                        chipBounds[option] = left to right
                    },
                    label = { Text(probeChartMetricLabel(option), maxLines = 1) },
                    shape = PlazaChipDefaults.shape,
                    colors = PlazaChipDefaults.filterChipColors(inCard = true),
                    border = PlazaChipDefaults.border(selected),
                )
            }
        }

        val periods = ProbeHistoryRange.entries.map { stringResource(Res.string.probe_history_range_short, it.hours) }
        AdaptiveSegmentedTabRow(
            tabs = periods.map { TabLabel(it) },
            selectedIndex = range.ordinal,
            onSelect = { onSelectRange(ProbeHistoryRange.entries[it]) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            ChoiceSegments(periods, range.ordinal, onSelect = { onSelectRange(ProbeHistoryRange.entries[it]) })
        }

        val data = current?.data
        val error = current?.error
        if (error != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { ProbeErrorText(error) }
                if (error == ProbeError.TURNSTILE_REQUIRED && onOpenTurnstile != null) {
                    TextButton(onClick = { onOpenTurnstile(panel.address) { retryCurrent() } }) {
                        Text(stringResource(Res.string.probe_verify_turnstile))
                    }
                } else {
                    TextButton(onClick = retryCurrent) { Text(stringResource(Res.string.action_retry)) }
                }
            }
        }

        if (data == null) {
            Box(Modifier.fillMaxWidth().height(PlotHeight), contentAlignment = Alignment.Center) {
                if (error == null) PlazaSpinner(size = 26.dp, strokeWidth = 2.5.dp)
            }
            return@LayerCard
        }

        val dimmed = node.online == false || panel.refreshError != null
        val displayLatency = remember(data.latency, panel.snapshot.latencyTargetNames, node.latencies) {
            applySnapshotLatencyNames(panel, node, data.latency)
        }
        val effectiveDuplicateNames = duplicateLatencyNames ?: remember(displayLatency) {
            duplicateTargetNameKeys(displayLatency.map { it.name })
        }
        val canCompareAll = selectedMetric == ProbeChartMetric.LATENCY && displayLatency.size > 1
        val showAllLatencies = canCompareAll && compareAllLatencies
        val target = if (selectedMetric == ProbeChartMetric.LATENCY && !showAllLatencies) {
            resolveLatencySeries(displayLatency, selectedLatencyTargetId, selectedLatencyTargetName)
        } else {
            null
        }
        if (selectedMetric == ProbeChartMetric.LATENCY && displayLatency.isNotEmpty()) {
            val targetScroll = rememberScrollState()
            val targetChipBounds = remember { mutableStateMapOf<Long?, Pair<Int, Int>>() }
            val activeTargetKey: Long? = if (showAllLatencies) null else target?.targetId
            val activeTargetBounds = targetChipBounds[activeTargetKey]
            LaunchedEffect(activeTargetKey, targetScroll.maxValue, targetScroll.viewportSize, activeTargetBounds) {
                val max = targetScroll.maxValue
                val viewport = targetScroll.viewportSize
                val bounds = activeTargetBounds ?: return@LaunchedEffect
                if (max == Int.MAX_VALUE || max <= 0 || viewport <= 0) return@LaunchedEffect
                val (left, right) = bounds
                val currentOffset = targetScroll.value
                val targetOffset = when {
                    left < currentOffset -> left
                    right > currentOffset + viewport -> (right - viewport).coerceAtMost(max)
                    else -> currentOffset
                }
                if (targetOffset != currentOffset) targetScroll.animateScrollTo(targetOffset.coerceIn(0, max))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fadingEndEdge(targetScroll, length = 32.dp)
                    .horizontalScroll(targetScroll),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canCompareAll) {
                    FilterChip(
                        selected = showAllLatencies,
                        onClick = onSelectCompareAllLatencies,
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val left = coords.positionInParent().x.roundToInt()
                            targetChipBounds[null] = left to (left + coords.size.width)
                        },
                        label = { Text(stringResource(Res.string.probe_latency_all_targets), maxLines = 1) },
                        shape = PlazaChipDefaults.shape,
                        colors = PlazaChipDefaults.filterChipColors(inCard = true),
                        border = PlazaChipDefaults.border(showAllLatencies),
                    )
                }
                displayLatency.forEachIndexed { index, series ->
                    val selected = !showAllLatencies && series.targetId == target?.targetId
                    val chipLabel = disambiguatedTargetName(series.name, series.targetId, effectiveDuplicateNames)
                    val seriesColor = probeSeriesColor(index, dimmed = dimmed)
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectLatencyTarget(series.targetId, series.name) },
                        modifier = Modifier.onGloballyPositioned { coords ->
                            val left = coords.positionInParent().x.roundToInt()
                            targetChipBounds[series.targetId] = left to (left + coords.size.width)
                        },
                        label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = if (canCompareAll) {
                            { ProbeSeriesLegendIndicator(index = index, color = seriesColor) }
                        } else {
                            null
                        },
                        shape = PlazaChipDefaults.shape,
                        colors = PlazaChipDefaults.filterChipColors(inCard = true),
                        border = PlazaChipDefaults.border(selected),
                    )
                }
            }
        }

        val windowStart = data.endAt - range.hours * 3_600_000L
        val windowEnd = data.endAt
        if (showAllLatencies) {
            ProbeMultiLatencyChart(
                seriesList = displayLatency,
                start = windowStart,
                end = windowEnd,
                dimmed = dimmed,
                insetColor = layers.inset,
                duplicateNames = effectiveDuplicateNames,
                onFocusSeries = { series -> onSelectLatencyTarget(series.targetId, series.name) },
            )
        } else {
            val clippedTarget = remember(target, windowStart, windowEnd) {
                target?.let { clipLatencySeriesForWindow(it.records, windowStart, windowEnd, it.intervalMillis) }
            }
            val points = remember(data, clippedTarget, selectedMetric) {
                when (selectedMetric) {
                    ProbeChartMetric.LATENCY ->
                        clippedTarget?.first.orEmpty().map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }

                    else -> data.resources.map { ProbeChartPoint(it.timestamp, it.valueFor(selectedMetric)) }
                }
            }

            ProbeLineChart(
                points = points,
                start = windowStart,
                end = windowEnd,
                metric = selectedMetric,
                node = node,
                interval = if (selectedMetric == ProbeChartMetric.LATENCY) {
                    clippedTarget?.second
                } else {
                    data.resourceIntervalMillis
                },
                dimmed = dimmed,
                insetColor = layers.inset,
            )
        }
    }
}

@Composable
private fun ProbeLineChart(
    points: List<ProbeChartPoint>,
    start: Long,
    end: Long,
    metric: ProbeChartMetric,
    node: ProbeNode,
    interval: Long?,
    dimmed: Boolean,
    insetColor: androidx.compose.ui.graphics.Color,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val eink = LocalEinkMode.current
    val haptic = LocalHapticFeedback.current

    val visible = remember(points, start, end) { points.filter { it.time in start..end } }
    val successful = remember(visible) { visible.filter { it.value != null } }
    val hasValidSample = successful.isNotEmpty()
    val isEmpty = if (metric == ProbeChartMetric.LATENCY) visible.isEmpty() else !hasValidSample
    if (isEmpty) {
        Box(Modifier.fillMaxWidth().height(PlotHeight), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.probe_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        return
    }

    val latest = visible.last()
    var selected by remember(visible) { mutableStateOf<ProbeChartPoint?>(null) }
    val sample = selected ?: latest

    val values = remember(successful) { successful.mapNotNull { it.value } }
    val peak = remember(values) { values.maxOrNull() ?: 0.0 }
    val average = remember(values) { if (values.isEmpty()) 0.0 else values.average() }

    val lineTone = when (metric) {
        ProbeChartMetric.CPU -> ProbeMetricTone.CPU
        ProbeChartMetric.MEMORY -> ProbeMetricTone.MEMORY
        ProbeChartMetric.DISK -> ProbeMetricTone.DISK
        ProbeChartMetric.DOWNLOAD, ProbeChartMetric.UPLOAD -> ProbeMetricTone.NETWORK
        ProbeChartMetric.LATENCY -> ProbeMetricTone.LATENCY
    }
    val samplePercent = when (metric) {
        ProbeChartMetric.CPU -> sample.value

        ProbeChartMetric.MEMORY -> sample.value?.let { used ->
            node.memoryTotal?.takeIf { it > 0L }?.let { total -> used / total * 100.0 }
        }

        ProbeChartMetric.DISK -> sample.value?.let { used ->
            node.diskTotal?.takeIf { it > 0L }?.let { total -> used / total * 100.0 }
        }

        else -> null
    }
    val lineColor = probeMetricColor(
        tone = lineTone,
        percent = if (metric == ProbeChartMetric.CPU || metric == ProbeChartMetric.MEMORY || metric == ProbeChartMetric.DISK) {
            samplePercent
        } else {
            null
        },
        dimmed = dimmed,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = sample.value?.let { chartValue(it, metric) } ?: PROBE_EMPTY_METRIC,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = if (metric == ProbeChartMetric.LATENCY) {
                    probeLatencyColor(sample.value?.roundToInt())
                } else {
                    probeUsageValueColor(samplePercent, dimmed = dimmed)
                },
                maxLines = 1,
            )
            Text(
                text = buildString {
                    append(TimeFormat.absolute(sample.time))
                    if (samplePercent != null && (metric == ProbeChartMetric.MEMORY || metric == ProbeChartMetric.DISK)) {
                        append(" · ")
                        append(probePercentOneDecimal(samplePercent))
                    }
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TonalTag(
                text = stringResource(Res.string.probe_history_peak, if (hasValidSample) chartValue(peak, metric) else PROBE_EMPTY_METRIC),
                containerColor = insetColor,
                contentColor = scheme.onSurfaceVariant,
            )
            TonalTag(
                text = stringResource(Res.string.probe_history_avg, if (hasValidSample) chartValue(average, metric) else PROBE_EMPTY_METRIC),
                containerColor = insetColor,
                contentColor = scheme.onSurfaceVariant,
            )
        }
    }

    val links = remember(visible, interval) { probeChartLinks(visible, interval) }
    val ceiling = remember(peak, metric) { chartCeiling(peak, metric) }
    val grid = layers.divider
    val axis = scheme.onSurfaceVariant
    val cardColor = layers.card
    val showBridges = metric == ProbeChartMetric.LATENCY
    val span = (end - start).coerceAtLeast(1L)

    fun nearestPoint(x: Float, width: Int): ProbeChartPoint? {
        if (width <= 0 || visible.isEmpty()) return null
        val timestamp = start + ((x / width).coerceIn(0f, 1f) * span).toLong()
        return visible.minByOrNull { abs(it.time - timestamp) }
    }

    val selectedIndex = selected?.let { visible.indexOf(it).takeIf { idx -> idx >= 0 } }
    fun stepSelection(delta: Int): Boolean {
        if (visible.size <= 1) return false
        if (selected == null && delta > 0) return false
        val currentIdx = selectedIndex ?: visible.lastIndex
        val nextIdx = (currentIdx + delta).coerceIn(0, visible.lastIndex)
        if (nextIdx == currentIdx && selected != null) return false
        selected = if (nextIdx == visible.lastIndex && delta > 0) null else visible[nextIdx]
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        return true
    }

    val chartLabel = probeChartMetricLabel(metric)
    val sampleReading = sample.value?.let { chartValue(it, metric) } ?: PROBE_EMPTY_METRIC
    val chartStateText = "$sampleReading · ${TimeFormat.absolute(sample.time)}"
    val prevSampleLabel = stringResource(Res.string.probe_history_prev_sample)
    val nextSampleLabel = stringResource(Res.string.probe_history_next_sample)
    val latestSampleLabel = stringResource(Res.string.probe_history_latest_sample)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // Material 3 has no time-series chart. Cache plot geometry by data and size so scrubbing only redraws the cursor.
        Box(
            Modifier
                .weight(1f)
                .height(PlotHeight)
                .semantics(mergeDescendants = true) {
                    contentDescription = chartLabel
                    stateDescription = chartStateText
                    customActions = buildList {
                        if (visible.size > 1 && (selectedIndex ?: visible.lastIndex) > 0) {
                            add(CustomAccessibilityAction(prevSampleLabel) { stepSelection(-1) })
                        }
                        if (visible.size > 1 && selectedIndex != null && selectedIndex < visible.lastIndex) {
                            add(CustomAccessibilityAction(nextSampleLabel) { stepSelection(1) })
                        }
                        if (selected != null) {
                            add(
                                CustomAccessibilityAction(latestSampleLabel) {
                                    selected = null
                                    true
                                },
                            )
                        }
                    }
                }
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> stepSelection(-1)

                        Key.DirectionRight -> stepSelection(1)

                        Key.Escape -> {
                            if (selected == null) {
                                false
                            } else {
                                selected = null
                                true
                            }
                        }

                        else -> false
                    }
                }
                .pointerInput(visible, start, end) {
                    detectTapGestures { position ->
                        val picked = nearestPoint(position.x, size.width)
                        selected = if (picked == selected) null else picked
                        if (picked != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                .pointerInput(visible, start, end) {
                    detectHorizontalDragGestures(
                        onDragStart = { position ->
                            val picked = nearestPoint(position.x, size.width)
                            if (picked != null) {
                                selected = picked
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            val picked = nearestPoint(change.position.x, size.width)
                            if (picked != null && picked != selected) {
                                selected = picked
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                    )
                }
                .drawWithCache {
                    val padding = 4.dp.toPx()
                    val bottom = size.height - padding
                    fun xAt(time: Long) = ((time - start).toDouble() / span).toFloat().coerceIn(0f, 1f) * size.width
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
                    val stroke = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val dashedStroke = Stroke(
                        1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
                    )
                    val gridStroke = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    val area = Brush.verticalGradient(
                        listOf(
                            lineColor.copy(alpha = if (eink) 0f else 0.22f),
                            lineColor.copy(alpha = 0.0f),
                        ),
                    )
                    onDrawBehind {
                        drawLine(grid, Offset(0f, padding), Offset(size.width, padding), 1.dp.toPx(), pathEffect = gridStroke)
                        drawLine(grid, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx(), pathEffect = gridStroke)
                        drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())
                        if (!eink) drawPath(shade, area)
                        drawPath(solids, lineColor, style = stroke)
                        if (showBridges) drawPath(gaps, lineColor.copy(alpha = 0.65f), style = dashedStroke)
                        dots.forEach { drawCircle(lineColor, 2.2.dp.toPx(), it) }
                        selected?.let { chosen ->
                            val x = xAt(chosen.time)
                            drawLine(
                                color = lineColor.copy(alpha = 0.55f),
                                start = Offset(x, padding),
                                end = Offset(x, bottom),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = gridStroke,
                            )
                            chosen.value?.let { value ->
                                val center = Offset(x, yAt(value))
                                drawCircle(cardColor, 5.5.dp.toPx(), center)
                                drawCircle(lineColor, 3.6.dp.toPx(), center)
                            }
                        }
                    }
                },
        )
        Column(
            modifier = Modifier.height(PlotHeight),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = if (hasValidSample) chartValue(ceiling, metric) else PROBE_EMPTY_METRIC,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
            Text(
                text = if (hasValidSample) chartValue(ceiling / 2.0, metric) else PROBE_EMPTY_METRIC,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
            Text(
                text = chartValue(0.0, metric),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
        }
    }

    val from = TimeFormat.absolute(start)
    val to = TimeFormat.absolute(end)
    val sameDay = from.substringBefore(' ') == to.substringBefore(' ')
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = if (sameDay) TimeFormat.clock(start) else from.substringBeforeLast(':'),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = axis,
        )
        Text(
            text = if (sameDay) TimeFormat.clock(end) else to.substringBeforeLast(':'),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = axis,
        )
    }

    val note = when {
        successful.size == 1 -> Res.string.probe_history_one_sample
        showBridges && links.any { it.acrossGap } -> Res.string.probe_history_gap
        else -> Res.string.probe_history_drag_hint
    }
    Text(
        text = stringResource(note),
        style = MaterialTheme.typography.labelSmall,
        color = axis,
    )
}

internal fun resolveLatencySeries(
    series: List<ProbeLatencyHistory>,
    selectedTargetId: Long?,
    selectedTargetName: String?,
): ProbeLatencyHistory? {
    if (series.isEmpty()) return null
    if (selectedTargetId != null) {
        return series.firstOrNull { it.targetId == selectedTargetId }
    }
    if (!selectedTargetName.isNullOrBlank()) {
        // Match legacy ID-less selections only when the name is unambiguous; duplicates return null
        // so selecting one target never silently plots a different series of the same name.
        return series.filter { it.name.equals(selectedTargetName, ignoreCase = true) }.singleOrNull()
    }
    return series.first()
}

/**
 * Computes the sampling interval for gap detection in [probeChartLinks] without forcing a 60s
 * floor. When an upstream [reportedIntervalMillis] is present, trust it unless enough consecutive
 * intervals show genuine server-side downsampling (e.g. Komari 24H maxCount=1440 widening 60s -> ~180s),
 * so sparse 2- or 3-point windows like `[0, 10, 80]`s never mistake an outage gap for cadence.
 */
internal fun clipLatencySeriesForWindow(
    records: List<ProbeLatencyRecord>,
    start: Long,
    end: Long,
    reportedIntervalMillis: Long?,
): Pair<List<ProbeLatencyRecord>, Long?> {
    val clipped = records.filter { it.timestamp in start..end }
    return clipped to seriesLinkIntervalMillis(clipped, reportedIntervalMillis)
}

internal fun seriesLinkIntervalMillis(
    records: List<ProbeLatencyRecord>,
    reportedIntervalMillis: Long?,
): Long? {
    val gaps = records
        .zipWithNext { a, b -> b.timestamp - a.timestamp }
        .filter { it > 0L }
        .sorted()
    if (reportedIntervalMillis != null) {
        val downsampledCadence = if (gaps.size >= 4) gaps[gaps.size / 4] else null
        return maxOf(reportedIntervalMillis, downsampledCadence ?: reportedIntervalMillis)
            .coerceAtMost(30 * 60_000L)
    }
    if (gaps.isEmpty()) return null
    return gaps[(gaps.size - 1) / 2].coerceAtMost(30 * 60_000L)
}

internal fun effectiveSeriesIntervalMillis(
    records: List<ProbeLatencyRecord>,
    reportedIntervalMillis: Long?,
): Long {
    val observed = seriesLinkIntervalMillis(records, reportedIntervalMillis)
    return maxOf(observed ?: 60_000L, 60_000L).coerceAtMost(30 * 60_000L)
}

private fun clockWithSeconds(millis: Long): String = TimeFormat.absolute(millis).substringAfter(' ')

internal fun nearestLatencySampleAt(
    records: List<ProbeLatencyRecord>,
    targetTime: Long,
    toleranceMillis: Long,
    forwardJitterMillis: Long = 10_000L,
): ProbeLatencyRecord? {
    if (records.isEmpty()) return null
    val windowStart = targetTime - toleranceMillis
    val windowEnd = targetTime + forwardJitterMillis
    return records
        .asSequence()
        .filter { it.timestamp in windowStart..windowEnd }
        .minWithOrNull(
            compareBy<ProbeLatencyRecord> { abs(it.timestamp - targetTime) }
                .thenByDescending { it.timestamp <= targetTime },
        )
}

@Composable
private fun ProbeMultiLatencyChart(
    seriesList: List<ProbeLatencyHistory>,
    start: Long,
    end: Long,
    dimmed: Boolean,
    insetColor: androidx.compose.ui.graphics.Color,
    duplicateNames: Set<String>,
    onFocusSeries: (ProbeLatencyHistory) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val eink = LocalEinkMode.current
    val haptic = LocalHapticFeedback.current

    val clipped = remember(seriesList, start, end) {
        seriesList.map { series ->
            val inWindow = series.records.filter { it.timestamp in start..end }
            series to inWindow
        }
    }
    val hasValidSample = remember(clipped) {
        clipped.any { (_, records) -> records.any { it.milliseconds != null } }
    }
    // Keep all-timeout timestamps on the timeline so scrubbing, keyboard navigation, and TalkBack
    // stay usable even during a full outage window with zero successful RTT answers.
    val timeline = remember(clipped) {
        clipped
            .flatMap { (_, records) -> records.map { it.timestamp } }
            .distinct()
            .sorted()
    }
    if (timeline.isEmpty()) {
        Box(Modifier.fillMaxWidth().height(PlotHeight), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.probe_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        return
    }

    var selectedTime by remember(timeline) { mutableStateOf<Long?>(null) }
    val activeTime = selectedTime ?: timeline.last()
    val seriesColors = seriesList.indices.map { probeSeriesColor(it, dimmed = dimmed) }
    val overallPeak = remember(clipped) {
        clipped.maxOfOrNull { (_, records) ->
            records.mapNotNull { it.milliseconds?.toDouble() }.maxOrNull() ?: 0.0
        } ?: 0.0
    }
    val ceiling = remember(overallPeak) { chartCeiling(overallPeak, ProbeChartMetric.LATENCY) }
    val grid = layers.divider
    val axis = scheme.onSurfaceVariant
    val cardColor = layers.card
    val span = (end - start).coerceAtLeast(1L)

    fun nearestTimestamp(x: Float, width: Int): Long? {
        if (width <= 0 || timeline.isEmpty()) return null
        val timestamp = start + ((x / width).coerceIn(0f, 1f) * span).toLong()
        return timeline.minByOrNull { abs(it - timestamp) }
    }

    val selectedIndex = selectedTime?.let { timeline.indexOf(it).takeIf { idx -> idx >= 0 } }
    fun stepSelection(delta: Int): Boolean {
        if (timeline.size <= 1) return false
        if (selectedTime == null && delta > 0) return false
        val currentIdx = selectedIndex ?: timeline.lastIndex
        val nextIdx = (currentIdx + delta).coerceIn(0, timeline.lastIndex)
        if (nextIdx == currentIdx && selectedTime != null) return false
        selectedTime = if (nextIdx == timeline.lastIndex && delta > 0) null else timeline[nextIdx]
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        return true
    }

    val readouts = remember(clipped, activeTime) {
        clipped.map { (series, records) ->
            val tolerance = effectiveSeriesIntervalMillis(records, series.intervalMillis)
            val sample = nearestLatencySampleAt(records, activeTime, tolerance)
            val validValues = records.mapNotNull { it.milliseconds?.toDouble() }
            val avg = if (validValues.isEmpty()) null else validValues.average()
            Triple(series, sample, avg)
        }
    }

    fun displayNameFor(series: ProbeLatencyHistory): String =
        disambiguatedTargetName(series.name, series.targetId, duplicateNames)

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            text = TimeFormat.absolute(activeTime),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            readouts.forEachIndexed { index, (series, sample, avg) ->
                val label = displayNameFor(series)
                val msText = sample?.milliseconds?.let { "$it ms" } ?: PROBE_EMPTY_METRIC
                val shiftedStamp = sample?.takeIf { abs(it.timestamp - activeTime) >= 30_000L }?.let { clockWithSeconds(it.timestamp) }
                val color = seriesColors[index]
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(insetColor)
                        .clickable { onFocusSeries(series) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    ProbeSeriesLegendIndicator(index = index, color = color)
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = msText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TABULAR_FIGURES,
                        ),
                        color = if (dimmed) scheme.onSurfaceVariant else scheme.onSurface,
                        maxLines = 1,
                    )
                    if (shiftedStamp != null) {
                        Text(
                            text = shiftedStamp,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    } else if (selectedTime == null && avg != null) {
                        Text(
                            text = stringResource(Res.string.probe_latency_avg_short, "${avg.roundToInt()} ms"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }

    val chartLabel = stringResource(Res.string.probe_latency_all_targets)
    val stateSummary = readouts.joinToString(", ") { (series, sample, _) ->
        val shifted = sample?.takeIf { abs(it.timestamp - activeTime) >= 30_000L }?.let { " (${clockWithSeconds(it.timestamp)})" }.orEmpty()
        "${displayNameFor(series)} ${sample?.milliseconds?.let { "$it ms" } ?: PROBE_EMPTY_METRIC}$shifted"
    } + " · ${TimeFormat.absolute(activeTime)}"
    val prevSampleLabel = stringResource(Res.string.probe_history_prev_sample)
    val nextSampleLabel = stringResource(Res.string.probe_history_next_sample)
    val latestSampleLabel = stringResource(Res.string.probe_history_latest_sample)

    val seriesLinks = remember(clipped, start, end) {
        clipped.map { (series, records) ->
            val (inWindow, linkInterval) = clipLatencySeriesForWindow(records, start, end, series.intervalMillis)
            val points = inWindow.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }
            Triple(series, points, probeChartLinks(points, linkInterval))
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            Modifier
                .weight(1f)
                .height(PlotHeight)
                .semantics(mergeDescendants = true) {
                    contentDescription = chartLabel
                    stateDescription = stateSummary
                    customActions = buildList {
                        if (timeline.size > 1 && (selectedIndex ?: timeline.lastIndex) > 0) {
                            add(CustomAccessibilityAction(prevSampleLabel) { stepSelection(-1) })
                        }
                        if (timeline.size > 1 && selectedIndex != null && selectedIndex < timeline.lastIndex) {
                            add(CustomAccessibilityAction(nextSampleLabel) { stepSelection(1) })
                        }
                        if (selectedTime != null) {
                            add(
                                CustomAccessibilityAction(latestSampleLabel) {
                                    selectedTime = null
                                    true
                                },
                            )
                        }
                    }
                }
                .focusable()
                .onKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (event.key) {
                        Key.DirectionLeft -> stepSelection(-1)

                        Key.DirectionRight -> stepSelection(1)

                        Key.Escape -> {
                            if (selectedTime == null) {
                                false
                            } else {
                                selectedTime = null
                                true
                            }
                        }

                        else -> false
                    }
                }
                .pointerInput(timeline, start, end) {
                    detectTapGestures { position ->
                        val picked = nearestTimestamp(position.x, size.width)
                        selectedTime = if (picked == selectedTime) null else picked
                        if (picked != null) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
                .pointerInput(timeline, start, end) {
                    detectHorizontalDragGestures(
                        onDragStart = { position ->
                            val picked = nearestTimestamp(position.x, size.width)
                            if (picked != null) {
                                selectedTime = picked
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            val picked = nearestTimestamp(change.position.x, size.width)
                            if (picked != null && picked != selectedTime) {
                                selectedTime = picked
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        },
                    )
                }
                .drawWithCache {
                    val padding = 4.dp.toPx()
                    val bottom = size.height - padding
                    fun xAt(time: Long) = ((time - start).toDouble() / span).toFloat().coerceIn(0f, 1f) * size.width
                    fun yAt(value: Double) = bottom - (bottom - padding) * (value / ceiling).coerceIn(0.0, 1.0).toFloat()

                    val gridStroke = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
                    val compiled = seriesLinks.mapIndexed { index, (_, points, links) ->
                        // Build continuous sub-paths per contiguous run so dash patterns flow smoothly across dense samples.
                        val path = Path()
                        val joined = mutableSetOf<ProbeChartPoint>()
                        var lastEnd: ProbeChartPoint? = null
                        for (link in links) {
                            if (link.acrossGap) {
                                lastEnd = null
                                continue
                            }
                            if (lastEnd != link.from) {
                                path.moveTo(xAt(link.from.time), yAt(requireNotNull(link.from.value)))
                            }
                            path.lineTo(xAt(link.to.time), yAt(requireNotNull(link.to.value)))
                            lastEnd = link.to
                            joined.add(link.from)
                            joined.add(link.to)
                        }
                        val validPoints = points.filter { it.value != null }
                        val dots = validPoints
                            .filter { it !in joined }
                            .map { Offset(xAt(it.time), yAt(requireNotNull(it.value))) }
                        val einkStyle = if (eink) probeEinkSeriesStyle(index) else null
                        val markerOffsets = if (einkStyle != null && einkStyle.showMarkersOnLine && validPoints.isNotEmpty()) {
                            val stride = (validPoints.size / 6).coerceAtLeast(1)
                            validPoints.mapIndexedNotNull { idx, point ->
                                if (idx % stride == 0 || idx == validPoints.lastIndex) {
                                    Offset(xAt(point.time), yAt(requireNotNull(point.value)))
                                } else {
                                    null
                                }
                            }
                        } else {
                            emptyList()
                        }
                        val stroke = Stroke(
                            width = 2.2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = einkStyle?.dashDp?.let { pattern ->
                                PathEffect.dashPathEffect(FloatArray(pattern.size) { i -> pattern[i].dp.toPx() })
                            },
                        )
                        Triple(Triple(path, dots, stroke), einkStyle, markerOffsets)
                    }

                    onDrawBehind {
                        drawLine(grid, Offset(0f, padding), Offset(size.width, padding), 1.dp.toPx(), pathEffect = gridStroke)
                        drawLine(grid, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx(), pathEffect = gridStroke)
                        drawLine(grid, Offset(0f, bottom), Offset(size.width, bottom), 1.dp.toPx())

                        compiled.forEachIndexed { index, (geometry, einkStyle, markerOffsets) ->
                            val (path, dots, stroke) = geometry
                            val color = seriesColors[index]
                            drawPath(path, color, style = stroke)
                            if (einkStyle != null) {
                                val radius = 2.8.dp.toPx()
                                // Stamp the series' unique e-ink marker on isolated points too so 1-point
                                // post-outage series stay distinguishable and match the legend swatch.
                                dots.forEach { center ->
                                    drawProbeEinkMarker(einkStyle.marker, center, color, cardColor, radius)
                                }
                                markerOffsets.forEach { center ->
                                    drawProbeEinkMarker(einkStyle.marker, center, color, cardColor, radius)
                                }
                            } else {
                                dots.forEach { drawCircle(color, 2.2.dp.toPx(), it) }
                            }
                        }

                        selectedTime?.let { chosenTime ->
                            val x = xAt(chosenTime)
                            drawLine(
                                color = axis.copy(alpha = 0.55f),
                                start = Offset(x, padding),
                                end = Offset(x, bottom),
                                strokeWidth = 1.2.dp.toPx(),
                                pathEffect = gridStroke,
                            )
                            readouts.forEachIndexed { index, (_, sample, _) ->
                                val ms = sample?.milliseconds ?: return@forEachIndexed
                                val center = Offset(xAt(sample.timestamp), yAt(ms.toDouble()))
                                if (eink) {
                                    // Preserve each series' distinct e-ink marker shape on the selected cursor highlight.
                                    drawCircle(cardColor, 5.2.dp.toPx(), center)
                                    drawProbeEinkMarker(
                                        marker = probeEinkSeriesStyle(index).marker,
                                        center = center,
                                        color = seriesColors[index],
                                        background = cardColor,
                                        radiusPx = 3.6.dp.toPx(),
                                    )
                                } else {
                                    drawCircle(cardColor, 5.dp.toPx(), center)
                                    drawCircle(seriesColors[index], 3.2.dp.toPx(), center)
                                }
                            }
                        }
                    }
                },
        )
        Column(
            modifier = Modifier.height(PlotHeight),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = if (hasValidSample) chartValue(ceiling, ProbeChartMetric.LATENCY) else PROBE_EMPTY_METRIC,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
            Text(
                text = if (hasValidSample) chartValue(ceiling / 2.0, ProbeChartMetric.LATENCY) else PROBE_EMPTY_METRIC,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
            Text(
                text = chartValue(0.0, ProbeChartMetric.LATENCY),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = axis,
            )
        }
    }

    val from = TimeFormat.absolute(start)
    val to = TimeFormat.absolute(end)
    val sameDay = from.substringBefore(' ') == to.substringBefore(' ')
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = if (sameDay) TimeFormat.clock(start) else from.substringBeforeLast(':'),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = axis,
        )
        Text(
            text = if (sameDay) TimeFormat.clock(end) else to.substringBeforeLast(':'),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = axis,
        )
    }

    Text(
        text = stringResource(if (timeline.size == 1) Res.string.probe_history_one_sample else Res.string.probe_history_drag_hint),
        style = MaterialTheme.typography.labelSmall,
        color = axis,
    )
}

internal fun chartCeiling(peak: Double, metric: ProbeChartMetric): Double {
    if (metric == ProbeChartMetric.CPU) {
        return when {
            peak <= 5.0 -> 5.0
            peak <= 10.0 -> 10.0
            peak <= 25.0 -> 25.0
            peak <= 50.0 -> 50.0
            else -> 100.0
        }
    }
    if (peak <= 0.0) return 1.0
    val magnitude = 10.0.pow(floor(log10(peak)))
    val scaled = peak / magnitude
    return when {
        scaled <= 1.0 -> magnitude
        scaled <= 2.0 -> 2.0 * magnitude
        scaled <= 5.0 -> 5.0 * magnitude
        else -> 10.0 * magnitude
    }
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
    ProbeChartMetric.CPU -> probePercentOneDecimal(value)
    ProbeChartMetric.MEMORY, ProbeChartMetric.DISK -> probeCompactBytes(value.toLong())
    ProbeChartMetric.DOWNLOAD, ProbeChartMetric.UPLOAD -> "${probeCompactBytes(value.toLong())}/s"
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

private val PlotHeight = 164.dp
