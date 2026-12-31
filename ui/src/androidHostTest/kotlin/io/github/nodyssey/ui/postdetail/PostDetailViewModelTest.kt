package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.ThreadPreview
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.html.PostDetailParser
import io.github.nodyssey.data.FakePostRemoteDataSource
import io.github.nodyssey.data.MutableClock
import io.github.nodyssey.data.NoReadingPositions
import io.github.nodyssey.data.OfflineFirstPostRepository
import io.github.nodyssey.data.PostRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.ReactionOutcome
import io.github.nodyssey.data.ReadingPosition
import io.github.nodyssey.data.ReadingPositionStore
import io.github.nodyssey.data.TrackedThreadStore
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.local.toEntity
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.data.settings.PostReplyStyle
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.PostReactions
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.ThreadSnapshot
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Offline-first behaviour of the detail screen, against a real database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PostDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val dispatchers = AppDispatchers(default = dispatcher)
    private val remote = FakePostRemoteDataSource()
    private val clock = MutableClock()
    private lateinit var database: NodeSeekDatabase
    private lateinit var repository: OfflineFirstPostRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        database = inMemoryDatabase(dispatcher)
        repository = OfflineFirstPostRepository(database, remote, clock)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        database.close()
    }

    private val session = MutableStateFlow(SessionState())

    @Test
    fun `reader opened without a preview resolves its total without scrolling to the last page`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 3).copy(
                comments = (if (page == 3) 21..27 else 1..10).map { floor ->
                    FakePostRemoteDataSource.content("floor $floor").copy(floor = "#$floor")
                },
            )
        }
        val vm = viewModel()
        advanceUntilIdle()
        assertNull(vm.uiState.value.readerLastFloor())

        vm.loadReplyCount()
        vm.loadReplyCount()
        advanceUntilIdle()

        assertEquals(27, vm.uiState.value.readerLastFloor())
        assertEquals(27, vm.uiState.value.replyCount)
        assertEquals(1, vm.uiState.value.firstLoadedPage)
        assertEquals(1, vm.uiState.value.lastLoadedPage)
        assertEquals((1..10).map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        assertEquals(listOf(42L to 1, 42L to 3), remote.detailRequests)
    }

    @Test
    fun `a failed count lookup keeps readable content and can be retried`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = listOf(FakePostRemoteDataSource.content("floor").copy(floor = if (page == 2) "#17" else "#1")),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()
        val content = vm.uiState.value.comments
        remote.detailError = SiteException(SiteError.Network)

        vm.loadReplyCount()
        advanceUntilIdle()

        assertEquals(content, vm.uiState.value.comments)
        assertNull(vm.uiState.value.readerLastFloor())
        remote.detailError = null
        vm.loadReplyCount()
        advanceUntilIdle()
        assertEquals(17, vm.uiState.value.readerLastFloor())
    }

    @Test
    fun `a delayed total cannot replace the newer count from a completed reading window`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = listOf(FakePostRemoteDataSource.content("floor").copy(floor = if (page == 2) "#17" else "#1")),
            )
        }
        val count = CompletableDeferred<Int?>()
        val heldRepository = object : PostRepository by repository {
            override suspend fun threadReplyCount(postId: Long): Int? = count.await()
        }
        val vm = PostDetailViewModel(42, heldRepository, session, dispatchers = dispatchers)
        advanceUntilIdle()
        vm.loadReplyCount()
        runCurrent()
        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(17, vm.uiState.value.readerLastFloor())

        count.complete(15)
        advanceUntilIdle()

        assertEquals(17, vm.uiState.value.readerLastFloor())
        assertEquals(17, vm.uiState.value.replyCount)
    }

    @Test
    fun `a blocked deep link resumes its own page only after clearance`() = runTest(dispatcher) {
        remote.detailError = SiteException(SiteError.Cloudflare("https://www.nodeseek.com/post-42-4"))
        val vm = viewModel(initialPage = 4)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.error is SiteError.Cloudflare)
        val before = remote.detailRequests.size

        session.value = SessionState(generation = 1)
        advanceUntilIdle()
        assertEquals(before, remote.detailRequests.size)

        remote.detailError = null
        session.value = SessionState(generation = 2, hasClearance = true, clearanceGeneration = 2)
        advanceUntilIdle()
        assertEquals(listOf(42L to 4), remote.detailRequests.drop(before))
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `cached HTML keeps the featured floor before ordinary replies without fetching again`() = runTest(dispatcher) {
        val html = javaClass.classLoader!!.getResourceAsStream("fixtures/post-703863-1.html")!!.bufferedReader().use { it.readText() }
        val detail = PostDetailParser.parse(html, postId = 42, page = 1)
        assertEquals("#4", detail.comments.first().floor)
        remote.detailResult = { _, _ -> detail }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size

        val vm = viewModel()
        advanceUntilIdle()

        assertEquals(listOf(4, 1, 2, 3, 5, 6, 7, 8, 9, 10).map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        assertTrue(vm.uiState.value.comments.first().isHot)
        assertEquals(requests, remote.detailRequests.size)
        assertEquals(detail.comments.map { it.commentId }.toSet(), vm.uiState.value.comments.map { it.commentId }.toSet())
    }

    @Test
    fun `sorting across loaded pages keeps reply source pages and author filtering aligned`() = runTest(dispatcher) {
        val serverFloors = listOf(listOf(10, 13, 1, 2, 3, 4, 5, 6, 7, 8), listOf(9, 11, 12, 14, 15, 16, 17))
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                body = FakePostRemoteDataSource.content("body").copy(authorUid = 7),
                comments = serverFloors[page - 1].map { floor ->
                    FakePostRemoteDataSource.content("floor $floor").copy(
                        floor = "#$floor",
                        authorUid = if (floor % 2 == 0) 7 else 8,
                    )
                },
            )
        }
        val vm = viewModel()
        advanceUntilIdle()
        assertEquals(serverFloors[0].sorted().map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        vm.loadNextPage()
        advanceUntilIdle()

        val expectedPages = (1..17).map { if (it in serverFloors[0]) 1 else 2 }
        assertEquals((1..17).map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        assertEquals(expectedPages, vm.uiState.value.commentPages)
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertEquals((2..16 step 2).map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        assertEquals((2..16 step 2).map { expectedPages[it - 1] }, vm.uiState.value.commentSourcePages)
        assertEquals(17, vm.uiState.value.readerLastFloor())
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertEquals((1..17).map { "#$it" }, vm.uiState.value.comments.map { it.floor })
        assertEquals(expectedPages, vm.uiState.value.commentPages)
    }

    @Test
    fun `hot floors keep site order and later pages retain their original rows`() = runTest(dispatcher) {
        val laterReply = FakePostRemoteDataSource.content("original reply").copy(commentId = 12, floor = "12")
        val thirdReply = FakePostRemoteDataSource.content("third reply").copy(commentId = 3, floor = "#3", isHot = true)
        val firstReply = FakePostRemoteDataSource.content("first reply").copy(commentId = 1, floor = "#1", isHot = true)
        val regularReply = FakePostRemoteDataSource.content("ordinary reply").copy(commentId = 2, floor = "#2")
        val featured = laterReply.copy(floor = "#12", isHot = true)
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(regularReply, featured, thirdReply, firstReply) else listOf(laterReply),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()

        assertEquals(listOf(1), remote.detailRequests.map { it.second })
        assertEquals(listOf(featured, thirdReply, firstReply, regularReply), vm.uiState.value.comments)
        val firstIndex = requireNotNull(vm.uiState.value.readingIndex)
        assertNull(firstIndex.floorPositions[12])
        assertEquals(3, firstIndex.loadedFloor)
        val firstRead = requireNotNull(database.readMarkDao().find(42))
        assertEquals(3, firstRead.lastSeenCommentCount)
        assertNull(firstRead.commentCount)

        vm.loadNextPage()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(listOf(1, 2), remote.detailRequests.map { it.second })
        assertEquals(listOf(featured, thirdReply, firstReply, regularReply, laterReply), state.comments)
        val originalPosition = requireNotNull(state.readingIndex).floorPositions.getValue(12)
        assertEquals(laterReply, state.comments[originalPosition])
        val lastRead = requireNotNull(database.readMarkDao().find(42))
        assertEquals(12, lastRead.lastSeenCommentCount)
        assertEquals(12, lastRead.commentCount)
        assertEquals(listOf(laterReply), state.comments.filterIndexed { index, _ -> state.matchesFloor(index, 12) })
        assertEquals(listOf(1, 1, 1, 1, 2), state.commentPages)
        assertEquals(state.comments.size, state.comments.indices.map(state::commentKey).toSet().size)
    }

    /**
     * A reply can move across a page boundary while the previous page is still cached. Both pages
     * then contain the same comment id, which used to become the same LazyColumn key twice and
     * crashed the app while the long thread was still loading.
     */
    @Test
    fun `a reply repeated on adjacent pages is drawn once`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            val replies =
                when (page) {
                    1 ->
                        listOf(
                            FakePostRemoteDataSource.content("first").copy(commentId = 13_321_590, floor = "#1"),
                        )

                    else ->
                        listOf(
                            FakePostRemoteDataSource.content("first, repeated by the next page").copy(commentId = 13_321_590, floor = "#1"),
                            FakePostRemoteDataSource.content("second").copy(commentId = 13_321_591, floor = "#2"),
                        )
                }
            FakePostRemoteDataSource.detail(postId, page, commentCount = replies.size, totalPages = 2)
                .copy(comments = replies)
        }
        val vm = viewModel()
        advanceUntilIdle()

        vm.loadNextPage()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(listOf(13_321_590L, 13_321_591L), state.comments.map { it.commentId })
        assertEquals(listOf("#1", "#2"), state.comments.map { it.floor })
        assertEquals(listOf(1, 2), state.commentPages)
    }

    /**
     * The site draws a 置顶 reply above #1 rather than at its own number. Sorting the reading view
     * numerically alone undid that, so the pinned floor was drawn in numeric position like any
     * other reply.
     */
    @Test
    fun `a pinned floor is read above the rest`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            val replies =
                listOf(
                    FakePostRemoteDataSource.content("ordinary").copy(commentId = 1, floor = "#1"),
                    FakePostRemoteDataSource.content("pinned").copy(commentId = 2, floor = "#2", isPinned = true),
                    FakePostRemoteDataSource.content("later").copy(commentId = 3, floor = "#3"),
                )
            FakePostRemoteDataSource.detail(postId, page, commentCount = replies.size)
                .copy(comments = replies)
        }
        val vm = viewModel()
        advanceUntilIdle()

        assertEquals(listOf(2L, 1L, 3L), vm.uiState.value.comments.map { it.commentId })
        assertEquals(listOf("#2", "#1", "#3"), vm.uiState.value.comments.map { it.floor })
    }

    private fun givenAuthorReplies() {
        remote.detailResult = { postId, page ->
            val detail = FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 3)
            detail.copy(
                body = detail.body?.copy(authorUid = 7, isOriginalPoster = true).takeIf { page == 1 },
                comments = detail.comments.mapIndexed { index, comment ->
                    val floor = (page - 1) * 10 + index + 1
                    comment.copy(commentId = floor.toLong(), floor = "#$floor", authorUid = if (index % 3 == 0) 7 else 8, isOriginalPoster = index % 3 == 0)
                },
            )
        }
    }

    @Test
    fun `author filter finds replies outside the current window and preserves their source pages`() = runTest(dispatcher) {
        givenAuthorReplies()
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertTrue(state.onlyAuthor)
        assertFalse(state.isScanningAuthor)
        assertEquals(listOf(2, 1, 3), remote.detailRequests.map { it.second })
        assertEquals(listOf(1, 4, 7, 10, 11, 14, 17, 20, 21, 24, 27, 30).map { "#$it" }, state.comments.map { it.floor })
        assertEquals(List(4) { 1 } + List(4) { 2 } + List(4) { 3 }, state.commentSourcePages)
        assertEquals(List(10) { 1 } + List(2) { 2 }, state.commentPages)
        assertEquals(2, state.totalPages)
        assertEquals(12, state.replyCount)
        assertEquals(30, state.readerLastFloor())
        assertEquals(20, database.readMarkDao().find(42)?.lastSeenCommentCount)
    }

    @Test
    fun `author scan stays in progress until the last replies reach the reader`() = runTest(dispatcher) {
        givenAuthorReplies()
        val publish = CompletableDeferred<Unit>()
        val held = withScreenFilter { snapshot ->
            if (snapshot?.lastLoadedPage == 3) publish.await()
            true
        }
        val vm = PostDetailViewModel(42, held, session, dispatchers = dispatchers)
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()

        assertEquals(1..3, repository.cachedPages(42))
        assertTrue(vm.uiState.value.isScanningAuthor)
        publish.complete(Unit)
        advanceUntilIdle()
        assertEquals("#30", vm.uiState.value.comments.last().floor)
        assertFalse(vm.uiState.value.isScanningAuthor)
    }

    @Test
    fun `refreshing the author filter discovers a new page beyond the cached window`() = runTest(dispatcher) {
        remote.detailResult = { postId, page -> FakePostRemoteDataSource.detail(postId, page, totalPages = 1) }
        val vm = viewModel()
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()

        givenAuthorReplies()
        vm.refresh()
        advanceUntilIdle()

        assertEquals(listOf(1, 1, 2, 3), remote.detailRequests.map { it.second })
        assertEquals(3, vm.uiState.value.authorScanChecked)
        assertEquals("#30", vm.uiState.value.comments.last().floor)
        assertEquals(3, vm.uiState.value.commentSourcePages.last())
    }

    @Test
    fun `leaving author filter restores the unfiltered floor and does not record filtered page numbers`() = runTest(dispatcher) {
        givenAuthorReplies()
        val positions = FakeReadingPositions()
        val vm = viewModel(initialPage = 2, readingPositions = positions)
        advanceUntilIdle()
        vm.recordReadingPosition(2, "#14")
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        vm.recordReadingPosition(1, "#24")
        vm.toggleOnlyAuthor()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.onlyAuthor)
        assertEquals(PendingScroll(2, "#14"), vm.uiState.value.pendingScroll)
        assertEquals(30, vm.uiState.value.comments.size)
        assertEquals(listOf(ReadingPosition(2, "#14")), positions.writes)
    }

    @Test
    fun `leaving author filter cancels outstanding scans`() = runTest(dispatcher) {
        givenAuthorReplies()
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        remote.gate = CompletableDeferred()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isScanningAuthor)
        vm.toggleOnlyAuthor()
        remote.gate!!.complete(Unit)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.onlyAuthor)
        assertFalse(vm.uiState.value.isScanningAuthor)
        assertEquals(listOf(2, 1), remote.detailRequests.map { it.second })
        assertEquals(2..2, repository.cachedPages(42))
    }

    @Test
    fun `failed author scan keeps matching replies and retry finishes the rest`() = runTest(dispatcher) {
        givenAuthorReplies()
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        remote.detailError = SiteException(SiteError.Network)
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertEquals(4, vm.uiState.value.comments.size)
        assertEquals(SiteError.Network, vm.uiState.value.authorScanError)
        assertNull(vm.uiState.value.readerLastFloor())
        remote.detailError = null
        vm.refresh()
        advanceUntilIdle()

        assertNull(vm.uiState.value.authorScanError)
        assertEquals(12, vm.uiState.value.comments.size)
    }

    @Test
    fun `quoted original floor leaves author filter instead of using filtered pagination`() = runTest(dispatcher) {
        givenAuthorReplies()
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        val requests = remote.detailRequests.size
        vm.jumpToFloor("#12")
        advanceUntilIdle()

        assertFalse(vm.uiState.value.onlyAuthor)
        assertEquals(PendingScroll(2, "#12"), vm.uiState.value.pendingScroll)
        assertEquals(requests, remote.detailRequests.size)
    }

    @Test
    fun `same thread link exits author filter and uses the original site page`() = runTest(dispatcher) {
        givenAuthorReplies()
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.totalPages)

        assertTrue(vm.openLinkInPlace("https://www.nodeseek.com/post-42-3"))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.onlyAuthor)
        assertEquals(PendingScroll(3), vm.uiState.value.pendingScroll)
    }

    @Test
    fun `empty author results on an uncached opening post still allow leaving the filter`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, body = null, commentCount = 10, totalPages = 3)
        }
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        remote.detailError = SiteException(SiteError.Network)
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.comments.isEmpty())
        assertTrue(vm.uiState.value.hasContent)
        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.onlyAuthor)
        assertEquals(10, vm.uiState.value.comments.size)
    }

    // Hold or coalesce emissions on the screen observer without delaying independent Room reads.
    private fun withScreenFilter(publish: suspend (ThreadSnapshot?) -> Boolean) = object : PostRepository by repository {
        private var observing = false

        override fun thread(postId: Long): Flow<ThreadSnapshot?> {
            val snapshots = repository.thread(postId)
            if (observing) return snapshots
            observing = true
            return snapshots.filter(publish)
        }
    }

    private fun viewModel(
        postId: Long = 42,
        initialFloor: String? = null,
        initialPage: Int? = null,
        preview: ThreadPreview? = null,
        readingPositions: ReadingPositionStore = NoReadingPositions,
        trackedThreads: TrackedThreadStore? = null,
        profiles: ProfileRepository? = null,
        clock: AppClock = this.clock,
        settings: Flow<UserSettings> = flowOf(UserSettings()),
    ) = PostDetailViewModel(
        postId,
        repository,
        session,
        initialFloor,
        initialPage,
        preview,
        readingPositions = readingPositions,
        trackedThreads = trackedThreads,
        profiles = profiles,
        clock = clock,
        settings = settings,
        dispatchers = dispatchers,
    )

    /**
     * Puts one post in the `posts` table with [commentCount] replies — what a feed refresh leaves
     * behind, and the baseline both the badge and [PostRepository.seenRepliesIfUnread] compare against.
     */
    private suspend fun givenListedPost(
        postId: Long,
        commentCount: Int,
    ) {
        val summary =
            FakePostRemoteDataSource
                .summary(slug = null, page = 1, commentCount = commentCount)
                .copy(postId = postId)
        database.feedDao().upsertPosts(listOf(summary.toEntity(clock.nowMillis())))
    }

    /** A [ReadingPositionStore] a test can seed and then read back, in place of DataStore. */
    private class FakeReadingPositions(
        private var stored: ReadingPosition? = null,
    ) : ReadingPositionStore {
        val writes = mutableListOf<ReadingPosition>()

        override suspend fun readingPosition(postId: Long): ReadingPosition? = stored

        override suspend fun setReadingPosition(
            postId: Long,
            position: ReadingPosition,
        ) {
            stored = position
            writes += position
        }
    }

    /**
     * A thread that answered "登录后查看" a second ago has content now. The freshness window would
     * otherwise suppress the one request that matters.
     */
    @Test
    fun `signing in refetches the thread even inside the cache window`() =
        runTest(dispatcher) {
            val vm = viewModel()
            advanceUntilIdle()
            val requestsBefore = remote.detailRequests.size
            assertTrue("expected an initial fetch", requestsBefore > 0)

            session.value = SessionState(isSignedIn = true, fingerprint = 1, generation = 1)
            advanceUntilIdle()

            assertTrue(
                "expected a refetch, still at $requestsBefore",
                remote.detailRequests.size > requestsBefore,
            )
        }

    /**
     * The title the feed row already showed is the screen's until the thread itself says otherwise.
     *
     * Room answers "nothing cached" for a thread nobody has opened, and that answer used to clear
     * the whole mirrored state — including a title that had just been handed over deliberately. It
     * is also the frame the row's title flies into, so losing it loses the animation.
     */
    @Test
    fun `states the title the list knew before the thread arrives`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 1)
            }
            val gate = CompletableDeferred<Unit>()
            remote.gate = gate

            val vm = viewModel(preview = ThreadPreview(title = "what the row said", authorName = "op"))
            // Let the fetch start and park on the gate, so the assertions below are made against
            // the frame the reader actually sees while the thread is on its way.
            advanceUntilIdle()

            assertEquals("what the row said", vm.uiState.value.title)
            assertFalse("nothing has loaded yet", vm.uiState.value.hasContent)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("thread 42", vm.uiState.value.title)
        }

    @Test
    fun `appends later comment pages into one thread`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel()
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.comments.size)

            vm.loadNextPage()
            advanceUntilIdle()

            assertEquals(4, vm.uiState.value.comments.size)
            assertEquals(2, vm.uiState.value.lastLoadedPage)
            assertTrue(vm.uiState.value.hasNextPage)
        }

    @Test
    fun `stops paging at the last page`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 2)
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.loadNextPage()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.hasNextPage)

            val before = remote.detailRequests.size
            vm.loadNextPage()
            advanceUntilIdle()

            assertEquals(before, remote.detailRequests.size)
        }

    @Test
    fun `prepending keeps later pages and refuses duplicate and opposite direction loads`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 5)
            }
            val vm = viewModel(initialPage = 3)
            advanceUntilIdle()
            val original = vm.uiState.value.comments
            val gate = CompletableDeferred<Unit>()
            remote.gate = gate

            vm.loadPreviousPage()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.isPrepending)
            assertFalse(vm.uiState.value.isAppending)
            vm.loadPreviousPage()
            vm.loadNextPage()
            vm.refreshTail()
            vm.extendToPage(4)
            advanceUntilIdle()
            assertEquals(listOf(42L to 3, 42L to 2), remote.detailRequests)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(2, vm.uiState.value.firstLoadedPage)
            assertEquals(3, vm.uiState.value.lastLoadedPage)
            assertEquals(listOf(2, 2, 3, 3), vm.uiState.value.commentPages)
            assertEquals(original, vm.uiState.value.comments.takeLast(2))
            assertFalse(vm.uiState.value.isPrepending)
        }

    @Test
    fun `a failed prepend leaves the read intact and can be retried`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel(initialPage = 3)
            advanceUntilIdle()
            val original = vm.uiState.value.comments
            remote.detailError = SiteException(SiteError.Network)

            vm.loadPreviousPage()
            advanceUntilIdle()
            assertEquals(SiteError.Network, vm.uiState.value.error)
            assertEquals(original, vm.uiState.value.comments)
            assertEquals(3, vm.uiState.value.firstLoadedPage)
            assertFalse(vm.uiState.value.isPrepending)

            remote.detailError = null
            vm.loadPreviousPage()
            advanceUntilIdle()
            assertNull(vm.uiState.value.error)
            assertEquals(2, vm.uiState.value.firstLoadedPage)
            assertEquals(original, vm.uiState.value.comments.takeLast(2))
        }

    @Test
    fun `backward loading stops at page one without discarding later replies`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel(initialPage = 3)
            advanceUntilIdle()
            repeat(3) {
                vm.loadPreviousPage()
                advanceUntilIdle()
            }

            assertEquals(listOf(42L to 3, 42L to 2, 42L to 1), remote.detailRequests)
            assertEquals(listOf(1, 1, 2, 2, 3, 3), vm.uiState.value.commentPages)
            assertEquals(1, vm.uiState.value.firstLoadedPage)
            assertEquals(3, vm.uiState.value.lastLoadedPage)
        }

    /**
     * The pull past the foot of a finished thread — see [PostDetailViewModel.refreshTail]. It re-reads
     * the last page in place, so the pages the reader scrolled through to get there are still there.
     */
    @Test
    fun `pulling past the end re-reads the last page and keeps the ones above it`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 2)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            assertFalse(vm.uiState.value.hasNextPage)

            // Two replies landed on the last page while it was being read.
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 4, totalPages = 2)
            }
            vm.refreshTail()
            advanceUntilIdle()

            assertEquals(42L to 2, remote.detailRequests.last())
            assertEquals(1, vm.uiState.value.firstLoadedPage)
            assertEquals(2, vm.uiState.value.lastLoadedPage)
            // Page 1 as it was, page 2 as it is now — not a window replaced by its own last page.
            assertEquals(6, vm.uiState.value.comments.size)
        }

    /** While a next page exists the same drag means "load it", and the two must not both fire. */
    @Test
    fun `pulling past the end does nothing while the thread still has a next page`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel()
            advanceUntilIdle()
            val before = remote.detailRequests.size

            vm.refreshTail()
            advanceUntilIdle()

            assertEquals(before, remote.detailRequests.size)
        }

    /** Its own indicator owns the feedback, so neither the top bar nor the append spinner claims it. */
    @Test
    fun `a tail refresh raises only its own indicator`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.refreshTail()
            assertTrue(vm.uiState.value.isRefreshingTail)
            assertFalse(vm.uiState.value.isLoading)
            assertFalse(vm.uiState.value.isAppending)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isRefreshingTail)
            assertNull(vm.uiState.value.error)
        }

    @Test
    fun `a failed tail refresh lowers its indicator and reports the error`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            val vm = viewModel()
            advanceUntilIdle()
            remote.detailError = SiteException(SiteError.Network)

            vm.refreshTail()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isRefreshingTail)
            assertEquals(SiteError.Network, vm.uiState.value.error)
        }

    /** The pull gesture's indicator is its own feedback; it must rise with the load and fall with it. */
    @Test
    fun `a pull refresh raises its indicator and lowers it when the load lands`() =
        runTest(dispatcher) {
            val vm = viewModel()
            advanceUntilIdle()

            vm.pullRefresh()
            assertTrue(vm.uiState.value.isRefreshing)
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isRefreshing)
            assertNull(vm.uiState.value.error)
        }

    @Test
    fun `repeated pulls refresh only the pages feeding nested replies on page one`() = runTest(dispatcher) {
        val root = FakePostRemoteDataSource.content("root").copy(floor = "#1")
        fun reply(text: String) = FakePostRemoteDataSource.content("reply").copy(
            floor = "#15",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("op", "#1", "/post-42-1#1"), InlineNode.Text(text)))),
        )
        val pages = mutableListOf(
            listOf(root),
            listOf(reply("original")),
            listOf(FakePostRemoteDataSource.content("unrelated").copy(floor = "#21")),
        )
        var nextPageGate: CompletableDeferred<Unit>? = null
        remote.detailResult = { postId, page ->
            if (page == 1) remote.gate = nextPageGate
            FakePostRemoteDataSource.detail(postId, page, totalPages = pages.size).copy(comments = pages[page - 1])
        }
        val vm = viewModel()
        advanceUntilIdle()
        repeat(2) {
            vm.loadNextPage()
            advanceUntilIdle()
        }
        fun nested() = requireNotNull(vm.uiState.value.readingIndex).nestedGraph.inlinePodChildren(1).map { it.comment }
        assertEquals(pages[1], nested())

        vm.refreshPage(1)
        advanceUntilIdle()
        assertEquals(pages[1], nested())

        for (current in listOf(pages[1], listOf(reply("edited")), emptyList())) {
            val previous = nested()
            val gate = CompletableDeferred<Unit>()
            nextPageGate = gate
            pages[1] = current + FakePostRemoteDataSource.content("other").copy(floor = "#11")
            remote.detailRequests.clear()
            vm.pullRefresh()
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.lastLoadedPage)
            assertEquals(previous, nested())
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(current, nested())
            assertEquals(listOf(1, 2), remote.detailRequests.map { it.second })
            assertEquals(1..1, repository.cachedPages(42))
        }
    }

    private fun treeReply(floor: Int, parent: Int = 1): PostContent {
        val ref = InlineNode.QuoteRef("op", "#$parent", "/post-42-${NodeSeekSite.pageOfFloor(parent)}#$parent")
        return FakePostRemoteDataSource.content("reply").copy(
            floor = "#$floor",
            commentId = floor.toLong(),
            authorUid = floor.toLong(),
            nodes = listOf(RichNode.Paragraph(listOf(ref))),
        )
    }

    private fun givenTreePages(vararg pages: List<PostContent>) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = pages.size).copy(comments = pages[page - 1])
        }
    }

    @Test
    fun `tree refresh of another page keeps the prior branch while pending and after failure`() = runTest(dispatcher) {
        givenTreePages(
            listOf(FakePostRemoteDataSource.content("one").copy(floor = "#1")),
            listOf(FakePostRemoteDataSource.content("two").copy(floor = "#11")),
            listOf(treeReply(21, 1)),
            listOf(treeReply(31, 11)),
        )
        val vm = viewModel(settings = flowOf(UserSettings(nestedReplyMode = NestedReplyMode.TREE)))
        advanceUntilIdle()
        repeat(2) {
            vm.loadNextPage()
            advanceUntilIdle()
        }
        vm.pullRefresh()
        advanceUntilIdle()
        vm.loadNextPage()
        advanceUntilIdle()
        vm.openConversation(11)
        vm.scanConversationPages()
        advanceUntilIdle()
        vm.closeConversation()
        fun rows() = requireNotNull(vm.uiState.value.readingIndex).treeRows.map { it.floorNumber }
        val original = listOf(1, 21, 11)
        assertEquals(original, rows())
        val gate = CompletableDeferred<Unit>()
        remote.gate = gate
        vm.refreshPage(2)
        advanceUntilIdle()
        assertEquals(original, rows())
        remote.detailError = SiteException(SiteError.Network)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(SiteError.Network, vm.uiState.value.error)
        assertEquals(original, rows())
    }

    @Test
    fun `tree refresh follows the loaded root after peeking an earlier ancestor even when collapsed`() = runTest(dispatcher) {
        givenTreePages(
            listOf(FakePostRemoteDataSource.content("one").copy(floor = "#1")),
            listOf(treeReply(11)),
            listOf(treeReply(21, 11)),
        )
        val vm = viewModel(initialPage = 2, settings = flowOf(UserSettings(nestedReplyMode = NestedReplyMode.TREE)))
        advanceUntilIdle()
        vm.loadNextPage()
        advanceUntilIdle()
        vm.peekQuoteRef(InlineNode.QuoteRef("op", "#1", "/post-42-1#1"), originPage = 2, originFloor = "#11")
        advanceUntilIdle()
        vm.dismissQuotePeek()
        assertEquals(1, vm.uiState.value.readingIndex?.nestedGraph?.rootOf(21))
        vm.toggleTreeBranchCollapsed(11)
        remote.detailRequests.clear()
        vm.refreshPage(2)
        advanceUntilIdle()
        assertEquals(listOf(42L to 2, 42L to 3), remote.detailRequests)
        assertEquals(setOf(21), vm.uiState.value.readingIndex?.foldedFloors)
        vm.toggleTreeBranchCollapsed(11)
        assertEquals(11, vm.uiState.value.readingIndex?.treeRows?.last()?.rootFloor)

        vm.loadPreviousPage()
        advanceUntilIdle()
        assertEquals(1..2, repository.cachedPages(42))
        val rows = requireNotNull(vm.uiState.value.readingIndex).treeRows
        assertEquals(listOf(1, 11, 21), rows.map { it.floorNumber })
        assertEquals(1, rows.last().rootFloor)
        assertEquals(11, rows.last().directParentFloor)
        assertEquals(0, rows.last().extraCrossPageCount)
    }

    @Test
    fun `tree refresh retains author info and accepts new author lookups and pin confirmations`() = runTest(dispatcher) {
        givenTreePages(
            listOf(FakePostRemoteDataSource.content("one").copy(floor = "#1")),
            listOf(treeReply(11, 1), treeReply(12, 1).copy(canPin = true)),
        )
        val calls = mutableListOf<Long>()
        val pins = mutableListOf<Long>()
        val writer = object : PostRepository by repository {
            override suspend fun setCommentPinned(postId: Long, commentId: Long, pinned: Boolean): Boolean {
                pins += commentId
                return pinned
            }
        }
        session.value = SessionState(isSignedIn = true)
        val vm = PostDetailViewModel(
            42,
            writer,
            session,
            settings = flowOf(UserSettings(nestedReplyMode = NestedReplyMode.TREE)),
            profiles = accountProfiles { uid ->
                calls += uid
                UserProfile(uid, "author", "", rank = 0, createdAt = "2026-07-01")
            },
            dispatchers = dispatchers,
        )
        advanceUntilIdle()
        vm.loadNextPage()
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(11))
        advanceUntilIdle()
        vm.pullRefresh()
        advanceUntilIdle()
        assertEquals(setOf(11L), vm.uiState.value.replyAuthors.keys)
        repeat(2) {
            vm.loadVisibleAuthors(setOf(11, 12))
            advanceUntilIdle()
        }
        assertEquals(setOf(11L, 12L), vm.uiState.value.replyAuthors.keys)
        assertEquals(listOf(11L, 12L), calls.filter { it == 11L || it == 12L })
        vm.requestCommentPin(12)
        assertEquals(CommentPinConfirmation(12, true), vm.uiState.value.pinConfirmation)
        assertTrue(pins.isEmpty())
        vm.confirmCommentPin()
        advanceUntilIdle()
        assertEquals(listOf(12L), pins)
    }

    @Test
    fun `tree refresh excludes blocked branches and newly pinned replies on a retained page`() = runTest(dispatcher) {
        val roots = listOf(
            FakePostRemoteDataSource.content("one").copy(floor = "#1"),
            FakePostRemoteDataSource.content("blocked").copy(floor = "#2", isBlocked = true),
        )
        val replies = listOf(treeReply(11, 1), treeReply(12, 2))
        givenTreePages(roots, replies)
        val show = MutableStateFlow(false)
        val vm = PostDetailViewModel(42, repository, session, showBlockedContent = show, dispatchers = dispatchers)
        advanceUntilIdle()
        vm.setNestedReplyMode(NestedReplyMode.TREE)
        vm.loadNextPage()
        advanceUntilIdle()
        givenTreePages(roots, replies + treeReply(13, 1).copy(isPinned = true))
        vm.pullRefresh()
        advanceUntilIdle()
        show.value = true
        advanceUntilIdle()
        assertEquals(listOf(1, 11, 2), vm.uiState.value.readingIndex?.treeRows?.map { it.floorNumber })
    }

    @Test
    fun `tree refresh keeps loaded branches inline until paging takes over`() = runTest(dispatcher) {
        val root = FakePostRemoteDataSource.content("root").copy(floor = "#1", isHot = true)
        val other = FakePostRemoteDataSource.content("other").copy(floor = "#13")
        var secondPage = listOf(treeReply(11), treeReply(12), other)
        var secondPageGate: CompletableDeferred<Unit>? = null
        remote.detailResult = { postId, page ->
            if (page == 1) remote.gate = secondPageGate
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(root) else secondPage,
            )
        }
        val vm = viewModel(settings = flowOf(UserSettings(nestedReplyMode = NestedReplyMode.TREE)))
        advanceUntilIdle()
        fun rows() = requireNotNull(vm.uiState.value.readingIndex).treeRows
        fun children() = rows().filter { it.rootFloor == 1 && it.depth > 0 }.map { it.floorNumber }

        vm.openConversation(1)
        vm.scanConversationPages()
        advanceUntilIdle()
        vm.closeConversation()
        vm.pullRefresh()
        advanceUntilIdle()
        assertEquals(2, rows().single().extraCrossPageCount)

        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf(11, 12), children())

        vm.pullRefresh()
        advanceUntilIdle()
        assertEquals(listOf(11, 12), children())
        assertEquals(listOf(1, 11, 12), rows().map { it.floorNumber })
        assertEquals(1..1, repository.cachedPages(42))

        secondPage = listOf(treeReply(11), other, treeReply(14))
        val gate = CompletableDeferred<Unit>()
        secondPageGate = gate
        vm.refreshPage(1)
        advanceUntilIdle()
        assertEquals(listOf(11, 12), children())
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(11, 14), children())
        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf(1, 11, 14, 13), rows().map { it.floorNumber })
    }

    @Test
    fun `menu refresh targets the visible page and a failed nested refresh does not block paging back`() = runTest(dispatcher) {
        val root = FakePostRemoteDataSource.content("root").copy(floor = "#11")
        val reply = FakePostRemoteDataSource.content("reply").copy(
            floor = "#21",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("op", "#11", "/post-42-2#11"), InlineNode.Text(" reply")))),
        )
        val pages = listOf(FakePostRemoteDataSource.content("first").copy(floor = "#1"), root, reply)
        var failure: SiteError? = null
        remote.detailResult = { postId, page ->
            if (page == 3) failure?.let { throw SiteException(it) }
            FakePostRemoteDataSource.detail(postId, page, totalPages = 3).copy(comments = listOf(pages[page - 1]))
        }
        val vm = viewModel()
        advanceUntilIdle()
        repeat(2) {
            vm.loadNextPage()
            advanceUntilIdle()
        }

        val check = SiteError.SecurityCheck(NodeSeekSite.BASE_URL + "/post-42-3")
        for (error in listOf(SiteError.Network, check)) {
            failure = error
            remote.detailRequests.clear()
            vm.refreshPage(2)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(listOf(2, 3), remote.detailRequests.map { it.second })
            assertEquals(2, state.firstLoadedPage)
            assertEquals(reply, requireNotNull(state.readingIndex).nestedGraph.inlinePodChildren(11).single().comment)
            assertNull(state.error)
            assertEquals(error as? SiteError.SecurityCheck, state.nestedSecurityCheck)
        }
        vm.loadPreviousPage()
        advanceUntilIdle()
        assertNull(vm.uiState.value.nestedSecurityCheck)
        assertEquals(1..2, repository.cachedPages(42))
    }

    @Test
    fun `a failed pull refresh lowers the indicator and reports the error`() =
        runTest(dispatcher) {
            val vm = viewModel()
            advanceUntilIdle()
            remote.detailError = SiteException(SiteError.Network)

            vm.pullRefresh()
            advanceUntilIdle()

            assertFalse(vm.uiState.value.isRefreshing)
            assertEquals(SiteError.Network, vm.uiState.value.error)
        }

    /**
     * The point of phase two: a thread read moments ago paints from the database and issues no
     * request at all.
     */
    @Test
    fun `a freshly cached thread is shown without hitting the network`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)
            val requestsAfterSeeding = remote.detailRequests.size

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(requestsAfterSeeding, remote.detailRequests.size)
            assertEquals(2, vm.uiState.value.comments.size)
            assertNotNull(vm.uiState.value.body)
        }

    private fun detailWithFloors(commentCount: Int) =
        FakePostRemoteDataSource.detail(42, page = 1, commentCount = commentCount).let { detail ->
            detail.copy(
                body = detail.body?.copy(floor = "#0"),
                comments = detail.comments.mapIndexed { index, comment -> comment.copy(floor = "#${index + 1}") },
            )
        }

    @Test
    fun `a jump still lands when Room coalesces the refreshed reply with a reaction`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(1) }
        val refreshed = detailWithFloors(2)
        val coalesced = withScreenFilter { it?.comments != refreshed.comments }
        val vm = PostDetailViewModel(42, coalesced, session, dispatchers = dispatchers)
        advanceUntilIdle()

        remote.detailResult = { _, _ -> refreshed }
        vm.showPublishedReply(2)
        advanceUntilIdle()
        assertNull(vm.uiState.value.pendingScroll)
        assertEquals("#1", vm.uiState.value.comments.last().floor)

        database.postDetailDao().updateReactions(42, refreshed.comments.last().commentId!!) { PostReactions(likeCount = 1) }
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.comments.last().reactions?.likeCount)
        assertEquals(PendingScroll(1, "#2"), vm.uiState.value.pendingScroll)
    }

    @Test
    fun `a notification refetches a fresh cached page when its new reply is missing`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(1) }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size
        remote.detailResult = { _, _ -> detailWithFloors(2) }

        val vm = viewModel(initialFloor = "#2")
        advanceUntilIdle()

        assertEquals(requests + 1, remote.detailRequests.size)
        assertEquals(listOf("#1", "#2"), vm.uiState.value.comments.map { it.floor })
        assertEquals(PendingScroll(page = 1, floor = "#2"), vm.uiState.value.pendingScroll)
    }

    @Test
    fun `a notification to a cached reply keeps the fresh page without a request`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(2) }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size

        val vm = viewModel(initialFloor = "#2")
        advanceUntilIdle()

        assertEquals(requests, remote.detailRequests.size)
        assertEquals(PendingScroll(page = 1, floor = "#2"), vm.uiState.value.pendingScroll)
    }

    @Test
    fun `opening the cached opening floor does not look for it among replies`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(2) }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size

        val vm = viewModel(initialFloor = "#0")
        advanceUntilIdle()

        assertEquals(requests, remote.detailRequests.size)
        assertEquals("#0", vm.uiState.value.body?.floor)
    }

    @Test
    fun `a deleted notification reply is fetched only once even when it stays missing`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(1) }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size

        val vm = viewModel(initialFloor = "#2")
        advanceUntilIdle()

        assertEquals(requests + 1, remote.detailRequests.size)
        assertEquals(listOf("#1"), vm.uiState.value.comments.map { it.floor })
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `an offline notification refresh keeps the cached replies and reports the failure`() = runTest(dispatcher) {
        remote.detailResult = { _, _ -> detailWithFloors(1) }
        repository.refreshThread(postId = 42, page = 1)
        val requests = remote.detailRequests.size
        remote.detailResult = { _, _ -> throw SiteException(SiteError.Network) }

        val vm = viewModel(initialFloor = "#2")
        advanceUntilIdle()

        assertEquals(requests + 1, remote.detailRequests.size)
        assertEquals(listOf("#1"), vm.uiState.value.comments.map { it.floor })
        assertEquals(SiteError.Network, vm.uiState.value.error)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun `replies seen on a thread refresh are not new when the feed catches up`() = runTest(dispatcher) {
        givenListedPost(postId = 42, commentCount = 5)
        remote.detailResult = { _, _ -> detailWithFloors(5) }
        val vm = viewModel()
        advanceUntilIdle()

        remote.detailResult = { _, _ -> detailWithFloors(8) }
        vm.refresh()
        advanceUntilIdle()

        givenListedPost(postId = 42, commentCount = 8)
        assertNull(repository.seenRepliesIfUnread(42))
        assertEquals(8, database.readMarkDao().find(42)?.commentCount)
        givenListedPost(postId = 42, commentCount = 9)
        assertEquals(8, repository.seenRepliesIfUnread(42))
    }

    /**
     * The badge on the row the reader tapped said replies had arrived; the cache window said the
     * thread was fresh. The badge is the one with evidence — see [PostRepository.seenRepliesIfUnread].
     */
    @Test
    fun `a fresh cached thread is refetched when the list says replies arrived`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)
            givenListedPost(postId = 42, commentCount = 1)
            repository.markThreadRead(42)
            // The list refreshes; the row now carries replies this read never saw.
            givenListedPost(postId = 42, commentCount = 4)
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 4, totalPages = 1)
            }

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(4, vm.uiState.value.comments.size)
        }

    /**
     * The reader saw 12 replies; the list now has 15. The thread opens on page 2, where #13 is, and
     * marks #13 as where the new ones begin — read before this visit moves the baseline to 15.
     */
    @Test
    fun `a thread with new replies opens at the first one it has not seen`() =
        runTest(dispatcher) {
            givenListedPost(postId = 42, commentCount = 12)
            repository.markThreadRead(42)
            givenListedPost(postId = 42, commentCount = 15)

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(13, vm.uiState.value.firstNewFloor)
            assertEquals(PendingScroll(page = 2, floor = "#13"), vm.uiState.value.pendingScroll)
        }

    /** A notification names its own floor, and that is where the reader asked to go. */
    @Test
    fun `a named floor wins over the first new reply`() =
        runTest(dispatcher) {
            givenListedPost(postId = 42, commentCount = 12)
            repository.markThreadRead(42)
            givenListedPost(postId = 42, commentCount = 15)

            val vm = viewModel(initialFloor = "#3")
            advanceUntilIdle()

            assertEquals(13, vm.uiState.value.firstNewFloor)
            assertEquals(PendingScroll(page = 1, floor = "#3"), vm.uiState.value.pendingScroll)
        }

    /** Read before anyone replied: every floor is new, so there is no line to draw and no jump. */
    @Test
    fun `a thread read before its first reply opens at the top`() =
        runTest(dispatcher) {
            givenListedPost(postId = 42, commentCount = 0)
            repository.markThreadRead(42)
            givenListedPost(postId = 42, commentCount = 3)

            val vm = viewModel()
            advanceUntilIdle()

            assertNull(vm.uiState.value.firstNewFloor)
            assertNull(vm.uiState.value.pendingScroll)
        }

    /**
     * The last page is on screen, so its replies are read: a followed thread must not announce them
     * on the next poll. A first page of many says nothing about the total and must not move it.
     */
    @Test
    fun `reading a followed thread to its last floor moves what it has been told`() =
        runTest(dispatcher) {
            val tracked = TrackedThreadStore(database.trackedThreadDao(), clock)
            tracked.track(42, "thread 42", commentCount = 1)
            remote.detailResult = { postId, page ->
                val detail = FakePostRemoteDataSource.detail(postId, page, commentCount = 3, totalPages = 1)
                detail.copy(comments = detail.comments.mapIndexed { i, c -> c.copy(floor = "#${i + 1}") })
            }

            viewModel(trackedThreads = tracked)
            advanceUntilIdle()

            assertEquals(listOf(3), tracked.all().map { it.lastKnownCount })
        }

    @Test
    fun `reading only the first page of a followed thread leaves its count alone`() =
        runTest(dispatcher) {
            val tracked = TrackedThreadStore(database.trackedThreadDao(), clock)
            tracked.track(42, "thread 42", commentCount = 1)
            remote.detailResult = { postId, page ->
                val detail = FakePostRemoteDataSource.detail(postId, page, commentCount = 3, totalPages = 5)
                detail.copy(comments = detail.comments.mapIndexed { i, c -> c.copy(floor = "#${i + 1}") })
            }

            viewModel(trackedThreads = tracked)
            advanceUntilIdle()

            assertEquals(listOf(1), tracked.all().map { it.lastKnownCount })
        }

    /** The window is still what suppresses the request when the list has nothing new to report. */
    @Test
    fun `a fresh cached thread the list agrees with is still shown without a request`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)
            givenListedPost(postId = 42, commentCount = 2)
            repository.markThreadRead(42)
            val requestsAfterSeeding = remote.detailRequests.size

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(requestsAfterSeeding, remote.detailRequests.size)
        }

    @Test
    fun `a stale cached thread is shown and then refreshed`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)
            clock.advanceBy(OfflineFirstPostRepository.THREAD_CACHE_TTL_MILLIS + 1)

            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 5, totalPages = 1)
            }
            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(5, vm.uiState.value.comments.size)
        }

    @Test
    fun `removing session data clears a still alive detail entry`() =
        runTest(dispatcher) {
            val source = javaClass.classLoader!!.getResourceAsStream("fixtures/reports/ip-quality.txt")!!.bufferedReader().use { it.readText() }
            val block = RichNode.CodeBlock(source, "ansi")
            val body = FakePostRemoteDataSource.content("report").copy(nodes = listOf(RichNode.Fold("IP", listOf(block))))
            remote.detailResult = { postId, page -> FakePostRemoteDataSource.detail(postId, page, body) }
            repository.refreshThread(postId = 42, page = 1)
            val vm = viewModel()
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.body)
            assertEquals("86.53.*.*", vm.uiState.value.reports.getValue(block).single().report.target)

            repository.clearSessionData()
            advanceUntilIdle()

            assertTrue(vm.uiState.value.reports.isEmpty())
            assertNull(vm.uiState.value.body)
            assertTrue(vm.uiState.value.comments.isEmpty())
            assertEquals(1, vm.uiState.value.lastLoadedPage)
        }

    @Test
    fun `refresh after page three resumes from page two without a gap`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 5)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            assertEquals(3, vm.uiState.value.lastLoadedPage)

            vm.refresh()
            advanceUntilIdle()
            assertEquals(1, vm.uiState.value.lastLoadedPage)

            vm.loadNextPage()
            advanceUntilIdle()

            assertEquals(2, remote.detailRequests.last().second)
            assertEquals(2, vm.uiState.value.lastLoadedPage)
        }

    /** A flaky connection must not throw away content the user is already reading. */
    @Test
    fun `a failed refresh keeps the cached thread on screen`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)
            val vm = viewModel()
            advanceUntilIdle()

            remote.detailError = SiteException(SiteError.Network)
            vm.refresh()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(SiteError.Network, state.error)
            assertEquals(2, state.comments.size)
            assertNotNull(state.body)
        }

    @Test
    fun `an unclassified failure becomes Unknown, not a crash`() =
        runTest(dispatcher) {
            remote.detailError = IllegalStateException("boom")

            val vm = viewModel()
            advanceUntilIdle()

            assertEquals(SiteError.Unknown, vm.uiState.value.error)
        }

    /**
     * Regression: `runCatching` catches `CancellationException` too, so a load cut short by a refresh
     * used to surface a failure the user never caused.
     */
    @Test
    fun `cancelling an in-flight load does not surface an error`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 1, totalPages = 3)
            }
            val vm = viewModel()
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            remote.gate = gate
            vm.loadNextPage()
            // Let it start and park on the gate — otherwise there is nothing to cancel.
            advanceUntilIdle()

            remote.gate = null
            vm.refresh()
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertNull(vm.uiState.value.error)
            assertFalse(vm.uiState.value.isLoading)
            assertFalse(vm.uiState.value.isAppending)
        }

    /**
     * Found on a device in aeroplane mode: opening an uncached post shows nothing but an error, and the
     * thread was still marked read and dimmed in the list as though it had been.
     */
    @Test
    fun `a thread that failed to load and has no cache is not marked read`() =
        runTest(dispatcher) {
            remote.detailError = SiteException(SiteError.Network)

            val vm = viewModel(postId = 42)
            advanceUntilIdle()

            assertNull(vm.uiState.value.body)
            assertEquals(SiteError.Network, vm.uiState.value.error)
            assertNull("marked read despite showing only an error", database.readMarkDao().find(42))
        }

    /** The other half of the same rule: content read from the cache offline does count as read. */
    @Test
    fun `a cached thread read with no network is marked read`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1)
            }
            repository.refreshThread(postId = 42, page = 1)

            remote.detailError = SiteException(SiteError.Network)
            clock.advanceBy(OfflineFirstPostRepository.THREAD_CACHE_TTL_MILLIS + 1)
            val vm = viewModel(postId = 42)
            advanceUntilIdle()

            assertEquals(2, vm.uiState.value.comments.size)
            assertNotNull("cached content was read but not recorded", database.readMarkDao().find(42))
        }

    /**
     * The whole point of the control. Jumping used to walk pages 2, 3, 4 to keep the loaded pages a
     * prefix of the thread, which on a thread of any length is dozens of requests and, against the
     * site's own throttle, a jump that never arrives.
     */
    @Test
    fun `jumping to a distant page fetches that page and nothing else`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val vm = viewModel()
            advanceUntilIdle()
            val requestsBefore = remote.detailRequests.size

            vm.loadPage(30)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(listOf(42L to 30), remote.detailRequests.drop(requestsBefore))
            assertEquals(30, state.firstLoadedPage)
            assertEquals(30, state.lastLoadedPage)
            assertEquals(2, state.comments.size)
            assertEquals(listOf(30, 30), state.commentPages)
            assertEquals(PendingScroll(page = 30), state.pendingScroll)

            vm.onScrollHandled()
            assertNull(vm.uiState.value.pendingScroll)
        }

    /**
     * The editor closes, and the next thing the reader must see is their own reply. `refresh()` used
     * to re-read the window's *first* page here, so on a multi-page thread the new floor stayed out
     * of sight and the only feedback was the sheet closing. The floor's page is re-fetched even when
     * it is the loaded tail — the copy on screen is stale by exactly this reply — and the scroll
     * rides the fetch so the landing is the new floor itself.
     */
    @Test
    fun `a published reply re-fetches its own page and scrolls to the new floor`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 5)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadPage(5)
            advanceUntilIdle()
            val requestsBefore = remote.detailRequests.size

            // Floor #43 lives on page 5 — the loaded tail, on screen and missing this reply.
            vm.showPublishedReply(floor = 43)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(listOf(42L to 5), remote.detailRequests.drop(requestsBefore))
            assertEquals(PendingScroll(page = 5, floor = "#43"), state.pendingScroll)
            assertEquals(5, state.lastLoadedPage)
        }

    @Test
    fun `publishing on a scanned page refreshes that conversation without moving the thread`() = runTest(dispatcher) {
        val root = FakePostRemoteDataSource.content("root").copy(commentId = 1, floor = "#1", authorName = "op")
        fun reply(floor: Int) = FakePostRemoteDataSource.content("reply").copy(
            commentId = floor.toLong(),
            floor = "#$floor",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("op", "#1", "/post-42-1#1"), InlineNode.Text(" reply")))),
        )
        var replies = listOf(reply(21))
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 3).copy(
                comments = when (page) {
                    1 -> listOf(root)
                    3 -> replies
                    else -> emptyList()
                },
            )
        }
        val vm = viewModel()
        advanceUntilIdle()
        vm.openConversation(1)
        vm.scanConversationPages()
        advanceUntilIdle()
        val requestsBefore = remote.detailRequests.size

        replies = replies + reply(22)
        vm.showPublishedReply(22)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(listOf(42L to 3), remote.detailRequests.drop(requestsBefore))
        assertEquals(listOf(21, 22), requireNotNull(state.readingIndex).nestedGraph.conversationChildren(1).map { it.floorNumber })
        assertEquals(22, state.conversationSheet?.publishedFloor)
        assertEquals(1, state.firstLoadedPage)
        assertEquals(1, state.lastLoadedPage)
        assertNull(state.pendingScroll)
    }

    @Test
    fun `publishing in a loaded conversation refreshes the tail without scrolling the parent`() = runTest(dispatcher) {
        remote.detailResult = { postId, page -> FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 1) }
        val vm = viewModel()
        advanceUntilIdle()
        vm.openConversation(1)
        remote.detailResult = { postId, page -> FakePostRemoteDataSource.detail(postId, page, commentCount = 3, totalPages = 1) }
        vm.showPublishedReply(3)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(3, state.comments.size)
        assertEquals(3, state.conversationSheet?.publishedFloor)
        assertNull(state.pendingScroll)
    }

    /** No floor in the site's answer means nothing to land on; the old whole-window refresh stands. */
    @Test
    fun `a published reply without a floor number falls back to refreshing the window`() =
        runTest(dispatcher) {
            val vm = viewModel()
            advanceUntilIdle()
            val requestsBefore = remote.detailRequests.size

            vm.showPublishedReply(floor = null)
            advanceUntilIdle()

            assertEquals(listOf(42L to 1), remote.detailRequests.drop(requestsBefore))
            assertNull(vm.uiState.value.pendingScroll)
        }

    /** The pages either side of the slice are what a reader scrolls into, so they join it. */
    @Test
    fun `paging back from a jumped-to page keeps the page it came from`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadPage(30)
            advanceUntilIdle()

            vm.loadPage(29)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(29, state.firstLoadedPage)
            assertEquals(30, state.lastLoadedPage)
            assertEquals(listOf(29, 29, 30, 30), state.commentPages)
            assertEquals(PendingScroll(page = 29), state.pendingScroll)
        }

    @Test
    fun `jumping to an already loaded page issues no request`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            val requestsBefore = remote.detailRequests.size

            vm.loadPage(1)
            advanceUntilIdle()

            assertEquals(requestsBefore, remote.detailRequests.size)
            assertEquals(PendingScroll(page = 1), vm.uiState.value.pendingScroll)
            assertEquals(2, vm.uiState.value.lastLoadedPage)
        }

    /**
     * Regression: a link back to the thread being read — typically the author's signature — pushed a
     * second copy of the screen, so the tap looked inert and Back needed one extra press per tap.
     */
    @Test
    fun `a link to this same thread jumps in place and any other thread is left to navigation`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val vm = viewModel()
            advanceUntilIdle()

            assertFalse(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-43-1"))
            assertFalse(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/space/42"))
            assertNull(vm.uiState.value.pendingScroll)

            assertTrue(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-42-30"))
            advanceUntilIdle()

            assertEquals(30, vm.uiState.value.firstLoadedPage)
            assertEquals(PendingScroll(page = 30), vm.uiState.value.pendingScroll)
        }

    @Test
    fun `a same-thread comment link scrolls to its floor even when the page is already loaded`() = runTest(dispatcher) {
        val reply = FakePostRemoteDataSource.content("target reply").copy(floor = "#24")
        remote.detailResult = { postId, page ->
            val detail = FakePostRemoteDataSource.detail(postId, page, totalPages = 3)
            if (page == 3) detail.copy(comments = listOf(reply)) else detail
        }
        val vm = viewModel()
        advanceUntilIdle()

        repeat(2) {
            assertTrue(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-42-3#24"))
            advanceUntilIdle()
            assertEquals(PendingScroll(page = 3, floor = "#24"), vm.uiState.value.pendingScroll)
            assertEquals(listOf(reply), vm.uiState.value.comments)
            vm.onScrollHandled()
        }
        assertEquals(listOf(1, 3), remote.detailRequests.map { it.second })
    }

    @Test
    fun `a same-thread link to a new reply refreshes only its loaded page before scrolling`() = runTest(dispatcher) {
        val earlierReply = FakePostRemoteDataSource.content("earlier reply").copy(floor = "#12")
        val cachedReply = FakePostRemoteDataSource.content("cached reply").copy(floor = "#23")
        val linkedReply = FakePostRemoteDataSource.content("new reply").copy(floor = "#24")
        var lastPageReplies = listOf(cachedReply)
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 3).copy(
                comments = if (page == 3) lastPageReplies else listOf(earlierReply),
            )
        }
        val vm = viewModel(initialPage = 2)
        advanceUntilIdle()
        vm.loadNextPage()
        advanceUntilIdle()
        assertEquals(listOf(earlierReply, cachedReply), vm.uiState.value.comments)
        lastPageReplies = listOf(cachedReply, linkedReply)

        assertTrue(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-42-3#24"))
        advanceUntilIdle()

        assertEquals(listOf(2, 3, 3), remote.detailRequests.map { it.second })
        assertEquals(listOf(earlierReply, cachedReply, linkedReply), vm.uiState.value.comments)
        assertEquals(PendingScroll(page = 3, floor = "#24"), vm.uiState.value.pendingScroll)
    }

    /**
     * Regression: the page control sits in the bar at the foot of the list, which is exactly where
     * auto-append runs — so a jump taken from it landed on an in-flight append more often than not,
     * and was dropped without a word. A jump is the reader overriding the append, not queuing behind it.
     */
    @Test
    fun `a jump taken while a page is appending still arrives`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val vm = viewModel()
            advanceUntilIdle()

            val gate = CompletableDeferred<Unit>()
            remote.gate = gate
            vm.loadNextPage()
            // Let it start and park on the gate, so the jump really does land mid-append.
            advanceUntilIdle()
            assertTrue("expected an append in flight", vm.uiState.value.isAppending)

            remote.gate = null
            vm.loadPage(30)
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(30, state.firstLoadedPage)
            assertEquals(30, state.lastLoadedPage)
            assertEquals(PendingScroll(page = 30), state.pendingScroll)
        }

    /**
     * Regression: 上次阅读 went to the far end of what *this* read had loaded, which on a thread just
     * opened is the page already on screen — a button that could not do anything.
     */
    @Test
    fun `the place a previous visit left is offered and returned to`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val vm = viewModel(readingPositions = FakeReadingPositions(ReadingPosition(page = 12, floor = "#231")))
            advanceUntilIdle()

            assertEquals(ReadingPosition(page = 12, floor = "#231"), vm.uiState.value.resumePosition)

            vm.resumeReading()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(12, state.firstLoadedPage)
            assertEquals(PendingScroll(page = 12, floor = "#231"), state.pendingScroll)
        }

    /**
     * The offer is read once and then held: the thread opens at its top, so a resume offer recomputed
     * from the store would be overwritten with page 1 before the reader could reach for it.
     */
    @Test
    fun `reading on records the new place without moving the offer`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 40)
            }
            val positions = FakeReadingPositions(ReadingPosition(page = 12))
            val vm = viewModel(readingPositions = positions)
            advanceUntilIdle()

            vm.recordReadingPosition(3, "#25")
            vm.recordReadingPosition(4, "#31")
            advanceUntilIdle()

            // Debounced: a fling through a page of floors is one write, and it is the last one.
            assertEquals(listOf(ReadingPosition(page = 4, floor = "#31")), positions.writes)
            assertEquals(ReadingPosition(page = 12), vm.uiState.value.resumePosition)
        }

    /** A thread that lost pages between visits still has a last page to come back to. */
    @Test
    fun `a place past the end of a shortened thread lands on its last page`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 3)
            }
            val vm = viewModel(readingPositions = FakeReadingPositions(ReadingPosition(page = 12, floor = "#231")))
            advanceUntilIdle()

            vm.resumeReading()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertEquals(3, state.lastLoadedPage)
            assertEquals(PendingScroll(page = 3), state.pendingScroll)
        }

    /**
     * A reply notification carries `floor_id` and no page at all, which is why this used to strand the
     * reader on page 1 of a thread they had just been told they were @-ed in.
     */
    @Test
    fun `opening on a floor loads the page that floor lives on`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 40)
            }

            val vm = viewModel(initialFloor = "#127")
            advanceUntilIdle()

            // Ten floors a page, #1 opening page 1, so #127 is the seventh floor of page 13.
            assertEquals(listOf(42L to 13), remote.detailRequests)
            assertEquals(13, vm.uiState.value.firstLoadedPage)
            assertEquals(PendingScroll(page = 13, floor = "#127"), vm.uiState.value.pendingScroll)
        }

    /**
     * The gap between "Room has nothing" and "the fetch came back" is where every notification was
     * lost: a thread nobody has cached emits null first, and the branch that clears the screen after a
     * logout was clearing the request to scroll along with it. The test dispatcher normally hides this
     * by finishing the fetch before Room's first emission, so the fetch is held open here — which is
     * what a phone does anyway, for as long as the round trip takes.
     */
    @Test
    fun `the floor survives the empty cache a thread opens in`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 40)
            }
            val gate = CompletableDeferred<Unit>()
            remote.gate = gate

            val vm = viewModel(initialFloor = "#127")
            advanceUntilIdle()

            assertEquals(PendingScroll(page = 13, floor = "#127"), vm.uiState.value.pendingScroll)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(PendingScroll(page = 13, floor = "#127"), vm.uiState.value.pendingScroll)
            assertEquals(13, vm.uiState.value.firstLoadedPage)
        }

    @Test
    fun `a quote pointing at an unloaded floor fetches its page`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 40)
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.jumpToFloor("#35")
            advanceUntilIdle()

            assertEquals(listOf(42L to 1, 42L to 4), remote.detailRequests)
            assertEquals(PendingScroll(page = 4, floor = "#35"), vm.uiState.value.pendingScroll)
        }

    /** A `/post-703863-4` link names its page; opening it at the top throws that away. */
    @Test
    fun `opening a link to a later page starts there`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 2, totalPages = 9)
            }

            val vm = viewModel(initialPage = 4)
            advanceUntilIdle()

            assertEquals(listOf(42L to 4), remote.detailRequests)
            assertEquals(4, vm.uiState.value.firstLoadedPage)
        }

    /** Freshness covers the pages the cache holds; it says nothing about one nobody has fetched. */
    @Test
    fun `a fresh thread is still fetched when the floor is on a page it does not hold`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 40)
            }
            repository.refreshThread(postId = 42, page = 1)
            val requestsBefore = remote.detailRequests.size

            val vm = viewModel(initialFloor = "#55")
            advanceUntilIdle()

            assertEquals(listOf(42L to 6), remote.detailRequests.drop(requestsBefore))
            assertEquals(6, vm.uiState.value.firstLoadedPage)
        }

    /**
     * Two taps on a slow connection must send one request. The site would reject the second with
     * "已经进行过加鸡腿操作", but only after it had already taken the first one's chicken leg — and on
     * an unlucky interleaving it would take two.
     */
    @Test
    fun `will not send a second reaction while one is in flight`() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val reactions = GatedReactionRepository(repository, gate)
            val vm = PostDetailViewModel(42, reactions, session, dispatchers = dispatchers)
            advanceUntilIdle()

            vm.react(commentId = 7L, action = ReactionAction.ChickenLeg)
            advanceUntilIdle()
            vm.react(commentId = 7L, action = ReactionAction.ChickenLeg)
            advanceUntilIdle()

            assertEquals(PendingReaction(7L, ReactionAction.ChickenLeg), vm.uiState.value.pendingReaction)
            assertEquals(1, reactions.calls)

            gate.complete(Unit)
            advanceUntilIdle()
            assertNull(vm.uiState.value.pendingReaction)
        }

    /** The site's own sentence is the message worth showing; ours would only paraphrase a 500. */
    @Test
    fun `surfaces the site's refusal and then clears it`() =
        runTest(dispatcher) {
            val reactions =
                GatedReactionRepository(
                    repository,
                    failure = SiteException(SiteError.Unknown, detail = "鸡腿不足"),
                )
            val vm = PostDetailViewModel(42, reactions, session, dispatchers = dispatchers)
            advanceUntilIdle()

            vm.react(commentId = 7L, action = ReactionAction.ChickenLeg)
            advanceUntilIdle()

            assertEquals("鸡腿不足", vm.uiState.value.reactionFailure?.detail)
            assertNull(vm.uiState.value.pendingReaction)

            vm.onReactionFailureShown()
            assertNull(vm.uiState.value.reactionFailure)
        }

    /**
     * Nothing has said which way the toggle points, so "add" would be a guess — and the guess that
     * loses silently un-collects a thread the reader had already saved.
     */
    @Test
    fun `toggling does nothing while the collection state is unknown`() =
        runTest(dispatcher) {
            val collecting = CollectingRepository(repository)
            val vm = PostDetailViewModel(42, collecting, session, dispatchers = dispatchers)
            advanceUntilIdle()
            assertNull(vm.uiState.value.collected)

            vm.toggleCollect()
            advanceUntilIdle()

            assertEquals(0, collecting.calls.size)
        }

    @Test
    fun `toggling sends the opposite of what the page said`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, collected = true, collectionCount = 7)
            }
            val collecting = CollectingRepository(repository)
            val vm = PostDetailViewModel(42, collecting, session, dispatchers = dispatchers)
            advanceUntilIdle()

            vm.toggleCollect()
            advanceUntilIdle()

            assertEquals(listOf(false), collecting.calls)
        }

    /** A second tap while the first is in flight would send the toggle straight back again. */
    @Test
    fun `a toggle in flight refuses a second tap`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, collected = false, collectionCount = 6)
            }
            val gate = CompletableDeferred<Unit>()
            val collecting = CollectingRepository(repository, gate = gate)
            val vm = PostDetailViewModel(42, collecting, session, dispatchers = dispatchers)
            advanceUntilIdle()

            vm.toggleCollect()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.collectPending)

            vm.toggleCollect()
            advanceUntilIdle()
            assertEquals(1, collecting.calls.size)

            gate.complete(Unit)
            advanceUntilIdle()
            assertFalse(vm.uiState.value.collectPending)
        }

    @Test
    fun `a refused toggle keeps the site's sentence and clears the pending flag`() =
        runTest(dispatcher) {
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, collected = false, collectionCount = 6)
            }
            val collecting =
                CollectingRepository(
                    repository,
                    failure = SiteException(SiteError.Unknown, detail = "收藏夹已满"),
                )
            val vm = PostDetailViewModel(42, collecting, session, dispatchers = dispatchers)
            advanceUntilIdle()

            vm.toggleCollect()
            advanceUntilIdle()

            assertEquals("收藏夹已满", vm.uiState.value.collectFailure?.detail)
            assertFalse(vm.uiState.value.collectPending)

            vm.onCollectFailureShown()
            assertNull(vm.uiState.value.collectFailure)
        }

    @Test
    fun `fetches the opening post author's level and joined days`() =
        runTest(dispatcher) {
            val profiles =
                object : ProfileRepository {
                    override suspend fun profile(refresh: Boolean): UserProfile = error("unused")

                    override suspend fun profile(uid: Long): UserProfile =
                        UserProfile(
                            uid = uid,
                            name = "op",
                            avatarUrl = "",
                            rank = 1,
                            createdAt = "2026-07-01T00:00:00.000Z",
                        )
                }
            val vm = viewModel(profiles = profiles, clock = AppClock { 1_784_980_800_000L })
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.authorLevel)
            assertEquals(24, vm.uiState.value.authorJoinedDays)
        }

    @Test
    fun `reply account lookups are limited to visible authors and reused for repeated replies`() = runTest(dispatcher) {
        givenReplyAuthors()
        val calls = mutableListOf<Long>()
        val profiles = accountProfiles { uid ->
            calls += uid
            UserProfile(uid, "author", "", rank = 0, createdAt = "2026-07-01")
        }
        val vm = viewModel(profiles = profiles, clock = AppClock { 1_784_980_800_000L })
        advanceUntilIdle()
        assertEquals(listOf(7L), calls)
        vm.loadVisibleAuthors(setOf(5, 999, -1))
        advanceUntilIdle()
        assertEquals(listOf(7L, 5L), calls)
        assertEquals(setOf(5L), vm.uiState.value.replyAuthors.keys)
        assertEquals(ReplyAuthorInfo(0, 24), vm.uiState.value.replyAuthors[5])
        vm.loadVisibleAuthors(setOf(5, 6))
        advanceUntilIdle()
        vm.loadVisibleAuthors(emptySet())
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(listOf(7L, 5L, 6L), calls)
        assertEquals(listOf("#1", "#2", "#3", "#4"), vm.uiState.value.comments.map { it.floor })
    }

    @Test
    fun `scrolling away cancels unfinished reply account lookups without preventing a later retry`() = runTest(dispatcher) {
        givenReplyAuthors()
        var attempts = 0
        val gate = CompletableDeferred<Unit>()
        val vm = viewModel(
            profiles = accountProfiles { uid ->
                if (uid == 5L) {
                    attempts++
                    if (attempts == 1) gate.await()
                }
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5))
        runCurrent()
        assertEquals(1, attempts)
        vm.loadVisibleAuthors(setOf(6))
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.uiState.value.replyAuthors[5])
        assertEquals(4, vm.uiState.value.replyAuthors[6]?.level)
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(2, attempts)
        assertEquals(4, vm.uiState.value.replyAuthors[5]?.level)
    }

    @Test
    fun `failed reply account lookups do not affect posts and retry only after cooldown`() = runTest(dispatcher) {
        givenReplyAuthors()
        var attempts = 0
        var fail = true
        val vm = viewModel(
            profiles = accountProfiles { uid ->
                if (uid == 5L) {
                    attempts++
                    if (fail) throw SiteException(SiteError.Http(429))
                }
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(6))
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(1, attempts)
        assertNull(vm.uiState.value.error)
        assertEquals(4, vm.uiState.value.comments.size)
        clock.advanceBy(60_000)
        fail = false
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(2, attempts)
        assertEquals(4, vm.uiState.value.replyAuthors[5]?.level)
        assertNull(vm.uiState.value.replyAuthors[5]?.joinedDays)
    }

    @Test
    fun `a saved account info opt out prevents opening and visible reply profile requests`() = runTest(dispatcher) {
        givenReplyAuthors()
        val settings = MutableStateFlow(UserSettings(showAuthorAccountInfo = false))
        val calls = mutableListOf<Long>()
        val vm = viewModel(
            settings = settings,
            profiles = accountProfiles { uid ->
                calls += uid
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(emptyList<Long>(), calls)
        assertEquals(4, vm.uiState.value.comments.size)

        settings.value = settings.value.copy(showAuthorAccountInfo = true)
        advanceUntilIdle()
        assertEquals(setOf(7L, 5L), calls.toSet())
        assertEquals(2, calls.size)
        assertEquals(4, vm.uiState.value.authorLevel)
        assertEquals(4, vm.uiState.value.replyAuthors[5]?.level)

        settings.value = settings.value.copy(showAuthorAccountInfo = false)
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(6))
        advanceUntilIdle()
        assertEquals(2, calls.size)
    }

    @Test
    fun `disabling account info cancels pending profiles and enabling retries without a failure cooldown`() = runTest(dispatcher) {
        givenReplyAuthors()
        val settings = MutableStateFlow(UserSettings())
        val firstGate = CompletableDeferred<Unit>()
        val retryGate = CompletableDeferred<Unit>()
        val attempts = mutableMapOf<Long, Int>()
        val cancelled = mutableSetOf<Long>()
        val vm = viewModel(
            settings = settings,
            profiles = accountProfiles { uid ->
                val attempt = (attempts[uid] ?: 0) + 1
                attempts[uid] = attempt
                if (attempt == 1) {
                    try {
                        firstGate.await()
                    } finally {
                        if (!firstGate.isCompleted) cancelled += uid
                    }
                } else {
                    retryGate.await()
                }
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5))
        runCurrent()
        assertTrue(vm.uiState.value.isLoadingAuthorInfo)
        assertEquals(setOf(5L), vm.uiState.value.loadingAuthorUids)

        settings.value = settings.value.copy(showAuthorAccountInfo = false)
        runCurrent()
        assertEquals(setOf(7L, 5L), cancelled)
        assertFalse(vm.uiState.value.isLoadingAuthorInfo)
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())

        settings.value = settings.value.copy(showAuthorAccountInfo = true)
        runCurrent()
        assertEquals(mapOf(7L to 2, 5L to 2), attempts)
        assertTrue(vm.uiState.value.isLoadingAuthorInfo)
        assertEquals(setOf(5L), vm.uiState.value.loadingAuthorUids)
        retryGate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingAuthorInfo)
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())
        assertEquals(4, vm.uiState.value.authorLevel)
        assertEquals(4, vm.uiState.value.replyAuthors[5]?.level)
        assertEquals(listOf("#1", "#2", "#3", "#4"), vm.uiState.value.comments.map { it.floor })
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun `disabling multiple account lookups is safe when cancellation completes inline`() = runTest(dispatcher) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        givenReplyAuthors()
        val settings = MutableStateFlow(UserSettings())
        val gate = CompletableDeferred<Unit>()
        val attempts = mutableMapOf<Long, Int>()
        val vm = viewModel(
            settings = settings,
            profiles = accountProfiles { uid ->
                if (uid != 7L) {
                    attempts[uid] = (attempts[uid] ?: 0) + 1
                    gate.await()
                }
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5, 6))
        assertEquals(setOf(5L, 6L), vm.uiState.value.loadingAuthorUids)

        settings.value = settings.value.copy(showAuthorAccountInfo = false)
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())
        settings.value = settings.value.copy(showAuthorAccountInfo = true)
        assertEquals(mapOf(5L to 2, 6L to 2), attempts)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(setOf(5L, 6L), vm.uiState.value.replyAuthors.keys)
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())
    }

    @Test
    fun `immediate cached profiles release their loading jobs and a failed reply remains retryable`() = runTest(dispatcher) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        givenReplyAuthors()
        var attempts = 0
        val vm = viewModel(
            profiles = accountProfiles { uid ->
                if (uid == 5L && ++attempts == 1) throw SiteException(SiteError.Http(429))
                UserProfile(uid, "author", "", rank = 4)
            },
        )
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoadingAuthorInfo)
        vm.loadVisibleAuthors(setOf(5))
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())
        assertNull(vm.uiState.value.replyAuthors[5])
        clock.advanceBy(60_000)
        vm.loadVisibleAuthors(setOf(5))
        assertEquals(2, attempts)
        assertTrue(vm.uiState.value.loadingAuthorUids.isEmpty())
        assertEquals(4, vm.uiState.value.replyAuthors[5]?.level)
    }

    @Test
    fun `changing reply layout settings updates state without re-triggering author profile lookups`() = runTest(dispatcher) {
        givenReplyAuthors()
        val settings = MutableStateFlow(UserSettings(showAuthorAccountInfo = true))
        val calls = mutableListOf<Long>()
        val vm = viewModel(
            settings = settings,
            profiles = accountProfiles { uid ->
                calls += uid
                throw SiteException(SiteError.Http(429))
            },
        )
        advanceUntilIdle()
        vm.loadVisibleAuthors(setOf(5))
        advanceUntilIdle()
        assertEquals(listOf(7L, 5L), calls)
        assertFalse(vm.uiState.value.replyActionsSpread)

        // Advance past the failed reply cooldown so a spurious lookup would actually fire.
        clock.advanceBy(60_000)
        settings.value = settings.value.copy(replyActionsSpread = true, postReplyStyle = PostReplyStyle.ORIGINAL)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.replyActionsSpread)
        assertEquals(PostReplyStyle.ORIGINAL, vm.uiState.value.postReplyStyle)
        assertEquals(listOf(7L, 5L), calls)

        settings.value = settings.value.copy(replyActionsSpread = false)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.replyActionsSpread)
        assertEquals(listOf(7L, 5L), calls)
    }

    @Test
    fun `peeking an unloaded quoted floor leaves the Room window intact and parks a return anchor on jump`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼原文").copy(commentId = 1, floor = "#1", authorName = "轻舟")
        val floor122 = FakePostRemoteDataSource.content("跨页回复").copy(
            commentId = 122,
            floor = "#122",
            authorName = "homelab_er",
            nodes = listOf(
                RichNode.Paragraph(
                    listOf(
                        InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"),
                        InlineNode.Text(" 收到"),
                    ),
                ),
            ),
        )
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 15).copy(
                comments = if (page == 1) listOf(floor1) else listOf(floor122),
            )
        }
        val vm = PostDetailViewModel(42, repository, session, initialPage = 13, dispatchers = dispatchers)
        advanceUntilIdle()
        assertEquals(13..13, repository.cachedPages(42))

        vm.peekQuoteRef(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), originPage = 13, originFloor = "#122")
        advanceUntilIdle()

        val peek = requireNotNull(vm.uiState.value.quotePeek)
        assertFalse(peek.isLoading)
        assertNull(peek.error)
        assertEquals(floor1, peek.content)
        // Out-of-band peek must not disturb the reader's Room window on page 13.
        assertEquals(13..13, repository.cachedPages(42))
        assertEquals(13, vm.uiState.value.firstLoadedPage)
        assertEquals(listOf(122), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1)?.map { it.floorNumber })

        vm.jumpFromQuotePeek()
        advanceUntilIdle()

        assertNull(vm.uiState.value.quotePeek)
        assertEquals(ReturnOrigin(13, "#122"), vm.uiState.value.returnOrigin)
        assertEquals(1, vm.uiState.value.firstLoadedPage)
        assertEquals("#1", vm.uiState.value.pendingScroll?.floor)

        vm.returnToOrigin()
        advanceUntilIdle()

        assertNull(vm.uiState.value.returnOrigin)
        assertEquals(13, vm.uiState.value.firstLoadedPage)
        assertEquals("#122", vm.uiState.value.pendingScroll?.floor)
    }

    @Test
    fun `grouped nested replies map folded floors onto their root slot and unfold when toggled off`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("主回复").copy(commentId = 1, floor = "#1", authorName = "轻舟")
        val floor2 = FakePostRemoteDataSource.content("子回复").copy(
            commentId = 2,
            floor = "#2",
            authorName = "homelab_er",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 同意")))),
        )
        val floor3 = FakePostRemoteDataSource.content("独立楼").copy(commentId = 3, floor = "#3", authorName = "momo")
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(comments = listOf(floor1, floor2, floor3))
        }
        val vm = viewModel()
        advanceUntilIdle()

        val grouped = requireNotNull(vm.uiState.value.readingIndex)
        assertEquals(listOf(0, 2), grouped.visibleIndices)
        assertEquals(0, grouped.floorPositions[1])
        assertEquals(0, grouped.floorPositions[2])
        assertEquals(1, grouped.floorPositions[3])
        assertEquals(3, grouped.loadedFloor)

        vm.toggleNestedReplies()
        advanceUntilIdle()

        assertEquals(NestedReplyMode.OFF, vm.uiState.value.nestedReplyMode)
        val flat = requireNotNull(vm.uiState.value.readingIndex)
        assertEquals(listOf(0, 1, 2), flat.visibleIndices)
        assertEquals(1, flat.floorPositions[2])

        vm.toggleNestedReplies()
        advanceUntilIdle()
        assertEquals(NestedReplyMode.GROUPED, vm.uiState.value.nestedReplyMode)
        assertEquals(listOf(0, 2), requireNotNull(vm.uiState.value.readingIndex).visibleIndices)
    }

    @Test
    fun `conversation scan extends remaining pages so cross-page replies join the open sheet`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "轻舟")
        val floor12 = FakePostRemoteDataSource.content("跨页二楼").copy(
            commentId = 12,
            floor = "#12",
            authorName = "homelab_er",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 补全")))),
        )
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(floor1) else listOf(floor12),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()

        vm.openConversation(1)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1).orEmpty().isEmpty())

        vm.scanConversationPages()
        advanceUntilIdle()

        val children = vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1).orEmpty()
        assertEquals(listOf(12), children.map { it.floorNumber })
        assertTrue(children.single().isCrossPage)
        assertFalse(requireNotNull(vm.uiState.value.conversationSheet).isScanningAllPages)
    }

    @Test
    fun `clearing cached thread on logout discards peeked floors, quote peek, sheet and return anchor`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "轻舟")
        val floor12 = FakePostRemoteDataSource.content("二页").copy(commentId = 12, floor = "#12", authorName = "homelab_er")
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(floor1) else listOf(floor12),
            )
        }
        val vm = PostDetailViewModel(42, repository, session, initialPage = 2, dispatchers = dispatchers)
        advanceUntilIdle()

        vm.peekQuoteRef(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), originPage = 2, originFloor = "#12")
        advanceUntilIdle()
        assertNotNull(vm.uiState.value.quotePeek)

        repository.clearSessionData()
        advanceUntilIdle()

        assertNull(vm.uiState.value.quotePeek)
        assertNull(vm.uiState.value.conversationSheet)
        assertNull(vm.uiState.value.returnOrigin)
        assertTrue(vm.uiState.value.peekedFloors.isEmpty())
    }

    @Test
    fun `scanning earlier page re-roots an open conversation sheet under the newly loaded ancestor`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼根源").copy(commentId = 1, floor = "#1", authorName = "轻舟")
        val floor11 = FakePostRemoteDataSource.content("十一楼").copy(
            commentId = 11,
            floor = "#11",
            authorName = "homelab_er",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 跟进")))),
        )
        val floor12 = FakePostRemoteDataSource.content("十二楼").copy(
            commentId = 12,
            floor = "#12",
            authorName = "过路人",
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("homelab_er", "#11", "/post-42-2#11"), InlineNode.Text(" 再跟进")))),
        )
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(floor1) else listOf(floor11, floor12),
            )
        }
        val vm = PostDetailViewModel(42, repository, session, initialPage = 2, dispatchers = dispatchers)
        advanceUntilIdle()

        vm.openConversation(11)
        advanceUntilIdle()
        assertEquals(11, requireNotNull(vm.uiState.value.conversationSheet).rootFloor)
        assertEquals(listOf(12), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(11)?.map { it.floorNumber })

        vm.scanConversationPages()
        advanceUntilIdle()

        val sheet = requireNotNull(vm.uiState.value.conversationSheet)
        assertEquals(1, sheet.rootFloor)
        assertEquals(11, sheet.highlightFloor)
        assertEquals(listOf(11, 12), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1)?.map { it.floorNumber })
    }

    @Test
    fun `only-author mode keeps non-OP root content and conversation available from quote peek`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("普通用户一楼").copy(commentId = 1, floor = "#1", authorName = "轻舟", authorUid = 9)
        val floor5 = FakePostRemoteDataSource.content("楼主五楼").copy(
            commentId = 5,
            floor = "#5",
            authorName = "op",
            authorUid = 7,
            isOriginalPoster = true,
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 楼主回复")))),
        )
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                body = FakePostRemoteDataSource.content("正文").copy(authorUid = 7, authorName = "op"),
                comments = listOf(floor1, floor5),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()

        vm.toggleOnlyAuthor()
        advanceUntilIdle()
        assertEquals(listOf("#5"), vm.uiState.value.comments.map { it.floor })

        vm.peekQuoteRef(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), originPage = 1, originFloor = "#5")
        advanceUntilIdle()
        assertEquals("#1", vm.uiState.value.quotePeek?.content?.floor)

        vm.openConversation(1)
        advanceUntilIdle()
        val graph = requireNotNull(vm.uiState.value.readingIndex).nestedGraph
        assertEquals(1L, graph.floorContentByNumber[1]?.content?.commentId)
        assertEquals("轻舟", graph.floorContentByNumber[1]?.content?.authorName)
        assertEquals(listOf(5), graph.conversationChildren(1).map { it.floorNumber })
    }

    @Test
    fun `peekQuoteRef ignores references belonging to another post`() = runTest(dispatcher) {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                comments = listOf(FakePostRemoteDataSource.content("本帖一楼").copy(commentId = 1, floor = "#1")),
            )
        }
        val vm = viewModel()
        advanceUntilIdle()

        vm.peekQuoteRef(InlineNode.QuoteRef("他帖作者", "#1", "/post-999-1#1"), originPage = 1, originFloor = "#2")
        advanceUntilIdle()
        assertNull(vm.uiState.value.quotePeek)
    }

    @Test
    fun `reacting to a peeked cross-page floor updates the peek cache reactions immediately`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼").copy(
            commentId = 101,
            floor = "#1",
            authorName = "轻舟",
            reactions = PostReactions(upvoteCount = 40, upvoted = false),
        )
        val floor12 = FakePostRemoteDataSource.content("十二楼").copy(commentId = 112, floor = "#12", authorName = "homelab_er")
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                comments = if (page == 1) listOf(floor1) else listOf(floor12),
            )
        }
        val reactionRepo = GatedReactionRepository(
            delegate = repository,
            outcome = ReactionOutcome(current = 41, coin = null),
        )
        val vm = PostDetailViewModel(42, reactionRepo, session, initialPage = 2, dispatchers = dispatchers)
        advanceUntilIdle()

        vm.peekQuoteRef(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), originPage = 2, originFloor = "#12")
        advanceUntilIdle()
        assertEquals(40, vm.uiState.value.peekedFloors[1]?.content?.reactions?.upvoteCount)

        vm.react(101, ReactionAction.Upvote)
        advanceUntilIdle()

        val updated = requireNotNull(vm.uiState.value.peekedFloors[1]?.content?.reactions)
        assertEquals(41, updated.upvoteCount)
        assertTrue(updated.upvoted)
        assertEquals(41, vm.uiState.value.readingIndex?.nestedGraph?.floorContentByNumber?.get(1)?.content?.reactions?.upvoteCount)
    }

    @Test
    fun `disabling nested replies keeps ReadingIndex nestedGraph uninitialized until explicitly opened`() = runTest(dispatcher) {
        val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "轻舟", authorUid = 11)
        val floor2 = FakePostRemoteDataSource.content("二楼").copy(
            commentId = 2,
            floor = "#2",
            authorName = "homelab_er",
            authorUid = 12,
            nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 同意")))),
        )
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                comments = listOf(floor1, floor2),
            )
        }
        val settingsFlow = MutableStateFlow(UserSettings(nestedReplyMode = NestedReplyMode.OFF))
        val vm = PostDetailViewModel(42, repository, session, settings = settingsFlow, dispatchers = dispatchers)
        advanceUntilIdle()

        val state = vm.uiState.value
        val index = requireNotNull(state.readingIndex)
        assertEquals(NestedReplyMode.OFF, state.nestedReplyMode)
        assertFalse(index.isNestedGraphInitialized)

        val visibleUids = state.visibleReplyAuthorUids(setOf(1L), index)
        assertEquals(setOf(11L), visibleUids)
        assertFalse(index.isNestedGraphInitialized)

        vm.openConversation(1)
        advanceUntilIdle()
        assertTrue(requireNotNull(vm.uiState.value.readingIndex).isNestedGraphInitialized)
        assertEquals(listOf(2), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1)?.map { it.floorNumber })
    }

    @Test
    fun `scanning conversation pages leaves Room and tracked baseline untouched even after recreating ViewModel`() =
        runTest(dispatcher) {
            val tracked = TrackedThreadStore(database.trackedThreadDao(), clock)
            tracked.track(42, "thread 42", commentCount = 10)
            remote.detailResult = { postId, page ->
                val start = (page - 1) * 10 + 1
                val detail = FakePostRemoteDataSource.detail(postId, page, commentCount = 10, totalPages = 3)
                detail.copy(
                    comments = detail.comments.mapIndexed { i, c ->
                        val floorNum = start + i
                        val nodes =
                            if (floorNum == 30) {
                                listOf(
                                    RichNode.Paragraph(
                                        listOf(
                                            InlineNode.QuoteRef("tester", "#1", "/post-$postId-1#1"),
                                            InlineNode.Text(" 跨页尾楼回复"),
                                        ),
                                    ),
                                )
                            } else {
                                c.nodes
                            }
                        c.copy(
                            commentId = 1000L + floorNum,
                            floor = "#$floorNum",
                            nodes = nodes,
                            reactions = PostReactions(upvoteCount = 1, upvoted = false),
                        )
                    },
                )
            }
            val vm = viewModel(trackedThreads = tracked)
            advanceUntilIdle()
            assertEquals(listOf(10), tracked.all().map { it.lastKnownCount })

            // Scan all pages from inside the conversation drawer while the reader is still on page 1.
            vm.openConversation(1)
            vm.scanConversationPages()
            advanceUntilIdle()
            val index = requireNotNull(vm.uiState.value.readingIndex)
            assertEquals(listOf(30), index.nestedGraph.conversationChildren(1).map { it.floorNumber })
            assertEquals(3, index.threadLoadedPageCount)
            assertEquals(1, vm.uiState.value.lastLoadedPage)
            assertEquals(1..1, repository.cachedPages(42))
            assertEquals(listOf(10), tracked.all().map { it.lastKnownCount })

            // Closing the sheet, reacting on page 1, and even exiting and re-entering the thread
            // with a fresh ViewModel on the same Room database must still preserve baseline #10.
            vm.closeConversation()
            advanceUntilIdle()
            vm.react(1001L, ReactionAction.Upvote)
            advanceUntilIdle()
            assertEquals(listOf(10), tracked.all().map { it.lastKnownCount })

            val reentered = viewModel(trackedThreads = tracked)
            advanceUntilIdle()
            assertEquals(1, reentered.uiState.value.lastLoadedPage)
            assertEquals(listOf(10), tracked.all().map { it.lastKnownCount })

            // Once the reader actually navigates to page 3, the tracked baseline advances to #30.
            reentered.loadPage(3)
            advanceUntilIdle()
            assertEquals(listOf(30), tracked.all().map { it.lastKnownCount })
        }

    @Test
    fun `refreshing the thread clears stale peeked floors and re-peeking a page drops deleted floors`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "轻舟")
            val floor12 = FakePostRemoteDataSource.content("十二楼保留").copy(
                commentId = 12,
                floor = "#12",
                authorName = "u12",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 保留")))),
            )
            val floor13 = FakePostRemoteDataSource.content("十三楼稍后被删").copy(
                commentId = 13,
                floor = "#13",
                authorName = "u13",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("轻舟", "#1", "/post-42-1#1"), InlineNode.Text(" 将删")))),
            )
            var page2Comments = listOf(floor12, floor13)
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                    comments = if (page == 1) listOf(floor1) else page2Comments,
                )
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.openConversation(1)
            vm.scanConversationPages()
            advanceUntilIdle()
            assertEquals(listOf(12, 13), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1)?.map { it.floorNumber })

            // Server deletes #13 from page 2; refreshing the thread invalidates stale peeked floors.
            page2Comments = listOf(floor12)
            vm.closeConversation()
            vm.refresh()
            advanceUntilIdle()
            assertTrue(vm.uiState.value.peekedFloors.isEmpty())
            assertTrue(vm.uiState.value.scannedConversationPages.isEmpty())

            // Re-scanning page 2 populates only the surviving #12 without reviving deleted #13.
            vm.openConversation(1)
            vm.scanConversationPages()
            advanceUntilIdle()
            assertEquals(listOf(12), vm.uiState.value.readingIndex?.nestedGraph?.conversationChildren(1)?.map { it.floorNumber })
        }

    @Test
    fun `switching to tree mode collapses branches and auto-expands ancestors when jumping to a hidden descendant`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "路远湖平")
            val floor2 = FakePostRemoteDataSource.content("二楼").copy(commentId = 2, floor = "#2", authorName = "feelym")
            val floor3 = FakePostRemoteDataSource.content("三楼").copy(
                commentId = 3,
                floor = "#3",
                authorName = "kyrie",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("路远湖平", "#1", "/post-42-1#1"), InlineNode.Text(" 回复一楼")))),
            )
            val floor5 = FakePostRemoteDataSource.content("五楼").copy(
                commentId = 5,
                floor = "#5",
                authorName = "路远湖平",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("kyrie", "#3", "/post-42-1#3"), InlineNode.Text(" 回复三楼")))),
            )
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                    comments = listOf(floor1, floor2, floor3, floor5),
                )
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            advanceUntilIdle()
            val expanded = requireNotNull(vm.uiState.value.readingIndex)
            assertEquals(NestedReplyMode.TREE, vm.uiState.value.nestedReplyMode)
            assertEquals(listOf(1, 3, 5, 2), expanded.treeRows.map { it.floorNumber })

            vm.toggleTreeBranchCollapsed(3)
            advanceUntilIdle()
            val collapsed = requireNotNull(vm.uiState.value.readingIndex)
            assertEquals(listOf(1, 3, 2), collapsed.treeRows.map { it.floorNumber })
            assertEquals(setOf(5), collapsed.foldedFloors)
            assertEquals(1, collapsed.floorPositions[5])

            // Jumping to hidden #5 expands its collapsed ancestor #3 and targets #5 directly.
            vm.jumpToFloor("#5")
            advanceUntilIdle()
            val afterJump = vm.uiState.value
            assertTrue(afterJump.collapsedTreeFloors.isEmpty())
            val restored = requireNotNull(afterJump.readingIndex)
            assertEquals(listOf(1, 3, 5, 2), restored.treeRows.map { it.floorNumber })
            assertEquals(2, restored.floorPositions[5])
            assertEquals(PendingScroll(page = 1, floor = "#5"), afterJump.pendingScroll)
        }

    @Test
    fun `publishing a reply under a collapsed tree root expands that root after reload and lands on the new floor`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor2 = FakePostRemoteDataSource.content("二楼").copy(
                commentId = 2,
                floor = "#2",
                authorName = "u2",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 旧回复")))),
            )
            val floor3 = FakePostRemoteDataSource.content("三楼").copy(
                commentId = 3,
                floor = "#3",
                authorName = "me",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 刚发的回复")))),
            )
            var published = false
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                    comments = if (published) listOf(floor1, floor2, floor3) else listOf(floor1, floor2),
                )
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(listOf(1), requireNotNull(vm.uiState.value.readingIndex).treeRows.map { it.floorNumber })

            // Publish #3 replying to collapsed #1: #3 is unknown until the page reloads.
            published = true
            vm.showPublishedReply(3)
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 2, 3), index.treeRows.map { it.floorNumber })
            assertEquals(2, index.floorPositions[3])
            assertEquals(PendingScroll(page = 1, floor = "#3"), state.pendingScroll)
        }

    @Test
    fun `cross-page jump to an unloaded child of a collapsed root expands the root once the page arrives`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor2 = FakePostRemoteDataSource.content("二楼").copy(
                commentId = 2,
                floor = "#2",
                authorName = "u2",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 同页子回复")))),
            )
            val floor11 = FakePostRemoteDataSource.content("十一楼").copy(
                commentId = 11,
                floor = "#11",
                authorName = "u11",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 跨页子回复")))),
            )
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                    comments = if (page == 1) listOf(floor1, floor2) else listOf(floor11),
                )
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(setOf(1), vm.uiState.value.collapsedTreeFloors)

            // Jump to unloaded #11 on page 2 while #1 is collapsed.
            vm.jumpToFloor("#11")
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 2, 11), index.treeRows.map { it.floorNumber })
            assertEquals(2, index.floorPositions[11])
            assertEquals(PendingScroll(page = 2, floor = "#11"), state.pendingScroll)
        }

    @Test
    fun `opening a page link expands collapsed tree ancestors when every reply on that page is hidden`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor11 = FakePostRemoteDataSource.content("十一楼").copy(
                commentId = 11,
                floor = "#11",
                authorName = "u11",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 第二页子回复1")))),
            )
            val floor12 = FakePostRemoteDataSource.content("十二楼").copy(
                commentId = 12,
                floor = "#12",
                authorName = "u12",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 第二页子回复2")))),
            )
            val floor21 = FakePostRemoteDataSource.content("二十一楼").copy(commentId = 21, floor = "#21", authorName = "u21")
            remote.detailResult = { postId, page ->
                val comments = when (page) {
                    1 -> listOf(floor1)
                    2 -> listOf(floor11, floor12)
                    else -> listOf(floor21)
                }
                FakePostRemoteDataSource.detail(postId, page, totalPages = 3).copy(comments = comments)
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(listOf(1, 21), requireNotNull(vm.uiState.value.readingIndex).treeRows.map { it.floorNumber })

            // Open page 2 while #1 is collapsed: #1 must expand so landing hits #11 instead of #21.
            assertTrue(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-42-2"))
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 11, 12, 21), index.treeRows.map { it.floorNumber })
            assertEquals(PendingScroll(page = 2, floor = null), state.pendingScroll)
            assertEquals(1, index.floorPositions[11])
            assertEquals(3, state.firstIndexOfPage(2, index))
        }

    @Test
    fun `loading an adjoining page whose replies are all under a collapsed root expands that root upon arrival`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor2 = FakePostRemoteDataSource.content("二楼").copy(
                commentId = 2,
                floor = "#2",
                authorName = "u2",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 同页子回复")))),
            )
            val floor11 = FakePostRemoteDataSource.content("十一楼").copy(
                commentId = 11,
                floor = "#11",
                authorName = "u11",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 跨页子回复")))),
            )
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                    comments = if (page == 1) listOf(floor1, floor2) else listOf(floor11),
                )
            }
            val vm = viewModel()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(setOf(1), vm.uiState.value.collapsedTreeFloors)

            // Jump to unloaded page 2 while #1 is collapsed; once page 2 arrives, #1 must uncollapse.
            vm.loadPage(2)
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 2, 11), index.treeRows.map { it.floorNumber })
            assertEquals(2, index.floorPositions[11])
            assertEquals(4, state.firstIndexOfPage(2, index))
        }

    @Test
    fun `jumping to a deleted floor expands the next surviving collapsed reply instead of skipping to a later visible floor`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor12 = FakePostRemoteDataSource.content("十二楼").copy(
                commentId = 12,
                floor = "#12",
                authorName = "u12",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 被折叠的下一楼")))),
            )
            val floor13 = FakePostRemoteDataSource.content("十三楼").copy(commentId = 13, floor = "#13", authorName = "u13")
            remote.detailResult = { postId, page ->
                FakePostRemoteDataSource.detail(postId, page, totalPages = 2).copy(
                    comments = if (page == 1) listOf(floor1) else listOf(floor12, floor13),
                )
            }
            val vm = viewModel()
            advanceUntilIdle()
            vm.loadNextPage()
            advanceUntilIdle()

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(listOf(1, 13), requireNotNull(vm.uiState.value.readingIndex).treeRows.map { it.floorNumber })

            // #11 was deleted; #12 is the next surviving floor and must be exposed instead of landing on #13.
            vm.jumpToFloor("#11")
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 12, 13), index.treeRows.map { it.floorNumber })
            assertEquals(1, index.floorPositions[12])
        }

    @Test
    fun `opening an empty page expands the next surviving page and lands on it instead of a later root page`() =
        runTest(dispatcher) {
            val floor1 = FakePostRemoteDataSource.content("一楼").copy(commentId = 1, floor = "#1", authorName = "u1")
            val floor21 = FakePostRemoteDataSource.content("二十一楼").copy(
                commentId = 21,
                floor = "#21",
                authorName = "u21",
                nodes = listOf(RichNode.Paragraph(listOf(InlineNode.QuoteRef("u1", "#1", "/post-42-1#1"), InlineNode.Text(" 第三页子回复")))),
            )
            val floor31 = FakePostRemoteDataSource.content("三十一楼").copy(commentId = 31, floor = "#31", authorName = "u31")
            remote.detailResult = { postId, page ->
                val comments = when (page) {
                    1 -> listOf(floor1)
                    2 -> emptyList()
                    3 -> listOf(floor21)
                    else -> listOf(floor31)
                }
                FakePostRemoteDataSource.detail(postId, page, totalPages = 4).copy(comments = comments)
            }
            val vm = viewModel()
            advanceUntilIdle()
            repeat(3) {
                vm.loadNextPage()
                advanceUntilIdle()
            }

            vm.setNestedReplyMode(NestedReplyMode.TREE)
            vm.toggleTreeBranchCollapsed(1)
            advanceUntilIdle()
            assertEquals(listOf(1, 31), requireNotNull(vm.uiState.value.readingIndex).treeRows.map { it.floorNumber })

            // Page 2 has no replies; opening page 2 must expand #1 and land on page 3's #21, not page 4's #31.
            assertTrue(vm.openLinkInPlace(NodeSeekSite.BASE_URL + "/post-42-2"))
            advanceUntilIdle()

            val state = vm.uiState.value
            val index = requireNotNull(state.readingIndex)
            assertTrue(state.collapsedTreeFloors.isEmpty())
            assertEquals(listOf(1, 21, 31), index.treeRows.map { it.floorNumber })
            assertEquals(3, state.firstIndexOfPage(2, index))
        }

    private fun givenReplyAuthors() {
        remote.detailResult = { postId, page ->
            FakePostRemoteDataSource.detail(postId, page, totalPages = 1).copy(
                body = FakePostRemoteDataSource.content("body").copy(authorUid = 7),
                comments = listOf(5L, 6L, 5L, 8L).mapIndexed { index, uid ->
                    FakePostRemoteDataSource.content("reply $index").copy(authorUid = uid, floor = "#${index + 1}")
                },
            )
        }
    }

    private fun accountProfiles(fetch: suspend (Long) -> UserProfile): ProfileRepository = object : ProfileRepository {
        override suspend fun profile(refresh: Boolean): UserProfile = error("unused")

        override suspend fun profile(uid: Long): UserProfile = fetch(uid)
    }
}

/** The same trick as [GatedReactionRepository] for the star: a real thread, a recorded toggle. */
private class CollectingRepository(
    private val delegate: PostRepository,
    private val gate: CompletableDeferred<Unit>? = null,
    private val failure: Throwable? = null,
) : PostRepository by delegate {
    val calls = mutableListOf<Boolean>()

    override suspend fun setCollected(
        postId: Long,
        collected: Boolean,
    ) {
        calls += collected
        gate?.await()
        failure?.let { throw it }
    }
}

/** Delegates the thread to a real repository and only stands in for the write. */
private class GatedReactionRepository(
    private val delegate: PostRepository,
    private val gate: CompletableDeferred<Unit>? = null,
    private val failure: Throwable? = null,
    private val outcome: ReactionOutcome = ReactionOutcome(current = -1, coin = null),
) : PostRepository by delegate {
    var calls = 0

    override suspend fun react(
        postId: Long,
        commentId: Long,
        action: ReactionAction,
    ): ReactionOutcome {
        calls++
        gate?.await()
        failure?.let { throw it }
        return outcome
    }
}
