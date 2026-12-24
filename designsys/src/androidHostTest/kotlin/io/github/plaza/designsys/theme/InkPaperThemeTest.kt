package io.github.plaza.designsys.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.LocalTonalElevationEnabled
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InkPaperThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `ink paper keeps full motion ripples and frosted glass in light and dark`() {
        var lightEink = true
        var lightSnap = true
        var lightHasRipple = false
        var lightGlass = false
        var lightTonalElevation = true
        var lightCardBorder: Color? = null
        var lightExtra: PlazaExtraColors? = null

        var darkEink = true
        var darkSnap = true
        var darkHasRipple = false
        var darkGlass = false
        var darkCardBorder: Color? = null
        var darkPrimary: Color? = null
        var darkExtra: PlazaExtraColors? = null

        composeRule.setContent {
            PlazaTheme(darkTheme = false, inkPaper = true, frostedGlass = true) {
                lightEink = LocalEinkMode.current
                lightSnap = MaterialTheme.motionScheme.defaultSpatialSpec<Float>() is SnapSpec<*>
                lightHasRipple = LocalRippleConfiguration.current != null
                lightGlass = LocalFrostedGlass.current
                lightTonalElevation = LocalTonalElevationEnabled.current
                lightCardBorder = LocalPlazaLayers.current.cardBorder
                lightExtra = LocalPlazaExtraColors.current
            }
            PlazaTheme(darkTheme = true, inkPaper = true, frostedGlass = true) {
                darkEink = LocalEinkMode.current
                darkSnap = MaterialTheme.motionScheme.defaultSpatialSpec<Float>() is SnapSpec<*>
                darkHasRipple = LocalRippleConfiguration.current != null
                darkGlass = LocalFrostedGlass.current
                darkCardBorder = LocalPlazaLayers.current.cardBorder
                darkPrimary = MaterialTheme.colorScheme.primary
                darkExtra = LocalPlazaExtraColors.current
            }
        }
        composeRule.waitForIdle()

        assertFalse(lightEink)
        assertFalse(lightSnap)
        assertTrue(lightHasRipple)
        assertTrue(lightGlass)
        assertFalse(lightTonalElevation)
        assertEquals(EInkColorScheme.outline, lightCardBorder)
        assertEquals(EInkExtraColors, lightExtra)

        assertFalse(darkEink)
        assertFalse(darkSnap)
        assertTrue(darkHasRipple)
        assertTrue(darkGlass)
        assertEquals(InkPaperDarkColorScheme.outline, darkCardBorder)
        assertEquals(InkPaperDarkColorScheme.primary, darkPrimary)
        assertEquals(InkPaperDarkExtraColors, darkExtra)
    }

    @Test
    fun `scheme override supersedes ink paper while eink still wins over both`() {
        val holiday = lightColorScheme(primary = Color(0xFFB3261E))
        var holidayPrimary: Color? = null
        var holidayCardBorder: Color? = Color.Black
        var einkPrimary: Color? = null
        var einkSnap = false

        composeRule.setContent {
            PlazaTheme(darkTheme = false, inkPaper = true, schemeOverride = holiday) {
                holidayPrimary = MaterialTheme.colorScheme.primary
                holidayCardBorder = LocalPlazaLayers.current.cardBorder
            }
            PlazaTheme(darkTheme = false, inkPaper = true, einkMode = true, schemeOverride = holiday) {
                einkPrimary = MaterialTheme.colorScheme.primary
                einkSnap = MaterialTheme.motionScheme.defaultSpatialSpec<Float>() is SnapSpec<*>
            }
        }
        composeRule.waitForIdle()

        assertEquals(holiday.primary, holidayPrimary)
        assertNull(holidayCardBorder)
        assertEquals(EInkColorScheme.primary, einkPrimary)
        assertTrue(einkSnap)
    }
}
