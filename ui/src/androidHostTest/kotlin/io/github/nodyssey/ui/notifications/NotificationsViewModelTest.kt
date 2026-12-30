package io.github.nodyssey.ui.notifications

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.MessageThread
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.contentPreview
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The badge half of board 7d.
 *
 * Every case here is the same bug seen from a different side: acting on a notification used to move
 * the row and leave the number that pointed at it exactly where it was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NotificationsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cookies = FakeSessionCookieStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=test")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `opening a system notification refreshes the current group inside the return throttle`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val viewModel = viewModel(api, unread = false)
            advanceUntilIdle()
            api.counts = """{"atMe":1}"""
            api.mentionUnread = true

            viewModel.openFromNotification(NotificationTab.INTERACTIONS)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.items.single().isUnread)
            assertEquals(2, api.countRequests)

            viewModel.openFromNotification(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(NotificationTab.MESSAGES, viewModel.uiState.value.selectedTab)
            assertEquals(3, api.countRequests)
        }

    @Test
    fun `opening a notification tells the server and drops the badge`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api)
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            api.counts = """{"atMe":1}"""
            viewModel.markOpened("42")
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.items.single().isUnread)
            assertEquals(listOf("/api/notification/at-me/markViewed"), api.postedPaths)
            assertEquals(listOf("""{"atMe":[1]}"""), api.postedBodies)
            assertEquals(1, viewModel.uiState.value.counts.mentions)
        }

    /** Opening the same row twice must not post it twice, nor take the badge down twice. */
    @Test
    fun `opening a row that is already read posts nothing`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api, unread = false)
            advanceUntilIdle()

            viewModel.markOpened("42")
            advanceUntilIdle()

            assertEquals(emptyList<String>(), api.postedPaths)
            assertEquals(2, viewModel.uiState.value.counts.mentions)
        }

    /**
     * The merge, end to end: one comment that replied *and* @-ed is one row, and opening it has to
     * clear the row each group is holding. Clearing only one used to be the whole bug this screen
     * had twice over — the badge came back on the next refresh, pointing at something already read.
     */
    @Test
    fun `a comment in both groups is one row, and reading it clears both`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":1,"reply":1}""", replies = REPLY_LIST)
            val viewModel = viewModel(api)
            advanceUntilIdle()
            val item = viewModel.uiState.value.items.single()
            assertTrue(item.isReply && item.isMention)
            // Two groups, one thing to read: the badge says 1, not 2.
            assertEquals(1, viewModel.uiState.value.counts.interactions)

            api.counts = """{"atMe":0,"reply":0}"""
            viewModel.markOpened(item.id)
            advanceUntilIdle()

            assertEquals(
                listOf("/api/notification/reply-to-me/markViewed", "/api/notification/at-me/markViewed"),
                api.postedPaths,
            )
            assertEquals(listOf("""{"replys":[7]}""", """{"atMe":[1]}"""), api.postedBodies)
            assertEquals(0, viewModel.uiState.value.counts.interactions)
        }

    /** 全部已读 on 通知 used to zero every badge, 私信 included. */
    @Test
    fun `mark all read clears both notification groups but not 私信`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2,"message":3}""")
            val viewModel = viewModel(api)
            advanceUntilIdle()

            api.counts = """{"atMe":0,"message":3}"""
            viewModel.markAllRead()
            advanceUntilIdle()

            assertEquals(
                listOf(
                    "/api/notification/reply-to-me/markViewed?all=true",
                    "/api/notification/at-me/markViewed?all=true",
                ),
                api.postedPaths,
            )
            assertEquals(0, viewModel.uiState.value.counts.mentions)
            assertEquals(3, viewModel.uiState.value.counts.messages)
        }

    /**
     * Every return to the screen calls this, so the throttle carries the difference between "timely"
     * and "a request per tab tap": straight back is served from what is showing, a stale return
     * re-reads the server.
     */
    @Test
    fun `coming back into view refreshes only once the last load is stale`() =
        runTest(dispatcher) {
            var now = 1_785_000_000_000L
            val api = FakeApi(counts = """{"atMe":2}""")
            val viewModel = viewModel(api, clock = { now })
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            api.counts = """{"atMe":5}"""
            viewModel.refreshIfStale()
            advanceUntilIdle()
            assertEquals(2, viewModel.uiState.value.counts.mentions)

            now += 30_000L
            viewModel.refreshIfStale()
            advanceUntilIdle()
            assertEquals(5, viewModel.uiState.value.counts.mentions)
        }

    @Test
    fun `foreground polling updates only the badge and leaves the list due on return`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val viewModel = viewModel(api, unread = false, clock = { 1_785_000_000_000L + testScheduler.currentTime })
            val polling = backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            api.counts = """{"atMe":1}"""
            api.mentionUnread = true

            advanceTimeBy(60_000)
            assertEquals(1, api.countRequests)
            runCurrent()
            assertEquals(2, api.countRequests)
            assertEquals(1, viewModel.uiState.value.counts.all)
            assertEquals(1, api.replyRequests)

            viewModel.refreshIfStale()
            runCurrent()
            assertTrue(viewModel.uiState.value.items.single().isUnread)
            polling.cancel()
            advanceTimeBy(61_000)
            assertEquals(3, api.countRequests)
        }

    @Test
    fun `visible notifications reload on a group increase even when the total is unchanged`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val viewModel = viewModel(api, unread = false)
            viewModel.notificationsVisible = true
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            api.counts = """{"atMe":1}"""
            api.mentionUnread = true
            advanceTimeBy(61_000)
            assertTrue(viewModel.uiState.value.items.single().isUnread)
            assertEquals(2, api.countRequests)
            assertEquals(2, api.replyRequests)

            advanceTimeBy(60_000)
            assertEquals(3, api.countRequests)
            assertEquals(2, api.replyRequests)
            viewModel.notificationsVisible = false
            api.counts = """{"atMe":2}"""
            advanceTimeBy(60_000)
            assertEquals(2, viewModel.uiState.value.counts.mentions)
            assertEquals(2, api.replyRequests)
        }

    @Test
    fun `a challenge pauses polling through resume until a new clearance arrives`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val viewModel = viewModel(api, session = session)
            val polling = backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            api.countsError = SiteException(SiteError.Cloudflare(NodeSeekSite.BASE_URL))
            advanceTimeBy(121_000)
            assertEquals(2, api.countRequests)
            polling.cancel()
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            advanceTimeBy(61_000)
            assertEquals(2, api.countRequests)

            // A transient failure on the first request after verification must not keep polling blocked.
            api.countsError = SiteException(SiteError.Network)
            cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=renewed")
            session.sync()
            runCurrent()
            api.countsError = null
            api.counts = """{"message":3}"""
            advanceTimeBy(61_000)
            assertEquals(3, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `expired login stops automatic checks until signing in again`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}").apply { countsError = SiteException(SiteError.LoginRequired) }
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val viewModel = viewModel(api, session = session)
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            advanceTimeBy(121_000)
            assertEquals(1, api.countRequests)

            api.countsError = null
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=renewed")
            session.sync()
            runCurrent()
            api.counts = """{"message":2}"""
            advanceTimeBy(61_000)
            assertEquals(2, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `switching directly to another account cancels the old poll and starts a new timer`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val viewModel = viewModel(api, session = session)
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            val pending = CompletableDeferred<Unit>()
            api.countsGate = pending
            advanceTimeBy(61_000)
            assertEquals(2, api.countRequests)

            api.countsGate = null
            api.counts = """{"message":1}"""
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-b")
            session.sync()
            runCurrent()
            assertEquals(1, api.cancelledCounts)
            assertEquals(1, viewModel.uiState.value.counts.messages)
            api.counts = """{"message":2}"""
            advanceTimeBy(61_000)
            assertEquals(4, api.countRequests)
            assertEquals(2, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `foreground polling skips a pending home refresh and recovers after a failed check`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val viewModel = viewModel(api, unread = false)
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            val pending = CompletableDeferred<Unit>()
            api.countsGate = pending
            viewModel.refreshFromHome()
            advanceTimeBy(61_000)
            assertEquals(2, api.countRequests)
            pending.complete(Unit)
            runCurrent()

            api.countsError = SiteException(SiteError.Network)
            advanceTimeBy(60_000)
            assertEquals(3, api.countRequests)
            api.countsError = null
            api.counts = """{"message":2}"""
            advanceTimeBy(60_000)
            assertEquals(2, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `signing out cancels an in-flight badge check and stops further polls`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val viewModel = viewModel(api, session = session)
            backgroundScope.launch { viewModel.pollUnreadCounts() }
            runCurrent()
            val pending = CompletableDeferred<Unit>()
            api.countsGate = pending
            advanceTimeBy(61_000)
            assertEquals(2, api.countRequests)

            cookies.removeAll()
            session.sync()
            runCurrent()
            api.counts = """{"message":2}"""
            pending.complete(Unit)
            advanceTimeBy(61_000)
            assertEquals(0, viewModel.uiState.value.counts.all)
            assertEquals(2, api.countRequests)
        }

    @Test
    fun `home refresh updates both the badge and rows inside the return throttle`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = "{}")
            val viewModel = viewModel(api, unread = false)
            advanceUntilIdle()

            api.counts = """{"atMe":1}"""
            api.mentionUnread = true
            viewModel.refreshFromHome()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.counts.all)
            assertTrue(viewModel.uiState.value.items.single().isUnread)
        }

    @Test
    fun `home refresh picks up a newer message even when the unread total stays at one`() =
        runTest(dispatcher) {
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel = viewModel(FakeApi(counts = """{"message":1}"""), unread = false, messages = messages)
            advanceUntilIdle()

            messages.latestMessageId = 101L
            viewModel.refreshFromHome()
            advanceUntilIdle()

            assertEquals(101L, viewModel.uiState.value.conversations.single().latestMessageId)
        }

    @Test
    fun `home refresh with no unread items leaves the list due for its normal refresh`() =
        runTest(dispatcher) {
            var now = 1_785_000_000_000L
            val api = FakeApi(counts = "{}")
            val viewModel = viewModel(api, unread = false, clock = { now })
            advanceUntilIdle()

            now += 30_000L
            viewModel.refreshFromHome()
            advanceUntilIdle()
            api.counts = """{"message":1}"""
            viewModel.refreshIfStale()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `home refresh does not restart either an initial load or a pending home list load`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":1}""")
            val initialList = CompletableDeferred<Unit>()
            api.interactionsGate = initialList
            val viewModel = viewModel(api)
            runCurrent()
            viewModel.refreshFromHome()
            runCurrent()
            initialList.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, api.countRequests)
            assertEquals(1, api.replyRequests)

            val homeList = CompletableDeferred<Unit>()
            api.interactionsGate = homeList
            viewModel.refreshFromHome()
            runCurrent()
            viewModel.refreshFromHome()
            runCurrent()
            homeList.complete(Unit)
            advanceUntilIdle()
            assertEquals(2, api.countRequests)
            assertEquals(2, api.replyRequests)
        }

    @Test
    fun `home refresh cannot reload stale rows while marking all messages read`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel = viewModel(api, unread = false, messages = messages)
            viewModel.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            val priorLoads = api.replyRequests
            val counts = CompletableDeferred<Unit>()
            api.countsGate = counts
            viewModel.refreshFromHome()
            runCurrent()

            val write = CompletableDeferred<Unit>()
            messages.markAllGate = write
            viewModel.markAllRead()
            runCurrent()
            counts.complete(Unit)
            runCurrent()
            assertEquals(priorLoads, api.replyRequests)
            assertEquals(0, viewModel.uiState.value.counts.messages)

            api.counts = "{}"
            write.complete(Unit)
            advanceUntilIdle()
        }

    @Test
    fun `home refresh cannot restore an interaction opened while counts were pending`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":1}""")
            val viewModel = viewModel(api)
            advanceUntilIdle()
            val counts = CompletableDeferred<Unit>()
            api.countsGate = counts
            viewModel.refreshFromHome()
            runCurrent()

            viewModel.markOpened("42")
            runCurrent()
            api.counts = "{}"
            counts.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.items.single().isUnread)
            assertEquals(1, api.replyRequests)
        }

    @Test
    fun `home refresh does not reload after a conversation is opened`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel = viewModel(api, unread = false, messages = messages)
            advanceUntilIdle()
            val counts = CompletableDeferred<Unit>()
            api.countsGate = counts
            viewModel.refreshFromHome()
            runCurrent()

            viewModel.markConversationOpened(7L)
            counts.complete(Unit)
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertEquals(1, api.replyRequests)
        }

    /** One endpoint behind a wall must not put an error screen over the group that loaded fine. */
    @Test
    fun `a failure in one group leaves the other alone`() =
        runTest(dispatcher) {
            val messages = FakeMessages(fails = true)
            val viewModel = viewModel(FakeApi(counts = """{"atMe":2}"""), messages = messages)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertTrue(state.items.isNotEmpty())
            assertEquals(null, state.error)
            assertTrue(state.errors.containsKey(NotificationTab.MESSAGES))
        }

    @Test
    fun `marking interactions read preserves unread conversation rows as well as their counts`() = runTest(dispatcher) {
        val api = FakeApi(counts = """{"atMe":2,"message":3}""")
        val viewModel = viewModel(api, messages = FakeMessages(unreadCount = 3))
        advanceUntilIdle()
        api.counts = """{"atMe":0,"message":3}"""

        viewModel.markAllRead()
        advanceUntilIdle()

        assertEquals(3, viewModel.uiState.value.conversations.single().unreadCount)
        assertEquals(3, viewModel.uiState.value.counts.messages)
        assertFalse(viewModel.uiState.value.items.single().isUnread)
        assertFalse(viewModel.uiState.value.hasUnread)
    }

    @Test
    fun `marking messages read preserves unread interactions and only calls the message endpoint`() = runTest(dispatcher) {
        val api = FakeApi(counts = """{"atMe":2,"message":3}""")
        var messageReads = 0
        val messages = object : MessageRepository by FakeMessages(unreadCount = 3) {
            override suspend fun markAllRead() {
                messageReads++
            }
        }
        val viewModel = viewModel(api, messages = messages)
        advanceUntilIdle()
        viewModel.selectTab(NotificationTab.MESSAGES)
        advanceUntilIdle()
        api.counts = """{"atMe":2,"message":0}"""

        viewModel.markAllRead()
        advanceUntilIdle()

        assertEquals(1, messageReads)
        assertTrue(api.postedPaths.isEmpty())
        assertTrue(viewModel.uiState.value.items.single().isUnread)
        assertEquals(2, viewModel.uiState.value.counts.mentions)
        assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
        assertFalse(viewModel.uiState.value.hasUnread)
    }

    /**
     * Regression for needing two visits to clear a private-message red badge: switching from the
     * default 互动 tab to 私信 starts a refresh whose pre-read response used to overwrite the row
     * and counts after the user had already opened the conversation, and the 30s throttle then kept
     * that stale badge on screen when backing out.
     */
    @Test
    fun `opening a conversation while tab-switch refresh is in flight keeps the red badge cleared`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel = viewModel(api, messages = messages)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            val countsGate = CompletableDeferred<Unit>()
            val listGate = CompletableDeferred<Unit>()
            api.countsGate = countsGate
            messages.conversationsGate = listGate

            viewModel.selectTab(NotificationTab.MESSAGES)
            runCurrent()

            // Reader taps the already-rendered unread conversation before the tab-switch refresh returns.
            viewModel.markConversationOpened(7L)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
            assertEquals(0, viewModel.uiState.value.counts.messages)

            // The pre-read refresh lands afterwards with the old unread snapshot.
            countsGate.complete(Unit)
            listGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertFalse(viewModel.uiState.value.hasUnread)
        }

    @Test
    fun `confirming a conversation read from outside the list clears its row badge immediately`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = FakeMessages(unreadCount = 1, latestMessageId = 100L),
                    search = NoSearch,
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            // Simulates opening the thread via deep link or user space without tapping the list row.
            repository.confirmConversationRead(uid = 7L, lastMessageId = 100L, lastTimestampMillis = 1_785_000_000_000L)
            runCurrent()

            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
        }

    @Test
    fun `a newer message in a previously read conversation raises its unread badge again`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()

            viewModel.markConversationOpened(7L)
            repository.confirmConversationRead(uid = 7L, lastMessageId = 100L, lastTimestampMillis = 1_785_000_000_000L)
            runCurrent()
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // A newer message arrives from the same peer.
            messages.latestMessageId = 101L
            messages.updatedAtMillis = 1_785_000_060_000L
            api.counts = """{"message":1}"""
            viewModel.refresh()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)
            assertEquals(1, viewModel.uiState.value.counts.messages)
        }

    @Test
    fun `an in-flight refresh cannot revert an interaction row just marked opened`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":1}""")
            val viewModel = viewModel(api)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.items.single().isUnread)

            val listGate = CompletableDeferred<Unit>()
            api.interactionsGate = listGate
            viewModel.refresh()
            runCurrent()

            api.counts = """{"atMe":0}"""
            viewModel.markOpened("42")
            assertFalse(viewModel.uiState.value.items.single().isUnread)

            listGate.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.items.single().isUnread)
        }

    @Test
    fun `switching directly to another account clears the previous account's message read marks`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = session,
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()

            // Account A reads conversation 7 (e.g. 系统通知) up to message id 100.
            viewModel.markConversationOpened(7L)
            repository.confirmConversationRead(uid = 7L, lastMessageId = 100L, lastTimestampMillis = 1_785_000_000_000L)
            runCurrent()
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // Direct switch to Account B without an intermediate signed-out emission: Account B's
            // own unread conversation 7 with id <= 100 must NOT be suppressed by Account A's mark.
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-b")
            session.sync()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)
            assertEquals(1, viewModel.uiState.value.counts.messages)

            // Same guarantee when a new ViewModel is constructed over the shared repository after a
            // direct switch to Account C (the AccountBoundary / NativeShell path).
            viewModel.markConversationOpened(7L)
            repository.confirmConversationRead(uid = 7L, lastMessageId = 100L, lastTimestampMillis = 1_785_000_000_000L)
            runCurrent()
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-c")
            session.sync()
            val recreated =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = session,
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()

            assertEquals(1, recreated.uiState.value.conversations.single().unreadCount)
            assertEquals(1, recreated.uiState.value.counts.messages)
        }

    @Test
    fun `a failed count refresh after markAllRead succeeds does not restore old red badges`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"atMe":2,"message":3}""")
            val viewModel = viewModel(api, messages = FakeMessages(unreadCount = 1, latestMessageId = 100L))
            advanceUntilIdle()
            viewModel.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            // messages.markAllRead() succeeds, but the follow-up unread-count GET fails.
            api.countsError = SiteException(SiteError.Network)
            viewModel.markAllRead()
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
            assertFalse(viewModel.uiState.value.hasUnread)

            // Same guarantee for 互动 全部已读: post succeeds, trailing unread-count GET fails.
            api.countsError = null
            viewModel.selectTab(NotificationTab.INTERACTIONS)
            advanceUntilIdle()
            api.countsError = SiteException(SiteError.Network)
            viewModel.markAllRead()
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.counts.interactions)
            assertFalse(viewModel.uiState.value.items.single().isUnread)
            assertFalse(viewModel.uiState.value.hasUnread)
        }

    @Test
    fun `renewing cf_clearance for the same account preserves conversation read marks`() =
        runTest(dispatcher) {
            cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=v1")
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = session,
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()

            viewModel.markConversationOpened(7L)
            repository.confirmConversationRead(uid = 7L, lastMessageId = 100L, lastTimestampMillis = 1_785_000_000_000L)
            runCurrent()
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // Renewing cf_clearance changes fingerprint and generation, but the signed-in account
            // is unchanged so its confirmed read watermark must survive.
            cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=v2")
            session.sync()
            advanceUntilIdle()

            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // Switching to a different account afterwards must still clear the previous account's mark.
            cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-b")
            session.sync()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)
        }

    @Test
    fun `a second failed markAllRead on messages does not undo the first confirmed markAllRead`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()
            viewModel.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            // First mark-all succeeds and clears the loaded snapshot.
            api.counts = """{"message":0}"""
            viewModel.markAllRead()
            advanceUntilIdle()
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // A later count poll reports a new unread message while the conversation list fails to
            // reload; the second mark-all fails, and the follow-up refresh also fails.
            messages.fails = true
            api.counts = """{"message":1}"""
            repository.refreshCounts()
            runCurrent()
            assertTrue(viewModel.uiState.value.hasUnread)

            messages.markAllError = SiteException(SiteError.Network)
            viewModel.markAllRead()
            advanceUntilIdle()

            // The conversation row from before the first confirmed mark-all must remain read.
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)
        }

    @Test
    fun `cancelling an in-flight markAllRead releases suppression so a same-account refresh restores badges`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val store = ViewModelStore()
            val first =
                ViewModelProvider.create(
                    store,
                    viewModelFactory {
                        initializer {
                            NotificationsViewModel(
                                repository = repository,
                                messages = messages,
                                search = NoSearch,
                                session = session,
                                clock = AppClock { 1_785_000_000_000L },
                            )
                        }
                    },
                )[NotificationsViewModel::class]
            advanceUntilIdle()
            first.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(1, first.uiState.value.counts.messages)
            assertEquals(1, first.uiState.value.conversations.single().unreadCount)

            // Pause markAllRead in flight, then cancel the ViewModel scope before it settles.
            messages.markAllGate = CompletableDeferred()
            first.markAllRead()
            runCurrent()
            assertEquals(0, repository.counts.value.messages)
            assertEquals(0, first.uiState.value.conversations.single().unreadCount)

            store.clear()
            runCurrent()
            assertEquals(1, repository.counts.value.messages)

            // Recreating the screen for the same account must recover both counts and row badges.
            messages.markAllGate = null
            val recreated =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = session,
                    clock = AppClock { 1_785_000_000_000L },
                )
            advanceUntilIdle()
            assertEquals(1, recreated.uiState.value.counts.messages)
            assertEquals(1, recreated.uiState.value.conversations.single().unreadCount)
            assertTrue(recreated.uiState.value.hasUnread)

            // Same guarantee if messages.markAllRead() itself throws CancellationException while the
            // ViewModel remains alive.
            recreated.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            messages.markAllError = CancellationException("aborted")
            recreated.markAllRead()
            advanceUntilIdle()
            assertEquals(1, recreated.uiState.value.counts.messages)
            assertEquals(1, recreated.uiState.value.conversations.single().unreadCount)
            assertTrue(recreated.uiState.value.hasUnread)

            messages.markAllError = null
            recreated.refresh()
            advanceUntilIdle()
            assertEquals(1, recreated.uiState.value.counts.messages)
            assertEquals(1, recreated.uiState.value.conversations.single().unreadCount)
        }

    @Test
    fun `a new message arriving as markAllRead confirms surfaces both the total badge and the row red dot`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            var now = 1_785_000_000_000L
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    clock = AppClock { now },
                )
            advanceUntilIdle()
            viewModel.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(100L, viewModel.uiState.value.conversations.single().latestMessageId)
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            // Pause markAllRead on the wire: a brand-new message (101) arrives right after the
            // server clears 100, and a stale pre-confirm refresh also starts before markAllRead acks.
            val markAllGate = CompletableDeferred<Unit>()
            messages.markAllGate = markAllGate
            viewModel.markAllRead()
            runCurrent()
            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            val staleRefreshGate = CompletableDeferred<Unit>()
            messages.conversationsGate = staleRefreshGate
            viewModel.refresh()
            runCurrent()

            // Server now holds the new message (101) after markAllRead succeeded.
            messages.conversationsGate = null
            messages.latestMessageId = 101L
            messages.updatedAtMillis = now + 60_000L
            api.counts = """{"message":1}"""
            markAllGate.complete(Unit)
            runCurrent()

            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(101L, viewModel.uiState.value.conversations.single().latestMessageId)
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)
            assertTrue(viewModel.uiState.value.hasUnread)

            // Even if the older pre-confirm refresh finishes afterwards, it must not revert the
            // conversation snapshot back under allMessagesReadVersion and hide the new red dot.
            staleRefreshGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(101L, viewModel.uiState.value.conversations.single().latestMessageId)
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)

            // Clean second mark-all (counts drops to 0), then a later background count poll reports
            // message 102 within the 30s throttle while the auto-reload transiently fails:
            // returning via refreshIfStale must retry and reload rows without waiting 30s.
            messages.markAllGate = null
            api.counts = """{"message":0}"""
            viewModel.markAllRead()
            advanceUntilIdle()
            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            now += 5_000L
            messages.latestMessageId = 102L
            messages.updatedAtMillis = now
            messages.fails = true
            api.counts = """{"message":1}"""
            repository.refreshCounts()
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            messages.fails = false
            viewModel.refreshIfStale()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(102L, viewModel.uiState.value.conversations.single().latestMessageId)
            assertEquals(1, viewModel.uiState.value.conversations.single().unreadCount)
        }

    @Test
    fun `overlapping markAllRead and another conversation read still surfaces a new conversation's red dot`() =
        runTest(dispatcher) {
            val api = FakeApi(counts = """{"message":1}""")
            val repository = NotificationRepository(api)
            val messages = FakeMessages(unreadCount = 1, latestMessageId = 100L)
            val now = 1_785_000_000_000L
            val viewModel =
                NotificationsViewModel(
                    repository = repository,
                    messages = messages,
                    search = NoSearch,
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    clock = AppClock { now },
                )
            advanceUntilIdle()
            viewModel.selectTab(NotificationTab.MESSAGES)
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.counts.messages)

            // Start markAllRead; while it is in flight, two new messages arrive (conv 8 & conv 9)
            // and conv 8 starts its own single-conversation markRead.
            val markAllGate = CompletableDeferred<Unit>()
            messages.markAllGate = markAllGate
            viewModel.markAllRead()
            runCurrent()

            val conv8Claim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 8L,
                        messageIds = listOf(200L),
                        lastMessageId = 200L,
                        lastTimestampMillis = now + 10_000L,
                    ),
                )

            // markAllRead confirms while conv 8's single read is still in flight: the immediate
            // refreshCounts() after confirmMarkAllMessagesRead() is blocked by conv 8's in-flight
            // read and stays 0.
            api.counts = """{"message":2}"""
            markAllGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(0, viewModel.uiState.value.counts.messages)
            assertEquals(0, viewModel.uiState.value.conversations.single().unreadCount)

            // Conv 8 finishes its single read and refreshes counts -> server answers 1 (conv 9).
            // The ViewModel must automatically reload conversations so conv 9 shows its red dot.
            messages.customConversations =
                listOf(
                    MessageConversation(
                        uid = 9L,
                        userName = "peer9",
                        avatarUrl = null,
                        snippet = contentPreview("新消息"),
                        isSnippetMine = false,
                        updatedAtMillis = now + 20_000L,
                        updatedAtText = null,
                        unreadCount = 1,
                        isSystem = false,
                        latestMessageId = 201L,
                    ),
                    MessageConversation(
                        uid = 8L,
                        userName = "peer8",
                        avatarUrl = null,
                        snippet = contentPreview("已读"),
                        isSnippetMine = false,
                        updatedAtMillis = now + 10_000L,
                        updatedAtText = null,
                        unreadCount = 0,
                        isSystem = false,
                        latestMessageId = 200L,
                    ),
                    MessageConversation(
                        uid = 7L,
                        userName = "nssk",
                        avatarUrl = null,
                        snippet = contentPreview("在的"),
                        isSnippetMine = false,
                        updatedAtMillis = now,
                        updatedAtText = null,
                        unreadCount = 0,
                        isSystem = false,
                        latestMessageId = 100L,
                    ),
                )
            api.counts = """{"message":1}"""
            repository.confirmConversationRead(
                uid = 8L,
                lastMessageId = 200L,
                lastTimestampMillis = now + 10_000L,
                callId = conv8Claim.callId,
            )
            repository.refreshCounts()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.counts.messages)
            val rows = viewModel.uiState.value.conversations.associateBy { it.uid }
            assertEquals(1, rows.getValue(9L).unreadCount)
            assertEquals(0, rows.getValue(8L).unreadCount)
            assertEquals(0, rows.getValue(7L).unreadCount)
            assertTrue(viewModel.uiState.value.hasUnread)

            // Also verify the failure path: a second markAllRead overlaps with conv 10's single
            // read, which fails after markAllRead confirms -> conv 10's red dot must appear once
            // its failure releases refreshCounts().
            val secondGate = CompletableDeferred<Unit>()
            messages.markAllGate = secondGate
            viewModel.markAllRead()
            runCurrent()
            val conv10Claim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 10L,
                        messageIds = listOf(300L),
                        lastMessageId = 300L,
                        lastTimestampMillis = now + 30_000L,
                    ),
                )
            secondGate.complete(Unit)
            advanceUntilIdle()
            assertEquals(0, viewModel.uiState.value.counts.messages)

            messages.customConversations =
                listOf(
                    MessageConversation(
                        uid = 10L,
                        userName = "peer10",
                        avatarUrl = null,
                        snippet = contentPreview("未读"),
                        isSnippetMine = false,
                        updatedAtMillis = now + 30_000L,
                        updatedAtText = null,
                        unreadCount = 1,
                        isSystem = false,
                        latestMessageId = 300L,
                    ),
                )
            api.counts = """{"message":1}"""
            repository.failConversationRead(uid = 10L, callId = conv10Claim.callId)
            repository.refreshCounts()
            advanceUntilIdle()

            assertEquals(1, viewModel.uiState.value.counts.messages)
            assertEquals(1, viewModel.uiState.value.conversations.single { it.uid == 10L }.unreadCount)
        }

    @Test
    fun `changing or clearing new conversation query clears stale error and drops in-flight search`() =
        runTest(dispatcher) {
            val bobGate = CompletableDeferred<List<UserSearchResult>>()
            val search =
                object : SearchRepository {
                    override suspend fun searchUsers(query: String): List<UserSearchResult> =
                        when (query) {
                            "fail" -> throw SiteException(SiteError.Network)
                            "bob" -> bobGate.await()
                            else -> emptyList()
                        }

                    override suspend fun resolveMemberUid(name: String): Long? = null
                }
            val viewModel = viewModel(FakeApi("""{}"""), search = search)
            advanceUntilIdle()

            viewModel.showNewConversation()
            viewModel.updateNewConversationQuery("fail")
            viewModel.searchRecipients()
            advanceUntilIdle()
            assertEquals(SiteError.Network, viewModel.uiState.value.newConversation.error)

            // Clearing the input clears the remote error instead of leaving it stuck over local contacts.
            viewModel.updateNewConversationQuery("")
            assertEquals(null, viewModel.uiState.value.newConversation.error)
            assertEquals(emptyList<UserSearchResult>(), viewModel.uiState.value.newConversation.results)

            // An in-flight search whose query is later cleared must not overwrite the empty state.
            viewModel.updateNewConversationQuery("bob")
            viewModel.searchRecipients()
            runCurrent()
            assertTrue(viewModel.uiState.value.newConversation.isSearching)

            viewModel.updateNewConversationQuery("")
            assertFalse(viewModel.uiState.value.newConversation.isSearching)

            bobGate.complete(
                listOf(
                    UserSearchResult(
                        uid = 20L,
                        name = "bob",
                        avatarUrl = null,
                        level = null,
                        bio = null,
                        joinedText = null,
                        topicCount = null,
                        commentCount = null,
                    ),
                ),
            )
            advanceUntilIdle()
            assertEquals(emptyList<UserSearchResult>(), viewModel.uiState.value.newConversation.results)
            assertEquals(null, viewModel.uiState.value.newConversation.error)
            assertFalse(viewModel.uiState.value.newConversation.isSearching)
        }

    private fun viewModel(
        api: FakeApi,
        unread: Boolean = true,
        clock: AppClock = AppClock { 1_785_000_000_000L },
        messages: MessageRepository = NoMessages,
        search: SearchRepository = NoSearch,
        session: SessionRepository = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
    ): NotificationsViewModel {
        val notifications = NotificationRepository(api)
        api.mentionUnread = unread
        return NotificationsViewModel(
            repository = notifications,
            messages = messages,
            search = search,
            session = session,
            clock = clock,
        )
    }
}

/** A conversation list that answers, or refuses to. */
private class FakeMessages(
    var fails: Boolean = false,
    private val unreadCount: Int = 0,
    var latestMessageId: Long? = null,
    var updatedAtMillis: Long = 1_785_000_000_000L,
) : MessageRepository by NoMessages {
    var conversationsGate: CompletableDeferred<Unit>? = null
    var markAllGate: CompletableDeferred<Unit>? = null
    var markAllError: Throwable? = null
    var customConversations: List<MessageConversation>? = null

    override suspend fun conversations(): List<MessageConversation> {
        conversationsGate?.await()
        if (fails) throw SiteException(SiteError.Network)
        customConversations?.let { return it }
        return listOf(
            MessageConversation(
                uid = 7,
                userName = "nssk",
                avatarUrl = null,
                snippet = contentPreview("在的"),
                isSnippetMine = false,
                updatedAtMillis = updatedAtMillis,
                updatedAtText = null,
                unreadCount = unreadCount,
                isSystem = false,
                latestMessageId = latestMessageId,
            ),
        )
    }

    override suspend fun markAllRead() {
        markAllGate?.await()
        markAllError?.let { throw it }
    }
}

private object NoSearch : SearchRepository {
    override suspend fun searchUsers(query: String) = emptyList<UserSearchResult>()

    override suspend fun resolveMemberUid(name: String): Long? = null
}

private object NoMessages : MessageRepository {
    override suspend fun conversations() = emptyList<MessageConversation>()

    override suspend fun thread(uid: Long) =
        MessageThread(uid = uid, userName = "", avatarUrl = null, level = null, messages = emptyList())

    override suspend fun send(
        uid: Long,
        content: String,
        markdown: Boolean,
    ) = null

    override suspend fun markRead(messageIds: List<Long>) = Unit

    override suspend fun markAllRead() = Unit
}

/** The reply row for the same comment 42 the mention row names, as the site sends it. */
private const val REPLY_LIST =
    """{"replyList":[{"id":7,"comment_id":42,"post_id":703863,"floor_id":12,"commenter_name":"nssk",
       "content":"@me [#3](/post-703863-1#3) 还没有这个功能","post_title":"求教如何改用户名","viewed":0}]}"""

private class FakeApi(
    var counts: String,
    /** Empty by default: most cases here are about one group, and an empty list is a valid answer. */
    private val replies: String = """{"replyList":[]}""",
) : JsonApi {
    var countRequests = 0
    var cancelledCounts = 0
    var replyRequests = 0
    var mentionUnread = true
    var countsGate: CompletableDeferred<Unit>? = null
    var countsError: Throwable? = null
    var interactionsGate: CompletableDeferred<Unit>? = null
    val postedPaths = mutableListOf<String>()
    val postedBodies = mutableListOf<String>()

    override suspend fun getJson(path: String, referer: String): String =
        when {
            path.startsWith("/api/notification/unread-count") -> {
                countRequests++
                try {
                    countsGate?.await()
                } catch (cancelled: CancellationException) {
                    cancelledCounts++
                    throw cancelled
                }
                countsError?.let { throw it }
                counts
            }

            path.startsWith("/api/notification/reply-to-me") -> {
                replyRequests++
                interactionsGate?.await()
                replies
            }

            else -> {
                interactionsGate?.await()
                """{"atList":[{"id":1,"comment_id":42,"post_id":703863,"member_id":12,"username":"nssk",
                   "post_title":"求教如何改用户名","viewed":${if (mentionUnread) 0 else 1}}]}"""
            }
        }

    override suspend fun postJson(path: String, body: String, referer: String): String {
        postedPaths += path
        postedBodies += body
        return """{"success":true}"""
    }
}
