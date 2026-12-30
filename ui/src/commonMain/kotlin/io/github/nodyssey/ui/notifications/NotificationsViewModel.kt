package io.github.nodyssey.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.ForumNotification
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.MessageDraft
import io.github.nodyssey.data.MessageDraftStore
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.NotificationCounts
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.NotificationTab
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.isRecoverableInBrowser
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class NotificationsViewModel(
    private val repository: NotificationRepository,
    private val messages: MessageRepository,
    private val search: SearchRepository,
    private val session: SessionRepository,
    private val clock: AppClock,
    private val drafts: MessageDraftStore? = null,
    private val profiles: ProfileRepository? = null,
) : ViewModel() {
    private val _uiState =
        MutableStateFlow(NotificationsUiState(isSignedIn = session.state.value.isSignedIn))
    val uiState: StateFlow<NotificationsUiState> = _uiState.asStateFlow()
    internal var notificationsVisible = false
    private var pollingBlocked = false
    private var homeRefreshJob: Job? = null
    private var loadJob: Job? = null
    private var loadJobStartReadVersion = 0L
    private var loadJobStartInteractionVersion = 0L
    private var markAllConversationsReloadJob: Job? = null
    private var markAllConversationsReloadedVersion = 0L
    private var markAllInteractionsReloadJob: Job? = null
    private var markAllInteractionsReloadedVersion = 0L
    private var pickerJob: Job? = null
    private var rawItems: List<ForumNotification> = emptyList()
    private var rawItemsVersion = 0L
    private var nextItemsRequestId = 0L
    private var appliedItemsRequestId = 0L
    private var rawConversations: List<MessageConversation> = emptyList()
    private var rawConversationsVersion = 0L
    private var nextConversationsRequestId = 0L
    private var appliedConversationsRequestId = 0L
    private var interactionMutationVersion = 0L
    private var allInteractionsReadVersion = 0L
    private var confirmedAllInteractionsReadVersion = 0L
    private val openedInteractionVersions = mutableMapOf<String, Long>()

    init {
        var activeAccountFingerprint: Int? = null
        session.state
            .distinctUntilChangedBy { it.generation }
            .onEach { value ->
                val switchedAccount =
                    activeAccountFingerprint != null && value.accountFingerprint != activeAccountFingerprint
                activeAccountFingerprint = if (value.isSignedIn) value.accountFingerprint else null
                // Signing out or switching directly to another account must empty badges and
                // conversation read watermarks at the repository too, while keeping them intact
                // across same-account cookie updates such as `cf_clearance`.
                repository.reconcileSession(value.isSignedIn, value.accountFingerprint)
                if (!value.isSignedIn || switchedAccount) {
                    pollingBlocked = false
                    homeRefreshJob?.cancel()
                    loadJob?.cancel()
                    loadJobStartReadVersion = 0L
                    loadJobStartInteractionVersion = 0L
                    markAllConversationsReloadJob?.cancel()
                    markAllConversationsReloadedVersion = 0L
                    markAllInteractionsReloadJob?.cancel()
                    markAllInteractionsReloadedVersion = 0L
                    pickerJob?.cancel()
                    rawItems = emptyList()
                    rawItemsVersion = 0L
                    appliedItemsRequestId = nextItemsRequestId
                    rawConversations = emptyList()
                    rawConversationsVersion = 0L
                    appliedConversationsRequestId = nextConversationsRequestId
                    interactionMutationVersion = 0L
                    allInteractionsReadVersion = 0L
                    confirmedAllInteractionsReadVersion = 0L
                    openedInteractionVersions.clear()
                    _uiState.update {
                        if (value.isSignedIn) {
                            NotificationsUiState(isSignedIn = true, selectedTab = it.selectedTab)
                        } else {
                            NotificationsUiState()
                        }
                    }
                } else {
                    _uiState.update { it.copy(isSignedIn = true) }
                }
                if (value.isSignedIn) refresh()
            }.launchIn(viewModelScope)
        // The badges are the repository's, not this screen's: a conversation read on board 7f has to
        // move them too, and that happens while this view model is doing nothing at all.
        repository.counts
            .onEach { counts ->
                _uiState.update { it.copy(counts = counts) }
                maybeReloadConversationsAfterMarkAll()
                maybeReloadInteractionsAfterMarkAll()
            }.launchIn(viewModelScope)
        repository.conversationReads
            .onEach { reads ->
                _uiState.update { state ->
                    state.copy(conversations = reads.reconcile(rawConversations, rawConversationsVersion))
                }
                maybeReloadConversationsAfterMarkAll()
            }.launchIn(viewModelScope)
        if (drafts != null) {
            viewModelScope.launch {
                session.state.distinctUntilChangedBy { it.isSignedIn to it.fingerprint }.collectLatest { account ->
                    _uiState.update { it.copy(drafts = emptyMap()) }
                    if (account.isSignedIn) {
                        runCatchingExceptCancellation { drafts.reconcileSession(account) }
                        runCatchingExceptCancellation {
                            val owner = profiles?.observeProfile(account.fingerprint)?.first()?.uid ?: profiles?.profile()?.uid
                            if (owner != null) drafts.identify(account.fingerprint, owner)
                        }
                        drafts.drafts(account.fingerprint)
                            .catch { emit(emptyMap()) }
                            .collect { saved -> _uiState.update { it.copy(drafts = saved) } }
                    }
                }
            }
        }
    }

    /**
     * Which group the tabs and 全部已读 are about.
     *
     * It no longer empties the other group's list: the two are pages the reader swipes between, so
     * the one being left is still on screen for the length of the gesture, and the one arriving has
     * to arrive with its rows rather than after them.
     */
    fun selectTab(tab: NotificationTab) {
        if (_uiState.value.selectedTab == tab) return
        openFromNotification(tab)
    }

    /** A notification tap can point at a new row even when this tab was loaded seconds ago. */
    internal fun openFromNotification(tab: NotificationTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        refresh()
    }

    /** A manual refresh or a session change can clear a challenge even while the timer is paused. */
    private suspend fun refreshBadge() =
        runCatchingExceptCancellation { repository.refreshCounts() }
            .onSuccess { pollingBlocked = false }
            .onFailure { pollingBlocked = it.toSiteError().isRecoverableInBrowser }
            .getOrNull()

    /** The root cancels this on pause. Off-screen lists keep their own refresh timestamp. */
    internal suspend fun pollUnreadCounts() {
        session.state
            .distinctUntilChangedBy { Triple(it.isSignedIn, it.accountFingerprint, it.clearanceGeneration) }
            .collectLatest { account ->
                if (!account.isSignedIn) return@collectLatest
                while (true) {
                    delay(FOREGROUND_POLL_MILLIS)
                    if (pollingBlocked || loadJob?.isActive == true || homeRefreshJob?.isActive == true) continue
                    val previous = repository.counts.value
                    val counts = refreshBadge() ?: continue
                    if (!notificationsVisible || loadJob?.isActive == true || homeRefreshJob?.isActive == true) continue
                    if (counts.interactions > previous.interactions || counts.messages > previous.messages) {
                        loadNotifications(refreshCounts = false)
                    }
                }
            }
    }

    /** A manual feed refresh checks the badge even inside the tab-return throttle. */
    fun refreshFromHome() {
        val account = session.state.value
        if (!account.isSignedIn || homeRefreshJob?.isActive == true || loadJob?.isActive == true) return
        val startInteractionVersion = interactionMutationVersion
        val startReadVersion = repository.conversationReads.value.version
        homeRefreshJob =
            viewModelScope.launch {
                val previous = repository.counts.value
                val counts = refreshBadge() ?: return@launch
                val current = session.state.value
                if (!current.isSignedIn || current.accountFingerprint != account.accountFingerprint) return@launch
                // A read during the request can make refreshCounts return the optimistic local count.
                if (interactionMutationVersion != startInteractionVersion) return@launch
                if (repository.conversationReads.value.version != startReadVersion) return@launch
                // Another device can read one row just as a new one arrives, leaving the total unchanged.
                if (counts != previous || counts.all > 0) loadNotifications(refreshCounts = false)
            }
    }

    /**
     * Loads the counts and both groups.
     *
     * Both, rather than whichever tab is selected: the groups are pages the reader swipes between,
     * and a page that arrives empty and fills in a moment later is the flicker the swipe exists to
     * avoid. They are two endpoints — 私信 is not a list of notifications, it is board 7e's
     * conversation list — so they go out together and are awaited together.
     *
     * A failure belongs to the group whose request failed. One endpoint walled off behind Cloudflare
     * must not replace the other group's rows with an error screen about a list that loaded fine.
     */
    fun refresh() {
        homeRefreshJob?.cancel()
        loadNotifications(refreshCounts = true)
    }

    private fun loadNotifications(refreshCounts: Boolean) {
        val account = session.state.value
        if (!account.isSignedIn) return
        loadJobStartReadVersion = repository.conversationReads.value.version
        loadJobStartInteractionVersion = interactionMutationVersion
        loadJob?.cancel()
        if (loadJobStartReadVersion >= repository.conversationReads.value.allMessagesReadVersion) {
            markAllConversationsReloadJob?.cancel()
        }
        if (loadJobStartInteractionVersion >= confirmedAllInteractionsReadVersion) {
            markAllInteractionsReloadJob?.cancel()
        }
        loadJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, errors = emptyMap()) }
                val startReadVersion = repository.conversationReads.value.version
                val startInteractionVersion = interactionMutationVersion
                loadJobStartReadVersion = startReadVersion
                loadJobStartInteractionVersion = startInteractionVersion
                val itemsRequestId = ++nextItemsRequestId
                val conversationsRequestId = ++nextConversationsRequestId
                val interactions = async { runCatchingExceptCancellation { repository.interactions() } }
                val conversations = async { runCatchingExceptCancellation { messages.conversations() } }
                // The counts land on screen through the repository's own flow, which is also what
                // the merged load corrects a moment later — copying the returned value into the
                // state here would race that correction and sometimes win.
                if (refreshCounts) refreshBadge()
                val loadedItems = interactions.await()
                val loadedConversations = conversations.await()
                if (!session.state.value.isSignedIn || session.state.value.accountFingerprint != account.accountFingerprint) return@launch
                loadedItems.getOrNull()?.let { freshItems ->
                    if (itemsRequestId >= appliedItemsRequestId && startInteractionVersion >= rawItemsVersion) {
                        appliedItemsRequestId = itemsRequestId
                        rawItems = freshItems
                        rawItemsVersion = startInteractionVersion
                    }
                }
                loadedConversations.getOrNull()?.let { freshConversations ->
                    if (conversationsRequestId >= appliedConversationsRequestId && startReadVersion >= rawConversationsVersion) {
                        appliedConversationsRequestId = conversationsRequestId
                        rawConversations = freshConversations
                        rawConversationsVersion = startReadVersion
                    }
                }
                val reconciledItems = reconcileInteractions(rawItems, rawItemsVersion)
                val reconciledConversations =
                    repository.conversationReads.value.reconcile(rawConversations, rawConversationsVersion)
                _uiState.update { state ->
                    state.copy(
                        items = reconciledItems,
                        conversations = reconciledConversations,
                        isLoading = false,
                        errors =
                        buildMap {
                            loadedItems.exceptionOrNull()?.let {
                                put(NotificationTab.INTERACTIONS, it.toSiteError())
                            }
                            loadedConversations.exceptionOrNull()?.let {
                                put(NotificationTab.MESSAGES, it.toSiteError())
                            }
                        },
                        // Only a load with nothing left to retry stamps the throttle; see
                        // [refreshIfStale].
                        nowMillis =
                        if (loadedItems.isSuccess && loadedConversations.isSuccess) {
                            clock.nowMillis()
                        } else {
                            state.nowMillis
                        },
                    )
                }
            }
    }

    /**
     * [refresh], unless what is on screen is recent enough to stand.
     *
     * Called every time the screen comes back into view — the tab bar, Back from a thread, the app
     * returning to the foreground. This view model lives at the navigation root and survives all of
     * those, so nothing recreates it and init's one refresh was the only load a session ever ran.
     * The throttle is what keeps tab-hopping from turning into a request per tap; only a successful
     * load stamps [NotificationsUiState.nowMillis], so a failed one retries on the next return
     * instead of waiting out the interval.
     */
    fun refreshIfStale() {
        if (loadJob?.isActive == true) return
        val state = _uiState.value
        val staleAfterMarkAll =
            (state.counts.messages > 0 && repository.conversationReads.value.isSuppressedByMarkAll(rawConversationsVersion)) ||
                (state.counts.interactions > 0 && rawItemsVersion < allInteractionsReadVersion)
        if (!staleAfterMarkAll && clock.nowMillis() - state.nowMillis < REFRESH_THROTTLE_MILLIS) return
        refresh()
    }

    /**
     * Clears the group, optimistically and then for real.
     *
     * The local update lands first because the button should not feel like a network round trip; the
     * request that follows is what makes it survive a refresh. A failure re-reads the server rather
     * than restoring the badges by hand — whatever it says is the truth either way.
     */
    fun markAllRead() {
        val tab = _uiState.value.selectedTab
        val state = _uiState.value
        if (!state.hasUnread || !viewModelScope.isActive) return
        val account = session.state.value
        if (!account.isSignedIn) return
        homeRefreshJob?.cancel()
        loadJob?.cancel()
        // Only the groups the button belongs to. Zeroing the whole `NotificationCounts` used to wipe
        // every badge, so 全部已读 on 通知 also claimed the unread 私信 had been read.
        var pendingMarkAllCallId = 0L
        var pendingInteractionsReadVersion = 0L
        if (tab == NotificationTab.MESSAGES) {
            markAllConversationsReloadJob?.cancel()
            pendingMarkAllCallId = repository.beginMarkAllMessagesRead()
            _uiState.update {
                it.copy(
                    isLoading = false,
                    counts = repository.counts.value,
                    conversations =
                    repository.conversationReads.value.reconcile(rawConversations, rawConversationsVersion),
                )
            }
        } else {
            markAllInteractionsReloadJob?.cancel()
            interactionMutationVersion++
            pendingInteractionsReadVersion = interactionMutationVersion
            allInteractionsReadVersion = pendingInteractionsReadVersion
            tab.categories.forEach { category ->
                repository.noteRead(category = category, count = state.counts.forCategory(category))
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    counts = repository.counts.value,
                    items = reconcileInteractions(rawItems, rawItemsVersion),
                )
            }
        }
        var settled = false
        val job =
            viewModelScope.launch {
                if (tab == NotificationTab.MESSAGES) {
                    try {
                        val writeResult = runCatchingExceptCancellation { messages.markAllRead() }
                        settled = true
                        if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            writeResult
                                .onSuccess {
                                    repository.confirmMarkAllMessagesRead(pendingMarkAllCallId)
                                    // A failing follow-up count read must not roll back a write that
                                    // already succeeded server-side.
                                    runCatchingExceptCancellation { repository.refreshCounts() }
                                    maybeReloadConversationsAfterMarkAll()
                                }.onFailure {
                                    repository.failMarkAllMessagesRead(pendingMarkAllCallId)
                                    refresh()
                                }
                        } else {
                            repository.failMarkAllMessagesRead(pendingMarkAllCallId)
                        }
                    } finally {
                        if (!settled) {
                            repository.failMarkAllMessagesRead(pendingMarkAllCallId)
                        }
                    }
                } else {
                    try {
                        // Both endpoints: the site has no "all groups" call, and the list on screen is
                        // the two of them.
                        runCatchingExceptCancellation {
                            tab.categories.forEach { repository.markAllRead(it) }
                        }.onSuccess {
                            settled = true
                            if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                                confirmedAllInteractionsReadVersion =
                                    maxOf(confirmedAllInteractionsReadVersion, pendingInteractionsReadVersion)
                                maybeReloadInteractionsAfterMarkAll()
                            }
                        }.onFailure {
                            settled = true
                            if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                                if (allInteractionsReadVersion == pendingInteractionsReadVersion) {
                                    allInteractionsReadVersion = confirmedAllInteractionsReadVersion
                                }
                                _uiState.update { it.copy(items = reconcileInteractions(rawItems, rawItemsVersion)) }
                                refresh()
                            }
                        }
                    } finally {
                        if (!settled && session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            if (allInteractionsReadVersion == pendingInteractionsReadVersion) {
                                allInteractionsReadVersion = confirmedAllInteractionsReadVersion
                            }
                            _uiState.update { it.copy(items = reconcileInteractions(rawItems, rawItemsVersion)) }
                        }
                    }
                }
            }
        job.invokeOnCompletion {
            if (!settled) {
                if (tab == NotificationTab.MESSAGES) {
                    repository.failMarkAllMessagesRead(pendingMarkAllCallId)
                } else if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                    if (allInteractionsReadVersion == pendingInteractionsReadVersion) {
                        allInteractionsReadVersion = confirmedAllInteractionsReadVersion
                    }
                    _uiState.update { it.copy(items = reconcileInteractions(rawItems, rawItemsVersion)) }
                }
            }
        }
    }

    /**
     * Opening a row is a read, on the server as well as on screen.
     *
     * Only greying the row out locally was the whole of bug 1: the badge is the count endpoint's
     * answer, the count endpoint had never been told, and so the number that sent the user here
     * survived being acted on — through a refresh, and through a restart.
     */
    fun markOpened(id: String) {
        val item = _uiState.value.items.firstOrNull { it.id == id } ?: return
        if (!item.isUnread || !viewModelScope.isActive) return
        interactionMutationVersion++
        openedInteractionVersions[id] = interactionMutationVersion
        _uiState.update { state ->
            state.copy(items = reconcileInteractions(rawItems, rawItemsVersion))
        }
        val account = session.state.value
        val openedVersion = interactionMutationVersion
        var settled = false
        val job =
            viewModelScope.launch {
                try {
                    // Every group the row arrived in, not just the one whose sentence it is showing: a
                    // folded row is two unread rows on the server.
                    runCatchingExceptCancellation { repository.markViewed(item.sources) }
                        .onSuccess { settled = true }
                        .onFailure {
                            settled = true
                            if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                                if (openedInteractionVersions[id] == openedVersion) {
                                    openedInteractionVersions.remove(id)
                                }
                            }
                        }
                } finally {
                    if (!settled && session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                        if (openedInteractionVersions[id] == openedVersion) {
                            openedInteractionVersions.remove(id)
                        }
                    }
                }
            }
        job.invokeOnCompletion {
            if (!settled && session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                if (openedInteractionVersions[id] == openedVersion) {
                    openedInteractionVersions.remove(id)
                }
            }
        }
    }

    /**
     * The badge half of opening a conversation; board 7f posts the message ids once it has them.
     *
     * The list row knows how many are unread but not which, because `message/list` carries one row
     * per conversation — so this moves the badge now and the thread settles it against the server a
     * moment later.
     */
    fun markConversationOpened(uid: Long) {
        val conversation = _uiState.value.conversations.firstOrNull { it.uid == uid } ?: return
        if (conversation.unreadCount <= 0) return
        repository.beginConversationRead(
            uid = uid,
            optimisticCount = conversation.unreadCount,
            lastMessageId = conversation.latestMessageId,
            lastTimestampMillis = conversation.updatedAtMillis,
        )
        _uiState.update { state ->
            state.copy(
                counts = repository.counts.value,
                conversations =
                repository.conversationReads.value.reconcile(rawConversations, rawConversationsVersion),
            )
        }
    }

    /**
     * Reloads the conversation list whenever a post-mark-all count becomes positive while the
     * cached rows are still suppressed under `allMessagesReadVersion` — whether that count rises
     * right after `confirmMarkAllMessagesRead()` or later once an overlapping single-conversation
     * read finishes and releases `refreshCounts()`.
     */
    private fun maybeReloadConversationsAfterMarkAll() {
        if (!viewModelScope.isActive) return
        val account = session.state.value
        if (!account.isSignedIn) return
        val counts = repository.counts.value
        val reads = repository.conversationReads.value
        if (counts.messages <= 0 || reads.markAllMessagesInFlight) return
        if (!reads.isSuppressedByMarkAll(rawConversationsVersion)) return
        val markAllVersion = reads.allMessagesReadVersion
        if (markAllVersion <= 0L || markAllConversationsReloadedVersion >= markAllVersion) return
        if (loadJob?.isActive == true && loadJobStartReadVersion >= markAllVersion) return
        if (markAllConversationsReloadJob?.isActive == true) return
        markAllConversationsReloadJob =
            viewModelScope.launch {
                val startReadVersion = repository.conversationReads.value.version
                val conversationsRequestId = ++nextConversationsRequestId
                runCatchingExceptCancellation { messages.conversations() }
                    .onSuccess { freshConversations ->
                        if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            markAllConversationsReloadedVersion =
                                maxOf(markAllConversationsReloadedVersion, markAllVersion)
                            if (
                                conversationsRequestId >= appliedConversationsRequestId &&
                                startReadVersion >= rawConversationsVersion
                            ) {
                                appliedConversationsRequestId = conversationsRequestId
                                rawConversations = freshConversations
                                rawConversationsVersion = startReadVersion
                                _uiState.update { current ->
                                    current.copy(
                                        conversations =
                                        repository.conversationReads.value.reconcile(
                                            rawConversations,
                                            rawConversationsVersion,
                                        ),
                                        errors = current.errors - NotificationTab.MESSAGES,
                                    )
                                }
                            }
                        }
                    }.onFailure {
                        if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            markAllConversationsReloadedVersion =
                                maxOf(markAllConversationsReloadedVersion, markAllVersion)
                            _uiState.update { current -> current.copy(nowMillis = 0L) }
                        }
                    }
            }
    }

    private fun maybeReloadInteractionsAfterMarkAll() {
        if (!viewModelScope.isActive) return
        val account = session.state.value
        if (!account.isSignedIn) return
        val counts = repository.counts.value
        val markAllVersion = confirmedAllInteractionsReadVersion
        if (counts.interactions <= 0 || markAllVersion <= 0L || allInteractionsReadVersion > markAllVersion) return
        if (rawItemsVersion >= markAllVersion || markAllInteractionsReloadedVersion >= markAllVersion) return
        if (loadJob?.isActive == true && loadJobStartInteractionVersion >= markAllVersion) return
        if (markAllInteractionsReloadJob?.isActive == true) return
        markAllInteractionsReloadJob =
            viewModelScope.launch {
                val startInteractionVersion = interactionMutationVersion
                val itemsRequestId = ++nextItemsRequestId
                runCatchingExceptCancellation { repository.interactions() }
                    .onSuccess { freshItems ->
                        if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            markAllInteractionsReloadedVersion =
                                maxOf(markAllInteractionsReloadedVersion, markAllVersion)
                            if (
                                itemsRequestId >= appliedItemsRequestId &&
                                startInteractionVersion >= rawItemsVersion
                            ) {
                                appliedItemsRequestId = itemsRequestId
                                rawItems = freshItems
                                rawItemsVersion = startInteractionVersion
                                _uiState.update { current ->
                                    current.copy(
                                        items = reconcileInteractions(rawItems, rawItemsVersion),
                                        errors = current.errors - NotificationTab.INTERACTIONS,
                                    )
                                }
                            }
                        }
                    }.onFailure {
                        if (session.state.value.isSignedIn && session.state.value.accountFingerprint == account.accountFingerprint) {
                            markAllInteractionsReloadedVersion =
                                maxOf(markAllInteractionsReloadedVersion, markAllVersion)
                            _uiState.update { current -> current.copy(nowMillis = 0L) }
                        }
                    }
            }
    }

    private fun reconcileInteractions(
        items: List<ForumNotification>,
        fetchStartVersion: Long,
    ): List<ForumNotification> {
        if (fetchStartVersion < allInteractionsReadVersion) {
            return items.map(ForumNotification::read)
        }
        if (openedInteractionVersions.isEmpty()) return items
        return items.map { item ->
            val openedVersion = openedInteractionVersions[item.id]
            if (openedVersion != null && fetchStartVersion < openedVersion) item.read() else item
        }
    }

    fun showNewConversation() {
        _uiState.update { it.copy(newConversation = NewConversationState(isVisible = true)) }
    }

    fun dismissNewConversation() {
        pickerJob?.cancel()
        _uiState.update { it.copy(newConversation = NewConversationState()) }
    }

    fun updateNewConversationQuery(value: String) {
        val trimmedChanged = value.trim() != _uiState.value.newConversation.query.trim()
        if (trimmedChanged) {
            pickerJob?.cancel()
            pickerJob = null
        }
        _uiState.update { state ->
            val updated =
                if (trimmedChanged) {
                    state.newConversation.copy(
                        query = value,
                        isSearching = false,
                        error = null,
                        results = emptyList(),
                    )
                } else {
                    state.newConversation.copy(query = value)
                }
            state.copy(newConversation = updated)
        }
    }

    fun searchRecipients() {
        val query = _uiState.value.newConversation.query.trim()
        if (query.isEmpty()) return
        pickerJob?.cancel()
        pickerJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        newConversation =
                        it.newConversation.copy(isSearching = true, error = null, results = emptyList()),
                    )
                }
                runCatchingExceptCancellation { search.searchUsers(query) }
                    .onSuccess { users ->
                        if (_uiState.value.newConversation.query.trim() != query) return@launch
                        _uiState.update {
                            it.copy(
                                newConversation =
                                it.newConversation.copy(isSearching = false, results = users),
                            )
                        }
                    }.onFailure { throwable ->
                        if (_uiState.value.newConversation.query.trim() != query) return@launch
                        _uiState.update {
                            it.copy(
                                newConversation =
                                it.newConversation.copy(
                                    isSearching = false,
                                    error = throwable.toSiteError(),
                                ),
                            )
                        }
                    }
            }
    }

    companion object {
        private const val FOREGROUND_POLL_MILLIS = 60_000L

        /** How recent "recent enough" is; see [refreshIfStale]. */
        private const val REFRESH_THROTTLE_MILLIS = 30_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    NotificationsViewModel(
                        repository = container.notificationRepository,
                        messages = container.messageRepository,
                        search = container.searchRepository,
                        session = container.sessionRepository,
                        clock = container.clock,
                        drafts = container.settingsRepository.messageDrafts,
                        profiles = container.profileRepository,
                    )
                }
            }
    }
}

/**
 * The 新建私信 picker (board 7e's FAB).
 *
 * Marked "App 增强" on the board: the site has no way to start a conversation with someone you have
 * never talked to, so this reuses the member-search endpoint to pick a recipient.
 */
data class NewConversationState(
    val isVisible: Boolean = false,
    val query: String = "",
    val results: List<UserSearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val error: SiteError? = null,
)

data class NotificationsUiState(
    val isSignedIn: Boolean = false,
    val selectedTab: NotificationTab = NotificationTab.INTERACTIONS,
    val counts: NotificationCounts = NotificationCounts(),
    val items: List<ForumNotification> = emptyList(),
    val conversations: List<MessageConversation> = emptyList(),
    val isLoading: Boolean = false,
    /** What each group's last load failed with, if it did. Absent groups loaded, or never ran. */
    val errors: Map<NotificationTab, SiteError> = emptyMap(),
    /** Stamped when the list loaded, so relative labels stay stable across recomposition. */
    val nowMillis: Long = 0L,
    val newConversation: NewConversationState = NewConversationState(),
    val drafts: Map<Long, MessageDraft> = emptyMap(),
) {
    val hasUnread: Boolean
        get() = if (selectedTab == NotificationTab.MESSAGES) {
            counts.messages > 0 || conversations.any { it.unreadCount > 0 }
        } else {
            counts.interactions > 0 || items.any(ForumNotification::isUnread)
        }

    val isEmpty: Boolean
        get() = isEmptyOf(selectedTab)

    /** The selected group's failure, which is the one the screen's own error state is about. */
    val error: SiteError?
        get() = errors[selectedTab]

    fun isEmptyOf(tab: NotificationTab): Boolean =
        if (tab == NotificationTab.MESSAGES) conversations.isEmpty() && drafts.isEmpty() else items.isEmpty()
}
