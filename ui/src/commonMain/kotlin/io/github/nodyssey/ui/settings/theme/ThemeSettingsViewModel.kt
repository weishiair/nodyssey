package io.github.nodyssey.ui.settings.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.account.AccountSettingsRepository
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.settings.BottomBarPosition
import io.github.nodyssey.data.settings.BottomBarStyle
import io.github.nodyssey.data.settings.ColorSource
import io.github.nodyssey.data.settings.PaletteStyle
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.account.AccountMessage
import io.github.plaza.core.AppClock
import io.github.plaza.designsys.theme.PlazaCharacterPalette
import io.github.plaza.designsys.theme.PlazaPaletteStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 主题 and its 动态取色 child, off one view model.
 *
 * Both screens edit the same six fields and neither holds anything the other does not; splitting
 * them would have meant two collectors on the same store and two chances for the seed the reader is
 * looking at to disagree with the one the app is drawing.
 */
class ThemeSettingsViewModel(
    private val settings: SettingsRepository,
    private val clock: AppClock = AppClock.System,
    private val account: AccountSettingsRepository? = null,
    private val session: SessionRepository? = null,
) : ViewModel() {
    private val holidaySyncError = MutableStateFlow<AccountMessage?>(null)
    private val signedInFlow = session?.state?.map { it.isSignedIn } ?: flowOf(account != null)

    val uiState: StateFlow<ThemeSettingsUiState> =
        combine(settings.settings, signedInFlow, holidaySyncError) { values, signedIn, syncError ->
            ThemeSettingsUiState(
                settings = values,
                isSignedIn = signedIn,
                holidaySyncError = syncError,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ThemeSettingsUiState(),
        )

    fun setHolidayTheme(enabled: Boolean) {
        holidaySyncError.value = null
        val sessionState = session?.state?.value
        val signedIn = sessionState?.isSignedIn ?: (account != null)
        val accountFingerprint = sessionState?.takeIf { it.isSignedIn }?.accountFingerprint
        viewModelScope.launch {
            when (
                val result = saveHolidayThemePreference(
                    enabled = enabled,
                    signedIn = signedIn,
                    settings = settings,
                    account = account,
                    accountFingerprint = accountFingerprint,
                )
            ) {
                HolidaySyncResult.Synced -> holidaySyncError.value = null
                HolidaySyncResult.Superseded -> Unit
                is HolidaySyncResult.Failed -> holidaySyncError.value = result.message
            }
        }
    }

    fun retryHolidaySync() {
        holidaySyncError.value = null
        val sessionState = session?.state?.value
        val signedIn = sessionState?.isSignedIn ?: (account != null)
        val accountFingerprint = sessionState?.takeIf { it.isSignedIn }?.accountFingerprint
        viewModelScope.launch {
            val enabled = settings.settings.first().holidayTheme
            when (
                val result = saveHolidayThemePreference(
                    enabled = enabled,
                    signedIn = signedIn,
                    settings = settings,
                    account = account,
                    accountFingerprint = accountFingerprint,
                )
            ) {
                HolidaySyncResult.Synced -> holidaySyncError.value = null
                HolidaySyncResult.Superseded -> Unit
                is HolidaySyncResult.Failed -> holidaySyncError.value = result.message
            }
        }
    }

    fun consumeHolidaySyncError() {
        holidaySyncError.value = null
    }

    fun setHolidayPaused(paused: Boolean) {
        val period = holidayOn(clock.localDate()) ?: return
        viewModelScope.launch { settings.setHolidaySkipped(period.occurrence, paused) }
    }

    // Choosing colours ends only the current occurrence. Layout and light/dark changes keep it.
    private fun changePalette(change: suspend () -> Unit) {
        val date = clock.localDate()
        viewModelScope.launch {
            change()
            val period = holidayOn(date) ?: return@launch
            if (settings.settings.first().activeHoliday(date) != null) {
                settings.setHolidaySkipped(period.occurrence, true)
            }
        }
    }

    fun setColorSource(value: ColorSource) {
        changePalette { settings.setColorSource(value) }
    }

    /**
     * Picking a preset is also picking 预设.
     *
     * The grid only shows while 预设 is already the source, so the second line is an invariant rather
     * than a transition anyone can currently trigger. It stays because the pairing is the rule — a
     * preset and the source that reads it are set together — and a grid shown from somewhere else
     * later must not be able to write a preset nothing is reading.
     */
    fun selectPreset(id: String) {
        changePalette {
            settings.setPresetId(id)
            settings.setColorSource(ColorSource.PRESET)
        }
    }

    /** Same for a saved theme and 自定义: a chip nobody could select would be decoration. */
    fun selectCustomSeed(argb: Int) {
        changePalette {
            settings.setSeedColor(argb)
            settings.setColorSource(ColorSource.CUSTOM)
        }
    }

    fun selectWallpaperSeed(argb: Int) {
        changePalette {
            settings.setWallpaperSeed(argb)
            // Picking a candidate by hand is the answer to 使用系统调色板 as well: the system's own
            // palette is built from a seed this phone chose, and a reader who just chose a different
            // one would otherwise watch the tap do nothing.
            settings.setWallpaperSystemPalette(false)
            settings.setColorSource(ColorSource.WALLPAPER)
        }
    }

    fun setWallpaperSystemPalette(value: Boolean) {
        changePalette { settings.setWallpaperSystemPalette(value) }
    }

    fun setWallpaperAutoUpdate(value: Boolean) {
        changePalette { settings.setWallpaperAutoUpdate(value) }
    }

    fun setPaletteStyle(value: PaletteStyle) {
        changePalette { settings.setPaletteStyle(value) }
    }

    fun setFrostedGlass(value: Boolean) {
        viewModelScope.launch { settings.setFrostedGlass(value) }
    }

    fun setBottomBarStyle(style: BottomBarStyle) {
        viewModelScope.launch { settings.setBottomBarStyle(style) }
    }

    fun setBottomBarPosition(position: BottomBarPosition) {
        viewModelScope.launch { settings.setBottomBarPosition(position) }
    }

    /** 保存为我的主题, and the rename that reuses it — see `SettingsRepository.saveTheme`. */
    fun saveTheme(name: String, argb: Int) {
        viewModelScope.launch { settings.saveTheme(name, argb) }
    }

    fun deleteTheme(argb: Int) {
        viewModelScope.launch { settings.deleteSavedTheme(argb) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ThemeSettingsViewModel(
                        settings = container.settingsRepository,
                        clock = container.clock,
                        account = container.accountSettingsRepository,
                        session = container.sessionRepository,
                    )
                }
            }
    }
}

data class ThemeSettingsUiState(
    val settings: UserSettings = UserSettings(),
    val isSignedIn: Boolean = false,
    val holidaySyncError: AccountMessage? = null,
)

/**
 * The seed in force, whichever source is selected — the one input `PlazaTheme` needs.
 *
 * 动态取色 is the only source that has to go and look something up, and the only one where two
 * settings decide the answer:
 *
 * - with 壁纸变化时自动更新 on, the wallpaper's current lead colour wins and a pinned candidate is
 *   ignored, which is what "换壁纸后重新取色" has to mean;
 * - with it off, the pinned candidate wins and the wallpaper is only consulted when nothing is
 *   pinned yet — which happens the moment 使用系统调色板 is switched off, before the reader has
 *   picked anything. Falling through to the default there would have turned the wallpaper's colours
 *   into 石墨青 at the flick of an unrelated switch.
 *
 * Reading the palette costs one system call with no permission behind it (see `WallpaperPalette`),
 * and it is remembered, so this is not a per-frame cost.
 */
@Composable
internal fun rememberActiveSeed(settings: UserSettings): Int {
    val wallpaper =
        if (settings.colorSource == ColorSource.WALLPAPER) {
            rememberWallpaperPalette(retryKey = 0).candidates.firstOrNull()?.toArgb()
        } else {
            null
        }
    return when (settings.colorSource) {
        // 石墨青 is the only preset with a seed at all; the other five bypass this entirely — see
        // [activeCharacterPalette].
        ColorSource.PRESET -> SettingsRepository.DEFAULT_SEED_COLOR

        ColorSource.CUSTOM -> settings.seedColor

        ColorSource.WALLPAPER ->
            if (settings.wallpaperAutoUpdate) {
                wallpaper ?: settings.wallpaperSeed
            } else {
                settings.wallpaperSeed ?: wallpaper
            }
    } ?: SettingsRepository.DEFAULT_SEED_COLOR
}

/**
 * The hand-written scheme in force, or null when the app is on a seed.
 *
 * Non-null only under 预设, and only for the five character presets: 动态取色 and 自定义 are seeds by
 * definition, and so is 石墨青. Null is the answer the whole rest of the theme path is written
 * around, so it is the answer for every source but one.
 */
internal fun activeCharacterPalette(settings: UserSettings): PlazaCharacterPalette? =
    activePreset(settings)?.palette

internal fun activePreset(settings: UserSettings): ThemePreset? =
    if (settings.colorSource == ColorSource.PRESET) presetById(settings.presetId) else null

/** `:designsys` cannot see this module's enum, so the two meet here. */
internal fun PaletteStyle.toPlaza(): PlazaPaletteStyle =
    when (this) {
        PaletteStyle.SOFT -> PlazaPaletteStyle.SOFT
        PaletteStyle.VIBRANT -> PlazaPaletteStyle.VIBRANT
        PaletteStyle.EXPRESSIVE -> PlazaPaletteStyle.EXPRESSIVE
        PaletteStyle.NEUTRAL -> PlazaPaletteStyle.NEUTRAL
        PaletteStyle.MONOCHROME -> PlazaPaletteStyle.MONOCHROME
    }
