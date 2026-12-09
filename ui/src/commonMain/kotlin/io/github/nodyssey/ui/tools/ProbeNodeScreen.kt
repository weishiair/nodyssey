package io.github.nodyssey.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeUsageLevel
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_back
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.probe_connections
import io.github.nodyssey.ui.resources.probe_cores
import io.github.nodyssey.ui.resources.probe_detail_offline_banner
import io.github.nodyssey.ui.resources.probe_detail_stale_banner
import io.github.nodyssey.ui.resources.probe_detail_suspected_blocked_banner
import io.github.nodyssey.ui.resources.probe_detail_suspected_blocked_high_banner
import io.github.nodyssey.ui.resources.probe_detail_unknown_banner
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_error_storage
import io.github.nodyssey.ui.resources.probe_last_sample
import io.github.nodyssey.ui.resources.probe_latency_empty
import io.github.nodyssey.ui.resources.probe_latency_tap_hint
import io.github.nodyssey.ui.resources.probe_latency_title
import io.github.nodyssey.ui.resources.probe_load
import io.github.nodyssey.ui.resources.probe_load_detail
import io.github.nodyssey.ui.resources.probe_loss_badge
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_net_total
import io.github.nodyssey.ui.resources.probe_network
import io.github.nodyssey.ui.resources.probe_node_missing
import io.github.nodyssey.ui.resources.probe_plan_bandwidth
import io.github.nodyssey.ui.resources.probe_plan_cpu_model
import io.github.nodyssey.ui.resources.probe_plan_expiry
import io.github.nodyssey.ui.resources.probe_plan_os
import io.github.nodyssey.ui.resources.probe_plan_price
import io.github.nodyssey.ui.resources.probe_plan_remark
import io.github.nodyssey.ui.resources.probe_plan_return_routes
import io.github.nodyssey.ui.resources.probe_plan_section
import io.github.nodyssey.ui.resources.probe_plan_tags
import io.github.nodyssey.ui.resources.probe_plan_traffic_exceeded
import io.github.nodyssey.ui.resources.probe_plan_traffic_month
import io.github.nodyssey.ui.resources.probe_plan_traffic_remaining
import io.github.nodyssey.ui.resources.probe_plan_traffic_reset
import io.github.nodyssey.ui.resources.probe_plan_traffic_used
import io.github.nodyssey.ui.resources.probe_plan_virt_arch
import io.github.nodyssey.ui.resources.probe_processes
import io.github.nodyssey.ui.resources.probe_swap
import io.github.nodyssey.ui.resources.probe_system_facts
import io.github.nodyssey.ui.resources.probe_title
import io.github.nodyssey.ui.resources.probe_updated_at
import io.github.nodyssey.ui.resources.probe_uptime
import io.github.nodyssey.ui.resources.probe_verify_turnstile
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.net.UserAgent
import io.github.plaza.designsys.component.AdaptivePullToRefreshBox
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.BadgeChip
import io.github.plaza.designsys.component.BadgeTone
import io.github.plaza.designsys.component.InlineBanner
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerCardShape
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.component.StatusAction
import io.github.plaza.designsys.component.StatusView
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.theme.LocalPlazaExtraColors
import io.github.plaza.designsys.theme.LocalPlazaFontScale
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.StatusShapes
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun ProbeNodeRoute(
    viewModel: ProbeViewModel,
    panelId: String,
    nodeId: String,
    turnstileUserAgent: UserAgent?,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProbeForegroundRefresh(viewModel, panelId, nodeId)

    ProbeTurnstileHost(viewModel, turnstileUserAgent) { openTurnstile ->
        ProbeNodeScreen(
            state = state,
            panelId = panelId,
            nodeId = nodeId,
            historyRevision = state.historyRevision,
            onBack = onBack,
            onRefresh = { viewModel.refreshNow(panelId, nodeId) },
            onLoadHistory = viewModel::loadHistory,
            onOpenTurnstile = openTurnstile,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProbeNodeScreen(
    state: ProbeUiState,
    panelId: String,
    nodeId: String,
    historyRevision: Int,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadHistory: suspend (ProbePanel, ProbeNode, ProbeHistoryKey, Int, Boolean) -> Unit,
    initialChartMetric: ProbeChartMetric = ProbeChartMetric.CPU,
    onOpenTurnstile: ProbeTurnstileAction? = null,
) {
    val panel = state.panels?.firstOrNull { it.id == panelId }
    val node = panel?.snapshot?.nodes?.firstOrNull { it.id == nodeId }
    val appBarState = rememberOneHandAppBarState()
    var chartMetricName by rememberSaveable { mutableStateOf(initialChartMetric.name) }
    var chartRangeName by rememberSaveable { mutableStateOf(ProbeHistoryRange.ONE_HOUR.name) }
    var selectedLatencyTargetId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedLatencyTargetName by rememberSaveable { mutableStateOf<String?>(null) }
    var latencyCompareAll by rememberSaveable { mutableStateOf(true) }
    val chartMetric = ProbeChartMetric.entries.firstOrNull { it.name == chartMetricName } ?: ProbeChartMetric.CPU
    val chartRange = ProbeHistoryRange.entries.firstOrNull { it.name == chartRangeName } ?: ProbeHistoryRange.ONE_HOUR

    Scaffold(
        modifier = Modifier.nestedScroll(appBarState.nestedScrollConnection),
        topBar = {
            AdaptiveTopBar(
                title = node?.let(::probeNodeDisplayName) ?: stringResource(Res.string.probe_title),
                subtitle = panel?.let { "${it.name} · ${probeKindName(it.kind)}" },
                state = appBarState,
                onBack = onBack,
                actions = listOf(
                    probeRefreshAction(
                        enabled = !state.refreshing && (panel != null || state.storageError),
                        onRefresh = onRefresh,
                    ),
                ),
            )
        },
    ) { padding ->
        when {
            state.panels == null && !state.storageError -> {
                LoadingState(Modifier.padding(padding))
            }

            state.panels == null && state.storageError -> {
                StatusView(
                    icon = PlazaIcons.ErrorCircle,
                    shape = StatusShapes.NetworkError,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    iconColor = MaterialTheme.colorScheme.onErrorContainer,
                    title = stringResource(Res.string.probe_error_storage),
                    primaryAction = StatusAction(stringResource(Res.string.action_retry), onRefresh),
                    secondaryAction = StatusAction(stringResource(Res.string.action_back), onBack),
                    modifier = Modifier.padding(padding),
                )
            }

            state.panels != null && (panel == null || node == null) -> {
                StatusView(
                    icon = PlazaIcons.Dns,
                    shape = StatusShapes.Deleted,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    title = stringResource(Res.string.probe_node_missing),
                    primaryAction = StatusAction(stringResource(Res.string.action_back), onBack),
                    modifier = Modifier.padding(padding),
                )
            }

            panel != null && node != null -> {
                val dimmed = node.online != true || panel.refreshError != null
                val nowMillis = panel.snapshot.fetchedAt
                val preloadLatencyKey = ProbeHistoryKey(
                    address = panel.address,
                    provider = panel.kind,
                    nodeId = node.id,
                    range = ProbeHistoryRange.ONE_HOUR,
                    kind = ProbeHistoryKind.LATENCY,
                    authMode = panel.authMode,
                )
                val activeLatencyKey = ProbeHistoryKey(
                    address = panel.address,
                    provider = panel.kind,
                    nodeId = node.id,
                    range = chartRange,
                    kind = ProbeHistoryKind.LATENCY,
                    authMode = panel.authMode,
                )
                val rawLoadedLatencyHistory = state.history[preloadLatencyKey]?.data?.latency
                    ?: state.history.entries.firstOrNull { (k, v) ->
                        k.address == panel.address &&
                            k.provider == panel.kind &&
                            k.nodeId == node.id &&
                            k.authMode == panel.authMode &&
                            k.kind == ProbeHistoryKind.LATENCY &&
                            v.data != null
                    }?.value?.data?.latency
                    ?: state.cardLatencyHistory[
                        ProbeCardLatencyKey(panel.id, panel.address, panel.kind, node.id, panel.authMode),
                    ].orEmpty()
                val loadedLatencyHistory = remember(rawLoadedLatencyHistory, panel.snapshot.latencyTargetNames, node.latencies) {
                    applySnapshotLatencyNames(panel, node, rawLoadedLatencyHistory)
                }
                val activeLatencyHistory = remember(
                    state.history[activeLatencyKey]?.data?.latency,
                    panel.snapshot.latencyTargetNames,
                    node.latencies,
                ) {
                    applySnapshotLatencyNames(panel, node, state.history[activeLatencyKey]?.data?.latency.orEmpty())
                }
                val latencies = when (panel.kind) {
                    ProbeKind.MONITOR -> state.monitorLatencies
                    ProbeKind.CFSM -> node.latencies.ifEmpty { deriveLatenciesFromHistory(loadedLatencyHistory) }
                    ProbeKind.KOMARI, ProbeKind.LITE -> node.latencies
                }
                // Merge current readings and visible history by targetId so detail rows, chart filter chips,
                // and multi-line legends always share the exact same case-insensitive disambiguation set.
                val duplicateLatencyNames = remember(latencies, loadedLatencyHistory, activeLatencyHistory) {
                    val byId = linkedMapOf<Long, String>()
                    val idLess = mutableListOf<String>()
                    loadedLatencyHistory.forEach { byId[it.targetId] = it.name }
                    activeLatencyHistory.forEach { byId[it.targetId] = it.name }
                    latencies.forEach { latency ->
                        val id = latency.targetId
                        if (id != null) byId[id] = latency.target else idLess += latency.target
                    }
                    duplicateTargetNameKeys(byId.values + idLess)
                }
                val supportsLatencyHistory = true
                // Preload 1-hour latency history once per detail visit so inline sparklines render on entry.
                // CFSM coalesces with its 1H resource `/api/history/all` fetch, and Monitor coalesces with
                // `refreshMonitorLatencies`, so neither provider issues a duplicate network request.
                val shouldPreloadLatency = when (panel.kind) {
                    ProbeKind.KOMARI, ProbeKind.LITE -> node.latencies.isNotEmpty()
                    ProbeKind.MONITOR -> true
                    ProbeKind.CFSM -> true
                }
                if (shouldPreloadLatency) {
                    LaunchedEffect(preloadLatencyKey, historyRevision) {
                        onLoadHistory(panel, node, preloadLatencyKey, historyRevision, false)
                    }
                }

                val identityAndNotice: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (state.storageError) {
                            ProbeErrorBanner(ProbeError.STORAGE, onRetry = onRefresh)
                        }
                        ProbeDetailStatusBanner(panel, node, onRefresh, onOpenTurnstile)
                        if (node.suspectedBlocked) {
                            ProbeSuspectedBlockedBanner(highConfidence = node.suspectedBlockedHighConfidence)
                        }
                        ProbeDetailHeaderCard(panel, node)
                    }
                }
                val metricsGrid: @Composable () -> Unit = {
                    ProbeDetailMetricsGrid(node = node, dimmed = dimmed)
                }
                val factsCard: @Composable () -> Unit = {
                    ProbeRuntimeFactsCard(node = node, dimmed = dimmed)
                }
                val planCard: @Composable () -> Unit = {
                    ProbePlanSpecCard(node = node, nowMillis = nowMillis)
                }
                val scrollState = rememberScrollState()
                val coroutineScope = rememberCoroutineScope()
                var historyCardOffsetY by remember { mutableIntStateOf(0) }
                val historyCard: @Composable () -> Unit = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                historyCardOffsetY = coords.positionInParent().y.roundToInt()
                            },
                    ) {
                        ProbeHistorySection(
                            panel = panel,
                            node = node,
                            history = state.history,
                            revision = historyRevision,
                            selectedMetric = chartMetric,
                            onSelectMetric = { chartMetricName = it.name },
                            selectedRange = chartRange,
                            onSelectRange = { chartRangeName = it.name },
                            selectedLatencyTargetId = selectedLatencyTargetId,
                            selectedLatencyTargetName = selectedLatencyTargetName,
                            compareAllLatencies = latencyCompareAll,
                            duplicateLatencyNames = duplicateLatencyNames,
                            onSelectCompareAllLatencies = { latencyCompareAll = true },
                            onSelectLatencyTarget = { targetId, targetName ->
                                selectedLatencyTargetId = targetId
                                selectedLatencyTargetName = targetName
                                latencyCompareAll = false
                            },
                            onLoad = onLoadHistory,
                            onOpenTurnstile = onOpenTurnstile,
                        )
                    }
                }
                val focusedTargetId = if (chartMetric == ProbeChartMetric.LATENCY && !latencyCompareAll) selectedLatencyTargetId else null
                val focusedTargetName = if (chartMetric == ProbeChartMetric.LATENCY && !latencyCompareAll) selectedLatencyTargetName else null
                val latencyCard: @Composable () -> Unit = {
                    if (panel.kind != ProbeKind.CFSM || latencies.isNotEmpty() || loadedLatencyHistory.isNotEmpty()) {
                        ProbeLatencyCard(
                            latencies = latencies,
                            latencyHistory = loadedLatencyHistory,
                            duplicateLatencyNames = duplicateLatencyNames,
                            focusedTargetId = focusedTargetId,
                            focusedTargetName = focusedTargetName,
                            error = state.monitorLatencyError,
                            refreshing = if (panel.kind == ProbeKind.MONITOR) state.monitorLatenciesLoading else state.refreshing,
                            interactive = supportsLatencyHistory,
                            dimmed = dimmed,
                            onSelectTarget = { measurement ->
                                selectedLatencyTargetId = measurement.targetId
                                selectedLatencyTargetName = measurement.target
                                latencyCompareAll = false
                                chartMetricName = ProbeChartMetric.LATENCY.name
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(historyCardOffsetY.coerceAtLeast(0))
                                }
                            },
                        )
                    }
                }

                AdaptivePullToRefreshBox(
                    isRefreshing = state.userRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.padding(padding).fillMaxSize(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = ProbeContentWidth)
                            .verticalScroll(scrollState)
                            .padding(
                                start = LayerPageGutter,
                                end = LayerPageGutter,
                                top = Spacing.xs,
                                bottom = Spacing.xxl,
                            ),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (maxWidth >= 760.dp) {
                                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                    Column(
                                        modifier = Modifier.weight(0.42f),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        identityAndNotice()
                                        metricsGrid()
                                        factsCard()
                                        planCard()
                                    }
                                    Column(
                                        modifier = Modifier.weight(0.58f),
                                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                    ) {
                                        historyCard()
                                        latencyCard()
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                    identityAndNotice()
                                    historyCard()
                                    metricsGrid()
                                    factsCard()
                                    planCard()
                                    latencyCard()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbeDetailStatusBanner(
    panel: ProbePanel,
    node: ProbeNode,
    onRetry: () -> Unit,
    onOpenTurnstile: ProbeTurnstileAction?,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    when {
        panel.refreshError == ProbeError.TURNSTILE_REQUIRED && onOpenTurnstile != null -> {
            ProbeErrorBanner(
                error = ProbeError.TURNSTILE_REQUIRED,
                actionLabel = stringResource(Res.string.probe_verify_turnstile),
                onAction = { onOpenTurnstile(panel.address, onRetry) },
            )
        }

        panel.refreshError != null -> {
            InlineBanner(
                text = stringResource(Res.string.probe_detail_stale_banner, TimeFormat.absolute(panel.snapshot.fetchedAt)),
                icon = Icons.Default.Warning,
                containerColor = extra.warningContainer,
                contentColor = extra.onWarningContainer,
                action = {
                    TextButton(onClick = onRetry) { Text(stringResource(Res.string.action_retry)) }
                },
            )
        }

        node.online == false -> {
            val stamp = node.sampledAt?.let { TimeFormat.absolute(it) } ?: TimeFormat.absolute(panel.snapshot.fetchedAt)
            InlineBanner(
                text = stringResource(Res.string.probe_detail_offline_banner, stamp),
                icon = PlazaIcons.ErrorCircle,
                containerColor = scheme.errorContainer,
                contentColor = scheme.onErrorContainer,
            )
        }

        node.online == null -> {
            InlineBanner(
                text = stringResource(Res.string.probe_detail_unknown_banner),
                icon = Icons.Default.Info,
                containerColor = scheme.secondaryContainer,
                contentColor = scheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ProbeSuspectedBlockedBanner(highConfidence: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    InlineBanner(
        text = stringResource(
            if (highConfidence) {
                Res.string.probe_detail_suspected_blocked_high_banner
            } else {
                Res.string.probe_detail_suspected_blocked_banner
            },
        ),
        icon = Icons.Default.Warning,
        containerColor = if (highConfidence) scheme.errorContainer else extra.warningContainer,
        contentColor = if (highConfidence) scheme.onErrorContainer else extra.onWarningContainer,
    )
}

@Composable
private fun ProbeDetailHeaderCard(panel: ProbePanel, node: ProbeNode) {
    val scheme = MaterialTheme.colorScheme
    val stale = panel.refreshError != null
    val alerting = node.online == true && !stale && (node.peakUsagePercent ?: 0.0) >= ProbeUsageLevel.WARNING_THRESHOLD
    val specs = listOfNotNull(
        probeOsShort(node.os),
        node.cpuCores?.let { stringResource(Res.string.probe_cores, it) },
        node.virtualization?.uppercase(),
        node.bandwidth?.takeIf { it.isNotBlank() },
        node.group?.takeIf { it.isNotBlank() },
    )
    LayerCard(
        modifier = Modifier.fillMaxWidth(),
        shape = LayerCardShape,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = specs.ifEmpty { listOf(panel.name, probeKindName(panel.kind)) }.joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.probe_updated_at, TimeFormat.absolute(panel.snapshot.fetchedAt)),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            ProbeStatusPill(online = node.online, alerting = alerting, stale = stale)
        }
    }
}

@Composable
private fun ProbeDetailMetricsGrid(node: ProbeNode, dimmed: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            ProbeMetricTileCard(
                title = stringResource(Res.string.probe_memory),
                percent = node.memoryPercent,
                detail = probeCapacity(node.memoryUsed, node.memoryTotal),
                tone = ProbeMetricTone.MEMORY,
                dimmed = dimmed,
                modifier = Modifier.weight(1f),
            )
            ProbeMetricTileCard(
                title = stringResource(Res.string.probe_disk),
                percent = node.diskPercent,
                detail = probeCapacity(node.diskUsed, node.diskTotal),
                tone = ProbeMetricTone.DISK,
                dimmed = dimmed,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            ProbeNetworkTileCard(node = node, dimmed = dimmed, modifier = Modifier.weight(1f))
            ProbeLoadTileCard(node = node, dimmed = dimmed, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ProbeMetricTileCard(
    title: String,
    percent: Double?,
    detail: String,
    tone: ProbeMetricTone,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    LayerCard(
        modifier = modifier.alpha(if (dimmed) 0.84f else 1f),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        val formatted = probePercentOneDecimal(percent)
        Text(
            text = buildAnnotatedString {
                if (formatted == PROBE_EMPTY_METRIC) {
                    append(PROBE_EMPTY_METRIC)
                } else {
                    append(formatted.removeSuffix("%"))
                    withStyle(SpanStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)) {
                        append("%")
                    }
                }
            },
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = probeUsageValueColor(percent, dimmed = dimmed),
            maxLines = 1,
        )
        ProbeSegmentMeter(
            percent = percent,
            tone = tone,
            segments = 16,
            barHeight = 7.dp,
            dimmed = dimmed,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = detail,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProbeNetworkTileCard(
    node: ProbeNode,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    LayerCard(
        modifier = modifier.alpha(if (dimmed) 0.84f else 1f),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(Res.string.probe_network),
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = "↓ ${probeTightRate(node.downloadRate)}",
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = if (dimmed) scheme.onSurfaceVariant else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "↑ ${probeTightRate(node.uploadRate)}",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
        )
        val totalText = if (node.netTotalIn != null || node.netTotalOut != null) {
            stringResource(
                Res.string.probe_net_total,
                probeTightBytes(node.netTotalIn),
                probeTightBytes(node.netTotalOut),
            )
        } else {
            PROBE_EMPTY_METRIC
        }
        Text(
            text = totalText,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProbeLoadTileCard(
    node: ProbeNode,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    LayerCard(
        modifier = modifier.alpha(if (dimmed) 0.84f else 1f),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(Res.string.probe_load),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            node.cpuCores?.let { cores ->
                Text(
                    text = stringResource(Res.string.probe_cores, cores),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = probeLoadFormat(node.load1),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = probeUsageValueColor(node.loadPercent, dimmed = dimmed),
            maxLines = 1,
        )
        Text(
            text = stringResource(
                Res.string.probe_load_detail,
                probeLoadFormat(node.load5),
                probeLoadFormat(node.load15),
            ),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${stringResource(Res.string.probe_last_sample)} ${node.sampledAt?.let { TimeFormat.clock(it) } ?: PROBE_EMPTY_METRIC}",
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProbeRuntimeFactsCard(node: ProbeNode, dimmed: Boolean) {
    val facts = buildList {
        node.uptimeSeconds?.takeIf { it > 0L }?.let {
            add(stringResource(Res.string.probe_uptime) to probeUptimeFull(it))
        }
        node.processCount?.let {
            add(stringResource(Res.string.probe_processes) to it.toString())
        }
        node.connectionCount?.let {
            add(stringResource(Res.string.probe_connections) to it.toString())
        }
        node.swapTotal?.takeIf { it > 0L }?.let { total ->
            add(stringResource(Res.string.probe_swap) to "${probeTightBytes(node.swapUsed)}/${probeTightBytes(total)}")
        }
    }
    if (facts.isEmpty()) return

    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val rows = if (facts.size >= 4) facts.chunked(2) else listOf(facts)
    LayerCard(
        modifier = Modifier.fillMaxWidth().alpha(if (dimmed) 0.86f else 1f),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.probe_system_facts),
            style = MaterialTheme.typography.titleSmall,
        )
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            rows.forEach { rowFacts ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    rowFacts.forEach { (label, value) ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(layers.inset)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = TABULAR_FIGURES,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (rowFacts.size == 1 && rows.size > 1) {
                        Box(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbePlanSpecCard(node: ProbeNode, nowMillis: Long) {
    val plan = node.plan
    val expiryInfo = plan?.let { probePlanExpiryText(it, nowMillis) }
    val expiryDate = plan?.takeUnless { it.isLongTerm(nowMillis) }?.expiryDateIso()
    val priceText = plan?.let { probePlanPriceText(it) }
    val trafficLimit = plan?.trafficLimitBytes?.takeIf { it > 0L }
    val trafficUsed = plan?.trafficUsed(node.trafficIn, node.trafficOut)
    val virtArch = listOfNotNull(
        node.virtualization?.uppercase()?.takeIf { it.isNotBlank() },
        node.arch?.takeIf { it.isNotBlank() },
    ).joinToString(" · ").takeIf { it.isNotEmpty() }

    val hasAny = expiryInfo != null ||
        priceText != null ||
        (trafficLimit != null && trafficUsed != null) ||
        !node.bandwidth.isNullOrBlank() ||
        node.returnRouteLines.isNotEmpty() ||
        virtArch != null ||
        !node.os.isNullOrBlank() ||
        !node.cpuName.isNullOrBlank() ||
        node.tags.isNotEmpty() ||
        !node.remark.isNullOrBlank()
    if (!hasAny) return

    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(stringResource(Res.string.probe_plan_section))
        LayerCard(
            modifier = Modifier.fillMaxWidth(),
            shape = LayerCardShape,
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            var needsDivider = false

            @Composable
            fun dividerIfNeeded() {
                if (needsDivider) HorizontalDivider(color = layers.divider)
                needsDivider = true
            }

            if (expiryInfo != null) {
                dividerIfNeeded()
                val value = listOfNotNull(expiryDate, expiryInfo.first).joinToString(" · ")
                ProbeSpecRow(
                    label = stringResource(Res.string.probe_plan_expiry),
                    value = value,
                    valueColor = if (expiryInfo.second == ProbeUsageLevel.NORMAL) scheme.onSurface else probeLevelColor(expiryInfo.second),
                )
            }

            if (priceText != null) {
                dividerIfNeeded()
                ProbeSpecRow(label = stringResource(Res.string.probe_plan_price), value = priceText)
            }

            if (trafficLimit != null && trafficUsed != null) {
                dividerIfNeeded()
                val percent = trafficUsed.toDouble() / trafficLimit * 100.0
                val over = trafficUsed > trafficLimit
                val level = if (over) ProbeUsageLevel.CRITICAL else ProbeUsageLevel.fromPercent(percent)
                val title = stringResource(
                    if (plan.trafficResetDay != null) Res.string.probe_plan_traffic_month else Res.string.probe_plan_traffic_used,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProbeSpecRow(
                        label = title,
                        value = "${probeCompactBytes(trafficUsed)} / ${probeCompactBytes(trafficLimit)}",
                        valueColor = if (level == ProbeUsageLevel.NORMAL) scheme.onSurface else probeLevelColor(level),
                    )
                    ProbeSegmentMeter(
                        percent = percent.coerceAtMost(100.0),
                        tone = ProbeMetricTone.NETWORK,
                        segments = 20,
                        barHeight = 7.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val remaining = if (over) {
                        stringResource(Res.string.probe_plan_traffic_exceeded, probeCompactBytes(trafficUsed - trafficLimit))
                    } else {
                        stringResource(Res.string.probe_plan_traffic_remaining, probeCompactBytes(trafficLimit - trafficUsed))
                    }
                    val details = listOfNotNull(
                        remaining,
                        plan.trafficMode?.let { probeTrafficModeLabel(it) },
                        plan.trafficResetDay?.let { stringResource(Res.string.probe_plan_traffic_reset, it) },
                    ).joinToString(" · ")
                    Text(
                        text = details,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = if (over) scheme.error else scheme.onSurfaceVariant,
                    )
                }
            }

            node.bandwidth?.takeIf { it.isNotBlank() }?.let { bandwidth ->
                dividerIfNeeded()
                ProbeSpecRow(label = stringResource(Res.string.probe_plan_bandwidth), value = bandwidth)
            }

            if (node.returnRouteLines.isNotEmpty()) {
                dividerIfNeeded()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.probe_plan_return_routes),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        node.returnRouteLines.forEach { line ->
                            TonalTag(
                                text = line,
                                containerColor = scheme.secondaryContainer,
                                contentColor = scheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            if (virtArch != null) {
                dividerIfNeeded()
                ProbeSpecRow(label = stringResource(Res.string.probe_plan_virt_arch), value = virtArch)
            }

            node.os?.takeIf { it.isNotBlank() }?.let { os ->
                dividerIfNeeded()
                ProbeSpecRow(label = stringResource(Res.string.probe_plan_os), value = os)
            }

            node.cpuName?.takeIf { it.isNotBlank() }?.let { cpuModel ->
                dividerIfNeeded()
                ProbeSpecRow(label = stringResource(Res.string.probe_plan_cpu_model), value = cpuModel)
            }

            if (node.tags.isNotEmpty()) {
                dividerIfNeeded()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.probe_plan_tags),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        node.tags.forEach { tag ->
                            TonalTag(
                                text = tag,
                                containerColor = layers.inset,
                                contentColor = scheme.onSurface,
                            )
                        }
                    }
                }
            }

            node.remark?.takeIf { it.isNotBlank() }?.let { remark ->
                dividerIfNeeded()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(Res.string.probe_plan_remark),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(layers.inset)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = remark,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProbeSpecRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProbeLatencyCard(
    latencies: List<ProbeLatency>,
    latencyHistory: List<ProbeLatencyHistory>,
    duplicateLatencyNames: Set<String>,
    focusedTargetId: Long?,
    focusedTargetName: String?,
    error: ProbeError?,
    refreshing: Boolean,
    interactive: Boolean,
    dimmed: Boolean,
    onSelectTarget: (ProbeLatency) -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    LayerCard(
        modifier = Modifier.fillMaxWidth(),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(Res.string.probe_latency_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (interactive && latencies.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.probe_latency_tap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        if (error != null) ProbeErrorText(error)
        if (latencies.isEmpty() && error == null && !refreshing) {
            Text(
                text = stringResource(Res.string.probe_latency_empty),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        val fontScale = LocalDensity.current.fontScale
        val plazaFontScale = LocalPlazaFontScale.current
        latencies.forEach { measurement ->
            val displayTarget = disambiguatedTargetName(measurement.target, measurement.targetId, duplicateLatencyNames)
            val matchedHistory = matchLatencyHistory(measurement, latencyHistory)
            val sparklineRecords = matchedHistory?.records ?: measurement.recentSamples
            val lineColor = if (dimmed) scheme.onSurfaceVariant else probeLatencyColor(measurement.milliseconds)
            val isFocused = when {
                focusedTargetId != null -> measurement.targetId == focusedTargetId
                focusedTargetName != null -> measurement.targetId == null && measurement.target.equals(focusedTargetName, ignoreCase = true)
                else -> false
            }
            HorizontalDivider(color = layers.divider)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val showSparkline = sparklineRecords.isNotEmpty() &&
                    maxWidth >= 250.dp &&
                    fontScale <= 1.2f &&
                    plazaFontScale <= 1.15f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (isFocused) Modifier.background(scheme.primaryContainer.copy(alpha = 0.28f)) else Modifier,
                        )
                        .then(if (interactive) Modifier.clickable { onSelectTarget(measurement) } else Modifier)
                        .padding(horizontal = if (isFocused) 6.dp else 0.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = if (showSparkline) Modifier.widthIn(min = 78.dp, max = 112.dp) else Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = displayTarget,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!measurement.routeLine.isNullOrBlank() || measurement.lossPercent != null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                measurement.routeLine?.takeIf { it.isNotBlank() }?.let { line ->
                                    TonalTag(
                                        text = line,
                                        containerColor = scheme.secondaryContainer,
                                        contentColor = scheme.onSecondaryContainer,
                                    )
                                }
                                measurement.lossPercent?.let { loss ->
                                    val tone = when {
                                        loss >= 10.0 -> BadgeTone.Warning
                                        loss > 0.0 -> BadgeTone.Caution
                                        else -> BadgeTone.Muted
                                    }
                                    BadgeChip(
                                        text = stringResource(Res.string.probe_loss_badge, probeLossFormat(loss)),
                                        tone = tone,
                                    )
                                }
                            }
                        }
                    }
                    if (showSparkline) {
                        ProbeLatencySparkline(
                            records = sparklineRecords,
                            color = lineColor,
                            modifier = Modifier.weight(1f),
                            intervalMillis = matchedHistory?.intervalMillis,
                            dimmed = dimmed,
                        )
                    }
                    Text(
                        text = measurement.milliseconds?.let { "$it ms" } ?: PROBE_EMPTY_METRIC,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TABULAR_FIGURES,
                        ),
                        color = lineColor,
                    )
                    if (interactive) {
                        PlazaIcon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
