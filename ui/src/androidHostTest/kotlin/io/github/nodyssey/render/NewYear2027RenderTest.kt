package io.github.nodyssey.render

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import io.github.nodyssey.data.settings.ColorSource
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.ui.profile.ProfileDestinations
import io.github.nodyssey.ui.profile.ProfileScreen
import io.github.nodyssey.ui.profile.ProfileUiState
import io.github.nodyssey.ui.settings.NewYear2027VoyageDialog
import io.github.nodyssey.ui.settings.theme.NEW_YEAR_2027_PRESET_ID
import io.github.nodyssey.ui.settings.theme.ThemeSettingsScreen
import io.github.plaza.designsys.theme.PlazaSoftPalette
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Visual renders for the 2027 New Year easter egg surfaces, opt-in via `-PrenderUi`. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class NewYear2027RenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun onlyWhenRendering() = assumeRendering()

    @Test
    fun `voyage dialog in light`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = false, softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                NewYear2027VoyageDialog(
                    versionName = "1.4.4",
                    isThemeActive = false,
                    onApplyTheme = {},
                    onShare = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onRoot().captureRender("new-year-2027-voyage-light")
    }

    @Test
    fun `voyage dialog in dark`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = true, softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                NewYear2027VoyageDialog(
                    versionName = "1.4.4",
                    isThemeActive = true,
                    onApplyTheme = {},
                    onShare = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onRoot().captureRender("new-year-2027-voyage-dark")
    }

    @Test
    @Config(qualifiers = "w360dp-h1100dp")
    fun `theme settings with Starlight 2027 in light`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = false, softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                ThemeSettingsScreen(
                    settings = UserSettings(
                        colorSource = ColorSource.PRESET,
                        presetId = NEW_YEAR_2027_PRESET_ID,
                        newYear2027ThemeUnlocked = true,
                    ),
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
        composeRule.onRoot().captureRender("new-year-2027-theme-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h1100dp")
    fun `theme settings with Starlight 2027 in dark`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = true, softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                ThemeSettingsScreen(
                    settings = UserSettings(
                        colorSource = ColorSource.PRESET,
                        presetId = NEW_YEAR_2027_PRESET_ID,
                        newYear2027ThemeUnlocked = true,
                    ),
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
        composeRule.onRoot().captureRender("new-year-2027-theme-dark")
    }

    @Test
    fun `profile 2027 seasonal banner in light`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = false, softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                ProfileScreen(
                    state = ProfileUiState(
                        isSignedIn = true,
                        uid = 1001L,
                        displayName = "Nodyssey",
                        level = "Lv 5",
                        rank = 5,
                        chickenCount = 2027,
                        starCount = 88,
                        hasSignedInToday = true,
                        attendanceKnown = true,
                        attendanceGain = 10,
                        showNewYear2027Banner = true,
                    ),
                    destinations = ProfileDestinations(),
                    onSignIn = {},
                    onRetry = {},
                    onOpenWebsite = {},
                    onVerify = {},
                    onAttendance = {},
                    onAttendanceBoard = {},
                )
            }
        }
        composeRule.onRoot().captureRender("new-year-2027-profile-light")
    }
}
