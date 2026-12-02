package io.github.nodyssey.ui.bookmarks

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import io.github.nodyssey.data.OfflineFailure
import io.github.nodyssey.data.OfflineState
import io.github.nodyssey.data.OfflineUsage
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 收藏 at the size the board was drawn at: a failed refresh keeps the stored rows, and in
 * multi-select a tap ticks a row rather than opening the thread.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class BookmarksScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun entry(
        postId: Long,
        title: String,
        offline: OfflineState = OfflineState.NotDownloaded,
    ) = BookmarkEntry(
        postId = postId,
        title = title,
        categoryTitle = "技术",
        categorySlug = "tech",
        authorName = "nssk",
        commentCount = 41,
        createdAtText = "上周",
        offline = offline,
    )

    private val entries =
        listOf(
            entry(1, "已经离线的帖子", OfflineState.Downloaded(bytes = 2_936_012)),
            entry(2, "正在下载的帖子", OfflineState.Downloading(progress = 0.62f)),
            entry(3, "落后回复的帖子", OfflineState.Stale(behindReplies = 3, bytes = 1_782_579)),
            entry(4, "还没下载的帖子", OfflineState.NotDownloaded),
            entry(5, "下载失败的帖子", OfflineState.Failed(OfflineFailure.OutOfSpace)),
        )

    private fun state(selection: Set<Long>? = null) =
        BookmarksUiState(
            entries = entries,
            isSyncing = false,
            selection = selection,
            offlineAvailable = true,
            usage = OfflineUsage(posts = 2, textBytes = 1_000_000, imageBytes = 12_000_000, freeBytes = 3_435_973_836),
        )

    private fun setScreen(
        state: BookmarksUiState,
        onPostClick: (Long) -> Unit = {},
        onToggleSelection: (Long) -> Unit = {},
        onClearOffline: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onOpenBrowser: (String) -> Unit = {},
        onVerify: (String) -> Unit = {},
        webPageUrl: String = "",
    ): MutableState<BookmarksUiState> {
        val current = mutableStateOf(state)
        composeRule.setContent {
            PlazaTheme {
                BookmarksScreen(
                    state = current.value,
                    onBack = {},
                    onPostClick = onPostClick,
                    onOpenBrowser = onOpenBrowser,
                    webPageUrl = webPageUrl,
                    onRetry = {},
                    onLoadMore = onLoadMore,
                    onSignIn = {},
                    onVerify = onVerify,
                    onFilter = {},
                    onSort = {},
                    onSearching = {},
                    onQuery = {},
                    onStartSelection = {},
                    onEnterSelection = {},
                    onToggleSelection = onToggleSelection,
                    onToggleSelectAll = {},
                    onClearSelection = {},
                    onRemoveSelected = {},
                    onRestore = {},
                    onDownloadSelected = {},
                    onDownloadPending = {},
                    onRowOfflineAction = {},
                    onOfflineSettings = {},
                    onClearOffline = onClearOffline,
                )
            }
        }
        return current
    }

    @Test
    fun `scrolling to the end loads one page and an append failure waits for a retry`() {
        val rows = (1L..18L).map { entry(it, "Post $it") }
        var requests = 0
        val screen = setScreen(
            state = BookmarksUiState(entries = rows, isSyncing = false, hasMore = true),
            onLoadMore = { requests++ },
        )
        composeRule.runOnIdle { assertEquals(0, requests) }

        composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(rows.lastIndex)
        composeRule.runOnIdle {
            assertEquals(1, requests)
            screen.value = screen.value.copy(appendError = SiteError.Network)
        }
        composeRule.onNodeWithText("重试").performClick()
        composeRule.runOnIdle { assertEquals(2, requests) }
        composeRule.onNodeWithText("Post 18").assertIsDisplayed()
    }

    @Test
    fun `a first page that fits in the viewport waits for the reader to request more`() {
        var requests = 0
        setScreen(
            state = BookmarksUiState(entries = listOf(entry(1, "Post")), isSyncing = false, hasMore = true),
            onLoadMore = { requests++ },
        )
        composeRule.runOnIdle { assertEquals(0, requests) }
        composeRule.onNodeWithText("加载更多").performClick()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun `a fresh first page surfaces new bookmarks above the old cached head`() {
        val rows = (1L..18L).map { entry(it, "Post $it") }
        val screen = setScreen(BookmarksUiState(entries = rows, isSyncing = true))
        composeRule.onNodeWithText("Post 1").assertIsDisplayed()

        composeRule.runOnIdle {
            screen.value = screen.value.copy(entries = listOf(entry(19, "Newest")) + rows, isSyncing = false)
        }
        composeRule.onNodeWithText("Newest").assertIsDisplayed()
    }

    @Test
    fun `only confirming removes the downloaded copies`() {
        var clears = 0
        setScreen(state(), onClearOffline = { clears++ })
        composeRule.onNodeWithContentDescription("管理").performClick()

        val clear = composeRule.onNodeWithText("清空离线内容")
        clear.performScrollTo().performClick()
        composeRule.onNodeWithText("取消").performClick()
        assertEquals(0, clears)

        clear.performClick()
        composeRule.onNodeWithText("清空").performClick()
        assertEquals(1, clears)
    }

    /**
     * The whole point of the stored list: a failed refresh must not take the rows away.
     *
     * The strip says so instead — with the site's own reason, since 需要登录后查看 and 网络开小差了
     * send the reader to do quite different things.
     */
    @Test
    fun `a failed refresh keeps the rows and admits the list is a snapshot`() {
        setScreen(state().copy(error = SiteError.Network))

        composeRule.onNodeWithText("网络开小差了，这是上次同步的列表").assertIsDisplayed()
        composeRule.onNodeWithText("已经离线的帖子").assertIsDisplayed()
        composeRule.onNodeWithText("重试").assertIsDisplayed()
    }

    /** In multi-select a tap ticks the row; nothing navigates until the mode is left. */
    @Test
    fun `tapping a row in multi-select toggles it`() {
        var opened: Long? = null
        var toggled: Long? = null
        setScreen(
            state(selection = setOf(1L)),
            onPostClick = { opened = it },
            onToggleSelection = { toggled = it },
        )

        composeRule.onNodeWithText("落后回复的帖子").performClick()

        assertEquals(null, opened)
        assertEquals(3L, toggled)
    }

    /** A security check is read, not verified: the button carries this screen's own web page. */
    @Test
    fun `a security check opens the collections page rather than the verification`() {
        val page = "https://www.nodeseek.com/space/7#/collections"
        var opened: String? = null
        var verified: String? = null
        setScreen(
            state = BookmarksUiState(entries = emptyList(), isSyncing = false, error = SiteError.SecurityCheck("https://www.nodeseek.com/api/x")),
            onOpenBrowser = { opened = it },
            onVerify = { verified = it },
            webPageUrl = page,
        )

        composeRule.onNodeWithText("在网页中打开").performClick()

        assertEquals(page, opened)
        assertEquals(null, verified)
    }
}
