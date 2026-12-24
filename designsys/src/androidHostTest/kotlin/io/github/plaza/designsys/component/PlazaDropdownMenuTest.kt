package io.github.plaza.designsys.component

import androidx.compose.animation.core.SnapSpec
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlazaDropdownMenuTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun stepFrame() {
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
    }

    private fun isMounted(label: String): Boolean =
        composeRule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `closing unmounts popup once fade completes instead of lingering on spatial bounce`() {
        var stockExpanded by mutableStateOf(true)
        var plazaExpanded by mutableStateOf(true)
        composeRule.setContent {
            PlazaTheme(darkTheme = false) {
                DropdownMenu(expanded = stockExpanded, onDismissRequest = {}) {
                    DropdownMenuItem(text = { Text("StockMenu") }, onClick = {})
                }
                PlazaDropdownMenu(expanded = plazaExpanded, onDismissRequest = {}) {
                    DropdownMenuItem(text = { Text("PlazaMenu") }, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("StockMenu").assertIsDisplayed()
        composeRule.onNodeWithText("PlazaMenu").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            stockExpanded = false
            plazaExpanded = false
        }
        // Advance 11 frames (176 ms): past fastEffectsSpec (~108 ms + settle frames) while stock
        // expressive DropdownMenu still keeps its invisible Popup mounted for fastSpatialSpec.
        repeat(11) { stepFrame() }

        assertFalse("PlazaDropdownMenu should unmount as soon as its fade finishes", isMounted("PlazaMenu"))
        assertTrue("stock DropdownMenu should still linger on its spatial spring at 176 ms", isMounted("StockMenu"))
    }

    @Test
    fun `dismissing mid-enter never drops a frame and remounts the popup`() {
        var stockExpanded by mutableStateOf(false)
        var plazaExpanded by mutableStateOf(false)
        composeRule.setContent {
            PlazaTheme(darkTheme = false) {
                DropdownMenu(expanded = stockExpanded, onDismissRequest = {}) {
                    DropdownMenuItem(text = { Text("StockMid") }, onClick = {})
                }
                PlazaDropdownMenu(expanded = plazaExpanded, onDismissRequest = {}) {
                    DropdownMenuItem(text = { Text("PlazaMid") }, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            stockExpanded = true
            plazaExpanded = true
        }

        var stockMounted = false
        var stockUnmounted = false
        var stockFlickered = false
        var plazaMounted = false
        var plazaUnmounted = false

        for (step in 1..30) {
            stepFrame()
            if (step == 3) {
                composeRule.runOnUiThread {
                    stockExpanded = false
                    plazaExpanded = false
                }
            }
            if (isMounted("StockMid")) {
                if (stockUnmounted) stockFlickered = true
                stockMounted = true
            } else if (stockMounted) {
                stockUnmounted = true
            }

            if (isMounted("PlazaMid")) {
                assertFalse("PlazaDropdownMenu flickered back after unmounting at step=$step", plazaUnmounted)
                plazaMounted = true
            } else if (plazaMounted) {
                plazaUnmounted = true
            }
        }

        assertTrue("stock DropdownMenu should reproduce the mid-enter unmount/remount flicker", stockFlickered)
        assertTrue("PlazaDropdownMenu should have mounted", plazaMounted)
        assertTrue("PlazaDropdownMenu should have unmounted cleanly", plazaUnmounted)
    }

    @Test
    fun `reopening while enter is still settling keeps the popup open without flickering`() {
        var expanded by mutableStateOf(false)
        composeRule.setContent {
            PlazaTheme(darkTheme = false) {
                PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text("NodeSeek") }, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { expanded = true }
        repeat(3) { stepFrame() }
        assertTrue(isMounted("NodeSeek"))

        // Dismiss mid-enter, then immediately reopen before enter settles.
        composeRule.runOnUiThread { expanded = false }
        repeat(2) {
            stepFrame()
            assertTrue("popup should stay mounted while holding open through enter", isMounted("NodeSeek"))
        }
        composeRule.runOnUiThread { expanded = true }
        repeat(20) {
            stepFrame()
            assertTrue("popup should remain continuously mounted after reopen", isMounted("NodeSeek"))
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `content keeps outer motion scheme while eink mode still snaps without holding open`() {
        var expanded by mutableStateOf(true)
        var innerFastSpatialIsSnap = true
        var einkFastSpatialIsSnap = false

        composeRule.setContent {
            PlazaTheme(darkTheme = false, einkMode = false) {
                PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    innerFastSpatialIsSnap = MaterialTheme.motionScheme.fastSpatialSpec<Float>() is SnapSpec<*>
                    DropdownMenuItem(text = { Text("Standard") }, onClick = {})
                }
            }
            PlazaTheme(darkTheme = false, einkMode = true) {
                PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    einkFastSpatialIsSnap = MaterialTheme.motionScheme.fastSpatialSpec<Float>() is SnapSpec<*>
                    DropdownMenuItem(text = { Text("Eink") }, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        assertFalse(innerFastSpatialIsSnap)
        assertTrue(einkFastSpatialIsSnap)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { expanded = false }
        repeat(3) { stepFrame() }
        assertFalse("e-ink menu should unmount immediately without holding open", isMounted("Eink"))
    }
}
