package io.github.nodyssey.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.component.LiquidGlassBottomTabs
import io.github.plaza.designsys.component.LocalLiquidGlassTabAccentColor
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.PlazaPaletteStyle
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.rememberLiquidGlassBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.ceil
import kotlin.math.floor

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BottomNavigationTabsTest {
    @get:Rule
    val compose = createComposeRule()

    private val selections = mutableListOf<TopLevelDestination>()

    private fun showGlassTabs() {
        compose.setContent {
            PlazaTheme(frostedGlass = true) {
                val backdrop = requireNotNull(rememberLiquidGlassBackdrop())
                CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth().height(56.dp).testTag("bottom-tabs")) {
                            BottomNavigationTabs(TopLevelDestination.HOME, { selections.add(it) }, unreadCount = 0)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `tapping the glass lens reselects the current tab once`() {
        showGlassTabs()

        compose.onNodeWithText("首页").performTouchInput {
            down(center)
            moveTo(center + Offset(1f, 1f))
            up()
        }
        compose.onNodeWithText("通知").performTouchInput { click() }

        compose.runOnIdle { assertEquals(listOf(TopLevelDestination.HOME, TopLevelDestination.NOTIFICATIONS), selections) }
    }

    @Test
    fun `dragging the glass lens switches to the landing tab once`() {
        showGlassTabs()

        compose.onNodeWithTag("bottom-tabs").performTouchInput {
            swipe(Offset(width / 6f, center.y), center)
        }

        compose.runOnIdle { assertEquals(listOf(TopLevelDestination.NOTIFICATIONS), selections) }
    }

    @Test
    fun `liquid glass capture layer scopes accent color through LocalLiquidGlassTabAccentColor`() {
        val observedAccents = mutableSetOf<Color>()
        val expectedAccent = Color.White

        compose.setContent {
            PlazaTheme(darkTheme = true, paletteStyle = PlazaPaletteStyle.MONOCHROME, frostedGlass = true) {
                val backdrop = requireNotNull(rememberLiquidGlassBackdrop())
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LiquidGlassBottomTabs(
                        selectedIndex = 1,
                        tabsCount = 3,
                        onTabSelected = {},
                        backdrop = backdrop,
                        containerColor = Color.Black.copy(alpha = 0.6f),
                        accentColor = expectedAccent,
                        darkTheme = true,
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                    ) {
                        observedAccents.add(LocalLiquidGlassTabAccentColor.current)
                    }
                }
            }
        }

        compose.runOnIdle {
            assertEquals(setOf(Color.Unspecified, expectedAccent), observedAccents)
        }
    }

    @Test
    fun `selected notifications tab keeps unread badge readable in monochrome dark liquid glass`() {
        compose.setContent {
            PlazaTheme(darkTheme = true, paletteStyle = PlazaPaletteStyle.MONOCHROME, frostedGlass = true) {
                val backdrop = requireNotNull(rememberLiquidGlassBackdrop())
                CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdrop) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth().height(56.dp).testTag("bottom-tabs")) {
                            BottomNavigationTabs(
                                current = TopLevelDestination.NOTIFICATIONS,
                                onSelect = { selections.add(it) },
                                unreadCount = 3,
                            )
                        }
                    }
                }
            }
        }

        compose.onNodeWithText("通知").assertIsDisplayed()
        compose.onNodeWithText("3").assertIsDisplayed()

        // Inspect rendered pixels over the badge area inside the selected liquid-glass droplet:
        // a whole-row ColorFilter.tint(Color.White) would flatten both the error fill and the "3"
        // glyph into an untinted monochrome white blob with no red-dominant pixels or digit contrast.
        val barBounds = compose.onNodeWithTag("bottom-tabs").fetchSemanticsNode().boundsInRoot
        val badgeTextBounds = compose.onNodeWithText("3").fetchSemanticsNode().boundsInRoot
        val pixels = compose.onNodeWithTag("bottom-tabs").captureToImage().toPixelMap()
        val pad = 4
        val left = (floor(badgeTextBounds.left - barBounds.left).toInt() - pad).coerceIn(0, pixels.width - 1)
        val top = (floor(badgeTextBounds.top - barBounds.top).toInt() - pad).coerceIn(0, pixels.height - 1)
        val right = (ceil(badgeTextBounds.right - barBounds.left).toInt() + pad).coerceIn(left, pixels.width - 1)
        val bottom = (ceil(badgeTextBounds.bottom - barBounds.top).toInt() + pad).coerceIn(top, pixels.height - 1)

        var redBadgePixels = 0
        var darkInkPixels = 0
        var minLuminance = 1f
        var maxLuminance = 0f
        for (y in top..bottom) {
            for (x in left..right) {
                val c = pixels[x, y]
                val redDominance = c.red - maxOf(c.green, c.blue)
                val lum = c.luminance()
                if (redDominance >= 0.15f) redBadgePixels++
                if (lum <= 0.25f) darkInkPixels++
                if (lum < minLuminance) minLuminance = lum
                if (lum > maxLuminance) maxLuminance = lum
            }
        }
        assertTrue(
            "Expected red-tinted error badge pixels inside selected monochrome glass tab, found $redBadgePixels",
            redBadgePixels >= 10,
        )
        assertTrue(
            "Expected contrasting digit pixels inside unread badge (darkInk=$darkInkPixels, lumRange=${maxLuminance - minLuminance})",
            darkInkPixels >= 4 && (maxLuminance - minLuminance) >= 0.25f,
        )

        compose.onNodeWithText("我的").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(TopLevelDestination.PROFILE), selections) }
    }
}
