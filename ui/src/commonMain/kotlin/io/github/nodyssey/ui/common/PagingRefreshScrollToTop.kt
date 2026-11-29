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
 * page lands. Conversely, with Room + `RemoteMediator` + `enablePlaceholders = true`:
 *
 * 1. Local cache writes or pre-mediator `source.refresh` can arrive before `mediator.refresh`
 *    finishes, and Paging can immediately resume `append`/`prepend` as soon as `mediator.refresh`
 *    returns `Success` — before Room's `InvalidationTracker` emits the refreshed rows. Resumed
 *    pagination loading must therefore not cancel an active refresh guard.
 * 2. `LazyPagingItems.itemSnapshotList` uses `structuralEqualityPolicy()`, so an identical-content
 *    refresh keeps the old snapshot reference; fast pagination (placeholder materialization at the
 *    same total size, forward window shifts where `placeholdersBefore > 0`, or tail appends that
 *    also update metadata on leading rows via `upsertPosts`) must be recognized by [itemKey] and
 *    placeholder geometry rather than treated as a refresh head change.
 */
@Composable
internal fun <T : Any> rememberPagingRefreshScrollToTop(
    posts: LazyPagingItems<T>,
    listState: LazyListState,
    itemKey: (T) -> Any,
    externalRefreshRequest: Int = 0,
    cancelRefreshRequest: Int = 0,
): () -> Unit {
    val refreshState = posts.loadState
    val currentSnapshot = posts.itemSnapshotList
    val coordinator =
        remember(posts, listState) {
            PagingRefreshTopCoordinator(
                initialSnapshot = currentSnapshot,
                itemKey = itemKey,
                initialExternalRequest = externalRefreshRequest,
                initialCancelRequest = cancelRefreshRequest,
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
    // refresh can never linger indefinitely.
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
        if (cancelRefreshRequest != coordinator.handledCancelRequest) {
            coordinator.handledCancelRequest = cancelRefreshRequest
            coordinator.cancel()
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

internal class PagingRefreshTopCoordinator<T : Any>(
    initialSnapshot: ItemSnapshotList<T>,
    private val itemKey: (T) -> Any,
    initialExternalRequest: Int = 0,
    initialCancelRequest: Int = 0,
) {
    var lastObservedSnapshot: ItemSnapshotList<T> = initialSnapshot
        private set
    var handledExternalRequest: Int = initialExternalRequest
    var handledCancelRequest: Int = initialCancelRequest
    private var nextToken: Int = 0
    private var pending: PendingRefresh<T>? = null
    private val _timeoutRequests = MutableStateFlow<PendingRefreshTimeout?>(null)
    val timeoutRequests: StateFlow<PendingRefreshTimeout?> = _timeoutRequests.asStateFlow()

    val isPending: Boolean
        get() = pending != null

    fun arm(
        snapshotBefore: ItemSnapshotList<T>,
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
        currentSnapshot: ItemSnapshotList<T>,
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
        active: PendingRefresh<T>,
        currentSnapshot: ItemSnapshotList<T>,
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
                        snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
                    }

                    !active.hasMediator && loadStates.isRefreshIdle && currentSnapshot !== active.snapshotBefore -> {
                        // Fast synchronous source-only refresh completed within a single frame.
                        // Ignore an unrelated pagination snapshot that happened to land first.
                        val snapped = snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
                        if (snapped) {
                            clearPending()
                        } else {
                            active.snapshotBefore = currentSnapshot
                        }
                    }

                    active.hasMediator && currentSnapshot !== active.lastSnappedSnapshot -> {
                        // Local cache updated before `mediator.refresh` entered Loading. Keep the
                        // guard armed for the actual mediator refresh instead of clearing early.
                        snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
                    }
                }
            }

            RefreshPhase.LOADING -> {
                if (loadStates.isMediatorRefreshLoading) {
                    active.sawMediatorLoading = true
                }
                if (currentSnapshot !== active.lastSnappedSnapshot) {
                    snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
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
                            // cache write had already changed the snapshot during Loading, or if
                            // Paging immediately resumed `append`/`prepend` on completion.
                            active.phase = RefreshPhase.SETTLING_MEDIATOR
                            active.sawSourceLoadingInSettling = false
                            _timeoutRequests.value = PendingRefreshTimeout(active.token, MEDIATOR_SETTLE_TIMEOUT_MILLIS)
                        }
                    }
                }
            }

            RefreshPhase.SETTLING_MEDIATOR -> {
                when {
                    loadStates.isMediatorRefreshLoading -> {
                        active.phase = RefreshPhase.LOADING
                        active.sawMediatorLoading = true
                        _timeoutRequests.value = null
                    }

                    loadStates.isSourceRefreshLoading -> {
                        active.sawSourceLoadingInSettling = true
                        _timeoutRequests.value = null
                        snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
                    }

                    loadStates.isRefreshIdle -> {
                        if (currentSnapshot !== active.lastSnappedSnapshot) {
                            val snapped = snapIfRefreshSnapshot(active, currentSnapshot, onSnapToTop)
                            if (snapped) {
                                // Post-mediator refreshed head rows have landed; done.
                                clearPending()
                            } else if (active.sawSourceLoadingInSettling) {
                                clearPending()
                            }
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

    /**
     * Advances [PendingRefresh.lastSnappedSnapshot] and invokes [onSnapToTop] when [currentSnapshot]
     * represents a refreshed head rather than pagination (tail append, placeholder materialization,
     * or window shift). Returns true when [onSnapToTop] was invoked.
     */
    private fun snapIfRefreshSnapshot(
        active: PendingRefresh<T>,
        currentSnapshot: ItemSnapshotList<T>,
        onSnapToTop: () -> Unit,
    ): Boolean {
        val previous = active.lastSnappedSnapshot
        if (currentSnapshot === previous) return false
        active.lastSnappedSnapshot = currentSnapshot
        if (isPaginationSnapshot(previous, currentSnapshot, itemKey)) {
            return false
        }
        onSnapToTop()
        return true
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

private class PendingRefresh<T : Any>(
    val token: Int,
    var snapshotBefore: ItemSnapshotList<T>,
    val errorBeforeRefresh: Throwable?,
    var hasMediator: Boolean,
) {
    var phase: RefreshPhase = RefreshPhase.AWAITING_START
    var lastSnappedSnapshot: ItemSnapshotList<T> = snapshotBefore
    var sawNonError: Boolean = errorBeforeRefresh == null
    var sawMediatorLoading: Boolean = false
    var sawSourceLoadingInSettling: Boolean = false
}

private fun <T : Any> isPaginationSnapshot(
    previous: ItemSnapshotList<T>,
    current: ItemSnapshotList<T>,
    itemKey: (T) -> Any,
): Boolean {
    if (previous.isEmpty()) return false
    // 1. Forward window shift with placeholders enabled: index 0 became a `null` placeholder, so
    //    Paging is now windowed deeper into the feed rather than presenting a refreshed page-1 head.
    if (current.placeholdersBefore > 0) return true
    // 2. Backward placeholder materialization (`PREPEND` while scrolling back toward the top):
    //    total size is unchanged, `placeholdersBefore` shrank, and the former window-start item
    //    remained at its exact index and key.
    if (previous.placeholdersBefore > 0 &&
        current.placeholdersBefore < previous.placeholdersBefore &&
        current.size >= previous.size
    ) {
        val anchorIndex = previous.placeholdersBefore
        val prevAnchor = previous[anchorIndex]
        val currAnchor = current[anchorIndex]
        if (prevAnchor != null && currAnchor != null && itemKey(prevAnchor) == itemKey(currAnchor)) {
            return true
        }
    }
    // 3. Tail append or tail placeholder materialization: either the total row count or the loaded
    //    item count grew while the leading item keys at index 0..k stayed identical (tolerating
    //    mutable metadata updates like viewCount/commentCount from `upsertPosts` during APPEND).
    val grewAtTail =
        current.size > previous.size ||
            (current.size == previous.size && current.items.size > previous.items.size)
    if (!grewAtTail) return false
    val headCheckCount = minOf(previous.size, current.size, 3)
    for (index in 0 until headCheckCount) {
        val prevItem = previous[index] ?: return false
        val currItem = current[index] ?: return false
        if (itemKey(prevItem) != itemKey(currItem)) return false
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

private val CombinedLoadStates.refreshError: Throwable?
    get() =
        (refresh as? LoadState.Error)?.error
            ?: (mediator?.refresh as? LoadState.Error)?.error
            ?: (source.refresh as? LoadState.Error)?.error
