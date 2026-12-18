package io.github.nodyssey.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.component.PlatformHaptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class SheetDismissGesturesTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var dismissCount = 0
    private var toggleHapticsCount = 0

    private val recordingHaptics =
        object : PlatformHaptics {
            override fun toggle() {
                toggleHapticsCount++
            }

            override fun refreshTriggered() = Unit
        }

    private fun setSheet(
        enabled: Boolean = true,
        listState: LazyListState? = null,
        content: @Composable (LazyListState) -> Unit = { state ->
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                items(80) { Box(Modifier.fillMaxWidth().height(48.dp)) }
            }
        },
    ) {
        composeRule.setContent {
            val state = listState ?: rememberLazyListState()
            Box(
                Modifier
                    .fillMaxSize()
                    .sheetDismissGestures(
                        enabled = enabled,
                        isAtTop = { !state.canScrollBackward && !state.isScrollInProgress },
                        onDismiss = { dismissCount++ },
                        haptics = recordingHaptics,
                    )
                    .testTag(SHEET),
            ) {
                content(state)
            }
        }
    }

    @Test
    fun `full-content right swipe dismisses even when the list is scrolled down`() {
        val state = LazyListState(firstVisibleItemIndex = 30)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.25f, height * 0.6f), Offset(width * 0.85f, height * 0.6f), durationMillis = 300)
        }

        assertEquals(1, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `right-edge left swipe dismisses once and triggers a single haptic tick`() {
        val state = LazyListState(firstVisibleItemIndex = 20)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width - 10f, height * 0.65f), Offset(width * 0.35f, height * 0.65f), durationMillis = 300)
        }

        assertEquals(1, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `left swipe outside the right edge zone does not dismiss`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            // 360dp wide: right edge hot zone is 28dp; starting at 65% width is well inside content.
            swipe(Offset(width * 0.65f, height * 0.6f), Offset(width * 0.1f, height * 0.6f), durationMillis = 300)
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `pulling down when stationary at top dismisses once`() {
        val state = LazyListState(firstVisibleItemIndex = 0)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.5f, height * 0.35f), Offset(width * 0.5f, height * 0.65f), durationMillis = 300)
        }

        assertEquals(1, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `scrolling down to reach the top and continuing to drag in the same gesture does not dismiss`() {
        val state = LazyListState(firstVisibleItemIndex = 2, firstVisibleItemScrollOffset = 0)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            // 2 items * 48dp = 96dp to reach top; dragging 400px+ down overshoots the top in one gesture.
            swipe(Offset(width * 0.5f, 120f), Offset(width * 0.5f, 700f), durationMillis = 400)
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
        assertEquals(0, state.firstVisibleItemIndex)
    }

    @Test
    fun `fast fling back to top does not dismiss`() {
        val state = LazyListState(firstVisibleItemIndex = 12)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.5f, 150f), Offset(width * 0.5f, 720f), durationMillis = 60)
        }
        composeRule.waitForIdle()

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `short fast horizontal flick below minimum distance does not dismiss`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            // 32dp total travel (minus touchSlop < 44dp min flick distance) at high speed.
            swipe(Offset(100f, 400f), Offset(132f, 400f), durationMillis = 25)
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `short fast downward flick below minimum distance does not dismiss`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(180f, 300f), Offset(180f, 340f), durationMillis = 25)
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `reversing after crossing the threshold cancels dismiss without repeating haptics`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            val startY = 400f
            down(Offset(60f, startY))
            // Cross touchSlop and advance well past the armed threshold (~79dp).
            moveTo(Offset(180f, startY), delayMillis = 60)
            // Hover back and forth near the threshold: must not re-fire haptics.
            moveTo(Offset(145f, startY), delayMillis = 40)
            moveTo(Offset(190f, startY), delayMillis = 40)
            // Clearly reverse back (>24dp from peak) before releasing.
            moveTo(Offset(110f, startY), delayMillis = 80)
            up()
        }

        assertEquals(0, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `multi-touch interruption cancels an armed gesture`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            down(pointerId = 0, position = Offset(60f, 400f))
            moveTo(pointerId = 0, position = Offset(220f, 400f), delayMillis = 100)
            down(pointerId = 1, position = Offset(180f, 500f))
            up(pointerId = 0)
            up(pointerId = 1)
        }

        assertEquals(0, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `system cancellation after crossing the threshold does not dismiss`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            down(Offset(60f, 400f))
            moveTo(Offset(220f, 400f), delayMillis = 100)
            cancel()
        }

        assertEquals(0, dismissCount)
        assertEquals(1, toggleHapticsCount)
    }

    @Test
    fun `diagonal swipe over a horizontal code block yields to horizontal scrolling`() {
        val scroll = ScrollState(initial = 400)
        setSheet {
            HorizontalScrollerRow(scroll)
        }

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            val slop = viewConfiguration.touchSlop
            // Step 1 crosses Euclidean touchSlop (~1.03x) while staying under horizontal touchSlop (0.88x).
            down(Offset(80f, 50f))
            moveTo(Offset(80f + slop * 0.88f, 50f + slop * 0.52f), delayMillis = 20)
            // Step 2 crosses horizontal touchSlop so the code block starts scrolling instead of dismissing.
            moveTo(Offset(80f + slop * 1.4f, 50f + slop * 0.65f), delayMillis = 20)
            moveTo(Offset(260f, 50f + slop * 0.8f), delayMillis = 180)
            up()
        }

        assertEquals(0, dismissCount)
        assertTrue("diagonal start should scroll horizontal content back", scroll.value < 400)
    }

    @Test
    fun `horizontal code block with room to scroll keeps both right and right-edge left swipes`() {
        val scroll = ScrollState(initial = 400)
        setSheet {
            HorizontalScrollerRow(scroll)
        }

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.25f, 50f), Offset(width * 0.85f, 50f), durationMillis = 300)
        }
        assertEquals(0, dismissCount)
        assertTrue("right swipe should scroll horizontal content back", scroll.value < 400)

        val afterRightSwipe = scroll.value
        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width - 10f, 50f), Offset(width * 0.35f, 50f), durationMillis = 300)
        }
        assertEquals(0, dismissCount)
        assertTrue("right-edge left swipe should scroll horizontal content forward", scroll.value > afterRightSwipe)
    }

    @Test
    fun `horizontal scroller at leading edge yields right swipe and at trailing edge yields right-edge left swipe`() {
        val scroll = ScrollState(initial = 0)
        setSheet {
            HorizontalScrollerRow(scroll)
        }

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.25f, 50f), Offset(width * 0.85f, 50f), durationMillis = 300)
        }
        assertEquals(1, dismissCount)

        // Scroll to the trailing edge so left swipe has no horizontal room left.
        composeRule.runOnIdle {
            assertTrue(scroll.maxValue > 0)
        }
        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
            swipe(Offset(width * 0.9f, 50f), Offset(0f, 50f), durationMillis = 150)
        }
        composeRule.waitForIdle()
        assertEquals(scroll.maxValue, scroll.value)
        assertEquals(1, dismissCount)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width - 10f, 50f), Offset(width * 0.35f, 50f), durationMillis = 300)
        }
        assertEquals(2, dismissCount)
    }

    @Test
    fun `vertical upward scroll of the list does not trigger horizontal dismiss`() {
        val state = LazyListState(firstVisibleItemIndex = 0)
        setSheet(listState = state)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.3f, 620f), Offset(width * 0.45f, 140f), durationMillis = 300)
        }

        assertEquals(0, dismissCount)
        assertTrue(state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0)
    }

    @Test
    fun `a child horizontal drag consumer keeps ownership and does not dismiss`() {
        var childDragged = 0f
        setSheet {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { change, dragAmount ->
                            change.consume()
                            childDragged += dragAmount
                        }
                    },
            )
        }

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.25f, 400f), Offset(width * 0.85f, 400f), durationMillis = 300)
        }

        assertEquals(0, dismissCount)
        assertTrue(childDragged > 100f)
    }

    @Test
    fun `holding past long press timeout before dragging does not dismiss`() {
        setSheet()

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            down(Offset(60f, 400f))
            advanceEventTime(600L)
            moveTo(Offset(260f, 400f), delayMillis = 200)
            up()
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `disabled gestures ignore swipes and pull-down completely`() {
        setSheet(enabled = false)

        composeRule.onNodeWithTag(SHEET).performTouchInput {
            swipe(Offset(width * 0.25f, 400f), Offset(width * 0.85f, 400f), durationMillis = 300)
            swipe(Offset(width - 10f, 400f), Offset(width * 0.3f, 400f), durationMillis = 300)
            swipe(Offset(width * 0.5f, 250f), Offset(width * 0.5f, 550f), durationMillis = 300)
        }

        assertEquals(0, dismissCount)
        assertEquals(0, toggleHapticsCount)
    }

    @Test
    fun `shouldDismissSheet enforces minimum flick distance and reversal cancellation`() {
        // Short rapid flick is rejected.
        assertFalse(
            shouldDismissSheet(
                distanceDp = 28f,
                peakDistanceDp = 28f,
                speedDpPerSec = 700f,
                armedDistanceDp = 80f,
                minFlickDistanceDp = 44f,
                minFlickSpeedDpPerSec = 320f,
            ),
        )
        // Deliberate quick flick past minimum distance succeeds.
        assertTrue(
            shouldDismissSheet(
                distanceDp = 50f,
                peakDistanceDp = 50f,
                speedDpPerSec = 420f,
                armedDistanceDp = 80f,
                minFlickDistanceDp = 44f,
                minFlickSpeedDpPerSec = 320f,
            ),
        )
        // Reversing by >= 24dp from peak cancels even if still past armed distance.
        assertFalse(
            shouldDismissSheet(
                distanceDp = 84f,
                peakDistanceDp = 112f,
                speedDpPerSec = 0f,
                armedDistanceDp = 80f,
                minFlickDistanceDp = 44f,
                minFlickSpeedDpPerSec = 320f,
            ),
        )
        // Flicking backward at release cancels.
        assertFalse(
            shouldDismissSheet(
                distanceDp = 92f,
                peakDistanceDp = 96f,
                speedDpPerSec = -80f,
                armedDistanceDp = 80f,
                minFlickDistanceDp = 44f,
                minFlickSpeedDpPerSec = 320f,
            ),
        )
    }

    @Composable
    private fun HorizontalScrollerRow(scroll: ScrollState) {
        Row(Modifier.fillMaxWidth().height(100.dp).horizontalScroll(scroll)) {
            repeat(8) { Box(Modifier.size(160.dp, 100.dp)) }
        }
    }

    private companion object {
        const val SHEET = "sheet"
    }
}
