package io.github.plaza.designsys.theme

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.kyant.backdrop.backdrops.LayerBackdrop
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies that suspending live liquid glass drops [rememberLiquidGlassBackdrop] to null while
 * transitions are active and restores a live capture layer once settled.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LiquidGlassSuspensionTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `suspending liquid glass returns null backdrop and resumes when cleared`() {
        var suspended by mutableStateOf(false)
        var captured: LayerBackdrop? = null

        composeRule.setContent {
            PlazaTheme(darkTheme = false, frostedGlass = true) {
                CompositionLocalProvider(LocalSuspendLiquidGlass provides suspended) {
                    captured = rememberLiquidGlassBackdrop()
                }
            }
        }
        composeRule.waitForIdle()
        assertNotNull("Expected live LayerBackdrop when not suspended on API 33", captured)

        suspended = true
        composeRule.waitForIdle()
        assertNull("Expected LayerBackdrop to pause while LocalSuspendLiquidGlass is true", captured)

        suspended = false
        composeRule.waitForIdle()
        assertNotNull("Expected live LayerBackdrop to resume once suspension clears", captured)
    }
}
