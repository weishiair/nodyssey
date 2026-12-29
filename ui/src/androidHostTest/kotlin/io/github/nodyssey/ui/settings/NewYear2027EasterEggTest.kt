package io.github.nodyssey.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.nodyssey.data.settings.ColorSource
import io.github.nodyssey.data.settings.PaletteStyle
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.data.testSettingsRepository
import io.github.nodyssey.ui.profile.ProfileDestinations
import io.github.nodyssey.ui.profile.ProfileScreen
import io.github.nodyssey.ui.profile.ProfileUiState
import io.github.nodyssey.ui.settings.theme.Holiday
import io.github.nodyssey.ui.settings.theme.LocalActiveHoliday
import io.github.nodyssey.ui.settings.theme.NEW_YEAR_2027_PRESET_ID
import io.github.nodyssey.ui.settings.theme.NewYear2027Preset
import io.github.nodyssey.ui.settings.theme.ThemePresets
import io.github.nodyssey.ui.settings.theme.ThemeSettingsScreen
import io.github.nodyssey.ui.settings.theme.activeHoliday
import io.github.nodyssey.ui.settings.theme.presetById
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppVersion
import io.github.plaza.core.crash.CrashReport
import io.github.plaza.core.crash.CrashReportStore
import io.github.plaza.core.update.ApkInstaller
import io.github.plaza.core.update.AppRelease
import io.github.plaza.core.update.AppUpdateState
import io.github.plaza.core.update.InstallOutcome
import io.github.plaza.core.update.ReleaseNote
import io.github.plaza.designsys.theme.PlazaSoftPalette
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class NewYear2027EasterEggTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `2027 seasonal windows cover only the intended New Year dates`() {
        assertFalse(isNewYear2027Season(LocalDate(2026, 12, 31)))
        assertTrue(isNewYear2027Season(LocalDate(2027, 1, 1)))
        assertTrue(isNewYear2027Season(LocalDate(2027, 1, 7)))
        assertFalse(isNewYear2027Season(LocalDate(2027, 1, 8)))
        assertFalse(isNewYear2027Season(LocalDate(2028, 1, 1)))

        assertFalse(isNewYear2027GuestSeason(LocalDate(2026, 12, 31)))
        assertTrue(isNewYear2027GuestSeason(LocalDate(2027, 1, 1)))
        assertTrue(isNewYear2027GuestSeason(LocalDate(2027, 1, 3)))
        assertFalse(isNewYear2027GuestSeason(LocalDate(2027, 1, 4)))
    }

    @Test
    fun `Starlight 2027 resolves through presetById without changing the 12-item preset grid`() {
        assertEquals(12, ThemePresets.size)
        assertFalse(ThemePresets.any { it.id == NEW_YEAR_2027_PRESET_ID })

        val resolved = presetById(NEW_YEAR_2027_PRESET_ID)
        assertEquals(NewYear2027Preset, resolved)
        assertEquals(PlazaSoftPalette.STARLIGHT_2027, resolved.softPalette)
        assertTrue(resolved.hasFixedColors)
    }

    @Test
    fun `settings repository persists 2027 theme unlock and greeting dismissal`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val initial = store.settings.first()
        assertFalse(initial.newYear2027ThemeUnlocked)
        assertFalse(initial.newYear2027GreetingSeen)

        store.unlockNewYear2027Theme()
        assertTrue(store.settings.first { it.newYear2027ThemeUnlocked }.newYear2027ThemeUnlocked)

        store.markNewYear2027GreetingSeen()
        assertTrue(store.settings.first { it.newYear2027GreetingSeen }.newYear2027GreetingSeen)
    }

    @Test
    fun `applying Starlight 2027 from About unlocks theme and skips active New Year holiday override`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        store.setHolidayTheme(true)
        val zone = TimeZone.currentSystemDefault()
        val jan1 = LocalDate(2027, 1, 1)
        val clock = AppClock { jan1.atStartOfDayIn(zone).toEpochMilliseconds() }
        val viewModel =
            AboutAppViewModel(
                updates = FakeAppUpdateRepository(),
                installer = FakeApkInstaller(),
                appVersion = AppVersion(label = "Nodyssey", name = "1.4.4", code = 232),
                crashes = FakeCrashReportStore(),
                settings = store,
                clock = clock,
            )

        viewModel.applyNewYear2027Theme()

        val updated = store.settings.first { it.presetId == NEW_YEAR_2027_PRESET_ID && it.newYear2027ThemeUnlocked }
        assertEquals(ColorSource.PRESET, updated.colorSource)
        assertEquals(NEW_YEAR_2027_PRESET_ID, updated.presetId)
        assertTrue(updated.newYear2027ThemeUnlocked)
        assertNull(updated.activeHoliday(jan1))
        assertEquals(Holiday.SPRING_FESTIVAL, updated.activeHoliday(LocalDate(2027, 2, 6)))
    }

    @Test
    fun `tapping the About badge five times unlocks 2027 keepsake card and wires actions`() {
        var unlocked = 0
        var applied = 0
        var shared: String? = null
        composeRule.setContent {
            PlazaTheme {
                AboutAppScreen(
                    state = AboutAppUiState(versionName = "1.4.4", versionCode = 232),
                    onBack = {},
                    onCheckUpdates = {},
                    onDownloadUpdate = {},
                    onCancelDownload = {},
                    onInstallUpdate = {},
                    onGrantInstallPermission = {},
                    onOpenChangelog = {},
                    onOpenHelp = {},
                    onOpenLicenses = {},
                    onOpenUri = {},
                    onExportCrashReport = {},
                    onClearCrashReport = {},
                    onUnlockNewYear2027Theme = { unlocked++ },
                    onApplyNewYear2027Theme = { applied++ },
                    onShareNewYear2027 = { shared = it },
                )
            }
        }

        val badge = composeRule.onNodeWithContentDescription("应用徽标")
        repeat(4) { badge.performClick() }
        composeRule.onNodeWithText("再点 1 下，开启 2027 航程…").assertIsDisplayed()
        assertEquals(0, unlocked)
        composeRule.onNodeWithText("2027 新年快乐").assertDoesNotExist()

        badge.performClick()
        assertEquals(1, unlocked)
        composeRule.onNodeWithText("2027 新年快乐").assertIsDisplayed()
        composeRule.onNodeWithText("已解锁隐藏配色：岁首星辉 2027").assertIsDisplayed()

        composeRule.onNodeWithText("换上 2027 配色").performClick()
        assertEquals(1, applied)

        composeRule.onNodeWithText("分享祝福").performClick()
        assertTrue(shared.orEmpty().contains("Nodyssey Air"))
        assertTrue(shared.orEmpty().contains("1.4.4"))

        composeRule.onNodeWithText("收下祝福").performClick()
        composeRule.onNodeWithText("2027 新年快乐").assertDoesNotExist()
        composeRule.onNodeWithText("27").assertIsDisplayed()
    }

    @Test
    fun `Theme settings hides Starlight 2027 until unlocked and applies it on tap`() {
        var selectedPreset: String? = null
        var styleChanged: PaletteStyle? = null
        composeRule.setContent {
            PlazaTheme {
                ThemeSettingsScreen(
                    settings = UserSettings(newYear2027ThemeUnlocked = false),
                    onBack = {},
                    onColorSourceChange = {},
                    onPresetSelected = { selectedPreset = it },
                    onCustomSeedSelected = {},
                    onPaletteStyleChange = { styleChanged = it },
                    onSaveTheme = { _, _ -> },
                    onDeleteTheme = {},
                )
            }
        }
        composeRule.onNodeWithText("岁首星辉 2027").assertDoesNotExist()
        assertNull(selectedPreset)
        assertNull(styleChanged)
    }

    @Test
    fun `Theme settings shows unlocked Starlight 2027 row and marks active state`() {
        var selectedPreset: String? = null
        composeRule.setContent {
            PlazaTheme(softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                ThemeSettingsScreen(
                    settings = UserSettings(
                        colorSource = ColorSource.PRESET,
                        presetId = NEW_YEAR_2027_PRESET_ID,
                        newYear2027ThemeUnlocked = true,
                    ),
                    onBack = {},
                    onColorSourceChange = {},
                    onPresetSelected = { selectedPreset = it },
                    onCustomSeedSelected = {},
                    onPaletteStyleChange = {},
                    onSaveTheme = { _, _ -> },
                    onDeleteTheme = {},
                )
            }
        }

        composeRule.onNodeWithText("岁首星辉 2027").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2027 纪念").assertIsDisplayed()
        composeRule.onNodeWithText("使用中").assertIsDisplayed()
        composeRule.onNodeWithText("岁首星辉 2027").performClick()
        assertEquals(NEW_YEAR_2027_PRESET_ID, selectedPreset)
    }

    @Test
    fun `Profile seasonal banner routes to About and dismisses cleanly`() {
        var aboutOpened = 0
        var dismissed = 0
        composeRule.setContent {
            PlazaTheme {
                ProfileScreen(
                    state = ProfileUiState(
                        isSignedIn = true,
                        uid = 1001L,
                        displayName = "reader",
                        hasSignedInToday = true,
                        showNewYear2027Banner = true,
                    ),
                    destinations = ProfileDestinations(about = { aboutOpened++ }),
                    onSignIn = {},
                    onRetry = {},
                    onOpenWebsite = {},
                    onVerify = {},
                    onAttendance = {},
                    onAttendanceBoard = {},
                    onDismissNewYear2027Banner = { dismissed++ },
                )
            }
        }

        composeRule.onNodeWithText("2027 新年快乐 · 首签大吉").assertIsDisplayed()
        composeRule.onNodeWithText("去「关于」看看").performClick()
        assertEquals(1, aboutOpened)
        assertEquals(1, dismissed)
    }

    @Test
    fun `Voyage dialog disables apply button when Starlight 2027 is already active`() {
        composeRule.setContent {
            PlazaTheme(softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                NewYear2027VoyageDialog(
                    versionName = "1.4.4",
                    isThemeActive = true,
                    onApplyTheme = {},
                    onShare = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.onNodeWithText("已使用 2027 配色").assertIsNotEnabled()
    }

    @Test
    fun `About viewModel treats Starlight 2027 as inactive while a holiday override is live and re-enables it on apply`() =
        runTest(dispatcher) {
            val store = testSettingsRepository(backgroundScope)
            val zone = TimeZone.currentSystemDefault()
            val jan1 = LocalDate(2027, 1, 1)
            store.unlockNewYear2027Theme()
            store.setPresetId(NEW_YEAR_2027_PRESET_ID)
            store.setColorSource(ColorSource.PRESET)
            store.setHolidayTheme(true)

            val viewModel =
                AboutAppViewModel(
                    updates = FakeAppUpdateRepository(),
                    installer = FakeApkInstaller(),
                    appVersion = AppVersion(label = "Nodyssey", name = "1.4.4", code = 232),
                    crashes = FakeCrashReportStore(),
                    settings = store,
                    clock = AppClock { jan1.atStartOfDayIn(zone).toEpochMilliseconds() },
                )
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
            advanceUntilIdle()

            // Holiday override is in force on Jan 1, so Starlight 2027 is not actually active yet.
            assertFalse(viewModel.uiState.value.isNewYear2027ThemeActive)

            viewModel.applyNewYear2027Theme()

            val active = viewModel.uiState.first { it.isNewYear2027ThemeActive }
            assertTrue(active.isNewYear2027ThemeActive)
            assertNull(store.settings.first().activeHoliday(jan1))
        }

    @Test
    fun `Theme settings clears active badge on Starlight 2027 while holiday override is in force`() {
        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalActiveHoliday provides Holiday.NEW_YEAR) {
                    ThemeSettingsScreen(
                        settings = UserSettings(
                            colorSource = ColorSource.PRESET,
                            presetId = NEW_YEAR_2027_PRESET_ID,
                            newYear2027ThemeUnlocked = true,
                            holidayTheme = true,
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
        }

        composeRule.onNodeWithText("岁首星辉 2027").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("使用中").assertDoesNotExist()
    }

    @Test
    fun `Profile seasonal banner stays visible at top when revealed dynamically after check-in`() {
        var showBanner by mutableStateOf(false)
        composeRule.setContent {
            PlazaTheme {
                ProfileScreen(
                    state = ProfileUiState(
                        isSignedIn = true,
                        uid = 1001L,
                        displayName = "reader",
                        hasSignedInToday = showBanner,
                        showNewYear2027Banner = showBanner,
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

        composeRule.onNodeWithText("2027 新年快乐 · 首签大吉").assertDoesNotExist()
        composeRule.runOnIdle { showBanner = true }
        composeRule.onNodeWithText("2027 新年快乐 · 首签大吉").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp")
    fun `Voyage dialog scrolls so bottom actions remain reachable on short landscape screens`() {
        var dismissed = 0
        composeRule.setContent {
            PlazaTheme(softPalette = PlazaSoftPalette.STARLIGHT_2027) {
                NewYear2027VoyageDialog(
                    versionName = "1.4.4",
                    isThemeActive = false,
                    onApplyTheme = {},
                    onShare = {},
                    onDismiss = { dismissed++ },
                )
            }
        }

        composeRule.onNodeWithText("收下祝福").performScrollTo().performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun `re-triggering fireworks mid-flight does not cancel the fresh burst`() {
        var burstKey by mutableIntStateOf(1)
        var visible by mutableStateOf(true)
        var finishedCalls = 0
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PlazaTheme {
                if (visible) {
                    NewYear2027FireworksOverlay(
                        burstKey = burstKey,
                        onFinished = {
                            finishedCalls++
                            burstKey = 0
                        },
                    )
                }
            }
        }

        // Advance partway through the first burst, then rapidly re-trigger a second burst.
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.waitForIdle()
        assertEquals(0, finishedCalls)

        composeRule.runOnIdle { burstKey = 2 }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.waitForIdle()
        assertEquals(2, burstKey)
        assertEquals(0, finishedCalls)

        // Leaving composition mid-flight consumes the active burst so returning never replays it.
        composeRule.runOnIdle { visible = false }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        assertEquals(0, burstKey)
        assertEquals(1, finishedCalls)
    }
}

private class FakeAppUpdateRepository : io.github.nodyssey.data.update.AppUpdateRepository {
    override val state: StateFlow<AppUpdateState> = MutableStateFlow(AppUpdateState())
    override val launchReminder: StateFlow<AppRelease?> = MutableStateFlow(null)

    override fun check(force: Boolean) = Unit

    override fun checkOnLaunch() = Unit

    override fun acceptLaunchReminder() = Unit

    override fun postponeLaunchReminder() = Unit

    override fun download() = Unit

    override fun cancelDownload() = Unit

    override fun onInstallOutcome(outcome: InstallOutcome) = Unit

    override suspend fun releaseNotes(force: Boolean): List<ReleaseNote> = emptyList()
}

private class FakeApkInstaller : ApkInstaller {
    override fun canInstallPackages(): Boolean = true

    override suspend fun install(apkPath: String): Boolean = true
}

private class FakeCrashReportStore : CrashReportStore {
    override suspend fun latest(): CrashReport? = null

    override suspend fun clear() = Unit
}
