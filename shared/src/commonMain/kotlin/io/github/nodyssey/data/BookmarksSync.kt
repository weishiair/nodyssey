package io.github.nodyssey.data

import io.github.nodyssey.data.session.AccountRequestGate
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shares the current page and its in-flight request across screens in one account. */
class BookmarksSync(
    private val space: UserSpaceRepository,
    private val store: CollectedPostMetaStore,
    private val offline: OfflineLibrary,
    private val clock: AppClock,
    private val scope: CoroutineScope,
    private val requests: AccountRequestGate,
) {
    data class Status(
        val refreshing: Boolean = false,
        val appending: Boolean = false,
        val hasMore: Boolean = false,
        val visibleCount: Int = CACHED_PREVIEW_SIZE,
        val error: SiteError? = null,
        val appendError: SiteError? = null,
    )

    private data class Snapshot(
        val epoch: Long,
        val status: Status = Status(),
        val page: Int = 0,
        val seenIds: Set<Long> = emptySet(),
        val lastPageIds: List<Long> = emptyList(),
        val firstPageSize: Int = CACHED_PREVIEW_SIZE,
        val fetchedAt: Long = 0,
    )

    private val snapshot = MutableStateFlow(Snapshot(requests.epoch))
    val status = combine(requests.epochs, snapshot) { epoch, latest ->
        latest.status.takeIf { latest.epoch == epoch } ?: Status()
    }

    private val mutex = Mutex()
    private var job: Job? = null

    private enum class Request { OPEN, RESUME, APPEND }

    suspend fun refresh() = start(Request.OPEN)

    suspend fun refreshIfNeeded() = start(Request.RESUME)

    suspend fun loadMore() = start(Request.APPEND)

    /** Local collection edits invalidate the server offset before changing the cached order. */
    suspend fun invalidate() {
        mutex.withLock {
            job?.cancelAndJoin()
            val current = currentSnapshot()
            snapshot.value = Snapshot(
                epoch = current.epoch,
                status = current.status.copy(error = null, appendError = null),
                firstPageSize = current.firstPageSize,
            )
        }
    }

    private fun currentSnapshot(): Snapshot =
        snapshot.value.takeIf { it.epoch == requests.epoch } ?: Snapshot(requests.epoch)

    private suspend fun start(request: Request) {
        mutex.withLock {
            val current = currentSnapshot()
            if (job?.isActive == true) {
                val sameAccount = snapshot.value.epoch == current.epoch
                if (sameAccount && (current.status.refreshing || (current.status.appending && request != Request.OPEN))) return
                job?.cancelAndJoin()
            }
            val append = request != Request.OPEN && current.page > 0
            if (request == Request.RESUME && append) {
                val error = current.status.appendError
                if (error !is SiteError.Cloudflare && error != SiteError.LoginRequired && error !is SiteError.SecurityCheck) return
            }
            if (request == Request.APPEND && current.status.error != null) {
                snapshot.value = current.copy(status = current.status.copy(visibleCount = current.status.visibleCount + current.firstPageSize))
                return
            }
            if (request == Request.APPEND && !current.status.hasMore) return

            val pending = if (append) {
                current.copy(status = current.status.copy(appending = true, appendError = null))
            } else {
                Snapshot(current.epoch, Status(refreshing = true, visibleCount = current.firstPageSize), firstPageSize = current.firstPageSize)
            }
            snapshot.value = pending
            job = scope.launch {
                try {
                    requests.run {
                        if (requests.epoch != pending.epoch) return@run
                        runCatchingExceptCancellation { loadPage(pending) }
                            .onSuccess { snapshot.value = it }
                            .onFailure { failure ->
                                val error = (failure as? SiteException)?.error ?: SiteError.Unknown
                                val status = if (append) {
                                    pending.status.copy(appending = false, appendError = error)
                                } else {
                                    pending.status.copy(refreshing = false, error = error)
                                }
                                snapshot.value = pending.copy(status = status)
                            }
                    }
                } finally {
                    snapshot.compareAndSet(pending, pending.copy(status = pending.status.copy(refreshing = false, appending = false)))
                }
            }
        }
    }

    private suspend fun loadPage(current: Snapshot): Snapshot {
        val page = nextPage(current)
        val ids = page.items.map(SpacePost::postId)
        val pageIds = ids.toSet()
        if (pageIds.size != ids.size) throw SiteException(SiteError.Unparsable)
        val previous = if (page.page == 1) emptySet() else current.seenIds
        val end = page.items.isEmpty() || !page.hasNextPage
        store.rememberCollectionPage(page.items.map(SpacePost::toKnownMeta), previous.size, end)
        offline.noteReplyCounts(page.items.mapNotNull { post -> post.commentCount?.let { post.postId to it } }.toMap())
        return Snapshot(
            epoch = current.epoch,
            status = Status(hasMore = !end, visibleCount = previous.size + ids.size),
            page = page.page,
            seenIds = previous + pageIds,
            lastPageIds = ids,
            firstPageSize = if (page.page == 1 && ids.isNotEmpty()) ids.size else current.firstPageSize,
            fetchedAt = clock.nowMillis(),
        )
    }

    private suspend fun nextPage(current: Snapshot): SpacePage<SpacePost> {
        // The site uses page numbers. After a pause, a removal can move an unseen item behind our offset.
        if (current.page > 0 && clock.nowMillis() - current.fetchedAt !in 0L until RECHECK_AFTER_MILLIS) {
            val boundary = space.collections(current.page)
            if (!boundary.hasNextPage || boundary.items.map(SpacePost::postId) != current.lastPageIds) {
                return if (boundary.page == 1) boundary else space.collections(1)
            }
        }
        val next = space.collections(current.page + 1)
        if (next.items.none { it.postId in current.seenIds }) return next

        // A new bookmark can push a known item onto the next page. An unchanged head with a
        // repeated page needs an explicit retry, or the footer would keep loading forever.
        val head = space.collections(1)
        if (head.items.map(SpacePost::postId) == current.seenIds.take(current.firstPageSize)) {
            val boundary = if (current.page == 1) head else space.collections(current.page)
            if (boundary.hasNextPage && boundary.items.map(SpacePost::postId) == current.lastPageIds) {
                throw SiteException(SiteError.Unparsable)
            }
        }
        return head
    }

    private companion object {
        const val CACHED_PREVIEW_SIZE = 20
        const val RECHECK_AFTER_MILLIS = 2 * 60 * 1000L
    }
}

private fun SpacePost.toKnownMeta() = CollectedPostMeta(
    postId = postId,
    title = title,
    categoryTitle = categoryTitle,
    categorySlug = categorySlug,
    authorName = authorName,
    commentCount = commentCount,
    createdAtText = createdAtText,
)
