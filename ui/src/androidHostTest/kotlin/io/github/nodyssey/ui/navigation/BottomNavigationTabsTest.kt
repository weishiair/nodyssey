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

        // Inspect rendered pixels strictly inside the red badge fill under the selected liquid-glass
        // droplet: a whole-row ColorFilter.tint(Color.White) removes the red error fill, while a
        // solid-filled badge with flattened digits would have zero contrasting pixels enclosed
        // within the red fill's row/column spans (excluding dark bar pixels outside the circle).
        val barBounds = compose.onNodeWithTag("bottom-tabs").fetchSemanticsNode().boundsInRoot
        val badgeTextBounds = compose.onNodeWithText("3").fetchSemanticsNode().boundsInRoot
        val pixels = compose.onNodeWithTag("bottom-tabs").captureToImage().toPixelMap()
        val pad = 4
        val left = (floor(badgeTextBounds.left - barBounds.left).toInt() - pad).coerceIn(0, pixels.width - 1)
        val top = (floor(badgeTextBounds.top - barBounds.top).toInt() - pad).coerceIn(0, pixels.height - 1)
        val right = (ceil(badgeTextBounds.right - barBounds.left).toInt() + pad).coerceIn(left, pixels.width - 1)
        val bottom = (ceil(badgeTextBounds.bottom - barBounds.top).toInt() + pad).coerceIn(top, pixels.height - 1)

        val width = right - left + 1
        val height = bottom - top + 1
        val rowMinX = IntArray(height) { Int.MAX_VALUE }
        val rowMaxX = IntArray(height) { Int.MIN_VALUE }
        val colMinY = IntArray(width) { Int.MAX_VALUE }
        val colMaxY = IntArray(width) { Int.MIN_VALUE }
        var redBadgePixels = 0
        var redFillLuminanceSum = 0f

        for (y in top..bottom) {
            for (x in left..right) {
                val c = pixels[x, y]
                val redDominance = c.red - maxOf(c.green, c.blue)
                val lum = c.luminance()
                if (redDominance >= 0.15f && lum >= 0.35f) {
                    redBadgePixels++
                    redFillLuminanceSum += lum
                    val ry = y - top
                    val rx = x - left
                    if (x < rowMinX[ry]) rowMinX[ry] = x
                    if (x > rowMaxX[ry]) rowMaxX[ry] = x
                    if (y < colMinY[rx]) colMinY[rx] = y
                    if (y > colMaxY[rx]) colMaxY[rx] = y
                }
            }
        }
        assertTrue(
            "Expected red-tinted error badge pixels inside selected monochrome glass tab, found $redBadgePixels",
            redBadgePixels >= 10,
        )

        val avgFillLuminance = redFillLuminanceSum / redBadgePixels
        var interiorDigitPixels = 0
        var minInteriorLuminance = 1f
        for (y in top..bottom) {
            val ry = y - top
            val minX = rowMinX[ry]
            val maxX = rowMaxX[ry]
            if (minX >= maxX) continue
            for (x in (minX + 1) until maxX) {
                val rx = x - left
                if (y <= colMinY[rx] || y >= colMaxY[rx]) continue
                val lum = pixels[x, y].luminance()
                if (lum < minInteriorLuminance) minInteriorLuminance = lum
                if (lum <= avgFillLuminance - 0.18f) interiorDigitPixels++
            }
        }
        assertTrue(
            "Expected contrasting digit pixels strictly inside the red badge fill " +
                "(interiorDigitPixels=$interiorDigitPixels, avgFillLum=$avgFillLuminance, minInteriorLum=$minInteriorLuminance)",
            interiorDigitPixels >= 4,
        )

        compose.onNodeWithText("我的").performTouchInput { click() }
        compose.runOnIdle { assertEquals(listOf(TopLevelDestination.PROFILE), selections) }
    }
}
