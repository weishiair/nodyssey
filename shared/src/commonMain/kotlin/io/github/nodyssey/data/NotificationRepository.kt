package io.github.nodyssey.data

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

/**
 * The site's three notification groups, in the order `/notification` shows them.
 *
 * There is no fourth "system" group: what looks like one on the web is a pinned conversation named
 * 系统通知 inside [MESSAGES] — see `docs/design-requirements-remaining.md` §0.1. [MESSAGES] has no
 * notification rows of its own either; selecting it shows the conversation list (board 7e), which is
 * why its endpoint lives in [MessageRepository] rather than here.
 *
 * [viewedField] is the name `markViewed` wants its id array under. It is a different word per group
 * — `atMe`, `replys`, `messages` — read off the site's own `notification.js` (2026-08-02); there is
 * no shared `ids` spelling to fall back on.
 */
enum class NotificationCategory(val endpoint: String?, val viewedField: String) {
    MENTIONS("at-me", "atMe"),
    REPLIES("reply-to-me", "replys"),
    MESSAGES(null, "messages"),
}

/**
 * What the 通知 screen actually offers, which is one group fewer than the site has.
 *
 * The site keeps @我 and 回复主题 apart, and for the reader they are mostly the same events twice:
 * the 回复 button writes `@name #7` at the head of every reply it sends, so one comment raises a row
 * in both lists. Reading them separately means reading each of those comments twice and marking it
 * read twice — so [INTERACTIONS] fetches both and folds the rows that name the same comment
 * together, and the screen shows one list. The split survives underneath, because the endpoints,
 * the badges and `markViewed` are still per [NotificationCategory]; it is only the reading of them
 * that is joined.
 *
 * An App decision, not the site's — noted as such in `docs/implementation-status.md`.
 */
enum class NotificationTab(val categories: List<NotificationCategory>) {
    INTERACTIONS(listOf(NotificationCategory.REPLIES, NotificationCategory.MENTIONS)),
    MESSAGES(listOf(NotificationCategory.MESSAGES)),
}

data class NotificationCounts(
    val replies: Int = 0,
    val mentions: Int = 0,
    val messages: Int = 0,
    /**
     * How many unread rows the loaded page proved are one comment counted twice.
     *
     * The server counts each group on its own, so a reply that also @-ed me is a 1 in both — two
     * unread, one thing to read. Merging the lists is what discovers those pairs, so this is set by
     * [NotificationRepository.interactions] and carried through the count refreshes that follow;
     * before the first load it is 0 and the badge is the server's own sum, which errs high rather
     * than pointing at nothing.
     */
    val overlap: Int = 0,
) {
    /** The 通知 badge: both groups, less what they double-counted. */
    val interactions: Int get() = (replies + mentions - overlap).coerceAtLeast(0)

    val all: Int get() = interactions + messages

    fun forCategory(category: NotificationCategory): Int =
        when (category) {
            NotificationCategory.MENTIONS -> mentions
            NotificationCategory.REPLIES -> replies
            NotificationCategory.MESSAGES -> messages
        }

    fun forTab(tab: NotificationTab): Int =
        when (tab) {
            NotificationTab.INTERACTIONS -> interactions
            NotificationTab.MESSAGES -> messages
        }
}

/**
 * One group's row about one comment: which list it came from, and how it is cleared.
 *
 * [viewedId] is the row id `markViewed` takes, when the endpoint sent one. Separate from
 * [ForumNotification.id] because that is a display key which falls back to a synthesised string,
 * and posting a synthesised key would clear whatever row happens to own that number server-side.
 */
data class NotificationSource(
    val category: NotificationCategory,
    val viewedId: Long?,
    val isUnread: Boolean,
)

/**
 * One notification row, which may be the same comment as seen by both groups — see [NotificationTab].
 *
 * The sentence is not stored: board 7d renders it as "{actor} 在帖子 {title} 中@了我" with the actor
 * and the thread styled differently, so the screen composes it from these parts and a string
 * resource, and [sources] is what decides whether that sentence says 回复, @, or both.
 * [createdAtMillis] is null when the endpoint pre-rendered the time, in which case [createdAtText]
 * is all we have.
 *
 * **What was written is not here, because the endpoint does not send it.** A row off
 * `at-me/list` / `reply-to-me/list` is exactly these keys, read off a signed-in device on
 * 2026-09-07:
 *
 * ```
 * id, viewed, comment_id, floor_id, created_at, commenter_id, title, post_id,
 * first_comment_id, commenter_name
 * ```
 *
 * `title` is the *thread's*. The site's own notification page shows no comment body either, so
 * there is nothing to parse and no cheaper field name to probe for: the body lives in the post
 * page, one full HTML load per comment, which is not a thing a list load can do a screenful of.
 */
data class ForumNotification(
    val id: String,
    /** Every group this comment raised a row in; one entry unless the two groups were folded. */
    val sources: List<NotificationSource>,
    /**
     * The comment this points at, when the endpoint named it.
     *
     * The merge key, and the reason it is a field of its own rather than [id] read back: [id] falls
     * back to a synthesised string, and two synthesised strings that happen to match are not
     * evidence of anything.
     */
    val commentId: Long?,
    val postId: Long?,
    val floor: String?,
    val actorUid: Long?,
    val actorName: String,
    val avatarUrl: String?,
    val threadTitle: String?,
    val createdAtMillis: Long?,
    val createdAtText: String?,
) {
    /** Unread while any group still holds it: reading it here has to clear both, or the badge returns. */
    val isUnread: Boolean get() = sources.any(NotificationSource::isUnread)

    val isReply: Boolean get() = hasCategory(NotificationCategory.REPLIES)

    val isMention: Boolean get() = hasCategory(NotificationCategory.MENTIONS)

    fun read(): ForumNotification = copy(sources = sources.map { it.copy(isUnread = false) })

    private fun hasCategory(category: NotificationCategory) = sources.any { it.category == category }
}

/**
 * Session-scoped record of private-message conversations opened or marked read locally.
 *
 * Shared through [NotificationRepository] so board 7f (`MessageThreadViewModel`) and board 7e
 * (`NotificationsViewModel`) stay in step: opening or reading a thread from any entry point clears
 * its conversation row immediately, and a stale `message/list` response that started before the
 * read cannot restore the red badge — while a genuinely newer message still appears.
 */
class ConversationReadSnapshot internal constructor(
    val version: Long = 0L,
    val allMessagesReadVersion: Long = 0L,
    val markAllMessagesInFlight: Boolean = false,
    internal val marks: Map<Long, ConversationReadMark> = emptyMap(),
) {
    /** True when a `message/list` snapshot from [fetchStartVersion] is still suppressed by mark-all. */
    fun isSuppressedByMarkAll(fetchStartVersion: Long): Boolean =
        markAllMessagesInFlight || fetchStartVersion < allMessagesReadVersion

    /**
     * Reconciles a `message/list` snapshot fetched starting at [fetchStartVersion] against newer
     * local opens, in-flight `markViewed` calls, and confirmed reads.
     */
    fun reconcile(
        conversations: List<MessageConversation>,
        fetchStartVersion: Long,
    ): List<MessageConversation> {
        if (marks.isEmpty() && !isSuppressedByMarkAll(fetchStartVersion)) {
            return conversations
        }
        return conversations.map { conversation ->
            if (conversation.unreadCount <= 0) {
                conversation
            } else if (isSuppressed(conversation, fetchStartVersion)) {
                conversation.copy(unreadCount = 0)
            } else {
                conversation
            }
        }
    }

    private fun isSuppressed(
        conversation: MessageConversation,
        fetchStartVersion: Long,
    ): Boolean {
        if (isSuppressedByMarkAll(fetchStartVersion)) return true
        val mark = marks[conversation.uid] ?: return false
        val markMessageId = mark.effectiveMessageId
        val markTimestamp = mark.effectiveTimestampMillis
        val newerById =
            conversation.latestMessageId != null &&
                markMessageId != null &&
                conversation.latestMessageId > markMessageId
        val newerByTime =
            (conversation.latestMessageId == null || markMessageId == null) &&
                conversation.updatedAtMillis != null &&
                markTimestamp != null &&
                conversation.updatedAtMillis > markTimestamp
        if (newerById || newerByTime) return false
        if (fetchStartVersion < mark.version || mark.isInFlight) return true
        val sameOrOlderById =
            conversation.latestMessageId != null &&
                mark.confirmedMessageId != null &&
                conversation.latestMessageId <= mark.confirmedMessageId
        val sameOrOlderByTime =
            (conversation.latestMessageId == null || mark.confirmedMessageId == null) &&
                conversation.updatedAtMillis != null &&
                mark.confirmedTimestampMillis != null &&
                conversation.updatedAtMillis <= mark.confirmedTimestampMillis
        return sameOrOlderById || sameOrOlderByTime
    }

    override fun equals(other: Any?): Boolean =
        this === other ||
            (
                other is ConversationReadSnapshot &&
                    version == other.version &&
                    allMessagesReadVersion == other.allMessagesReadVersion &&
                    markAllMessagesInFlight == other.markAllMessagesInFlight &&
                    marks == other.marks
                )

    override fun hashCode(): Int {
        var result = version.hashCode()
        result = 31 * result + allMessagesReadVersion.hashCode()
        result = 31 * result + markAllMessagesInFlight.hashCode()
        result = 31 * result + marks.hashCode()
        return result
    }
}

/**
 * Deduplicated batch claimed by [NotificationRepository.beginConversationMarkRead] for a single
 * `POST markViewed` call.
 */
data class ConversationMarkReadClaim(
    val callId: Long,
    val messageIds: List<Long>,
)

internal data class PendingMarkCall(
    val id: Long,
    val messageIds: Set<Long>,
    val lastMessageId: Long?,
    val lastTimestampMillis: Long?,
    /** Read-snapshot version when this call started; tells whether a later mark-all covered it. */
    val createdVersion: Long = 0L,
    /** False once a later confirmed mark-all already zeroed this call's messages out of `baseCounts`. */
    val deductsFromBaseline: Boolean = true,
) {
    val count: Int get() = messageIds.size
}

internal data class ConversationReadMark(
    val version: Long,
    /** Optimistic unread count from tapping the list row before the thread history lands. */
    val openedCount: Int = 0,
    val openedMessageId: Long? = null,
    val openedTimestampMillis: Long? = null,
    val openedVersion: Long = 0L,
    /** Currently in-flight `POST markViewed` calls for this conversation, each with its own watermark. */
    val pendingCalls: List<PendingMarkCall> = emptyList(),
    /** Highest message id/timestamp confirmed read server-side (never populated by failed calls). */
    val confirmedMessageId: Long? = null,
    val confirmedTimestampMillis: Long? = null,
    /** Read-snapshot version of the latest failed sibling attempt, or 0 if none failed. */
    val failedAttemptVersion: Long = 0L,
) {
    val hasFailedAttempt: Boolean get() = failedAttemptVersion > 0L

    val isInFlight: Boolean get() = openedCount > 0 || pendingCalls.isNotEmpty()

    val hasBaselineDeduction: Boolean
        get() = openedCount > 0 || pendingCalls.any(PendingMarkCall::deductsFromBaseline)

    val activeDeduction: Int
        get() = openedCount + pendingCalls.sumOf { if (it.deductsFromBaseline) it.count else 0 }

    val effectiveMessageId: Long?
        get() =
            listOfNotNull(
                confirmedMessageId,
                openedMessageId,
                pendingCalls.mapNotNull(PendingMarkCall::lastMessageId).maxOrNull(),
            ).maxOrNull()

    val effectiveTimestampMillis: Long?
        get() =
            listOfNotNull(
                confirmedTimestampMillis,
                openedTimestampMillis,
                pendingCalls.mapNotNull(PendingMarkCall::lastTimestampMillis).maxOrNull(),
            ).maxOrNull()
}

class NotificationRepository(
    private val jsonSource: JsonApi,
) {
    private data class RepoState(
        /** Server/confirmed baseline before subtracting active in-flight private-message reads. */
        val baseCounts: NotificationCounts = NotificationCounts(),
        /** Account-scoped session identity bound to this state; null before first sign-in or after sign-out. */
        val sessionAccountFingerprint: Int? = null,
        /** Bumped on interaction reads/clears; kept apart from messages so reading DMs never drops overlap. */
        val interactionsMutationVersion: Long = 0L,
        /** Bumped on private-message reads/clears; rejects pre-read `unread-count` message totals. */
        val messagesMutationVersion: Long = 0L,
        /** Monotonic id per `refreshCounts()` start; stops an earlier fetch overwriting a later one. */
        val nextRefreshId: Long = 0L,
        val appliedInteractionsRefreshId: Long = 0L,
        val appliedMessagesRefreshId: Long = 0L,
        val nextMarkCallId: Long = 0L,
        /** Monotonic id of the currently in-flight `markAllMessagesRead`, or null when idle. */
        val activeMarkAllCallId: Long? = null,
        /** Read-snapshot version when the active `markAllMessagesRead` began. */
        val markAllStartedVersion: Long = 0L,
        /** Highest confirmed `allMessagesReadVersion`, restored if a later mark-all fails. */
        val confirmedAllMessagesReadVersion: Long = 0L,
        /** Message ids already confirmed read server-side in this session, preventing stale re-deductions. */
        val confirmedMessageIdsByUid: Map<Long, Set<Long>> = emptyMap(),
        val readSnapshot: ConversationReadSnapshot = ConversationReadSnapshot(),
    ) {
        val hasInFlightMessageReads: Boolean
            get() =
                readSnapshot.markAllMessagesInFlight ||
                    readSnapshot.marks.values.any(ConversationReadMark::hasBaselineDeduction)

        /** Effective counts shown by the app after applying active in-flight private-message deductions. */
        val counts: NotificationCounts
            get() {
                val effectiveMessages =
                    if (readSnapshot.markAllMessagesInFlight) {
                        0
                    } else {
                        val pending = readSnapshot.marks.values.sumOf(ConversationReadMark::activeDeduction)
                        (baseCounts.messages - pending).coerceAtLeast(0)
                    }
                return baseCounts.copy(messages = effectiveMessages)
            }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(RepoState())

    /**
     * The unread badges, as one value the whole app reads.
     *
     * The tab badge and the group chips used to be a field copied into one screen's UiState, which
     * meant the only thing that could change them was that screen re-running its own load — so
     * opening the item you were being badged about left the badge exactly where it was. Keeping the
     * counts here instead lets a read anywhere (a notification opened, a conversation opened, the
     * poll worker) settle them for everyone.
     */
    private val _counts = MutableStateFlow(NotificationCounts())
    val counts: StateFlow<NotificationCounts> = _counts.asStateFlow()

    /**
     * Session-scoped conversation read state, observed by the conversation list so reads completed
     * in the thread screen clear row badges immediately and out-of-order refreshes cannot revert
     * them.
     */
    private val _conversationReads = MutableStateFlow(ConversationReadSnapshot())
    val conversationReads: StateFlow<ConversationReadSnapshot> = _conversationReads.asStateFlow()

    private fun updateState(transform: (RepoState) -> RepoState): RepoState {
        val updated = state.updateAndGet(transform)
        // Re-read the committed state until both derived flows match it so an older thread resuming
        // late can never publish a superseded snapshot over a newer one.
        while (true) {
            val snapshot = state.value
            _counts.value = snapshot.counts
            _conversationReads.value = snapshot.readSnapshot
            if (state.value === snapshot) break
        }
        return updated
    }

    suspend fun refreshCounts(): NotificationCounts {
        val started = state.updateAndGet { it.copy(nextRefreshId = it.nextRefreshId + 1) }
        val startInteractionsVersion = started.interactionsMutationVersion
        val startMessagesVersion = started.messagesMutationVersion
        val requestId = started.nextRefreshId
        val root = json.parseToJsonElement(jsonSource.getJson(NodeSeekJsonClient.PATH_UNREAD_COUNT))
        val fetched =
            NotificationCounts(
                replies = root.count("reply", "replyCount"),
                mentions = root.count("atMe", "at_me", "mention"),
                messages = root.count("message", "messages", "msg"),
            )
        var applied = fetched
        updateState { current ->
            val applyInteractions =
                current.interactionsMutationVersion == startInteractionsVersion &&
                    requestId >= current.appliedInteractionsRefreshId
            // While a private-message read or mark-all is in flight, `unread-count` cannot tell us
            // whether the server already applied that write; overwriting `baseCounts.messages` here
            // would cause the in-flight deduction and later confirmation to subtract the same read twice.
            val applyMessages =
                !current.hasInFlightMessageReads &&
                    current.messagesMutationVersion == startMessagesVersion &&
                    requestId >= current.appliedMessagesRefreshId
            if (!applyInteractions && !applyMessages) {
                applied = current.counts
                current
            } else {
                // Only the merged lists identify duplicates. Each known pair still needs one
                // unread item in each group after a read on another device.
                val overlap = current.baseCounts.overlap
                val nextBase =
                    current.baseCounts.copy(
                        replies = if (applyInteractions) fetched.replies else current.baseCounts.replies,
                        mentions = if (applyInteractions) fetched.mentions else current.baseCounts.mentions,
                        messages = if (applyMessages) fetched.messages else current.baseCounts.messages,
                        overlap = if (applyInteractions) minOf(overlap, fetched.replies, fetched.mentions).coerceAtLeast(0) else overlap,
                    )
                val nextState =
                    current.copy(
                        baseCounts = nextBase,
                        appliedInteractionsRefreshId =
                        if (applyInteractions) requestId else current.appliedInteractionsRefreshId,
                        appliedMessagesRefreshId =
                        if (applyMessages) requestId else current.appliedMessagesRefreshId,
                    )
                applied = nextState.counts
                nextState
            }
        }
        return applied
    }

    /** Signing out: the next account's badge must not start at the last one's. */
    fun clearCounts() {
        updateState { current ->
            val nextReadVersion = current.readSnapshot.version + 1
            current.copy(
                baseCounts = NotificationCounts(),
                sessionAccountFingerprint = null,
                interactionsMutationVersion = current.interactionsMutationVersion + 1,
                messagesMutationVersion = current.messagesMutationVersion + 1,
                activeMarkAllCallId = null,
                markAllStartedVersion = 0L,
                confirmedAllMessagesReadVersion = 0L,
                confirmedMessageIdsByUid = emptyMap(),
                readSnapshot = ConversationReadSnapshot(version = nextReadVersion),
            )
        }
    }

    /**
     * Clears cached badges and conversation read marks on sign-out or direct account switch, while
     * preserving them across same-account cookie updates such as `cf_clearance`.
     */
    fun reconcileSession(
        isSignedIn: Boolean,
        accountFingerprint: Int,
    ) {
        updateState { current ->
            when {
                !isSignedIn -> {
                    val nextReadVersion = current.readSnapshot.version + 1
                    current.copy(
                        baseCounts = NotificationCounts(),
                        sessionAccountFingerprint = null,
                        interactionsMutationVersion = current.interactionsMutationVersion + 1,
                        messagesMutationVersion = current.messagesMutationVersion + 1,
                        activeMarkAllCallId = null,
                        markAllStartedVersion = 0L,
                        confirmedAllMessagesReadVersion = 0L,
                        confirmedMessageIdsByUid = emptyMap(),
                        readSnapshot = ConversationReadSnapshot(version = nextReadVersion),
                    )
                }

                current.sessionAccountFingerprint != null && current.sessionAccountFingerprint != accountFingerprint -> {
                    val nextReadVersion = current.readSnapshot.version + 1
                    current.copy(
                        baseCounts = NotificationCounts(),
                        sessionAccountFingerprint = accountFingerprint,
                        interactionsMutationVersion = current.interactionsMutationVersion + 1,
                        messagesMutationVersion = current.messagesMutationVersion + 1,
                        activeMarkAllCallId = null,
                        markAllStartedVersion = 0L,
                        confirmedAllMessagesReadVersion = 0L,
                        confirmedMessageIdsByUid = emptyMap(),
                        readSnapshot = ConversationReadSnapshot(version = nextReadVersion),
                    )
                }

                current.sessionAccountFingerprint == null -> current.copy(sessionAccountFingerprint = accountFingerprint)

                else -> current
            }
        }
    }

    /**
     * Takes [count] off a group's badge before the server has been asked anything.
     *
     * Opening an item has to move the badge in the same frame as the row greys out, or the two
     * disagree for as long as the round trip takes and the badge reads as stuck. Whatever the
     * server says next — from [markViewed], or the next [refreshCounts] — replaces this.
     */
    fun noteRead(
        category: NotificationCategory,
        count: Int = 1,
    ) {
        if (count <= 0) return
        updateState { current ->
            current.copy(
                baseCounts = current.baseCounts.minus(category, count),
                interactionsMutationVersion =
                if (category == NotificationCategory.MESSAGES) {
                    current.interactionsMutationVersion
                } else {
                    current.interactionsMutationVersion + 1
                },
                messagesMutationVersion =
                if (category == NotificationCategory.MESSAGES) {
                    current.messagesMutationVersion + 1
                } else {
                    current.messagesMutationVersion
                },
            )
        }
    }

    /**
     * Records an optimistic open from the conversation list before the thread history has loaded.
     *
     * Idempotent while an open or `markViewed` is already in flight for [uid], so rapid double taps
     * never deduct the badge twice.
     */
    fun beginConversationRead(
        uid: Long,
        optimisticCount: Int,
        lastMessageId: Long? = null,
        lastTimestampMillis: Long? = null,
    ) {
        if (optimisticCount <= 0) return
        updateState { current ->
            val existing = current.readSnapshot.marks[uid]
            if (existing != null && existing.isInFlight) return@updateState current
            val nextReadVersion = current.readSnapshot.version + 1
            val nextMark =
                ConversationReadMark(
                    version = nextReadVersion,
                    openedCount = optimisticCount,
                    openedMessageId = lastMessageId,
                    openedTimestampMillis = lastTimestampMillis,
                    openedVersion = nextReadVersion,
                    confirmedMessageId = existing?.confirmedMessageId,
                    confirmedTimestampMillis = existing?.confirmedTimestampMillis,
                )
            current.copy(
                messagesMutationVersion = current.messagesMutationVersion + 1,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                    markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                    marks = current.readSnapshot.marks + (uid to nextMark),
                ),
            )
        }
    }

    /**
     * Releases an unconfirmed optimistic list open if the reader backed out before the thread even
     * finished loading. Confirmed or in-flight `markViewed` calls are left untouched.
     */
    fun abandonConversationRead(uid: Long) {
        updateState { current ->
            val existing = current.readSnapshot.marks[uid]
            if (existing == null || existing.openedCount <= 0 || existing.pendingCalls.isNotEmpty()) {
                return@updateState current
            }
            val nextReadVersion = current.readSnapshot.version + 1
            val nextMarks =
                if (existing.confirmedMessageId != null || existing.confirmedTimestampMillis != null) {
                    current.readSnapshot.marks + (
                        uid to ConversationReadMark(
                            version = nextReadVersion,
                            confirmedMessageId = existing.confirmedMessageId,
                            confirmedTimestampMillis = existing.confirmedTimestampMillis,
                        )
                        )
                } else {
                    current.readSnapshot.marks - uid
                }
            current.copy(
                messagesMutationVersion = current.messagesMutationVersion + 1,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                    markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                    marks = nextMarks,
                ),
            )
        }
    }

    /**
     * Claims the subset of [messageIds] that is neither already in flight nor already confirmed
     * read server-side for [uid], and hands off any optimistic list open into a tracked
     * [PendingMarkCall].
     *
     * Deduplicating here instead of inside a ViewModel guarantees that backing out and immediately
     * reopening the same conversation never sends a duplicate `POST markViewed` or subtracts the
     * same message twice from the badge. Returns null when nothing new remains to post.
     */
    fun beginConversationMarkRead(
        uid: Long,
        messageIds: List<Long>,
        lastMessageId: Long? = null,
        lastTimestampMillis: Long? = null,
        messageTimestamps: Map<Long, Long> = emptyMap(),
    ): ConversationMarkReadClaim? {
        val requestedIds = messageIds.distinct()
        if (requestedIds.isEmpty()) return null
        var claim: ConversationMarkReadClaim? = null
        updateState { current ->
            val existing = current.readSnapshot.marks[uid]
            val inFlightIds = existing?.pendingCalls?.flatMapTo(mutableSetOf()) { it.messageIds }.orEmpty()
            val confirmedIds = current.confirmedMessageIdsByUid[uid].orEmpty()
            val filtered = requestedIds.filter { it !in inFlightIds && it !in confirmedIds }
            if (filtered.isEmpty()) {
                claim = null
                if (existing == null || existing.openedCount <= 0 || existing.pendingCalls.isNotEmpty()) {
                    return@updateState current
                }
                val nextReadVersion = current.readSnapshot.version + 1
                val nextMarks =
                    if (existing.confirmedMessageId != null || existing.confirmedTimestampMillis != null) {
                        current.readSnapshot.marks + (
                            uid to ConversationReadMark(
                                version = nextReadVersion,
                                confirmedMessageId = existing.confirmedMessageId,
                                confirmedTimestampMillis = existing.confirmedTimestampMillis,
                            )
                            )
                    } else {
                        current.readSnapshot.marks - uid
                    }
                return@updateState current.copy(
                    messagesMutationVersion = current.messagesMutationVersion + 1,
                    readSnapshot =
                    ConversationReadSnapshot(
                        version = nextReadVersion,
                        allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                        markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                        marks = nextMarks,
                    ),
                )
            }
            val callId = current.nextMarkCallId + 1
            val nextReadVersion = current.readSnapshot.version + 1
            val callLastMessageId = filtered.maxOrNull() ?: lastMessageId
            val callLastTimestampMillis =
                filtered.mapNotNull(messageTimestamps::get).maxOrNull() ?: lastTimestampMillis
            claim = ConversationMarkReadClaim(callId = callId, messageIds = filtered)
            val nextCall =
                PendingMarkCall(
                    id = callId,
                    messageIds = filtered.toSet(),
                    lastMessageId = callLastMessageId,
                    lastTimestampMillis = callLastTimestampMillis,
                    createdVersion = nextReadVersion,
                )
            val nextMark =
                ConversationReadMark(
                    version = nextReadVersion,
                    openedCount = 0,
                    openedMessageId = null,
                    openedTimestampMillis = null,
                    openedVersion = 0L,
                    pendingCalls = existing?.pendingCalls.orEmpty() + nextCall,
                    confirmedMessageId = existing?.confirmedMessageId,
                    confirmedTimestampMillis = existing?.confirmedTimestampMillis,
                    failedAttemptVersion = existing?.failedAttemptVersion ?: 0L,
                )
            current.copy(
                messagesMutationVersion = current.messagesMutationVersion + 1,
                nextMarkCallId = callId,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                    markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                    marks = current.readSnapshot.marks + (uid to nextMark),
                ),
            )
        }
        return claim
    }

    /**
     * Marks [uid] confirmed read up to [lastMessageId] / [lastTimestampMillis].
     *
     * Pass [callId] from [beginConversationMarkRead] once `POST markViewed` succeeds; omit [callId]
     * when a thread loads with zero unread messages left server-side. If a sibling batch for the
     * same conversation failed, the conversation is not confirmed as fully read once in-flight
     * calls drain so the failed message's badge returns honestly.
     */
    fun confirmConversationRead(
        uid: Long,
        lastMessageId: Long? = null,
        lastTimestampMillis: Long? = null,
        callId: Long? = null,
    ) {
        updateState { current ->
            val existing = current.readSnapshot.marks[uid]
            if (callId != null) {
                val finished = existing?.pendingCalls?.firstOrNull { it.id == callId }
                    ?: return@updateState current
                val remainingCalls = existing.pendingCalls.filterNot { it.id == callId }
                val nextReadVersion = current.readSnapshot.version + 1
                val nextBaseMessages =
                    if (finished.deductsFromBaseline) {
                        (current.baseCounts.messages - finished.count).coerceAtLeast(0)
                    } else {
                        current.baseCounts.messages
                    }
                val nextConfirmedIds = current.confirmedMessageIdsByUid[uid].orEmpty() + finished.messageIds
                val nextMarks =
                    if (remainingCalls.isEmpty() && existing.hasFailedAttempt) {
                        current.readSnapshot.marks - uid
                    } else {
                        val mergedMessageId =
                            maxOfNullable(
                                existing.confirmedMessageId,
                                maxOfNullable(
                                    lastMessageId ?: finished.lastMessageId,
                                    if (remainingCalls.isEmpty() && !existing.hasFailedAttempt) {
                                        nextConfirmedIds.maxOrNull()
                                    } else {
                                        null
                                    },
                                ),
                            )
                        val mergedTimestamp =
                            maxOfNullable(
                                existing.confirmedTimestampMillis,
                                lastTimestampMillis ?: finished.lastTimestampMillis,
                            )
                        current.readSnapshot.marks + (
                            uid to existing.copy(
                                version = nextReadVersion,
                                openedCount = 0,
                                openedMessageId = null,
                                openedTimestampMillis = null,
                                openedVersion = 0L,
                                pendingCalls = remainingCalls,
                                confirmedMessageId = mergedMessageId,
                                confirmedTimestampMillis = mergedTimestamp,
                            )
                            )
                    }
                current.copy(
                    baseCounts = current.baseCounts.copy(messages = nextBaseMessages),
                    messagesMutationVersion =
                    if (finished.deductsFromBaseline) {
                        current.messagesMutationVersion + 1
                    } else {
                        current.messagesMutationVersion
                    },
                    confirmedMessageIdsByUid = current.confirmedMessageIdsByUid + (uid to nextConfirmedIds),
                    readSnapshot =
                    ConversationReadSnapshot(
                        version = nextReadVersion,
                        allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                        markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                        marks = nextMarks,
                    ),
                )
            } else {
                if (existing?.pendingCalls?.isNotEmpty() == true) return@updateState current
                val mergedMessageId = maxOfNullable(existing?.confirmedMessageId, lastMessageId)
                val mergedTimestamp = maxOfNullable(existing?.confirmedTimestampMillis, lastTimestampMillis)
                if (
                    existing != null &&
                    !existing.isInFlight &&
                    !existing.hasFailedAttempt &&
                    existing.confirmedMessageId == mergedMessageId &&
                    existing.confirmedTimestampMillis == mergedTimestamp
                ) {
                    return@updateState current
                }
                val nextReadVersion = current.readSnapshot.version + 1
                val nextBaseMessages =
                    (current.baseCounts.messages - (existing?.openedCount ?: 0)).coerceAtLeast(0)
                val nextMark =
                    ConversationReadMark(
                        version = nextReadVersion,
                        confirmedMessageId = mergedMessageId,
                        confirmedTimestampMillis = mergedTimestamp,
                    )
                current.copy(
                    baseCounts = current.baseCounts.copy(messages = nextBaseMessages),
                    messagesMutationVersion =
                    if ((existing?.openedCount ?: 0) > 0) {
                        current.messagesMutationVersion + 1
                    } else {
                        current.messagesMutationVersion
                    },
                    readSnapshot =
                    ConversationReadSnapshot(
                        version = nextReadVersion,
                        allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                        markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                        marks = current.readSnapshot.marks + (uid to nextMark),
                    ),
                )
            }
        }
    }

    /** Rolls back a failed `markViewed` attempt without letting it advance confirmed watermarks. */
    fun failConversationRead(
        uid: Long,
        callId: Long,
    ) {
        updateState { current ->
            val existing = current.readSnapshot.marks[uid]
            val failed = existing?.pendingCalls?.firstOrNull { it.id == callId }
                ?: return@updateState current
            val remainingCalls = existing.pendingCalls.filterNot { it.id == callId }
            val nextReadVersion = current.readSnapshot.version + 1
            val nextFailedVersion =
                if (failed.deductsFromBaseline) {
                    nextReadVersion
                } else {
                    existing.failedAttemptVersion
                }
            val nextMarks =
                when {
                    remainingCalls.isNotEmpty() ->
                        current.readSnapshot.marks + (
                            uid to existing.copy(
                                version = nextReadVersion,
                                pendingCalls = remainingCalls,
                                failedAttemptVersion = nextFailedVersion,
                            )
                            )

                    nextFailedVersion > 0L -> current.readSnapshot.marks - uid

                    existing.confirmedMessageId != null || existing.confirmedTimestampMillis != null ->
                        current.readSnapshot.marks + (
                            uid to ConversationReadMark(
                                version = nextReadVersion,
                                confirmedMessageId = existing.confirmedMessageId,
                                confirmedTimestampMillis = existing.confirmedTimestampMillis,
                            )
                            )

                    else -> current.readSnapshot.marks - uid
                }
            current.copy(
                messagesMutationVersion =
                if (failed.deductsFromBaseline) {
                    current.messagesMutationVersion + 1
                } else {
                    current.messagesMutationVersion
                },
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = current.readSnapshot.allMessagesReadVersion,
                    markAllMessagesInFlight = current.readSnapshot.markAllMessagesInFlight,
                    marks = nextMarks,
                ),
            )
        }
    }

    /**
     * Optimistically clears every private-message badge while `message/markViewed?all=true` runs.
     *
     * Returns a monotonic call id that [confirmMarkAllMessagesRead] and [failMarkAllMessagesRead]
     * can pass so a cancelled or stale call never mutates a newer session or newer mark-all.
     */
    fun beginMarkAllMessagesRead(): Long {
        var callId = 0L
        updateState { current ->
            callId = current.nextMarkCallId + 1
            val nextReadVersion = current.readSnapshot.version + 1
            current.copy(
                messagesMutationVersion = current.messagesMutationVersion + 1,
                nextMarkCallId = callId,
                activeMarkAllCallId = callId,
                markAllStartedVersion = nextReadVersion,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = nextReadVersion,
                    markAllMessagesInFlight = true,
                    marks = current.readSnapshot.marks,
                ),
            )
        }
        return callId
    }

    /**
     * Settles a completed `message/markViewed?all=true` so only fetches started after it can raise
     * badges again, while retaining any still-in-flight single-conversation `markViewed` calls.
     */
    fun confirmMarkAllMessagesRead(callId: Long? = null) {
        updateState { current ->
            if (callId != null && current.activeMarkAllCallId != callId) {
                return@updateState current
            }
            val nextReadVersion = current.readSnapshot.version + 1
            val cutoff =
                if (current.markAllStartedVersion > 0L) {
                    current.markAllStartedVersion
                } else {
                    current.readSnapshot.version
                }
            val retainedMarks =
                buildMap {
                    current.readSnapshot.marks.forEach { (uid, mark) ->
                        if (!mark.isInFlight) return@forEach
                        val retainedCalls =
                            mark.pendingCalls.map { call ->
                                if (call.createdVersion <= cutoff) {
                                    call.copy(deductsFromBaseline = false)
                                } else {
                                    call
                                }
                            }
                        val keepOpened = mark.openedCount > 0 && mark.openedVersion > cutoff
                        if (!keepOpened && retainedCalls.isEmpty()) return@forEach
                        put(
                            uid,
                            mark.copy(
                                version = nextReadVersion,
                                openedCount = if (keepOpened) mark.openedCount else 0,
                                openedMessageId = if (keepOpened) mark.openedMessageId else null,
                                openedTimestampMillis = if (keepOpened) mark.openedTimestampMillis else null,
                                openedVersion = if (keepOpened) mark.openedVersion else 0L,
                                pendingCalls = retainedCalls,
                                failedAttemptVersion =
                                if (mark.failedAttemptVersion > cutoff) mark.failedAttemptVersion else 0L,
                            ),
                        )
                    }
                }
            current.copy(
                baseCounts = current.baseCounts.copy(messages = 0),
                messagesMutationVersion = current.messagesMutationVersion + 1,
                activeMarkAllCallId = null,
                markAllStartedVersion = 0L,
                confirmedAllMessagesReadVersion = nextReadVersion,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = nextReadVersion,
                    markAllMessagesInFlight = false,
                    marks = retainedMarks,
                ),
            )
        }
    }

    /** Releases the optimistic mark-all suppression when `message/markViewed?all=true` fails or is cancelled. */
    fun failMarkAllMessagesRead(callId: Long? = null) {
        updateState { current ->
            if (callId != null && current.activeMarkAllCallId != callId) {
                return@updateState current
            }
            val nextReadVersion = current.readSnapshot.version + 1
            current.copy(
                messagesMutationVersion = current.messagesMutationVersion + 1,
                activeMarkAllCallId = null,
                markAllStartedVersion = 0L,
                readSnapshot =
                ConversationReadSnapshot(
                    version = nextReadVersion,
                    allMessagesReadVersion = current.confirmedAllMessagesReadVersion,
                    markAllMessagesInFlight = false,
                    marks = current.readSnapshot.marks,
                ),
            )
        }
    }

    private suspend fun postViewed(
        category: NotificationCategory,
        ids: List<Long>,
    ) {
        val endpoint = category.endpoint ?: return
        jsonSource.postJson(
            path = NodeSeekJsonClient.markViewedPath(endpoint),
            body = markViewedBody(category, ids),
            referer = NodeSeekSite.BASE_URL + NodeSeekSite.NOTIFICATION_PATH,
        )
    }

    /**
     * Clears one row server-side, the way clicking one on the site does — every group it arrived in.
     *
     * `notification.js` posts the row ids to the group's own `markViewed` and then re-reads
     * `unread-count`; both halves matter here, because the endpoint answers with a bare ack and the
     * badge is only ever as right as the last count we were given.
     *
     * A folded row was two unread rows on the server, and clearing only the group whose sentence the
     * screen happened to show would leave the other one to raise the badge again on the next
     * refresh. The badges move together too — two groups lose one each, and the pair they were
     * double-counting stops being counted at all, so the number falls by one row rather than by two.
     */
    suspend fun markViewed(sources: List<NotificationSource>) {
        val pending = sources.filter { it.isUnread && it.viewedId != null }
        if (pending.isEmpty()) return
        val grouped = pending.groupBy({ it.category }, { requireNotNull(it.viewedId) })
        val touchesInteractions = grouped.keys.any { it != NotificationCategory.MESSAGES }
        val touchesMessages = NotificationCategory.MESSAGES in grouped.keys
        updateState { current ->
            var updated =
                current.baseCounts.copy(
                    overlap = (current.baseCounts.overlap - (pending.size - 1)).coerceAtLeast(0),
                )
            grouped.forEach { (category, ids) ->
                updated = updated.minus(category, ids.size)
            }
            current.copy(
                baseCounts = updated,
                interactionsMutationVersion =
                if (touchesInteractions) {
                    current.interactionsMutationVersion + 1
                } else {
                    current.interactionsMutationVersion
                },
                messagesMutationVersion =
                if (touchesMessages) {
                    current.messagesMutationVersion + 1
                } else {
                    current.messagesMutationVersion
                },
            )
        }
        grouped.forEach { (category, ids) ->
            postViewed(category, ids)
        }
        runCatchingExceptCancellation { refreshCounts() }
    }

    /**
     * Clears the group server-side.
     *
     * The screen used to only grey the rows out locally, so the badge came back on the next refresh.
     * The site's own 全部标记已读 posts to `markViewed?all=true` per group — see `notification.js`.
     */
    suspend fun markAllRead(category: NotificationCategory) {
        val endpoint = category.endpoint ?: return
        updateState { current ->
            current.copy(
                baseCounts = current.baseCounts.zero(category),
                interactionsMutationVersion =
                if (category == NotificationCategory.MESSAGES) {
                    current.interactionsMutationVersion
                } else {
                    current.interactionsMutationVersion + 1
                },
                messagesMutationVersion =
                if (category == NotificationCategory.MESSAGES) {
                    current.messagesMutationVersion + 1
                } else {
                    current.messagesMutationVersion
                },
            )
        }
        jsonSource.postJson(
            path = NodeSeekJsonClient.markAllViewedPath(endpoint),
            body = "",
            referer = NodeSeekSite.BASE_URL + NodeSeekSite.NOTIFICATION_PATH,
        )
        runCatchingExceptCancellation { refreshCounts() }
    }

    suspend fun notifications(category: NotificationCategory): List<ForumNotification> {
        val endpoint = category.endpoint ?: return emptyList()
        val root =
            json.parseToJsonElement(
                jsonSource.getJson(NodeSeekJsonClient.notificationListPath(endpoint)),
            )
        val rows =
            root.findObjectArray("replyList", "atList", "msgArray", "notifications", "list", "data")
        return rows.orEmpty().mapIndexed { index, item -> item.toNotification(category, index) }
    }

    /**
     * 回复 and @我 as the one list [NotificationTab.INTERACTIONS] shows.
     *
     * Both requests go out together because neither answer is worth showing without the other: the
     * screen has a single list, and rendering the replies first only to reshuffle them a moment
     * later when the mentions land would move rows under the reader's thumb. A failure on either
     * side fails the load, for the same reason — half a notification list, silently, is worse than
     * the error state and its retry.
     *
     * The pass over the merged rows is also where [NotificationCounts.overlap] comes from: every row
     * still unread in both groups is one the server counted twice.
     */
    suspend fun interactions(): List<ForumNotification> =
        coroutineScope {
            val startInteractionsVersion = state.value.interactionsMutationVersion
            val replies = async { notifications(NotificationCategory.REPLIES) }
            val mentions = async { notifications(NotificationCategory.MENTIONS) }
            mergeInteractions(replies.await(), mentions.await()).also { merged ->
                val overlap =
                    merged.sumOf { row -> (row.sources.count(NotificationSource::isUnread) - 1).coerceAtLeast(0) }
                updateState { current ->
                    if (current.interactionsMutationVersion != startInteractionsVersion) {
                        current
                    } else {
                        current.copy(baseCounts = current.baseCounts.copy(overlap = overlap))
                    }
                }
            }
        }
}

private fun NotificationCounts.minus(
    category: NotificationCategory,
    count: Int,
): NotificationCounts =
    when (category) {
        NotificationCategory.MENTIONS -> copy(mentions = (mentions - count).coerceAtLeast(0))
        NotificationCategory.REPLIES -> copy(replies = (replies - count).coerceAtLeast(0))
        NotificationCategory.MESSAGES -> copy(messages = (messages - count).coerceAtLeast(0))
    }

private fun NotificationCounts.zero(category: NotificationCategory): NotificationCounts =
    when (category) {
        NotificationCategory.MENTIONS -> copy(mentions = 0, overlap = 0)
        NotificationCategory.REPLIES -> copy(replies = 0, overlap = 0)
        NotificationCategory.MESSAGES -> copy(messages = 0)
    }

private fun maxOfNullable(
    a: Long?,
    b: Long?,
): Long? =
    when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

/**
 * Folds the two groups into one list, newest first.
 *
 * Two rows are the same event when they name the same comment, or — for an endpoint that sends no
 * `comment_id` — the same floor of the same thread. Anything with neither is left alone: a row that
 * cannot be identified is shown twice, which is today's behaviour, rather than folded into a
 * stranger.
 *
 * The reply row is the one kept, because it is the row that carries the floor and therefore the tap
 * target; the mention only adds what the reply was missing, and its [NotificationSource] so that
 * reading the row clears both. Rows the site sent wording for instead of a timestamp cannot be
 * placed among the others and keep their group's order at the end of the list.
 */
internal fun mergeInteractions(
    replies: List<ForumNotification>,
    mentions: List<ForumNotification>,
): List<ForumNotification> {
    val folded = LinkedHashMap<String, ForumNotification>()
    val unidentified = mutableListOf<ForumNotification>()
    (replies + mentions).forEach { row ->
        val key = row.mergeKey
        if (key == null) {
            unidentified += row
        } else {
            folded[key] = folded[key]?.foldIn(row) ?: row
        }
    }
    return (folded.values + unidentified).sortedByDescending { it.createdAtMillis ?: Long.MIN_VALUE }
}

/** What identifies the comment behind a row, or null when the endpoint said nothing that does. */
private val ForumNotification.mergeKey: String?
    get() =
        commentId?.let { "comment-$it" }
            ?: postId?.let { post -> floor?.let { "post-$post-$it" } }

private fun ForumNotification.foldIn(other: ForumNotification): ForumNotification =
    copy(
        sources = sources + other.sources,
        floor = floor ?: other.floor,
        actorUid = actorUid ?: other.actorUid,
        avatarUrl = avatarUrl ?: other.avatarUrl,
        threadTitle = threadTitle ?: other.threadTitle,
        createdAtMillis = createdAtMillis ?: other.createdAtMillis,
        createdAtText = createdAtText ?: other.createdAtText,
    )

/** `{"atMe":[1,2]}` / `{"replys":[…]}` / `{"messages":[…]}` — numbers, as the site sends them. */
// Public rather than `internal` only because the test that pins it is still in `:app`: the
// fakes it shares with the ViewModel tests are one file, and two copies of a fake drift. Step
// D1 brings `ui/` down here and the whole test tree with it.
internal fun markViewedBody(
    category: NotificationCategory,
    ids: List<Long>,
): String =
    buildJsonObject {
        put(category.viewedField, JsonArray(ids.map(::JsonPrimitive)))
    }.toString()

/** The counts endpoint sometimes nests its numbers one level down; zero is the honest default. */
private fun JsonElement.count(vararg names: String): Int {
    val objectValue = this as? JsonObject ?: return 0
    objectValue.int(*names)?.let { return it }
    objectValue.values.forEach { child ->
        (child as? JsonObject)?.int(*names)?.let { return it }
    }
    return 0
}

private fun JsonObject.toNotification(
    category: NotificationCategory,
    index: Int,
): ForumNotification {
    val postId = long("post_id", "postId", "discussion_id")
    val floorValue = text("floor_id", "floor", "floorId")
    val actorUid = long("member_id", "commenter_id", "sender_id", "uid", "user_id")
    val actor = text("commenter_name", "username", "sender_name", "name") ?: "NodeSeek 用户"
    val createdAt = text("created_at", "createdAt", "time")
    val viewed = bool("viewed") ?: false
    val commentId = long("comment_id", "commentId")
    return ForumNotification(
        // The comment's own id when there is one, and otherwise a key that carries the group it came
        // from: the two lists are shown as one now, and their row ids are two separate sequences —
        // an `id` of 7 from each would collide as a list key without ever being the same comment.
        id = commentId?.toString() ?: "${category.name}-${text("id", "message_id") ?: "$postId-$index"}",
        sources =
        listOf(
            NotificationSource(
                category = category,
                // `id`, not `comment_id`: the site's own 标为已读 posts the row's `id`, and on the
                // reply endpoint those two are different numbers.
                viewedId = long("id"),
                isUnread = !viewed,
            ),
        ),
        commentId = commentId,
        postId = postId,
        floor = floorValue?.let { if (it.startsWith('#')) it else "#$it" },
        actorUid = actorUid,
        actorName = actor,
        avatarUrl = actorUid?.let { NodeSeekSite.avatarUrl(it) },
        threadTitle = text("post_title", "discussion_title", "title"),
        createdAtMillis = TimeFormat.parseTimestamp(createdAt),
        createdAtText = createdAt?.trim()?.ifBlank { null },
    )
}
