package io.github.nodyssey.ui.search

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.Board
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.model.FeedSort
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.model.SearchTarget
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screen-level tests for search, on Robolectric for the same reason the feed's are: no emulator.
 *
 * These cover the collapsing header. The rest of the screen's behaviour lives in
 * [SearchViewModelTest], which is where the query, the scope and the history are decided.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class SearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val boards = listOf(Board("daily", "日常", null), Board("tech", "技术", null))

    private fun result(id: Long) =
        FeedPost(
            summary =
            PostSummary(
                postId = id,
                title = "result $id",
                authorName = "tester",
                authorUid = 1,
                avatarUrl = null,
                categoryTitle = "日常",
                categorySlug = "daily",
                viewCount = 100,
                commentCount = 3,
                lastActiveText = "1分钟前",
                lastActiveTitle = null,
                isPinned = false,
                isLocked = false,
            ),
            isRead = false,
            newCommentCount = 0,
        )

    /**
     * The results list.
     *
     * Matched by the scroll-to-index action on a vertical axis, which on this screen only the lazy
     * list has: the 帖子 / 用户 pager around it scrolls to an index too, sideways; plain
     * `hasScrollAction` also catches the search field; and naming a row it contains would stop
     * matching the moment a swipe carried that row off the screen.
     */
    private val resultList = hasScrollToIndexAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    /** Renders the screen against a mutable state so a test can change the search out from under it. */
    private fun setScreen(
        initial: SearchUiState,
        onNavigationBarHiddenChanged: (Boolean) -> Unit = {},
        refresh: LoadState = LoadState.NotLoading(false),
        onOpenBrowser: (String) -> Unit = {},
    ): ((SearchUiState) -> SearchUiState) -> Unit {
        var state by mutableStateOf(initial)
        composeRule.setContent {
            PlazaTheme {
                val pagingData =
                    PagingData.from(
                        data = if (refresh is LoadState.Error) emptyList() else (1..40L).map { result(it) },
                        sourceLoadStates =
                        LoadStates(
                            refresh = refresh,
                            prepend = LoadState.NotLoading(true),
                            append = LoadState.NotLoading(true),
                        ),
                    )
                SearchScreen(
                    state = state,
                    postResults = flowOf(pagingData).collectAsLazyPagingItems(),
                    queryState = rememberTextFieldState("轻量"),
                    onSearch = {},
                    onTargetChange = {},
                    onHistoryClick = {},
                    onRemoveHistory = {},
                    onClearHistory = {},
                    onPostClick = {},
                    onUserClick = {},
                    onRetry = {},
                    onSignIn = {},
                    onOpenBrowser = onOpenBrowser,
                    onVerify = {},
                    onNavigationBarHiddenChanged = onNavigationBarHiddenChanged,
                )
            }
        }
        return { update -> state = update(state) }
    }

    private fun searchedState() =
        SearchUiState(
            submittedQuery = "轻量",
            postResultsQuery = "轻量",
            // Search needs a session, so the results these tests scroll are the signed-in ones.
            isSignedIn = true,
            target = SearchTarget.POSTS,
            boards = boards,
        )

    @Test
    fun `clearing a submitted query returns focus to the search field`() {
        setScreen(searchedState())
        val field = composeRule.onNode(hasSetTextAction())
        field.assertIsNotFocused()
        composeRule.onNodeWithContentDescription("清空关键词").performClick()
        field.assertIsFocused()
    }

    @Test
    fun `web fallback after a search 403 opens the same query and filters`() {
        val opened = mutableListOf<String>()
        setScreen(
            initial = searchedState().copy(selectedBoard = "tech", sort = FeedSort.POST_TIME),
            refresh = LoadState.Error(SiteException(SiteError.Http(403))),
            onOpenBrowser = opened::add,
        )

        composeRule.onNodeWithText("在网页中打开").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf("${NodeSeekSite.BASE_URL}/search?q=%E8%BD%BB%E9%87%8F&category=tech&sortBy=postTime"), opened)
        }
    }

    @Test
    fun `web fallback after a user search security check opens the member results page`() {
        val opened = mutableListOf<String>()
        setScreen(
            initial = searchedState().copy(
                target = SearchTarget.USERS,
                userLoadState = SearchLoadState.Error(
                    SiteError.SecurityCheck(NodeSeekSite.BASE_URL + NodeSeekSite.userSearchApiPath("轻量")),
                ),
            ),
            onOpenBrowser = opened::add,
        )

        composeRule.onNodeWithText("在网页中打开").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf("${NodeSeekSite.BASE_URL}/member?q=%E8%BD%BB%E9%87%8F"), opened)
        }
    }

    /**
     * Going back to the setup screen has to unfold it.
     *
     * That screen can be empty — no history, no scrollable list anywhere on it — so a header left
     * folded would take the search field off the screen with no gesture left that could return it.
     */
    @Test
    fun `clearing the query brings the folded header back`() {
        val updateState = setScreen(searchedState())

        composeRule.onNode(resultList).performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsNotDisplayed()

        updateState { it.copy(submittedQuery = null) }

        composeRule.onNodeWithContentDescription("高级搜索").assertIsDisplayed()
        composeRule.onNodeWithText("帖子").assertIsDisplayed()
    }

    /**
     * Signed out, the results area is the wall and not a list.
     *
     * The consequence this pins is the one the screenshots could not: no rows are drawn, because
     * none will ever arrive — the site does not search for an anonymous reader. Without the branch
     * the pager underneath would sit on 加载中 forever over a query that was never sent.
     */
    @Test
    fun `signed out draws the wall where the results would be`() {
        setScreen(searchedState().copy(isSignedIn = false))

        composeRule.onNodeWithText("搜索需要登录").assertIsDisplayed()
        composeRule.onNode(resultList).assertDoesNotExist()
    }

    /** Leaving must not stick the host with a bar nobody is left to bring back. */
    @Test
    fun `clearing the query gives the bar back`() {
        val reported = mutableListOf<Boolean>()
        val updateState = setScreen(searchedState(), onNavigationBarHiddenChanged = reported::add)

        composeRule.onNode(resultList).performTouchInput { swipeUp() }
        updateState { it.copy(submittedQuery = null) }

        composeRule.runOnIdle { assertEquals(listOf(true, false), reported) }
    }

    /**
     * Opening a post takes this screen out of the composition and returning restores its saved
     * state. The restore must not re-run the reset effect and push the tapped row down under an
     * unfolded header.
     */
    @Test
    fun `returning from a result keeps the folded header collapsed and the tapped row in place`() {
        val restorationTester = StateRestorationTester(composeRule)
        val pagingData =
            PagingData.from(
                data = (1..40L).map { result(it) },
                sourceLoadStates =
                LoadStates(
                    refresh = LoadState.NotLoading(false),
                    prepend = LoadState.NotLoading(true),
                    append = LoadState.NotLoading(true),
                ),
            )
        val state = searchedState()
        restorationTester.setContent {
            PlazaTheme {
                SearchScreen(
                    state = state,
                    postResults = remember { flowOf(pagingData) }.collectAsLazyPagingItems(),
                    queryState = rememberTextFieldState("轻量"),
                    onSearch = {},
                    onTargetChange = {},
                    onHistoryClick = {},
                    onRemoveHistory = {},
                    onClearHistory = {},
                    onPostClick = {},
                    onUserClick = {},
                    onRetry = {},
                    onSignIn = {},
                    onOpenBrowser = {},
                    onVerify = {},
                )
            }
        }

        composeRule.onNode(resultList).performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsNotDisplayed()
        val anchor =
            composeRule
                .onAllNodes(hasText("result ", substring = true))
                .fetchSemanticsNodes()
                .first { it.positionInRoot.y > 0f }
        val anchorTitle = anchor.config[SemanticsProperties.Text].first { it.text.startsWith("result ") }.text
        val yBeforeLeave = anchor.positionInRoot.y

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithContentDescription("高级搜索").assertIsNotDisplayed()
        val yAfterReturn = composeRule.onNodeWithText(anchorTitle).fetchSemanticsNode().positionInRoot.y
        assertEquals(yBeforeLeave, yAfterReturn, 0.5f)
    }

    @Test
    fun `changing board or sort unfolds the folded header`() {
        val updateState = setScreen(searchedState())

        composeRule.onNode(resultList).performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsNotDisplayed()

        updateState { it.copy(selectedBoard = "tech") }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsDisplayed()

        composeRule.onNode(resultList).performTouchInput { swipeUp() }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsNotDisplayed()

        updateState { it.copy(sort = FeedSort.LAST_REPLY) }
        composeRule.onNodeWithContentDescription("高级搜索").assertIsDisplayed()
    }

    /**
     * Regression for review P3: pulling to refresh search results transitions `loadState.refresh`
     * through `LoadState.Loading`. Keeping `listState` and the refresh coordinator alive across
     * Loading ensures newly prepended search results surface at the top instead of staying hidden
     * above the anchored old top row.
     */
    @Test
    fun `pull-to-refresh on search results survives Loading state and reveals new top posts`() {
        val initial = (200..219L).map { result(it) }
        val refreshed = listOf(result(197), result(198), result(199)) + initial
        var loads = 0
        val refreshGate = CompletableDeferred<Unit>()

        composeRule.setContent {
            val scope = rememberCoroutineScope()
            val pagingFlow =
                remember(scope) {
                    Pager(config = PagingConfig(pageSize = 20, enablePlaceholders = false)) {
                        object : PagingSource<Int, FeedPost>() {
                            override fun getRefreshKey(state: PagingState<Int, FeedPost>): Int? = null

                            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FeedPost> {
                                val attempt = ++loads
                                val rows =
                                    if (attempt == 1) {
                                        initial
                                    } else {
                                        refreshGate.await()
                                        refreshed
                                    }
                                return LoadResult.Page(data = rows, prevKey = null, nextKey = null)
                            }
                        }
                    }.flow.cachedIn(scope)
                }
            PlazaTheme {
                SearchScreen(
                    state = searchedState(),
                    postResults = pagingFlow.collectAsLazyPagingItems(),
                    queryState = rememberTextFieldState("轻量"),
                    onSearch = {},
                    onTargetChange = {},
                    onHistoryClick = {},
                    onRemoveHistory = {},
                    onClearHistory = {},
                    onPostClick = {},
                    onUserClick = {},
                    onRetry = {},
                    onSignIn = {},
                    onOpenBrowser = {},
                    onVerify = {},
                )
            }
        }

        composeRule.onNodeWithText("result 200").assertIsDisplayed()
        composeRule.onNode(resultList).performTouchInput {
            swipeDown(startY = top + 40f, endY = bottom - 40f)
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) { loads == 2 }
        // While refresh is Loading, existing results remain mounted (coordinator is not disposed).
        composeRule.onNodeWithText("result 200").assertIsDisplayed()

        refreshGate.complete(Unit)
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodes(hasText("result 197")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("result 197").assertIsDisplayed()
    }

    /**
     * Regression for review P2: hoisting `listState` above the refresh load-state branch must
     * still back it with `rememberSaveable` (`rememberLazyListState`), so opening a result thread
     * and navigating back — or recreating the UI state — restores the reader's scroll position.
     */
    @Test
    fun `search results restore scroll position across state restoration`() {
        val restorationTester = StateRestorationTester(composeRule)
        val pagingData =
            PagingData.from(
                data = (1..40L).map { result(it) },
                sourceLoadStates =
                LoadStates(
                    refresh = LoadState.NotLoading(false),
                    prepend = LoadState.NotLoading(true),
                    append = LoadState.NotLoading(true),
                ),
            )

        restorationTester.setContent {
            PlazaTheme {
                SearchScreen(
                    state = searchedState(),
                    postResults = remember { flowOf(pagingData) }.collectAsLazyPagingItems(),
                    queryState = rememberTextFieldState("轻量"),
                    onSearch = {},
                    onTargetChange = {},
                    onHistoryClick = {},
                    onRemoveHistory = {},
                    onClearHistory = {},
                    onPostClick = {},
                    onUserClick = {},
                    onRetry = {},
                    onSignIn = {},
                    onOpenBrowser = {},
                    onVerify = {},
                )
            }
        }

        composeRule.onNode(resultList).performScrollToIndex(20)
        composeRule.onNodeWithText("result 21").assertIsDisplayed()

        restorationTester.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("result 21").assertIsDisplayed()
    }
}
