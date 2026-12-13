package io.github.nodyssey.ui.bookmarks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.OfflineFailure
import io.github.nodyssey.data.OfflineSettings
import io.github.nodyssey.data.OfflineState
import io.github.nodyssey.data.OfflineUsage
import io.github.nodyssey.ui.account.formatBytes
import io.github.nodyssey.ui.common.FabOverlayBottomClearance
import io.github.nodyssey.ui.common.ReportOverlayBottomClearance
import io.github.nodyssey.ui.common.SiteErrorState
import io.github.nodyssey.ui.common.shortMessage
import io.github.nodyssey.ui.common.siteErrorRecovery
import io.github.nodyssey.ui.common.snackbarDuration
import io.github.nodyssey.ui.common.webViewUrl
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_sort
import io.github.nodyssey.ui.resources.bookmarks_download_all
import io.github.nodyssey.ui.resources.bookmarks_empty_body
import io.github.nodyssey.ui.resources.bookmarks_empty_filter_body
import io.github.nodyssey.ui.resources.bookmarks_empty_filter_title
import io.github.nodyssey.ui.resources.bookmarks_empty_search_body
import io.github.nodyssey.ui.resources.bookmarks_empty_search_title
import io.github.nodyssey.ui.resources.bookmarks_empty_title
import io.github.nodyssey.ui.resources.bookmarks_exit_selection
import io.github.nodyssey.ui.resources.bookmarks_load_more
import io.github.nodyssey.ui.resources.bookmarks_remove_failed
import io.github.nodyssey.ui.resources.bookmarks_removed
import io.github.nodyssey.ui.resources.bookmarks_search
import io.github.nodyssey.ui.resources.bookmarks_search_clear
import io.github.nodyssey.ui.resources.bookmarks_search_hint
import io.github.nodyssey.ui.resources.bookmarks_select_action
import io.github.nodyssey.ui.resources.bookmarks_select_all
import io.github.nodyssey.ui.resources.bookmarks_select_none
import io.github.nodyssey.ui.resources.bookmarks_selected
import io.github.nodyssey.ui.resources.bookmarks_sort_pending
import io.github.nodyssey.ui.resources.bookmarks_sort_replies
import io.github.nodyssey.ui.resources.bookmarks_sort_site
import io.github.nodyssey.ui.resources.bookmarks_stale
import io.github.nodyssey.ui.resources.bookmarks_title
import io.github.nodyssey.ui.resources.history_undo
import io.github.nodyssey.ui.resources.offline_manage
import io.github.nodyssey.ui.resources.offline_status
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.component.AdaptivePullToRefreshBox
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.AppendSpinner
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.GlassMenuAction
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.OneHandAppBarState
import io.github.plaza.designsys.component.PlazaBackHandler
import io.github.plaza.designsys.component.PlazaExtendedFab
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSnackbarHost
import io.github.plaza.designsys.component.ReadableTopBar
import io.github.plaza.designsys.component.StatusView
import io.github.plaza.designsys.component.TopBarAction
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.component.rememberPlatformHaptics
import io.github.plaza.designsys.component.rememberReadingFlingBehavior
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.StatusShapes
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.readableWidth
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun BookmarksRoute(
    viewModel: BookmarksViewModel,
    onBack: () -> Unit,
    onPostClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    webPageUrl: String,
    onSignIn: () -> Unit,
    /** Clears a Cloudflare challenge and returns; 收藏 hits one like any other authenticated list. */
    onVerify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshIfNeeded() }
    BookmarksScreen(
        state = state,
        onBack = onBack,
        onPostClick = onPostClick,
        onOpenBrowser = onOpenBrowser,
        webPageUrl = webPageUrl,
        onSignIn = onSignIn,
        onVerify = onVerify,
        onRetry = viewModel::refresh,
        onLoadMore = viewModel::loadMore,
        onFilter = viewModel::setFilter,
        onSort = viewModel::setSort,
        onSearching = viewModel::setSearching,
        onQuery = viewModel::setQuery,
        onStartSelection = viewModel::startSelection,
        onEnterSelection = viewModel::enterSelection,
        onToggleSelection = viewModel::toggleSelection,
        onToggleSelectAll = viewModel::toggleSelectAll,
        onClearSelection = viewModel::clearSelection,
        onRemoveSelected = viewModel::removeSelected,
        onRestore = viewModel::restore,
        onDownloadSelected = viewModel::downloadSelected,
        onDownloadPending = viewModel::downloadPending,
        onRowOfflineAction = { entry ->
            if (entry.offline is OfflineState.Downloading) {
                viewModel.cancelDownload(entry.postId)
            } else {
                viewModel.download(entry.postId)
            }
        },
        onOfflineSettings = viewModel::updateOfflineSettings,
        onClearOffline = viewModel::clearOffline,
        modifier = modifier,
    )
}

/**
 * 收藏, as its own screen (board i1).
 *
 * Three screens' worth of behaviour in one composable, because they are one screen: the plain list,
 * the same list with a selection on it, and the 离线管理 sheet over it. What changes between the first
 * two is the top bar, the leading edge of each row and what floats at the bottom; the list itself is
 * the same list, which is why exiting multi-select does not cost a scroll position.
 *
 * Everything offline is behind [BookmarksUiState.offlineAvailable], which is what a build without a
 * download engine behind it reads as — see `OfflineLibrary`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    state: BookmarksUiState,
    onBack: () -> Unit,
    onPostClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    webPageUrl: String,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onSignIn: () -> Unit,
    /** Clears a Cloudflare challenge on the site's own page, then comes back here. */
    onVerify: (String) -> Unit,
    onFilter: (BookmarkFilter) -> Unit,
    onSort: (BookmarkSort) -> Unit,
    onSearching: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onStartSelection: (Long) -> Unit,
    /** 8e's ☑ in the bar — multi-select with nothing ticked yet, for a reader who never long-presses. */
    onEnterSelection: () -> Unit,
    onToggleSelection: (Long) -> Unit,
    onToggleSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onRemoveSelected: ((removed: List<BookmarkEntry>, failed: SiteError?) -> Unit) -> Unit,
    onRestore: (List<BookmarkEntry>) -> Unit,
    onDownloadSelected: () -> Unit,
    onDownloadPending: () -> Unit,
    onRowOfflineAction: (BookmarkEntry) -> Unit,
    onOfflineSettings: (OfflineSettings) -> Unit,
    onClearOffline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var managing by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    val undoLabel = stringResource(Res.string.history_undo)

    // 移出收藏 goes through without a confirmation, per the board, so the way back is a Snackbar — and
    // a refusal has to reach the reader too, since the rows disappeared optimistically. Both land in
    // state rather than being shown from the callback: the callback runs on the view model's scope,
    // where `stringResource` cannot be reached, and the message needs one.
    var removed by remember { mutableStateOf<List<BookmarkEntry>?>(null) }
    var removeFailure by remember { mutableStateOf<SiteError?>(null) }
    val removeSelected = {
        onRemoveSelected { entries, failure ->
            if (failure != null) removeFailure = failure else removed = entries
        }
    }

    removed?.let { entries ->
        val message = stringResource(Res.string.bookmarks_removed, entries.size)
        LaunchedEffect(entries) {
            val outcome =
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = undoLabel,
                    duration = SnackbarDuration.Short,
                )
            if (outcome == SnackbarResult.ActionPerformed) onRestore(entries)
            removed = null
        }
    }

    // A refused 移出收藏 carries the button that unblocks it, not just the reason: the rows already
    // disappeared optimistically, so a reader told 需要确认一下你不是机器人 and given nothing to press
    // is looking at a list that is wrong with no way to make it right.
    removeFailure?.let { error ->
        val message = stringResource(Res.string.bookmarks_remove_failed, error.shortMessage())
        val recovery =
            siteErrorRecovery(
                error = error,
                onVerify = onVerify,
                onSignIn = onSignIn,
                onRetry = removeSelected,
            )
        LaunchedEffect(error) {
            val result =
                snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = recovery?.label,
                    duration = snackbarDuration(error, hasAction = recovery != null),
                )
            removeFailure = null
            if (result == SnackbarResult.ActionPerformed) recovery?.onClick?.invoke()
        }
    }

    // Back exits multi-select before it leaves the screen: the selection is a mode, and a mode the
    // system back button cannot cancel is a mode people get stuck in.
    PlazaBackHandler(enabled = state.inSelection, onBack = onClearSelection)
    PlazaBackHandler(
        enabled = !state.inSelection && state.isSearching,
        onBack = { onSearching(false) },
    )

    val appBarState = rememberOneHandAppBarState()
    // The pullable bar is the plain state's alone. Multi-select and 搜索 are modes with a job in
    // hand — one has a toolbar of its own, the other has the keyboard up and wants every row it can
    // get — and both keep the ordinary 64dp bar. The connection is attached on the same condition,
    // because a bar that is not on screen must not go on eating the list's first 200dp of scroll.
    val oneHanded = !state.inSelection && !state.isSearching
    val showDownloadAllFab = !state.inSelection && state.offlineAvailable && state.pendingDownloadCount > 0
    ReportOverlayBottomClearance(if (showDownloadAllFab) FabOverlayBottomClearance else 0.dp)
    Scaffold(
        modifier = modifier.then(if (oneHanded) Modifier.nestedScroll(appBarState.nestedScrollConnection) else Modifier),
        snackbarHost = { PlazaSnackbarHost(snackbarHostState) },
        topBar = {
            if (state.inSelection) {
                SelectionTopBar(
                    count = state.selection?.size ?: 0,
                    allSelected = state.allVisibleSelected,
                    onClose = onClearSelection,
                    onSelectAll = onToggleSelectAll,
                )
            } else {
                BookmarksTopBar(
                    state = state,
                    appBarState = appBarState,
                    onBack = onBack,
                    onSearching = onSearching,
                    onQuery = onQuery,
                    onSort = onSort,
                    onEnterSelection = onEnterSelection,
                    onManage = { managing = true },
                )
            }
        },
        floatingActionButton = {
            if (showDownloadAllFab) {
                PlazaExtendedFab(
                    text = stringResource(Res.string.bookmarks_download_all, state.pendingDownloadCount),
                    icon = PlazaIcons.DownloadForOffline,
                    nativeSymbol = "arrow.down.circle",
                    onClick = onDownloadPending,
                )
            }
        },
        // At the end, where 8e puts it and where the thumb already is; the list's bottom padding
        // keeps the last row's download column clear of it.
        floatingActionButtonPosition = FabPosition.End,
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            // The centred column every page with a big title lays its content in, so on a tablet
            // the title heads this list rather than sitting a few hundred dp in from it.
            Column(Modifier.fillMaxSize().readableWidth()) {
                if (!state.inSelection) {
                    BookmarkFilterRow(state = state, onFilter = onFilter)
                    // Not while a selection is up: that mode has its own toolbar and its own bar, and
                    // the strip is about a list the reader is reading rather than one they are acting on.
                    state.error?.takeIf { state.isStale }?.let { error ->
                        BookmarkLoadError(
                            error = error,
                            message = stringResource(Res.string.bookmarks_stale, error.shortMessage()),
                            onRetry = onRetry,
                            onSignIn = onSignIn,
                            onVerify = onVerify,
                            onOpenBrowser = onOpenBrowser,
                            webPageUrl = webPageUrl,
                            modifier = Modifier.padding(horizontal = LayerPageGutter).padding(bottom = Spacing.sm),
                        )
                    }
                }
                val pressHaptics = rememberPlatformHaptics()
                AdaptivePullToRefreshBox(
                    isRefreshing = state.isSyncing,
                    indicator = {},
                    onRefresh = {
                        pressHaptics.refreshTriggered()
                        onRetry()
                    },
                    enabled = !state.inSelection && !state.isSyncing && !state.isAppending,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    BookmarkList(
                        state = state,
                        onPostClick = onPostClick,
                        onOpenBrowser = onOpenBrowser,
                        webPageUrl = webPageUrl,
                        onRetry = onRetry,
                        onLoadMore = onLoadMore,
                        onStartSelection = { postId ->
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onStartSelection(postId)
                        },
                        onToggleSelection = onToggleSelection,
                        onRowOfflineAction = onRowOfflineAction,
                        onSignIn = onSignIn,
                        onVerify = onVerify,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            if (state.inSelection) {
                SelectionToolbar(
                    selectedCount = state.selection?.size ?: 0,
                    alreadyOfflineCount =
                    state.selected.count {
                        it.offline is OfflineState.Downloaded || it.offline is OfflineState.Stale
                    },
                    estimateBytes = state.selectionEstimateBytes,
                    offlineAvailable = state.offlineAvailable,
                    onDownload = onDownloadSelected,
                    onRemove = removeSelected,
                    modifier = Modifier.align(Alignment.BottomCenter).readableWidth(),
                )
            }
        }
    }

    if (managing) {
        OfflineManageSheet(
            usage = state.usage,
            settings = state.offlineSettings,
            onSettingsChange = onOfflineSettings,
            onClear = onClearOffline,
            onDismiss = { managing = false },
        )
    }
}

@Composable
private fun BookmarkList(
    state: BookmarksUiState,
    onPostClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    webPageUrl: String,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onStartSelection: (Long) -> Unit,
    onToggleSelection: (Long) -> Unit,
    onRowOfflineAction: (BookmarkEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = state.visible
    val listState = rememberLazyListState()
    val footerKey = visible.lastOrNull()?.takeIf { state.canAutoLoadMore && !state.inSelection }?.let { "after-${it.postId}" }
    if (footerKey != null && !state.isSyncing && !state.isAppending && state.appendError == null) {
        LaunchedEffect(listState, footerKey) {
            snapshotFlow {
                listState.canScrollBackward && listState.layoutInfo.visibleItemsInfo.any { it.key == footerKey }
            }.first { it }
            onLoadMore()
        }
    }
    when {
        state.isLoading -> LoadingState(modifier)

        state.error != null && state.entries.isEmpty() ->
            SiteErrorState(
                error = state.error,
                onRetry = onRetry,
                onOpenBrowser = { onOpenBrowser(state.error.webViewUrl(webPageUrl)) },
                onSignIn = onSignIn,
                onVerify = onVerify,
                readablePageUrl = webPageUrl,
                modifier = modifier,
            )

        visible.isEmpty() ->
            StatusView(
                icon = PlazaIcons.Bookmark,
                shape = StatusShapes.Empty,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                iconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                title = stringResource(state.emptyTitleRes),
                description = stringResource(state.emptyBodyRes),
                modifier = modifier,
            )

        else ->
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                state = listState,
                flingBehavior = rememberReadingFlingBehavior(),
                // Room under the last row for whichever thing is floating over it. Both are about
                // the same height, so one number covers the list in either mode.
                contentPadding = PaddingValues(start = LayerPageGutter, end = LayerPageGutter, bottom = FLOATING_CLEARANCE),
            ) {
                // Keep a reader at the top when the fresh first page puts new bookmarks above the cached head.
                // Further down, anchor to the thread being read.
                itemsIndexed(visible, key = { index, entry -> if (index == 0) "head" else entry.postId }) { index, entry ->
                    BookmarkRow(
                        entry = entry,
                        offlineAvailable = state.offlineAvailable,
                        selected = state.selection?.contains(entry.postId),
                        first = index == 0,
                        last = index == visible.lastIndex,
                        onClick = {
                            if (state.inSelection) onToggleSelection(entry.postId) else onPostClick(entry.postId)
                        },
                        onLongClick = {
                            if (state.inSelection) onToggleSelection(entry.postId) else onStartSelection(entry.postId)
                        },
                        onOfflineAction = { onRowOfflineAction(entry) },
                        modifier = Modifier.animateItem(),
                    )
                }
                if (footerKey != null) {
                    item(key = footerKey) {
                        when {
                            state.appendError != null -> BookmarkLoadError(
                                error = state.appendError,
                                message = state.appendError.shortMessage(),
                                onRetry = onLoadMore,
                                onSignIn = onSignIn,
                                onVerify = onVerify,
                                onOpenBrowser = onOpenBrowser,
                                webPageUrl = webPageUrl,
                            )

                            state.isAppending -> AppendSpinner()

                            !listState.canScrollBackward -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TextButton(onClick = onLoadMore, enabled = !state.isSyncing) {
                                    Text(stringResource(Res.string.bookmarks_load_more))
                                }
                            }

                            else -> Spacer(Modifier.height(1.dp))
                        }
                    }
                }
            }
    }
}

/** 64dp of toolbar plus its 16dp inset, rounded up so the last row clears the FAB too. */
private val FLOATING_CLEARANCE = 96.dp

internal fun bookmarkSortMenuActions(
    current: BookmarkSort,
    labelFor: (BookmarkSort) -> String,
    onSort: (BookmarkSort) -> Unit,
): List<GlassMenuAction> =
    BookmarkSort.entries.map { sort ->
        GlassMenuAction(
            label = labelFor(sort),
            onClick = { onSort(sort) },
            selected = sort == current,
        )
    }

@Composable
internal fun bookmarksTopBarActions(
    sort: BookmarkSort,
    hasEntries: Boolean,
    offlineAvailable: Boolean,
    onSearch: () -> Unit,
    onSort: (BookmarkSort) -> Unit,
    onEnterSelection: () -> Unit,
    onManage: () -> Unit,
): List<TopBarAction> {
    val searchLabel = stringResource(Res.string.bookmarks_search)
    val sortLabel = stringResource(Res.string.action_sort)
    val sortLabels = BookmarkSort.entries.associateWith { stringResource(it.labelRes) }
    val selectLabel = stringResource(Res.string.bookmarks_select_action)
    val manageLabel = stringResource(Res.string.offline_manage)
    return buildList {
        add(
            TopBarAction(
                glass = GlassAction(
                    label = searchLabel,
                    onClick = onSearch,
                    symbol = "magnifyingglass",
                ),
                compose = {
                    IconButton(onClick = onSearch) {
                        PlazaIcon(
                            Icons.Default.Search,
                            contentDescription = searchLabel,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            ),
        )
        // In the bar with the other two ways of narrowing the list, as 8e has it, rather than
        // pinned to the end of the chip row, where it cost the chips their last few dp.
        add(
            TopBarAction(
                glass = GlassAction(
                    label = sortLabel,
                    onClick = {},
                    symbol = "arrow.up.arrow.down",
                    menu = bookmarkSortMenuActions(sort, sortLabels::getValue, onSort),
                ),
                compose = { SortMenu(current = sort, onSort = onSort) },
            ),
        )
        if (hasEntries) {
            add(
                TopBarAction(
                    glass = GlassAction(
                        label = selectLabel,
                        onClick = onEnterSelection,
                        symbol = "checklist",
                    ),
                    compose = {
                        IconButton(onClick = onEnterSelection) {
                            PlazaIcon(
                                imageVector = PlazaIcons.Checklist,
                                contentDescription = selectLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                ),
            )
        }
        if (offlineAvailable) {
            // Straight to 离线管理 rather than a ⋮ that opens onto a menu of one. The overflow
            // was there when the board put 排序 in it too; 排序 has its own control beside the
            // filter chips, so what was left was a tap to reveal a single item.
            add(
                TopBarAction(
                    glass = GlassAction(
                        label = manageLabel,
                        onClick = onManage,
                        symbol = "checkmark.icloud",
                    ),
                    compose = {
                        IconButton(onClick = onManage) {
                            PlazaIcon(
                                imageVector = PlazaIcons.CloudDone,
                                contentDescription = manageLabel,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarksTopBar(
    state: BookmarksUiState,
    appBarState: OneHandAppBarState,
    onBack: () -> Unit,
    onSearching: (Boolean) -> Unit,
    onQuery: (String) -> Unit,
    onSort: (BookmarkSort) -> Unit,
    onEnterSelection: () -> Unit,
    onManage: () -> Unit,
) {
    if (state.isSearching) {
        // A plain bar for as long as the box is open: [OneHandTopAppBar] takes a title string rather
        // than a slot, and a search field belongs in a bar that is not also a pull target.
        ReadableTopBar { barInsets ->
            TopAppBar(
                windowInsets = barInsets,
                title = { BookmarkSearchField(query = state.query.orEmpty(), onQuery = onQuery) },
                navigationIcon = {
                    IconButton(onClick = { onSearching(false) }) {
                        PlazaIcon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(Res.string.action_close),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = LocalPlazaLayers.current.page),
            )
        }
        return
    }
    AdaptiveTopBar(
        title = stringResource(Res.string.bookmarks_title),
        state = appBarState,
        onBack = onBack,
        subtitle = state.usage.takeIf { state.offlineAvailable && it.posts > 0 }?.let {
            stringResource(Res.string.offline_status, it.posts, formatBytes(it.totalBytes))
        },
        actions = bookmarksTopBarActions(
            sort = state.sort,
            hasEntries = state.entries.isNotEmpty(),
            offlineAvailable = state.offlineAvailable,
            onSearch = { onSearching(true) },
            onSort = onSort,
            onEnterSelection = onEnterSelection,
            onManage = onManage,
        ),
    )
}

/** Searches the titles and authors of the bookmarks cached on this device. */
@Composable
private fun BookmarkSearchField(
    query: String,
    onQuery: (String) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    TextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.bookmarks_search_hint)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) {
                    PlazaIcon(
                        Icons.Default.Close,
                        contentDescription = stringResource(Res.string.bookmarks_search_clear),
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors =
        TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

/** ⇅ — three orderings of a list that is entirely in memory. See [BookmarkSort]. */
@Composable
private fun SortMenu(
    current: BookmarkSort,
    onSort: (BookmarkSort) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(Sizes.minTouchTarget)) {
            PlazaIcon(
                imageVector = PlazaIcons.Sort,
                contentDescription = stringResource(Res.string.action_sort),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            BookmarkSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(stringResource(sort.labelRes)) },
                    leadingIcon = { RadioButton(selected = sort == current, onClick = null) },
                    onClick = {
                        expanded = false
                        onSort(sort)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    count: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
) {
    ReadableTopBar { barInsets ->
        TopAppBar(
            windowInsets = barInsets,
            title = {
                Text(
                    text = stringResource(Res.string.bookmarks_selected, count),
                    style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontFeatureSettings = TABULAR_FIGURES,
                    ),
                )
            },
            navigationIcon = {
                IconButton(onClick = onClose) {
                    PlazaIcon(
                        Icons.Default.Close,
                        contentDescription = stringResource(Res.string.bookmarks_exit_selection),
                    )
                }
            },
            actions = {
                TextButton(onClick = onSelectAll) {
                    Text(
                        // The control is one button doing two things, so it says which one it is about
                        // to do — 全选 on a bar that already says 已选 6 项 out of 6 is a button with no
                        // visible effect.
                        text =
                        stringResource(
                            if (allSelected) Res.string.bookmarks_select_none else Res.string.bookmarks_select_all,
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            },
            // Tinted rather than the page the plain bar sits flush with: the mode has to be visible from
            // the top of the screen, not only from the checkboxes halfway down it.
            colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
        )
    }
}

private val BookmarkSort.labelRes: StringResource
    get() =
        when (this) {
            BookmarkSort.SITE -> Res.string.bookmarks_sort_site
            BookmarkSort.REPLIES -> Res.string.bookmarks_sort_replies
            BookmarkSort.PENDING_FIRST -> Res.string.bookmarks_sort_pending
        }

private val BookmarksUiState.emptyTitleRes: StringResource
    get() =
        when {
            isSearching -> Res.string.bookmarks_empty_search_title
            filter != BookmarkFilter.ALL -> Res.string.bookmarks_empty_filter_title
            else -> Res.string.bookmarks_empty_title
        }

private val BookmarksUiState.emptyBodyRes: StringResource
    get() =
        when {
            isSearching -> Res.string.bookmarks_empty_search_body
            filter != BookmarkFilter.ALL -> Res.string.bookmarks_empty_filter_body
            else -> Res.string.bookmarks_empty_body
        }

// -------------------------------------------------------------------------------------------------
// Previews
//
// The three boards of i1, in both themes. They pass `offlineAvailable = true` and a hand-built set of
// download states because the shipped `OfflineLibrary` reports neither — these are the only place the
// five states can be seen side by side until the engine lands, which is exactly what they are for.
// -------------------------------------------------------------------------------------------------

private fun previewEntries() =
    listOf(
        BookmarkEntry(
            postId = 1,
            title = "iLatency公测，一个新的社区内Ping站，邀你共建",
            categoryTitle = "Dev",
            categorySlug = "dev",
            authorName = "酒神",
            commentCount = 340,
            createdAtText = "28分钟前",
            offline = OfflineState.Downloaded(bytes = 2_936_012),
        ),
        BookmarkEntry(
            postId = 2,
            title = "小鸡救砖与流媒体解锁思路合集（长期更新）",
            categoryTitle = "技术",
            categorySlug = "tech",
            authorName = "测速菌",
            commentCount = 128,
            createdAtText = "昨天",
            offline = OfflineState.Downloading(progress = 0.62f),
        ),
        BookmarkEntry(
            postId = 3,
            title = "移动说回馈老用户，十一年宽带合约，一次性交3年宽带费",
            categoryTitle = "日常",
            categorySlug = "daily",
            authorName = "宝宝困困",
            commentCount = 53,
            createdAtText = "上周",
            offline = OfflineState.Stale(behindReplies = 3, bytes = 1_782_579),
        ),
        BookmarkEntry(
            postId = 4,
            title = "黑五预热：各家年付小鸡汇总帖",
            categoryTitle = "交易",
            categorySlug = "trade",
            authorName = "demain",
            commentCount = 76,
            createdAtText = "3天前",
            offline = OfflineState.NotDownloaded,
        ),
        BookmarkEntry(
            postId = 5,
            title = "Debian 13 上用 nftables 做端口转发的坑",
            categoryTitle = "技术",
            categorySlug = "tech",
            authorName = "nssk",
            commentCount = 41,
            createdAtText = "上周",
            offline = OfflineState.Failed(OfflineFailure.OutOfSpace),
        ),
        BookmarkEntry(
            postId = 6,
            title = "求一个批量测延迟的脚本，最好能出 markdown 表格",
            categoryTitle = "技术",
            categorySlug = "tech",
            authorName = "咕咕咕",
            commentCount = 17,
            createdAtText = "上周",
            offline = OfflineState.NotDownloaded,
        ),
    )

private fun previewState(selection: Set<Long>? = null) =
    BookmarksUiState(
        entries = previewEntries(),
        isSyncing = false,
        selection = selection,
        selectionEstimateBytes = if (selection == null) null else 4_823_449,
        offlineAvailable = true,
        usage =
        OfflineUsage(
            posts = 5,
            textBytes = 2_202_009,
            imageBytes = 10_800_332,
            freeBytes = 3_435_973_836,
        ),
    )

@Composable
private fun BookmarksPreviewHost(
    darkTheme: Boolean,
    state: BookmarksUiState,
) {
    PlazaTheme(darkTheme = darkTheme) {
        BookmarksScreen(
            state = state,
            onBack = {},
            onPostClick = {},
            onOpenBrowser = {},
            webPageUrl = "",
            onRetry = {},
            onLoadMore = {},
            onSignIn = {},
            onVerify = {},
            onFilter = {},
            onSort = {},
            onSearching = {},
            onQuery = {},
            onStartSelection = {},
            onEnterSelection = {},
            onToggleSelection = {},
            onToggleSelectAll = {},
            onClearSelection = {},
            onRemoveSelected = {},
            onRestore = {},
            onDownloadSelected = {},
            onDownloadPending = {},
            onRowOfflineAction = {},
            onOfflineSettings = {},
            onClearOffline = {},
        )
    }
}

@Preview(name = "i1 收藏", widthDp = 360, heightDp = 800)
@Composable
private fun BookmarksPreview() = BookmarksPreviewHost(darkTheme = false, state = previewState())

@Preview(name = "i1 收藏 · Dark", widthDp = 360, heightDp = 800)
@Composable
private fun BookmarksDarkPreview() = BookmarksPreviewHost(darkTheme = true, state = previewState())

@Preview(name = "i1 收藏 · 多选", widthDp = 360, heightDp = 800)
@Composable
private fun BookmarksSelectionPreview() =
    BookmarksPreviewHost(darkTheme = false, state = previewState(selection = setOf(1L, 3L, 4L)))

@Preview(name = "i1 收藏 · 多选 · Dark", widthDp = 360, heightDp = 800)
@Composable
private fun BookmarksSelectionDarkPreview() =
    BookmarksPreviewHost(darkTheme = true, state = previewState(selection = setOf(1L, 3L, 4L)))

/** The library-unavailable form: the list, its filter and multi-select, and nothing about offline. */
@Preview(name = "i1 收藏 · 无离线引擎", widthDp = 360, heightDp = 800)
@Composable
private fun BookmarksWithoutOfflinePreview() =
    BookmarksPreviewHost(
        darkTheme = false,
        state =
        previewState().copy(
            offlineAvailable = false,
            entries = previewEntries().map { it.copy(offline = OfflineState.NotDownloaded) },
        ),
    )
