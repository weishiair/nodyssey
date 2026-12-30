@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nodyssey.ios

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.attendance.AutoAttendanceOutcome
import io.github.nodyssey.notifications.BackgroundRefreshSchedule
import io.github.nodyssey.notifications.hasForumAlerts
import io.github.nodyssey.notifications.isInQuietHours
import io.github.nodyssey.notifications.pollSiteNotifications
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.notify_new_interactions
import io.github.nodyssey.ui.resources.notify_new_messages
import io.github.nodyssey.ui.resources.notify_settings_title
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.compose.resources.getString
import platform.BackgroundTasks.BGAppRefreshTask
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume

/** BGTaskScheduler accepts only one pending app refresh, including across different identifiers. */
internal class BgTaskRefreshScheduler(
    private val scope: CoroutineScope,
    private val container: suspend () -> IosAppContainer,
) {
    private val scheduler = BGTaskScheduler.sharedScheduler
    private val defaults = NSUserDefaults.standardUserDefaults
    private val scheduled = MutableStateFlow<BackgroundRefreshSchedule?>(null)
    private var registered = false

    fun register() {
        // A pending request from an earlier install would occupy the only slot.
        scheduler.cancelTaskRequestWithIdentifier("io.github.nodyssey.attendance")
        scheduler.cancelTaskRequestWithIdentifier("io.github.nodyssey.lottery.refresh")
        registered = scheduler.registerForTaskWithIdentifier(TASK_ID, null) { task ->
            val refresh = task as? BGAppRefreshTask
            if (refresh == null) {
                task?.setTaskCompletedWithSuccess(false)
                return@registerForTaskWithIdentifier
            }
            var success = false
            val job = scope.launch {
                success = runCatchingExceptCancellation { runDue(container()) }.getOrDefault(false)
            }
            refresh.expirationHandler = { job.cancel() }
            job.invokeOnCompletion { cause -> refresh.setTaskCompletedWithSuccess(cause == null && success) }
        }
    }

    fun observe(graph: IosAppContainer) {
        if (!registered) return
        scope.launch {
            graph.accountRepository.awaitReady()
            schedules(graph).collect { schedule ->
                if (schedule != scheduled.value) submit(schedule, graph.clock.nowMillis())
            }
        }
    }

    private fun schedules(graph: IosAppContainer) = combine(
        graph.settingsRepository.settings,
        graph.sessionRepository.state,
        graph.automaticAttendance.enabled,
        graph.lotteryRepository.entries,
    ) { settings, session, attendance, entries ->
        val now = graph.clock.nowMillis()
        val notifications = settings.hasForumAlerts && session.isSignedIn
        val blocked = entries.any { it.isVerificationBlocked(session.fingerprint, session.clearanceFingerprints) }
        BackgroundRefreshSchedule(
            notificationsAt = if (notifications) deadline(NOTIFICATIONS, now + BackgroundRefreshSchedule.NOTIFICATION_INTERVAL) else null,
            attendanceAt = if (attendance) deadline(ATTENDANCE, now + BackgroundRefreshSchedule.ATTENDANCE_INTERVAL) else null,
            lotteryAt = if (blocked) {
                null
            } else {
                entries.filter { it.outcome == null }
                    .minOfOrNull { maxOf(it.draw.drawAtMillis + 1_000, it.nextCheckMillis) }
            },
        )
    }

    // Persist both clocks: a cold launch for one job must not restart the other's countdown.
    private fun deadline(key: String, initial: Long) = defaults.doubleForKey(key).toLong().takeIf { it > 0 } ?: initial

    // All callers run on Main. Publish the deadlines and replace the OS request without suspending.
    private fun submit(schedule: BackgroundRefreshSchedule, now: Long) {
        defaults.setDouble((schedule.notificationsAt ?: 0L).toDouble(), NOTIFICATIONS)
        defaults.setDouble((schedule.attendanceAt ?: 0L).toDouble(), ATTENDANCE)
        scheduled.value = schedule
        val next = schedule.earliest
        if (next == null) {
            scheduler.cancelTaskRequestWithIdentifier(TASK_ID)
            return
        }
        val request = BGAppRefreshTaskRequest(TASK_ID).apply {
            earliestBeginDate = NSDate.dateWithTimeIntervalSince1970(maxOf(next, now + 60_000) / 1000.0)
        }
        scheduler.submitTaskRequest(request, error = null)
    }

    private suspend fun runDue(graph: IosAppContainer): Boolean {
        // A cold launch waits for the same observer that handles later settings changes.
        val schedule = scheduled.filterNotNull().first()
        val now = graph.clock.nowMillis()
        // A background task can expire during any network call. Queue its successor first.
        submit(schedule.afterWake(now), now)
        val (notificationsAt, attendanceAt, lotteryAt) = schedule
        val notified = runCatchingExceptCancellation {
            if (notificationsAt == null || notificationsAt > now) return@runCatchingExceptCancellation true
            graph.withAccountWork { checkNotifications(graph) }
        }.getOrDefault(false)
        val attendance = runCatchingExceptCancellation {
            if (attendanceAt == null || attendanceAt > now) return@runCatchingExceptCancellation AutoAttendanceOutcome.SKIPPED
            graph.automaticAttendance.run()
        }.getOrDefault(AutoAttendanceOutcome.RETRY)
        val latest = scheduled.value
        if (attendance == AutoAttendanceOutcome.RETRY && latest?.attendanceAt != null) {
            val retryFrom = graph.clock.nowMillis()
            submit(latest.copy(attendanceAt = retryFrom + BackgroundRefreshSchedule.ATTENDANCE_RETRY), retryFrom)
        }
        val lotteryDue = lotteryAt != null && lotteryAt <= now
        val lottery = runCatchingExceptCancellation {
            if (lotteryDue) {
                graph.lotteryRepository.refreshDue()
                graph.lotteryRepository.synchronize()
            }
        }
        if (lotteryDue) {
            // The entries observer may still be pending when iOS suspends us after task completion.
            submit(schedules(graph).first(), graph.clock.nowMillis())
        }
        return notified && attendance != AutoAttendanceOutcome.RETRY && lottery.isSuccess
    }

    private suspend fun checkNotifications(graph: IosAppContainer): Boolean {
        val settings = graph.settingsRepository.settings.first()
        if (!settings.hasForumAlerts || !graph.sessionRepository.peek().isSignedIn) return true
        val arrivals = try {
            graph.notificationRepository.pollSiteNotifications(
                graph.settingsRepository,
                settings,
                settings.isInQuietHours(graph.clock),
            )
        } catch (error: SiteException) {
            return error.error !is SiteError.Network
        }
        var success = true
        for ((tab, count) in arrivals) {
            val body = getString(
                when (tab) {
                    NotificationTab.INTERACTIONS -> Res.string.notify_new_interactions
                    NotificationTab.MESSAGES -> Res.string.notify_new_messages
                },
                count,
            )
            val title = getString(Res.string.notify_settings_title)
            val content = UNMutableNotificationContent().apply {
                setTitle(title)
                setBody(body)
                setSound(UNNotificationSound.defaultSound)
                setUserInfo(mapOf("notificationTab" to tab.name, "notificationOrigin" to NodeSeekSite.BASE_URL))
            }
            val request = UNNotificationRequest.requestWithIdentifier("forum-" + tab.name, content, null)
            val posted = suspendCancellableCoroutine<Boolean> { continuation ->
                UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request) { error ->
                    continuation.resume(error == null)
                }
            }
            if (!posted) success = false
        }
        return success
    }

    private companion object {
        const val TASK_ID = "io.github.nodyssey.refresh"
        const val NOTIFICATIONS = "refresh.notificationsAt"
        const val ATTENDANCE = "refresh.attendanceAt"
    }
}
