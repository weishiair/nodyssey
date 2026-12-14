package io.github.nodyssey.ui.tools

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.data.probe.ProbeBillingCycle
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeHeroHealth
import io.github.nodyssey.data.probe.ProbeHeroSummary
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbePlan
import io.github.nodyssey.data.probe.ProbeRegion
import io.github.nodyssey.data.probe.ProbeSpotlight
import io.github.nodyssey.data.probe.ProbeSpotlightMetric
import io.github.nodyssey.data.probe.ProbeTrafficMode
import io.github.nodyssey.data.probe.ProbeUsageLevel
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.probe_cfsm_kind
import io.github.nodyssey.ui.resources.probe_cycle_days
import io.github.nodyssey.ui.resources.probe_cycle_half_year
import io.github.nodyssey.ui.resources.probe_cycle_month
import io.github.nodyssey.ui.resources.probe_cycle_months
import io.github.nodyssey.ui.resources.probe_cycle_quarter
import io.github.nodyssey.ui.resources.probe_cycle_year
import io.github.nodyssey.ui.resources.probe_cycle_years
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_edit
import io.github.nodyssey.ui.resources.probe_error_access
import io.github.nodyssey.ui.resources.probe_error_address
import io.github.nodyssey.ui.resources.probe_error_challenge
import io.github.nodyssey.ui.resources.probe_error_credentials
import io.github.nodyssey.ui.resources.probe_error_format
import io.github.nodyssey.ui.resources.probe_error_network
import io.github.nodyssey.ui.resources.probe_error_password_login_disabled
import io.github.nodyssey.ui.resources.probe_error_storage
import io.github.nodyssey.ui.resources.probe_error_turnstile
import io.github.nodyssey.ui.resources.probe_error_two_factor_required
import io.github.nodyssey.ui.resources.probe_kind_cfsm_hint
import io.github.nodyssey.ui.resources.probe_kind_komari_hint
import io.github.nodyssey.ui.resources.probe_kind_lite_hint
import io.github.nodyssey.ui.resources.probe_kind_monitor_hint
import io.github.nodyssey.ui.resources.probe_latency_more_targets
import io.github.nodyssey.ui.resources.probe_loss_badge
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_monitor_kind
import io.github.nodyssey.ui.resources.probe_no_data
import io.github.nodyssey.ui.resources.probe_offline
import io.github.nodyssey.ui.resources.probe_online
import io.github.nodyssey.ui.resources.probe_online_alerting
import io.github.nodyssey.ui.resources.probe_online_suffix
import io.github.nodyssey.ui.resources.probe_plan_days_left
import io.github.nodyssey.ui.resources.probe_plan_expired_days
import io.github.nodyssey.ui.resources.probe_plan_expires_today
import io.github.nodyssey.ui.resources.probe_plan_free
import io.github.nodyssey.ui.resources.probe_plan_long_term
import io.github.nodyssey.ui.resources.probe_plan_once
import io.github.nodyssey.ui.resources.probe_spotlight_alert
import io.github.nodyssey.ui.resources.probe_spotlight_busiest
import io.github.nodyssey.ui.resources.probe_spotlight_empty
import io.github.nodyssey.ui.resources.probe_spotlight_retry_hint
import io.github.nodyssey.ui.resources.probe_status_alert_count
import io.github.nodyssey.ui.resources.probe_status_all_online
import io.github.nodyssey.ui.resources.probe_status_error
import io.github.nodyssey.ui.resources.probe_status_offline_count
import io.github.nodyssey.ui.resources.probe_status_unknown_count
import io.github.nodyssey.ui.resources.probe_suspected_blocked
import io.github.nodyssey.ui.resources.probe_suspected_blocked_high
import io.github.nodyssey.ui.resources.probe_traffic_mode_down
import io.github.nodyssey.ui.resources.probe_traffic_mode_max
import io.github.nodyssey.ui.resources.probe_traffic_mode_min
import io.github.nodyssey.ui.resources.probe_traffic_mode_sum
import io.github.nodyssey.ui.resources.probe_traffic_mode_up
import io.github.nodyssey.ui.resources.probe_uptime_days_hours
import io.github.nodyssey.ui.resources.probe_uptime_hours_minutes
import io.github.nodyssey.ui.resources.probe_uptime_minutes
import io.github.nodyssey.ui.resources.probe_uptime_short_days
import io.github.nodyssey.ui.resources.probe_uptime_short_hours
import io.github.nodyssey.ui.resources.probe_uptime_short_minutes
import io.github.plaza.core.TimeFormat
import io.github.plaza.designsys.component.InlineBanner
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaExtraColors
import io.github.plaza.designsys.theme.LocalPlazaFontScale
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt

internal const val PROBE_EMPTY_METRIC = "—"

internal enum class ProbeMetricTone {
    CPU,
    MEMORY,
    DISK,
    NETWORK,
    LATENCY,
}

@Composable
internal fun probeMetricColor(
    tone: ProbeMetricTone,
    percent: Double? = null,
    dimmed: Boolean = false,
): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (LocalEinkMode.current) {
        return if (dimmed) scheme.onSurfaceVariant else scheme.onSurface
    }
    if (dimmed) return scheme.onSurfaceVariant.copy(alpha = 0.42f)
    return when (ProbeUsageLevel.fromPercent(percent)) {
        ProbeUsageLevel.CRITICAL -> scheme.error

        ProbeUsageLevel.WARNING -> extra.warning

        ProbeUsageLevel.NORMAL -> when (tone) {
            ProbeMetricTone.CPU -> scheme.primary
            ProbeMetricTone.MEMORY -> scheme.tertiary
            ProbeMetricTone.DISK -> scheme.secondary
            ProbeMetricTone.NETWORK -> scheme.primary
            ProbeMetricTone.LATENCY -> extra.success
        }
    }
}

@Composable
internal fun probeUsageValueColor(
    percent: Double?,
    dimmed: Boolean = false,
): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (dimmed) return scheme.onSurfaceVariant
    if (LocalEinkMode.current) return scheme.onSurface
    return when (ProbeUsageLevel.fromPercent(percent)) {
        ProbeUsageLevel.CRITICAL -> scheme.error
        ProbeUsageLevel.WARNING -> extra.warning
        ProbeUsageLevel.NORMAL -> scheme.onSurface
    }
}

@Composable
internal fun probeLevelColor(level: ProbeUsageLevel): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (LocalEinkMode.current) return scheme.onSurface
    return when (level) {
        ProbeUsageLevel.CRITICAL -> scheme.error
        ProbeUsageLevel.WARNING -> extra.warning
        ProbeUsageLevel.NORMAL -> scheme.onSurfaceVariant
    }
}

@Composable
internal fun probeLatencyColor(milliseconds: Int?): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (LocalEinkMode.current) return scheme.onSurface
    return when {
        milliseconds == null -> scheme.error
        milliseconds < 80 -> extra.success
        milliseconds < 180 -> scheme.onSurface
        milliseconds < 300 -> extra.warning
        else -> scheme.error
    }
}

@Composable
internal fun probeLossColor(lossPercent: Double, dimmed: Boolean = false): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (dimmed) return scheme.onSurfaceVariant
    if (LocalEinkMode.current) return scheme.onSurface
    return when {
        lossPercent >= 10.0 -> scheme.error
        lossPercent > 0.0 -> extra.warning
        else -> extra.success
    }
}

@Composable
internal fun probeSeriesColor(index: Int, dimmed: Boolean = false): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    if (LocalEinkMode.current) return if (dimmed) scheme.onSurfaceVariant else scheme.onSurface
    val base = when (index % 6) {
        0 -> scheme.primary
        1 -> extra.warning
        2 -> extra.success
        3 -> scheme.tertiary
        4 -> scheme.error
        else -> scheme.secondary
    }
    return if (dimmed) base.copy(alpha = 0.55f) else base
}

/**
 * Matches a latency summary row to its history series without allowing duplicate names to hijack
 * another target: when [ProbeLatency.targetId] is present, matching is strictly by ID; legacy data
 * without an ID falls back to case-insensitive name matching only when that name is unique.
 */
internal fun matchLatencyHistory(
    latency: ProbeLatency,
    history: List<ProbeLatencyHistory>,
): ProbeLatencyHistory? {
    if (history.isEmpty()) return null
    val id = latency.targetId
    if (id != null) {
        return history.firstOrNull { it.targetId == id }
    }
    val named = history.filter { it.name.equals(latency.target, ignoreCase = true) }
    return named.singleOrNull()
}

internal enum class ProbeEinkMarker {
    FILLED_CIRCLE,
    HOLLOW_CIRCLE,
    FILLED_DIAMOND,
    HOLLOW_DIAMOND,
    FILLED_SQUARE,
    HOLLOW_SQUARE,
    PLUS,
    CROSS,
}

internal data class ProbeEinkSeriesStyle(
    val dashDp: List<Float>?,
    val marker: ProbeEinkMarker,
    val showMarkersOnLine: Boolean,
)

/**
 * Shared monochrome line/marker palette for e-ink mode covering all 8 CFSM latency routes cleanly:
 * - Every index `0..7` has a unique [ProbeEinkMarker], rendered in the legend swatch and on any
 *   isolated single sample so even 1-point post-outage series remain distinguishable.
 * - Indices `0..3` use 4 distinct dash patterns cleanly along continuous curves; indices `4..7`
 *   also stamp sparse markers along the curve so repeated dash patterns never collide.
 */
internal fun probeEinkSeriesStyle(index: Int): ProbeEinkSeriesStyle {
    val dash = when (index % 4) {
        0 -> null
        1 -> listOf(7f, 3f)
        2 -> listOf(2.5f, 2.5f)
        else -> listOf(7f, 2.5f, 1.8f, 2.5f)
    }
    val marker = ProbeEinkMarker.entries[index % ProbeEinkMarker.entries.size]
    return ProbeEinkSeriesStyle(dash, marker, showMarkersOnLine = index >= 4)
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawProbeEinkMarker(
    marker: ProbeEinkMarker,
    center: Offset,
    color: Color,
    background: Color,
    radiusPx: Float,
) {
    val stroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
    when (marker) {
        ProbeEinkMarker.FILLED_CIRCLE -> drawCircle(color, radiusPx, center)

        ProbeEinkMarker.HOLLOW_CIRCLE -> {
            drawCircle(background, radiusPx, center)
            drawCircle(color, radiusPx, center, style = stroke)
        }

        ProbeEinkMarker.FILLED_DIAMOND -> {
            val diamond = Path().apply {
                moveTo(center.x, center.y - radiusPx)
                lineTo(center.x + radiusPx, center.y)
                lineTo(center.x, center.y + radiusPx)
                lineTo(center.x - radiusPx, center.y)
                close()
            }
            drawPath(diamond, color)
        }

        ProbeEinkMarker.HOLLOW_DIAMOND -> {
            val diamond = Path().apply {
                moveTo(center.x, center.y - radiusPx)
                lineTo(center.x + radiusPx, center.y)
                lineTo(center.x, center.y + radiusPx)
                lineTo(center.x - radiusPx, center.y)
                close()
            }
            drawPath(diamond, background)
            drawPath(diamond, color, style = stroke)
        }

        ProbeEinkMarker.FILLED_SQUARE -> {
            drawRect(
                color = color,
                topLeft = Offset(center.x - radiusPx, center.y - radiusPx),
                size = Size(radiusPx * 2f, radiusPx * 2f),
            )
        }

        ProbeEinkMarker.HOLLOW_SQUARE -> {
            val topLeft = Offset(center.x - radiusPx, center.y - radiusPx)
            val square = Size(radiusPx * 2f, radiusPx * 2f)
            drawRect(color = background, topLeft = topLeft, size = square)
            drawRect(color = color, topLeft = topLeft, size = square, style = stroke)
        }

        ProbeEinkMarker.PLUS -> {
            drawLine(color, Offset(center.x - radiusPx, center.y), Offset(center.x + radiusPx, center.y), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(center.x, center.y - radiusPx), Offset(center.x, center.y + radiusPx), stroke.width, StrokeCap.Round)
        }

        ProbeEinkMarker.CROSS -> {
            val d = radiusPx * 0.85f
            drawLine(color, Offset(center.x - d, center.y - d), Offset(center.x + d, center.y + d), stroke.width, StrokeCap.Round)
            drawLine(color, Offset(center.x - d, center.y + d), Offset(center.x + d, center.y - d), stroke.width, StrokeCap.Round)
        }
    }
}

internal fun duplicateTargetNameKeys(names: Iterable<String>): Set<String> =
    names.groupingBy { it.lowercase() }.eachCount().filterValues { it > 1 }.keys

internal fun disambiguatedTargetName(
    name: String,
    targetId: Long?,
    duplicateLowerNames: Set<String>,
): String = if (targetId != null && name.lowercase() in duplicateLowerNames) "$name #$targetId" else name

/**
 * Applies the currently accepted CFSM snapshot's custom carrier names to cached or in-flight
 * latency history by stable [ProbeLatencyHistory.targetId], so renamed carriers update immediately
 * across chart chips, legends, and detail rows without re-fetching `/api/history/all`.
 */
internal fun applySnapshotLatencyNames(
    panel: ProbePanel,
    node: ProbeNode,
    history: List<ProbeLatencyHistory>,
): List<ProbeLatencyHistory> {
    if (panel.kind != ProbeKind.CFSM || history.isEmpty()) return history
    val names = panel.snapshot.latencyTargetNames +
        node.latencies.mapNotNull { latency -> latency.targetId?.let { id -> id to latency.target } }.toMap()
    if (names.isEmpty()) return history
    return history.map { series ->
        val updated = names[series.targetId]?.trim()?.takeIf { it.isNotEmpty() }
        if (updated != null && updated != series.name) series.copy(name = updated) else series
    }
}

/**
 * Derives summary rows from latency history, carrying through only upstream-reported window
 * [ProbeLatencyHistory.lossPercent] rather than fabricating a packet-loss percentage from empty RTT buckets.
 */
internal fun deriveLatenciesFromHistory(history: List<ProbeLatencyHistory>): List<ProbeLatency> =
    history.map { series ->
        val latest = series.records.lastOrNull()
        ProbeLatency(
            target = series.name,
            milliseconds = latest?.milliseconds,
            lossPercent = series.lossPercent,
            targetId = series.targetId,
        )
    }

/**
 * Legend swatch matching [ProbeMultiLatencyChart]'s line styling: solid color dot in normal themes,
 * and distinct dash pattern + optional point marker in e-ink mode so monochrome displays stay readable.
 */
@Composable
internal fun ProbeSeriesLegendIndicator(
    index: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    if (!LocalEinkMode.current) {
        Box(modifier = modifier.size(6.dp).clip(CircleShape).background(color))
    } else {
        val style = probeEinkSeriesStyle(index)
        val background = LocalPlazaLayers.current.card
        Canvas(modifier = modifier.width(18.dp).height(8.dp)) {
            val effect = style.dashDp?.let { pattern ->
                PathEffect.dashPathEffect(FloatArray(pattern.size) { i -> pattern[i].dp.toPx() })
            }
            val y = size.height / 2f
            drawLine(
                color = color,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = effect,
            )
            drawProbeEinkMarker(
                marker = style.marker,
                center = Offset(size.width / 2f, y),
                color = color,
                background = background,
                radiusPx = 2.6.dp.toPx(),
            )
        }
    }
}

/**
 * Compact smooth sparkline for per-carrier latency readings on overview cards and detail rows.
 * Caches geometry via [drawWithCache] and reuses [probeChartLinks] so missing intervals break
 * cleanly instead of bridging across multi-minute sampling gaps.
 */
@Composable
internal fun ProbeLatencySparkline(
    records: List<ProbeLatencyRecord>,
    color: Color,
    modifier: Modifier = Modifier,
    intervalMillis: Long? = null,
    dimmed: Boolean = false,
) {
    val layers = LocalPlazaLayers.current
    val eink = LocalEinkMode.current
    val strokeColor = if (dimmed) color.copy(alpha = 0.45f) else color
    val baselineColor = layers.divider

    Box(
        modifier = modifier
            .height(18.dp)
            .drawWithCache {
                val recent = if (records.size > 40) records.takeLast(40) else records
                val valid = recent.mapNotNull { it.milliseconds?.toDouble() }
                val padY = 2.5.dp.toPx()
                val plotHeight = (size.height - padY * 2f).coerceAtLeast(1f)
                val midY = size.height / 2f
                val dashBaseline = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))

                if (valid.isEmpty()) {
                    return@drawWithCache onDrawBehind {
                        drawLine(
                            color = baselineColor,
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dashBaseline,
                        )
                    }
                }

                val minVal = valid.min()
                val maxVal = valid.max()
                val rawSpan = maxVal - minVal
                val displaySpan = maxOf(rawSpan * 1.25, 12.0)
                val center = (minVal + maxVal) / 2.0
                val low = (center - displaySpan / 2.0).coerceAtLeast(0.0)
                val high = low + displaySpan

                val firstTime = recent.first().timestamp
                val lastTime = recent.last().timestamp
                val timeSpan = lastTime - firstTime
                val count = recent.size

                fun xAt(index: Int, timestamp: Long): Float = when {
                    count <= 1 -> size.width / 2f
                    timeSpan > 0L -> ((timestamp - firstTime).toDouble() / timeSpan).toFloat().coerceIn(0f, 1f) * size.width
                    else -> (index.toFloat() / (count - 1)) * size.width
                }

                fun yAt(ms: Double): Float {
                    val fraction = ((ms - low) / (high - low)).coerceIn(0.0, 1.0).toFloat()
                    return size.height - padY - fraction * plotHeight
                }

                val points = recent.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }
                val pointIndex = points.withIndex().associate { it.value to it.index }
                val linkInterval = seriesLinkIntervalMillis(recent, intervalMillis)
                val solidLinks = probeChartLinks(points, linkInterval).filterNot { it.acrossGap }

                // Group consecutive solid links into smooth runs; isolated valid points render as dots.
                val runs = mutableListOf<MutableList<Offset>>()
                val joined = mutableSetOf<ProbeChartPoint>()
                var lastEnd: ProbeChartPoint? = null
                var currentRun: MutableList<Offset>? = null
                for (link in solidLinks) {
                    val fromIdx = pointIndex[link.from] ?: 0
                    val toIdx = pointIndex[link.to] ?: 0
                    val fromPt = Offset(xAt(fromIdx, link.from.time), yAt(requireNotNull(link.from.value)))
                    val toPt = Offset(xAt(toIdx, link.to.time), yAt(requireNotNull(link.to.value)))
                    if (currentRun != null && lastEnd == link.from) {
                        currentRun.add(toPt)
                    } else {
                        currentRun = mutableListOf(fromPt, toPt).also { runs.add(it) }
                    }
                    lastEnd = link.to
                    joined.add(link.from)
                    joined.add(link.to)
                }

                val isolatedDots = points.mapIndexedNotNull { idx, pt ->
                    val v = pt.value
                    if (v != null && pt !in joined) Offset(xAt(idx, pt.time), yAt(v)) else null
                }

                val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val areaBrush = Brush.verticalGradient(
                    listOf(
                        strokeColor.copy(alpha = if (eink) 0f else 0.16f),
                        strokeColor.copy(alpha = 0f),
                    ),
                )
                val bottomY = size.height - padY / 2f
                val compiledRuns = runs.map { run ->
                    val linePath = Path().apply {
                        moveTo(run[0].x, run[0].y)
                        if (run.size == 2) {
                            lineTo(run[1].x, run[1].y)
                        } else {
                            for (i in 1 until run.size - 1) {
                                val midX = (run[i].x + run[i + 1].x) / 2f
                                val midYPoint = (run[i].y + run[i + 1].y) / 2f
                                quadraticTo(run[i].x, run[i].y, midX, midYPoint)
                            }
                            lineTo(run.last().x, run.last().y)
                        }
                    }
                    val fillPath = if (eink) {
                        null
                    } else {
                        Path().apply {
                            addPath(linePath)
                            lineTo(run.last().x, bottomY)
                            lineTo(run.first().x, bottomY)
                            close()
                        }
                    }
                    linePath to fillPath
                }

                onDrawBehind {
                    if (compiledRuns.isEmpty()) {
                        drawLine(
                            color = baselineColor,
                            start = Offset(0f, midY),
                            end = Offset(size.width, midY),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }
                    for ((linePath, fillPath) in compiledRuns) {
                        if (fillPath != null) drawPath(fillPath, brush = areaBrush)
                        drawPath(linePath, color = strokeColor, style = stroke)
                    }
                    isolatedDots.forEach { drawCircle(strokeColor, radius = 2.dp.toPx(), center = it) }
                }
            },
    )
}

@Composable
internal fun ProbeLatencyInlineRows(
    latencies: List<ProbeLatency>,
    history: List<ProbeLatencyHistory>,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
    maxRows: Int = 4,
) {
    if (latencies.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val fontScale = LocalDensity.current.fontScale
    val plazaFontScale = LocalPlazaFontScale.current
    val shown = latencies.take(maxRows)
    val overflowCount = (latencies.size - shown.size).coerceAtLeast(0)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val showSparkline = maxWidth >= 250.dp && fontScale <= 1.2f && plazaFontScale <= 1.15f
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            shown.forEach { latency ->
                val matched = matchLatencyHistory(latency, history)
                val sparklineRecords = matched?.records ?: latency.recentSamples
                val sparklineInterval = matched?.intervalMillis
                val dotAndLineColor = if (dimmed) {
                    scheme.onSurfaceVariant
                } else {
                    probeLatencyColor(latency.milliseconds)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotAndLineColor),
                    )
                    Text(
                        text = latency.target,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (showSparkline) {
                            Modifier.widthIn(min = 38.dp, max = 66.dp)
                        } else {
                            Modifier.weight(1f)
                        },
                    )
                    Text(
                        text = latency.milliseconds?.let { "$it ms" } ?: PROBE_EMPTY_METRIC,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = TABULAR_FIGURES,
                        ),
                        color = dotAndLineColor,
                        maxLines = 1,
                        textAlign = TextAlign.End,
                        modifier = Modifier.widthIn(min = 42.dp),
                    )
                    if (showSparkline) {
                        ProbeLatencySparkline(
                            records = sparklineRecords,
                            color = dotAndLineColor,
                            modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                            intervalMillis = sparklineInterval,
                            dimmed = dimmed,
                        )
                    }
                    latency.lossPercent?.let { loss ->
                        Text(
                            text = stringResource(Res.string.probe_loss_badge, probeLossFormat(loss)),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (loss > 0.0) FontWeight.SemiBold else FontWeight.Normal,
                                fontFeatureSettings = TABULAR_FIGURES,
                            ),
                            color = probeLossColor(loss, dimmed = dimmed),
                            maxLines = 1,
                            textAlign = TextAlign.End,
                            modifier = Modifier.widthIn(min = 54.dp),
                        )
                    }
                }
            }
            if (overflowCount > 0) {
                Text(
                    text = stringResource(Res.string.probe_latency_more_targets, overflowCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ProbeStatusDot(
    online: Boolean?,
    alerting: Boolean = false,
    dimmed: Boolean = false,
    size: Dp = 8.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    val color = when {
        LocalEinkMode.current -> if (online == true && !dimmed) scheme.onSurface else scheme.outline
        dimmed && online == true -> scheme.onSurfaceVariant.copy(alpha = 0.55f)
        online == false -> scheme.error
        online == true && alerting -> extra.warning
        online == true -> extra.success
        else -> scheme.outline
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
internal fun ProbeStatusPill(
    online: Boolean?,
    modifier: Modifier = Modifier,
    alerting: Boolean = false,
    stale: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    val eink = LocalEinkMode.current
    val (container, content, outlined) = when {
        eink -> Triple(Color.Transparent, scheme.onSurface, true)
        online == false -> Triple(scheme.errorContainer, scheme.onErrorContainer, false)
        online == true && stale -> Triple(scheme.surfaceContainerHigh, scheme.onSurfaceVariant, false)
        online == true && alerting -> Triple(extra.warningContainer, extra.onWarningContainer, false)
        online == true -> Triple(extra.successContainer, extra.onSuccessContainer, false)
        else -> Triple(Color.Transparent, scheme.onSurfaceVariant, true)
    }
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .then(if (outlined) Modifier.border(1.dp, scheme.outlineVariant, CircleShape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ProbeStatusDot(online = online, alerting = alerting, dimmed = stale, size = 6.dp)
        Text(
            text = if (online == true && alerting && !stale) {
                stringResource(Res.string.probe_online_alerting)
            } else {
                probeAvailability(online)
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = content,
            maxLines = 1,
        )
    }
}

/**
 * Circular load ring for the hero summary card: draws a crisp determinate arc in the metric's
 * semantic color (shifting to amber/red past 70%/90%) with tabular digits centered inside.
 */
@Composable
internal fun ProbeMetricRing(
    label: String,
    percent: Double?,
    tone: ProbeMetricTone,
    modifier: Modifier = Modifier,
    diameter: Dp = 46.dp,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val trackColor = if (LocalEinkMode.current) scheme.outlineVariant else layers.inset
    val arcColor = probeMetricColor(tone, percent, dimmed = percent == null)
    val fraction = ((percent ?: 0.0) / 100.0).coerceIn(0.0, 1.0).toFloat()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(modifier = Modifier.size(diameter), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.size(diameter)) {
                val strokePx = 4.2.dp.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(size.width - strokePx, size.height - strokePx)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
                if (percent != null && fraction > 0f) {
                    drawArc(
                        color = arcColor,
                        startAngle = -90f,
                        sweepAngle = (360f * fraction).coerceAtLeast(6f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round),
                    )
                }
            }
            Text(
                text = buildAnnotatedString {
                    if (percent == null) {
                        append(PROBE_EMPTY_METRIC)
                    } else {
                        append(percent.roundToInt().coerceIn(0, 100).toString())
                        withStyle(SpanStyle(fontSize = 8.5.sp, fontWeight = FontWeight.Medium)) {
                            append("%")
                        }
                    }
                },
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = probeUsageValueColor(percent, dimmed = percent == null),
                maxLines = 1,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * Segmented instrument bar inspired by hardware load meters: reads cleanly at small heights and
 * degrades crisply on e-ink displays without relying on gradients.
 */
@Composable
internal fun ProbeSegmentMeter(
    percent: Double?,
    tone: ProbeMetricTone,
    modifier: Modifier = Modifier,
    segments: Int = 20,
    barHeight: Dp = 8.dp,
    dimmed: Boolean = false,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val activeColor = probeMetricColor(tone, percent, dimmed = dimmed)
    val trackColor = if (LocalEinkMode.current) scheme.outlineVariant else layers.inset
    val clamped = ((percent ?: 0.0) / 100.0).coerceIn(0.0, 1.0)
    val filledCount = when {
        percent == null || clamped <= 0.0 -> 0
        else -> (clamped * segments).roundToInt().coerceIn(1, segments)
    }

    Canvas(modifier = modifier.height(barHeight)) {
        val gap = 1.5.dp.toPx()
        val totalGap = gap * (segments - 1)
        val segmentWidth = ((size.width - totalGap) / segments).coerceAtLeast(1f)
        val radius = 1.5.dp.toPx().coerceAtMost(minOf(size.height, segmentWidth) / 2f)
        val corner = CornerRadius(radius, radius)
        for (index in 0 until segments) {
            val left = index * (segmentWidth + gap)
            drawRoundRect(
                color = if (index < filledCount) activeColor else trackColor,
                topLeft = Offset(left, 0f),
                size = Size(segmentWidth, size.height),
                cornerRadius = corner,
            )
        }
    }
}

@Composable
internal fun ProbeMeterRow(
    label: String,
    percent: Double?,
    detail: String?,
    tone: ProbeMetricTone,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
    segments: Int = 20,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        ProbeSegmentMeter(
            percent = percent,
            tone = tone,
            segments = segments,
            dimmed = dimmed,
            modifier = Modifier.weight(1f),
        )
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 66.dp),
            )
        }
        Text(
            text = probePercentOneDecimal(percent),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = probeUsageValueColor(percent, dimmed = dimmed),
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp),
        )
    }
}

@Composable
internal fun ProbeHeroCard(
    title: String,
    subtitle: String,
    summary: ProbeHeroSummary,
    hasRefreshError: Boolean,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    onOpenSpotlight: ((panelId: String, nodeId: String) -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    val eink = LocalEinkMode.current

    val health = summary.health(hasRefreshError)
    val healthPill: Triple<String, Color, Color> = when (health) {
        ProbeHeroHealth.ERROR ->
            Triple(stringResource(Res.string.probe_status_error), scheme.errorContainer, scheme.onErrorContainer)

        ProbeHeroHealth.EMPTY ->
            Triple(stringResource(Res.string.probe_no_data), layers.inset, scheme.onSurfaceVariant)

        ProbeHeroHealth.OFFLINE ->
            Triple(stringResource(Res.string.probe_status_offline_count, summary.offline), scheme.errorContainer, scheme.onErrorContainer)

        ProbeHeroHealth.ALERT ->
            Triple(stringResource(Res.string.probe_status_alert_count, summary.alerts), extra.warningContainer, extra.onWarningContainer)

        ProbeHeroHealth.UNKNOWN ->
            Triple(stringResource(Res.string.probe_status_unknown_count, summary.unknown), layers.inset, scheme.onSurfaceVariant)

        ProbeHeroHealth.ALL_ONLINE ->
            Triple(stringResource(Res.string.probe_status_all_online), extra.successContainer, extra.onSuccessContainer)
    }
    val dotColor = when {
        eink -> scheme.onSurface
        health == ProbeHeroHealth.ERROR || health == ProbeHeroHealth.OFFLINE -> scheme.error
        health == ProbeHeroHealth.EMPTY || health == ProbeHeroHealth.UNKNOWN -> scheme.outline
        health == ProbeHeroHealth.ALERT -> extra.warning
        else -> extra.success
    }

    LayerCard(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (eink) Color.Transparent else healthPill.second)
                            .then(if (eink) Modifier.border(1.dp, scheme.outline, CircleShape) else Modifier)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                        Text(
                            text = healthPill.first,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (eink) scheme.onSurface else healthPill.third,
                            maxLines = 1,
                        )
                    }
                    if (trailingAction != null) {
                        trailingAction()
                    } else if (onEdit != null) {
                        IconButton(onClick = onEdit, modifier = Modifier.size(34.dp)) {
                            PlazaIcon(
                                Icons.Default.Edit,
                                contentDescription = stringResource(Res.string.probe_edit),
                                modifier = Modifier.size(18.dp),
                                tint = scheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val onlineSuffix = stringResource(Res.string.probe_online_suffix)
                    val bigNumberStyle = if (summary.total >= 100) {
                        MaterialTheme.typography.headlineLarge
                    } else {
                        MaterialTheme.typography.displaySmall
                    }
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                bigNumberStyle.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = TABULAR_FIGURES,
                                ).toSpanStyle(),
                            ) {
                                append(summary.online.toString())
                            }
                            withStyle(
                                MaterialTheme.typography.titleMedium.copy(
                                    color = scheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = TABULAR_FIGURES,
                                ).toSpanStyle(),
                            ) {
                                append("/${summary.total}")
                            }
                            withStyle(
                                MaterialTheme.typography.labelMedium.copy(
                                    color = scheme.onSurfaceVariant,
                                ).toSpanStyle(),
                            ) {
                                append("  $onlineSuffix")
                            }
                        },
                        maxLines = 1,
                    )
                    if (summary.totalDownloadRate != null || summary.totalUploadRate != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "↓ ${probeCompactRate(summary.totalDownloadRate)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                            Text(
                                text = "↑ ${probeCompactRate(summary.totalUploadRate)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProbeMetricRing(
                        label = "CPU",
                        percent = summary.averageCpu,
                        tone = ProbeMetricTone.CPU,
                    )
                    ProbeMetricRing(
                        label = stringResource(Res.string.probe_memory),
                        percent = summary.averageMemory,
                        tone = ProbeMetricTone.MEMORY,
                    )
                    ProbeMetricRing(
                        label = stringResource(Res.string.probe_disk),
                        percent = summary.averageDisk,
                        tone = ProbeMetricTone.DISK,
                    )
                }
            }
        }

        HorizontalDivider(color = layers.divider, modifier = Modifier.padding(horizontal = Spacing.lg))

        val spotlight = summary.spotlight
        if (spotlight != null && onOpenSpotlight != null) {
            ProbeSpotlightFooter(
                spotlight = spotlight,
                onClick = { onOpenSpotlight(spotlight.entry.panel.id, spotlight.entry.node.id) },
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = stringResource(
                        if (hasRefreshError) Res.string.probe_spotlight_retry_hint else Res.string.probe_spotlight_empty,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasRefreshError) scheme.error else scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (hasRefreshError && onRetry != null) {
                    TextButton(onClick = onRetry, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                        Text(stringResource(Res.string.action_retry))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbeSpotlightFooter(
    spotlight: ProbeSpotlight,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    val layers = LocalPlazaLayers.current
    val eink = LocalEinkMode.current
    val node = spotlight.entry.node
    val title = probeNodeDisplayName(node)

    val tagText: String
    val tagBg: Color
    val tagFg: Color
    val detailText: String
    val detailColor: Color

    when (spotlight) {
        is ProbeSpotlight.Offline -> {
            tagText = stringResource(Res.string.probe_offline)
            tagBg = if (eink) Color.Transparent else scheme.errorContainer
            tagFg = if (eink) scheme.onSurface else scheme.onErrorContainer
            detailText = node.sampledAt?.let { TimeFormat.clock(it) } ?: stringResource(Res.string.probe_no_data)
            detailColor = if (eink) scheme.onSurface else scheme.error
        }

        is ProbeSpotlight.Busiest -> {
            val level = ProbeUsageLevel.fromPercent(spotlight.percent)
            tagText = stringResource(
                if (level == ProbeUsageLevel.NORMAL) Res.string.probe_spotlight_busiest else Res.string.probe_spotlight_alert,
            )
            tagBg = when {
                eink -> Color.Transparent
                level == ProbeUsageLevel.CRITICAL -> scheme.errorContainer
                level == ProbeUsageLevel.WARNING -> extra.warningContainer
                else -> layers.inset
            }
            tagFg = when {
                eink -> scheme.onSurface
                level == ProbeUsageLevel.CRITICAL -> scheme.onErrorContainer
                level == ProbeUsageLevel.WARNING -> extra.onWarningContainer
                else -> scheme.onSurfaceVariant
            }
            val metricName = when (spotlight.metric) {
                ProbeSpotlightMetric.CPU -> "CPU"
                ProbeSpotlightMetric.MEMORY -> stringResource(Res.string.probe_memory)
                ProbeSpotlightMetric.DISK -> stringResource(Res.string.probe_disk)
            }
            detailText = "$metricName ${probePercentOneDecimal(spotlight.percent)}"
            detailColor = probeUsageValueColor(spotlight.percent)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = tagText,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tagFg,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(tagBg)
                .then(if (eink) Modifier.border(1.dp, scheme.outline, RoundedCornerShape(6.dp)) else Modifier)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = detailText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = detailColor,
            maxLines = 1,
        )
        PlazaIcon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun ProbeErrorBanner(
    error: ProbeError,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    title: String? = null,
) {
    val actionSlot: (@Composable () -> Unit)? = when {
        onAction != null && !actionLabel.isNullOrBlank() -> {
            {
                TextButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }

        onRetry != null -> {
            {
                TextButton(onClick = onRetry) {
                    Text(stringResource(Res.string.action_retry))
                }
            }
        }

        else -> null
    }
    InlineBanner(
        text = probeErrorMessage(error),
        icon = PlazaIcons.ErrorCircle,
        modifier = modifier,
        title = title,
        action = actionSlot,
    )
}

@Composable
internal fun ProbeSuspectedBlockedBadge(highConfidence: Boolean) {
    val extra = LocalPlazaExtraColors.current
    val scheme = MaterialTheme.colorScheme
    TonalTag(
        text = stringResource(if (highConfidence) Res.string.probe_suspected_blocked_high else Res.string.probe_suspected_blocked),
        containerColor = if (highConfidence) scheme.errorContainer else extra.warningContainer,
        contentColor = if (highConfidence) scheme.onErrorContainer else extra.onWarningContainer,
    )
}

@Composable
internal fun ProbeErrorText(error: ProbeError) {
    Text(
        text = probeErrorMessage(error),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
internal fun probeErrorMessage(error: ProbeError): String = stringResource(
    when (error) {
        ProbeError.ADDRESS -> Res.string.probe_error_address
        ProbeError.ACCESS -> Res.string.probe_error_access
        ProbeError.CREDENTIALS -> Res.string.probe_error_credentials
        ProbeError.TWO_FACTOR_REQUIRED -> Res.string.probe_error_two_factor_required
        ProbeError.PASSWORD_LOGIN_DISABLED -> Res.string.probe_error_password_login_disabled
        ProbeError.CHALLENGE -> Res.string.probe_error_challenge
        ProbeError.TURNSTILE_REQUIRED -> Res.string.probe_error_turnstile
        ProbeError.UNSUPPORTED -> Res.string.probe_error_format
        ProbeError.NETWORK -> Res.string.probe_error_network
        ProbeError.STORAGE -> Res.string.probe_error_storage
    },
)

@Composable
internal fun probeKindName(kind: ProbeKind): String = when (kind) {
    ProbeKind.KOMARI -> "Komari"
    ProbeKind.LITE -> "Lite"
    ProbeKind.MONITOR -> stringResource(Res.string.probe_monitor_kind)
    ProbeKind.CFSM -> stringResource(Res.string.probe_cfsm_kind)
}

@Composable
internal fun probeKindHint(kind: ProbeKind): String = stringResource(
    when (kind) {
        ProbeKind.KOMARI -> Res.string.probe_kind_komari_hint
        ProbeKind.LITE -> Res.string.probe_kind_lite_hint
        ProbeKind.MONITOR -> Res.string.probe_kind_monitor_hint
        ProbeKind.CFSM -> Res.string.probe_kind_cfsm_hint
    },
)

@Composable
internal fun probeAvailability(online: Boolean?): String = stringResource(
    when (online) {
        true -> Res.string.probe_online
        false -> Res.string.probe_offline
        null -> Res.string.probe_no_data
    },
)

internal fun probeNodeDisplayName(node: ProbeNode): String {
    val flag = ProbeRegion.display(node.region)
    return if (flag.isNullOrBlank() || node.name.startsWith(flag)) node.name else "$flag ${node.name}"
}

internal fun probeHostLabel(address: String): String =
    address.removePrefix("https://").removePrefix("http://").trimEnd('/')

internal fun probePercentWhole(percent: Double?): String =
    percent?.let { "${it.roundToInt().coerceIn(0, 100)}%" } ?: PROBE_EMPTY_METRIC

internal fun probePercentOneDecimal(percent: Double?): String {
    val value = percent?.coerceIn(0.0, 100.0) ?: return PROBE_EMPTY_METRIC
    val tenths = round(value * 10.0).toInt()
    return if (tenths >= 1000 || tenths % 10 == 0) {
        "${tenths / 10}%"
    } else {
        "${tenths / 10}.${tenths % 10}%"
    }
}

internal fun probeCompactBytes(bytes: Long?): String {
    val value = bytes?.coerceAtLeast(0L) ?: return PROBE_EMPTY_METRIC
    val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
    var number = value.toDouble()
    var unitIndex = 0
    while (number >= 1024.0 && unitIndex < units.lastIndex) {
        number /= 1024.0
        unitIndex++
    }
    if (unitIndex == 0) return "$value B"
    val formatted = when {
        number >= 100.0 -> number.roundToInt().toString()
        number >= 10.0 -> formatDecimals(number, 1)
        else -> formatDecimals(number, 2)
    }
    return "$formatted ${units[unitIndex]}"
}

internal fun probeTightBytes(bytes: Long?): String {
    val value = bytes?.coerceAtLeast(0L) ?: return PROBE_EMPTY_METRIC
    val units = arrayOf("B", "K", "M", "G", "T", "P")
    var number = value.toDouble()
    var unitIndex = 0
    while (number >= 1024.0 && unitIndex < units.lastIndex) {
        number /= 1024.0
        unitIndex++
    }
    if (unitIndex == 0) return "${value}B"
    val formatted = when {
        number >= 100.0 -> number.roundToInt().toString()
        number >= 10.0 -> formatDecimals(number, 1)
        else -> formatDecimals(number, 2)
    }
    return "$formatted${units[unitIndex]}"
}

internal fun probeCompactRate(rate: Long?): String =
    rate?.let { "${probeCompactBytes(it)}/s" } ?: PROBE_EMPTY_METRIC

internal fun probeTightRate(rate: Long?): String =
    rate?.let { "${probeTightBytes(it)}/s" } ?: PROBE_EMPTY_METRIC

internal fun probeCompactCapacity(used: Long?, total: Long?): String? {
    if (total == null || total <= 0L) return null
    val left = used?.let(::probeTightBytes) ?: PROBE_EMPTY_METRIC
    return "$left/${probeTightBytes(total)}"
}

internal fun probeCapacity(used: Long?, total: Long?): String {
    val usage = used?.let(::probeCompactBytes) ?: PROBE_EMPTY_METRIC
    return if (total == null || total <= 0L) usage else "$usage / ${probeCompactBytes(total)}"
}

internal fun probeLoadFormat(value: Double?): String =
    value?.let { formatDecimals(it, 2) } ?: PROBE_EMPTY_METRIC

internal fun probeLossFormat(loss: Double): String {
    val rounded = round(loss * 100.0) / 100.0
    return if (loss > 0.0 && rounded == 0.0) {
        "<0.01%"
    } else {
        "${rounded.toString().removeSuffix(".0")}%"
    }
}

internal fun probeOsShort(os: String?): String? {
    val raw = os?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return raw
        .replace("GNU/Linux", "", ignoreCase = true)
        .replace(Regex("""\s*\([^)]*\)"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .takeIf { it.isNotEmpty() }
}

@Composable
internal fun probeUptimeFull(seconds: Long?): String {
    val value = seconds?.takeIf { it > 0L } ?: return PROBE_EMPTY_METRIC
    val days = value / 86_400L
    val hours = (value % 86_400L) / 3_600L
    val minutes = (value % 3_600L) / 60L
    return when {
        days > 0L -> stringResource(Res.string.probe_uptime_days_hours, days, hours)
        hours > 0L -> stringResource(Res.string.probe_uptime_hours_minutes, hours, minutes)
        else -> stringResource(Res.string.probe_uptime_minutes, minutes.coerceAtLeast(1L))
    }
}

@Composable
internal fun probeUptimeShort(seconds: Long?): String? {
    val value = seconds?.takeIf { it > 0L } ?: return null
    val days = value / 86_400L
    val hours = (value % 86_400L) / 3_600L
    val minutes = (value % 3_600L) / 60L
    return when {
        days > 0L -> stringResource(Res.string.probe_uptime_short_days, days)
        hours > 0L -> stringResource(Res.string.probe_uptime_short_hours, hours)
        else -> stringResource(Res.string.probe_uptime_short_minutes, minutes.coerceAtLeast(1L))
    }
}

@Composable
internal fun probePlanPriceText(plan: ProbePlan): String? {
    if (plan.isFree) return stringResource(Res.string.probe_plan_free)
    val amount = plan.priceAmount ?: return null
    val formatted = "${ProbePlan.currencySymbol(plan.currency)}${ProbePlan.formatAmount(amount)}"
    return when (val cycle = plan.cycle) {
        null -> formatted

        ProbeBillingCycle.Once -> stringResource(Res.string.probe_plan_once, formatted)

        is ProbeBillingCycle.Days -> "$formatted/${stringResource(Res.string.probe_cycle_days, cycle.count)}"

        is ProbeBillingCycle.Months -> {
            val unit = when {
                cycle.count == 1 -> stringResource(Res.string.probe_cycle_month)
                cycle.count == 3 -> stringResource(Res.string.probe_cycle_quarter)
                cycle.count == 6 -> stringResource(Res.string.probe_cycle_half_year)
                cycle.count == 12 -> stringResource(Res.string.probe_cycle_year)
                cycle.count % 12 == 0 -> stringResource(Res.string.probe_cycle_years, cycle.count / 12)
                else -> stringResource(Res.string.probe_cycle_months, cycle.count)
            }
            "$formatted/$unit"
        }
    }
}

@Composable
internal fun probePlanExpiryText(plan: ProbePlan, nowMillis: Long): Pair<String, ProbeUsageLevel>? {
    if (plan.expiresAtMillis == null) return null
    if (plan.isLongTerm(nowMillis)) {
        return stringResource(Res.string.probe_plan_long_term) to ProbeUsageLevel.NORMAL
    }
    val days = plan.daysLeft(nowMillis) ?: return null
    return when {
        days < 0 -> stringResource(Res.string.probe_plan_expired_days, abs(days)) to ProbeUsageLevel.CRITICAL
        days == 0 -> stringResource(Res.string.probe_plan_expires_today) to ProbeUsageLevel.WARNING
        days <= 7 -> stringResource(Res.string.probe_plan_days_left, days) to ProbeUsageLevel.WARNING
        else -> stringResource(Res.string.probe_plan_days_left, days) to ProbeUsageLevel.NORMAL
    }
}

@Composable
internal fun probeTrafficModeLabel(mode: ProbeTrafficMode): String = stringResource(
    when (mode) {
        ProbeTrafficMode.SUM -> Res.string.probe_traffic_mode_sum
        ProbeTrafficMode.MAX -> Res.string.probe_traffic_mode_max
        ProbeTrafficMode.MIN -> Res.string.probe_traffic_mode_min
        ProbeTrafficMode.UP -> Res.string.probe_traffic_mode_up
        ProbeTrafficMode.DOWN -> Res.string.probe_traffic_mode_down
    },
)

private fun formatDecimals(value: Double, decimals: Int): String {
    val factor = if (decimals == 1) 10.0 else 100.0
    val scaled = round(abs(value) * factor).toLong()
    val divisor = factor.toLong()
    val whole = scaled / divisor
    val fraction = (scaled % divisor).toInt()
    val sign = if (value < 0) "-" else ""
    val fracText = fraction.toString().padStart(decimals, '0').trimEnd('0')
    return if (fracText.isEmpty()) "$sign$whole" else "$sign$whole.$fracText"
}
