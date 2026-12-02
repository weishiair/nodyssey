package io.github.nodyssey.ui.postlist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.LoadType
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import io.github.nodyssey.data.Board
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.model.FeedSort
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.PageJumpRail
import io.github.nodyssey.ui.navigation.FloatingGlassTestContent
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screen-level tests for the list.
 *
 * These run on Robolectric so CI needs no emulator, and they exercise the *stateless* screen with
 * hand-built [PagingData] — the Route/Screen split is what makes that possible.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// The design targets a 360×800dp compact phone; Robolectric's default window is far
// shorter than any real device and would fail screens that fit fine in the hand.
@Config(qualifiers = "w360dp-h800dp")
class PostListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val boards =
        listOf(
            Board(null, "综合", null),
            Board("daily", "日常", null),
            Board("tech", "技术", null),
        )

    private fun feedPost(
        postId: Long,
        title: String,
        page: Int? = null,
    ) = FeedPost(
        summary =
        PostSummary(
            postId = postId,
            title = title,
            authorName = "tester",
            authorUid = 1,
            avatarUrl = null,
            categoryTitle = "日常",
            categorySlug = "daily",
            viewCount = 100,
            commentCount = 12,
            lastActiveText = "1分钟前",
            lastActiveTitle = null,
            isPinned = false,
            isLocked = false,
            isAwarded = false,
        ),
        isRead = false,
        newCommentCount = 0,
        page = page,
    )

    /** Renders the screen with a paging stream in an explicit load state. */
    private fun setScreen(
        posts: List<FeedPost>,
        refresh: LoadState = LoadState.NotLoading(false),
        append: LoadState = LoadState.NotLoading(true),
        state: PostListUiState = PostListUiState(boards = boards),
        onBoardClick: (String?) -> Unit = {},
        onRecoverInBrowser: (String) -> Unit = {},
        onOpenBrowser: (String) -> Unit = {},
        onGoToPage: (Int) -> Unit = {},
        onFindPageRow: suspend (Int) -> Int? = { null },
        feedStates: HomeFeedStates? = null,
    ) {
        composeRule.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = refresh,
                    append = append,
                    state = state,
                    onPostClick = {},
                    onBoardClick = onBoardClick,
                    onSortChange = {},
                    onRecoverInBrowser = onRecoverInBrowser,
                    onOpenBrowser = onOpenBrowser,
                    onGoToPage = onGoToPage,
                    onFindPageRow = onFindPageRow,
                    feedStates = feedStates ?: rememberSaveable(saver = HomeFeedStates.Saver) { HomeFeedStates() },
                )
            }
        }
    }

    @Composable
    private fun ScreenUnderTest(
        posts: List<FeedPost>,
        refresh: LoadState,
        append: LoadState,
        state: PostListUiState,
        feedStates: HomeFeedStates? = null,
        onPostClick: (FeedPost) -> Unit,
        onBoardClick: (String?) -> Unit,
        onSortChange: (FeedSort) -> Unit,
        onRecoverInBrowser: (String) -> Unit,
        onOpenBrowser: (String) -> Unit = {},
        reselectRequests: Int = 0,
        onGoToPage: (Int) -> Unit = {},
        onFindPageRow: suspend (Int) -> Int? = { null },
    ) {
        // Remembered rather than rebuilt: the pager asks for a board's rows every time the page
        // recomposes, and a new flow instance each time would hand back a new presenter each time.
        val feed =
            remember(posts, refresh, append) {
                flowOf(
                    PagingData.from(
                        data = posts,
                        sourceLoadStates =
                        LoadStates(
                            refresh = refresh,
                            prepend = LoadState.NotLoading(true),
                            append = append,
                        ),
                    ),
                )
            }
        PostListScreen(
            state = state,
            // Every board shows the same rows here; which board is selected is what the tests vary.
            postsFor = { feed.collectAsLazyPagingItems() },
            feedStates = feedStates ?: rememberSaveable(saver = HomeFeedStates.Saver) { HomeFeedStates() },
            onPostClick = onPostClick,
            onBoardClick = onBoardClick,
            onSortChange = onSortChange,
            onSignInClick = {},
            onRecoverInBrowser = onRecoverInBrowser,
            onOpenBrowser = onOpenBrowser,
            onGoToPage = onGoToPage,
            onFindPageRow = onFindPageRow,
            reselectRequests = reselectRequests,
        )
    }

    /**
     * 左右滑动切换板块: the boards are pages, in the strip's own order, so 综合 steps to 日常 rather
     * than to whichever board the site happens to list second.
     */
    @Test
    fun `swiping the feed sideways selects the next board`() {
        var slug: String? = "unset"
        setScreen((1..40).map { feedPost(it.toLong(), "post $it") }, onBoardClick = { slug = it })

        feedList().performTouchInput { swipeLeft() }
        composeRule.waitForIdle()

        assertEquals("daily", slug)
    }

    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `a board still reading cached rows does not offer to leave as if it were empty`() {
        val cacheRead = CompletableDeferred<Unit>()
        val cachedPost = feedPost(1, "cached post")
        val pager =
            Pager(
                config = PagingConfig(pageSize = 20, enablePlaceholders = false),
                remoteMediator =
                object : RemoteMediator<Int, FeedPost>() {
                    override suspend fun initialize(): InitializeAction = InitializeAction.SKIP_INITIAL_REFRESH

                    override suspend fun load(loadType: LoadType, state: PagingState<Int, FeedPost>): MediatorResult =
                        MediatorResult.Success(endOfPaginationReached = true)
                },
            ) {
                object : PagingSource<Int, FeedPost>() {
                    override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                        cacheRead.await()
                        return LoadResult.Page(data = listOf(cachedPost), prevKey = null, nextKey = null)
                    }
                }
            }
        lateinit var items: LazyPagingItems<FeedPost>
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val feed = remember(scope) { pager.flow.cachedIn(scope) }
            PlazaTheme {
                items = feed.collectAsLazyPagingItems()
                PostListScreen(
                    state = PostListUiState(boards = boards, categorySlug = "daily"),
                    postsFor = { items },
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { items.loadState.mediator?.refresh is LoadState.NotLoading }
        assertTrue(items.loadState.source.refresh is LoadState.Loading)
        composeRule.onNodeWithText("换个版块").assertDoesNotExist()

        composeRule.runOnIdle { cacheRead.complete(Unit) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(cachedPost.summary.title).assertIsDisplayed()
    }

    /** There is nothing before 综合 to swipe to, and the pager simply springs back. */
    @Test
    fun `swiping back from the first board stays put`() {
        var reported: String? = "unset"
        setScreen((1..40).map { feedPost(it.toLong(), "post $it") }, onBoardClick = { reported = it })

        feedList().performTouchInput { swipeRight() }
        composeRule.waitForIdle()

        assertEquals("unset", reported)
    }

    /**
     * Each board is a page with a scroll position of its own — the point of the boards being pages
     * at all. Coming back to one used to mean coming back to the top of it.
     */
    @Test
    fun `a board keeps its own place in the feed`() {
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var state by mutableStateOf(PostListUiState(boards = boards))
        composeRule.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = LoadState.NotLoading(false),
                    append = LoadState.NotLoading(true),
                    state = state,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        feedList().performScrollToIndex(20)
        composeRule.onNodeWithText("post 21").assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(categorySlug = "tech") }
        composeRule.onNodeWithText("post 1").assertIsDisplayed()

        composeRule.runOnIdle { state = state.copy(categorySlug = null) }

        composeRule.onNodeWithText("post 21").assertIsDisplayed()
    }

    /**
     * Reading a thread and coming back must land where the list was left.
     *
     * Opening a thread takes this screen out of the composition, so returning restores it the same way
     * a saved instance state does — which is exactly what [StateRestorationTester] emulates. The
     * regression this guards is a scroll-to-top effect that cannot tell that restore apart from the
     * user picking a different board.
     */
    @Test
    fun `a restored list stays where it was scrolled to`() {
        val restorationTester = StateRestorationTester(composeRule)
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        restorationTester.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = LoadState.NotLoading(false),
                    append = LoadState.NotLoading(true),
                    state = PostListUiState(boards = boards),
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        feedList().performScrollToIndex(20)
        composeRule.onNodeWithText("post 21").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("post 21").assertIsDisplayed()
    }

    /**
     * A thread replaces the compact list entry's composition, but it must not replace the list state.
     * The navigation host owns that state for as long as the home stack exists.
     */
    @Test
    fun `leaving the list composition and returning keeps the exact position`() {
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var showingList by mutableStateOf(true)
        val retainedStates = HomeFeedStates()
        val retainedListState = retainedStates.listState(null, FeedSort.LAST_REPLY)
        composeRule.setContent {
            PlazaTheme {
                if (showingList) {
                    ScreenUnderTest(
                        posts = posts,
                        refresh = LoadState.NotLoading(false),
                        append = LoadState.NotLoading(true),
                        state = PostListUiState(boards = boards),
                        feedStates = retainedStates,
                        onPostClick = {},
                        onBoardClick = {},
                        onSortChange = {},
                        onRecoverInBrowser = {},
                        onOpenBrowser = {},
                    )
                } else {
                    androidx.compose.material3.Text("thread detail")
                }
            }
        }

        feedList().performScrollToIndex(20)
        composeRule.onNodeWithText("post 21").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(20, retainedListState.firstVisibleItemIndex) }

        composeRule.runOnIdle { showingList = false }
        composeRule.onNodeWithText("thread detail").assertIsDisplayed()
        composeRule.runOnIdle { showingList = true }

        composeRule.onNodeWithText("post 21").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(20, retainedListState.firstVisibleItemIndex) }
    }

    /**
     * And it reloads on the way: 新帖 is the one thing a reader taps 首页 for while already on 首页.
     *
     * A real [Pager] rather than the hand-built [PagingData] the rest of the file uses — `refresh()`
     * on a stream built from a fixed list is a no-op, so the assertion would pass with the reload
     * deleted. Counting how many times the source is asked for is what makes the reload observable.
     */
    @Test
    fun `a reselect reloads the feed`() {
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var loads = 0
        val pager =
            Pager(PagingConfig(pageSize = 20, enablePlaceholders = false)) {
                loads++
                object : PagingSource<Int, FeedPost>() {
                    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                        LoadResult.Page(posts, prevKey = null, nextKey = null)

                    override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null
                }
            }
        var requests by mutableStateOf(0)
        composeRule.setContent {
            PlazaTheme {
                // `cachedIn` as production has it: the screen reads the selected board's stream
                // alongside the page drawing it, and one cache is what makes that one source.
                val scope = rememberCoroutineScope()
                val feed = remember { pager.flow.cachedIn(scope) }
                PostListScreen(
                    state = PostListUiState(boards = boards),
                    postsFor = { feed.collectAsLazyPagingItems() },
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                    reselectRequests = requests,
                )
            }
        }

        composeRule.onNodeWithText("post 1").assertIsDisplayed()
        assertEquals(1, loads)

        feedList().performScrollToIndex(20)
        composeRule.onNodeWithText("post 21").assertIsDisplayed()

        requests++
        composeRule.waitForIdle()

        // Both halves of the tap: the source asked a second time, and the list back at its start.
        assertEquals(2, loads)
        composeRule.onNodeWithText("post 1").assertIsDisplayed()
    }

    /**
     * A tap that has already been answered must not be answered a second time when the screen comes
     * back — which is what a rotation, or a return from a thread, looks like from inside the effect.
     */
    @Test
    fun `a restored screen does not replay the last reselect`() {
        val restorationTester = StateRestorationTester(composeRule)
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var requests by mutableStateOf(0)
        restorationTester.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = LoadState.NotLoading(false),
                    append = LoadState.NotLoading(true),
                    state = PostListUiState(boards = boards),
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                    reselectRequests = requests,
                )
            }
        }

        requests++
        feedList().performScrollToIndex(20)
        composeRule.onNodeWithText("post 21").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("post 21").assertIsDisplayed()
    }

    /**
     * The app bar folds away with the feed; the board strip does not.
     *
     * A real swipe rather than `performScrollToIndex`, which drives the list through its semantics
     * action and dispatches no nested scroll at all — the app bar would stay open however far such a
     * scroll went, and the test would pass without the behaviour existing.
     */
    @Test
    fun `scrolling the feed folds the app bar away and keeps the board strip`() {
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        setScreen((1..40).map { feedPost(it.toLong(), "post $it") }, feedStates = feedStates)

        feedList().performTouchInput { swipeUp() }

        composeRule.onNodeWithContentDescription("排序方式").assertIsNotDisplayed()
        composeRule.onNodeWithContentDescription("搜索").assertIsNotDisplayed()
        composeRule.onNodeWithText("综合").assertIsDisplayed()
        composeRule.onNodeWithText("技术").assertIsDisplayed()
        // The header folding is not the feed scrolling. With a collapse limit that never got
        // published, the header folded exactly like this and then swallowed the rest of the drag.
        composeRule.runOnIdle {
            assertTrue(listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
        }
    }

    /**
     * The same fold on a signed-out home, where nothing recomposes the header after its first frame,
     * and back again: `enterAlways` has to bring the header out on the first drag toward the top
     * rather than after the reader has paid back however far the offset ran past the header's height.
     */
    @Test
    fun `a swipe back down brings the folded app bar out again`() {
        setScreen((1..40).map { feedPost(it.toLong(), "post $it") })

        // Found by any row rather than by [feedList]'s "post 1": the feed really scrolls now, and one
        // fling carries every row with that in its title off screen.
        val anyFeed = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post ", substring = true))).onLast()
        // Twice, so a header that kept folding past its own height would owe more than one swipe
        // back — which is what an unpublished collapse limit did.
        anyFeed.performTouchInput { swipeUp() }
        anyFeed.performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("排序方式").assertIsNotDisplayed()

        anyFeed.performTouchInput { swipeDown() }

        composeRule.onNodeWithContentDescription("排序方式").assertIsDisplayed()
    }

    /**
     * A folded app bar stays folded across a board.
     *
     * It used to be unfolded on the way, back when switching boards also put the list at its first
     * row. Now that every board keeps its own place, that made the bar jump back out over the rows
     * on every swipe — the reader folded it away, and nothing they did asked for it back.
     */
    @Test
    fun `switching boards leaves the app bar folded`() {
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var state by mutableStateOf(PostListUiState(boards = boards))
        composeRule.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = LoadState.NotLoading(false),
                    append = LoadState.NotLoading(true),
                    state = state,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        feedList().performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("排序方式").assertIsNotDisplayed()

        composeRule.runOnIdle { state = state.copy(categorySlug = "tech") }

        composeRule.onNodeWithContentDescription("排序方式").assertIsNotDisplayed()
        // The strip never folds, so the way back to another board is still on screen.
        composeRule.onNodeWithText("综合").assertIsDisplayed()
    }

    /**
     * 排序 is the arrival that does need it: a different order is a different feed, every board
     * starts at its top, and that arrival is programmatic — there is no upward delta for the bar to
     * unfold against, and at the top of a list there is nothing left to scroll back up through.
     */
    @Test
    fun `switching sort unfolds the app bar again`() {
        val posts = (1..40).map { feedPost(it.toLong(), "post $it") }
        var state by mutableStateOf(PostListUiState(boards = boards))
        composeRule.setContent {
            PlazaTheme {
                ScreenUnderTest(
                    posts = posts,
                    refresh = LoadState.NotLoading(false),
                    append = LoadState.NotLoading(true),
                    state = state,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        feedList().performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("排序方式").assertIsNotDisplayed()

        composeRule.runOnIdle { state = state.copy(sort = FeedSort.POST_TIME) }

        composeRule.onNodeWithContentDescription("排序方式").assertIsDisplayed()
    }

    /**
     * The vertical list of rows, told apart from the board strip and from the pager that carries it.
     *
     * Three things on this screen scroll and two of them contain the rows — 首页 draws its boards as
     * pages now — so the matcher finds two nodes and the list is the deeper of them.
     */
    private val feedList = hasScrollAction() and hasAnyDescendant(hasText("post 1"))

    private fun feedList() = composeRule.onAllNodes(feedList).onLast()

    // ---------------------------------------------------------------------------------------------
    // Error recovery
    // ---------------------------------------------------------------------------------------------

    @Test
    fun `a login required error offers signing in rather than a bare retry`() {
        setScreen(
            posts = emptyList(),
            refresh = LoadState.Error(SiteException(SiteError.LoginRequired)),
        )

        composeRule
            .onNodeWithText("登录 NodeSeek 账号后即可浏览本版块的内容。登录成功会自动返回并重新加载。")
            .assertIsDisplayed()
        composeRule.onNodeWithText("登录").assertIsDisplayed()
    }

    @Test
    fun `an unclassified failure still renders an error rather than a blank screen`() {
        setScreen(posts = emptyList(), refresh = LoadState.Error(IllegalStateException("boom")))

        composeRule.onNodeWithText("加载失败").assertIsDisplayed()
    }

    /**
     * 去验证 opens the address the *failure* names, not one the screen rebuilds.
     *
     * The bug: 综合 rebuilt it as `BASE_URL + listPath(null, 1, sort)`, which is `/?sortBy=…`, and
     * that is the one path NodeSeek's zone does not challenge. The web view opened an ordinary home
     * page, there was nothing to solve, Cloudflare issued no pass, and the next request hit the same
     * wall — with the jar still empty to prove it had never once been cleared.
     */
    @Test
    fun `the recovery button opens the address that was refused`() {
        var opened: String? = null
        setScreen(
            posts = emptyList(),
            refresh = LoadState.Error(SiteException(SiteError.Cloudflare(REFUSED))),
            onRecoverInBrowser = { opened = it },
            onOpenBrowser = {},
        )

        composeRule.onNodeWithText("去验证").performClick()

        assertEquals(REFUSED, opened)
    }

    /**
     * 在网页中打开 is the security check's recovery, and it is not the verify run: the check refuses
     * the embedded browser outright on iOS and passes it on Android without anything to solve, so
     * the button reads the page rather than opening the challenge web view.
     */
    @Test
    fun `a security check opens the readable page rather than the verification`() {
        val page = "https://www.nodeseek.com/categories/tech?sortBy=replyTime"
        var opened: String? = null
        var verified: String? = null
        setScreen(
            posts = emptyList(),
            refresh = LoadState.Error(SiteException(SiteError.SecurityCheck(page))),
            onRecoverInBrowser = { verified = it },
            onOpenBrowser = { opened = it },
        )

        composeRule.onNodeWithText("在网页中打开").performClick()

        assertEquals(page, opened)
        assertEquals(null, verified)
    }

    /**
     * The behaviour offline-first exists for: a failed refresh with rows already cached keeps the rows
     * rather than replacing the screen with an error.
     *
     * It says so all the same. Keeping the content and keeping quiet are different decisions, and the
     * second one was never made on purpose — a list that stops moving reads as a quiet forum, which is
     * what sent a real debugging session after the network instead of after 私人 DNS.
     */
    @Test
    fun `a refresh failure with cached rows keeps the content and still says what happened`() {
        setScreen(
            posts = listOf(feedPost(1, "cached post")),
            refresh = LoadState.Error(SiteException(SiteError.Network)),
        )

        composeRule.onNodeWithText("cached post").assertIsDisplayed()
        composeRule.onNodeWithText("网络开小差了").assertIsDisplayed()
        composeRule.onNodeWithText("重试").assertIsDisplayed()
    }

    @Test
    fun `a cached feed can retry a network failure above the floating navigation with a page bar`() {
        retryCachedFeedWithFloatingNavigation(pageBarEnabled = true)
    }

    @Test
    fun `a cached feed can retry a network failure above the floating navigation with a fab`() {
        retryCachedFeedWithFloatingNavigation(pageBarEnabled = false)
    }

    private fun retryCachedFeedWithFloatingNavigation(pageBarEnabled: Boolean) {
        var loads = 0
        lateinit var items: LazyPagingItems<FeedPost>
        val pager = Pager(PagingConfig(pageSize = 20, enablePlaceholders = false)) {
            object : PagingSource<Int, FeedPost>() {
                override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                    loads++
                    return if (loads == 2) {
                        LoadResult.Error(SiteException(SiteError.Network))
                    } else {
                        LoadResult.Page(listOf(feedPost(1, "cached post", page = 1)), prevKey = null, nextKey = null)
                    }
                }

                override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null
            }
        }
        composeRule.setContent {
            FloatingGlassTestContent(TopLevelDestination.HOME) {
                val scope = rememberCoroutineScope()
                val feed = remember { pager.flow.cachedIn(scope) }
                items = feed.collectAsLazyPagingItems()
                PostListScreen(
                    state = PostListUiState(boards = boards, pageBarEnabled = pageBarEnabled, totalPages = 217),
                    postsFor = { items },
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }
        composeRule.onNodeWithText("cached post").assertIsDisplayed()
        composeRule.runOnIdle { items.refresh() }
        composeRule.waitForIdle()
        assertEquals(2, loads)
        composeRule.onNodeWithText("cached post").assertIsDisplayed()

        composeRule.onNodeWithText("重试").performTouchInput { click() }
        composeRule.waitForIdle()

        assertEquals(3, loads)
        composeRule.runOnIdle { assertTrue(items.loadState.refresh is LoadState.NotLoading) }
    }

    /**
     * The case the snackbar was quietly wrong about.
     *
     * Its action was a hardcoded 重试, which for a wall is a button that cannot work: retrying earns
     * the same wall, and the web view that clears it lives on the full-screen state — which never
     * appears here, because rows on screen are exactly what stops it appearing. A reader who had ever
     * loaded the feed once therefore had no way out of the loop at all.
     */
    @Test
    fun `a Cloudflare wall over cached rows offers the verify button, not a retry that cannot work`() {
        setScreen(
            posts = listOf(feedPost(1, "cached post")),
            refresh = LoadState.Error(SiteException(SiteError.Cloudflare(REFUSED))),
        )

        composeRule.onNodeWithText("cached post").assertIsDisplayed()
        composeRule.onNodeWithText("需要确认一下你不是机器人").assertIsDisplayed()
        composeRule.onNodeWithText("去验证").assertIsDisplayed()
        composeRule.onNodeWithText("重试").assertDoesNotExist()
    }

    // ---------------------------------------------------------------------------------------------
    // 首页翻页栏
    // ---------------------------------------------------------------------------------------------

    private fun pagedState(startPage: Int = 1) =
        PostListUiState(
            boards = boards,
            pageBarEnabled = true,
            totalPages = 217,
            startPages = mapOf(null to startPage),
        )

    @Test
    fun `the top arrow returns to zero offset within the first page without fetching another page`() {
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        var requested: Int? = null
        setScreen(
            posts = (1..30).map { feedPost(it.toLong(), "post $it", page = 1) },
            state = pagedState(),
            feedStates = feedStates,
            onGoToPage = { requested = it },
        )
        composeRule.runOnIdle { listState.requestScrollToItem(0, 40) }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertTrue(listState.firstVisibleItemScrollOffset > 0)
        }

        composeRule.onNodeWithContentDescription("回到顶部").performClick()

        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
            assertEquals(null, requested)
        }
    }

    @Test
    fun `the top arrow returns to the feed start rather than the preceding page`() {
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        var requested: Int? = null
        setScreen(
            posts = (1..60).map { feedPost(it.toLong(), "post $it", page = (it - 1) / 20 + 1) },
            state = pagedState(),
            feedStates = feedStates,
            onGoToPage = { requested = it },
            onFindPageRow = { page -> (page - 1) * 20 },
        )
        feedList().performScrollToIndex(45)

        composeRule.onNodeWithContentDescription("回到顶部").performClick()

        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
            assertEquals(null, requested)
        }
    }

    @Test
    fun `the top arrow fetches page one when the feed window starts on a later page`() {
        var requested: Int? = null
        setScreen(
            posts = listOf(feedPost(1001, "later page row", page = 40)),
            state = pagedState(startPage = 40),
            onGoToPage = { requested = it },
        )

        composeRule.onNodeWithContentDescription("回到顶部").performClick()

        composeRule.runOnIdle { assertEquals(1, requested) }
    }

    /** A jump names its destination before the rows arrive; otherwise the tap reads as ignored. */
    @Test
    fun `the bar names the page a jump is heading for while the old rows are still up`() {
        setScreen(
            posts = listOf(feedPost(1, "stale row", page = 1)),
            state = pagedState(startPage = 40),
        )

        composeRule.onNodeWithContentDescription("第 40 / 217 页").assertIsDisplayed()
    }

    /**
     * Travel, not fetching: a page the feed already holds is somewhere to scroll to — even when the
     * row is stored and the pager is not holding it.
     *
     * That is the ordinary state of the page one step away — the feed runs with placeholders on and
     * Room re-windows it on every write, so nothing outside the current window is in [posts] even
     * though the reader scrolled through it a moment ago. The old check asked [posts] for a row whose
     * page matched, found placeholders, and refetched the page on every single step.
     */
    @Test
    fun `next page scrolls to a stored row the pager is not holding`() {
        var requested: Int? = null
        setScreen(
            posts = List(60) { feedPost(it + 1L, "page one row ${it + 1}", page = 1) },
            state = pagedState(),
            onGoToPage = { requested = it },
            onFindPageRow = { page -> 50.takeIf { page == 2 } },
        )

        composeRule.onNodeWithContentDescription("下一页").performClick()

        assertEquals(null, requested)
    }

    /**
     * 下一页 onto the page the feed has not fetched yet is the rest of the scroll, not a jump: it
     * goes to the foot, which is what asks for the append, rather than replacing the window and
     * throwing away every page the reader scrolled through to get here.
     */
    @Test
    fun `next page reads on to the foot instead of reloading at the frontier`() {
        var requested: Int? = null
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        setScreen(
            posts = List(60) { feedPost(it + 1L, "page one row ${it + 1}", page = 1) },
            state = pagedState(),
            onGoToPage = { requested = it },
            // Page 1 is stored and page 2 is not, which is the frontier.
            onFindPageRow = { page -> 0.takeIf { page == 1 } },
            feedStates = feedStates,
        )

        composeRule.onNodeWithContentDescription("下一页").performClick()
        composeRule.waitUntil { listState.firstVisibleItemIndex > 0 }

        assertEquals(null, requested)
    }

    @Test
    fun `next page asks for a reload when the feed does not hold the page`() {
        var requested: Int? = null
        setScreen(
            posts = listOf(feedPost(1, "only page one", page = 1)),
            state = pagedState(),
            onGoToPage = { requested = it },
        )

        composeRule.onNodeWithContentDescription("下一页").performClick()

        assertEquals(2, requested)
    }

    @Test
    fun `scrolling down swaps collapsed page rail to refresh and scrolling back restores pagination`() {
        setScreen(
            posts = (1..40).map { feedPost(it.toLong(), "post $it", page = 1) },
            state = pagedState(),
        )

        composeRule.onNodeWithContentDescription("第 1 / 217 页").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()

        val listNode =
            composeRule.onAllNodes(
                hasScrollAction() and hasAnyDescendant(hasText("post ", substring = true)),
            ).onLast()
        listNode.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("第 1 / 217 页").assertDoesNotExist()

        listNode.performTouchInput { swipeDown(startY = top + 120f, endY = bottom * 0.8f) }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("第 1 / 217 页").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()
    }

    @Test
    fun `tapping collapsed refresh reloads the feed, returns to top, and expands the page rail`() {
        var loads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        val posts = (1..40).map { feedPost(it.toLong(), "post $it", page = 1) }
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 40)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                loads++
                                return LoadResult.Page(data = posts, prevKey = null, nextKey = null)
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            val items = pagingFlow.collectAsLazyPagingItems()
            PlazaTheme(frostedGlass = true) {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { items },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }
        composeRule.waitUntil { loads == 1 }

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().performClick()

        composeRule.waitUntil { loads == 2 }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithContentDescription("第 1 / 217 页").assertIsDisplayed()
    }

    @Test
    fun `tapping collapsed refresh from a later page resets back to page one`() {
        var requested: Int? = null
        setScreen(
            posts = (1..40).map { feedPost(1000L + it, "post $it", page = 40) },
            state = pagedState(startPage = 40),
            onGoToPage = { requested = it },
        )

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().performClick()

        composeRule.runOnIdle { assertEquals(1, requested) }
    }

    @Test
    fun `without page bar, scrolling down reveals refresh button and tapping it refreshes to top`() {
        var loads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        val posts = (1..40).map { feedPost(it.toLong(), "post $it", page = 1) }
        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 40)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                loads++
                                return LoadResult.Page(data = posts, prevKey = null, nextKey = null)
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            val items = pagingFlow.collectAsLazyPagingItems()
            PlazaTheme(frostedGlass = true) {
                PostListScreen(
                    state = PostListUiState(boards = boards, pageBarEnabled = false, totalPages = 217),
                    postsFor = { items },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }
        composeRule.waitUntil { loads == 1 }
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().performClick()

        composeRule.waitUntil { loads == 2 }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()
    }

    @Test
    fun `collapsed refresh stays interactive and shows no spinner during background refresh`() {
        var requested: Int? = null
        setScreen(
            posts = (1..40).map { feedPost(1000L + it, "post $it", page = 40) },
            refresh = LoadState.Loading,
            state = pagedState(startPage = 40),
            onGoToPage = { requested = it },
        )

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("刷新")
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()

        composeRule.runOnIdle { assertEquals(1, requested) }
    }

    @Test
    fun `tapping collapsed refresh from a later page keeps manual refresh spinner while page one loads`() {
        val posts = (1..40).map { feedPost(1000L + it, "post $it", page = 40) }
        var state by mutableStateOf(pagedState(startPage = 40))
        var refreshState: LoadState by mutableStateOf(LoadState.NotLoading(false))
        composeRule.setContent {
            PlazaTheme(frostedGlass = true) {
                ScreenUnderTest(
                    posts = posts,
                    refresh = refreshState,
                    append = LoadState.NotLoading(true),
                    state = state,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                    onGoToPage = { target ->
                        state = pagedState(startPage = target)
                        refreshState = LoadState.Loading
                    },
                )
            }
        }

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsEnabled().performClick()
        composeRule.waitForIdle()

        // Scrolling down again while page one is still loading must keep the manual refresh spinner active.
        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsNotEnabled()

        composeRule.runOnIdle { refreshState = LoadState.NotLoading(false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `tapping collapsed refresh from a later page keeps manual refresh spinner when page one starts slowly`() {
        val posts = (1..40).map { feedPost(1000L + it, "post $it", page = 40) }
        var state by mutableStateOf(pagedState(startPage = 40))
        var refreshState: LoadState by mutableStateOf(LoadState.Loading)
        var requestedPage: Int? = null
        composeRule.setContent {
            PlazaTheme(frostedGlass = true) {
                ScreenUnderTest(
                    posts = posts,
                    refresh = refreshState,
                    append = LoadState.NotLoading(true),
                    state = state,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                    onGoToPage = { requestedPage = it },
                )
            }
        }

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertEquals(1, requestedPage) }

        // Old page finishes loading before page one arrives, then page one takes > 500ms to begin loading.
        composeRule.runOnIdle { refreshState = LoadState.NotLoading(false) }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        composeRule.runOnIdle { state = pagedState(startPage = 1) }
        composeRule.mainClock.advanceTimeBy(800L)
        composeRule.waitForIdle()
        composeRule.runOnIdle { refreshState = LoadState.Loading }
        composeRule.waitForIdle()

        feedList().performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsNotEnabled()

        composeRule.runOnIdle { refreshState = LoadState.NotLoading(false) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().assertIsEnabled()
    }

    @Test
    fun `page rail without collapsed action keeps showing page number when collapsed`() {
        composeRule.setContent {
            PlazaTheme(frostedGlass = true) {
                PageJumpRail(
                    expanded = false,
                    page = 3,
                    totalPages = 12,
                    onPrevious = {},
                    onNext = {},
                    onPageClick = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("第 3 / 12 页").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("刷新").assertDoesNotExist()
    }

    /**
     * Regression for the pull-to-refresh anchoring bug: `LazyColumn` records `lastKnownFirstItemKey`
     * even at `(0, 0)`, so prepending new posts on refresh shifted the viewport down to keep the old
     * top post pinned and hid the new posts above the screen until another manual scroll.
     */
    @Test
    fun `pull-to-refresh after swiping to another board reveals newly prepended posts at the top`() {
        val frontPosts = (1..30).map { feedPost(it.toLong(), "front post $it", page = 1) }
        val dailyInitial = (200..225).map { feedPost(it.toLong(), "daily post $it", page = 1) }
        val dailyRefreshed =
            listOf(
                feedPost(197, "daily new 1", page = 1),
                feedPost(198, "daily new 2", page = 1),
                feedPost(199, "daily new 3", page = 1),
            ) + dailyInitial
        val refreshGate = CompletableDeferred<Unit>()
        var dailyLoads = 0
        val feedStates = HomeFeedStates()
        var uiState by mutableStateOf(PostListUiState(boards = boards))

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val frontFeed =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 30, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = frontPosts, prevKey = null, nextKey = null)
                        }
                    }.flow.cachedIn(scope)
                }
            val dailyFeed =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 30, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                dailyLoads++
                                return if (dailyLoads == 1) {
                                    LoadResult.Page(data = dailyInitial, prevKey = null, nextKey = null)
                                } else {
                                    refreshGate.await()
                                    LoadResult.Page(data = dailyRefreshed, prevKey = null, nextKey = null)
                                }
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = uiState,
                    postsFor = { slug ->
                        (if (slug == "daily") dailyFeed else frontFeed).collectAsLazyPagingItems()
                    },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = { slug -> uiState = uiState.copy(categorySlug = slug) },
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        val frontList =
            composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("front post 1"))).onLast()
        frontList.performScrollToIndex(20)
        composeRule.onNodeWithText("front post 21").assertIsDisplayed()

        // Swipe left from 综合 to 日常.
        composeRule
            .onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("front post ", substring = true)))
            .onLast()
            .performTouchInput { swipeLeft() }
        composeRule.waitUntil(timeoutMillis = 5_000L) { uiState.categorySlug == "daily" && dailyLoads == 1 }
        composeRule.onNodeWithText("daily post 200").assertIsDisplayed()

        val dailyListState = feedStates.listState("daily", FeedSort.LAST_REPLY)
        composeRule.runOnIdle { assertEquals(0, dailyListState.firstVisibleItemIndex) }

        val dailyList =
            composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("daily post 200"))).onLast()
        dailyList.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { dailyLoads == 2 }

        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(0, dailyListState.firstVisibleItemIndex)
            assertEquals(0, dailyListState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("daily new 1").assertIsDisplayed()
    }

    /**
     * When the reader starts scrolling down while a pull-to-refresh is still in flight, the refresh
     * landing afterwards must not yank the viewport back to the top.
     */
    @Test
    fun `pull-to-refresh does not snap back to top after the reader scrolls down while loading`() {
        val initialPosts = (200..240).map { feedPost(it.toLong(), "post $it", page = 1) }
        val refreshedPosts =
            listOf(
                feedPost(197, "new post 1", page = 1),
                feedPost(198, "new post 2", page = 1),
                feedPost(199, "new post 3", page = 1),
            ) + initialPosts
        val refreshGate = CompletableDeferred<Unit>()
        var loads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                loads++
                                return if (loads == 1) {
                                    LoadResult.Page(data = initialPosts, prevKey = null, nextKey = null)
                                } else {
                                    refreshGate.await()
                                    LoadResult.Page(data = refreshedPosts, prevKey = null, nextKey = null)
                                }
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = PostListUiState(boards = boards),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 1 }
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 2 }

        // User scrolls down to read older posts before the slow refresh finishes.
        list.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 100f) }
        composeRule.waitForIdle()
        val indexBeforeArrival = listState.firstVisibleItemIndex
        assertTrue("expected list to have scrolled off the top", indexBeforeArrival > 0)

        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue("expected reading position to stay below top", listState.firstVisibleItemIndex >= indexBeforeArrival)
        }
    }

    /**
     * Background Room invalidations (such as writing a read mark when opening a thread) are not
     * user-triggered refreshes and must continue preserving the reader's position by post ID.
     */
    @Test
    fun `background source invalidation while scrolled down preserves the reading position`() {
        val initialPosts = (200..240).map { feedPost(it.toLong(), "post $it", page = 1) }
        val updatedPosts =
            listOf(
                feedPost(197, "new post 1", page = 1),
                feedPost(198, "new post 2", page = 1),
                feedPost(199, "new post 3", page = 1),
            ) + initialPosts
        var activeSource: PagingSource<Int, FeedPost>? = null
        var loads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                loads++
                                return LoadResult.Page(
                                    data = if (loads == 1) initialPosts else updatedPosts,
                                    prevKey = null,
                                    nextKey = null,
                                )
                            }
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = PostListUiState(boards = boards),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 1 }
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performScrollToIndex(15)
        composeRule.onNodeWithText("post 215").assertIsDisplayed()

        composeRule.runOnIdle { activeSource?.invalidate() }
        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 2 }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("post 215").assertIsDisplayed()
        composeRule.runOnIdle { assertTrue(listState.firstVisibleItemIndex >= 15) }
    }

    /**
     * Tapping the collapsed refresh button starts `scrollToTop()` immediately while the network
     * request is still in flight. Even when `scrollToTop()` lands on the stale row 0 first, the
     * refreshed page arriving later must still surface newly prepended posts at index 0.
     */
    @Test
    fun `tapping collapsed refresh reveals newly prepended posts when reload finishes after scroll-to-top`() {
        val initialPosts = (200..240).map { feedPost(it.toLong(), "post $it", page = 1) }
        val refreshedPosts =
            listOf(
                feedPost(197, "new post 1", page = 1),
                feedPost(198, "new post 2", page = 1),
                feedPost(199, "new post 3", page = 1),
            ) + initialPosts
        val refreshGate = CompletableDeferred<Unit>()
        var loads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                loads++
                                return if (loads == 1) {
                                    LoadResult.Page(data = initialPosts, prevKey = null, nextKey = null)
                                } else {
                                    refreshGate.await()
                                    LoadResult.Page(data = refreshedPosts, prevKey = null, nextKey = null)
                                }
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 1 }
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeUp(startY = bottom * 0.8f, endY = top + 120f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("刷新").assertIsDisplayed().performClick()

        // Let the scroll-to-top animation finish on the stale list so LazyColumn re-records
        // `lastKnownFirstItemKey = 200L` before the refreshed page arrives.
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            loads == 2 && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        }
        composeRule.onNodeWithText("post 200").assertIsDisplayed()

        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("new post 1").assertIsDisplayed()
    }

    /**
     * Regression for review P1: while `RemoteMediator` is still fetching a refresh, a local cache
     * write can publish a new snapshot before the mediator finishes, and Room's invalidation for the
     * refreshed rows can land a frame after `mediator.refresh` flips to `NotLoading`. The guard must
     * wait through that gap and still reveal the newly prepended posts at `(0, 0)`.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `pull-to-refresh reveals new posts even when local cache updates during mediator refresh`() {
        val initialPosts = (200..225).map { feedPost(it.toLong(), "post $it", page = 1) }
        val cacheUpdatedPosts =
            listOf(
                initialPosts.first().let { it.copy(summary = it.summary.copy(viewCount = 999)) },
            ) + initialPosts.drop(1)
        val refreshedPosts =
            listOf(
                feedPost(197, "mediator new 1", page = 1),
                feedPost(198, "mediator new 2", page = 1),
                feedPost(199, "mediator new 3", page = 1),
            ) + initialPosts
        var backingRows = initialPosts
        var activeSource: PagingSource<Int, FeedPost>? = null
        val mediatorGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 30, enablePlaceholders = false),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult {
                                if (loadType != LoadType.REFRESH) {
                                    return MediatorResult.Success(endOfPaginationReached = true)
                                }
                                mediatorRefreshes++
                                mediatorGate.await()
                                return MediatorResult.Success(endOfPaginationReached = true)
                            }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = backingRows, prevKey = null, nextKey = null)
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = PostListUiState(boards = boards),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Local cache updates while mediator refresh is still in flight.
        composeRule.runOnIdle {
            backingRows = cacheUpdatedPosts
            activeSource?.invalidate()
        }
        composeRule.waitForIdle()

        // Mediator finishes before Room's InvalidationTracker delivers the refreshed rows.
        mediatorGate.complete(Unit)
        composeRule.waitForIdle()

        // Now Room invalidation delivers the newly prepended rows.
        composeRule.runOnIdle {
            backingRows = refreshedPosts
            activeSource?.invalidate()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("mediator new 1").assertIsDisplayed()
    }

    /**
     * Regression for review P2: when a pull-to-refresh returns identical content, Compose's
     * `structuralEqualityPolicy()` keeps the old `ItemSnapshotList` reference. The guard must still
     * clear after refresh completes so a subsequent non-drag pagination (`下一页`) never snaps back
     * to index 0 when page 2 appends.
     */
    @Test
    fun `pull-to-refresh returning identical content does not snap back to top on next-page append`() {
        val pageOne = (200..229).map { feedPost(it.toLong(), "post $it", page = 1) }
        val pageTwo = (230..259).map { feedPost(it.toLong(), "post $it", page = 2) }
        val refreshGate = CompletableDeferred<Unit>()
        var pageOneLoads = 0
        var pageTwoLoads = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(PagingConfig(pageSize = 30, prefetchDistance = 5, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                when (val page = params.key ?: 1) {
                                    1 -> {
                                        pageOneLoads++
                                        if (pageOneLoads > 1) refreshGate.await()
                                        LoadResult.Page(data = pageOne, prevKey = null, nextKey = 2)
                                    }

                                    2 -> {
                                        pageTwoLoads++
                                        LoadResult.Page(data = pageTwo, prevKey = 1, nextKey = null)
                                    }

                                    else -> LoadResult.Page(data = emptyList(), prevKey = page - 1, nextKey = null)
                                }
                        }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                    onFindPageRow = { page ->
                        when {
                            page == 1 -> 0
                            page == 2 && pageTwoLoads > 0 -> 30
                            else -> null
                        }
                    },
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) { pageOneLoads == 1 }
        composeRule.onNodeWithText("post 200").assertIsDisplayed()

        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { pageOneLoads == 2 }

        // Complete the refresh with the exact same page-one posts.
        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        // Advance to page two via 翻页栏 (programmatic scroll, no DragInteraction).
        composeRule.onNodeWithContentDescription("下一页").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) { pageTwoLoads == 1 && listState.firstVisibleItemIndex >= 20 }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(
                "appending page two must not yank the list back to top, index=${listState.firstVisibleItemIndex}",
                listState.firstVisibleItemIndex >= 20,
            )
        }
    }

    /**
     * Regression for review P1 (second pass): when `RemoteMediator.load(REFRESH)` completes with
     * `endOfPaginationReached = false`, Paging can immediately resume `APPEND` before Room's
     * `InvalidationTracker` delivers the refreshed page-one rows. Resumed pagination must not
     * cancel the pending snap-to-top guard.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `pull-to-refresh still reveals new posts when mediator append resumes before refreshed rows arrive`() {
        val initialPosts = (200..209).map { feedPost(it.toLong(), "post $it", page = 1) }
        val refreshedPosts =
            listOf(
                feedPost(197, "resumed new 1", page = 1),
                feedPost(198, "resumed new 2", page = 1),
                feedPost(199, "resumed new 3", page = 1),
            ) + initialPosts
        var backingRows = initialPosts
        var activeSource: PagingSource<Int, FeedPost>? = null
        val refreshGate = CompletableDeferred<Unit>()
        val appendGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        var mediatorAppends = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 10, prefetchDistance = 5, enablePlaceholders = false),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult =
                                when (loadType) {
                                    LoadType.REFRESH -> {
                                        mediatorRefreshes++
                                        refreshGate.await()
                                        MediatorResult.Success(endOfPaginationReached = false)
                                    }

                                    LoadType.APPEND -> {
                                        mediatorAppends++
                                        appendGate.await()
                                        MediatorResult.Success(endOfPaginationReached = true)
                                    }

                                    LoadType.PREPEND -> MediatorResult.Success(endOfPaginationReached = true)
                                }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = backingRows, prevKey = null, nextKey = null)
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = PostListUiState(boards = boards),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Mediator refresh returns `endOfPaginationReached = false`, immediately resuming `APPEND`
        // while Room's invalidation for the refreshed page has not yet landed.
        refreshGate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorAppends >= 1 }
        composeRule.waitForIdle()

        // Room invalidation now delivers the refreshed page with 3 newly prepended posts.
        composeRule.runOnIdle {
            backingRows = refreshedPosts
            activeSource?.invalidate()
        }
        composeRule.waitForIdle()
        appendGate.complete(Unit)
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
        composeRule.onNodeWithText("resumed new 1").assertIsDisplayed()
    }

    /**
     * Regression for review P2 (second pass): with `enablePlaceholders = true`, fast pagination
     * immediately after an identical-content mediator refresh (inside the settle window) can shift
     * the loaded window forward (`placeholdersBefore > 0`) or materialize placeholders at the same
     * total size while updating leading metadata — none of which may yank the list back to row 0.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `fast pagination with placeholders after identical mediator refresh does not snap back to top`() {
        val pageOne = (200..229).map { feedPost(it.toLong(), "post $it", page = 1) }
        val pageTwo = (230..259).map { feedPost(it.toLong(), "post $it", page = 2) }
        val refreshGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        var activeSource: PagingSource<Int, FeedPost>? = null
        var windowItems = pageOne
        var windowBefore = 0
        var windowAfter = 30
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 30, enablePlaceholders = true),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult {
                                if (loadType == LoadType.REFRESH) {
                                    mediatorRefreshes++
                                    refreshGate.await()
                                }
                                return MediatorResult.Success(endOfPaginationReached = true)
                            }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(
                                    data = windowItems,
                                    prevKey = null,
                                    nextKey = null,
                                    itemsBefore = windowBefore,
                                    itemsAfter = windowAfter,
                                )
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Complete mediator refresh with identical page-one rows; coordinator enters SETTLING_MEDIATOR.
        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        // Rapidly jump deeper into the list without dragging and shift the placeholder window forward
        // (`itemsBefore = 30`, index 0 is now `null`) inside the settle window.
        list.performScrollToIndex(35)
        composeRule.runOnIdle {
            windowBefore = 30
            windowItems = pageTwo
            windowAfter = 0
            activeSource?.invalidate()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(
                "fast placeholder window shift must not snap back to top, index=${listState.firstVisibleItemIndex}",
                listState.firstVisibleItemIndex >= 30,
            )
        }
        composeRule.onNodeWithText("post 235").assertIsDisplayed()
    }

    /**
     * Regression for review P2 (third pass): an `APPEND` whose rows already exist in `feed_positions`
     * adds zero new rows (`size` and loaded count unchanged) while `upsertPosts` updates metadata
     * such as `viewCount`. That same-size metadata-only snapshot must not yank a scrolled list back
     * to row 0.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `pagination updating only existing post metadata does not snap back to top`() {
        val pageOne = (200..229).map { feedPost(it.toLong(), "post $it", page = 1) }
        val metadataUpdatedPageOne =
            pageOne.mapIndexed { index, post ->
                if (index == 0) post.copy(summary = post.summary.copy(viewCount = 555)) else post
            }
        val refreshGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        var activeSource: PagingSource<Int, FeedPost>? = null
        var backingRows = pageOne
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 30, enablePlaceholders = false),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult {
                                if (loadType == LoadType.REFRESH) {
                                    mediatorRefreshes++
                                    refreshGate.await()
                                }
                                return MediatorResult.Success(endOfPaginationReached = true)
                            }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = backingRows, prevKey = null, nextKey = null)
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Complete mediator refresh with identical rows; coordinator enters SETTLING_MEDIATOR.
        refreshGate.complete(Unit)
        composeRule.waitForIdle()

        // Scroll down programmatically (no DragInteraction) and emit a same-size metadata-only
        // update from a duplicate-page `APPEND` (`upsertPosts` without adding `feed_positions`).
        list.performScrollToIndex(20)
        composeRule.onNodeWithText("post 220").assertIsDisplayed()
        composeRule.runOnIdle {
            backingRows = metadataUpdatedPageOne
            activeSource?.invalidate()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(
                "same-size metadata-only update must not snap back to top, index=${listState.firstVisibleItemIndex}",
                listState.firstVisibleItemIndex >= 20,
            )
        }
        composeRule.onNodeWithText("post 220").assertIsDisplayed()
    }

    /**
     * Regression for review P2: switching to another board lets `HorizontalPager` dispose the
     * off-screen `BoardFeed`. Returning to the original board while its refresh is still in flight
     * (or after its refreshed rows arrive) must preserve the pending snap-to-top guard.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `switching boards while a refresh is in flight preserves snap-to-top on return`() {
        val initialPosts = (200..219).map { feedPost(it.toLong(), "post $it", page = 1) }
        val refreshedPosts =
            listOf(
                feedPost(197, "board-return new 1", page = 1),
                feedPost(198, "board-return new 2", page = 1),
                feedPost(199, "board-return new 3", page = 1),
            ) + initialPosts
        val techPosts = (300..309).map { feedPost(it.toLong(), "tech $it", page = 1) }
        var backingRows = initialPosts
        var activeSource: PagingSource<Int, FeedPost>? = null
        val refreshGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        var uiState by mutableStateOf(pagedState())
        val feedStates = HomeFeedStates()
        val frontListState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val frontFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 20, enablePlaceholders = false),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult {
                                if (loadType == LoadType.REFRESH) {
                                    mediatorRefreshes++
                                    refreshGate.await()
                                }
                                return MediatorResult.Success(endOfPaginationReached = true)
                            }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = backingRows, prevKey = null, nextKey = null)
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            val otherFlow = remember { flowOf(PagingData.from(techPosts)) }
            PlazaTheme {
                PostListScreen(
                    state = uiState,
                    postsFor = { slug ->
                        if (slug == null) frontFlow.collectAsLazyPagingItems() else otherFlow.collectAsLazyPagingItems()
                    },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = { slug -> uiState = uiState.copy(categorySlug = slug) },
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Switch away to a distant board so HorizontalPager disposes the front page's BoardFeed.
        composeRule.runOnIdle { uiState = uiState.copy(categorySlug = "tech") }
        composeRule.onNodeWithText("tech 300").assertIsDisplayed()

        // Switch back to the front page, then deliver the refreshed posts with 3 new top rows.
        composeRule.runOnIdle { uiState = uiState.copy(categorySlug = null) }
        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        composeRule.runOnIdle {
            backingRows = refreshedPosts
            activeSource?.invalidate()
            refreshGate.complete(Unit)
        }

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            frontListState.firstVisibleItemIndex == 0 &&
                composeRule.onAllNodes(hasText("board-return new 1")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("board-return new 1").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, frontListState.firstVisibleItemIndex)
            assertEquals(0, frontListState.firstVisibleItemScrollOffset)
        }
    }

    /**
     * Regression for review P2: scrolling down via mouse wheel emits no `DragInteraction`, yet
     * indicates the reader has moved away from the top to read. A pending refresh arriving later
     * must not yank them back to row 0.
     */
    @OptIn(ExperimentalPagingApi::class)
    @Test
    fun `scrolling down with mouse wheel during refresh cancels snap-to-top`() {
        val initialPosts = (200..239).map { feedPost(it.toLong(), "post $it", page = 1) }
        val refreshedPosts =
            listOf(
                feedPost(197, "wheel new 1", page = 1),
                feedPost(198, "wheel new 2", page = 1),
                feedPost(199, "wheel new 3", page = 1),
            ) + initialPosts
        var backingRows = initialPosts
        var activeSource: PagingSource<Int, FeedPost>? = null
        val refreshGate = CompletableDeferred<Unit>()
        var mediatorRefreshes = 0
        val feedStates = HomeFeedStates()
        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(
                        config = PagingConfig(pageSize = 40, enablePlaceholders = false),
                        remoteMediator =
                        object : RemoteMediator<Int, FeedPost>() {
                            override suspend fun initialize(): InitializeAction =
                                InitializeAction.SKIP_INITIAL_REFRESH

                            override suspend fun load(
                                loadType: LoadType,
                                state: PagingState<Int, FeedPost>,
                            ): MediatorResult {
                                if (loadType == LoadType.REFRESH) {
                                    mediatorRefreshes++
                                    refreshGate.await()
                                }
                                return MediatorResult.Success(endOfPaginationReached = true)
                            }
                        },
                    ) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> =
                                LoadResult.Page(data = backingRows, prevKey = null, nextKey = null)
                        }.also { activeSource = it }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                PostListScreen(
                    state = pagedState(),
                    postsFor = { pagingFlow.collectAsLazyPagingItems() },
                    feedStates = feedStates,
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }

        composeRule.onNodeWithText("post 200").assertIsDisplayed()
        val list = composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("post 200"))).onLast()
        list.performTouchInput { swipeDown(startY = top + 40f, endY = bottom - 40f) }
        composeRule.waitUntil(timeoutMillis = 5_000L) { mediatorRefreshes == 1 }

        // Scroll down with a mouse wheel (no DragInteraction) while the refresh is still in flight.
        list.performMouseInput {
            moveTo(center)
            scroll(12f)
        }
        composeRule.waitForIdle()
        val indexAfterWheel =
            composeRule.runOnIdle {
                assertTrue(
                    "mouse wheel should scroll away from top, got index=${listState.firstVisibleItemIndex} offset=${listState.firstVisibleItemScrollOffset}",
                    listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0,
                )
                listState.firstVisibleItemIndex
            }

        composeRule.runOnIdle {
            backingRows = refreshedPosts
            activeSource?.invalidate()
            refreshGate.complete(Unit)
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertTrue(
                "refresh landing after mouse wheel scroll must not yank back to top, index=${listState.firstVisibleItemIndex}",
                listState.firstVisibleItemIndex >= indexAfterWheel &&
                    (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0),
            )
        }
    }

    @Test
    fun `compact density renders two-line light cards, omits last commenter and fits more rows on screen`() {
        val density = mutableStateOf(DisplayDensity.STANDARD)
        var clickedId: Long? = null
        val rows =
            (1L..15L).map { id ->
                FeedPost(
                    summary =
                    PostSummary(
                        postId = id,
                        title = "紧凑轻卡片密度对比帖子 $id",
                        authorName = "author_$id",
                        authorUid = id,
                        avatarUrl = null,
                        categoryTitle = "技术",
                        categorySlug = "tech",
                        viewCount = 1200,
                        commentCount = 34,
                        lastActiveText = "2分钟前",
                        lastActiveTitle = null,
                        lastCommenterName = "replier_$id",
                        isPinned = false,
                        isLocked = false,
                        isAwarded = id == 1L,
                    ),
                    isRead = id % 2L == 0L,
                    newCommentCount = if (id == 1L) 3 else 0,
                    page = 1,
                )
            }
        val feedStates = HomeFeedStates()
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalDisplayDensity provides density.value) {
                    ScreenUnderTest(
                        posts = rows,
                        refresh = LoadState.NotLoading(false),
                        append = LoadState.NotLoading(true),
                        state = PostListUiState(boards = boards),
                        feedStates = feedStates,
                        onPostClick = { clickedId = it.summary.postId },
                        onBoardClick = {},
                        onSortChange = {},
                        onRecoverInBrowser = {},
                    )
                }
            }
        }

        val listState = feedStates.listState(null, FeedSort.LAST_REPLY)
        val standardVisible = composeRule.runOnIdle { listState.layoutInfo.visibleItemsInfo.size }
        composeRule.onNodeWithContentDescription("replier_1 最后回复于 2分钟前").assertExists()

        composeRule.runOnIdle { density.value = DisplayDensity.COMPACT }
        composeRule.waitForIdle()

        val compactVisible = composeRule.runOnIdle { listState.layoutInfo.visibleItemsInfo.size }
        assertTrue(
            "compact density should fit more rows on screen than standard (standard=$standardVisible, compact=$compactVisible)",
            compactVisible > standardVisible,
        )
        composeRule.onNodeWithContentDescription("replier_1", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("replier_1", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("author_1").assertIsDisplayed()
        composeRule.onNodeWithText("紧凑轻卡片密度对比帖子 1").performClick()
        assertEquals(1L, clickedId)
    }

    private companion object {
        /** A path the zone actually challenges — deliberately not the exempt home page. */
        const val REFUSED = "https://www.nodeseek.com/page-2?sortBy=replyTime"
    }
}
