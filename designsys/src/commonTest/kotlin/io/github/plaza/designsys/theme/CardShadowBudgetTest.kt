package io.github.plaza.designsys.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import io.github.plaza.designsys.component.layerCardBorder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Guards the two contracts introduced by the adaptive drop-shadow and pure-white hairline layers:
 *
 * 1. Ultra-tall cards (e.g. a 40,000dp opening post at xxhdpi) must bypass offscreen bitmap shadow
 *    rasterization before approaching Android RecordingCanvas's 100MB limit, while ordinary feed
 *    cards and header controls stay on the soft drop-shadow path.
 * 2. Pure-white light surfaces expose their 0.5dp hairline through [PlazaLayers.surfaceHairline]
 *    and [cardOutlineStroke] without setting [PlazaLayers.cardBorder], which other components read
 *    as the 墨水屏 signal.
 */
class CardShadowBudgetTest {
    @Test
    fun `ordinary cards and header controls stay within drop shadow budget`() {
        // 360dp × 120dp feed card at xxhdpi with 16dp blur (48px).
        assertTrue(canUseDropShadow(widthPx = 1080f, heightPx = 360f, maxBlurRadiusPx = 48f))
        // 300dp × 40dp search pill at xxhdpi with 8dp blur (24px).
        assertTrue(canUseDropShadow(widthPx = 900f, heightPx = 120f, maxBlurRadiusPx = 24f))
        // Multi-screen but normal post floor (~1800dp tall at xxhdpi).
        assertTrue(canUseDropShadow(widthPx = 1080f, heightPx = 5400f, maxBlurRadiusPx = 48f))
    }

    @Test
    fun `ultra tall cards and empty bounds skip offscreen drop shadow`() {
        // 40,000dp × 360dp opening post at xxhdpi (same shape as CardShadowTallContentTest).
        assertFalse(canUseDropShadow(widthPx = 1080f, heightPx = 120_000f, maxBlurRadiusPx = 48f))
        // Single dimension beyond safe GPU texture ceiling.
        assertFalse(canUseDropShadow(widthPx = 500f, heightPx = 9_000f, maxBlurRadiusPx = 48f))
        // Non-positive dimensions.
        assertFalse(canUseDropShadow(widthPx = 0f, heightPx = 120f, maxBlurRadiusPx = 24f))
        assertFalse(canUseDropShadow(widthPx = 120f, heightPx = -1f, maxBlurRadiusPx = 24f))
    }

    @Test
    fun `pure white light uses hairline without triggering eink cardBorder`() {
        val pureWhiteLight = plazaLayers(PureWhiteColorScheme, darkTheme = false, einkMode = false, pureWhite = true)
        assertNull(pureWhiteLight.cardBorder)
        assertNotNull(pureWhiteLight.surfaceHairline)
        assertNotNull(pureWhiteLight.cardOutlineStroke)

        val standardLight = plazaLayers(lightColorScheme(), darkTheme = false, einkMode = false, pureWhite = false)
        assertNull(standardLight.cardBorder)
        assertNull(standardLight.surfaceHairline)
        assertNull(standardLight.cardOutlineStroke)

        val pureWhiteDark = plazaLayers(darkColorScheme(), darkTheme = true, einkMode = false, pureWhite = true)
        assertNull(pureWhiteDark.cardBorder)
        assertNull(pureWhiteDark.surfaceHairline)
        assertNull(pureWhiteDark.cardOutlineStroke)

        val eink = plazaLayers(EInkColorScheme, darkTheme = false, einkMode = true, pureWhite = true)
        assertNotNull(eink.cardBorder)
        assertNull(eink.surfaceHairline)
        assertNotNull(eink.cardOutlineStroke)
    }

    @Test
    fun `ink paper uses 1dp cardBorder with orthogonal frosted glass in light and dark`() {
        val lightPlain = plazaLayers(EInkColorScheme, darkTheme = false, einkMode = false, inkPaper = true, frostedGlass = false)
        assertEquals(EInkColorScheme.surface, lightPlain.page)
        assertEquals(EInkColorScheme.surface, lightPlain.card)
        assertEquals(EInkColorScheme.outline, lightPlain.cardBorder)
        assertNull(lightPlain.surfaceHairline)
        assertFalse(lightPlain.shadows)
        assertFalse(lightPlain.frostedGlass)

        val lightGlass = plazaLayers(EInkColorScheme, darkTheme = false, einkMode = false, inkPaper = true, frostedGlass = true)
        assertEquals(EInkColorScheme.outline, lightGlass.cardBorder)
        assertTrue(lightGlass.frostedGlass)
        assertEquals(EInkColorScheme.primary, lightGlass.glassTint)

        val darkGlass =
            plazaLayers(InkPaperDarkColorScheme, darkTheme = true, einkMode = false, inkPaper = true, frostedGlass = true)
        assertEquals(InkPaperDarkColorScheme.surface, darkGlass.page)
        assertEquals(InkPaperDarkColorScheme.surface, darkGlass.card)
        assertEquals(InkPaperDarkColorScheme.outline, darkGlass.cardBorder)
        assertNull(darkGlass.surfaceHairline)
        assertFalse(darkGlass.shadows)
        assertTrue(darkGlass.frostedGlass)
        assertEquals(InkPaperDarkColorScheme.primary, darkGlass.glassTint)

        val einkOverridesInkPaper =
            plazaLayers(EInkColorScheme, darkTheme = false, einkMode = true, inkPaper = true, frostedGlass = true)
        assertFalse(einkOverridesInkPaper.frostedGlass)
    }

    @Test
    fun `ink paper dark scheme and extra colors stay strictly monochrome`() {
        val scheme = InkPaperDarkColorScheme
        val colors =
            listOf(
                scheme.primary,
                scheme.onPrimary,
                scheme.primaryContainer,
                scheme.onPrimaryContainer,
                scheme.secondary,
                scheme.tertiary,
                scheme.error,
                scheme.background,
                scheme.surface,
                scheme.onSurface,
                scheme.onSurfaceVariant,
                scheme.outline,
                scheme.outlineVariant,
                scheme.surfaceContainer,
                scheme.primaryFixed,
                scheme.secondaryFixed,
                scheme.tertiaryFixed,
                InkPaperDarkExtraColors.warningContainer,
                InkPaperDarkExtraColors.successContainer,
                InkPaperDarkExtraColors.success,
                InkPaperDarkExtraColors.warning,
            )
        colors.forEach { color ->
            assertEquals(color.red, color.green, "Expected greyscale channel equality for $color")
            assertEquals(color.green, color.blue, "Expected greyscale channel equality for $color")
        }
        assertTrue(scheme.background.red < 0.1f)
        assertTrue(scheme.onSurface.red > 0.9f)
        assertTrue(scheme.outline != Color.Unspecified)
    }

    @Test
    fun `selected layer card gets a thicker border on eink and ink paper surfaces`() {
        val einkLayers = plazaLayers(EInkColorScheme, darkTheme = false, einkMode = true)
        val einkNormal = assertNotNull(layerCardBorder(einkLayers, selected = false, primary = EInkColorScheme.primary))
        val einkSelected = assertNotNull(layerCardBorder(einkLayers, selected = true, primary = EInkColorScheme.primary))
        assertNotEquals(einkNormal, einkSelected)
        assertTrue(einkSelected.width > einkNormal.width)

        val darkInkLayers = plazaLayers(InkPaperDarkColorScheme, darkTheme = true, einkMode = false, inkPaper = true)
        val darkNormal = assertNotNull(layerCardBorder(darkInkLayers, selected = false, primary = InkPaperDarkColorScheme.primary))
        val darkSelected = assertNotNull(layerCardBorder(darkInkLayers, selected = true, primary = InkPaperDarkColorScheme.primary))
        assertNotEquals(darkNormal, darkSelected)
        assertTrue(darkSelected.width > darkNormal.width)

        val pureWhiteLayers = plazaLayers(PureWhiteColorScheme, darkTheme = false, einkMode = false, pureWhite = true)
        assertEquals(
            pureWhiteLayers.cardOutlineStroke,
            layerCardBorder(pureWhiteLayers, selected = true, primary = PureWhiteColorScheme.primary),
        )
    }
}
