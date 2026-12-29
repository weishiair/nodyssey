package io.github.nodyssey.ui.settings.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.preset_avatar_marisa
import io.github.nodyssey.ui.resources.preset_avatar_miku
import io.github.nodyssey.ui.resources.preset_avatar_reimu
import io.github.nodyssey.ui.resources.preset_avatar_tianyi
import io.github.nodyssey.ui.resources.preset_avatar_twins
import io.github.nodyssey.ui.resources.settings_preset_breeze_blue
import io.github.nodyssey.ui.resources.settings_preset_graphite
import io.github.nodyssey.ui.resources.settings_preset_ink_paper
import io.github.nodyssey.ui.resources.settings_preset_marisa
import io.github.nodyssey.ui.resources.settings_preset_miku
import io.github.nodyssey.ui.resources.settings_preset_mint_green
import io.github.nodyssey.ui.resources.settings_preset_mist_violet
import io.github.nodyssey.ui.resources.settings_preset_pure_white
import io.github.nodyssey.ui.resources.settings_preset_reimu
import io.github.nodyssey.ui.resources.settings_preset_starlight_2027
import io.github.nodyssey.ui.resources.settings_preset_tianyi
import io.github.nodyssey.ui.resources.settings_preset_twins
import io.github.nodyssey.ui.resources.settings_preset_warm_sand
import io.github.plaza.designsys.theme.PlazaCharacterPalette
import io.github.plaza.designsys.theme.PlazaDefaultSeed
import io.github.plaza.designsys.theme.PlazaSoftPalette
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The warm half of the graphite preset's swatch; a sample colour rather than a theme token. */
internal val GraphiteCompanion = Color(0xFF7E5700)

/**
 * Three columns across four full rows: pure white, 纸墨, 石墨青, four soft palettes, then the five
 * character palettes.
 *
 * Pure white is the default, pairing white surfaces with neutral charcoal at night; 纸墨 brings
 * 墨水屏模式's crisp monochrome outlined paper (and an inverted dark ink counterpart) with full
 * motion; 石墨青 remains the generated seed. The fixed palettes do not use 色彩风格. Custom seeds
 * belong in 自定义 and 我的主题.
 */
internal data class ThemePreset(
    /** What the store holds. Stable across releases — the label is not. */
    val id: String,
    /**
     * The name under a swatch, or a character scheme's three-colour summary.
     */
    val label: StringResource,
    /** A character scheme; graphite uses a seed and pure white / 纸墨 are selected separately. */
    val palette: PlazaCharacterPalette?,
    /** The flat portrait, or null for presets represented by a two-tone swatch. */
    val avatar: DrawableResource?,
    val pureWhite: Boolean = false,
    val inkPaper: Boolean = false,
    val swatch: Color = PlazaDefaultSeed,
    val companion: Color = GraphiteCompanion,
    val softPalette: PlazaSoftPalette? = null,
) {
    val hasFixedColors: Boolean get() = palette != null || softPalette != null || pureWhite || inkPaper
}

internal val ThemePresets =
    listOf(
        ThemePreset(
            id = "pure_white",
            label = Res.string.settings_preset_pure_white,
            palette = null,
            avatar = null,
            pureWhite = true,
            swatch = Color.White,
            companion = Color(0xFF0866D9),
        ),
        ThemePreset(
            id = "ink_paper",
            label = Res.string.settings_preset_ink_paper,
            palette = null,
            avatar = null,
            inkPaper = true,
            swatch = Color.White,
            companion = Color.Black,
        ),
        ThemePreset(
            id = "graphite",
            label = Res.string.settings_preset_graphite,
            palette = null,
            avatar = null,
        ),
        ThemePreset(
            id = "breeze_blue",
            label = Res.string.settings_preset_breeze_blue,
            palette = null,
            avatar = null,
            swatch = Color(0xFF3969CE),
            companion = Color(0xFFEDF3FF),
            softPalette = PlazaSoftPalette.BLUE,
        ),
        ThemePreset(
            id = "mint_green",
            label = Res.string.settings_preset_mint_green,
            palette = null,
            avatar = null,
            swatch = Color(0xFF267358),
            companion = Color(0xFFE0F0E6),
            softPalette = PlazaSoftPalette.MINT,
        ),
        ThemePreset(
            id = "warm_sand",
            label = Res.string.settings_preset_warm_sand,
            palette = null,
            avatar = null,
            swatch = Color(0xFF875731),
            companion = Color(0xFFF0E2CE),
            softPalette = PlazaSoftPalette.SAND,
        ),
        ThemePreset(
            id = "mist_violet",
            label = Res.string.settings_preset_mist_violet,
            palette = null,
            avatar = null,
            swatch = Color(0xFF79539F),
            companion = Color(0xFFECE2F5),
            softPalette = PlazaSoftPalette.VIOLET,
        ),
        ThemePreset(
            id = "miku",
            label = Res.string.settings_preset_miku,
            palette = PlazaCharacterPalette.MIKU,
            avatar = Res.drawable.preset_avatar_miku,
        ),
        ThemePreset(
            id = "twins",
            label = Res.string.settings_preset_twins,
            palette = PlazaCharacterPalette.TWINS,
            avatar = Res.drawable.preset_avatar_twins,
        ),
        ThemePreset(
            id = "tianyi",
            label = Res.string.settings_preset_tianyi,
            palette = PlazaCharacterPalette.TIANYI,
            avatar = Res.drawable.preset_avatar_tianyi,
        ),
        ThemePreset(
            id = "reimu",
            label = Res.string.settings_preset_reimu,
            palette = PlazaCharacterPalette.REIMU,
            avatar = Res.drawable.preset_avatar_reimu,
        ),
        ThemePreset(
            id = "marisa",
            label = Res.string.settings_preset_marisa,
            palette = PlazaCharacterPalette.MARISA,
            avatar = Res.drawable.preset_avatar_marisa,
        ),
    )

/** Preset id for the hidden 2027 New Year memorial palette unlocked from 关于软件. */
internal const val NEW_YEAR_2027_PRESET_ID: String = "starlight_2027"

internal val NewYear2027Preset =
    ThemePreset(
        id = NEW_YEAR_2027_PRESET_ID,
        label = Res.string.settings_preset_starlight_2027,
        palette = null,
        avatar = null,
        swatch = Color(0xFF9F6412),
        companion = Color(0xFF2F4F8A),
        softPalette = PlazaSoftPalette.STARLIGHT_2027,
    )

/** Unknown stored ids fall back to the current default without overwriting a saved choice. */
internal fun presetById(id: String): ThemePreset =
    ThemePresets.firstOrNull { it.id == id }
        ?: NewYear2027Preset.takeIf { it.id == id }
        ?: ThemePresets.first { it.id == SettingsRepository.DEFAULT_PRESET_ID }

/** `#RRGGBB`, upper case — the form the hex field reads back and the form the labels print. */
internal fun Color.toHexString(): String =
    "#" + (toArgb() and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** `#RRGGBB` or bare `RRGGBB`; anything else is still being typed. */
internal fun parseHexColor(text: String): Color? {
    val digits = text.removePrefix("#")
    if (digits.length != 6 || digits.any { it.digitToIntOrNull(16) == null }) return null
    return Color(0xFF000000.toInt() or digits.toInt(16))
}
