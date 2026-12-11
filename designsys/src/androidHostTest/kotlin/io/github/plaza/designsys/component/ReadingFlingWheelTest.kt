package io.github.plaza.designsys.component

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * 滚动阻尼 is a touch fling's: Compose gives a mouse wheel no fling at all under its default, and a
 * damped level must not hand one back.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class ReadingFlingWheelTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var friction by mutableFloatStateOf(ReadingFlingFriction.STANDARD)
    private lateinit var listState: ScrollState
    private lateinit var otherListState: ScrollState
    private var swipePx = 0f

    /** What the list's nested-scroll parent heard of each fling — where 首页's top bar snaps. */
    private val parentHeard = mutableListOf<String>()
    private val parent =
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                parentHeard += "pre-fling"
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                parentHeard += "post-fling"
                return Velocity.Zero
            }
        }

    @Test
    fun `a mouse wheel goes as far at every damping level as with none`() {
        showList()
        val undamped = travel(::wheel)
        assertTrue("the wheel should scroll at all, went $undamped", undamped > 0)
        for (level in listOf(ReadingFlingFriction.MODERATE, ReadingFlingFriction.STRONG)) {
            composeRule.runOnIdle { friction = level }
            assertEquals("wheel at friction $level", undamped, travel(::wheel))
        }
    }

    @Test
    fun `the same touch flick travels less at each stronger damping level`() {
        showList()
        val standard = travel(::flick)
        composeRule.runOnIdle { friction = ReadingFlingFriction.MODERATE }
        val moderate = travel(::flick)
        composeRule.runOnIdle { friction = ReadingFlingFriction.STRONG }
        val strong = travel(::flick)

        assertTrue("standard $standard, moderate $moderate, strong $strong", standard > moderate && moderate > strong)
    }

    @Test
    fun `a flick after the wheel still glides`() {
        friction = ReadingFlingFriction.MODERATE
        showList()
        val fresh = travel(::flick)
        assertTrue("a flick should glide past its own ${swipePx}px, went $fresh", fresh > swipePx * 1.5f)
        travel(::wheel)
        val afterWheel = travel(::flick)
        assertTrue("same flick after the wheel went $afterWheel against $fresh", abs(afterWheel - fresh) <= 1)
    }

    @Test
    fun `a mouse wheel leaves the parents no fling to settle on`() {
        friction = ReadingFlingFriction.MODERATE
        showList()
        travel(::flick)
        assertEquals("a flick does reach the parent", listOf("pre-fling", "post-fling"), parentHeard)
        parentHeard.clear()
        travel(::wheel)
        assertEquals("the wheel, as under the default fling", emptyList<String>(), parentHeard)
    }

    @Test
    fun `a tap while the wheel is still turning leaves it a wheel`() = assertWheelSurvives { click() }

    @Test
    fun `a swipe along the board strip while the wheel is still turning leaves it a wheel`() = assertWheelSurvives { swipeLeft() }

    @Test
    fun `dragging a second reading pane does not change the first pane's wheel scroll`() {
        assertWheelSurvives(OTHER_LIST) { swipeUp(durationMillis = 40) }
        assertTrue("the second list should have moved", composeRule.runOnIdle { otherListState.value > 0 })
    }

    private fun assertWheelSurvives(target: String = BAR, elsewhere: TouchInjectionScope.() -> Unit) {
        friction = ReadingFlingFriction.MODERATE
        showList()
        val undamped = travel(::wheel)
        parentHeard.clear()
        val interrupted = travel {
            composeRule.mainClock.autoAdvance = false
            wheel()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag(target).performTouchInput(elsewhere)
            composeRule.mainClock.autoAdvance = true
        }
        assertEquals("parents told of a fling", emptyList<String>(), parentHeard)
        assertEquals("travel of the interrupted wheel scroll", undamped, interrupted)
    }

    private fun showList() = composeRule.setContent {
        ProvideReadingFling(friction) {
            listState = rememberScrollState()
            otherListState = rememberScrollState()
            Column(Modifier.fillMaxSize()) {
                // Where 首页's top bar and board strip are: something to tap or swipe that is not the list.
                Row(Modifier.fillMaxWidth().height(56.dp).testTag(BAR).horizontalScroll(rememberScrollState())) {
                    Box(Modifier.width(2_000.dp).fillMaxHeight().clickable {})
                }
                Row(Modifier.weight(1f)) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .nestedScroll(parent)
                            .testTag(LIST)
                            .verticalScroll(listState, flingBehavior = rememberReadingFlingBehavior()),
                    ) {
                        Box(Modifier.fillMaxWidth().height(200_000.dp))
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag(OTHER_LIST)
                            .verticalScroll(otherListState, flingBehavior = rememberReadingFlingBehavior()),
                    ) {
                        Box(Modifier.fillMaxWidth().height(200_000.dp))
                    }
                }
            }
        }
    }

    /** How far the list moves for [gesture], once everything it set going has come to rest. */
    private fun travel(gesture: () -> Unit): Int {
        val before = composeRule.runOnIdle { listState.value }
        gesture()
        return composeRule.runOnIdle { listState.value } - before
    }

    private fun wheel() {
        composeRule.onNodeWithTag(LIST).performMouseInput {
            moveTo(center)
            scroll(3f)
        }
    }

    private fun flick() {
        composeRule.onNodeWithTag(LIST).performTouchInput {
            swipePx = bottom * 0.3f
            swipeUp(startY = bottom * 0.8f, endY = bottom * 0.5f, durationMillis = 150)
        }
    }

    private companion object {
        const val LIST = "list"
        const val OTHER_LIST = "other-list"
        const val BAR = "bar"
    }
}
