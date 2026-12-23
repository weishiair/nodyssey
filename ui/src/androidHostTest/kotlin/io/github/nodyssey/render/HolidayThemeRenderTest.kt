package io.github.nodyssey.render

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.nodyssey.data.Board
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.postlist.HomeFeedStates
import io.github.nodyssey.ui.postlist.PostListScreen
import io.github.nodyssey.ui.postlist.PostListUiState
import io.github.nodyssey.ui.settings.theme.Holiday
import io.github.nodyssey.ui.settings.theme.HolidayActions
import io.github.nodyssey.ui.settings.theme.HolidayAtmosphereBackdrop
import io.github.nodyssey.ui.settings.theme.InteractiveHolidayMedallion
import io.github.nodyssey.ui.settings.theme.LocalActiveHoliday
import io.github.nodyssey.ui.settings.theme.LocalHolidayActions
import io.github.nodyssey.ui.settings.theme.LocalHolidayDate
import io.github.nodyssey.ui.settings.theme.ThemeSettingsScreen
import io.github.nodyssey.ui.settings.theme.colorScheme
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Spacing
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the redesigned holiday home header, gallery sheet, and theme settings banner across
 * key festivals and light/dark modes.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class HolidayThemeRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun onlyWhenRendering() = assumeRendering()

    @Composable
    private fun HolidayFeed(
        holiday: Holiday,
        date: LocalDate,
        darkTheme: Boolean,
    ) {
        val feed = remember {
            flowOf(
                PagingData.from(
                    data = FEED,
                    sourceLoadStates = LoadStates(
                        refresh = LoadState.NotLoading(false),
                        prepend = LoadState.NotLoading(true),
                        append = LoadState.NotLoading(true),
                    ),
                ),
            )
        }
        PlazaTheme(darkTheme = darkTheme, schemeOverride = holiday.colorScheme(darkTheme)) {
            CompositionLocalProvider(
                LocalHolidayDate provides date,
                LocalActiveHoliday provides holiday,
                LocalHolidayActions provides HolidayActions(holidayThemeEnabled = true, isSignedIn = true),
            ) {
                PostListScreen(
                    state = PostListUiState(boards = BOARDS),
                    postsFor = { feed.collectAsLazyPagingItems() },
                    feedStates = rememberSaveable(saver = HomeFeedStates.Saver) { HomeFeedStates() },
                    onPostClick = {},
                    onBoardClick = {},
                    onSortChange = {},
                    onSignInClick = {},
                    onRecoverInBrowser = {},
                    onOpenBrowser = {},
                )
            }
        }
    }

    @Composable
    private fun HolidayThemePage(
        date: LocalDate,
        activeHoliday: Holiday?,
        darkTheme: Boolean,
        holidayEnabled: Boolean = true,
    ) {
        PlazaTheme(
            darkTheme = darkTheme,
            pureWhite = activeHoliday == null,
            schemeOverride = activeHoliday?.colorScheme(darkTheme),
        ) {
            CompositionLocalProvider(
                LocalHolidayDate provides date,
                LocalActiveHoliday provides activeHoliday,
                LocalHolidayActions provides HolidayActions(holidayThemeEnabled = holidayEnabled, isSignedIn = true),
            ) {
                ThemeSettingsScreen(
                    settings = UserSettings(holidayTheme = holidayEnabled),
                    onBack = {},
                    onColorSourceChange = {},
                    onPresetSelected = {},
                    onCustomSeedSelected = {},
                    onPaletteStyleChange = {},
                    onSaveTheme = { _, _ -> },
                    onDeleteTheme = {},
                )
            }
        }
    }

    @Test
    fun `Christmas home feed in light`() {
        composeRule.setContent { HolidayFeed(Holiday.CHRISTMAS, LocalDate(2026, 12, 25), darkTheme = false) }
        composeRule.onRoot().captureRender("holiday-v2-home-christmas-light")
    }

    @Test
    fun `Christmas home feed in dark`() {
        composeRule.setContent { HolidayFeed(Holiday.CHRISTMAS, LocalDate(2026, 12, 25), darkTheme = true) }
        composeRule.onRoot().captureRender("holiday-v2-home-christmas-dark")
    }

    @Test
    fun `Spring Festival home feed in light`() {
        composeRule.setContent { HolidayFeed(Holiday.SPRING_FESTIVAL, LocalDate(2027, 2, 6), darkTheme = false) }
        composeRule.onRoot().captureRender("holiday-v2-home-spring-light")
    }

    @Test
    fun `Mid-Autumn home feed in dark`() {
        composeRule.setContent { HolidayFeed(Holiday.MID_AUTUMN, LocalDate(2026, 9, 25), darkTheme = true) }
        composeRule.onRoot().captureRender("holiday-v2-home-mid-autumn-dark")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun `holiday gallery sheet in Christmas light`() {
        composeRule.setContent { HolidayFeed(Holiday.CHRISTMAS, LocalDate(2026, 12, 25), darkTheme = false) }
        composeRule.onNodeWithText("圣诞节").performClick()
        composeRule.waitForIdle()
        captureScreenRoboImage(filePath = "build/outputs/renders/holiday-v2-sheet-christmas-light.png")
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun `holiday gallery sheet previewing Spring Festival dark during Christmas`() {
        composeRule.setContent { HolidayFeed(Holiday.CHRISTMAS, LocalDate(2026, 12, 25), darkTheme = false) }
        composeRule.onNodeWithText("圣诞节").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("春节").performClick()
        composeRule.onNodeWithText("浅色").performClick()
        composeRule.waitForIdle()
        captureScreenRoboImage(filePath = "build/outputs/renders/holiday-v2-sheet-spring-dark.png")
    }

    @Test
    fun `theme settings screen while Christmas is active`() {
        composeRule.setContent {
            HolidayThemePage(
                date = LocalDate(2026, 12, 25),
                activeHoliday = Holiday.CHRISTMAS,
                darkTheme = false,
            )
        }
        composeRule.onRoot().captureRender("holiday-v2-settings-active")
    }

    @Test
    @Config(qualifiers = "w360dp-h1100dp")
    fun `theme settings screen outside holiday season`() {
        composeRule.setContent {
            HolidayThemePage(
                date = LocalDate(2026, 12, 23),
                activeHoliday = null,
                darkTheme = false,
            )
        }
        composeRule.onRoot().captureRender("holiday-v2-settings-off-season")
    }

    /** Captures mid-flight particle shower & medallion ripple burst across four contrasting holidays. */
    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `easter egg shower and medallion burst mid-motion`() {
        composeRule.setContent {
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                listOf(
                    Triple(Holiday.CHRISTMAS, false, 0.42f),
                    Triple(Holiday.SPRING_FESTIVAL, true, 0.45f),
                    Triple(Holiday.MID_AUTUMN, true, 0.48f),
                    Triple(Holiday.VALENTINE, false, 0.44f),
                ).forEach { (holiday, dark, progress) ->
                    PlazaTheme(darkTheme = dark, schemeOverride = holiday.colorScheme(dark)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(136.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                            color = androidx.compose.material3.MaterialTheme.colorScheme.background,
                        ) {
                            Box(Modifier.fillMaxWidth()) {
                                HolidayAtmosphereBackdrop(
                                    holiday = holiday,
                                    darkTheme = dark,
                                    staticProgressOverride = progress,
                                    modifier = Modifier.matchParentSize(),
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 24.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                                ) {
                                    InteractiveHolidayMedallion(
                                        holiday = holiday,
                                        darkTheme = dark,
                                        size = 56.dp,
                                        staticBurstOverride = progress,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        composeRule.onRoot().captureRender("holiday-v2-easter-egg-motion")
    }

    private companion object {
        val BOARDS = listOf(
            Board(null, "综合", null),
            Board("daily", "日常", null),
            Board("tech", "技术", null),
            Board("info", "情报", null),
            Board("trade", "交易", null),
            Board("review", "测评", null),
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
            summary = PostSummary(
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

        val FEED = listOf(
            post(1, "【公告】NodeSeek 社区行为准则与版规更新", "管理员", "公告", 42, 8600, "5分钟前", pinned = true),
            post(8, "【公告】鸡腿与星辰的获取和使用说明", "管理员", "公告", 17, 5200, "2小时前", pinned = true),
            post(2, "自建 NAS 一年，聊聊我踩过的那些坑和真香时刻", "homelab_er", "技术", 128, 3400, "刚刚", "轻舟", newComments = 6, awarded = true),
            post(3, "有没有那种用了就回不去的小众 App，求推荐", "轻舟", "日常", 87, 2100, "3分钟前", "nas_newbie", newComments = 2),
            post(4, "黑五机场怎么选？把我对比的几家整理成了表格", "过路人", "情报", 65, 4800, "12分钟前", "Sakura"),
            post(5, "第一次跑长文本翻译，本地模型和 API 的取舍", "codemonkey", "技术", 33, 1500, "18分钟前", "阿杰", read = true),
            post(6, "深夜放毒：分享一个我常做的十分钟快手菜", "厨房杀手", "日常", 54, 1900, "26分钟前", "homelab_er", read = true),
        )
    }
}
