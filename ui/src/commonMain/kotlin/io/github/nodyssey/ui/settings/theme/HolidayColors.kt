package io.github.nodyssey.ui.settings.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import io.github.plaza.designsys.theme.PlazaPaletteStyle
import io.github.plaza.designsys.theme.plazaSeedColorScheme

/**
 * Hand-tuned light/dark palettes for each of the ten holidays.
 *
 * Unlike a single seed expanded through `SchemeTonalSpot` — which turns festive golds into olive
 * brown at night and washes snow-white cards in mint — each holiday keeps calm, paper-like reading
 * surfaces and reserves its recognisable two-hue contrast for actions, tags, glass rims, and the
 * top-bar atmosphere wash.
 */
internal fun Holiday.colorScheme(darkTheme: Boolean): ColorScheme {
    val palette = holidayPalettes.getValue(this)
    return if (darkTheme) palette.darkScheme else palette.lightScheme
}

/** Atmospheric wash and particle colours tailored for the top-bar backdrop and interactive burst. */
internal fun Holiday.atmosphere(darkTheme: Boolean): HolidayAtmosphere {
    val palette = holidayPalettes.getValue(this)
    return if (darkTheme) palette.darkAtmosphere else palette.lightAtmosphere
}

/** The three signature swatch colours displayed in the holiday gallery card (primary, companion, paper). */
internal fun Holiday.swatches(darkTheme: Boolean): Triple<Color, Color, Color> {
    val tokens = holidayPalettes.getValue(this).let { if (darkTheme) it.dark else it.light }
    return Triple(Color(tokens.primary), Color(tokens.tertiary), Color(tokens.primaryContainer))
}

/** Medallion backdrop plate and subtle inner border matched to light or dark presentation. */
internal fun Holiday.medallionPlate(darkTheme: Boolean): Pair<Color, Color> {
    val palette = holidayPalettes.getValue(this)
    return if (darkTheme) palette.darkMedallion to palette.darkMedallionRim else palette.lightMedallion to palette.lightMedallionRim
}

@Immutable
internal data class HolidayAtmosphere(
    val washStart: Color,
    val washAccent: Color,
    val motifPrimary: Color,
    val motifSecondary: Color,
)

@Immutable
private data class HolidayTokens(
    val canvas: Long,
    val paper: Long,
    val ink: Long,
    val muted: Long,
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val onTertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
) {
    fun toColorScheme(darkTheme: Boolean, inversePrimaryHex: Long): ColorScheme {
        val canvasColor = Color(canvas)
        val paperColor = Color(paper)
        val inkColor = Color(ink)
        val mutedColor = Color(muted)
        val primaryColor = Color(primary)
        val secondaryContainerColor = Color(secondaryContainer)
        val onSecondaryContainerColor = Color(onSecondaryContainer)
        val raisedDark = lerp(paperColor, inkColor, 0.06f)
        val recessedDark = lerp(canvasColor, Color.Black, 0.28f)
        val highestLight = inkColor.copy(alpha = 0.08f).compositeOver(paperColor)
        val outlineVariantColor = mutedColor.copy(alpha = if (darkTheme) 0.30f else 0.24f).compositeOver(paperColor)
        return plazaSeedColorScheme(primaryColor, darkTheme, PlazaPaletteStyle.SOFT).copy(
            primary = primaryColor,
            onPrimary = Color(onPrimary),
            primaryContainer = Color(primaryContainer),
            onPrimaryContainer = Color(onPrimaryContainer),
            inversePrimary = Color(inversePrimaryHex),
            secondary = onSecondaryContainerColor,
            onSecondary = if (darkTheme) canvasColor else paperColor,
            secondaryContainer = secondaryContainerColor,
            onSecondaryContainer = onSecondaryContainerColor,
            tertiary = Color(tertiary),
            onTertiary = Color(onTertiary),
            tertiaryContainer = Color(tertiaryContainer),
            onTertiaryContainer = Color(onTertiaryContainer),
            background = canvasColor,
            onBackground = inkColor,
            surface = if (darkTheme) canvasColor else paperColor,
            onSurface = inkColor,
            surfaceVariant = secondaryContainerColor,
            onSurfaceVariant = mutedColor,
            surfaceTint = primaryColor,
            outline = mutedColor,
            outlineVariant = outlineVariantColor,
            surfaceDim = canvasColor,
            surfaceBright = if (darkTheme) raisedDark else paperColor,
            surfaceContainerLowest = if (darkTheme) recessedDark else paperColor,
            surfaceContainerLow = if (darkTheme) lerp(canvasColor, paperColor, 0.55f) else lerp(paperColor, canvasColor, 0.45f),
            surfaceContainer = if (darkTheme) paperColor else canvasColor,
            surfaceContainerHigh = if (darkTheme) raisedDark else secondaryContainerColor,
            surfaceContainerHighest = if (darkTheme) lerp(paperColor, inkColor, 0.12f) else highestLight,
            inverseSurface = inkColor,
            inverseOnSurface = canvasColor,
        )
    }
}

private class HolidayPalette(
    val light: HolidayTokens,
    val dark: HolidayTokens,
    val lightAtmosphere: HolidayAtmosphere,
    val darkAtmosphere: HolidayAtmosphere,
    val lightMedallion: Color,
    val lightMedallionRim: Color,
    val darkMedallion: Color,
    val darkMedallionRim: Color,
) {
    val lightScheme: ColorScheme by lazy { light.toColorScheme(darkTheme = false, inversePrimaryHex = dark.primary) }
    val darkScheme: ColorScheme by lazy { dark.toColorScheme(darkTheme = true, inversePrimaryHex = light.primary) }
}

private val holidayPalettes: Map<Holiday, HolidayPalette> =
    mapOf(
        // 晨蓝 · 晓金 · 霜白
        Holiday.NEW_YEAR to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF1F5FA, paper = 0xFFFFFFFF, ink = 0xFF1A2233, muted = 0xFF58657D,
                primary = 0xFF2356B8, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFE2ECFF, onPrimaryContainer = 0xFF15387E,
                secondaryContainer = 0xFFEAEFF7, onSecondaryContainer = 0xFF39465E,
                tertiary = 0xFF966000, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFFF0CC, onTertiaryContainer = 0xFF593800,
            ),
            dark = HolidayTokens(
                canvas = 0xFF111622, paper = 0xFF1B2233, ink = 0xFFE8EFFB, muted = 0xFF9BAAC2,
                primary = 0xFF9EC0FF, onPrimary = 0xFF0C265C, primaryContainer = 0xFF213B70, onPrimaryContainer = 0xFFDCE8FF,
                secondaryContainer = 0xFF252E40, onSecondaryContainer = 0xFFCCD7EB,
                tertiary = 0xFFFFCA5C, onTertiary = 0xFF3E2700, tertiaryContainer = 0xFF4B3712, onTertiaryContainer = 0xFFFFE8B3,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF3B74E0),
                washAccent = Color(0xFFF0B434),
                motifPrimary = Color(0xFF2D65CE),
                motifSecondary = Color(0xFFE09E1B),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF5A8FF2),
                washAccent = Color(0xFFFFCA5C),
                motifPrimary = Color(0xFF9EC0FF),
                motifSecondary = Color(0xFFFFD473),
            ),
            lightMedallion = Color(0xFFE5EEFF),
            lightMedallionRim = Color(0xFFC5D8FF),
            darkMedallion = Color(0xFF1F3054),
            darkMedallionRim = Color(0xFF3B5791),
        ),

        // 朱砂 · 鎏金 · 宣纸
        Holiday.SPRING_FESTIVAL to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF7F1EB, paper = 0xFFFFFDFA, ink = 0xFF2A1D1B, muted = 0xFF6F5B56,
                primary = 0xFFB82925, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFFDE4E1, onPrimaryContainer = 0xFF6E1412,
                secondaryContainer = 0xFFF3EAE3, onSecondaryContainer = 0xFF52403A,
                tertiary = 0xFF986300, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFCEBC4, onTertiaryContainer = 0xFF563600,
            ),
            dark = HolidayTokens(
                canvas = 0xFF181212, paper = 0xFF241B1B, ink = 0xFFF5EBE8, muted = 0xFFBFA9A4,
                primary = 0xFFFF9C93, onPrimary = 0xFF5A0F0D, primaryContainer = 0xFF6E1F1D, onPrimaryContainer = 0xFFFFE2DF,
                secondaryContainer = 0xFF332725, onSecondaryContainer = 0xFFE6D5CF,
                tertiary = 0xFFF5C451, onTertiary = 0xFF3D2700, tertiaryContainer = 0xFF4D3810, onTertiaryContainer = 0xFFFDE8B0,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFD63B30),
                washAccent = Color(0xFFE5A426),
                motifPrimary = Color(0xFFC7332A),
                motifSecondary = Color(0xFFD9951A),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFE05246),
                washAccent = Color(0xFFF5C451),
                motifPrimary = Color(0xFFFF9C93),
                motifSecondary = Color(0xFFF8CF69),
            ),
            lightMedallion = Color(0xFFFCE7E3),
            lightMedallionRim = Color(0xFFF5C6BF),
            darkMedallion = Color(0xFF4C1C1B),
            darkMedallionRim = Color(0xFF823633),
        ),

        // 灯橘 · 暖玉 · 胭脂
        Holiday.LANTERN to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF8F2EA, paper = 0xFFFFFDF9, ink = 0xFF2E2118, muted = 0xFF745E4F,
                primary = 0xFFB64D0B, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFFCE8D5, onPrimaryContainer = 0xFF692900,
                secondaryContainer = 0xFFF3EAE0, onSecondaryContainer = 0xFF564336,
                tertiary = 0xFFA83254, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFBE1E8, onTertiaryContainer = 0xFF61142B,
            ),
            dark = HolidayTokens(
                canvas = 0xFF1A1410, paper = 0xFF271E18, ink = 0xFFF6EDE4, muted = 0xFFC2AEA0,
                primary = 0xFFFFB782, onPrimary = 0xFF532100, primaryContainer = 0xFF66310E, onPrimaryContainer = 0xFFFFE3CC,
                secondaryContainer = 0xFF362A22, onSecondaryContainer = 0xFFE8D8CA,
                tertiary = 0xFFFF9BB6, onTertiary = 0xFF571228, tertiaryContainer = 0xFF5A2234, onTertiaryContainer = 0xFFFFDCE5,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFE07124),
                washAccent = Color(0xFFF2B644),
                motifPrimary = Color(0xFFD6681E),
                motifSecondary = Color(0xFFC94468),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFEB873D),
                washAccent = Color(0xFFFFC966),
                motifPrimary = Color(0xFFFFB782),
                motifSecondary = Color(0xFFFF9BB6),
            ),
            lightMedallion = Color(0xFFFCECDC),
            lightMedallionRim = Color(0xFFF4CFAF),
            darkMedallion = Color(0xFF472714),
            darkMedallionRim = Color(0xFF7F4724),
        ),

        // 蔷薇 · 蜜桃 · 奶油
        Holiday.VALENTINE to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF8F1F4, paper = 0xFFFFFCFD, ink = 0xFF2D1D24, muted = 0xFF725B65,
                primary = 0xFFAD2D5C, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFFCE1EB, onPrimaryContainer = 0xFF661232,
                secondaryContainer = 0xFFF3E9ED, onSecondaryContainer = 0xFF543F48,
                tertiary = 0xFFAA4E31, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFCE6DC, onTertiaryContainer = 0xFF632815,
            ),
            dark = HolidayTokens(
                canvas = 0xFF191216, paper = 0xFF261C22, ink = 0xFFF6EAF0, muted = 0xFFC0AAB5,
                primary = 0xFFFFA8C5, onPrimary = 0xFF5B0F2D, primaryContainer = 0xFF6A213C, onPrimaryContainer = 0xFFFFE0EB,
                secondaryContainer = 0xFF35282F, onSecondaryContainer = 0xFFE8D6DF,
                tertiary = 0xFFFFB49A, onTertiary = 0xFF532010, tertiaryContainer = 0xFF582C1E, onTertiaryContainer = 0xFFFFE1D6,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFD94A7E),
                washAccent = Color(0xFFED8B6E),
                motifPrimary = Color(0xFFCC4073),
                motifSecondary = Color(0xFFE58268),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFE86A98),
                washAccent = Color(0xFFFFA387),
                motifPrimary = Color(0xFFFFA8C5),
                motifSecondary = Color(0xFFFFBBA4),
            ),
            lightMedallion = Color(0xFFFCE6EE),
            lightMedallionRim = Color(0xFFF5C4D6),
            darkMedallion = Color(0xFF471C2D),
            darkMedallionRim = Color(0xFF7D3452),
        ),

        // 竹青 · 艾草 · 糯白
        Holiday.DRAGON_BOAT to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFEFF4EE, paper = 0xFFFCFDFB, ink = 0xFF1D2A22, muted = 0xFF566A5D,
                primary = 0xFF226849, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFDDF0E4, onPrimaryContainer = 0xFF103F2A,
                secondaryContainer = 0xFFE8EFE7, onSecondaryContainer = 0xFF3B4E41,
                tertiary = 0xFF6F6714, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFF0EECA, onTertiaryContainer = 0xFF403B08,
            ),
            dark = HolidayTokens(
                canvas = 0xFF111814, paper = 0xFF1C2620, ink = 0xFFE8F2EB, muted = 0xFF9FB5A6,
                primary = 0xFF8FD8B4, onPrimary = 0xFF0B3824, primaryContainer = 0xFF1F4A36, onPrimaryContainer = 0xFFD6F2E3,
                secondaryContainer = 0xFF26332B, onSecondaryContainer = 0xFFCEE0D4,
                tertiary = 0xFFD8CE73, onTertiary = 0xFF363206, tertiaryContainer = 0xFF423E17, onTertiaryContainer = 0xFFF2EFC4,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF2E8B63),
                washAccent = Color(0xFFA6B846),
                motifPrimary = Color(0xFF2A7D58),
                motifSecondary = Color(0xFF94A438),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF45A87D),
                washAccent = Color(0xFFCBD468),
                motifPrimary = Color(0xFF8FD8B4),
                motifSecondary = Color(0xFFD8CE73),
            ),
            lightMedallion = Color(0xFFE0F1E6),
            lightMedallionRim = Color(0xFFBADCC6),
            darkMedallion = Color(0xFF1A382A),
            darkMedallionRim = Color(0xFF33664E),
        ),

        // 星紫 · 鹊蓝 · 银霞
        Holiday.QIXI to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF3F0F9, paper = 0xFFFDFCFF, ink = 0xFF231E33, muted = 0xFF645C7B,
                primary = 0xFF6D42AD, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFECE1FD, onPrimaryContainer = 0xFF3B1D6B,
                secondaryContainer = 0xFFECE8F5, onSecondaryContainer = 0xFF463F5C,
                tertiary = 0xFF2A61A5, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFDFEEFF, onTertiaryContainer = 0xFF153A6B,
            ),
            dark = HolidayTokens(
                canvas = 0xFF14121E, paper = 0xFF201D2E, ink = 0xFFEEEAF9, muted = 0xFFABA3C4,
                primary = 0xFFD0B6FF, onPrimary = 0xFF341663, primaryContainer = 0xFF462B75, onPrimaryContainer = 0xFFEAE0FF,
                secondaryContainer = 0xFF2C283C, onSecondaryContainer = 0xFFDBD5ED,
                tertiary = 0xFF9AC7FF, onTertiary = 0xFF0D315E, tertiaryContainer = 0xFF213E66, onTertiaryContainer = 0xFFDCEBFF,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF8256C7),
                washAccent = Color(0xFF4C8BE0),
                motifPrimary = Color(0xFF7B4EC2),
                motifSecondary = Color(0xFF3E7ED4),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF9C75E0),
                washAccent = Color(0xFF75B0FF),
                motifPrimary = Color(0xFFD0B6FF),
                motifSecondary = Color(0xFF9AC7FF),
            ),
            lightMedallion = Color(0xFFEDE4FC),
            lightMedallionRim = Color(0xFFD3BEF7),
            darkMedallion = Color(0xFF2F224D),
            darkMedallionRim = Color(0xFF563F8A),
        ),

        // 靛夜 · 桂金 · 月白
        Holiday.MID_AUTUMN to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF0F2F7, paper = 0xFFFCFDFE, ink = 0xFF1C2233, muted = 0xFF596177,
                primary = 0xFF3E4A89, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFE2E6F8, onPrimaryContainer = 0xFF222A57,
                secondaryContainer = 0xFFEAECEF, onSecondaryContainer = 0xFF3F465B,
                tertiary = 0xFF926406, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFAECC7, onTertiaryContainer = 0xFF543900,
            ),
            dark = HolidayTokens(
                canvas = 0xFF101320, paper = 0xFF1A1F31, ink = 0xFFEAEFF8, muted = 0xFF9FA8C2,
                primary = 0xFFB6C1FA, onPrimary = 0xFF1C2452, primaryContainer = 0xFF2E3766, onPrimaryContainer = 0xFFE2E7FF,
                secondaryContainer = 0xFF252A3D, onSecondaryContainer = 0xFFD2D8EB,
                tertiary = 0xFFF5CE6C, onTertiary = 0xFF3B2800, tertiaryContainer = 0xFF4B3B16, onTertiaryContainer = 0xFFFCEBC0,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF5360A8),
                washAccent = Color(0xFFE6B645),
                motifPrimary = Color(0xFF495599),
                motifSecondary = Color(0xFFD9A22B),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF6B78C4),
                washAccent = Color(0xFFF5CE6C),
                motifPrimary = Color(0xFFB6C1FA),
                motifSecondary = Color(0xFFF8D882),
            ),
            lightMedallion = Color(0xFFE4E8F7),
            lightMedallionRim = Color(0xFFC3CBEB),
            darkMedallion = Color(0xFF1E2547),
            darkMedallionRim = Color(0xFF3E4A82),
        ),

        // 丹绯 · 华金 · 玉白
        Holiday.NATIONAL_DAY to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF6F2F2, paper = 0xFFFFFFFF, ink = 0xFF261A1C, muted = 0xFF6C595C,
                primary = 0xFFB81D33, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFFCE1E5, onPrimaryContainer = 0xFF6B0B1A,
                secondaryContainer = 0xFFF1E9EA, onSecondaryContainer = 0xFF503E41,
                tertiary = 0xFF966400, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFDF0C2, onTertiaryContainer = 0xFF543800,
            ),
            dark = HolidayTokens(
                canvas = 0xFF171113, paper = 0xFF241A1D, ink = 0xFFF5ECEE, muted = 0xFFBAA5AA,
                primary = 0xFFFFA3AF, onPrimary = 0xFF5E0A17, primaryContainer = 0xFF6E1A28, onPrimaryContainer = 0xFFFFE0E5,
                secondaryContainer = 0xFF332629, onSecondaryContainer = 0xFFE5D4D7,
                tertiary = 0xFFFAD04D, onTertiary = 0xFF3D2900, tertiaryContainer = 0xFF4F3D0E, onTertiaryContainer = 0xFFFFF0BA,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFD62B43),
                washAccent = Color(0xFFEDB82B),
                motifPrimary = Color(0xFFC9243C),
                motifSecondary = Color(0xFFDEA516),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFE8485E),
                washAccent = Color(0xFFFAD04D),
                motifPrimary = Color(0xFFFFA3AF),
                motifSecondary = Color(0xFFFCD868),
            ),
            lightMedallion = Color(0xFFFCE4E7),
            lightMedallionRim = Color(0xFFF4BFC7),
            darkMedallion = Color(0xFF4D1722),
            darkMedallionRim = Color(0xFF872D3F),
        ),

        // 南瓜 · 魅紫 · 煤黑
        Holiday.HALLOWEEN to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF5F1F3, paper = 0xFFFFFDFB, ink = 0xFF261E24, muted = 0xFF6A5D66,
                primary = 0xFFA64808, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFFCE6D4, onPrimaryContainer = 0xFF5E2600,
                secondaryContainer = 0xFFEEE9EE, onSecondaryContainer = 0xFF4C414A,
                tertiary = 0xFF6B3BA8, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFECE0FC, onTertiaryContainer = 0xFF3C1B66,
            ),
            dark = HolidayTokens(
                canvas = 0xFF151218, paper = 0xFF221D26, ink = 0xFFF3ECF5, muted = 0xFFB5A8BC,
                primary = 0xFFFFB67A, onPrimary = 0xFF4E2000, primaryContainer = 0xFF61300E, onPrimaryContainer = 0xFFFFE2C9,
                secondaryContainer = 0xFF2F2936, onSecondaryContainer = 0xFFE0D6E6,
                tertiary = 0xFFCFAFFF, onTertiary = 0xFF371663, tertiaryContainer = 0xFF472870, onTertiaryContainer = 0xFFECE0FF,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFD9691A),
                washAccent = Color(0xFF8452C4),
                motifPrimary = Color(0xFFC75E14),
                motifSecondary = Color(0xFF7B49BA),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFFEB8334),
                washAccent = Color(0xFF9F70DE),
                motifPrimary = Color(0xFFFFB67A),
                motifSecondary = Color(0xFFCFAFFF),
            ),
            lightMedallion = Color(0xFFF3EBF8),
            lightMedallionRim = Color(0xFFDCC9EB),
            darkMedallion = Color(0xFF312142),
            darkMedallionRim = Color(0xFF5E407D),
        ),

        // 松针 · 浆果 · 霜雪
        Holiday.CHRISTMAS to HolidayPalette(
            light = HolidayTokens(
                canvas = 0xFFF1F5F3, paper = 0xFFFFFFFF, ink = 0xFF1A2622, muted = 0xFF556761,
                primary = 0xFF165E47, onPrimary = 0xFFFFFFFF, primaryContainer = 0xFFDCEEE6, onPrimaryContainer = 0xFF0C392A,
                secondaryContainer = 0xFFE9EFEC, onSecondaryContainer = 0xFF3A4C46,
                tertiary = 0xFFB32642, onTertiary = 0xFFFFFFFF, tertiaryContainer = 0xFFFBE1E6, onTertiaryContainer = 0xFF661022,
            ),
            dark = HolidayTokens(
                canvas = 0xFF0F1614, paper = 0xFF1A2420, ink = 0xFFE8F1ED, muted = 0xFF9AB0A8,
                primary = 0xFF8BD1B3, onPrimary = 0xFF093626, primaryContainer = 0xFF1C4838, onPrimaryContainer = 0xFFD6F0E4,
                secondaryContainer = 0xFF25322D, onSecondaryContainer = 0xFFCDE0D8,
                tertiary = 0xFFFF9DB0, onTertiary = 0xFF5C0E20, tertiaryContainer = 0xFF631F30, onTertiaryContainer = 0xFFFFDDE4,
            ),
            lightAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF1E785A),
                washAccent = Color(0xFFCC3B58),
                motifPrimary = Color(0xFF227559),
                motifSecondary = Color(0xFFC43550),
            ),
            darkAtmosphere = HolidayAtmosphere(
                washStart = Color(0xFF349473),
                washAccent = Color(0xFFE05671),
                motifPrimary = Color(0xFF9EE0C4),
                motifSecondary = Color(0xFFFF9DB0),
            ),
            lightMedallion = Color(0xFFE2F0EA),
            lightMedallionRim = Color(0xFFBDDBCE),
            darkMedallion = Color(0xFF18362B),
            darkMedallionRim = Color(0xFF306350),
        ),
    )
