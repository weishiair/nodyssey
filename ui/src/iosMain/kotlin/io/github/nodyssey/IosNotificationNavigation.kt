package io.github.nodyssey

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.NotificationTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Retains a notification tap until the asynchronous native shell has finished starting. */
object IosNotificationNavigation {
    private val mutableRequest = MutableStateFlow<Request?>(null)
    val requests = mutableRequest.asStateFlow()

    fun openLottery(postId: Long, origin: String) {
        if (postId <= 0 || origin != NodeSeekSite.BASE_URL) return
        mutableRequest.value = Request.Lottery(postId)
    }

    fun openNotifications(tab: String, origin: String) {
        if (origin != NodeSeekSite.BASE_URL) return
        val destination = NotificationTab.entries.firstOrNull { it.name == tab } ?: return
        mutableRequest.value = Request.Notifications(destination)
    }

    fun handled(request: Request) {
        mutableRequest.compareAndSet(request, null)
    }

    sealed interface Request {
        data class Lottery(val postId: Long) : Request
        data class Notifications(val tab: NotificationTab) : Request
    }
}
