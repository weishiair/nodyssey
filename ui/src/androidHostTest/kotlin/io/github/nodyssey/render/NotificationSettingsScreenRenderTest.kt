package io.github.nodyssey.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.ui.settings.NotificationPolling
import io.github.nodyssey.ui.settings.NotificationSettingsScreen
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 通知提醒 in both themes, tall enough to show the Telegram card at the bottom (6d). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1100dp")
class NotificationSettingsScreenRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun onlyWhenRendering() = assumeRendering()

    @Composable
    private fun Screen(darkTheme: Boolean, notificationPolling: NotificationPolling = NotificationPolling.FULL) {
        PlazaTheme(darkTheme = darkTheme) {
            NotificationSettingsScreen(
                settings = UserSettings(notificationsEnabled = true, notificationQuietHours = true),
                onBack = {},
                onEnabledChange = {},
                onPollMinutesChange = {},
                onWifiOnlyChange = {},
                onQuietHoursChange = {},
                onNotifyInteractionsChange = {},
                onNotifyMessagesChange = {},
                onOpenTelegram = {},
                onOpenLottery = {},
                notificationPolling = notificationPolling,
            )
        }
    }

    @Test
    fun `notification settings in light`() {
        composeRule.setContent { Screen(darkTheme = false) }

        composeRule.onRoot().captureRender("notification-settings-light")
    }

    @Test
    fun `notification settings in dark`() {
        composeRule.setContent { Screen(darkTheme = true) }

        composeRule.onRoot().captureRender("notification-settings-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `available iOS reminders in light`() {
        composeRule.setContent { Screen(darkTheme = false, notificationPolling = NotificationPolling.FORUM_ONLY) }
        composeRule.onRoot().captureRender("ios-notification-settings-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `available iOS reminders in dark`() {
        composeRule.setContent { Screen(darkTheme = true, notificationPolling = NotificationPolling.FORUM_ONLY) }
        composeRule.onRoot().captureRender("ios-notification-settings-dark")
    }

    /** 检查频率's sheet (6d2), a window of its own — hence the screen capture. */
    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `the frequency sheet in light`() {
        composeRule.setContent { Screen(darkTheme = false) }
        composeRule.onNodeWithText("检查频率").performClick()
        composeRule.waitForIdle()

        captureScreenRoboImage(filePath = "build/outputs/renders/notification-frequency-light.png")
    }
}
