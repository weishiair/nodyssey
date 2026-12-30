package io.github.nodyssey.ui.assets

import androidx.lifecycle.viewModelScope
import io.github.nodyssey.data.DailyQuota
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode.AFTER_REPLY
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode.OFF
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode.PILL
import io.github.nodyssey.data.settings.UserSettings
import io.github.plaza.core.AppClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Instant

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class CommentRewardsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = MutableStateFlow(SessionState(isSignedIn = true, fingerprint = 1))
    private val settings = MutableStateFlow(UserSettings(commentRewardsDisplayMode = PILL))
    private lateinit var rewards: CommentRewardsViewModel

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun runRewardsTest(block: suspend TestScope.() -> Unit) = runTest(dispatcher) {
        try {
            block()
        } finally {
            // Stop the recurring midnight timer before runTest drains the virtual clock.
            if (::rewards.isInitialized) rewards.viewModelScope.cancel()
        }
    }

    private fun start(at: String = "2026-01-01T03:00:00Z", fetch: suspend () -> DailyQuota) {
        val epoch = Instant.parse(at).toEpochMilliseconds()
        rewards = CommentRewardsViewModel(session, AppClock { epoch + dispatcher.scheduler.currentTime }, settings, fetch)
        rewards.enter()
    }

    @Test
    fun `the default mode reads only after publishing and shows the result for three seconds`() = runRewardsTest {
        settings.value = UserSettings()
        var calls = 0
        start {
            calls++
            DailyQuota(14, 20)
        }
        runCurrent()
        rewards.foreground()
        rewards.tap()
        runCurrent()
        assertEquals(0, calls)
        assertNull(rewards.state.value)

        rewards.published()
        runCurrent()
        assertEquals(1, calls)
        assertEquals(DailyQuota(14, 20), rewards.state.value?.quota)
        assertFalse(rewards.state.value!!.showFloatingPill)
        advanceTimeBy(2_999)
        assertTrue(rewards.state.value!!.showTopToast)
        advanceTimeBy(1)
        runCurrent()
        assertFalse(rewards.state.value!!.showTopToast)
        assertFalse(rewards.state.value!!.showFloatingPill)
    }

    @Test
    fun `a failed reply quota read is silent and the next publication can recover`() = runRewardsTest {
        settings.value = UserSettings()
        var response: DailyQuota? = null
        start { response ?: error("offline") }
        runCurrent()
        rewards.published()
        runCurrent()
        assertNull(rewards.state.value)
        response = DailyQuota(7, 20)
        rewards.published()
        runCurrent()
        assertTrue(rewards.state.value!!.showTopToast)
        advanceTimeBy(3_001)
        response = DailyQuota(null, 20)
        rewards.published()
        runCurrent()
        assertFalse(rewards.state.value!!.showTopToast)
    }

    @Test
    fun `reply notices stop at the cap and wait for a new reply after Shanghai midnight`() = runRewardsTest {
        settings.value = UserSettings(keepCommentRewardsAfterLimit = true)
        var calls = 0
        start("2026-01-01T15:59:55Z") { DailyQuota(listOf(12, 1)[calls++], 12) }
        runCurrent()
        rewards.published()
        runCurrent()
        assertTrue(rewards.state.value!!.showTopToast)
        advanceTimeBy(3_001)
        rewards.published()
        runCurrent()
        assertFalse(rewards.state.value!!.showTopToast)
        assertFalse(rewards.state.value!!.showFloatingPill)
        advanceTimeBy(2_000)
        assertEquals(1, calls)
        rewards.published()
        runCurrent()
        assertEquals(2, calls)
        assertEquals(CommentRewardsState(DailyQuota(1, 12), AFTER_REPLY, expanded = true, keepAfterLimit = true), rewards.state.value)
    }

    @Test
    fun `switching modes cancels pending reads and never converts an open pill into a reply notice`() = runRewardsTest {
        val pending = CompletableDeferred<DailyQuota>()
        settings.value = UserSettings()
        var calls = 0
        start {
            calls++
            if (calls == 1) return@start withContext(NonCancellable) { pending.await() }
            DailyQuota(calls, 20)
        }
        runCurrent()
        rewards.published()
        runCurrent()
        settings.value = UserSettings(commentRewardsDisplayMode = PILL)
        runCurrent()
        pending.complete(DailyQuota(1, 20))
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(2, 20), PILL), rewards.state.value)
        rewards.tap()
        runCurrent()
        assertTrue(rewards.state.value!!.expanded)
        settings.value = UserSettings()
        runCurrent()
        assertFalse(rewards.state.value!!.showTopToast)
        assertFalse(rewards.state.value!!.showFloatingPill)
        rewards.published()
        runCurrent()
        assertTrue(rewards.state.value!!.showTopToast)
        settings.value = UserSettings(commentRewardsDisplayMode = OFF)
        runCurrent()
        assertNull(rewards.state.value)
        assertEquals(4, calls)
    }

    @Test
    fun `leaving the pill cancels its refresh and a full quota stays silent in reply mode`() = runRewardsTest {
        var calls = 0
        val pending = CompletableDeferred<DailyQuota>()
        start {
            calls++
            if (calls == 1) return@start DailyQuota(20, 20)
            pending.await()
        }
        settings.value = settings.value.copy(keepCommentRewardsAfterLimit = true)
        runCurrent()
        rewards.tap()
        runCurrent()
        settings.value = UserSettings()
        runCurrent()
        pending.complete(DailyQuota(19, 20))
        runCurrent()
        rewards.published()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(rewards.state.value!!.complete)
        assertFalse(rewards.state.value!!.showTopToast)
    }

    @Test
    fun `a disabled cold start and publishing while hidden make no requests until switched back on`() = runRewardsTest {
        var calls = 0
        settings.value = UserSettings(commentRewardsDisplayMode = OFF, keepCommentRewardsAfterLimit = true)
        start { DailyQuota(++calls, 20) }
        runCurrent()
        rewards.foreground()
        rewards.tap()
        rewards.published()
        runCurrent()
        assertEquals(0, calls)
        assertNull(rewards.state.value)

        settings.value = settings.value.copy(commentRewardsDisplayMode = PILL)
        runCurrent()
        assertEquals(DailyQuota(1, 20), rewards.state.value?.quota)
        rewards.published()
        runCurrent()
        assertTrue(rewards.state.value!!.expanded)
        settings.value = settings.value.copy(commentRewardsDisplayMode = OFF)
        runCurrent()
        assertNull(rewards.state.value)
        advanceTimeBy(4_000)
        assertNull(rewards.state.value)
        settings.value = settings.value.copy(commentRewardsDisplayMode = PILL)
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(3, 20), PILL, keepAfterLimit = true), rewards.state.value)
    }

    @Test
    fun `turning off during a refresh prevents a late result from restoring the pill`() = runRewardsTest {
        val pending = CompletableDeferred<DailyQuota>()
        start { withContext(NonCancellable) { pending.await() } }
        runCurrent()
        settings.value = settings.value.copy(commentRewardsDisplayMode = OFF)
        runCurrent()
        pending.complete(DailyQuota(12, 20))
        runCurrent()
        assertNull(rewards.state.value)
    }

    @Test
    fun `moving between readers does not replay a bonus and an uncredited reply keeps the server count`() = runRewardsTest {
        var calls = 0
        start {
            calls++
            DailyQuota(14, 20)
        }
        runCurrent()
        rewards.published()
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(14, 20), PILL, expanded = true), rewards.state.value)
        advanceTimeBy(2_000)
        rewards.leave()
        rewards.enter()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, calls)
        assertFalse(rewards.state.value!!.expanded)
    }

    @Test
    fun `a publication supersedes an unfinished read and a second reply restarts the three seconds`() = runRewardsTest {
        val old = CompletableDeferred<DailyQuota>()
        var calls = 0
        start {
            if (++calls == 1) withContext(NonCancellable) { old.await() } else DailyQuota(calls, 12)
        }
        runCurrent()
        rewards.published()
        runCurrent()
        old.complete(DailyQuota(1, 12))
        advanceTimeBy(2_500)
        assertEquals(DailyQuota(2, 12), rewards.state.value?.quota)
        rewards.published()
        advanceTimeBy(1_000)
        assertEquals(CommentRewardsState(DailyQuota(3, 12), PILL, expanded = true), rewards.state.value)
        advanceTimeBy(2_000)
        runCurrent()
        assertFalse(rewards.state.value!!.expanded)
    }

    @Test
    fun `a tap during foreground refresh shows details when the shared request finishes`() = runRewardsTest {
        val pending = CompletableDeferred<DailyQuota>()
        var calls = 0
        start {
            if (++calls == 1) return@start DailyQuota(8, 20)
            pending.await()
        }
        runCurrent()
        rewards.foreground()
        runCurrent()
        rewards.tap()
        advanceTimeBy(4_000)
        pending.complete(DailyQuota(9, 20))
        runCurrent()
        assertEquals(2, calls)
        assertEquals(CommentRewardsState(DailyQuota(9, 20), PILL, expanded = true), rewards.state.value)
        advanceTimeBy(3_000)
        runCurrent()
        assertFalse(rewards.state.value!!.expanded)
    }

    @Test
    fun `failed refresh retains only today's last known value and a tap can recover`() = runRewardsTest {
        var response: DailyQuota? = null
        start { response ?: error("offline") }
        runCurrent()
        assertEquals(CommentRewardsState(null, PILL, stale = true), rewards.state.value)
        response = DailyQuota(8, 20)
        rewards.tap()
        runCurrent()
        assertEquals(CommentRewardsState(response, PILL, expanded = true), rewards.state.value)
        response = DailyQuota(null, 20)
        rewards.published()
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(8, 20), PILL, stale = true, expanded = true), rewards.state.value)
    }

    @Test
    fun `full reward stays hidden after three seconds until Shanghai midnight even when still reading`() = runRewardsTest {
        var calls = 0
        start(at = "2026-01-01T15:59:55Z") {
            DailyQuota(listOf(8, 9, 1)[calls++], 9)
        }
        runCurrent()
        rewards.published()
        advanceTimeBy(2_999)
        assertEquals(CommentRewardsState(DailyQuota(9, 9), PILL, expanded = true), rewards.state.value)
        advanceTimeBy(1)
        runCurrent()
        rewards.published()
        rewards.foreground()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(rewards.state.value!!.complete)
        assertFalse(rewards.state.value!!.showFloatingPill)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(1, 9), PILL), rewards.state.value)
    }

    @Test
    fun `keeping the pill during the celebration survives collapse until midnight`() = runRewardsTest {
        var calls = 0
        start(at = "2026-01-01T15:59:55Z") { DailyQuota(listOf(19, 20, 0)[calls++], 20) }
        runCurrent()
        rewards.published()
        runCurrent()
        assertTrue(rewards.state.value!!.expanded)
        settings.value = settings.value.copy(keepCommentRewardsAfterLimit = true)
        advanceTimeBy(3_000)
        runCurrent()
        rewards.published()
        rewards.foreground()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(rewards.state.value!!.showFloatingPill)
        assertFalse(rewards.state.value!!.expanded)
        assertEquals(DailyQuota(20, 20), rewards.state.value?.quota)
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(DailyQuota(0, 20), rewards.state.value?.quota)
    }

    @Test
    fun `switching visibility after the cap uses the known quota and a tap can still refresh it`() = runRewardsTest {
        var calls = 0
        settings.value = settings.value.copy(keepCommentRewardsAfterLimit = true)
        start {
            calls++
            DailyQuota(12, 12)
        }
        runCurrent()
        assertTrue(rewards.state.value!!.showFloatingPill)
        assertFalse(rewards.state.value!!.expanded)
        settings.value = settings.value.copy(keepCommentRewardsAfterLimit = false)
        runCurrent()
        assertFalse(rewards.state.value!!.showFloatingPill)
        settings.value = settings.value.copy(keepCommentRewardsAfterLimit = true)
        runCurrent()
        assertTrue(rewards.state.value!!.showFloatingPill)
        assertEquals(1, calls)
        rewards.tap()
        runCurrent()
        assertEquals(2, calls)
        assertTrue(rewards.state.value!!.expanded)
    }

    @Test
    fun `midnight without a reader defers the new request and never reuses yesterday after a failure`() = runRewardsTest {
        var calls = 0
        start(at = "2026-01-01T15:59:59Z") {
            if (++calls == 1) DailyQuota(12, 20) else error("offline")
        }
        runCurrent()
        rewards.leave()
        advanceTimeBy(2_000)
        rewards.foreground()
        runCurrent()
        assertEquals(1, calls)
        assertNull(rewards.state.value)
        rewards.enter()
        runCurrent()
        assertEquals(2, calls)
        assertEquals(CommentRewardsState(null, PILL, stale = true), rewards.state.value)
    }

    @Test
    fun `account replacement drops late results and an already full account gets no celebration`() = runRewardsTest {
        val old = CompletableDeferred<DailyQuota>()
        start {
            if (session.value.accountFingerprint == 1) withContext(NonCancellable) { old.await() } else DailyQuota(20, 20)
        }
        runCurrent()
        session.value = SessionState(isSignedIn = true, fingerprint = 2)
        runCurrent()
        old.complete(DailyQuota(4, 20))
        runCurrent()
        assertEquals(CommentRewardsState(DailyQuota(20, 20), PILL), rewards.state.value)
        assertFalse(rewards.state.value!!.showFloatingPill)
        session.value = SessionState()
        runCurrent()
        assertNull(rewards.state.value)
    }
}
