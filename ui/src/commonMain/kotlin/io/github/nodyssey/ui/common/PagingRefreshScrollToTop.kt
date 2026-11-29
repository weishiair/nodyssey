package io.github.nodyssey.ui.common

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.paging.CombinedLoadStates
import androidx.paging.ItemSnapshotList
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Coordinates an explicit user-triggered refresh on a keyed Paging [LazyListState] so newly
 * prepended items actually surface at the top of the viewport.
 *
 * `LazyColumn` records `lastKnownFirstItemKey` on every measure pass — even when the list is
 * already resting at `(0, 0)` — and re-anchors to that key whenever the dataset changes. When a
 * feed refreshes and new posts arrive ahead of the former top post, the viewport shifts down to
 * keep the old top post pinned and leaves the new posts hidden above the fold.
 *
 * Calling `scrollToItem(0)` inside `onRefresh` does not help because the reload is asynchronous:
 * the next measure pass on the stale list writes the old key straight back before the replacement
 * page lands. Equally, waiting solely for `itemSnapshotList !== snapshotBefore` has two subtle
 * hazards with Room + `RemoteMediator`:
 *
 * 1. A local cache write (shared `posts` table update, read mark, or pre-mediator `source.refresh`)
 *    can publish a new snapshot before `mediator.refresh` finishes and before Room's
 *    `InvalidationTracker` emits the freshly fetched page, clearing the guard too early.
 * 2. `LazyPagingItems.itemSnapshotList` uses `structuralEqualityPolicy()`, so a refresh whose
 *    content is identical never swaps the snapshot reference; a guard waiting indefinitely for a
 *    new reference would leak into the next `APPEND` and yank pagination back to row 0.
 *
 * The three-phase state machine below (`AWAITING_START` → `LOADING` → `SETTLING_MEDIATOR`) tracks
 * mediator vs. source refresh states explicitly, snaps via [LazyListState.requestScrollToItem] in
 * a [SideEffect] before `LazyColumn` measures that frame, ignores/cancels on append loads, and
 * bounds post-mediator settling so identical refreshes always clear cleanly.
 */
@Composable
internal fun rememberPagingRefreshScrollToTop(
    posts: LazyPagingItems<*>,
    listState: LazyListState,
    externalRefreshRequest: Int = 0,
): () -> Unit {
    val refreshState = posts.loadState
    val currentSnapshot = posts.itemSnapshotList
    val coordinator =
        remember(posts, listState) {
            PagingRefreshTopCoordinator(
                initialSnapshot = currentSnapshot,
                initialExternalRequest = externalRefreshRequest,
            )
        }
    var userDragging by remember(listState) { mutableStateOf(false) }

    LaunchedEffect(listState) {
        var activeDrags = 0
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    activeDrags++
                    userDragging = true
                }

                is DragInteraction.Stop,
                is DragInteraction.Cancel,
                -> {
                    activeDrags = (activeDrags - 1).coerceAtLeast(0)
                    userDragging = activeDrags > 0
                }
            }
        }
    }

    // Cancel a pending snap if the reader manually drags away from the top while waiting on the
    // network; programmatic `animateScrollToItem(0)` produces no DragInteraction and is kept intact.
    LaunchedEffect(listState, coordinator) {
        snapshotFlow {
            userDragging && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        }.collect { scrolledAwayByUser ->
            if (scrolledAwayByUser) coordinator.cancel()
        }
    }

    // Bounds both the pre-loading grace period and the post-mediator Room invalidation window so
    // an identical-content refresh (whose ItemSnapshotList stays structurally equal) or a no-op
    // refresh can never linger and hijack a later pagination append.
    LaunchedEffect(coordinator) {
        coordinator.timeoutRequests.collectLatest { request ->
            if (request == null) return@collectLatest
            delay(request.delayMillis)
            coordinator.expire(request.token)
        }
    }

    SideEffect {
        if (externalRefreshRequest != coordinator.handledExternalRequest) {
            coordinator.handledExternalRequest = externalRefreshRequest
            coordinator.arm(
                snapshotBefore = coordinator.lastObservedSnapshot,
                errorBeforeRefresh = refreshState.refreshError,
                hasMediator = refreshState.mediator != null,
            )
        }
        coordinator.onCompositionApplied(
            currentSnapshot = currentSnapshot,
            loadStates = refreshState,
            scrolledAwayByUser =
            userDragging && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0),
            onSnapToTop = { listState.requestScrollToItem(0, 0) },
        )
    }

    return remember(posts, coordinator) {
        {
            val loadStates = posts.loadState
            coordinator.arm(
                snapshotBefore = posts.itemSnapshotList,
                errorBeforeRefresh = loadStates.refreshError,
                hasMediator = loadStates.mediator != null,
            )
            posts.refresh()
        }
    }
}

internal data class PendingRefreshTimeout(
    val token: Int,
    val delayMillis: Long,
)

internal class PagingRefreshTopCoordinator(
    initialSnapshot: ItemSnapshotList<*>,
    initialExternalRequest: Int = 0,
) {
    var lastObservedSnapshot: ItemSnapshotList<*> = initialSnapshot
        private set
    var handledExternalRequest: Int = initialExternalRequest
    private var nextToken: Int = 0
    private var pending: PendingRefresh? = null
    private val _timeoutRequests = MutableStateFlow<PendingRefreshTimeout?>(null)
    val timeoutRequests: StateFlow<PendingRefreshTimeout?> = _timeoutRequests.asStateFlow()

    val isPending: Boolean
        get() = pending != null

    fun arm(
        snapshotBefore: ItemSnapshotList<*>,
        errorBeforeRefresh: Throwable?,
        hasMediator: Boolean,
    ) {
        val token = ++nextToken
        pending =
            PendingRefresh(
                token = token,
                snapshotBefore = snapshotBefore,
                errorBeforeRefresh = errorBeforeRefresh,
                hasMediator = hasMediator,
            )
        _timeoutRequests.value = PendingRefreshTimeout(token, AWAITING_START_TIMEOUT_MILLIS)
    }

    fun cancel() {
        clearPending()
    }

    fun expire(token: Int) {
        if (pending?.token == token) {
            clearPending()
        }
    }

    fun onCompositionApplied(
        currentSnapshot: ItemSnapshotList<*>,
        loadStates: CombinedLoadStates,
        scrolledAwayByUser: Boolean,
        onSnapToTop: () -> Unit,
    ) {
        val active = pending
        if (active != null) {
            if (loadStates.mediator != null) {
                active.hasMediator = true
            }
            val currentError = loadStates.refreshError
            if (currentError == null) {
                active.sawNonError = true
            }
            val failedNow =
                currentError != null &&
                    (active.sawNonError || currentError !== active.errorBeforeRefresh)
            if (failedNow || scrolledAwayByUser) {
                clearPending()
            } else {
                advancePending(active, currentSnapshot, loadStates, onSnapToTop)
            }
        }
        lastObservedSnapshot = currentSnapshot
    }

    private fun advancePending(
        active: PendingRefresh,
        currentSnapshot: ItemSnapshotList<*>,
        loadStates: CombinedLoadStates,
        onSnapToTop: () -> Unit,
    ) {
        when (active.phase) {
            RefreshPhase.AWAITING_START -> {
                when {
                    loadStates.isRefreshLoading -> {
                        active.phase = RefreshPhase.LOADING
                        active.sawMediatorLoading = active.sawMediatorLoading || loadStates.isMediatorRefreshLoading
                        _timeoutRequests.value = null
                        snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = false, onSnapToTop)
                    }

                    loadStates.isAppendOrPrependLoading -> clearPending()

                    !active.hasMediator && loadStates.isRefreshIdle && currentSnapshot !== active.snapshotBefore -> {
                        // Fast synchronous source-only refresh completed within a single frame.
                        snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = true, onSnapToTop)
                        clearPending()
                    }

                    active.hasMediator && currentSnapshot !== active.lastSnappedSnapshot -> {
                        // Local cache updated before `mediator.refresh` entered Loading. Keep the
                        // guard armed for the actual mediator refresh instead of clearing early.
                        snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = true, onSnapToTop)
                    }
                }
            }

            RefreshPhase.LOADING -> {
                if (loadStates.isMediatorRefreshLoading) {
                    active.sawMediatorLoading = true
                }
                if (currentSnapshot !== active.lastSnappedSnapshot) {
                    snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = false, onSnapToTop)
                }
                if (loadStates.isRefreshIdle) {
                    when {
                        !active.hasMediator -> {
                            // Source-only refresh settled (including identical content); done.
                            clearPending()
                        }

                        !active.sawMediatorLoading -> {
                            // Only a local cache `source.refresh` ran before `mediator.refresh`
                            // started; return to awaiting the real mediator refresh.
                            active.phase = RefreshPhase.AWAITING_START
                            _timeoutRequests.value = PendingRefreshTimeout(active.token, AWAITING_START_TIMEOUT_MILLIS)
                        }

                        else -> {
                            // `mediator.refresh` completed; hold briefly so Room's asynchronous
                            // `InvalidationTracker` reload can still snap even if an unrelated
                            // cache write had already changed the snapshot during Loading.
                            active.phase = RefreshPhase.SETTLING_MEDIATOR
                            active.snapshotAtMediatorIdle = currentSnapshot
                            active.sawSourceLoadingInSettling = false
                            _timeoutRequests.value = PendingRefreshTimeout(active.token, MEDIATOR_SETTLE_TIMEOUT_MILLIS)
                        }
                    }
                }
            }

            RefreshPhase.SETTLING_MEDIATOR -> {
                when {
                    loadStates.isAppendOrPrependLoading -> clearPending()

                    loadStates.isMediatorRefreshLoading -> {
                        active.phase = RefreshPhase.LOADING
                        active.sawMediatorLoading = true
                        _timeoutRequests.value = null
                    }

                    loadStates.isSourceRefreshLoading -> {
                        active.sawSourceLoadingInSettling = true
                        _timeoutRequests.value = null
                        snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = false, onSnapToTop)
                    }

                    loadStates.isRefreshIdle -> {
                        if (currentSnapshot !== active.snapshotAtMediatorIdle) {
                            snapIfSnapshotChanged(active, currentSnapshot, ignoreTailAppend = true, onSnapToTop)
                            clearPending()
                        } else if (active.sawSourceLoadingInSettling) {
                            // Post-mediator `source.refresh` ran and returned structurally equal
                            // rows; clear immediately without waiting on the settle timeout.
                            clearPending()
                        }
                    }
                }
            }
        }
    }

    private fun snapIfSnapshotChanged(
        active: PendingRefresh,
        currentSnapshot: ItemSnapshotList<*>,
        ignoreTailAppend: Boolean,
        onSnapToTop: () -> Unit,
    ) {
        val previous = active.lastSnappedSnapshot
        if (currentSnapshot === previous) return
        active.lastSnappedSnapshot = currentSnapshot
        if (!ignoreTailAppend || !isTailAppendSnapshot(previous, currentSnapshot)) {
            onSnapToTop()
        }
    }

    private fun clearPending() {
        pending = null
        _timeoutRequests.value = null
    }

    companion object {
        internal const val AWAITING_START_TIMEOUT_MILLIS = 1_500L
        internal const val MEDIATOR_SETTLE_TIMEOUT_MILLIS = 500L
    }
}

private enum class RefreshPhase {
    AWAITING_START,
    LOADING,
    SETTLING_MEDIATOR,
}

private class PendingRefresh(
    val token: Int,
    val snapshotBefore: ItemSnapshotList<*>,
    val errorBeforeRefresh: Throwable?,
    var hasMediator: Boolean,
) {
    var phase: RefreshPhase = RefreshPhase.AWAITING_START
    var lastSnappedSnapshot: ItemSnapshotList<*> = snapshotBefore
    var snapshotAtMediatorIdle: ItemSnapshotList<*>? = null
    var sawNonError: Boolean = errorBeforeRefresh == null
    var sawMediatorLoading: Boolean = false
    var sawSourceLoadingInSettling: Boolean = false
}

private fun isTailAppendSnapshot(
    previous: ItemSnapshotList<*>,
    current: ItemSnapshotList<*>,
): Boolean {
    if (previous.isEmpty() || current.size <= previous.size) return false
    // Pagination appends preserve the head rows and grow the list at the tail, whereas a refresh
    // that inserts new posts near the top alters at least one leading row (even behind a pinned
    // announcement at index 0).
    val headCheckCount = minOf(previous.size, 3)
    for (index in 0 until headCheckCount) {
        if (previous[index] != current[index]) return false
    }
    return true
}

private val CombinedLoadStates.isRefreshLoading: Boolean
    get() =
        refresh is LoadState.Loading ||
            source.refresh is LoadState.Loading ||
            mediator?.refresh is LoadState.Loading

private val CombinedLoadStates.isMediatorRefreshLoading: Boolean
    get() = mediator?.refresh is LoadState.Loading

private val CombinedLoadStates.isSourceRefreshLoading: Boolean
    get() = source.refresh is LoadState.Loading

private val CombinedLoadStates.isRefreshIdle: Boolean
    get() =
        refresh is LoadState.NotLoading &&
            source.refresh is LoadState.NotLoading &&
            (mediator == null || mediator?.refresh is LoadState.NotLoading)

private val CombinedLoadStates.isAppendOrPrependLoading: Boolean
    get() =
        append is LoadState.Loading ||
            source.append is LoadState.Loading ||
            mediator?.append is LoadState.Loading ||
            prepend is LoadState.Loading ||
            source.prepend is LoadState.Loading ||
            mediator?.prepend is LoadState.Loading

private val CombinedLoadStates.refreshError: Throwable?
    get() =
        (refresh as? LoadState.Error)?.error
            ?: (mediator?.refresh as? LoadState.Error)?.error
            ?: (source.refresh as? LoadState.Error)?.error
