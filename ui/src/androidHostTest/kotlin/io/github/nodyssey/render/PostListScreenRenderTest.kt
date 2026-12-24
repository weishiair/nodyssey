package io.github.nodyssey.render

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.nodyssey.data.Board
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.settings.BottomBarPosition
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.LocalFloatingBottomBarHeight
import io.github.nodyssey.ui.common.bottomBarClearance
import io.github.nodyssey.ui.navigation.FloatingBottomNavigationBar
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.nodyssey.ui.postlist.HomeFeedStates
import io.github.nodyssey.ui.postlist.LocalSelectedPostId
import io.github.nodyssey.ui.postlist.PostListScreen
import io.github.nodyssey.ui.postlist.PostListUiState
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.liquidGlassBackdropSource
import io.github.plaza.designsys.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 首页 feed in both themes — the app's front door, so the first picture on the promo page.
 *
 * Avatars are left `null` on purpose: the JVM has no network, so a real `/avatar/<uid>.png` would
 * never paint. `null` takes the same fallback the app uses for a picture-less account — the coloured
 * monogram — which renders deterministically and reads far better than an empty grey square.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class PostListScreenRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun onlyWhenRendering() = assumeRendering()

    @Composable
    private fun Screen(
        darkTheme: Boolean,
        pureWhite: Boolean = false,
        inkPaper: Boolean = false,
        einkMode: Boolean = false,
        density: DisplayDensity = DisplayDensity.STANDARD,
        fontScale: Float = 1f,
        posts: List<FeedPost> = FEED,
    ) {
        PlazaTheme(
            darkTheme = darkTheme,
            fontScale = fontScale,
            pureWhite = pureWhite,
            inkPaper = inkPaper,
            einkMode = einkMode,
        ) {
            CompositionLocalProvider(LocalDisplayDensity provides density) {
                Feed(posts = posts)
            }
        }
    }

    /**
     * The feed as the shell hosts it under 毛玻璃: 翻页栏 on, the floating navigation capsule over the
     * list, and one row open beside the thread.
     */
    @Composable
    private fun GlassShell(
        darkTheme: Boolean,
        inkPaper: Boolean = false,
        density: DisplayDensity = DisplayDensity.STANDARD,
        posts: List<FeedPost> = FEED,
    ) {
        PlazaTheme(darkTheme = darkTheme, pureWhite = !inkPaper, inkPaper = inkPaper, frostedGlass = true) {
            val navBackdrop = rememberLiquidGlassBackdrop()
            var navHidden by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalFloatingBottomBarHeight provides BottomBarPosition.MEDIUM.bottomBarClearance,
                    LocalSelectedPostId provides 4L,
                    LocalDisplayDensity provides density,
                ) {
                    Box(Modifier.fillMaxSize().liquidGlassBackdropSource(navBackdrop)) {
                        Feed(
                            state = PostListUiState(boards = BOARDS, pageBarEnabled = true, totalPages = 100),
                            posts = posts,
                            onNavigationBarHiddenChanged = { navHidden = it },
                        )
                    }
                }
                if (!navHidden) {
                    CompositionLocalProvider(
                        LocalLiquidGlassBackdrop provides navBackdrop,
                        LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                    ) {
                        FloatingBottomNavigationBar(
                            current = TopLevelDestination.HOME,
                            onSelect = {},
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Feed(
        state: PostListUiState = PostListUiState(boards = BOARDS),
        posts: List<FeedPost> = FEED,
        onNavigationBarHiddenChanged: (Boolean) -> Unit = {},
    ) {
        val feed =
            remember(posts) {
                flowOf(
                    PagingData.from(
                        data = posts,
                        sourceLoadStates =
                        LoadStates(
                            refresh = LoadState.NotLoading(false),
                            prepend = LoadState.NotLoading(true),
                            append = LoadState.NotLoading(true),
                        ),
                    ),
                )
            }
        PostListScreen(
            state = state,
            postsFor = { feed.collectAsLazyPagingItems() },
            feedStates = rememberSaveable(saver = HomeFeedStates.Saver) { HomeFeedStates() },
            onPostClick = {},
            onBoardClick = {},
            onSortChange = {},
            onSignInClick = {},
            onRecoverInBrowser = {},
            onOpenBrowser = {},
            onNavigationBarHiddenChanged = onNavigationBarHiddenChanged,
        )
    }

    @Test
    fun `the feed in light`() {
        composeRule.setContent { Screen(darkTheme = false) }

        composeRule.onRoot().captureRender("post-list-light")
    }

    @Test
    fun `the feed in dark`() {
        composeRule.setContent { Screen(darkTheme = true) }

        composeRule.onRoot().captureRender("post-list-dark")
    }

    @Test
    fun `the feed in pure white`() {
        composeRule.setContent { Screen(darkTheme = false, pureWhite = true) }

        composeRule.onRoot().captureRender("post-list-pure-white")
    }

    @Test
    fun `pure white light feed under glass chrome`() {
        composeRule.setContent { GlassShell(darkTheme = false) }
        composeRule.onRoot().captureRender("post-list-pure-white-glass")
    }

    @Test
    fun `neutral dark feed under glass chrome`() {
        composeRule.setContent { GlassShell(darkTheme = true) }
        composeRule.onRoot().captureRender("post-list-neutral-dark-glass")
    }

    @Test
    fun `neutral dark feed`() {
        composeRule.setContent { Screen(darkTheme = true, pureWhite = true) }
        composeRule.onRoot().captureRender("post-list-neutral-dark")
    }

    @Test
    fun `ink paper feed in light`() {
        composeRule.setContent { Screen(darkTheme = false, inkPaper = true) }
        composeRule.onRoot().captureRender("post-list-ink-paper-light")
    }

    @Test
    fun `ink paper feed in dark`() {
        composeRule.setContent { Screen(darkTheme = true, inkPaper = true) }
        composeRule.onRoot().captureRender("post-list-ink-paper-dark")
    }

    @Test
    fun `ink paper feed under glass chrome in light`() {
        composeRule.setContent { GlassShell(darkTheme = false, inkPaper = true) }
        composeRule.onRoot().captureRender("post-list-ink-paper-light-glass")
    }

    @Test
    fun `ink paper feed under glass chrome in dark`() {
        composeRule.setContent { GlassShell(darkTheme = true, inkPaper = true) }
        composeRule.onRoot().captureRender("post-list-ink-paper-dark-glass")
    }

    @Test
    fun `eink feed shows grey read mark blocks`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalSelectedPostId provides 5L) {
                Screen(darkTheme = false, einkMode = true)
            }
        }
        composeRule.onRoot().captureRender("post-list-eink")
    }

    /** The two menus of the header, open over the feed; each marks its current entry. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun `the sort menu in light`() {
        composeRule.setContent { Screen(darkTheme = false) }
        composeRule.onNodeWithContentDescription("排序方式").performClick()
        composeRule.waitForIdle()

        captureScreenRoboImage(filePath = "build/outputs/renders/post-list-sort-light.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun `the site switcher in light`() {
        composeRule.setContent { Screen(darkTheme = false) }
        composeRule.onNodeWithContentDescription("切换站点").performClick()
        composeRule.waitForIdle()

        captureScreenRoboImage(filePath = "build/outputs/renders/post-list-sites-light.png")
    }

    /** The board strip opened over the feed: every board as a wrapped grid of pills. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun `the board strip expanded in light`() {
        composeRule.setContent { Screen(darkTheme = false) }
        composeRule.onNodeWithContentDescription("全部版块").performClick()
        composeRule.waitForIdle()

        captureScreenRoboImage(filePath = "build/outputs/renders/post-list-boards-light.png")
    }

    /** Scrolled down under glass chrome: the collapsed page rail becomes the one-tap refresh pill. */
    @Test
    fun `scrolled glass feed swaps collapsed rail to refresh in dark`() {
        composeRule.setContent { GlassShell(darkTheme = true) }
        composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("自建 NAS", substring = true)))
            .onLast()
            .performTouchInput { swipeUp(startY = bottom * 0.85f, endY = top + 80f) }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRender("post-list-scroll-refresh-dark")
    }

    @Test
    fun `scrolled glass feed swaps collapsed rail to refresh in light`() {
        composeRule.setContent { GlassShell(darkTheme = false) }
        composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("自建 NAS", substring = true)))
            .onLast()
            .performTouchInput { swipeUp(startY = bottom * 0.85f, endY = top + 80f) }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRender("post-list-scroll-refresh-light")
    }

    @Test
    fun `compact feed in light`() {
        composeRule.setContent { Screen(darkTheme = false, density = DisplayDensity.COMPACT, posts = COMPACT_FEED) }

        composeRule.onRoot().captureRender("post-list-compact-light")
    }

    @Test
    fun `compact feed in dark`() {
        composeRule.setContent { Screen(darkTheme = true, density = DisplayDensity.COMPACT, posts = COMPACT_FEED) }

        composeRule.onRoot().captureRender("post-list-compact-dark")
    }

    @Test
    fun `compact feed under glass chrome in pure white`() {
        composeRule.setContent { GlassShell(darkTheme = false, density = DisplayDensity.COMPACT, posts = COMPACT_FEED) }

        composeRule.onRoot().captureRender("post-list-compact-pure-white-glass")
    }

    @Test
    fun `compact feed at the largest reading size`() {
        composeRule.setContent {
            Screen(darkTheme = false, density = DisplayDensity.COMPACT, fontScale = 1.5f, posts = COMPACT_FEED)
        }

        composeRule.onRoot().captureRender("post-list-compact-large-text")
    }

    @Test
    fun `scrolled compact feed in light`() {
        composeRule.setContent { GlassShell(darkTheme = false, density = DisplayDensity.COMPACT, posts = COMPACT_FEED) }
        composeRule.onAllNodes(hasScrollAction() and hasAnyDescendant(hasText("自建 NAS", substring = true)))
            .onLast()
            .performTouchInput { swipeUp(startY = bottom * 0.85f, endY = top + 80f) }
        composeRule.waitForIdle()

        composeRule.onRoot().captureRender("post-list-compact-scroll-light")
    }

    private companion object {
        val BOARDS =
            listOf(
                Board(null, "综合", null),
                Board("daily", "日常", null),
                Board("tech", "技术", null),
                Board("info", "情报", null),
                Board("trade", "交易", null),
                Board("review", "测评", null),
                Board("carpool", "拼车", null),
                Board("dev", "Dev", null),
                Board("life", "生活", null),
                Board("photo-share", "贴图", null),
            )

        private fun post(
            id: Long,
            title: String,
            author: String,
            category: String,
            comments: Int,
            views: Int,
            lastActive: String,
            lastCommenter: String? = null,
            newComments: Int = 0,
            pinned: Boolean = false,
            awarded: Boolean = false,
            read: Boolean = false,
        ) = FeedPost(
            summary =
            PostSummary(
                postId = id,
                title = title,
                authorName = author,
                authorUid = id,
                avatarUrl = null,
                categoryTitle = category,
                categorySlug = category,
                viewCount = views,
                commentCount = comments,
                lastActiveText = lastActive,
                lastActiveTitle = null,
                lastCommenterName = lastCommenter,
                isPinned = pinned,
                isLocked = false,
                isAwarded = awarded,
            ),
            isRead = read,
            newCommentCount = newComments,
            page = null,
        )

        val FEED =
            listOf(
                post(1, "【公告】NodeSeek 社区行为准则与版规更新", "管理员", "公告", 42, 8600, "5分钟前", pinned = true),
                post(8, "【公告】鸡腿与星辰的获取和使用说明", "管理员", "公告", 17, 5200, "2小时前", pinned = true),
                post(2, "自建 NAS 一年，聊聊我踩过的那些坑和真香时刻", "homelab_er", "技术", 128, 3400, "刚刚", "轻舟", newComments = 6, awarded = true),
                post(3, "有没有那种用了就回不去的小众 App，求推荐", "轻舟", "日常", 87, 2100, "3分钟前", "nas_newbie", newComments = 2),
                post(4, "黑五机场怎么选？把我对比的几家整理成了表格", "过路人", "情报", 65, 4800, "12分钟前", "Sakura"),
                post(5, "第一次跑长文本翻译，本地模型和 API 的取舍", "codemonkey", "技术", 33, 1500, "18分钟前", "阿杰", read = true),
                post(6, "深夜放毒：分享一个我常做的十分钟快手菜", "厨房杀手", "日常", 54, 1900, "26分钟前", "homelab_er", read = true),
                post(7, "关于最近 VPS 涨价，说说我的续费策略", "省钱达人", "情报", 19, 900, "34分钟前", "过路人", read = true),
            )

        val COMPACT_FEED =
            FEED +
                listOf(
                    post(9, "【出】剩余价值包 push 出 JP.TKY.TRI.Basic 年付", "demain", "交易", 6, 124, "38分钟前"),
                    post(10, "收北京腾讯云无忧 235 轻量，带价私信", "jswcph", "交易", 0, 28, "42分钟前"),
                    post(11, "移动宽带回馈老用户，十一年合约一次性交三年费还送手机值不值", "宝宝困困", "日常", 53, 1551, "45分钟前", read = true),
                    post(12, "实测 Cloudflare Workers 搭配 D1 跑小型探针的免费额度上限", "netrunner", "Dev", 31, 2410, "51分钟前", awarded = true),
                    post(13, "关于 9929 和 10099 晚高峰丢包率对比，附三天连续采样", "mx1990", "测评", 16, 863, "1小时前"),
                    post(14, "为什么 Codex 额度还没重置，有同样遇到的吗？", "bigxiang", "日常", 9, 412, "1小时前", read = true),
                    post(15, "【车找人】Office 365 土区家庭版两年老车差一人", "ycyppq", "拼车", 4, 219, "2小时前"),
                )
    }
}
