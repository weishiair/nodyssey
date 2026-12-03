package io.github.plaza.designsys.image

import kotlin.test.Test
import kotlin.test.assertEquals

class FrameTimelineTest {
    @Test
    fun unequalFramesAdvanceAtExclusiveEndsAndWrap() {
        val timeline = FrameTimeline(listOf(20, 100, 35))
        for ((elapsed, index, remaining) in listOf(
            Triple(0L, 0, 20L),
            Triple(19L, 0, 1L),
            Triple(20L, 1, 100L),
            Triple(119L, 1, 1L),
            Triple(120L, 2, 35L),
            Triple(155L, 0, 20L),
            Triple(155_000_000_020L, 1, 100L),
        )) {
            assertEquals(index, timeline.frameIndexAt(elapsed))
            assertEquals(remaining, timeline.remainingMsInFrame(elapsed))
        }
    }

    @Test
    fun cycleLengthCanExceedAnInt() {
        val timeline = FrameTimeline(listOf(Int.MAX_VALUE, 5))
        assertEquals(1, timeline.frameIndexAt(Int.MAX_VALUE.toLong()))
        assertEquals(1L, timeline.remainingMsInFrame(Int.MAX_VALUE.toLong() + 4))
    }
}
