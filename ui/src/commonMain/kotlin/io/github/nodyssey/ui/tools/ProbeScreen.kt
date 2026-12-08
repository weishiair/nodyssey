package io.github.nodyssey.ui.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.nodyssey.ui.login.LocalTurnstileOrigin
import io.github.nodyssey.ui.login.TurnstileWidget
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeListEngine
import io.github.nodyssey.data.probe.ProbeListFilter
import io.github.nodyssey.data.probe.ProbeListSection
import io.github.nodyssey.data.probe.ProbeListSort
import io.github.nodyssey.data.probe.ProbeNodeEntry
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeUsageLevel
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_refresh
import io.github.nodyssey.ui.resources.action_search
import io.github.nodyssey.ui.resources.probe_add
import io.github.nodyssey.ui.resources.probe_address
import io.github.nodyssey.ui.resources.probe_address_placeholder
import io.github.nodyssey.ui.resources.probe_all_panels
import io.github.nodyssey.ui.resources.probe_cached_at
import io.github.nodyssey.ui.resources.probe_clear_filter
import io.github.nodyssey.ui.resources.probe_cores
import io.github.nodyssey.ui.resources.probe_disk
import io.github.nodyssey.ui.resources.probe_edit
import io.github.nodyssey.ui.resources.probe_empty_description
import io.github.nodyssey.ui.resources.probe_empty_title
import io.github.nodyssey.ui.resources.probe_error_turnstile
import io.github.nodyssey.ui.resources.probe_filter_alert
import io.github.nodyssey.ui.resources.probe_filter_all
import io.github.nodyssey.ui.resources.probe_filter_offline
import io.github.nodyssey.ui.resources.probe_filter_online
import io.github.nodyssey.ui.resources.probe_group_count
import io.github.nodyssey.ui.resources.probe_kind_label
import io.github.nodyssey.ui.resources.probe_last_sample
import io.github.nodyssey.ui.resources.probe_manage_panels
import io.github.nodyssey.ui.resources.probe_memory
import io.github.nodyssey.ui.resources.probe_name
import io.github.nodyssey.ui.resources.probe_name_placeholder
import io.github.nodyssey.ui.resources.probe_no_nodes
import io.github.nodyssey.ui.resources.probe_offline
import io.github.nodyssey.ui.resources.probe_panels_summary
import io.github.nodyssey.ui.resources.probe_plan_traffic_over_short
import io.github.nodyssey.ui.resources.probe_plan_traffic_short
import io.github.nodyssey.ui.resources.probe_remove
import io.github.nodyssey.ui.resources.probe_remove_prompt
import io.github.nodyssey.ui.resources.probe_search_empty_body
import io.github.nodyssey.ui.resources.probe_search_empty_title
import io.github.nodyssey.ui.resources.probe_search_hint
import io.github.nodyssey.ui.resources.probe_sort_cpu
import io.github.nodyssey.ui.resources.probe_sort_expiry
import io.github.nodyssey.ui.resources.probe_sort_label
import io.github.nodyssey.ui.resources.probe_sort_memory
import io.github.nodyssey.ui.resources.probe_sort_name
import io.github.nodyssey.ui.resources.probe_sort_network
import io.github.nodyssey.ui.resources.probe_sort_panel
import io.github.nodyssey.ui.resources.probe_sort_problems
import io.github.nodyssey.ui.resources.probe_status_alert_count
import io.github.nodyssey.ui.resources.probe_test_and_save
import io.github.nodyssey.ui.resources.probe_testing
import io.github.nodyssey.ui.resources.probe_title
import io.github.nodyssey.ui.resources.probe_turnstile_load_failed
import io.github.nodyssey.ui.resources.probe_turnstile_title
import io.github.nodyssey.ui.resources.probe_turnstile_verified
import io.github.nodyssey.ui.resources.probe_updated_at
import io.github.nodyssey.ui.resources.probe_verify_turnstile
import io.github.nodyssey.ui.resources.probe_view_cards
import io.github.nodyssey.ui.resources.probe_view_compact
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.net.UserAgent
import io.github.plaza.designsys.component.AdaptiveAlertDialog
import io.github.plaza.designsys.component.AdaptivePullToRefreshBox
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerCardShape
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.PlazaChipDefaults
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.component.StatusAction
import io.github.plaza.designsys.component.StatusView
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.TopBarAction
import io.github.plaza.designsys.component.fadingEndEdge
import io.github.plaza.designsys.component.groupSlice
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.theme.LocalPlazaExtraColors
import io.github.plaza.designsys.theme.LocalPlazaFontScale
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.StatusShapes
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.nativeControls
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun ProbeRoute(
    viewModel: ProbeViewModel,
    turnstileEnabled: Boolean = false,
    userAgent: UserAgent? = null,
    onBack: () -> Unit,
    onOpenNode: (panelId: String, nodeId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var turnstileRequest by remember { mutableStateOf<ProbeTurnstileRequest?>(null) }
    ProbeForegroundRefresh(viewModel)

    ProbeScreen(
        state = state,
        onBack = onBack,
        onRefresh = { viewModel.refreshNow() },
        onRefreshPanel = { viewModel.refreshNow(panelId = it) },
        onOpenNode = onOpenNode,
        onOpenEditor = viewModel::openEditor,
        onDismissEditor = viewModel::closeEditor,
        onSavePanel = viewModel::savePanel,
        onRemovePanel = viewModel::removePanel,
        onLoadCardLatencies = viewModel::loadCardLatencySparklines,
        onOpenTurnstile = if (turnstileEnabled && userAgent != null) { address, kind, afterVerified ->
            turnstileRequest = ProbeTurnstileRequest(address, kind, afterVerified)
        } else {
            null
        },
        turnstileUserAgent = userAgent.takeIf { turnstileEnabled },
        onLoadTurnstileChallenge = if (turnstileEnabled) viewModel::loadTurnstileChallenge else null,
        onSubmitTurnstileToken = if (turnstileEnabled) viewModel::submitTurnstileToken else null,
    )

    turnstileRequest?.let { request ->
        userAgent?.let { agent ->
            ProbeTurnstileDialog(
                request = request,
                userAgent = agent,
                onLoadChallenge = viewModel::loadTurnstileChallenge,
                onSubmitToken = viewModel::submitTurnstileToken,
                onVerified = {
                    turnstileRequest = null
                    request.afterVerified()
                },
                onDismiss = { turnstileRequest = null },
            )
        }
    }
}

private data class ProbeTurnstileRequest(
    val address: String,
    val kind: ProbeKind,
    val afterVerified: () -> Unit,
)

@Composable
private fun ProbeTurnstileDialog(
    request: ProbeTurnstileRequest,
    userAgent: UserAgent,
    onLoadChallenge: suspend (String, ProbeKind) -> ProbeTurnstileInfo?,
    onSubmitToken: suspend (String, ProbeKind, String) -> Unit,
    onVerified: () -> Unit,
    onDismiss: () -> Unit,
) {
    var challenge by remember(request.address, request.kind) { mutableStateOf<ProbeTurnstileInfo?>(null) }
    var loading by remember { mutableStateOf(true) }
    var verifying by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var resetSignal by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(request.address, request.kind) {
        loading = true
        failed = false
        try {
            challenge = onLoadChallenge(request.address, request.kind)
            failed = challenge == null
        } catch (_: Exception) {
            failed = true
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!verifying) onDismiss() },
        title = { Text(stringResource(Res.string.probe_turnstile_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(Res.string.probe_error_turnstile))
                if (failed && challenge != null) {
                    Text(stringResource(Res.string.probe_turnstile_load_failed))
                }
                when {
                    loading -> Text(stringResource(Res.string.probe_testing))
                    verifying -> Text(stringResource(Res.string.probe_testing))
                    challenge != null -> {
                        val widget = requireNotNull(challenge)
                        CompositionLocalProvider(LocalTurnstileOrigin provides widget.origin) {
                            TurnstileWidget(
                                sitekey = widget.siteKey,
                                darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
                                userAgent = userAgent,
                                resetSignal = resetSignal,
                                onToken = { token ->
                                    if (!verifying) {
                                        verifying = true
                                        failed = false
                                        scope.launch {
                                            try {
                                                onSubmitToken(request.address, request.kind, token)
                                                onVerified()
                                            } catch (_: Exception) {
                                                failed = true
                                                resetSignal += 1
                                            } finally {
                                                verifying = false
                                            }
                                        }
                                    }
                                },
                                onExpired = {
                                    if (!verifying) {
                                        failed = true
                                        resetSignal += 1
                                    }
                                },
                                onUnavailable = { if (!verifying) failed = true },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                            )
                        }
                    }
                    failed -> Text(stringResource(Res.string.probe_turnstile_load_failed))
                    else -> Text(stringResource(Res.string.probe_testing))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss, enabled = !verifying) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProbeScreen(
    state: ProbeUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRefreshPanel: (String) -> Unit = {},
    onOpenNode: (panelId: String, nodeId: String) -> Unit,
    onOpenEditor: (ProbePanel?) -> Unit,
    onDismissEditor: () -> Unit,
    onSavePanel: (name: String, address: String, kind: ProbeKind) -> Unit,
    onRemovePanel: () -> Unit,
    initialCompactOverride: Boolean? = null,
    onLoadCardLatencies: suspend (ProbePanel, io.github.nodyssey.data.probe.ProbeNode) -> Unit = { _, _ -> },
    onOpenTurnstile: ((String, ProbeKind, () -> Unit) -> Unit)? = null,
    turnstileUserAgent: UserAgent? = null,
    onLoadTurnstileChallenge: (suspend (String, ProbeKind) -> ProbeTurnstileInfo?)? = null,
    onSubmitTurnstileToken: (suspend (String, ProbeKind, String) -> Unit)? = null,
) {
    val panels = state.panels
    val appBarState = rememberOneHandAppBarState()
    var selectedPanelId by rememberSaveable { mutableStateOf<String?>(null) }
    var filterName by rememberSaveable { mutableStateOf(ProbeListFilter.ALL.name) }
    var sortName by rememberSaveable { mutableStateOf(ProbeListSort.PROBLEMS_FIRST.name) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var compactOverride by rememberSaveable { mutableStateOf(initialCompactOverride) }
    var collapsedSectionKeys by rememberSaveable { mutableStateOf("") }

    val filter = ProbeListFilter.entries.firstOrNull { it.name == filterName } ?: ProbeListFilter.ALL
    val sort = ProbeListSort.entries.firstOrNull { it.name == sortName } ?: ProbeListSort.PROBLEMS_FIRST
    val collapsedSections = remember(collapsedSectionKeys) {
        if (collapsedSectionKeys.isEmpty()) emptySet() else collapsedSectionKeys.split('\n').toSet()
    }

    val activePanels = remember(panels, selectedPanelId) {
        val all = panels.orEmpty()
        val chosen = selectedPanelId?.let { id -> all.firstOrNull { it.id == id } }
        if (chosen != null) listOf(chosen) else all
    }
    val effectivePanelId = if (activePanels.size == 1 && panels?.size?.let { it > 1 } == true && selectedPanelId != null) {
        activePanels.first().id
    } else {
        null
    }
    val allEntries = remember(activePanels) { ProbeListEngine.entriesOf(activePanels) }
    val summary = remember(allEntries) { ProbeListEngine.summarize(allEntries) }
    val sections = remember(allEntries, filter, sort, query) {
        ProbeListEngine.arrange(allEntries, filter, sort, query)
    }
    val compactMode = compactOverride ?: (allEntries.size > ProbeListEngine.COMPACT_THRESHOLD)
    val hasNodes = allEntries.isNotEmpty()

    val actions = buildList {
        if (hasNodes) {
            add(
                TopBarAction(
                    glass = GlassAction(
                        label = stringResource(Res.string.action_search),
                        onClick = {
                            if (searchOpen) {
                                query = ""
                                searchOpen = false
                            } else {
                                searchOpen = true
                            }
                        },
                        symbol = "magnifyingglass",
                    ),
                    icon = Icons.Default.Search,
                ),
            )
            add(
                TopBarAction(
                    glass = GlassAction(
                        label = stringResource(if (compactMode) Res.string.probe_view_cards else Res.string.probe_view_compact),
                        onClick = { compactOverride = !compactMode },
                        symbol = if (compactMode) "square.grid.2x2" else "list.bullet",
                    ),
                    icon = if (compactMode) PlazaIcons.Apps else PlazaIcons.FormatListBulleted,
                ),
            )
        }
        if (panels?.isNotEmpty() == true || state.storageError) {
            add(probeRefreshAction(enabled = !state.refreshing, onRefresh = onRefresh))
        }
        add(
            TopBarAction(
                glass = GlassAction(
                    label = stringResource(Res.string.probe_add),
                    onClick = { onOpenEditor(null) },
                    symbol = "plus",
                    enabled = panels != null,
                ),
                icon = Icons.Default.Add,
            ),
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(appBarState.nestedScrollConnection),
        topBar = {
            AdaptiveTopBar(
                title = stringResource(Res.string.probe_title),
                state = appBarState,
                onBack = onBack,
                actions = actions,
            )
        },
    ) { padding ->
        when {
            panels == null && !state.storageError -> {
                LoadingState(Modifier.padding(padding))
            }

            panels != null && panels.isEmpty() && !state.storageError -> {
                StatusView(
                    icon = PlazaIcons.Dns,
                    shape = StatusShapes.Welcome,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    iconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    title = stringResource(Res.string.probe_empty_title),
                    description = stringResource(Res.string.probe_empty_description),
                    primaryAction = StatusAction(
                        label = stringResource(Res.string.probe_add),
                        icon = Icons.Default.Add,
                        onClick = { onOpenEditor(null) },
                    ),
                    modifier = Modifier.padding(padding),
                )
            }

            else -> {
                AdaptivePullToRefreshBox(
                    isRefreshing = state.userRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.padding(padding).fillMaxSize(),
                ) {
                    val itemBottomGap = if (compactMode) Spacing.sm else 0.dp
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 310.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = ProbeContentWidth),
                        contentPadding = PaddingValues(
                            start = LayerPageGutter,
                            end = LayerPageGutter,
                            top = Spacing.xs,
                            bottom = Spacing.xxl,
                        ),
                        verticalArrangement = Arrangement.spacedBy(if (compactMode) 0.dp else Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        if (state.storageError) {
                            item(key = "storage-error", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbeErrorBanner(io.github.nodyssey.data.probe.ProbeError.STORAGE, onRetry = onRefresh)
                                }
                            }
                        }

                        if (panels != null && panels.size > 1) {
                            item(key = "panel-switcher", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbePanelSwitcher(
                                        panels = panels,
                                        selectedPanelId = effectivePanelId,
                                        onSelect = { selectedPanelId = it },
                                    )
                                }
                            }
                        }

                        if (activePanels.isNotEmpty()) {
                            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbeOverviewHero(
                                        allPanels = panels.orEmpty(),
                                        activePanels = activePanels,
                                        summary = summary,
                                        onEditPanel = { onOpenEditor(it) },
                                        onOpenNode = onOpenNode,
                                        onRetry = onRefresh,
                                    )
                                }
                            }
                        }

                        val failedPanels = activePanels.filter { it.refreshError != null }
                        if (failedPanels.isNotEmpty()) {
                            item(key = "refresh-error", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    val failedPanel = failedPanels.first()
                                    val error = requireNotNull(failedPanel.refreshError)
                                    val turnstileAction = if (
                                        error == io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED
                                    ) {
                                        onOpenTurnstile?.let { open ->
                                            {
                                                open(failedPanel.address, failedPanel.kind) {
                                                    onRefreshPanel(failedPanel.id)
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    }
                                    ProbeErrorBanner(
                                        error = error,
                                        onRetry = if (
                                            error == io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED
                                        ) null else onRefresh,
                                        onVerifyTurnstile = turnstileAction,
                                    )
                                }
                            }
                        }

                        if (searchOpen && hasNodes) {
                            item(key = "search-bar", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbeSearchBar(
                                        query = query,
                                        onQueryChange = { query = it },
                                        onClose = {
                                            query = ""
                                            searchOpen = false
                                        },
                                    )
                                }
                            }
                        }

                        if (allEntries.size > 1) {
                            item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbeControlsBar(
                                        summary = summary,
                                        filter = filter,
                                        sort = sort,
                                        onFilterChange = { filterName = it.name },
                                        onSortChange = { sortName = it.name },
                                    )
                                }
                            }
                        }

                        if (activePanels.isNotEmpty() && allEntries.isEmpty()) {
                            item(key = "no-nodes", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    LayerCard(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = stringResource(Res.string.probe_no_nodes),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        } else if (hasNodes && sections.isEmpty()) {
                            item(key = "no-match", span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                    ProbeFilteredEmptyCard(
                                        onClear = {
                                            filterName = ProbeListFilter.ALL.name
                                            query = ""
                                        },
                                    )
                                }
                            }
                        } else {
                            val showSectionHeaders = sections.size > 1 ||
                                (sections.size == 1 && !sections.first().groupName.isNullOrBlank())
                            sections.forEach { section ->
                                val collapsed = showSectionHeaders && section.id in collapsedSections
                                if (showSectionHeaders) {
                                    item(key = "header:${section.id}", span = { GridItemSpan(maxLineSpan) }) {
                                        Box(Modifier.fillMaxWidth().padding(bottom = itemBottomGap)) {
                                            ProbeSectionHeader(
                                                section = section,
                                                collapsed = collapsed,
                                                onToggle = {
                                                    val next = if (collapsed) {
                                                        collapsedSections - section.id
                                                    } else {
                                                        collapsedSections + section.id
                                                    }
                                                    collapsedSectionKeys = next.joinToString("\n")
                                                },
                                            )
                                        }
                                    }
                                }
                                if (!collapsed) {
                                    if (compactMode) {
                                        itemsIndexed(
                                            items = section.entries,
                                            key = { _, entry -> "compact:${entry.key}" },
                                            span = { _, _ -> GridItemSpan(maxLineSpan) },
                                        ) { index, entry ->
                                            ProbeCompactNodeRow(
                                                entry = entry,
                                                first = index == 0,
                                                last = index == section.entries.lastIndex,
                                                onOpen = { onOpenNode(entry.panel.id, entry.node.id) },
                                            )
                                        }
                                    } else {
                                        items(section.entries, key = { it.key }) { entry ->
                                            val cardKey = ProbeCardLatencyKey(
                                                panelId = entry.panel.id,
                                                address = entry.panel.address,
                                                kind = entry.panel.kind,
                                                nodeId = entry.node.id,
                                            )
                                            ProbeNodeCard(
                                                entry = entry,
                                                nowMillis = entry.panel.snapshot.fetchedAt,
                                                latencyHistory = state.cardLatencyHistory[cardKey].orEmpty(),
                                                latencyStale = cardKey in state.cardLatencyFailed,
                                                onLoadLatencies = { onLoadCardLatencies(entry.panel, entry.node) },
                                                onOpen = { onOpenNode(entry.panel.id, entry.node.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.editor?.let { editor ->
        ProbeEditorSheet(
            editor = editor,
            onDismiss = onDismissEditor,
            onSave = onSavePanel,
            onRemove = onRemovePanel,
            turnstileUserAgent = turnstileUserAgent,
            onLoadTurnstileChallenge = onLoadTurnstileChallenge,
            onSubmitTurnstileToken = onSubmitTurnstileToken,
        )
    }
}

@Composable
private fun ProbePanelSwitcher(
    panels: List<ProbePanel>,
    selectedPanelId: String?,
    onSelect: (String?) -> Unit,
) {
    val scrollState = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fadingEndEdge(scrollState, length = 32.dp)
            .horizontalScroll(scrollState),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            selected = selectedPanelId == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(Res.string.probe_all_panels)) },
            shape = PlazaChipDefaults.shape,
            colors = PlazaChipDefaults.filterChipColors(inCard = false),
            border = PlazaChipDefaults.border(selectedPanelId == null),
        )
        panels.forEach { panel ->
            val selected = selectedPanelId == panel.id
            val hasProblem = panel.refreshError != null || panel.snapshot.nodes.any { it.online == false }
            FilterChip(
                selected = selected,
                onClick = { onSelect(panel.id) },
                label = { Text(panel.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = if (hasProblem) {
                    { ProbeStatusDot(online = false, size = 7.dp) }
                } else {
                    null
                },
                shape = PlazaChipDefaults.shape,
                colors = PlazaChipDefaults.filterChipColors(inCard = false),
                border = PlazaChipDefaults.border(selected),
            )
        }
    }
}

@Composable
private fun ProbeOverviewHero(
    allPanels: List<ProbePanel>,
    activePanels: List<ProbePanel>,
    summary: io.github.nodyssey.data.probe.ProbeHeroSummary,
    onEditPanel: (ProbePanel) -> Unit,
    onOpenNode: (panelId: String, nodeId: String) -> Unit,
    onRetry: () -> Unit,
) {
    val single = activePanels.singleOrNull()
    val latestFetch = activePanels.maxOfOrNull { it.snapshot.fetchedAt }
    val hasError = activePanels.any { it.refreshError != null }

    val title = single?.name ?: stringResource(Res.string.probe_all_panels)
    val subtitle = if (single != null) {
        val kind = probeKindName(single.kind)
        val host = probeHostLabel(single.address)
        val stamp = stringResource(
            if (single.refreshError == null) Res.string.probe_updated_at else Res.string.probe_cached_at,
            TimeFormat.clock(single.snapshot.fetchedAt),
        )
        "$kind · $host · $stamp"
    } else {
        val count = stringResource(Res.string.probe_panels_summary, activePanels.size)
        val stamp = latestFetch?.let {
            stringResource(
                if (hasError) Res.string.probe_cached_at else Res.string.probe_updated_at,
                TimeFormat.clock(it),
            )
        }
        listOfNotNull(count, stamp).joinToString(" · ")
    }

    var manageExpanded by remember { mutableStateOf(false) }

    ProbeHeroCard(
        title = title,
        subtitle = subtitle,
        summary = summary,
        hasRefreshError = hasError,
        onEdit = single?.let { panel -> { onEditPanel(panel) } },
        trailingAction = if (single == null && allPanels.isNotEmpty()) {
            {
                Box {
                    IconButton(onClick = { manageExpanded = true }, modifier = Modifier.size(34.dp)) {
                        PlazaIcon(
                            PlazaIcons.MoreHoriz,
                            contentDescription = stringResource(Res.string.probe_manage_panels),
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = manageExpanded, onDismissRequest = { manageExpanded = false }) {
                        allPanels.forEach { panel ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(panel.name, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${probeKindName(panel.kind)} · ${probeHostLabel(panel.address)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                trailingIcon = {
                                    PlazaIcon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                onClick = {
                                    manageExpanded = false
                                    onEditPanel(panel)
                                },
                            )
                        }
                    }
                }
            }
        } else {
            null
        },
        onOpenSpotlight = onOpenNode,
        onRetry = onRetry,
    )
}

@Composable
private fun ProbeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(Res.string.probe_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { PlazaIcon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
        trailingIcon = {
            IconButton(
                onClick = {
                    if (query.isNotEmpty()) onQueryChange("") else onClose()
                },
            ) {
                PlazaIcon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close), modifier = Modifier.size(18.dp))
            }
        },
        singleLine = true,
        shape = PlazaFieldDefaults.shape,
        colors = PlazaFieldDefaults.colors(inCard = false),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    )
}

@Composable
private fun ProbeControlsBar(
    summary: io.github.nodyssey.data.probe.ProbeHeroSummary,
    filter: ProbeListFilter,
    sort: ProbeListSort,
    onFilterChange: (ProbeListFilter) -> Unit,
    onSortChange: (ProbeListSort) -> Unit,
) {
    var sortExpanded by remember { mutableStateOf(false) }
    val filterScroll = rememberScrollState()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .fadingEndEdge(filterScroll, length = 28.dp)
                .horizontalScroll(filterScroll),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProbeFilterChip(
                selected = filter == ProbeListFilter.ALL,
                label = stringResource(Res.string.probe_filter_all, summary.total),
                onClick = { onFilterChange(ProbeListFilter.ALL) },
            )
            if (summary.offline > 0 || filter == ProbeListFilter.OFFLINE) {
                ProbeFilterChip(
                    selected = filter == ProbeListFilter.OFFLINE,
                    label = stringResource(Res.string.probe_filter_offline, summary.offline),
                    onClick = { onFilterChange(ProbeListFilter.OFFLINE) },
                )
            }
            if (summary.alerts > 0 || filter == ProbeListFilter.ALERT) {
                ProbeFilterChip(
                    selected = filter == ProbeListFilter.ALERT,
                    label = stringResource(Res.string.probe_filter_alert, summary.alerts),
                    onClick = { onFilterChange(ProbeListFilter.ALERT) },
                )
            }
            if (filter == ProbeListFilter.ONLINE) {
                ProbeFilterChip(
                    selected = true,
                    label = stringResource(Res.string.probe_filter_online, summary.online),
                    onClick = { onFilterChange(ProbeListFilter.ALL) },
                )
            }
        }

        Box {
            AssistChip(
                onClick = { sortExpanded = true },
                label = {
                    Text(
                        probeSortLabel(sort),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                },
                leadingIcon = {
                    PlazaIcon(
                        PlazaIcons.SwapVert,
                        contentDescription = stringResource(Res.string.probe_sort_label),
                        modifier = Modifier.size(16.dp),
                    )
                },
                shape = PlazaChipDefaults.shape,
                colors = PlazaChipDefaults.assistChipColors(inCard = false),
                border = PlazaChipDefaults.border(selected = false),
            )
            DropdownMenu(expanded = sortExpanded, onDismissRequest = { sortExpanded = false }) {
                ProbeListSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(probeSortLabel(option)) },
                        trailingIcon = if (option == sort) {
                            { PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        onClick = {
                            sortExpanded = false
                            onSortChange(option)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                maxLines = 1,
            )
        },
        shape = PlazaChipDefaults.shape,
        colors = PlazaChipDefaults.filterChipColors(inCard = false),
        border = PlazaChipDefaults.border(selected),
    )
}

@Composable
private fun ProbeSectionHeader(
    section: ProbeListSection,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    val title = listOfNotNull(section.groupName, section.panelName).joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = Spacing.sm, vertical = 6.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (section.alertCount > 0) {
            Text(
                text = stringResource(Res.string.probe_status_alert_count, section.alertCount),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = extra.warning,
            )
        }
        Text(
            text = stringResource(Res.string.probe_group_count, section.onlineCount, section.entries.size),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = scheme.onSurfaceVariant,
        )
        PlazaIcon(
            imageVector = if (collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ProbeNodeCard(
    entry: ProbeNodeEntry,
    nowMillis: Long,
    latencyHistory: List<ProbeLatencyHistory>,
    latencyStale: Boolean,
    onLoadLatencies: suspend () -> Unit,
    onOpen: () -> Unit,
) {
    val node = entry.node
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val dimmed = entry.isDimmed
    val uptimeShort = if (entry.isOnline && !entry.isStale) probeUptimeShort(node.uptimeSeconds) else null

    val shouldFetchLatencies = entry.isOnline && !entry.isStale && when (entry.panel.kind) {
        ProbeKind.KOMARI -> node.latencies.isNotEmpty()
        ProbeKind.MONITOR -> true
        ProbeKind.CFSM -> false
    }
    val latestFetchedAt by rememberUpdatedState(entry.panel.snapshot.fetchedAt)
    val latestOnLoadLatencies by rememberUpdatedState(onLoadLatencies)
    if (shouldFetchLatencies) {
        // Key only on node/panel identity so snapshot refreshes re-check TTL via snapshotFlow without
        // cancelling an already-running or queued sparkline request for the same node.
        LaunchedEffect(entry.panel.id, entry.panel.address, entry.panel.kind, node.id) {
            snapshotFlow { latestFetchedAt }.collect {
                latestOnLoadLatencies()
            }
        }
    }
    val displayLatencies = if (node.latencies.isNotEmpty()) {
        node.latencies
    } else if (entry.panel.kind == ProbeKind.MONITOR) {
        deriveLatenciesFromHistory(latencyHistory)
    } else {
        emptyList()
    }
    val latencyDimmed = dimmed || (entry.panel.kind == ProbeKind.MONITOR && latencyStale)

    val metaParts = buildList {
        probeOsShort(node.os)?.let(::add)
        node.cpuCores?.let { add(stringResource(Res.string.probe_cores, it)) }
        node.virtualization?.uppercase()?.let(::add)
        when {
            entry.isOffline -> node.sampledAt?.let {
                add("${stringResource(Res.string.probe_last_sample)} ${TimeFormat.clock(it)}")
            }

            entry.isStale -> add(stringResource(Res.string.probe_cached_at, TimeFormat.clock(entry.panel.snapshot.fetchedAt)))

            uptimeShort != null -> add(uptimeShort)
        }
    }

    LayerCard(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth().alpha(if (dimmed) 0.84f else 1f),
        shape = LayerCardShape,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = probeNodeDisplayName(node),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (node.online == null) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            ProbeStatusPill(
                online = node.online,
                alerting = entry.isAlerting,
                stale = entry.isStale,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "CPU",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = scheme.onSurfaceVariant,
                )
                val cpuText = probePercentOneDecimal(node.cpuPercent)
                Text(
                    text = buildAnnotatedString {
                        if (cpuText == PROBE_EMPTY_METRIC) {
                            append(PROBE_EMPTY_METRIC)
                        } else {
                            val number = cpuText.removeSuffix("%")
                            append(number)
                            withStyle(SpanStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)) {
                                append("%")
                            }
                        }
                    },
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = TABULAR_FIGURES,
                    ),
                    color = probeUsageValueColor(node.cpuPercent, dimmed = dimmed),
                    maxLines = 1,
                )
                ProbeSegmentMeter(
                    percent = node.cpuPercent,
                    tone = ProbeMetricTone.CPU,
                    segments = 16,
                    barHeight = 6.dp,
                    dimmed = dimmed,
                    modifier = Modifier.fillMaxWidth(0.9f),
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "↓ ${probeTightRate(node.downloadRate)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = if (dimmed) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = "↑ ${probeTightRate(node.uploadRate)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ProbeMeterRow(
                label = stringResource(Res.string.probe_memory),
                percent = node.memoryPercent,
                detail = probeCompactCapacity(node.memoryUsed, node.memoryTotal),
                tone = ProbeMetricTone.MEMORY,
                dimmed = dimmed,
            )
            ProbeMeterRow(
                label = stringResource(Res.string.probe_disk),
                percent = node.diskPercent,
                detail = probeCompactCapacity(node.diskUsed, node.diskTotal),
                tone = ProbeMetricTone.DISK,
                dimmed = dimmed,
            )
        }

        if (displayLatencies.isNotEmpty()) {
            HorizontalDivider(color = layers.divider)
            ProbeLatencyInlineRows(
                latencies = displayLatencies,
                history = latencyHistory,
                dimmed = latencyDimmed,
            )
        }

        val plan = node.plan
        val expiryInfo = plan?.let { probePlanExpiryText(it, nowMillis) }
        val priceText = plan?.let { probePlanPriceText(it) }
        val trafficUsed = plan?.trafficUsed(node.trafficIn, node.trafficOut)
        val trafficLimit = plan?.trafficLimitBytes?.takeIf { it > 0L }
        val hasPlanFooter = expiryInfo != null || priceText != null || (trafficUsed != null && trafficLimit != null) || node.tags.isNotEmpty()
        if (hasPlanFooter) {
            HorizontalDivider(color = layers.divider)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                expiryInfo?.let { (text, level) ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (level == ProbeUsageLevel.NORMAL) FontWeight.Normal else FontWeight.SemiBold,
                        ),
                        color = probeLevelColor(level),
                    )
                }
                priceText?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (trafficUsed != null && trafficLimit != null) {
                    val percent = trafficUsed.toDouble() / trafficLimit * 100.0
                    val over = trafficUsed > trafficLimit
                    val trafficLevel = if (over) ProbeUsageLevel.CRITICAL else ProbeUsageLevel.fromPercent(percent)
                    val trafficText = if (over) {
                        stringResource(Res.string.probe_plan_traffic_over_short, probeCompactBytes(trafficUsed - trafficLimit))
                    } else {
                        stringResource(Res.string.probe_plan_traffic_short, percent.roundToInt())
                    }
                    Text(
                        text = trafficText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (trafficLevel == ProbeUsageLevel.NORMAL) FontWeight.Normal else FontWeight.SemiBold,
                            fontFeatureSettings = TABULAR_FIGURES,
                        ),
                        color = probeLevelColor(trafficLevel),
                    )
                }
                node.tags.take(3).forEach { tag ->
                    TonalTag(
                        text = tag,
                        containerColor = layers.inset,
                        contentColor = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbeCompactNodeRow(
    entry: ProbeNodeEntry,
    first: Boolean,
    last: Boolean,
    onOpen: () -> Unit,
) {
    val node = entry.node
    val layers = LocalPlazaLayers.current
    val fontScale = LocalDensity.current.fontScale
    val plazaFontScale = LocalPlazaFontScale.current
    val dimmed = entry.isDimmed

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (last) Spacing.sm else 0.dp)
            .groupSlice(layers, first = first, last = last, dividerInset = 14.dp)
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .alpha(if (dimmed) 0.78f else 1f),
    ) {
        val stackedMetrics = maxWidth < 290.dp || fontScale > 1.15f || plazaFontScale > 1.1f
        if (entry.isOnline && stackedMetrics) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    ProbeStatusDot(online = node.online, alerting = entry.isAlerting, dimmed = entry.isStale, size = 7.dp)
                    ProbeCompactIdentity(entry = entry, modifier = Modifier.weight(1f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    ProbeCompactMetricCell(
                        label = "CPU",
                        percent = node.cpuPercent,
                        tone = ProbeMetricTone.CPU,
                        dimmed = dimmed,
                        modifier = Modifier.weight(1f),
                        alignment = Alignment.Start,
                        fillBar = true,
                    )
                    ProbeCompactMetricCell(
                        label = stringResource(Res.string.probe_memory),
                        percent = node.memoryPercent,
                        tone = ProbeMetricTone.MEMORY,
                        dimmed = dimmed,
                        modifier = Modifier.weight(1f),
                        alignment = Alignment.Start,
                        fillBar = true,
                    )
                    ProbeCompactMetricCell(
                        label = stringResource(Res.string.probe_disk),
                        percent = node.diskPercent,
                        tone = ProbeMetricTone.DISK,
                        dimmed = dimmed,
                        modifier = Modifier.weight(1f),
                        alignment = Alignment.Start,
                        fillBar = true,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                ProbeStatusDot(online = node.online, alerting = entry.isAlerting, dimmed = entry.isStale, size = 7.dp)
                ProbeCompactIdentity(entry = entry, modifier = Modifier.weight(1f))
                if (entry.isOnline) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProbeCompactMetricCell(
                            label = "CPU",
                            percent = node.cpuPercent,
                            tone = ProbeMetricTone.CPU,
                            dimmed = dimmed,
                            modifier = Modifier.widthIn(min = 48.dp),
                        )
                        ProbeCompactMetricCell(
                            label = stringResource(Res.string.probe_memory),
                            percent = node.memoryPercent,
                            tone = ProbeMetricTone.MEMORY,
                            dimmed = dimmed,
                            modifier = Modifier.widthIn(min = 48.dp),
                        )
                        ProbeCompactMetricCell(
                            label = stringResource(Res.string.probe_disk),
                            percent = node.diskPercent,
                            tone = ProbeMetricTone.DISK,
                            dimmed = dimmed,
                            modifier = Modifier.widthIn(min = 48.dp),
                        )
                    }
                } else {
                    ProbeStatusPill(online = node.online, alerting = entry.isAlerting, stale = entry.isStale)
                }
            }
        }
    }
}

@Composable
private fun ProbeCompactIdentity(
    entry: ProbeNodeEntry,
    modifier: Modifier = Modifier,
) {
    val node = entry.node
    val scheme = MaterialTheme.colorScheme
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = probeNodeDisplayName(node),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = when {
            entry.isOffline -> node.sampledAt?.let {
                "${stringResource(Res.string.probe_last_sample)} ${TimeFormat.clock(it)}"
            } ?: stringResource(Res.string.probe_offline)

            entry.isStale -> stringResource(Res.string.probe_cached_at, TimeFormat.clock(entry.panel.snapshot.fetchedAt))

            else -> {
                val compactLatencies = node.latencies
                    .mapNotNull { it.milliseconds }
                    .take(3)
                    .takeIf { it.isNotEmpty() }
                    ?.joinToString("/", postfix = "ms")
                listOfNotNull(
                    probeUptimeShort(node.uptimeSeconds),
                    compactLatencies ?: node.downloadRate?.let { "↓${probeTightRate(it)}" },
                ).joinToString(" · ")
            }
        }
        if (sub.isNotBlank()) {
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontFeatureSettings = TABULAR_FIGURES),
                color = if (entry.isOffline) scheme.error else scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProbeCompactMetricCell(
    label: String,
    percent: Double?,
    tone: ProbeMetricTone,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
    fillBar: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        horizontalAlignment = alignment,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = probePercentWhole(percent),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = probeUsageValueColor(percent, dimmed = dimmed),
            maxLines = 1,
        )
        ProbeSegmentMeter(
            percent = percent,
            tone = tone,
            segments = 6,
            barHeight = 4.dp,
            dimmed = dimmed,
            modifier = if (fillBar) Modifier.fillMaxWidth() else Modifier.width(48.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProbeFilteredEmptyCard(onClear: () -> Unit) {
    LayerCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.probe_search_empty_title),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = stringResource(Res.string.probe_search_empty_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 0.dp)) {
            Text(stringResource(Res.string.probe_clear_filter))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ProbeEditorSheet(
    editor: ProbeEditorState,
    onDismiss: () -> Unit,
    onSave: (name: String, address: String, kind: ProbeKind) -> Unit,
    onRemove: () -> Unit,
    onLoadTurnstileChallenge: (suspend (String, ProbeKind) -> ProbeTurnstileInfo?)? = null,
    onSubmitTurnstileToken: (suspend (String, ProbeKind, String) -> Unit)? = null,
    turnstileUserAgent: UserAgent? = null,
) {
    val panel = editor.panel
    var name by rememberSaveable(panel?.id) { mutableStateOf(panel?.name.orEmpty()) }
    var address by rememberSaveable(panel?.id) { mutableStateOf(panel?.address.orEmpty()) }
    var kindName by rememberSaveable(panel?.id) { mutableStateOf((panel?.kind ?: ProbeKind.KOMARI).name) }
    val kind = ProbeKind.entries.firstOrNull { it.name == kindName } ?: ProbeKind.KOMARI
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    val turnstileAvailable = kind == ProbeKind.CFSM &&
        turnstileUserAgent != null && onLoadTurnstileChallenge != null && onSubmitTurnstileToken != null
    var turnstileChallenge by remember(address, kind) { mutableStateOf<ProbeTurnstileInfo?>(null) }
    var turnstileLoading by remember(address, kind) { mutableStateOf(false) }
    var turnstileSubmitting by remember(address, kind) { mutableStateOf(false) }
    var turnstileVerified by remember(address, kind) { mutableStateOf(false) }
    var turnstileFailed by remember(address, kind) { mutableStateOf(false) }
    var turnstileResetSignal by remember(address, kind) { mutableStateOf(0) }
    val turnstileScope = rememberCoroutineScope()

    fun loadTurnstileChallenge() {
        val load = onLoadTurnstileChallenge ?: return
        if (!turnstileAvailable || address.isBlank() || turnstileLoading || turnstileSubmitting) return
        turnstileLoading = true
        turnstileFailed = false
        turnstileChallenge = null
        turnstileScope.launch {
            try {
                turnstileChallenge = load(address, kind)
                turnstileFailed = turnstileChallenge == null
            } catch (_: Exception) {
                turnstileFailed = true
            } finally {
                turnstileLoading = false
            }
        }
    }

    if (confirmRemove && panel != null) {
        AdaptiveAlertDialog(
            title = stringResource(Res.string.probe_remove),
            message = stringResource(Res.string.probe_remove_prompt, panel.name),
            confirmLabel = stringResource(Res.string.probe_remove),
            dismissLabel = stringResource(Res.string.action_cancel),
            destructive = true,
            onConfirm = {
                confirmRemove = false
                onRemove()
            },
            onDismiss = { confirmRemove = false },
        )
    }

    PlazaSheet(
        onDismiss = onDismiss,
        title = stringResource(if (panel == null) Res.string.probe_add else Res.string.probe_edit),
        fitNativeSheetContent = true,
        dismissible = !editor.busy && !turnstileSubmitting,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                // The fitted native sheet already scrolls the entire form.
                .then(if (nativeControls) Modifier else Modifier.verticalScroll(rememberScrollState()))
                .padding(start = Spacing.xl, end = Spacing.xl, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                SectionLabel(
                    text = stringResource(Res.string.probe_kind_label),
                    contentPadding = PaddingValues(0.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    ProbeKind.entries.forEach { option ->
                        val selected = kind == option
                        FilterChip(
                            selected = selected,
                            onClick = { kindName = option.name },
                            label = { Text(probeKindName(option)) },
                            enabled = !editor.busy && !turnstileLoading && !turnstileSubmitting,
                            shape = PlazaChipDefaults.shape,
                            colors = PlazaChipDefaults.filterChipColors(inCard = false),
                            border = PlazaChipDefaults.border(selected),
                        )
                    }
                }
                Text(
                    text = probeKindHint(kind),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text(stringResource(Res.string.probe_address)) },
                placeholder = { Text(stringResource(Res.string.probe_address_placeholder)) },
                modifier = Modifier.fillMaxWidth(),
                shape = PlazaFieldDefaults.shape,
                colors = PlazaFieldDefaults.colors(inCard = false),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
                enabled = !editor.busy && !turnstileLoading && !turnstileSubmitting,
                singleLine = true,
                isError = editor.error == io.github.nodyssey.data.probe.ProbeError.ADDRESS,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.probe_name)) },
                placeholder = { Text(stringResource(Res.string.probe_name_placeholder)) },
                modifier = Modifier.fillMaxWidth(),
                shape = PlazaFieldDefaults.shape,
                colors = PlazaFieldDefaults.colors(inCard = false),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (address.isNotBlank() && !editor.busy && !turnstileLoading && !turnstileSubmitting) {
                            onSave(name, address, kind)
                        }
                    },
                ),
                enabled = !editor.busy && !turnstileLoading && !turnstileSubmitting,
                singleLine = true,
            )

            if (turnstileAvailable && !turnstileVerified && turnstileChallenge == null &&
                editor.error != io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED
            ) {
                TextButton(
                    onClick = ::loadTurnstileChallenge,
                    enabled = address.isNotBlank() && !editor.busy && !turnstileLoading && !turnstileSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.probe_verify_turnstile))
                }
            }

            if (turnstileLoading || turnstileSubmitting) {
                Text(
                    text = stringResource(Res.string.probe_testing),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (turnstileFailed) {
                Text(
                    text = stringResource(Res.string.probe_turnstile_load_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                if (editor.error != io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED) {
                    TextButton(
                        onClick = ::loadTurnstileChallenge,
                        enabled = !editor.busy && !turnstileLoading && !turnstileSubmitting,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(Res.string.probe_verify_turnstile))
                    }
                }
            }
            turnstileChallenge?.takeUnless { turnstileVerified }?.let { challenge ->
                if (!turnstileSubmitting) {
                    CompositionLocalProvider(LocalTurnstileOrigin provides challenge.origin) {
                        TurnstileWidget(
                            sitekey = challenge.siteKey,
                            darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f,
                            userAgent = requireNotNull(turnstileUserAgent),
                            resetSignal = turnstileResetSignal,
                            onToken = { token ->
                                if (!turnstileSubmitting) {
                                    turnstileSubmitting = true
                                    turnstileFailed = false
                                    turnstileScope.launch {
                                        try {
                                            onSubmitTurnstileToken?.invoke(address, kind, token)
                                            turnstileChallenge = null
                                            turnstileVerified = true
                                        } catch (_: Exception) {
                                            turnstileFailed = true
                                            turnstileResetSignal += 1
                                        } finally {
                                            turnstileSubmitting = false
                                        }
                                    }
                                }
                            },
                            onExpired = {
                                if (!turnstileSubmitting) {
                                    turnstileFailed = true
                                    turnstileResetSignal += 1
                                }
                            },
                            onUnavailable = { if (!turnstileSubmitting) turnstileFailed = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        )
                    }
                }
            }
            if (turnstileVerified) {
                Text(
                    text = stringResource(Res.string.probe_turnstile_verified),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            editor.error?.takeUnless {
                it == io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED && turnstileVerified
            }?.let { error ->
                ProbeErrorBanner(
                    error = error,
                    onVerifyTurnstile = if (error == io.github.nodyssey.data.probe.ProbeError.TURNSTILE_REQUIRED &&
                        turnstileAvailable && !turnstileVerified
                    ) {
                        ::loadTurnstileChallenge
                    } else {
                        null
                    },
                )
            }

            Button(
                onClick = { onSave(name, address, kind) },
                enabled = address.isNotBlank() && !editor.busy && !turnstileLoading && !turnstileSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = ButtonDefaults.MediumContainerHeight),
            ) {
                if (editor.busy) {
                    PlazaSpinner(
                        size = 18.dp,
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(Res.string.probe_testing))
                } else {
                    Text(stringResource(Res.string.probe_test_and_save))
                }
            }

            if (panel != null) {
                TextButton(
                    onClick = { confirmRemove = true },
                    enabled = !editor.busy && !turnstileSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(Res.string.probe_remove),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProbeForegroundRefresh(viewModel: ProbeViewModel, panelId: String? = null, nodeId: String? = null) {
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
internal fun probeRefreshAction(enabled: Boolean, onRefresh: () -> Unit) = TopBarAction(
    glass = GlassAction(stringResource(Res.string.action_refresh), onRefresh, symbol = "arrow.clockwise", enabled = enabled),
    icon = Icons.Default.Refresh,
)

@Composable
private fun probeSortLabel(sort: ProbeListSort): String = stringResource(
    when (sort) {
        ProbeListSort.PROBLEMS_FIRST -> Res.string.probe_sort_problems
        ProbeListSort.EXPIRY -> Res.string.probe_sort_expiry
        ProbeListSort.CPU -> Res.string.probe_sort_cpu
        ProbeListSort.MEMORY -> Res.string.probe_sort_memory
        ProbeListSort.NETWORK -> Res.string.probe_sort_network
        ProbeListSort.NAME -> Res.string.probe_sort_name
        ProbeListSort.PANEL_ORDER -> Res.string.probe_sort_panel
    },
)

internal val ProbeContentWidth = 1040.dp
