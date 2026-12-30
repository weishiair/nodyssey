package io.github.nodyssey.ui.settings.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.ui.account.AccountMessage
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h900dp")
class HolidayThemeInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `crossing midnight into a holiday keeps the open gallery sheet alive`() {
        var today by mutableStateOf(LocalDate(2026, 12, 23))
        composeRule.setContent {
            val active = holidayOn(today)?.holiday
            PlazaTheme(schemeOverride = active?.colorScheme(darkTheme = false)) {
                CompositionLocalProvider(
                    LocalHolidayDate provides today,
                    LocalActiveHoliday provides active,
                ) {
                    ThemeSettingsScreen(
                        settings = UserSettings(holidayTheme = true),
                        isSignedIn = true,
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

        // Open the gallery sheet on an off-season day (bottom entry row).
        composeRule.onNodeWithText("节日主题").performScrollTo().performClick()
        composeRule.onNodeWithText("启用节日主题").performScrollTo().assertIsDisplayed()

        // Cross midnight into Christmas Eve: the entry moves from the off-season row to the top banner.
        composeRule.runOnIdle { today = LocalDate(2026, 12, 24) }
        composeRule.waitForIdle()

        // The sheet must stay open instead of unmounting with the off-season row, and update its subtitle.
        composeRule.onNodeWithText("启用节日主题").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("圣诞节主题生效中 · 至12月26日").assertIsDisplayed()
    }

    @Test
    fun `sync failure banner inside the holiday sheet exposes a working retry action`() {
        var retries = 0
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalHolidayDate provides LocalDate(2026, 12, 25)) {
                    HolidayGallerySheet(
                        holidayThemeEnabled = true,
                        einkMode = false,
                        isSignedIn = true,
                        skippedHolidays = emptySet(),
                        syncError = AccountMessage.Failure(SiteError.Network),
                        onDismiss = {},
                        onToggleHolidayTheme = {},
                        onRetryHolidaySync = { retries += 1 },
                        onHolidayPaused = {},
                    )
                }
            }
        }

        composeRule.onNodeWithText("重试").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, retries)
    }
}
