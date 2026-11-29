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
 * State-machine tests for [PagingRefreshTopCoordinator], pinning the two timing races that broke
 * the simpler `currentSnapshot !== snapshotBefore && isRefreshIdle` check:
 *
 * 1. P1 — a cache update arriving before `mediator.refresh` finishes (either before Loading starts
 *    or mid-Loading) must not disarm the guard before Room emits the post-mediator refreshed page.
 * 2. P2 — a refresh returning identical content leaves `LazyPagingItems.itemSnapshotList` unchanged
 *    under `structuralEqualityPolicy()`; the guard must still clear so a later `APPEND` never yanks
 *    the list back to row 0.
 */
class PagingRefreshScrollToTopTest {
    private val idle = LoadState.NotLoading(endOfPaginationReached = false)
    private val loading = LoadState.Loading

    private fun snapshot(vararg ids: Long): ItemSnapshotList<Long> =
        ItemSnapshotList(placeholdersBefore = 0, placeholdersAfter = 0, items = ids.toList())

    private fun states(
        sourceRefresh: LoadState = idle,
        sourceAppend: LoadState = idle,
        mediatorRefresh: LoadState? = null,
        mediatorAppend: LoadState? = null,
    ): CombinedLoadStates {
        val source = LoadStates(refresh = sourceRefresh, prepend = idle, append = sourceAppend)
        val mediator =
            if (mediatorRefresh != null || mediatorAppend != null) {
                LoadStates(
                    refresh = mediatorRefresh ?: idle,
                    prepend = idle,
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
        val combinedAppend =
            when {
                mediator?.append is LoadState.Loading || source.append is LoadState.Loading -> loading
                mediator?.append is LoadState.Error -> mediator.append
                source.append is LoadState.Error -> source.append
                else -> idle
            }
        return CombinedLoadStates(
            refresh = combinedRefresh,
            prepend = idle,
            append = combinedAppend,
            source = source,
            mediator = mediator,
        )
    }

    @Test
    fun `cache update during mediator refresh does not disarm guard before refreshed rows arrive`() {
        val initial = snapshot(200, 201, 202)
        val cacheUpdate = snapshot(200, 201, 202, 203)
        val refreshed = snapshot(197, 198, 199, 200, 201, 202)
        val coordinator = PagingRefreshTopCoordinator(initial)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        // Mediator enters Loading.
        coordinator.onCompositionApplied(initial, states(mediatorRefresh = loading), false) { snaps++ }
        // Unrelated cache write updates the snapshot while mediator is still fetching.
        coordinator.onCompositionApplied(cacheUpdate, states(mediatorRefresh = loading), false) { snaps++ }
        val snapsBeforeArrival = snaps

        // Mediator flips to NotLoading a frame before Room's InvalidationTracker runs source.refresh.
        coordinator.onCompositionApplied(cacheUpdate, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue("guard must remain armed for Room's post-mediator reload", coordinator.isPending)
        assertNotNull(coordinator.timeoutRequests.value)

        // Room delivers the refreshed rows with 3 new posts prepended ahead of 200.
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
        val coordinator = PagingRefreshTopCoordinator(initial)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        // A cached Room write lands before mediator.refresh even transitions to Loading.
        coordinator.onCompositionApplied(preMediatorCache, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        // Mediator now runs its actual refresh and returns new rows.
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
        val coordinator = PagingRefreshTopCoordinator(initial)
        var snaps = 0

        coordinator.arm(snapshotBefore = initial, errorBeforeRefresh = null, hasMediator = true)
        // Local source.refresh cycles before mediator.refresh starts.
        coordinator.onCompositionApplied(initial, states(sourceRefresh = loading, mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(initial, states(sourceRefresh = idle, mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)

        // Real mediator refresh runs afterwards.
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
        val coordinator = PagingRefreshTopCoordinator(pageOne)
        var snaps = 0

        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = false)
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = loading), false) { snaps++ }
        // Refresh finishes with structurally identical content (same snapshot reference).
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = idle), false) { snaps++ }

        assertFalse("identical refresh must clear guard immediately", coordinator.isPending)
        assertEquals(0, snaps)

        // Later pagination append arrives without any user drag.
        coordinator.onCompositionApplied(pageOneAndTwo, states(sourceRefresh = idle), false) { snaps++ }
        assertEquals(0, snaps)
    }

    @Test
    fun `identical mediator refresh clears on post-mediator source reload or settle timeout and never snaps on append`() {
        val pageOne = snapshot(200, 201, 202)
        val pageOneAndTwo = snapshot(200, 201, 202, 203, 204, 205)
        val coordinator = PagingRefreshTopCoordinator(pageOne)
        var snaps = 0

        // Case 1: post-mediator source.refresh is observed cycling Loading -> NotLoading with same content.
        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = idle), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = loading, mediatorRefresh = idle), false) { snaps++ }
        assertNull("active source.refresh must suspend settle timeout", coordinator.timeoutRequests.value)
        coordinator.onCompositionApplied(pageOne, states(sourceRefresh = idle, mediatorRefresh = idle), false) { snaps++ }
        assertFalse(coordinator.isPending)

        // Case 2: source.refresh coalesced in < 1 frame, then an append starts during the settle window.
        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = idle), false) { snaps++ }
        assertTrue(coordinator.isPending)
        coordinator.onCompositionApplied(
            pageOne,
            states(sourceAppend = loading, mediatorRefresh = idle),
            false,
        ) { snaps++ }
        assertFalse("append starting must disarm settling guard", coordinator.isPending)
        coordinator.onCompositionApplied(pageOneAndTwo, states(mediatorRefresh = idle), false) { snaps++ }

        // Case 3: source.refresh coalesced and nothing else happens until settle timeout expires.
        coordinator.arm(snapshotBefore = pageOne, errorBeforeRefresh = null, hasMediator = true)
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = loading), false) { snaps++ }
        coordinator.onCompositionApplied(pageOne, states(mediatorRefresh = idle), false) { snaps++ }
        val timeout = requireNotNull(coordinator.timeoutRequests.value)
        coordinator.expire(timeout.token)
        assertFalse(coordinator.isPending)
        coordinator.onCompositionApplied(pageOneAndTwo, states(mediatorRefresh = idle), false) { snaps++ }

        assertEquals(0, snaps)
    }
}
