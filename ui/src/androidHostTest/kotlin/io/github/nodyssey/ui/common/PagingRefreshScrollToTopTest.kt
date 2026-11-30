package io.github.nodyssey.ui.common

import androidx.paging.CombinedLoadStates
import androidx.paging.ItemSnapshotList
import androidx.paging.LoadState
import androidx.paging.LoadStates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * State-machine tests for [PagingRefreshTopCoordinator], pinning refresh vs. pagination races:
 *
 * 1. Cache updates arriving before `mediator.refresh` finishes (before Loading or mid-Loading)
 *    must not disarm the guard before Room emits the post-mediator refreshed page.
 * 2. Paging resuming `append`/`prepend` on mediator completion (or an already running `append`
 *    when refresh starts) must not cancel the pending snap while waiting for Room's refreshed rows.
 * 3. Identical-content refreshes and fast pagination snapshots (tail appends with metadata updates
 *    from `upsertPosts`, same-size placeholder materialization, forward window shifts where
 *    `placeholdersBefore > 0`, and backward `PREPEND` materialization) must never yank the list
 *    back to row 0.
 */
class PagingRefreshScrollToTopTest {
    private val idle = LoadState.NotLoading(endOfPaginationReached = false)
    private val loading = LoadState.Loading

    private data class Row(
        val id: Long,
        val views: Int = 10,
    )

    private fun snapshot(
        vararg ids: Long,
        placeholdersBefore: Int = 0,
        placeholdersAfter: Int = 0,
    ): ItemSnapshotList<Row> =
        ItemSnapshotList(
            placeholdersBefore = placeholdersBefore,
            placeholdersAfter = placeholdersAfter,
            items = ids.map { Row(it) },
        )

    private fun rowSnapshot(
        items: List<Row>,
        placeholdersBefore: Int = 0,
        placeholdersAfter: Int = 0,
    ): ItemSnapshotList<Row> =
        ItemSnapshotList(
            placeholdersBefore = placeholdersBefore,
            placeholdersAfter = placeholdersAfter,
            items = items,
        )

    private fun states(
        sourceRefresh: LoadState = idle,
        sourcePrepend: LoadState = idle,
        sourceAppend: LoadState = idle,
        mediatorRefresh: LoadState? = null,
        mediatorPrepend: LoadState? = null,
        mediatorAppend: LoadState? = null,
    ): CombinedLoadStates {
        val source = LoadStates(refresh = sourceRefresh, prepend = sourcePrepend, append = sourceAppend)
        val mediator =
            if (mediatorRefresh != null || mediatorPrepend != null || mediatorAppend != null) {
                LoadStates(
                    refresh = mediatorRefresh ?: idle,
                    prepend = mediatorPrepend ?: idle,
                    append = mediatorAppend ?: idle,
                )
            } else {
                null
            }
        val combinedRefresh =
            when {
                mediator?.refresh is LoadState.Loading || source.refresh is LoadState.Loading -> loading
                mediator?.refresh is LoadState.Error -> mediator.refresh
                source.refresh is LoadState.Error -> source.refresh
                else -> idle
            }
        val combinedPrepend =
            when {
                mediator?.prepend is LoadState.Loading || source.prepend is LoadState.Loading -> loading
                mediator?.prepend is LoadState.Error -> mediator.prepend
                source.prepend is LoadState.Error -> source.prepend
                else -> idle
            }
        val combinedAppend =
            when {
                mediator?.append is LoadState.Loading || source.append is LoadState.Loading -> loading
                mediator?.append is LoadState.Error -> mediator.append
                source.append is LoadState.Error -> source.append
                else -> idle
            }
        return CombinedLoadStates(
            refresh = combinedRefresh,
            prepend = combinedPrepend,
            append = combinedAppend,
            source = source,
            mediator = mediator,
        )
    }

    @Test
    fun `cache update during mediator refresh does not disarm guard before refreshed rows arrive`() {
        val initial = snapshot(200, 201, 202)
        val cacheUpdate = rowSnapshot(listOf(Row(200, views = 99), Row(201), Row(202)))
        val refreshed = snapshot(197, 198, 199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(cacheUpdate, states(mediatorRefresh = loading), false) { snaps++ }
        val snapsBeforeArrival = snaps

        coordinator.onCompositionApplied(cacheUpdate, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue("guard must remain armed for Room's post-mediator reload", coordinator.isPending)
        assertNotNull(coordinator.timeoutRequests.value)

        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(snapsBeforeArrival + 1, snaps)
        assertFalse(coordinator.isPending)
        assertNull(coordinator.timeoutRequests.value)
    }

    @Test
    fun `cache update before mediator starts loading does not disarm guard`() {
        val initial = snapshot(200, 201, 202)
        val preMediatorCache = snapshot(200, 205, 202)
        val refreshed = snapshot(199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(preMediatorCache, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        coordinator.onCompositionApplied(preMediatorCache, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(preMediatorCache, states(mediatorRefresh = idle), false) { snaps++ }
        val snapsBeforeNewRows = snaps
        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(snapsBeforeNewRows + 1, snaps)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `pre-mediator local source refresh cycling does not complete mediator refresh early`() {
        val initial = snapshot(200, 201, 202)
        val refreshed = snapshot(199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(initial, states(sourceRefresh = loading, mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(sourceRefresh = idle, mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(1, snaps)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `resumed append or prepend during mediator settling does not cancel pending refresh snap`() {
        val initial = snapshot(200, 201, 202)
        val appended = snapshot(200, 201, 202, 203, 204, 205)
        val refreshed = snapshot(197, 198, 199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        // Mediator completes and Paging immediately resumes append/prepend while Room is still invalidating.
        coordinator.onCompositionApplied(
            initial,
            states(mediatorRefresh = idle, sourceAppend = loading, mediatorAppend = loading),
            false,
        ) { snaps++ }
        assertTrue("resumed append must not disarm settling guard", coordinator.isPending)

        // Even if source.refresh runs alongside resumed prepend/append, keep waiting and pause timeout.
        coordinator.onCompositionApplied(
            initial,
            states(sourceRefresh = loading, sourcePrepend = loading, mediatorRefresh = idle),
            false,
        ) { snaps++ }
        assertTrue(coordinator.isPending)
        assertNull(coordinator.timeoutRequests.value)

        // If a resumed tail append lands before the refreshed page, skip snapping and stay armed.
        coordinator.onCompositionApplied(
            appended,
            states(sourceRefresh = loading, mediatorRefresh = idle),
            false,
        ) { snaps++ }
        assertEquals(0, snaps)
        assertTrue(coordinator.isPending)

        // Refreshed page with 3 new top posts finally lands.
        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(1, snaps)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `in-flight append when refresh is armed does not cancel awaiting refresh`() {
        val initial = snapshot(200, 201, 202)
        val refreshed = snapshot(199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        // An append from prior scrolling is still Loading before mediator.refresh starts.
        coordinator.onCompositionApplied(
            initial,
            states(sourceAppend = loading, mediatorRefresh = idle),
            false,
        ) { snaps++ }
        assertTrue(coordinator.isPending)

        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(1, snaps)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `identical source-only refresh clears immediately so a later append never snaps to top`() {
        val pageOne = snapshot(200, 201, 202)
        val pageOneAndTwo = snapshot(200, 201, 202, 203, 204, 205)
        val coordinator = PagingRefreshTopCoordinator(pageOne, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = false)
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = idle), false) { snaps++ }

        assertFalse("identical refresh must clear guard immediately", coordinator.isPending)
        assertEquals(0, snaps)

        coordinator.onCompositionApplied(pageOneAndTwo, states(sourceRefresh = idle), false) { snaps++ }
        assertEquals(0, snaps)
    }

    @Test
    fun `fast pagination snapshots with placeholders and metadata updates never snap back to top`() {
        val pageOneWithTailPlaceholders = snapshot(200, 201, 202, placeholdersAfter = 3)
        val materializedSameSize = snapshot(200, 201, 202, 203, 204, 205)
        val forwardShiftedWindow = snapshot(203, 204, 205, placeholdersBefore = 3)
        val prependedBackUp = snapshot(200, 201, 202, 203, 204, 205)
        val tailAppendWithMetadataUpdate =
            rowSnapshot(
                listOf(Row(200, views = 42), Row(201, views = 18), Row(202), Row(203), Row(204), Row(205), Row(206)),
            )
        val coordinator = PagingRefreshTopCoordinator(pageOneWithTailPlaceholders, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = pageOneWithTailPlaceholders, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOneWithTailPlaceholders, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOneWithTailPlaceholders, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        // 1. Same-size placeholder materialization at the tail.
        coordinator.onCompositionApplied(materializedSameSize, states(mediatorRefresh = idle), false) { snaps++ }
        // 2. Forward window shift where index 0 becomes a placeholder (`placeholdersBefore > 0`).
        coordinator.onCompositionApplied(forwardShiftedWindow, states(mediatorRefresh = idle), false) { snaps++ }
        // 3. Backward placeholder materialization (`PREPEND`) restoring head rows above anchor 203.
        coordinator.onCompositionApplied(prependedBackUp, states(mediatorRefresh = idle), false) { snaps++ }
        // 4. Tail append whose `upsertPosts` also bumped view counts on leading rows 200/201.
        coordinator.onCompositionApplied(tailAppendWithMetadataUpdate, states(mediatorRefresh = idle), false) { snaps++ }
        // 5. Duplicate-page append that only updates existing post metadata (same size & loaded count).
        val sameSizeMetadataOnly =
            rowSnapshot(
                listOf(Row(200, views = 55), Row(201, views = 22), Row(202), Row(203), Row(204), Row(205), Row(206)),
            )
        coordinator.onCompositionApplied(sameSizeMetadataOnly, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals("pagination snapshots must never trigger snap-to-top", 0, snaps)

        val timeout = requireNotNull(coordinator.timeoutRequests.value)
        coordinator.expire(timeout.token)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `identical mediator refresh clears on post-mediator source reload or explicit cancel`() {
        val pageOne = snapshot(200, 201, 202)
        val refreshedLater = snapshot(199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(pageOne, itemKey = Row::id)
        var snaps = 0

        // Post-mediator source.refresh cycling with identical content clears immediately.
        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = loading, mediatorRefresh = idle), false) { snaps++ }
        assertNull("active source.refresh must suspend settle timeout", coordinator.timeoutRequests.value)
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = idle, mediatorRefresh = idle), false) { snaps++ }
        assertFalse(coordinator.isPending)

        // Explicit cancel (e.g., `goToPage`) disarms settling guard immediately.
        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)
        coordinator.cancel()
        assertFalse(coordinator.isPending)
        coordinator.onCompositionApplied(refreshedLater, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(0, snaps)
    }

    @Test
    fun `transient empty snapshot on remount does not overwrite pre-refresh baseline or drop pending snap`() {
        val initial = snapshot(200, 201, 202)
        val empty = rowSnapshot(emptyList())
        val refreshed = snapshot(197, 198, 199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        // Returning to a recycled pager page reconnects `collectAsLazyPagingItems()`, which can
        // emit a transient empty snapshot before the cached page lands.
        coordinator.onCompositionApplied(empty, states(sourceRefresh = loading, mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(empty, states(mediatorRefresh = idle), false) { snaps++ }
        assertEquals(0, snaps)
        assertTrue(coordinator.isPending)

        // When the refreshed rows land next, the preserved baseline still detects the new head.
        coordinator.onCompositionApplied(refreshed, states(mediatorRefresh = idle), false) { snaps++ }
        assertEquals(1, snaps)
        assertFalse(coordinator.isPending)
    }

    @Test
    fun `short loaded prefix with trailing placeholders preserves top anchor on metadata update`() {
        val initial = rowSnapshot(listOf(Row(200, views = 10), Row(201, views = 10)), placeholdersAfter = 10)
        val updated = rowSnapshot(listOf(Row(200, views = 99), Row(201, views = 15)), placeholdersAfter = 10)
        val coordinator = PagingRefreshTopCoordinator(initial, itemKey = Row::id)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(updated, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(0, snaps)
    }
}
