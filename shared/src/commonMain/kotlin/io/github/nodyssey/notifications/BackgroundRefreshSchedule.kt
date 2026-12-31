package io.github.nodyssey.notifications

/** A single wake-up serves independent deadlines. Only work that was due advances its own clock. */
data class BackgroundRefreshSchedule(
    val notificationsAt: Long?,
    val attendanceAt: Long?,
    val lotteryAt: Long?,
) {
    val earliest: Long? get() = listOfNotNull(notificationsAt, attendanceAt, lotteryAt).minOrNull()

    fun afterWake(now: Long): BackgroundRefreshSchedule = copy(
        notificationsAt = notificationsAt?.let { if (it <= now) now + NOTIFICATION_INTERVAL else it },
        attendanceAt = attendanceAt?.let { if (it <= now) now + ATTENDANCE_INTERVAL else it },
    )

    companion object {
        const val NOTIFICATION_INTERVAL = 15 * 60_000L
        const val ATTENDANCE_INTERVAL = 6 * 60 * 60_000L
        const val ATTENDANCE_RETRY = 30 * 60_000L
    }
}
