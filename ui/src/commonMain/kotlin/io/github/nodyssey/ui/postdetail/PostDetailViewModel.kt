package io.github.nodyssey.ui.postdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.ThreadPreview
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.report.QualityReportParser
import io.github.nodyssey.data.FreeChickenLegs
import io.github.nodyssey.data.NoReadingPositions
import io.github.nodyssey.data.PostRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.ReactionOutcome
import io.github.nodyssey.data.ReadingPosition
import io.github.nodyssey.data.ReadingPositionStore
import io.github.nodyssey.data.TrackedThreadStore
import io.github.nodyssey.data.applying
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.data.settings.PostReplyStyle
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.PostDetail
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.ThreadSnapshot
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.nodyssey.ui.space.joinedDays
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * State holder for one thread, reading from the database and writing through it.
 *
 * The thread is *observed*, never fetched-and-held: [PostRepository.thread] emits whatever Room holds,
 * so a cached thread paints on the first frame and offline it paints at all. A refresh writes into
 * Room and the new content arrives through the same observation — there is no second path by which
 * content reaches the screen.
 *
 * A failed refresh therefore does not blank the screen. The error is reported, but cached comments
 * stay visible underneath it, which is the behaviour that makes a flaky connection tolerable.
 */
class PostDetailViewModel(
    private val postId: Long,
    private val repository: PostRepository,
    session: StateFlow<SessionState> = MutableStateFlow(SessionState()),
    /** The floor a notification or a quote came in on, as the site labels it (`"#127"`). */
    private val initialFloor: String? = null,
    /** The page a `/post-703863-4` link named, when the thread was opened from one. */
    private val initialPage: Int? = null,
    /**
     * What the list that opened this thread already knew — see [io.github.nodyssey.PostDetailKey.preview].
     *
     * Held rather than merely seeded, because Room answers "nothing cached" for a thread nobody has
     * opened before and the state that answer clears would otherwise take this with it.
     */
    private val preview: ThreadPreview? = null,
    /**
     * 临时显示被屏蔽内容.
     *
     * A floor the site marked blocked is downloaded and cached like any other, so revealing is a
     * change of view and not of content — no re-fetch, and switching it back re-collapses what is
     * already on screen.
     */
    showBlockedContent: StateFlow<Boolean> = MutableStateFlow(false),
    /** Where this thread was left off last time, and where this read's own place is written. */
    private val readingPositions: ReadingPositionStore = NoReadingPositions,
    /** 追踪新回复; absent in a test that does not care, which also hides the menu item. */
    private val trackedThreads: TrackedThreadStore? = null,
    /**
     * Cached public account information for the opening post and the replies actually on screen.
     */
    private val profiles: ProfileRepository? = null,
    private val clock: AppClock = AppClock.System,
    settings: Flow<UserSettings> = flowOf(UserSettings()),
    private val dispatchers: AppDispatchers = AppDispatchers(),
) : ViewModel() {
    private val sourceState =
        MutableStateFlow(
            PostDetailUiState(
                postId = postId,
                title = preview?.title.orEmpty(),
                isAwarded = preview?.isAwarded == true,
                preview = preview,
                replyCount = preview?.replyCount,
                lastFloor = preview?.replyCount,
            ),
        )
    private val _uiState = MutableStateFlow(sourceState.value)
    val uiState: StateFlow<PostDetailUiState> = _uiState.asStateFlow()
    private var readingViews = ReadingViewCache()

    /** Publish the filtered projection in the same turn as flags, without another content store. */
    private inline fun updateState(transform: (PostDetailUiState) -> PostDetailUiState) {
        sourceState.update(transform)
        var projected = readingViews.viewOf(sourceState.value)
        // Re-resolve an open conversation drawer whenever newly loaded pages uncover an earlier
        // ancestor (e.g. page 2 opened on #11 -> #12, then page 1 loads #1 so #1 becomes the root).
        // Guard on [openSheet] before touching [ReadingIndex.nestedGraph] so NestedReplyMode.OFF
        // never triggers lazy graph construction during ordinary reading.
        val openSheet = sourceState.value.conversationSheet
        if (openSheet != null) {
            val graph = projected.readingIndex?.nestedGraph
            if (graph != null) {
                val resolvedRoot = graph.rootOf(openSheet.rootFloor)
                if (resolvedRoot != openSheet.rootFloor) {
                    val preservedHighlight = openSheet.highlightFloor ?: openSheet.rootFloor
                    val rootAvailable = graph.floorContentByNumber[resolvedRoot] != null
                    sourceState.update { current ->
                        val active = current.conversationSheet ?: return@update current
                        if (active.rootFloor != openSheet.rootFloor) return@update current
                        current.copy(
                            conversationSheet = active.copy(
                                rootFloor = resolvedRoot,
                                highlightFloor = preservedHighlight,
                                isLoadingRoot = if (rootAvailable) false else active.isLoadingRoot,
                                rootError = if (rootAvailable) null else active.rootError,
                            ),
                        )
                    }
                    projected = readingViews.viewOf(sourceState.value)
                }
            }
        }
        // Uncollapse any tree ancestors hiding an explicit floor/page jump or just-published reply
        // once the target has actually arrived in the loaded graph (before publishing the snapshot).
        val pendingScroll = projected.pendingScroll
        val pendingReading = projected.readingIndex
        if (
            pendingScroll != null &&
            pendingReading != null &&
            projected.nestedReplyMode == NestedReplyMode.TREE &&
            projected.collapsedTreeFloors.isNotEmpty()
        ) {
            val floorToExpose = projected.collapsedTreeFloorForPendingScroll(pendingScroll, pendingReading)
            val ancestorsToExpand =
                floorToExpose?.let { floor ->
                    pendingReading.nestedGraph.ancestorFloorsOf(floor)
                        .filter { it in projected.collapsedTreeFloors }
                }.orEmpty()
            if (ancestorsToExpand.isNotEmpty()) {
                sourceState.update { current ->
                    current.copy(collapsedTreeFloors = current.collapsedTreeFloors - ancestorsToExpand.toSet())
                }
                projected = readingViews.viewOf(sourceState.value)
            }
        }
        _uiState.value = projected
    }

    private var loadJob: Job? = null

    // A deep link, jump or append can be blocked on a different page from the first cached one.
    private var challengedRead: (() -> Unit)? = null
    private var pinRefreshRequired = false
    private var replyCountJob: Job? = null
    private var authorProfileJob: Job? = null
    private var fetchedAuthorUid: Long? = null
    private val replyAuthorJobs = mutableMapOf<Long, Job>()
    private val replyAuthorRetryAfter = mutableMapOf<Long, Long>()
    private var visibleAuthorUids: Set<Long> = emptySet()
    private val accountSettingsReady = CompletableDeferred<Unit>()
    private var authorScanJob: Job? = null
    private var authorScanGeneration = 0
    private var unfilteredPosition: ReadingPosition? = null
    private var preferredActiveNestedMode: NestedReplyMode = NestedReplyMode.GROUPED
    private var quotePeekJob: Job? = null
    private var conversationRootJob: Job? = null
    private var conversationScanJob: Job? = null
    private var conversationScanGeneration = 0
    private var lastReportedTailFloor = 0

    /** Where the reader is *now*, reported by the screen as it scrolls. See [recordReadingPosition]. */
    private val readingPosition = MutableStateFlow<ReadingPosition?>(null)

    init {
        settings
            .map { Triple(it.postReplyStyle, it.replyActionsSpread, it.nestedReplyMode) }
            .distinctUntilChanged()
            .onEach { (replyStyle, replyActionsSpread, nestedReplyMode) ->
                if (nestedReplyMode != NestedReplyMode.OFF) {
                    preferredActiveNestedMode = nestedReplyMode
                }
                updateState {
                    it.copy(
                        postReplyStyle = replyStyle,
                        replyActionsSpread = replyActionsSpread,
                        nestedReplyMode = nestedReplyMode,
                    )
                }
            }.launchIn(viewModelScope)
        settings
            .map { it.showAuthorAccountInfo }
            .distinctUntilChanged()
            .onEach { showAuthorAccountInfo ->
                updateState { it.copy(showAuthorAccountInfo = showAuthorAccountInfo) }
                accountSettingsReady.complete(Unit)
                if (showAuthorAccountInfo) {
                    loadAuthorProfileIfNeeded(sourceState.value.body?.authorUid)
                    loadVisibleAuthors(visibleAuthorUids)
                } else {
                    if (authorProfileJob?.isActive == true) fetchedAuthorUid = null
                    authorProfileJob?.cancel()
                    authorProfileJob = null
                    cancelReplyAuthorLookups()
                    updateState { it.copy(isLoadingAuthorInfo = false, loadingAuthorUids = emptySet()) }
                }
            }.launchIn(viewModelScope)
        // Reconcile session provenance before collecting Room. A restored detail destination can be
        // the first entry composed after process death, so relying on the list ViewModel to do this
        // would allow an authenticated snapshot to flash on a signed-out cold start.
        viewModelScope.launch {
            // Respect a saved opt-out before the first cached thread could trigger a lookup.
            accountSettingsReady.await()
            repository.prepareSession(session.value, initial = true)
            // Asked here, and before the collection below, because that collection marks the thread
            // read and moves the very baseline this compares against. Read afterwards it would
            // answer "no new replies" for the thread whose badge the reader had just tapped.
            openThread(seenReplies = repository.seenRepliesIfUnread(postId))
            // Room's snapshot conversion, floor comparisons and reading order all run upstream.
            // Keep emissions in order without queuing a backlog of whole threads during a scan.
            val snapshots = repository.thread(postId)
                .distinctUntilChanged()
                .map { thread -> thread?.let { PreparedThread(it, sourceState.value) } }
                .buffer(0)
                .flowOn(dispatchers.default)
            snapshots.collect { prepared ->
                if (prepared == null) {
                    authorScanGeneration++
                    authorScanJob?.cancel()
                    conversationScanGeneration++
                    conversationScanJob?.cancel()
                    lastReportedTailFloor = 0
                    conversationRootJob?.cancel()
                    quotePeekJob?.cancel()
                    replyCountJob?.cancel()
                    // Logout deletes the Room row while this Navigation 3 entry can remain alive in a
                    // background tab. Clear the mirrored UI state as well or the composable would keep
                    // rendering the last authenticated snapshot after its owner was removed.
                    //
                    // Everything cleared here is *content*, and [pendingScroll] deliberately is not:
                    // null is also what a thread nobody has cached looks like, which is what every
                    // thread opened from a notification looks like for the length of its first fetch.
                    // Clearing the floor here threw away the one thing that read was opened for,
                    // before the floors it named could possibly have arrived.
                    fetchedAuthorUid = null
                    authorProfileJob?.cancel()
                    cancelReplyAuthorLookups()
                    replyAuthorRetryAfter.clear()
                    updateState {
                        it.copy(
                            title = preview?.title.orEmpty(),
                            body = null,
                            reports = emptyMap(),
                            comments = emptyList(),
                            commentPages = emptyList(),
                            firstLoadedPage = 1,
                            lastLoadedPage = 1,
                            totalPages = 1,
                            hasNextPage = false,
                            collected = null,
                            collectionCount = null,
                            isAwarded = preview?.isAwarded == true,
                            authorLevel = null,
                            authorJoinedDays = null,
                            replyAuthors = emptyMap(),
                            isLoadingAuthorInfo = false,
                            loadingAuthorUids = emptySet(),
                            onlyAuthor = false,
                            isScanningAuthor = false,
                            authorScanError = null,
                            replyCount = preview?.replyCount,
                            lastFloor = preview?.replyCount,
                            quotePeek = null,
                            conversationSheet = null,
                            returnOrigin = null,
                            peekedFloors = emptyMap(),
                            retainedTreeBranches = emptySet(),
                            scannedConversationPages = emptySet(),
                            collapsedTreeFloors = emptySet(),
                            nestedSecurityCheck = null,
                        )
                    }
                    return@collect
                }

                replyAuthorRetryAfter.keys.retainAll(prepared.replyUids)
                readingViews = prepared.readingViews
                updateState(prepared::mergeInto)
                loadAuthorProfileIfNeeded(prepared.thread.body?.authorUid)

                // "Read" means content actually reached the screen — which is exactly this emission,
                // and the only signal that covers all the ways it can happen: a fresh fetch, a cache
                // hit that skipped the network, or a cached thread read in aeroplane mode.
                //
                // Marking read on *opening* instead looked equivalent and was not: opening an
                // uncached post offline shows nothing but an error, and the thread still ended up
                // dimmed in the list as though it had been read.
                if (!sourceState.value.onlyAuthor) {
                    repository.markThreadRead(postId, prepared.loadedFloor)
                }
                // Reading the last page is being told about every reply on it, so a followed thread
                // must not announce those replies later. Only the last page: floor #10 on page 1 of
                // forty says nothing about how many replies the thread has.
                if (!sourceState.value.onlyAuthor) {
                    prepared.lastFloor?.let { floor ->
                        lastReportedTailFloor = maxOf(lastReportedTailFloor, floor)
                        trackedThreads?.advance(postId, floor)
                    }
                }
            }
        }

        trackedThreads
            ?.isTracked(postId)
            ?.onEach { tracked -> updateState { it.copy(tracked = tracked) } }
            ?.launchIn(viewModelScope)

        showBlockedContent
            .onEach { show -> updateState { it.copy(showBlockedContent = show) } }
            .launchIn(viewModelScope)

        session
            .onEach { sessionState ->
                updateState { it.copy(isSignedIn = sessionState.isSignedIn, pinConfirmation = null) }
            }
            .launchIn(viewModelScope)

        var previousSession = session.value
        // Coming back from the WebView signed in, or with a challenge cleared, is the one case where a
        // thread that was "fresh" a second ago is worth re-fetching: a locked thread has content now.
        // `drop(1)` skips the cookies we started with — a cold start is not a session change.
        session
            .distinctUntilChangedBy { it.generation }
            .drop(1)
            .onEach { sessionState ->
                repository.prepareSession(sessionState, initial = false)
                val resume = challengedRead
                if (resume == null) {
                    refresh()
                } else if (sessionState.hasClearance && sessionState.clearanceGeneration > previousSession.generation) {
                    resume()
                } else if (sessionState.isSignedIn != previousSession.isSignedIn) {
                    refresh()
                }
                previousSession = sessionState
                loadAuthorProfileIfNeeded(sourceState.value.body?.authorUid)
            }.launchIn(viewModelScope)

        // The stored place is read *before* this read starts writing over it, and then held for the
        // whole visit. That ordering is the feature: the thread opens at its top, so the first thing
        // this read would record is page 1, and a resume offer recomputed from the store would be
        // gone by the time the reader could reach for it.
        viewModelScope.launch {
            val resume = readingPositions.readingPosition(postId)
            updateState { it.copy(resumePosition = resume) }
            readingPosition
                .filterNotNull()
                .distinctUntilChanged()
                // Scrolling past a floor moves the position; writing every one of them would put a
                // database write on each frame of a fling. The reader only has to stop somewhere.
                .debounce(POSITION_WRITE_DELAY_MILLIS)
                .collect { position -> readingPositions.setReadingPosition(postId, position) }
        }
    }

    private fun cancelReplyAuthorLookups() {
        // Main.immediate cancellation can run a job's finally inline. Detach all owners before
        // cancelling so completion cannot remove an entry while this map is being iterated.
        val jobs = replyAuthorJobs.values.toList()
        replyAuthorJobs.clear()
        jobs.forEach { it.cancel() }
    }

    private fun loadAuthorProfileIfNeeded(uid: Long?) {
        if (!accountSettingsReady.isCompleted || !sourceState.value.showAuthorAccountInfo) return
        val repo = profiles ?: return
        if (uid == null || uid <= 0 || uid == fetchedAuthorUid) return
        fetchedAuthorUid = uid
        authorProfileJob?.cancel()
        updateState { it.copy(isLoadingAuthorInfo = true) }
        authorProfileJob =
            viewModelScope.launch(start = CoroutineStart.LAZY) {
                try {
                    runCatchingExceptCancellation { repo.authorInfo(uid) }
                        .onSuccess { profile ->
                            if (profile == null) {
                                fetchedAuthorUid = null
                                return@onSuccess
                            }
                            updateState {
                                it.copy(
                                    authorLevel = profile.level,
                                    authorJoinedDays = joinedDays(profile.createdAt, clock.nowMillis()),
                                )
                            }
                        }.onFailure {
                            fetchedAuthorUid = null
                        }
                } finally {
                    if (authorProfileJob === currentCoroutineContext().job) {
                        updateState { it.copy(isLoadingAuthorInfo = false) }
                    }
                }
            }
        authorProfileJob?.start()
    }

    /** Called after scrolling settles; lazy precomposition is deliberately not a reason to fetch. */
    fun loadVisibleAuthors(uids: Set<Long>) {
        visibleAuthorUids = uids
        if (!accountSettingsReady.isCompleted || !sourceState.value.showAuthorAccountInfo) return
        val repo = profiles ?: return
        val authors = uiState.value.readingIndex?.authorUids.orEmpty()
        val visible = uids.filterTo(mutableSetOf()) { it > 0 && it in authors }
        (replyAuthorJobs.keys - visible).forEach { uid -> replyAuthorJobs.remove(uid)?.cancel() }
        updateState { it.copy(loadingAuthorUids = it.loadingAuthorUids.intersect(visible)) }
        visible.forEach { uid ->
            if (sourceState.value.replyAuthors.containsKey(uid) || replyAuthorJobs[uid]?.isActive == true) return@forEach
            if (clock.nowMillis() < (replyAuthorRetryAfter[uid] ?: Long.MIN_VALUE)) return@forEach
            updateState { it.copy(loadingAuthorUids = it.loadingAuthorUids + uid) }
            replyAuthorJobs[uid] = viewModelScope.launch(start = CoroutineStart.LAZY) {
                try {
                    val info = runCatchingExceptCancellation { repo.authorInfo(uid) }.getOrNull()
                    if (info == null) {
                        replyAuthorRetryAfter[uid] = clock.nowMillis() + AUTHOR_RETRY_MILLIS
                    } else if (uid in uiState.value.readingIndex?.authorUids.orEmpty()) {
                        replyAuthorRetryAfter.remove(uid)
                        updateState { state ->
                            val authors = state.replyAuthors.toMutableMap()
                            authors.remove(uid)
                            authors[uid] = ReplyAuthorInfo(info.level, joinedDays(info.createdAt, clock.nowMillis()))
                            while (authors.size > MAX_REPLY_AUTHORS) authors.remove(authors.keys.first())
                            state.copy(replyAuthors = authors)
                        }
                    }
                    while (replyAuthorRetryAfter.size > MAX_REPLY_AUTHORS) replyAuthorRetryAfter.remove(replyAuthorRetryAfter.keys.first())
                } finally {
                    if (replyAuthorJobs[uid] === currentCoroutineContext().job) {
                        replyAuthorJobs.remove(uid)
                        updateState { it.copy(loadingAuthorUids = it.loadingAuthorUids - uid) }
                    }
                }
            }
            replyAuthorJobs[uid]?.start()
        }
    }

    /** The reader needs this even when history, collections or an external link supplied no preview. */
    fun loadReplyCount() {
        val state = sourceState.value
        if (!state.hasContent || state.knowsLastFloor || replyCountJob?.isActive == true) return
        val pages = state.totalPages
        replyCountJob = viewModelScope.launch {
            val count = runCatchingExceptCancellation {
                withContext(dispatchers.default) { repository.threadReplyCount(postId) }
            }.getOrNull() ?: return@launch
            updateState { current ->
                if (current.hasContent && current.totalPages == pages && !current.knowsLastFloor) {
                    current.copy(replyCount = count, lastFloor = count)
                } else {
                    current
                }
            }
        }
    }

    /**
     * Decides where this read starts and whether it begins with a request.
     *
     * @param seenReplies how many replies the last read accounted for, when the feed says more have
     *   arrived since — see [PostRepository.seenRepliesIfUnread]. It overrides the cache window: the
     *   badge the reader tapped names content the cached copy provably does not have.
     */
    private suspend fun openThread(seenReplies: Int?) {
        val hasUnreadReplies = seenReplies != null
        // Zero seen is a thread opened before any reply existed: every floor is new, so there is no
        // line to draw between old and new, and the top is already where they start.
        val firstNewFloor = seenReplies?.takeIf { it > 0 }?.plus(1)
        updateState { it.copy(firstNewFloor = firstNewFloor) }
        // Opening on a notification's floor, or on the page a `/post-703863-4` link named, starts
        // the thread there. Page 1 is only the default, not where every read begins — and a thread
        // the reader has been through before opens where they have not, unless something named a
        // place of its own.
        val named = initialFloor != null || initialPage != null
        val floor = initialFloor ?: firstNewFloor?.takeIf { !named }?.let { "#$it" }
        val start = startPage(floor)
        if (floor != null || start > 1) {
            updateState { it.copy(pendingScroll = PendingScroll(start, floor)) }
        }
        // Even a fresh page can predate the reply named by a notification. Refresh once when that
        // floor is missing; collection must not keep retrying a reply that may have been deleted.
        val cached = repository.cachedPages(postId)
        if (
            cached == null ||
            start !in cached ||
            hasUnreadReplies ||
            !repository.isThreadFresh(postId) ||
            !isFloorCached(floor)
        ) {
            load(page = start, replacesWindow = true, scrollTo = sourceState.value.pendingScroll)
        }
    }

    private suspend fun isFloorCached(floor: String?): Boolean {
        val number = NodeSeekSite.parseFloorNumber(floor) ?: return true
        return withContext(dispatchers.default) {
            val thread = repository.thread(postId).first() ?: return@withContext false
            NodeSeekSite.parseFloorNumber(thread.body?.floor) == number ||
                thread.comments.any { NodeSeekSite.parseFloorNumber(it.floor) == number }
        }
    }

    /** Where this thread opens: the floor's page, the link's page, or the top. */
    private fun startPage(floor: String? = initialFloor): Int =
        NodeSeekSite
            .parseFloorNumber(floor)
            ?.let(NodeSeekSite::pageOfFloor)
            ?: initialPage?.coerceAtLeast(1)
            ?: 1

    fun refresh() {
        if (pinRefreshRequired) {
            load(page = 1, replacesWindow = true, scrollTo = PendingScroll(1))
        } else if (sourceState.value.onlyAuthor) {
            scanAuthorPages(refresh = true)
        } else {
            load(page = sourceState.value.firstLoadedPage, replacesWindow = true)
        }
    }

    /** Filtering is a projection of Room, including pages fetched by the cancellable scan. */
    fun toggleOnlyAuthor() {
        if (sourceState.value.onlyAuthor) {
            leaveAuthorFilter()
            val position = unfilteredPosition ?: ReadingPosition(1, null)
            updateState { it.copy(pendingScroll = PendingScroll(position.page, position.floor)) }
        } else {
            unfilteredPosition = readingPosition.value ?: ReadingPosition(sourceState.value.firstLoadedPage, null)
            loadJob?.cancel()
            updateState {
                it.copy(
                    onlyAuthor = true,
                    isLoading = false,
                    isAppending = false,
                    isPrepending = false,
                    isRefreshingTail = false,
                    pendingScroll = PendingScroll(1),
                )
            }
            scanAuthorPages(refresh = false)
        }
    }

    private fun leaveAuthorFilter() {
        authorScanGeneration++
        authorScanJob?.cancel()
        updateState { it.copy(onlyAuthor = false, isScanningAuthor = false, authorScanError = null, isRefreshing = false) }
    }

    private fun scanAuthorPages(refresh: Boolean) {
        val generation = ++authorScanGeneration
        authorScanJob?.cancel()
        updateState { it.copy(isScanningAuthor = true, authorScanError = null) }
        authorScanJob = viewModelScope.launch {
            runCatchingExceptCancellation {
                val cached = repository.cachedPages(postId) ?: (1..1)
                var first = cached.first
                var last = cached.last
                var total = sourceState.value.totalPages
                updateState { it.copy(authorScanChecked = last - first + 1, authorScanTotal = total) }
                suspend fun fetch(page: Int) {
                    total = repository.extendThread(postId, page)
                    first = minOf(first, page)
                    last = maxOf(last, page)
                    updateState { it.copy(authorScanChecked = last - first + 1, authorScanTotal = total) }
                }
                // Extend adjacent pages so the normal reading window and reaction updates keep one source of truth.
                if (refresh) for (page in cached) fetch(page)
                while (first > 1) fetch(first - 1)
                while (last < total) fetch(last + 1)
                val published = sourceState.value
                if (refresh || published.firstLoadedPage != first || published.lastLoadedPage != last) awaitPublishedThread()
            }.onFailure { error ->
                if (generation == authorScanGeneration) updateState { it.copy(authorScanError = error.toSiteError()) }
            }
            if (generation == authorScanGeneration) updateState { it.copy(isScanningAuthor = false, isRefreshing = false) }
        }
    }

    fun pullRefresh() {
        updateState { it.copy(isRefreshing = true) }
        refreshPage(sourceState.value.firstLoadedPage)
    }

    /** A pull refreshes the start of the window; the menu refreshes the page on screen. */
    fun refreshPage(page: Int) {
        val state = uiState.value
        if (pinRefreshRequired || state.onlyAuthor) return refresh()
        val targetPage = page.coerceAtLeast(1)

        // Room replaces the window with the target page. Keep its cross-page replies in the
        // conversation cache until their source pages arrive, including replies from a prior refresh.
        val treeBranches = mutableSetOf<Pair<Int, Int>>()
        val replies = buildMap {
            if (state.nestedReplyMode == NestedReplyMode.OFF) return@buildMap
            val reading = state.readingIndex ?: return@buildMap
            val graph = reading.nestedGraph
            for ((root, children) in graph.childrenByRootFloor) {
                val targetConversation = graph.floorContentByNumber.getValue(root).page == targetPage
                for (child in children) {
                    if (child.sourcePage == targetPage) continue
                    // A peek can move the conversation root outside the window. The slot still
                    // points to the on-screen root, including through a collapsed ancestor.
                    val treeRoot = reading.floorPositions[child.floorNumber]
                        ?.let(graph::treeRowAt)
                        ?.rootFloor
                        ?.takeIf { graph.floorContentByNumber.getValue(it).page == targetPage }
                    if (!targetConversation && treeRoot == null) continue
                    put(child.floorNumber, PeekedFloor(child.comment, child.sourcePage))
                    if (treeRoot != null) treeBranches += treeRoot to child.sourcePage
                }
            }
        }
        if (replies.isNotEmpty()) {
            updateState {
                it.copy(
                    peekedFloors = it.peekedFloors + replies,
                    retainedTreeBranches = it.retainedTreeBranches + treeBranches,
                )
            }
        }
        load(
            page = targetPage,
            replacesWindow = true,
            nestedPages = replies.values.mapTo(mutableSetOf()) { it.page },
            treeBranches = treeBranches,
        )
    }

    // Keep paging responsive on long threads. A new load cancels this work along with its parent loadJob.
    private suspend fun refreshNestedPages(pages: Set<Int>) {
        runCatchingExceptCancellation {
            for (page in pages) {
                val detail = withContext(dispatchers.default) {
                    repository.peekThreadPage(postId, page)
                } ?: throw SiteException(SiteError.Unknown)
                if (!sourceState.value.hasContent) return
                updateState { state ->
                    state.copy(
                        peekedFloors = mergePeekedPage(state.peekedFloors, detail, page),
                        scannedConversationPages = state.scannedConversationPages + page,
                    )
                }
            }
        }.onFailure { error ->
            // A failed preview leaves the cached replies in place, not a failed page to retry.
            val check = error.toSiteError() as? SiteError.SecurityCheck ?: return@onFailure
            updateState { it.copy(nestedSecurityCheck = check) }
        }
    }

    /**
     * Comments are paginated on the site but read as one thread on a phone, so the next page is
     * appended to the same list rather than replacing it. The append itself happens in the database.
     */
    fun loadNextPage() {
        val state = sourceState.value
        if (state.onlyAuthor) return
        if (state.isLoading || state.isAppending || state.isPrepending || state.isRefreshingTail || !state.hasNextPage) return
        load(page = state.lastLoadedPage + 1, replacesWindow = false)
    }

    /** Joins the preceding page onto this read without replacing the floors already on screen. */
    fun loadPreviousPage() {
        val state = sourceState.value
        if (state.onlyAuthor) return
        if (state.isLoading || state.isAppending || state.isPrepending || state.isRefreshingTail) return
        if (!state.hasContent || state.firstLoadedPage <= 1) return
        load(page = state.firstLoadedPage - 1, replacesWindow = false)
    }

    /**
     * Re-reads the last loaded page, for the pull past the end of a thread that has no next page.
     *
     * Where [loadNextPage] stops, this takes over: the floors posted since the page was fetched are
     * on that same page until it fills, so the gesture that used to do nothing at the foot of a
     * thread now brings them in. Stored as an extend rather than a refresh so the pages above it
     * survive — the reader is at the bottom of a scroll they built by reading, and replacing the
     * window would pull it out from under them. If the new replies started a page of their own, the
     * refetched last page says so and the ordinary append picks it up from there.
     */
    fun refreshTail() {
        val state = sourceState.value
        if (state.onlyAuthor) return
        if (state.isLoading || state.isAppending || state.isPrepending || state.isRefreshingTail) return
        if (state.hasNextPage || !state.hasContent) return
        updateState { it.copy(isRefreshingTail = true) }
        load(page = state.lastLoadedPage, replacesWindow = false, tail = true)
    }

    /**
     * Brings [page] onto the screen, fetching it when it is not one of the loaded ones.
     *
     * The site serves any page directly, so a jump is one request: page 12 is fetched as page 12 and
     * becomes what the screen shows. It used to be reached by fetching pages 2 through 12 in turn, to
     * keep the loaded pages a prefix of the thread — which on a long thread meant dozens of requests
     * and, in practice, a control that never arrived anywhere it had not already been.
     *
     * Only the pages either side of the loaded slice extend it. Those are the ones a reader reaches
     * by continuing to read, and joining them on keeps the thread one uninterrupted scroll.
     */
    fun loadPage(page: Int) = bringIntoView(page, floor = null)

    /**
     * Opens [url] on this screen when it links to this same thread, and says whether it did.
     *
     * A link back to the thread being read — most often the author's signature pointing at their own
     * post — used to push a second copy of this destination onto the stack. The copy looked exactly
     * like the screen under it, so the tap seemed to do nothing, and Back then took one press per
     * tap before anything changed. Answered here instead as the jump the link asks for: the floor or page it
     * names, which for a bare `/post-<id>-1` is the top of the thread.
     */
    fun openLinkInPlace(url: String): Boolean {
        val route = NodeSeekSite.parseInternalRoute(url) as? NodeSeekSite.InternalRoute.Post ?: return false
        if (route.postId != postId) return false
        val floor = route.floor
        if (floor != null) {
            jumpToFloor(floor)
        } else {
            if (sourceState.value.onlyAuthor) leaveAuthorFilter()
            loadPage(route.page)
        }
        return true
    }

    /**
     * Fetches a page next to the loaded ones and leaves the reader exactly where they are.
     *
     * The difference from [loadPage] is the landing, not the fetch: a page adjoining the window is the
     * rest of this read rather than a place to be put down at, so the screen scrolls into the new
     * floors itself instead of being snapped onto them the moment they arrive. Refuses anything that
     * does not adjoin — a real jump has to go through [loadPage], which is allowed to replace the
     * window.
     */
    fun extendToPage(page: Int) {
        val state = sourceState.value
        if (state.onlyAuthor) return
        if (state.isLoading || state.isAppending || state.isPrepending || state.isRefreshingTail) return
        if (page !in 1..state.totalPages) return
        if (page != state.lastLoadedPage + 1 && page != state.firstLoadedPage - 1) return
        load(page = page, replacesWindow = false)
    }

    /**
     * Scrolls to [floor], loading the page it lives on when it is not on screen.
     *
     * The site names a floor without saying where it is — a notification carries `floor_id`, a quote
     * reference an `#4` anchor — so the page is computed from the floor number.
     */
    fun jumpToFloor(floor: String) {
        val number = NodeSeekSite.parseFloorNumber(floor) ?: return
        if (sourceState.value.onlyAuthor) leaveAuthorFilter()
        expandTreeAncestorsOf(number)
        val page = NodeSeekSite.pageOfFloor(number)
        val state = sourceState.value
        if (page in state.firstLoadedPage..state.lastLoadedPage) {
            val hasFloor = if (number == 0) state.body != null else state.comments.indices.any { state.matchesFloor(it, number) }
            if (!hasFloor) {
                load(page, replacesWindow = false, scrollTo = PendingScroll(page, floor), tail = page == state.lastLoadedPage)
                return
            }
        }
        bringIntoView(page, floor = floor)
    }

    /**
     * Shows the floor a just-published reply landed on.
     *
     * Not [jumpToFloor], for one reason: the floor is seconds old, so the page it lives on — almost
     * always the loaded window's own tail — is stale by exactly that reply, and [bringIntoView]
     * would see the page as already loaded and scroll into a copy the floor is not in. The page is
     * re-fetched even when it is on screen, and the scroll rides the fetch so the landing is the new
     * floor itself. Without this the editor closed, the window quietly refreshed its *first* page,
     * and on a multi-page thread nothing on screen showed the reply the reader had just written.
     *
     * A null [floor] is the site declining to name one (`redirectHash` missing or unreadable); the
     * old whole-window refresh is the honest fallback, since a guessed floor would scroll to
     * somebody else's reply.
     */
    fun showPublishedReply(floor: Int?) {
        val current = sourceState.value
        val conversation = current.conversationSheet
        if (conversation != null) {
            val page = floor?.let(NodeSeekSite::pageOfFloor) ?: current.totalPages
            updateState { it.copy(conversationSheet = conversation.copy(publishedFloor = floor)) }
            // Refresh in place without issuing a scroll to the thread underneath. A distant page
            // belongs to the conversation scan, not to the contiguous reading window in Room.
            if (page in current.firstLoadedPage..current.lastLoadedPage + 1) {
                load(page, replacesWindow = false, tail = true)
                return
            }
            fetchConversationPages(refreshPage = page)
            return
        }
        if (sourceState.value.onlyAuthor) leaveAuthorFilter()
        if (floor == null) {
            refresh()
            return
        }
        expandTreeAncestorsOf(floor)
        val state = sourceState.value
        val page = NodeSeekSite.pageOfFloor(floor)
        val scroll = PendingScroll(page, "#$floor")
        when {
            // The reply's page is the loaded tail: re-read it in place, keeping the pages above —
            // the reader is at the bottom of a scroll they built, same rule as [refreshTail].
            page == state.lastLoadedPage -> load(page = page, replacesWindow = false, scrollTo = scroll, tail = true)

            // The reply started a fresh page just past the window: append it, ordinary reading order.
            page == state.lastLoadedPage + 1 -> load(page = page, replacesWindow = false, scrollTo = scroll)

            // Anywhere else — a window the reader had jumped away from — the reply's page becomes
            // the window, exactly as a jump to it would.
            else -> load(page = page, replacesWindow = true, scrollTo = scroll)
        }
    }

    /** Toggles nested replies on/off for this reading session using the reader's preferred active mode. */
    fun toggleNestedReplies() {
        updateState { state ->
            val next =
                if (state.nestedReplyMode == NestedReplyMode.OFF) {
                    preferredActiveNestedMode
                } else {
                    NestedReplyMode.OFF
                }
            state.copy(nestedReplyMode = next)
        }
    }

    /** Switches the nested reply presentation mode for this reading session. */
    fun setNestedReplyMode(mode: NestedReplyMode) {
        if (mode != NestedReplyMode.OFF) {
            preferredActiveNestedMode = mode
        }
        updateState { state ->
            state.copy(
                nestedReplyMode = mode,
                collapsedTreeFloors = if (mode == NestedReplyMode.TREE) state.collapsedTreeFloors else emptySet(),
            )
        }
    }

    /** Collapses or expands the subtree under [floorNumber] in [NestedReplyMode.TREE]. */
    fun toggleTreeBranchCollapsed(floorNumber: Int) {
        if (floorNumber <= 0) return
        updateState { state ->
            val next =
                if (floorNumber in state.collapsedTreeFloors) {
                    state.collapsedTreeFloors - floorNumber
                } else {
                    state.collapsedTreeFloors + floorNumber
                }
            state.copy(collapsedTreeFloors = next)
        }
    }

    /** Uncollapses any ancestor branches hiding [floorNumber] so a floor jump lands directly on it. */
    fun expandTreeAncestorsOf(floorNumber: Int) {
        if (floorNumber <= 0) return
        val current = uiState.value
        if (current.nestedReplyMode != NestedReplyMode.TREE || current.collapsedTreeFloors.isEmpty()) return
        val ancestors = current.readingIndex?.nestedGraph?.ancestorFloorsOf(floorNumber).orEmpty()
        if (ancestors.none { it in current.collapsedTreeFloors }) return
        updateState { state ->
            state.copy(collapsedTreeFloors = state.collapsedTreeFloors - ancestors.toSet())
        }
    }

    /**
     * Opens the in-place quote preview card for [ref] without disturbing the active reading window.
     *
     * Floors already present in the loaded thread or peek cache display immediately; unloaded pages
     * are fetched out-of-band via [PostRepository.peekThreadPage].
     */
    fun peekQuoteRef(
        ref: InlineNode.QuoteRef,
        originPage: Int,
        originFloor: String?,
    ) {
        if (!isSamePostQuoteRef(ref, postId)) return
        val number = NodeSeekSite.parseFloorNumber(ref.floor) ?: return
        val targetPage = if (number == 0) 1 else NodeSeekSite.pageOfFloor(number)
        quotePeekJob?.cancel()

        val existing = resolveKnownFloor(number)
        if (existing != null) {
            updateState {
                it.copy(
                    quotePeek =
                    QuotePeekState(
                        ref = ref,
                        floorNumber = number,
                        targetPage = targetPage,
                        content = existing,
                        isLoading = false,
                        error = null,
                        originPage = originPage,
                        originFloor = originFloor,
                    ),
                )
            }
            return
        }

        updateState {
            it.copy(
                quotePeek =
                QuotePeekState(
                    ref = ref,
                    floorNumber = number,
                    targetPage = targetPage,
                    content = null,
                    isLoading = true,
                    error = null,
                    originPage = originPage,
                    originFloor = originFloor,
                ),
            )
        }
        quotePeekJob = viewModelScope.launch {
            runCatchingExceptCancellation {
                withContext(dispatchers.default) { repository.peekThreadPage(postId, targetPage) }
            }.onSuccess { detail ->
                if (detail == null) {
                    updateState { state ->
                        val current = state.quotePeek?.takeIf { it.floorNumber == number } ?: return@updateState state
                        state.copy(quotePeek = current.copy(isLoading = false, error = SiteError.Unknown))
                    }
                    return@onSuccess
                }
                val merged = mergePeekedPage(sourceState.value.peekedFloors, detail, targetPage)
                val resolved =
                    if (number == 0) {
                        detail.body
                    } else {
                        detail.comments.firstOrNull { comment ->
                            NodeSeekSite.parseFloorNumber(comment.floor) == number && !isPageOneCrossPageHot(comment, targetPage)
                        } ?: merged[number]?.content
                    }
                updateState { state ->
                    val current = state.quotePeek?.takeIf { it.floorNumber == number }
                    state.copy(
                        peekedFloors = merged,
                        quotePeek = current?.copy(content = resolved, isLoading = false, error = null) ?: state.quotePeek,
                    )
                }
            }.onFailure { throwable ->
                updateState { state ->
                    val current = state.quotePeek?.takeIf { it.floorNumber == number } ?: return@updateState state
                    state.copy(quotePeek = current.copy(isLoading = false, error = throwable.toSiteError()))
                }
            }
        }
    }

    fun retryQuotePeek() {
        val peek = sourceState.value.quotePeek ?: return
        peekQuoteRef(peek.ref, peek.originPage, peek.originFloor)
    }

    fun dismissQuotePeek() {
        quotePeekJob?.cancel()
        updateState { it.copy(quotePeek = null) }
    }

    /** Jumps to the peeked floor and parks a one-tap return pill back to where the reader tapped. */
    fun jumpFromQuotePeek() {
        val peek = sourceState.value.quotePeek ?: return
        quotePeekJob?.cancel()
        val origin =
            ReturnOrigin(peek.originPage, peek.originFloor)
                .takeUnless { it.floorNumber == peek.floorNumber }
        updateState { it.copy(quotePeek = null, returnOrigin = origin ?: it.returnOrigin) }
        jumpToFloor(peek.ref.floor)
    }

    /** Opens the full conversation sheet anchored on [floorNumber]'s root floor. */
    fun openConversation(
        floorNumber: Int,
        highlightFloor: Int? = null,
    ) {
        if (floorNumber <= 0) return
        val graph = uiState.value.readingIndex?.nestedGraph
        val rootFloor = graph?.rootOf(floorNumber) ?: floorNumber
        val effectiveHighlight = highlightFloor ?: floorNumber.takeIf { it != rootFloor }
        quotePeekJob?.cancel()
        conversationRootJob?.cancel()

        val rootLoaded = resolveKnownFloor(rootFloor) != null
        updateState {
            it.copy(
                quotePeek = null,
                conversationSheet =
                ConversationSheetState(
                    rootFloor = rootFloor,
                    highlightFloor = effectiveHighlight,
                    isLoadingRoot = !rootLoaded,
                ),
            )
        }
        if (!rootLoaded) {
            val page = NodeSeekSite.pageOfFloor(rootFloor)
            conversationRootJob = viewModelScope.launch {
                runCatchingExceptCancellation {
                    withContext(dispatchers.default) { repository.peekThreadPage(postId, page) }
                }.onSuccess { detail ->
                    if (detail == null) {
                        updateState { state ->
                            val sheet = state.conversationSheet?.takeIf { it.rootFloor == rootFloor } ?: return@updateState state
                            state.copy(conversationSheet = sheet.copy(isLoadingRoot = false, rootError = SiteError.Unknown))
                        }
                        return@onSuccess
                    }
                    val merged = mergePeekedPage(sourceState.value.peekedFloors, detail, page)
                    updateState { state ->
                        val sheet = state.conversationSheet?.takeIf { it.rootFloor == rootFloor }
                        state.copy(
                            peekedFloors = merged,
                            conversationSheet = sheet?.copy(isLoadingRoot = false, rootError = null) ?: state.conversationSheet,
                        )
                    }
                }.onFailure { throwable ->
                    updateState { state ->
                        val sheet = state.conversationSheet?.takeIf { it.rootFloor == rootFloor } ?: return@updateState state
                        state.copy(conversationSheet = sheet.copy(isLoadingRoot = false, rootError = throwable.toSiteError()))
                    }
                }
            }
        }
    }

    fun closeConversation() {
        conversationRootJob?.cancel()
        conversationScanGeneration++
        conversationScanJob?.cancel()
        updateState { it.copy(conversationSheet = null) }
    }

    /**
     * Scans remaining thread pages out-of-band via [PostRepository.peekThreadPage] so cross-page
     * replies join the open conversation sheet without writing unread pages into Room or advancing
     * read / tracked-thread baselines.
     */
    fun scanConversationPages() = fetchConversationPages(refreshPage = null)

    private fun fetchConversationPages(refreshPage: Int?) {
        val sheet = sourceState.value.conversationSheet ?: return
        if (sheet.isScanningAllPages && refreshPage == null) return
        val generation = ++conversationScanGeneration
        conversationScanJob?.cancel()
        val initialState = sourceState.value
        val loadedPages = (initialState.firstLoadedPage..initialState.lastLoadedPage).toSet()
        val alreadyCovered = (loadedPages + initialState.scannedConversationPages).toMutableSet()
        if (refreshPage != null) alreadyCovered.remove(refreshPage)
        var total = maxOf(initialState.totalPages, alreadyCovered.maxOrNull() ?: 1, refreshPage ?: 1)
        updateState { state ->
            state.copy(
                conversationSheet = state.conversationSheet?.copy(
                    isScanningAllPages = true,
                    scanError = null,
                    scanChecked = alreadyCovered.count { it in 1..total },
                    scanTotal = total,
                ),
            )
        }
        conversationScanJob = viewModelScope.launch {
            runCatchingExceptCancellation {
                suspend fun fetchPage(page: Int) {
                    val detail =
                        withContext(dispatchers.default) {
                            repository.peekThreadPage(postId, page)
                        } ?: throw SiteException(SiteError.Unknown)
                    total = maxOf(total, detail.totalPages)
                    alreadyCovered += page
                    updateState { state ->
                        val merged = mergePeekedPage(state.peekedFloors, detail, page)
                        state.copy(
                            peekedFloors = merged,
                            scannedConversationPages = state.scannedConversationPages + page,
                            conversationSheet = state.conversationSheet?.copy(
                                scanChecked = alreadyCovered.count { it in 1..total },
                                scanTotal = total,
                            ),
                        )
                    }
                }
                if (refreshPage != null) fetchPage(refreshPage)
                if (refreshPage == null || sheet.isScanningAllPages) {
                    var page = 1
                    while (page <= total) {
                        if (page !in alreadyCovered) fetchPage(page)
                        page++
                    }
                }
            }.onFailure { error ->
                if (generation == conversationScanGeneration) {
                    updateState { state ->
                        state.copy(
                            conversationSheet = state.conversationSheet?.copy(
                                isScanningAllPages = false,
                                scanError = error.toSiteError(),
                            ),
                        )
                    }
                }
            }
            if (generation == conversationScanGeneration) {
                updateState { state ->
                    state.copy(
                        conversationSheet = state.conversationSheet?.copy(isScanningAllPages = false),
                    )
                }
            }
        }
    }

    /** Closes the conversation drawer, jumps to [floor], and keeps a return pill to the reader's spot. */
    fun jumpFromConversation(
        floor: String,
        originPage: Int,
        originFloor: String?,
    ) {
        val targetNumber = NodeSeekSite.parseFloorNumber(floor)
        closeConversation()
        val origin =
            ReturnOrigin(originPage, originFloor)
                .takeUnless { targetNumber != null && it.floorNumber == targetNumber }
        if (origin != null) updateState { it.copy(returnOrigin = origin) }
        jumpToFloor(floor)
    }

    /** Returns to the floor the reader jumped away from via Quote Peek or a Conversation Sheet. */
    fun returnToOrigin() {
        val origin = sourceState.value.returnOrigin ?: return
        if (sourceState.value.onlyAuthor) leaveAuthorFilter()
        updateState { it.copy(returnOrigin = null) }
        val lastPage = sourceState.value.totalPages.coerceAtLeast(1)
        if (origin.page > lastPage) {
            bringIntoView(lastPage, floor = null)
        } else {
            bringIntoView(origin.page, origin.floor)
        }
    }

    fun dismissReturnOrigin() {
        updateState { it.copy(returnOrigin = null) }
    }

    private fun resolveKnownFloor(number: Int): PostContent? {
        val state = sourceState.value
        if (number == 0) return state.body
        for (index in state.comments.indices) {
            if (state.isCrossPageHotCopy(index)) continue
            if (NodeSeekSite.parseFloorNumber(state.comments[index].floor) == number) return state.comments[index]
        }
        return state.peekedFloors[number]?.content
    }

    private fun mergePeekedPage(
        existing: Map<Int, PeekedFloor>,
        detail: PostDetail,
        page: Int,
    ): Map<Int, PeekedFloor> {
        val updated = LinkedHashMap(existing)
        // Re-peeking the same page replaces its earlier snapshot so deleted floors do not linger.
        updated.values.removeAll { it.page == page }
        detail.comments.forEach { comment ->
            if (isPageOneCrossPageHot(comment, page)) return@forEach
            val floor = NodeSeekSite.parseFloorNumber(comment.floor) ?: return@forEach
            if (floor > 0) updated[floor] = PeekedFloor(comment, page)
        }
        while (updated.size > MAX_PEEKED_FLOORS) {
            updated.remove(updated.keys.first())
        }
        return updated
    }

    private fun isPageOneCrossPageHot(comment: PostContent, page: Int): Boolean =
        comment.isHot && !comment.isPinned && page == 1 &&
            (NodeSeekSite.parseFloorNumber(comment.floor) ?: 0) > NodeSeekSite.COMMENTS_PER_PAGE

    /**
     * Returns to where this thread was left off, exactly — the floor when one was recorded, the page
     * otherwise. A no-op when nothing was: the control that offers this hides itself in that case.
     */
    fun resumeReading() {
        if (sourceState.value.onlyAuthor) leaveAuthorFilter()
        val state = sourceState.value
        val resume = state.resumePosition ?: return
        val lastPage = state.totalPages.coerceAtLeast(1)
        // A thread can lose pages between visits — floors get deleted and everything after them moves
        // up. The last page is then the closest thing left to where the reader was, and the floor
        // they stopped on is certainly not on it.
        if (resume.page > lastPage) bringIntoView(lastPage, floor = null) else bringIntoView(resume.page, resume.floor)
    }

    /**
     * Reports where the reader is, so the next visit can offer to come back to it.
     *
     * Called freely as the list scrolls; the write behind it is debounced, and an unchanged position
     * costs nothing.
     */
    fun recordReadingPosition(
        page: Int,
        floor: String?,
    ) {
        if (sourceState.value.onlyAuthor) return
        readingPosition.value = ReadingPosition(page, floor)
        val state = sourceState.value
        val reachedFloor = floor?.let(NodeSeekSite::parseFloorNumber) ?: 0
        if (state.hasContent && page >= state.totalPages && state.lastLoadedPage >= state.totalPages && !state.hasNextPage) {
            val loadedFloor = maxOf(lastFloorNumber(state.comments), reachedFloor)
            if (loadedFloor > lastReportedTailFloor) {
                lastReportedTailFloor = loadedFloor
                viewModelScope.launch {
                    repository.markThreadRead(postId, loadedFloor)
                    trackedThreads?.advance(postId, loadedFloor)
                }
            }
        }
    }

    private fun bringIntoView(
        page: Int,
        floor: String?,
    ) {
        val state = sourceState.value
        val target = page.coerceAtLeast(1)
        if (state.onlyAuthor) {
            if (target <= uiState.value.totalPages) updateState { it.copy(pendingScroll = PendingScroll(target, floor)) }
            return
        }
        if (target > state.totalPages) return
        val scroll = PendingScroll(target, floor)
        if (target in state.firstLoadedPage..state.lastLoadedPage) {
            updateState { it.copy(pendingScroll = scroll) }
            return
        }
        // Deliberately *not* guarded on [PostDetailUiState.isAppending]. The page control lives in the
        // bar at the foot of the list, which is exactly where auto-append is running, so refusing a
        // jump mid-append refused most of them — silently, since nothing on screen says why. A jump is
        // the reader overriding the append, and [load] cancels the request it overrides.
        val adjoins = target == state.firstLoadedPage - 1 || target == state.lastLoadedPage + 1
        load(page = target, replacesWindow = !adjoins, scrollTo = scroll)
    }

    /** The screen has scrolled to [PostDetailUiState.pendingScroll]; stop asking it to. */
    fun onScrollHandled() {
        updateState { it.copy(pendingScroll = null) }
    }

    /**
     * Spends one mark on a floor.
     *
     * The new count is never written here: [PostRepository.react] puts it through Room and it arrives
     * by the same observation as every other change to the thread. All this holds is which floor is
     * mid-flight, so the row can show it and a second tap cannot double-spend.
     *
     * The guard against re-reacting is deliberately kept as well as the site's: theirs answers
     * "已经进行过加鸡腿操作" *after* a round trip, and a reader whose first tap was slow should not be
     * able to send a second in the meantime.
     */
    fun react(
        commentId: Long,
        action: ReactionAction,
    ) {
        if (sourceState.value.pendingReaction != null) return
        updateState { it.copy(pendingReaction = PendingReaction(commentId, action), reactionFailure = null) }
        viewModelScope.launch {
            runCatchingExceptCancellation { repository.react(postId, commentId, action) }
                .onSuccess { outcome ->
                    updateState { state ->
                        val updatedPeeked = state.peekedFloors.withReaction(commentId, action, outcome)
                        val updatedPeek = state.quotePeek?.let { peek ->
                            val content = peek.content
                            if (content != null && content.commentId == commentId) {
                                peek.copy(content = content.copy(reactions = content.reactions.applying(action, outcome)))
                            } else {
                                peek
                            }
                        }
                        state.copy(
                            pendingReaction = null,
                            peekedFloors = updatedPeeked,
                            quotePeek = updatedPeek,
                        )
                    }
                }
                .onFailure { throwable ->
                    updateState {
                        it.copy(
                            pendingReaction = null,
                            reactionFailure =
                            ReactionFailure(
                                error = throwable.toSiteError(),
                                // The site's own sentence when it sent one — "鸡腿不足" says more
                                // than any wording of ours could from a status code.
                                detail = (throwable as? SiteException)?.detail,
                            ),
                        )
                    }
                }
        }
    }

    /** The failure has been shown; stop holding it. */
    fun onReactionFailureShown() {
        updateState { it.copy(reactionFailure = null) }
    }

    /** Opening or dismissing a confirmation never sends a paid request. */
    fun requestCommentPin(commentId: Long) {
        val state = uiState.value
        if (!state.isSignedIn || state.pendingCommentPin != null) return
        val comment = state.comments.firstOrNull { it.commentId == commentId && it.canPin } ?: return
        updateState { it.copy(pinConfirmation = CommentPinConfirmation(commentId, !comment.isPinned)) }
    }

    fun dismissCommentPin() {
        updateState { it.copy(pinConfirmation = null) }
    }

    fun confirmCommentPin() {
        val state = uiState.value
        val target = state.pinConfirmation ?: return
        dismissCommentPin()
        if (!state.isSignedIn || state.pendingCommentPin != null) return
        val comment = state.comments.firstOrNull { it.commentId == target.commentId && it.canPin } ?: return
        if (comment.isPinned == target.pinned) return
        loadJob?.cancel()
        leaveAuthorFilter()
        updateState { it.copy(pendingCommentPin = target.commentId, pinFailure = null, pinMessage = null) }
        viewModelScope.launch {
            runCatchingExceptCancellation { repository.setCommentPinned(postId, target.commentId, target.pinned) }
                .onSuccess { accepted ->
                    updateState { it.copy(pinMessage = accepted) }
                    // A failed read must offer a read retry, never another five-leg write.
                    pinRefreshRequired = true
                    leaveAuthorFilter()
                    load(page = 1, replacesWindow = true, scrollTo = PendingScroll(1))
                    loadJob?.join()
                }.onFailure { throwable ->
                    updateState {
                        it.copy(pinFailure = ReactionFailure(throwable.toSiteError(), (throwable as? SiteException)?.detail))
                    }
                }
            updateState { it.copy(pendingCommentPin = null) }
        }
    }

    fun onPinFailureShown() {
        updateState { it.copy(pinFailure = null) }
    }

    fun onPinMessageShown() {
        updateState { it.copy(pinMessage = null) }
    }

    /**
     * Collects the thread, or takes it out of the collection.
     *
     * A no-op while [PostDetailUiState.collected] is null: no fetched page has said which way the
     * toggle points, and sending "add" on a guess would silently un-collect a thread the reader had
     * already saved.
     *
     * Deliberately not optimistic, unlike most toggles. The star's truth lives in Room and arrives by
     * the same observation as the rest of the thread; flipping it locally first means two writers for
     * one value, and the loser is whichever the reader was actually looking at. [collectPending]
     * greys the star for the round trip instead, which says the same thing without lying about it.
     */
    fun toggleCollect() {
        val state = sourceState.value
        val current = state.collected ?: return
        if (state.collectPending) return
        updateState { it.copy(collectPending = true, collectFailure = null) }
        viewModelScope.launch {
            runCatchingExceptCancellation { repository.setCollected(postId, !current) }
                .onSuccess { updateState { it.copy(collectPending = false) } }
                .onFailure { throwable ->
                    updateState {
                        it.copy(
                            collectPending = false,
                            collectFailure =
                            ReactionFailure(
                                error = throwable.toSiteError(),
                                detail = (throwable as? SiteException)?.detail,
                            ),
                        )
                    }
                }
        }
    }

    /**
     * 追踪新回复 / 取消追踪. The count recorded is the thread's last floor when the last page is on
     * screen, and unknown otherwise — the next poll then takes whatever it sees as the baseline.
     */
    fun toggleTrack() {
        val store = trackedThreads ?: return
        val state = sourceState.value
        viewModelScope.launch {
            if (state.tracked == true) {
                store.untrack(postId)
                return@launch
            }
            val complete = state.hasContent && !state.hasNextPage && state.lastLoadedPage >= state.totalPages
            val known = if (complete) lastFloorNumber(state.comments) else null
            val added =
                store.track(
                    postId = postId,
                    title = state.title,
                    commentCount = known,
                    authorName = state.body?.authorName ?: state.preview?.authorName,
                    categoryTitle = state.body?.categoryTitle ?: state.preview?.categoryTitle,
                    categorySlug = state.preview?.categorySlug,
                )
            updateState { it.copy(trackMessage = if (added) TrackMessage.TRACKED else TrackMessage.FULL) }
        }
    }

    fun onTrackMessageShown() {
        updateState { it.copy(trackMessage = null) }
    }

    /** The collection failure has been shown; stop holding it. */
    fun onCollectFailureShown() {
        updateState { it.copy(collectFailure = null) }
    }

    /**
     * Loads today's free 加鸡腿 allowance so the confirmation can say whether this one is free.
     *
     * Called when the reader opens that confirmation, not on entering the thread: it is one request
     * per thread read that only ever changes a sentence, and most reads never open the dialog.
     */
    fun loadFreeChickenLegs() {
        if (sourceState.value.freeChickenLegs != null) return
        viewModelScope.launch {
            val quota = runCatchingExceptCancellation { repository.freeChickenLegs() }.getOrNull()
            updateState { it.copy(freeChickenLegs = quota) }
        }
    }

    /**
     * @param replacesWindow true when [page] becomes the whole of the cached thread — a first read, a
     *   retry, or a jump — and false when it joins the pages already loaded.
     */
    private fun load(
        page: Int,
        replacesWindow: Boolean,
        scrollTo: PendingScroll? = null,
        tail: Boolean = false,
        nestedPages: Set<Int> = emptySet(),
        treeBranches: Set<Pair<Int, Int>> = emptySet(),
    ) {
        loadJob?.cancel()
        challengedRead = null
        val prepending = !replacesWindow && !tail && page < sourceState.value.firstLoadedPage
        // A tail refresh announces itself through its own indicator, the way a pull-to-refresh does,
        // so neither the top progress bar nor the append spinner should claim the same load.
        updateState {
            it.copy(
                isLoading = replacesWindow && !tail,
                isAppending = !replacesWindow && !tail && !prepending,
                isPrepending = prepending,
                error = null,
                nestedSecurityCheck = null,
            )
        }
        loadJob =
            viewModelScope.launch {
                runCatchingExceptCancellation {
                    if (replacesWindow) {
                        repository.refreshThread(postId, page)
                    } else {
                        repository.extendThread(postId, page)
                    }
                    // Let Room take over a previewed page before removing its out-of-band copy.
                    val replacesPreview = !replacesWindow && sourceState.value.peekedFloors.values.any { it.page == page }
                    if (scrollTo != null || nestedPages.isNotEmpty() || replacesPreview) awaitPublishedThread()
                }.onSuccess {
                    val remainingNestedPages = nestedPages.filterTo(mutableSetOf()) { it <= sourceState.value.totalPages }
                    fun keepPage(sourcePage: Int) = sourcePage in remainingNestedPages || (!replacesWindow && sourcePage != page)
                    if (page == 1) pinRefreshRequired = false
                    // Neither content nor the read mark is applied here: both follow from the Room
                    // observation above, so there is exactly one path by which either can happen.
                    updateState {
                        val branches = treeBranches.takeIf { replacesWindow } ?: it.retainedTreeBranches
                        it.copy(
                            isLoading = false,
                            isAppending = false,
                            isPrepending = false,
                            isRefreshing = false,
                            isRefreshingTail = false,
                            peekedFloors = it.peekedFloors.filterValues { floor -> keepPage(floor.page) },
                            retainedTreeBranches = branches.filterTo(mutableSetOf()) { (_, sourcePage) -> keepPage(sourcePage) },
                            scannedConversationPages = if (replacesWindow) emptySet() else it.scannedConversationPages,
                            pendingScroll = scrollTo ?: it.pendingScroll,
                        )
                    }
                    if (remainingNestedPages.isNotEmpty()) refreshNestedPages(remainingNestedPages)
                }.onFailure { throwable ->
                    val error = throwable.toSiteError()
                    if (error is SiteError.Cloudflare) {
                        challengedRead = { load(page, replacesWindow, scrollTo, tail, nestedPages, treeBranches) }
                    }
                    updateState {
                        it.copy(
                            isLoading = false,
                            isAppending = false,
                            isPrepending = false,
                            isRefreshing = false,
                            isRefreshingTail = false,
                            error = error,
                        )
                    }
                }
            }
    }

    // A jump on the same page needs the new replies, not just a matching page number. Follow both
    // flows until they agree: Room can coalesce the write with a reaction and skip its exact snapshot.
    private suspend fun awaitPublishedThread() {
        withContext(dispatchers.default) {
            repository.thread(postId).combine(sourceState) { loaded, state ->
                if (loaded == null) return@combine true
                state.firstLoadedPage == loaded.firstLoadedPage &&
                    state.lastLoadedPage == loaded.lastLoadedPage &&
                    state.totalPages == loaded.totalPages &&
                    state.commentPages == loaded.commentPages &&
                    state.body == loaded.body &&
                    state.comments == loaded.comments
            }.first { it }
        }
    }

    fun postUrl(): String = NodeSeekSite.BASE_URL + NodeSeekSite.postPath(postId, sourceState.value.lastLoadedPage)

    companion object {
        fun factory(
            container: AppContainer,
            postId: Long,
            initialFloor: String? = null,
            initialPage: Int? = null,
            preview: ThreadPreview? = null,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    PostDetailViewModel(
                        postId,
                        container.postRepository,
                        container.sessionRepository.state,
                        initialFloor,
                        initialPage,
                        preview,
                        container.settingsRepository.showBlockedContent,
                        container.readingPositionStore,
                        container.trackedThreadStore,
                        container.profileRepository,
                        container.clock,
                        container.settingsRepository.settings,
                        container.dispatchers,
                    )
                }
            }

        /**
         * How long the reader has to stop scrolling before their place is written.
         *
         * Long enough that a fling through twenty floors is one write rather than twenty, short
         * enough that leaving the thread the moment you stop still records where you stopped.
         */
        private const val POSITION_WRITE_DELAY_MILLIS = 500L
        private const val AUTHOR_RETRY_MILLIS = 60_000L
        private const val MAX_REPLY_AUTHORS = 256
        private const val MAX_PEEKED_FLOORS = 2_000
    }
}

data class PostDetailUiState(
    /** The thread on screen. Zero only in the default state, which is never rendered with content. */
    val postId: Long = 0,
    val title: String = "",
    /**
     * What the list that opened this thread said about it, or null when nothing opened it from a
     * list. Drawn wherever [body] cannot yet — see [io.github.nodyssey.PostDetailKey.preview].
     */
    val preview: ThreadPreview? = null,
    val body: PostContent? = null,
    val comments: List<PostContent> = emptyList(),
    /** The site page each comment came from, index-aligned with [comments]. */
    val commentPages: List<Int> = emptyList(),
    /** The first site page held in [comments] — not always 1, since a jump loads its page alone. */
    val firstLoadedPage: Int = 1,
    /** The last site page held in [comments]. */
    val lastLoadedPage: Int = 1,
    val totalPages: Int = 1,
    val hasNextPage: Boolean = false,
    val isLoading: Boolean = false,
    val isAppending: Boolean = false,
    /** An earlier page is joining the window; announced at the top rather than at the thread's foot. */
    val isPrepending: Boolean = false,
    /** The load is a pull-to-refresh; its own indicator shows it, so no other progress bar should. */
    val isRefreshing: Boolean = false,
    /** The same, for the pull past the foot of a thread that has no next page. See [PostDetailViewModel.refreshTail]. */
    val isRefreshingTail: Boolean = false,
    val isSignedIn: Boolean = false,
    /** 临时显示被屏蔽内容 — draws the blocked floors instead of collapsing them. */
    val showBlockedContent: Boolean = false,
    /** Where the screen should scroll once the content it names has arrived in [comments]. */
    val pendingScroll: PendingScroll? = null,
    /**
     * The first floor this visit has not seen before — 以下是新回复 is drawn above it — or null when
     * nothing here is new. Taken once, before this read moves the baseline, and held for the visit.
     */
    val firstNewFloor: Int? = null,
    /**
     * Where this thread was left off on a previous visit, or null when it was never read.
     *
     * Read once when the screen opens and then held for the visit, so it keeps meaning "last time"
     * rather than sliding along with the scroll it is offered against.
     */
    val resumePosition: ReadingPosition? = null,
    val error: SiteError? = null,
    val nestedSecurityCheck: SiteError.SecurityCheck? = null,
    /** The floor whose reaction is in flight, so its row can show it and refuse a second tap. */
    val pendingReaction: PendingReaction? = null,
    /** A refused reaction, held until the screen has shown it once. */
    val reactionFailure: ReactionFailure? = null,
    val pinConfirmation: CommentPinConfirmation? = null,
    val pendingCommentPin: Long? = null,
    val pinFailure: ReactionFailure? = null,
    /** Accepted state, held until the success snackbar is shown. */
    val pinMessage: Boolean? = null,
    /** Today's free 加鸡腿 allowance; null until [PostDetailViewModel.loadFreeChickenLegs] answers. */
    val freeChickenLegs: FreeChickenLegs? = null,
    /**
     * Whether this account collects the thread; null means no fetched page has said.
     *
     * Null is why the star can be absent rather than merely unlit — the site answers this question
     * only inside a post page, so before one arrives there is nothing honest to draw.
     */
    val collected: Boolean? = null,
    val collectionCount: Int? = null,
    /** 推荐阅读 — see [io.github.nodyssey.model.PostDetail.isAwarded] for what a page can say about it. */
    val isAwarded: Boolean = false,
    /** A collection toggle is in flight, so the star refuses a second tap until it lands. */
    val collectPending: Boolean = false,
    /** A refused collection toggle, held until the screen has shown it once. */
    val collectFailure: ReactionFailure? = null,
    /** Whether 追踪新回复 is on for this thread; null where this build cannot follow threads. */
    val tracked: Boolean? = null,
    /** What the last 追踪新回复 tap came to, held until the screen has said so once. */
    val trackMessage: TrackMessage? = null,
    /** The original poster's rank from `/api/account/getInfo/{uid}`, when known. */
    val authorLevel: Int? = null,
    /** Whole days since the original poster registered, when known. */
    val authorJoinedDays: Int? = null,
    /** Keyed by UID so repeated authors share the same answer without changing reply order. */
    val replyAuthors: Map<Long, ReplyAuthorInfo> = emptyMap(),
    val isLoadingAuthorInfo: Boolean = false,
    val loadingAuthorUids: Set<Long> = emptySet(),
    val showAuthorAccountInfo: Boolean = true,
    val postReplyStyle: PostReplyStyle = PostReplyStyle.CARDS,
    val nestedReplyMode: NestedReplyMode = NestedReplyMode.GROUPED,
    val replyActionsSpread: Boolean = false,
    val replyCount: Int? = null,
    /** Original thread floor extent, retained when only-author replaces the reply count. */
    val lastFloor: Int? = null,
    val onlyAuthor: Boolean = false,
    val isScanningAuthor: Boolean = false,
    val authorScanChecked: Int = 0,
    val authorScanTotal: Int = 1,
    val authorScanError: SiteError? = null,
    /** Original site pages survive the filtered view's own pagination, for editing. */
    val commentSourcePages: List<Int> = emptyList(),
    /** In-place quote preview card currently anchored over the bottom controls. */
    val quotePeek: QuotePeekState? = null,
    /** Full conversation drawer currently open on a root floor. */
    val conversationSheet: ConversationSheetState? = null,
    /** Where the reader jumped from via Quote Peek or a Conversation Sheet, for one-tap return. */
    val returnOrigin: ReturnOrigin? = null,
    /** Out-of-band floors loaded via Quote Peek or conversation scans without mutating Room. */
    internal val peekedFloors: Map<Int, PeekedFloor> = emptyMap(),
    /** Loaded tree branches (root floor to source page). Other conversations on the same page stay out of the tree. */
    internal val retainedTreeBranches: Set<Pair<Int, Int>> = emptySet(),
    /** Thread pages covered out-of-band by conversation scanning during this visit. */
    internal val scannedConversationPages: Set<Int> = emptySet(),
    /** Floors whose subtrees are currently collapsed in [NestedReplyMode.TREE]. */
    val collapsedTreeFloors: Set<Int> = emptySet(),
    /** Produced with the sorted projection, not on flag changes or during composition. */
    internal val readingIndex: ReadingIndex? = null,
    internal val reports: Map<RichNode.CodeBlock, List<QualityReportParser.Part>> = emptyMap(),
) {
    /**
     * Whether there is a thread on screen to read and act on.
     *
     * Deliberately not [body] alone. NodeSeek renders the opening post on page 1 only, so a thread
     * opened straight onto a later page — every notification about a floor past the tenth — has
     * floors and no body until page 1 is fetched. Gating the screen's furniture on the body left
     * that read with no page bar, which is the one control that could have gone back for it.
     */
    val hasContent: Boolean get() = body != null || comments.isNotEmpty() || onlyAuthor
}

data class ReplyAuthorInfo(val level: Int?, val joinedDays: Int?)

private val PostDetailUiState.knowsLastFloor: Boolean
    get() = lastFloor != null || (!onlyAuthor && (replyCount != null || (!hasNextPage && lastLoadedPage >= totalPages)))

/** The counter must never turn original floor 121 into filtered reply 3, or invent missing totals. */
internal fun PostDetailUiState.readerLastFloor(loaded: Int = readingIndex?.loadedFloor ?: lastLoadedFloor()): Int? {
    if (!knowsLastFloor) return null
    val known = lastFloor ?: replyCount.takeUnless { onlyAuthor } ?: 0
    return maxOf(known, loaded)
}

private fun PostDetailUiState.lastLoadedFloor(): Int =
    comments.indices.maxOfOrNull { index ->
        if (isCrossPageHotCopy(index)) return@maxOfOrNull 0
        NodeSeekSite.parseFloorNumber(comments[index].floor) ?: 0
    } ?: 0

private fun PostDetailUiState.sourcePage(index: Int): Int =
    commentSourcePages.getOrNull(index) ?: commentPages.getOrNull(index) ?: firstLoadedPage

internal fun PostDetailUiState.isFeaturedReply(index: Int): Boolean =
    !onlyAuthor && comments[index].isHot && sourcePage(index) == 1

/** A later floor featured on page 1 can also appear at its original position on a loaded page. */
internal fun PostDetailUiState.isCrossPageHotCopy(index: Int): Boolean {
    val comment = comments[index]
    return comment.isHot && !comment.isPinned && sourcePage(index) == 1 &&
        (NodeSeekSite.parseFloorNumber(comment.floor) ?: 0) > NodeSeekSite.COMMENTS_PER_PAGE
}

/** Scrolling and highlighting both target the original row of a numbered floor. */
internal fun PostDetailUiState.matchesFloor(index: Int, number: Int): Boolean =
    NodeSeekSite.parseFloorNumber(comments[index].floor) == number && !isCrossPageHotCopy(index)

/**
 * Returns a collapsed floor whose tree ancestors must be expanded before [target] can scroll to
 * its intended floor or page in [NestedReplyMode.TREE], or null when the target is already visible
 * (or not yet loaded).
 */
internal fun PostDetailUiState.collapsedTreeFloorForPendingScroll(
    target: PendingScroll,
    reading: ReadingIndex,
): Int? {
    if (onlyAuthor || nestedReplyMode != NestedReplyMode.TREE || collapsedTreeFloors.isEmpty()) return null
    val floor = NodeSeekSite.parseFloorNumber(target.floor)
    if (floor != null) {
        if (floor <= 0) return null
        if (reading.nestedGraph.ancestorFloorsOf(floor).any { it in collapsedTreeFloors }) {
            return floor
        }
        // When the named floor is missing on its loaded page (e.g. deleted), find the next
        // surviving floor at or after it first, then expand only if that target is collapsed;
        // if nothing at or after it survives, fall back to the page's own entry row.
        if (target.page in firstLoadedPage..lastLoadedPage && comments.indices.none { matchesFloor(it, floor) }) {
            val nextExisting = comments.indices
                .asSequence()
                .filter { !isCrossPageHotCopy(it) && (commentPages.getOrNull(it) ?: firstLoadedPage) >= target.page }
                .mapNotNull { index ->
                    NodeSeekSite.parseFloorNumber(comments[index].floor)
                        ?.takeIf { it >= floor }
                        ?.let { index to it }
                }
                .minByOrNull { it.second }
            if (nextExisting != null) {
                val (nextIndex, nextFloor) = nextExisting
                if (nextIndex !in reading.nestedGraph.foldedCommentIndices) return null
                return nextFloor.takeIf {
                    it > 0 && reading.nestedGraph.ancestorFloorsOf(it).any { a -> a in collapsedTreeFloors }
                }
            }
            return collapsedTreeFloorBlockingPage(target.page, reading)
        }
        return null
    }
    return collapsedTreeFloorBlockingPage(target.page, reading)
}

private fun PostDetailUiState.collapsedTreeFloorBlockingPage(
    page: Int,
    reading: ReadingIndex,
): Int? {
    if (page <= firstLoadedPage || page > lastLoadedPage) return null
    val folded = reading.nestedGraph.foldedCommentIndices
    if (folded.isEmpty()) return null
    fun pageOf(commentIndex: Int): Int = commentPages.getOrNull(commentIndex) ?: firstLoadedPage
    val effectivePage = comments.indices
        .asSequence()
        .filter { !isCrossPageHotCopy(it) }
        .map(::pageOf)
        .filter { it >= page }
        .minOrNull()
        ?: return null
    val hasVisibleRowOnEffectivePage = reading.visibleIndices.any { commentIndex ->
        !isCrossPageHotCopy(commentIndex) && pageOf(commentIndex) == effectivePage
    }
    if (hasVisibleRowOnEffectivePage) return null
    return comments.indices
        .asSequence()
        .filter { it in folded && !isCrossPageHotCopy(it) && pageOf(it) == effectivePage }
        .mapNotNull { NodeSeekSite.parseFloorNumber(comments[it].floor) }
        .firstOrNull { floor ->
            floor > 0 && reading.nestedGraph.ancestorFloorsOf(floor).any { it in collapsedTreeFloors }
        }
}

/** Ordinary rows retain their keys when the original page joins the reading window. */
internal fun PostDetailUiState.commentKey(index: Int): Any {
    val comment = comments[index]
    val key = comment.commentId ?: comment.floor?.let { "floor:$it" } ?: "unlabelled:$index"
    return if (isCrossPageHotCopy(index)) "hot:$key" else key
}

private fun PostDetailUiState.replyGraph(mode: NestedReplyMode, extraFloors: Map<Int, PeekedFloor>) =
    buildNestedReplyGraph(
        comments = comments,
        commentSourcePages = comments.indices.map(::sourcePage),
        isFeatured = ::isFeaturedReply,
        isCrossPageHotCopy = ::isCrossPageHotCopy,
        mode = mode,
        onlyAuthor = onlyAuthor,
        showBlockedContent = showBlockedContent,
        postId = postId,
        peekedFloors = extraFloors,
        collapsedTreeFloors = collapsedTreeFloors,
    )

/** Index the displayed order, not the order in the Room relation. */
class ReadingIndex internal constructor(
    private val state: PostDetailUiState,
    /**
     * Unfiltered loaded floors carried forward in [PostDetailUiState.onlyAuthor] so Quote Peek and
     * Conversation Sheet still resolve non-OP roots and linked replies without altering the OP-only
     * main list.
     */
    extraConversationFloors: Map<Int, PeekedFloor> = emptyMap(),
    internal val threadLoadedPageCount: Int = (state.lastLoadedPage - state.firstLoadedPage + 1).coerceAtLeast(1),
    internal val threadTotalPages: Int = state.totalPages,
    internal val openingSegments: List<OpeningPostSegment> = state.openingPostSegments(),
) {
    internal val headerItemCount: Int = openingSegments.size + 1

    private val mergedExtraFloors: Map<Int, PeekedFloor> =
        when {
            extraConversationFloors.isEmpty() -> state.peekedFloors

            state.peekedFloors.isEmpty() -> extraConversationFloors

            else -> LinkedHashMap<Int, PeekedFloor>(state.peekedFloors.size + extraConversationFloors.size).apply {
                // Live Room floors in [extraConversationFloors] supersede older out-of-band peek entries.
                putAll(state.peekedFloors)
                putAll(extraConversationFloors)
            }
        }

    private fun computeNestedGraph(): NestedReplyGraph = state.replyGraph(state.nestedReplyMode, mergedExtraFloors)

    // Skip building the conversation graph during ordinary reading when nested display is OFF;
    // compute on demand if the reader opens Quote Peek, a Conversation Sheet, or floor actions.
    private val eagerNestedGraph: NestedReplyGraph? =
        if (state.nestedReplyMode != NestedReplyMode.OFF || state.quotePeek != null || state.conversationSheet != null) {
            computeNestedGraph()
        } else {
            null
        }
    private val lazyNestedGraph = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { eagerNestedGraph ?: computeNestedGraph() }
    internal val nestedGraph: NestedReplyGraph get() = eagerNestedGraph ?: lazyNestedGraph.value
    internal val isNestedGraphInitialized: Boolean get() = eagerNestedGraph != null || lazyNestedGraph.isInitialized()

    internal val visibleIndices: List<Int> =
        eagerNestedGraph?.visibleCommentIndices ?: state.comments.indices.toList()
    internal val treeRows: List<TreeCommentRow> =
        eagerNestedGraph?.treeRows ?: emptyList()
    internal val floors: List<Int?> = visibleIndices.map { NodeSeekSite.parseFloorNumber(state.comments[it].floor) }
    internal val foldedFloors: Set<Int> =
        eagerNestedGraph?.foldedCommentIndices?.mapNotNullTo(HashSet()) { foldedIndex ->
            NodeSeekSite.parseFloorNumber(state.comments[foldedIndex].floor)
        } ?: emptySet()
    internal val floorPositions: Map<Int, Int> = buildMap {
        for (slot in visibleIndices.indices) {
            val index = visibleIndices[slot]
            val number = floors[slot] ?: continue
            if (!state.isCrossPageHotCopy(index)) getOrPut(number) { slot }
        }
        val graph = eagerNestedGraph
        if (graph != null) {
            for (foldedIndex in graph.foldedCommentIndices) {
                val foldedFloor = NodeSeekSite.parseFloorNumber(state.comments[foldedIndex].floor) ?: continue
                val anchorFloor = graph.foldedAnchorFloor(foldedIndex) ?: continue
                val anchorSlot = this[anchorFloor] ?: continue
                getOrPut(foldedFloor) { anchorSlot }
            }
        }
    }
    internal val loadedFloor: Int =
        state.comments.indices.maxOfOrNull { index ->
            if (state.isCrossPageHotCopy(index)) return@maxOfOrNull 0
            NodeSeekSite.parseFloorNumber(state.comments[index].floor) ?: 0
        } ?: 0
    internal val images = state.imageUrls()
    internal val keys = visibleIndices.map(state::commentKey)
    internal val positions = keys.indices.associateBy(keys::get)
    internal val authorUids = state.comments.mapNotNullTo(mutableSetOf()) { it.authorUid }
}

/**
 * Keep pinned replies first, then the site's featured replies in the order page 1 sent them.
 * The rest of the thread reads in floor order with the page each reply arrived on.
 */
internal fun PostDetailUiState.readingView(): PostDetailUiState {
    val unique =
        comments.indices
            .filterNot { onlyAuthor && isCrossPageHotCopy(it) }
            .sortedWith(
                compareBy(
                    { if (comments[it].isPinned) 0 else 1 },
                    { if (isFeaturedReply(it)) 0 else 1 },
                    { if (isFeaturedReply(it)) it else NodeSeekSite.parseFloorNumber(comments[it].floor) ?: Int.MAX_VALUE },
                ),
            )
            .distinctBy(::commentKey)
    if (!onlyAuthor) {
        if (unique.size == comments.size && unique.withIndex().all { (index, original) -> index == original }) return this
        return copy(
            comments = unique.map(comments::get),
            commentPages = unique.map(::sourcePage),
        )
    }
    val matching = unique.filter { comments[it].isOriginalPoster || (body?.authorUid != null && comments[it].authorUid == body.authorUid) }
    val pages = ((matching.size + NodeSeekSite.COMMENTS_PER_PAGE - 1) / NodeSeekSite.COMMENTS_PER_PAGE).coerceAtLeast(1)
    return copy(
        comments = matching.map(comments::get),
        commentSourcePages = matching.map(::sourcePage),
        commentPages = matching.indices.map { it / NodeSeekSite.COMMENTS_PER_PAGE + 1 },
        firstLoadedPage = 1,
        lastLoadedPage = pages,
        totalPages = pages,
        hasNextPage = false,
        replyCount = matching.size,
        lastFloor = copy(onlyAuthor = false).readerLastFloor(),
    )
}

private fun PostDetailUiState.withRetainedTreeReplies(): PostDetailUiState {
    if (nestedReplyMode != NestedReplyMode.TREE || onlyAuthor || retainedTreeBranches.isEmpty()) return this
    val loaded = firstLoadedPage..lastLoadedPage
    val pages = retainedTreeBranches.mapTo(mutableSetOf()) { (_, page) -> page }
    val retained = peekedFloors.filterValues {
        it.page in pages && it.page !in loaded && it.page <= totalPages && !it.content.isPinned
    }
    if (retained.isEmpty()) return this

    // Resolve parents before assigning row indices. A refreshed page can contain unrelated floors,
    // and edits or deletions can detach a previously nested reply from its root.
    val graph = replyGraph(NestedReplyMode.OFF, retained)
    val replies = buildList {
        for ((root, children) in graph.childrenByRootFloor) {
            val anchor = graph.floorContentByNumber.getValue(root)
            if (anchor.page !in loaded || (anchor.content.isBlocked && !showBlockedContent)) continue
            for (child in children) {
                if (child.commentIndex != null || child.isMultiTarget) continue
                // Prepending an earlier page can turn the retained root into an intermediate parent.
                if (
                    (root to child.sourcePage) in retainedTreeBranches ||
                    graph.ancestorFloorsOf(child.floorNumber).any { (it to child.sourcePage) in retainedTreeBranches }
                ) {
                    add(child)
                }
            }
        }
    }
    if (replies.isEmpty()) return this
    return copy(
        comments = comments + replies.map { it.comment },
        commentPages = commentPages + replies.map { it.sourcePage },
    )
}

/**
 * [readingView], kept across the updates that leave what it reads alone.
 *
 * Nearly every update flips a flag — a reaction in flight, one author's level arriving — and leaves
 * the floors where they were, yet each one used to sort the whole loaded thread again on the main
 * thread and hand the screen a new copy of a list that had not changed. [ReadingViewInputs] names
 * every field [readingView] reads and [withReadingFieldsOf] every field it writes: a change to that
 * function has to change both, or a flag update would carry an order from before it.
 */
internal class ReadingViewCache {
    private var inputs: ReadingViewInputs? = null
    private var view: PostDetailUiState? = null
    private var openingSegmentInputs: OpeningSegmentsInputs? = null
    private var openingSegments: List<OpeningPostSegment>? = null

    fun viewOf(source: PostDetailUiState): PostDetailUiState {
        val key = ReadingViewInputs(source)
        val cached = view
        if (cached != null && key == inputs) return source.withReadingFieldsOf(cached)
        val ordered = source.withRetainedTreeReplies().readingView()
        val segmentKey = OpeningSegmentsInputs(ordered)
        val segments =
            if (segmentKey == openingSegmentInputs) {
                requireNotNull(openingSegments)
            } else {
                ordered.openingPostSegments().also {
                    openingSegmentInputs = segmentKey
                    openingSegments = it
                }
            }
        val extraConversationFloors =
            if (source.onlyAuthor) source.loadedConversationFloors() else emptyMap()
        val index =
            ReadingIndex(
                state = ordered,
                extraConversationFloors = extraConversationFloors,
                threadLoadedPageCount = source.coveredConversationPageCount(),
                threadTotalPages = maxOf(source.totalPages, source.scannedConversationPages.maxOrNull() ?: 1),
                openingSegments = segments,
            )
        return ordered.copy(readingIndex = index).also {
            inputs = key
            view = it
        }
    }
}

private data class OpeningSegmentsInputs(
    val body: PostContent?,
    val firstLoadedPage: Int,
    val onlyAuthor: Boolean,
    val showBlockedContent: Boolean,
) {
    constructor(state: PostDetailUiState) : this(
        body = state.body,
        firstLoadedPage = state.firstLoadedPage,
        onlyAuthor = state.onlyAuthor,
        showBlockedContent = state.showBlockedContent,
    )
}

private fun PostDetailUiState.coveredConversationPageCount(): Int {
    val loadedRange = firstLoadedPage..lastLoadedPage
    val loadedCount = (lastLoadedPage - firstLoadedPage + 1).coerceAtLeast(1)
    if (scannedConversationPages.isEmpty()) return loadedCount
    val total = maxOf(totalPages, scannedConversationPages.maxOrNull() ?: 1)
    val extra = scannedConversationPages.count { it in 1..total && it !in loadedRange }
    return (loadedCount + extra).coerceAtMost(total)
}

private fun PostDetailUiState.loadedConversationFloors(): Map<Int, PeekedFloor> {
    if (comments.isEmpty()) return emptyMap()
    val result = LinkedHashMap<Int, PeekedFloor>(comments.size)
    for (index in comments.indices) {
        if (isCrossPageHotCopy(index)) continue
        val floor = NodeSeekSite.parseFloorNumber(comments[index].floor) ?: continue
        if (floor > 0 && floor !in result) {
            result[floor] = PeekedFloor(comments[index], sourcePage(index))
        }
    }
    return result
}

private fun Map<Int, PeekedFloor>.withReaction(
    commentId: Long,
    action: ReactionAction,
    outcome: ReactionOutcome,
): Map<Int, PeekedFloor> {
    if (values.none { it.content.commentId == commentId }) return this
    return LinkedHashMap<Int, PeekedFloor>(size).also { updated ->
        for ((floor, entry) in this) {
            updated[floor] =
                if (entry.content.commentId == commentId) {
                    entry.copy(content = entry.content.copy(reactions = entry.content.reactions.applying(action, outcome)))
                } else {
                    entry
                }
        }
    }
}

private data class ReadingViewInputs(
    val postId: Long,
    val comments: List<PostContent>,
    val commentPages: List<Int>,
    val commentSourcePages: List<Int>,
    val firstLoadedPage: Int,
    val lastLoadedPage: Int,
    val totalPages: Int,
    val hasNextPage: Boolean,
    val replyCount: Int?,
    val lastFloor: Int?,
    val onlyAuthor: Boolean,
    val nestedReplyMode: NestedReplyMode,
    val peekedFloors: Map<Int, PeekedFloor>,
    val retainedTreeBranches: Set<Pair<Int, Int>>,
    val scannedConversationPages: Set<Int>,
    val collapsedTreeFloors: Set<Int>,
    val body: PostContent?,
    val showBlockedContent: Boolean,
) {
    constructor(state: PostDetailUiState) : this(
        postId = state.postId,
        comments = state.comments,
        commentPages = state.commentPages,
        commentSourcePages = state.commentSourcePages,
        firstLoadedPage = state.firstLoadedPage,
        lastLoadedPage = state.lastLoadedPage,
        totalPages = state.totalPages,
        hasNextPage = state.hasNextPage,
        replyCount = state.replyCount,
        lastFloor = state.lastFloor,
        onlyAuthor = state.onlyAuthor,
        nestedReplyMode = state.nestedReplyMode,
        peekedFloors = state.peekedFloors,
        retainedTreeBranches = state.retainedTreeBranches,
        scannedConversationPages = state.scannedConversationPages,
        collapsedTreeFloors = state.collapsedTreeFloors,
        body = state.body,
        showBlockedContent = state.showBlockedContent,
    )
}

private fun PostDetailUiState.withReadingFieldsOf(view: PostDetailUiState): PostDetailUiState =
    copy(
        comments = view.comments,
        commentPages = view.commentPages,
        commentSourcePages = view.commentSourcePages,
        firstLoadedPage = view.firstLoadedPage,
        lastLoadedPage = view.lastLoadedPage,
        totalPages = view.totalPages,
        hasNextPage = view.hasNextPage,
        replyCount = view.replyCount,
        lastFloor = view.lastFloor,
        readingIndex = view.readingIndex,
    )

enum class TrackMessage { TRACKED, FULL }

/**
 * Warm a private projection on the worker, then merge just the thread fields into the latest state
 * on Main. [ReadingViewCache] checks the inputs again in case the reader toggled the author filter
 * or the reply count arrived while this snapshot was being sorted.
 */
private class PreparedThread(val thread: ThreadSnapshot, state: PostDetailUiState) {
    val replyUids = thread.comments.mapNotNullTo(mutableSetOf()) { it.authorUid }
    val lastFloor = thread.takeUnless { it.hasNextPage }?.let { lastFloorNumber(it.comments) }

    // The code block includes the ANSI spans: an edit that only changes verdict colours counts.
    // Carry forward matches on append and drop blocks no longer in this snapshot.
    private val reports = buildMap<RichNode.CodeBlock, List<QualityReportParser.Part>> {
        fun visit(nodes: List<RichNode>) {
            for (node in nodes) {
                when (node) {
                    is RichNode.CodeBlock -> getOrPut(node) {
                        state.reports[node] ?: QualityReportParser.parseAll(node.code, node.spans)
                    }

                    is RichNode.Quote -> visit(node.children)

                    is RichNode.ListBlock -> node.items.forEach(::visit)

                    is RichNode.Tabs -> node.tabs.forEach { visit(it.children) }

                    is RichNode.Fold -> visit(node.children)

                    is RichNode.Paragraph, is RichNode.Heading, is RichNode.BlockImage, is RichNode.EmbeddedMedia,
                    is RichNode.VotePlaceholder, is RichNode.StardustReceive, is RichNode.Table, RichNode.Divider,
                    -> Unit
                }
            }
        }

        fun visitFloor(floor: PostContent) {
            visit(floor.nodes)
            visit(floor.signatureNodes)
        }
        thread.body?.let(::visitFloor)
        thread.comments.forEach(::visitFloor)
    }

    val readingViews = ReadingViewCache()
    val loadedFloor: Int

    init {
        val source = mergeInto(state)
        loadedFloor = source.lastLoadedFloor()
        val reading = readingViews.viewOf(source)
        if (source.retainedTreeBranches.isNotEmpty()) {
            replyUids.addAll(requireNotNull(reading.readingIndex).authorUids)
        }
    }

    fun mergeInto(state: PostDetailUiState): PostDetailUiState =
        state.copy(
            title = thread.title,
            body = thread.body,
            reports = reports,
            comments = thread.comments,
            replyAuthors = state.replyAuthors.filterKeys { it in replyUids },
            commentPages = thread.commentPages,
            firstLoadedPage = thread.firstLoadedPage,
            lastLoadedPage = thread.lastLoadedPage,
            totalPages = thread.totalPages,
            hasNextPage = thread.hasNextPage,
            replyCount = lastFloor ?: state.replyCount,
            lastFloor = lastFloor ?: state.lastFloor,
            collected = thread.collected,
            collectionCount = thread.collectionCount,
            isAwarded = thread.isAwarded == true,
        )
}

/** The highest numbered floor among [comments]; zero for a thread with no replies at all. */
private fun lastFloorNumber(comments: List<PostContent>): Int = comments.maxOfOrNull { NodeSeekSite.parseFloorNumber(it.floor) ?: 0 } ?: 0

data class PendingReaction(
    val commentId: Long,
    val action: ReactionAction,
)

data class CommentPinConfirmation(val commentId: Long, val pinned: Boolean)

/**
 * A scroll the screen still owes the reader.
 *
 * [page] is what decides whether the target has arrived — a floor that is not in the list yet is
 * indistinguishable from one that was deleted, but "is this page loaded" is answerable. [floor] is
 * the precise target when the site named one; without it the page's first floor will do.
 */
data class PendingScroll(
    val page: Int,
    val floor: String? = null,
)

/**
 * Why a reaction did not land.
 *
 * [detail] is the site's own sentence and wins when there is one; [error] is the fallback for the
 * failures that never reached the site at all.
 */
data class ReactionFailure(
    val error: SiteError,
    val detail: String?,
)

/** In-place preview of a floor referenced by an inline `@user #N` chip or quote header. */
data class QuotePeekState(
    val ref: InlineNode.QuoteRef,
    val floorNumber: Int,
    val targetPage: Int,
    val content: PostContent? = null,
    val isLoading: Boolean = false,
    val error: SiteError? = null,
    val originPage: Int = 1,
    val originFloor: String? = null,
)

/** Open state for the full conversation bottom sheet anchored on [rootFloor]. */
data class ConversationSheetState(
    val rootFloor: Int,
    val highlightFloor: Int? = null,
    val publishedFloor: Int? = null,
    val isLoadingRoot: Boolean = false,
    val rootError: SiteError? = null,
    val isScanningAllPages: Boolean = false,
    val scanChecked: Int = 0,
    val scanTotal: Int = 1,
    val scanError: SiteError? = null,
)

/** The reading spot parked when jumping through a quote peek or conversation sheet. */
data class ReturnOrigin(
    val page: Int,
    val floor: String?,
) {
    val floorNumber: Int? get() = NodeSeekSite.parseFloorNumber(floor)
}
