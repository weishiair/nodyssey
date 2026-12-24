package io.github.nodyssey.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import io.github.nodyssey.data.settings.ReadMarkStyle
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReadMarkTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `eink mode block read mark paints safe surfaceContainer grey without dimming title`() {
        var readCard = Color.Unspecified
        var unreadCard = Color.Unspecified
        var surfaceContainer = Color.Unspecified
        var baseCard = Color.Unspecified
        var readTitleColor = Color.Unspecified
        var onSurface = Color.Unspecified
        var readTitleWeight: FontWeight? = null
        var dimsRead = true

        composeRule.setContent {
            PlazaTheme(einkMode = true) {
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.BLOCK, color = Color(0xFF3B6FF5))) {
                    surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
                    baseCard = LocalPlazaLayers.current.card
                    onSurface = MaterialTheme.colorScheme.onSurface
                    readCard = readMarkCardColor(isRead = true)
                    unreadCard = readMarkCardColor(isRead = false)
                    dimsRead = readMarkDimsTitle(isRead = true)
                    readTitleColor = readMarkTitleColor(isRead = true)
                    readTitleWeight = readMarkTitleWeight(isRead = true)
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(surfaceContainer, readCard)
        assertNotEquals(baseCard, readCard)
        assertEquals(baseCard, unreadCard)
        assertFalse(dimsRead)
        assertEquals(onSurface, readTitleColor)
        assertEquals(FontWeight.SemiBold, readTitleWeight)
    }

    @Test
    fun `eink mode dim and unread block use stronger outlineVariant grey and normal weight for read titles`() {
        var dimReadColor = Color.Unspecified
        var dimReadWeight: FontWeight? = null
        var unreadBlockUnreadCard = Color.Unspecified
        var unreadBlockReadCard = Color.Unspecified
        var unreadBlockReadColor = Color.Unspecified
        var surfaceContainer = Color.Unspecified
        var baseCard = Color.Unspecified
        var outlineVariant = Color.Unspecified

        composeRule.setContent {
            PlazaTheme(einkMode = true) {
                surfaceContainer = MaterialTheme.colorScheme.surfaceContainer
                baseCard = LocalPlazaLayers.current.card
                outlineVariant = MaterialTheme.colorScheme.outlineVariant

                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.DIM)) {
                    dimReadColor = readMarkTitleColor(isRead = true)
                    dimReadWeight = readMarkTitleWeight(isRead = true)
                }
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.UNREAD_BLOCK)) {
                    unreadBlockUnreadCard = readMarkCardColor(isRead = false)
                    unreadBlockReadCard = readMarkCardColor(isRead = true)
                    unreadBlockReadColor = readMarkTitleColor(isRead = true)
                }
            }
        }
        composeRule.waitForIdle()

        assertEquals(outlineVariant, dimReadColor)
        assertEquals(FontWeight.Normal, dimReadWeight)
        assertEquals(surfaceContainer, unreadBlockUnreadCard)
        assertEquals(baseCard, unreadBlockReadCard)
        assertEquals(outlineVariant, unreadBlockReadColor)
    }

    @Test
    fun `ink paper supports theme-followed and custom block read marks in light and dark`() {
        var lightBase = Color.Unspecified
        var lightReadTheme = Color.Unspecified
        var lightReadCustom = Color.Unspecified
        var darkInkBase = Color.Unspecified
        var darkInkRead = Color.Unspecified
        var darkStandardRead = Color.Unspecified

        composeRule.setContent {
            PlazaTheme(darkTheme = false, inkPaper = true) {
                lightBase = LocalPlazaLayers.current.card
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.BLOCK, color = null)) {
                    lightReadTheme = readMarkCardColor(isRead = true)
                }
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.BLOCK, color = Color(0xFF3B6FF5))) {
                    lightReadCustom = readMarkCardColor(isRead = true)
                }
            }
            PlazaTheme(darkTheme = true, inkPaper = true) {
                darkInkBase = LocalPlazaLayers.current.card
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.BLOCK, color = null)) {
                    darkInkRead = readMarkCardColor(isRead = true)
                }
            }
            PlazaTheme(darkTheme = true, pureWhite = true) {
                CompositionLocalProvider(LocalReadMarkPaint provides ReadMarkPaint(style = ReadMarkStyle.BLOCK, color = null)) {
                    darkStandardRead = readMarkCardColor(isRead = true)
                }
            }
        }
        composeRule.waitForIdle()

        assertNotEquals(lightBase, lightReadTheme)
        assertTrue(lightReadTheme.luminance() < lightBase.luminance())
        assertTrue(lightReadCustom.blue > lightReadCustom.red)

        assertNotEquals(darkInkBase, darkInkRead)
        assertTrue(darkInkRead.luminance() > darkInkBase.luminance())
        assertTrue(darkInkRead.luminance() < darkStandardRead.luminance())
    }
}
