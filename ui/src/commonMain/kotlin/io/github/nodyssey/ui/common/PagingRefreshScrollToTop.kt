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

/**
 * Coordinates an explicit user-triggered refresh on a keyed Paging [LazyListState] so newly
 * prepended items actually surface at the top of the viewport.
 *
 * `LazyColumn` records `lastKnownFirstItemKey` on every measure pass — even when the list is
 * already resting at `(0, 0)` — and re-anchors to that key whenever the dataset changes. When a
 * feed refreshes and new posts arrive ahead of the former top post, the viewport shifts down to
 * keep the old top post pinned and leaves the new posts hidden above the fold.
 *
 * Calling `scrollToItem(0)` inside `onRefresh` does not help because the network reload is
 * asynchronous: the next measure pass on the stale list writes the old key straight back before
 * Room emits the replacement page. Waiting only on `loadState.refresh` also races with Room's
 * `InvalidationTracker`, which can emit the new `PagingSource` snapshot a frame after
 * `RemoteMediator` reports `NotLoading`.
 *
 * Watching `posts.itemSnapshotList` by reference (`!==`) solves both: Room's refresh transaction
 * and Paging invalidations always publish a fresh [ItemSnapshotList] instance (even when no new
 * posts arrived), and calling [LazyListState.requestScrollToItem] in a [SideEffect] clears
 * `lastKnownFirstItemKey` before `LazyColumn` measures that very frame — avoiding a one-frame
 * jump while leaving read-mark invalidations, tab restores and appends untouched.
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

    SideEffect {
        if (externalRefreshRequest != coordinator.handledExternalRequest) {
            coordinator.handledExternalRequest = externalRefreshRequest
            coordinator.arm(
                snapshotBefore = coordinator.lastObservedSnapshot,
                errorBeforeRefresh = refreshState.refreshError,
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
            coordinator.arm(
                snapshotBefore = posts.itemSnapshotList,
                errorBeforeRefresh = posts.loadState.refreshError,
            )
            posts.refresh()
        }
    }
}

private class PagingRefreshTopCoordinator(
    initialSnapshot: ItemSnapshotList<*>,
    initialExternalRequest: Int,
) {
    var lastObservedSnapshot: ItemSnapshotList<*> = initialSnapshot
    var handledExternalRequest: Int = initialExternalRequest
    private var pending: PendingRefresh? = null

    fun arm(
        snapshotBefore: ItemSnapshotList<*>,
        errorBeforeRefresh: Throwable?,
    ) {
        pending = PendingRefresh(snapshotBefore = snapshotBefore, errorBeforeRefresh = errorBeforeRefresh)
    }

    fun cancel() {
        pending = null
    }

    fun onCompositionApplied(
        currentSnapshot: ItemSnapshotList<*>,
        loadStates: CombinedLoadStates,
        scrolledAwayByUser: Boolean,
        onSnapToTop: () -> Unit,
    ) {
        val active = pending
        if (active != null) {
            val currentError = loadStates.refreshError
            if (currentError == null) {
                active.sawNonError = true
            }
            val failedNow =
                currentError != null &&
                    (active.sawNonError || currentError !== active.errorBeforeRefresh)
            when {
                failedNow || scrolledAwayByUser -> pending = null

                else -> {
                    if (currentSnapshot !== active.lastSnappedSnapshot) {
                        active.lastSnappedSnapshot = currentSnapshot
                        onSnapToTop()
                    }
                    if (loadStates.isRefreshIdle && currentSnapshot !== active.snapshotBefore) {
                        pending = null
                    }
                }
            }
        }
        lastObservedSnapshot = currentSnapshot
    }
}

private class PendingRefresh(
    val snapshotBefore: ItemSnapshotList<*>,
    val errorBeforeRefresh: Throwable?,
) {
    var lastSnappedSnapshot: ItemSnapshotList<*> = snapshotBefore
    var sawNonError: Boolean = errorBeforeRefresh == null
}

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
