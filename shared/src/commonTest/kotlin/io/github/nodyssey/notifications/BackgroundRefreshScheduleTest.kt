package io.github.nodyssey.notifications

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackgroundRefreshScheduleTest {
    @Test
    fun `a lottery wake does not postpone either recurring check`() {
        val schedule = BackgroundRefreshSchedule(notificationsAt = 900_000L, attendanceAt = 21_600_000L, lotteryAt = 120_000L)
        assertEquals(120_000L, schedule.earliest)
        val afterDraw = schedule.afterWake(130_000L).copy(lotteryAt = null)
        assertEquals(900_000L, afterDraw.earliest)
        val afterPoll = afterDraw.afterWake(950_000L)
        assertEquals(1_850_000L, afterPoll.earliest)
        assertEquals(21_600_000L, afterPoll.attendanceAt)
    }

    @Test
    fun `one delayed wake advances both overdue checks without replaying missed intervals`() {
        val schedule = BackgroundRefreshSchedule(notificationsAt = 900_000L, attendanceAt = 21_600_000L, lotteryAt = null)
        val next = schedule.afterWake(22_000_000L)
        assertEquals(22_900_000L, next.notificationsAt)
        assertEquals(43_600_000L, next.attendanceAt)
        assertNull(next.copy(notificationsAt = null, attendanceAt = null).earliest)
    }
}
