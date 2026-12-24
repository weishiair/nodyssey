package io.github.plaza.designsys.component

import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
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
    fun `rapid triple tap releases popup focus on dismiss so the third tap reopens via the anchor`() {
        var expanded by mutableStateOf(false)
        var popupView: View? = null

        composeRule.setContent {
            PlazaTheme(darkTheme = false) {
                Box {
                    TextButton(
                        onClick = { expanded = true },
                        modifier = Modifier.testTag("anchor"),
                    ) {
                        Text("NodeSeek")
                    }
                    PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        popupView = LocalView.current
                        DropdownMenuItem(text = { Text("DeepFlood") }, onClick = {})
                    }
                }
            }
        }
        composeRule.waitForIdle()

        fun popupBlocksOutsideTouches(): Boolean {
            val root = popupView?.rootView ?: return false
            val params = root.layoutParams as? WindowManager.LayoutParams ?: return false
            return (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0
        }

        composeRule.mainClock.autoAdvance = false

        // Tap 1: real click on the anchor opens the menu and attaches a focusable popup.
        composeRule.onNodeWithTag("anchor").performClick()
        repeat(3) { stepFrame() }
        assertTrue("menu should be mounted after tap 1", isMounted("DeepFlood"))
        assertTrue("open popup should intercept outside taps", popupBlocksOutsideTouches())

        // Tap 2 (mid-enter): outside touch hits the popup window and triggers onDismissRequest.
        composeRule.runOnUiThread {
            val root = requireNotNull(popupView).rootView
            val outsideDown = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, -10f, -10f, 0)
            try {
                root.dispatchTouchEvent(outsideDown)
            } finally {
                outsideDown.recycle()
            }
        }
        stepFrame()
        assertFalse("tap 2 should have dismissed logical expanded state", expanded)
        assertTrue("popup should still be mounted through enter/exit without tearing down", isMounted("DeepFlood"))
        assertFalse(
            "closing popup must drop FLAG_NOT_FOCUSABLE block immediately so tap 3 reaches the anchor",
            popupBlocksOutsideTouches(),
        )

        // Tap 3 (while still closing): outside touch passes through to the anchor and reopens.
        composeRule.onNodeWithTag("anchor").performClick()
        stepFrame()
        assertTrue("tap 3 on the anchor should reopen the menu", expanded)
        assertTrue("reopened popup should regain focusability", popupBlocksOutsideTouches())

        repeat(20) {
            stepFrame()
            assertTrue("reopened menu should stay mounted without flickering", isMounted("DeepFlood"))
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `content restores exact outer motion scheme while eink mode still snaps without holding open`() {
        var expanded by mutableStateOf(true)
        var outerScheme: MotionScheme? = null
        var innerScheme: MotionScheme? = null
        var outerEinkScheme: MotionScheme? = null
        var innerEinkScheme: MotionScheme? = null

        composeRule.setContent {
            PlazaTheme(darkTheme = false, einkMode = false) {
                outerScheme = MaterialTheme.motionScheme
                PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    innerScheme = MaterialTheme.motionScheme
                    DropdownMenuItem(text = { Text("Standard") }, onClick = {})
                }
            }
            PlazaTheme(darkTheme = false, einkMode = true) {
                outerEinkScheme = MaterialTheme.motionScheme
                PlazaDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    innerEinkScheme = MaterialTheme.motionScheme
                    DropdownMenuItem(text = { Text("Eink") }, onClick = {})
                }
            }
        }
        composeRule.waitForIdle()

        val expressiveOuter = requireNotNull(outerScheme)
        // Guard against a false positive: under expressive theme, fastSpatialSpec differs from
        // fastEffectsSpec, so MenuMotionScheme is genuinely distinct from the outer scheme.
        assertNotEquals(
            expressiveOuter.fastSpatialSpec<Float>(),
            expressiveOuter.fastEffectsSpec<Float>(),
        )
        assertSame(
            "menu content should receive the exact outer MotionScheme rather than MenuMotionScheme",
            expressiveOuter,
            innerScheme,
        )
        assertSame(outerEinkScheme, innerEinkScheme)

        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { expanded = false }
        repeat(3) { stepFrame() }
        assertFalse("e-ink menu should unmount immediately without holding open", isMounted("Eink"))
    }
}
