package io.github.nodyssey.ui.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.nodyssey.data.attendance.AutoAttendanceConfig
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.data.settings.PadLayoutMode
import io.github.nodyssey.data.settings.ReadMarkStyle
import io.github.nodyssey.data.settings.ReportFormat
import io.github.nodyssey.data.settings.UserSettings
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `font size label follows drag state without applying it`() {
        var appliedScale: Float? = null
        composeRule.setContent {
            PlazaTheme {
                SettingsScreen(
                    state = SettingsUiState(UserSettings(fontScale = 1f)),
                    onBack = {},
                    onOpenTheme = {},
                    onThemeModeChange = {},
                    onReadMarkStyleChange = {},
                    onReadMarkColorChange = {},
                    onOneHandModeChange = {},
                    onFontScaleChange = { appliedScale = it },
                    onStickerUniformSizeChange = {},
                    onStickerSizeChange = {},
                    onImagesOnWifiOnlyChange = {},
                    onReportFormatChange = {},
                    onHomePageBarChange = {},
                    onUpdateCheckOnLaunchChange = {},
                    onUpdateDevChannelChange = {},
                    onClearCache = {},
                    appLinkHandlingEnabled = null,
                    onOpenAppLinkSettings = {},
                )
            }
        }

        // 阅读字号 is no longer in the first viewport: 已读标记 and 标记颜色 were added above it, so the
        // row has to be brought into view before a drag can land on it.
        val slider = composeRule.onNodeWithTag(BODY_FONT_SIZE_SLIDER_TAG)
        slider.performScrollTo()
        composeRule.onNodeWithText("16", useUnmergedTree = true).assertTextEquals("16")
        slider.performTouchInput {
            down(percentOffset(0.2f, 0.5f))
            moveTo(center, delayMillis = 100)
        }

        composeRule.onNodeWithText("16", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(appliedScale == null)

        slider.performTouchInput { up() }
    }

    @Test
    fun `font size applies only after the drag is released`() {
        var appliedScale: Float? = null
        composeRule.setContent {
            PlazaTheme {
                SettingsScreen(
                    state = SettingsUiState(UserSettings(fontScale = 1f)),
                    onBack = {},
                    onOpenTheme = {},
                    onThemeModeChange = {},
                    onReadMarkStyleChange = {},
                    onReadMarkColorChange = {},
                    onOneHandModeChange = {},
                    onFontScaleChange = { appliedScale = it },
                    onStickerUniformSizeChange = {},
                    onStickerSizeChange = {},
                    onImagesOnWifiOnlyChange = {},
                    onReportFormatChange = {},
                    onHomePageBarChange = {},
                    onUpdateCheckOnLaunchChange = {},
                    onUpdateDevChannelChange = {},
                    onClearCache = {},
                    appLinkHandlingEnabled = null,
                    onOpenAppLinkSettings = {},
                )
            }
        }

        composeRule
            .onNodeWithTag(BODY_FONT_SIZE_SLIDER_TAG)
            .performScrollTo()
            .performTouchInput { swipe(start = center, end = centerRight) }

        composeRule.waitForIdle()
        assertTrue(appliedScale != null)
    }

    @Test
    fun `e ink mode disables light and dark choices`() {
        showSettings(state = { SettingsUiState(UserSettings(einkMode = true)) })

        composeRule.onNodeWithText("浅色").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("深色").assertIsNotEnabled()
    }

    @Test
    fun `e ink mode disables read mark color swatches and shows light grey hint`() {
        var pickedColor = false
        showSettings(
            state = { SettingsUiState(UserSettings(einkMode = true, readMarkStyle = ReadMarkStyle.BLOCK)) },
            onReadMarkColorChange = { pickedColor = true },
        )

        composeRule.onNodeWithText("标记颜色").performScrollTo().assertExists()
        composeRule.onNodeWithText("墨水屏模式固定使用浅灰底色").performScrollTo().assertExists()
        composeRule.onNodeWithText("跟随主题").assertDoesNotExist()

        val swatches = composeRule.onAllNodesWithTag(READ_MARK_COLOR_SWATCH_TAG)
        swatches.assertCountEquals(11)
        swatches.assertAll(isNotEnabled())
        swatches[1].performClick()

        val custom = composeRule.onNodeWithTag(READ_MARK_COLOR_CUSTOM_TAG)
        custom.assertIsNotEnabled()
        custom.performClick()

        composeRule.waitForIdle()
        assertTrue(!pickedColor)
        composeRule.onNodeWithText("用这个颜色").assertDoesNotExist()
    }

    @Test
    fun `disabling uniform stickers hides their size slider`() {
        val state = mutableStateOf(SettingsUiState(UserSettings(stickerUniformSize = false)))
        showSettings(state = { state.value })
        composeRule.onNodeWithTag(STICKER_SIZE_SLIDER_TAG).assertDoesNotExist()

        composeRule.runOnIdle {
            state.value = state.value.copy(settings = state.value.settings.copy(stickerUniformSize = true))
        }
        composeRule.onNodeWithTag(STICKER_SIZE_SLIDER_TAG).performScrollTo().assertExists()
    }

    @Test
    fun `the read mark menu sends the chosen style and shows colors only when it paints a block`() {
        val state = mutableStateOf(SettingsUiState(UserSettings(readMarkStyle = ReadMarkStyle.DIM)))
        showSettings(
            state = { state.value },
            onReadMarkStyleChange = { style ->
                state.value = state.value.copy(settings = state.value.settings.copy(readMarkStyle = style))
            },
        )
        composeRule.onNodeWithText("标记颜色").assertDoesNotExist()

        composeRule.onNodeWithText("已读标记").performScrollTo().performClick()
        composeRule.onNodeWithText("整块染色（标已读）").performClick()

        composeRule.runOnIdle { assertEquals(ReadMarkStyle.BLOCK, state.value.settings.readMarkStyle) }
        composeRule.onNodeWithText("标记颜色").performScrollTo().assertExists()
    }

    @Test
    fun `only the floating pill offers to keep showing rewards after the limit`() {
        val settings = mutableStateOf(UserSettings())
        showSettings(
            state = { SettingsUiState(settings.value) },
            onCommentRewardsDisplayModeChange = { settings.value = settings.value.copy(commentRewardsDisplayMode = it) },
        )
        val afterReply = composeRule.onNodeWithText("回复后提示")
        val pill = composeRule.onNodeWithText("悬浮胶囊")
        val off = composeRule.onNode(hasText("关闭") and hasAnySibling(hasText("悬浮胶囊")))
        val keepAfterLimit = composeRule.onNodeWithText("领满后继续显示")
        afterReply.performScrollTo().assertIsSelected()
        keepAfterLimit.assertDoesNotExist()

        pill.performClick()
        composeRule.runOnIdle { assertEquals(CommentRewardsDisplayMode.PILL, settings.value.commentRewardsDisplayMode) }
        keepAfterLimit.performScrollTo().assertExists()

        off.performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(CommentRewardsDisplayMode.OFF, settings.value.commentRewardsDisplayMode) }
        keepAfterLimit.assertDoesNotExist()

        afterReply.performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(CommentRewardsDisplayMode.AFTER_REPLY, settings.value.commentRewardsDisplayMode) }
        keepAfterLimit.assertDoesNotExist()
    }

    @Test
    fun `the display density segment sends the chosen density enum`() {
        var selected: DisplayDensity? = null
        showSettings(
            state = { SettingsUiState(UserSettings(displayDensity = DisplayDensity.STANDARD)) },
            onDisplayDensityChange = { selected = it },
        )

        composeRule.onNodeWithText("紧凑").performScrollTo().performClick()

        composeRule.runOnIdle { assertEquals(DisplayDensity.COMPACT, selected) }
    }

    @Test
    fun `the report format segment sends the report format enum`() {
        var selected: ReportFormat? = null
        showSettings(
            state = { SettingsUiState(UserSettings(reportFormat = ReportFormat.SOURCE)) },
            onReportFormatChange = { selected = it },
        )

        composeRule.onNodeWithText("数据卡片").performScrollTo().performClick()

        composeRule.runOnIdle { assertEquals(ReportFormat.ADAPTED, selected) }
    }

    @Test
    fun `clearing the cache cannot be requested again until the current clear finishes`() {
        val state = mutableStateOf(SettingsUiState(isClearingCache = true))
        var requests = 0
        showSettings(state = { state.value }, onClearCache = { requests++ })
        val clear = composeRule.onNodeWithText("清除缓存")

        clear.performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(0, requests)
            state.value = state.value.copy(isClearingCache = false)
        }
        clear.performClick()
        composeRule.runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun `pad layout choice is hidden on phone screens`() {
        showSettings(state = { SettingsUiState() })

        composeRule.onNodeWithText("平板布局").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w840dp-h1200dp")
    fun `pad layout choice appears on tablets and sends the selected layout mode`() {
        var selected: PadLayoutMode? = null
        showSettings(
            state = { SettingsUiState(UserSettings(padLayoutMode = PadLayoutMode.SPLIT)) },
            onPadLayoutModeChange = { selected = it },
        )

        composeRule.onNodeWithText("整页").performScrollTo().performClick()

        composeRule.runOnIdle { assertEquals(PadLayoutMode.SINGLE, selected) }
    }

    @Test
    fun `attendance status is readable without becoming a clickable action`() {
        showSettings(
            state = { SettingsUiState() },
            attendanceConfig = AutoAttendanceConfig(enabled = true),
        )

        composeRule.onNodeWithText("签到状态").performScrollTo().assertHasNoClickAction()
    }

    private fun showSettings(
        state: () -> SettingsUiState,
        attendanceConfig: AutoAttendanceConfig = AutoAttendanceConfig(),
        onDisplayDensityChange: (DisplayDensity) -> Unit = {},
        onCommentRewardsDisplayModeChange: (CommentRewardsDisplayMode) -> Unit = {},
        onReadMarkStyleChange: (ReadMarkStyle) -> Unit = {},
        onReadMarkColorChange: (Int?) -> Unit = {},
        onReportFormatChange: (ReportFormat) -> Unit = {},
        onPadLayoutModeChange: (PadLayoutMode) -> Unit = {},
        onClearCache: () -> Unit = {},
    ) {
        composeRule.setContent {
            PlazaTheme {
                SettingsScreen(
                    state = state(),
                    appLinkHandlingEnabled = null,
                    attendanceConfig = attendanceConfig,
                    onOpenAppLinkSettings = {},
                    onBack = {},
                    onOpenTheme = {},
                    onThemeModeChange = {},
                    onDisplayDensityChange = onDisplayDensityChange,
                    onCommentRewardsDisplayModeChange = onCommentRewardsDisplayModeChange,
                    onReadMarkStyleChange = onReadMarkStyleChange,
                    onReadMarkColorChange = onReadMarkColorChange,
                    onOneHandModeChange = {},
                    onFontScaleChange = {},
                    onStickerUniformSizeChange = {},
                    onStickerSizeChange = {},
                    onImagesOnWifiOnlyChange = {},
                    onReportFormatChange = onReportFormatChange,
                    onHomePageBarChange = {},
                    onUpdateCheckOnLaunchChange = {},
                    onUpdateDevChannelChange = {},
                    onPadLayoutModeChange = onPadLayoutModeChange,
                    onClearCache = onClearCache,
                )
            }
        }
    }
}
