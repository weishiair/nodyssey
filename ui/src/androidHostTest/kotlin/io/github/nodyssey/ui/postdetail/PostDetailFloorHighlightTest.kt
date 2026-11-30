package io.github.nodyssey.ui.postdetail

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.plaza.designsys.theme.PlazaDefaultSeed
import io.github.plaza.designsys.theme.PlazaPaletteStyle
import io.github.plaza.designsys.theme.plazaSeedColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class PostDetailFloorHighlightTest {
    @Test
    fun `floor highlight keeps primary and metadata text readable across every palette style`() {
        for (style in PlazaPaletteStyle.entries) {
            for (dark in listOf(false, true)) {
                val scheme = plazaSeedColorScheme(PlazaDefaultSeed, darkTheme = dark, style = style)
                val baseCard = if (dark) scheme.surfaceContainer else scheme.surfaceContainerLowest
                val highlight =
                    floorHighlightContainerColor(
                        baseColor = baseCard,
                        primary = scheme.primary,
                        darkTheme = dark,
                        einkMode = false,
                    )

                assertNotEquals("$style dark=$dark highlight should differ from resting card", baseCard, highlight)

                val bodyContrast = contrastRatio(scheme.onSurface, highlight)
                val metaContrast = contrastRatio(scheme.onSurfaceVariant, highlight)
                assertTrue(
                    "$style dark=$dark onSurface contrast was $bodyContrast:1",
                    bodyContrast >= 4.5,
                )
                assertTrue(
                    "$style dark=$dark onSurfaceVariant contrast was $metaContrast:1",
                    metaContrast >= 4.5,
                )
            }
        }
    }

    @Test
    fun `monochrome dark highlight stays restrained instead of flashing primaryContainer bright grey`() {
        val scheme =
            plazaSeedColorScheme(
                seed = PlazaDefaultSeed,
                darkTheme = true,
                style = PlazaPaletteStyle.MONOCHROME,
            )
        val highlight =
            floorHighlightContainerColor(
                baseColor = scheme.surfaceContainer,
                primary = scheme.primary,
                darkTheme = true,
                einkMode = false,
            )

        // SchemeMonochrome dark primaryContainer is a bright light grey (tone 85), which used to
        // flash across the screen and wash out onSurfaceVariant metadata text.
        assertTrue(
            "Expected restrained dark highlight luminance (${highlight.luminance()}) well below primaryContainer (${scheme.primaryContainer.luminance()})",
            highlight.luminance() < scheme.primaryContainer.luminance() * 0.25f,
        )
        assertTrue(
            "Expected onSurfaceVariant contrast on dark monochrome highlight >= 4.5:1",
            contrastRatio(scheme.onSurfaceVariant, highlight) >= 4.5,
        )
    }

    @Test
    fun `eink mode keeps floor highlight on paper surface without dithering tint`() {
        val paper = Color.White
        val highlight =
            floorHighlightContainerColor(
                baseColor = paper,
                primary = Color.Black,
                darkTheme = false,
                einkMode = true,
            )

        assertEquals(paper, highlight)
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val first = a.luminance().toDouble()
        val second = b.luminance().toDouble()
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }
}
