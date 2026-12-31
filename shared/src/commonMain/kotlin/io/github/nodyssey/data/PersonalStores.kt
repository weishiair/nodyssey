package io.github.nodyssey.data

import io.github.nodyssey.data.local.TitleKeywordDao
import io.github.nodyssey.data.local.TitleKeywordEntity
import io.github.nodyssey.data.local.TitleRegexRules
import io.github.nodyssey.data.local.TrackedThreadDao
import io.github.nodyssey.data.local.TrackedThreadEntity
import io.github.nodyssey.data.local.UserNoteBackupGroupRow
import io.github.nodyssey.data.local.UserNoteBackupNoteRow
import io.github.nodyssey.data.local.UserNoteDao
import io.github.nodyssey.data.local.UserNoteEntity
import io.github.nodyssey.data.local.UserNoteGroupEntity
import io.github.nodyssey.data.local.UserNoteGroupUpdateOutcome
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.model.TitleKeywordKind
import io.github.plaza.core.AppClock
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Semantic tonal role for a note group, mapped to `:designsys` containers in `:ui`.
 *
 * Stored by [name] in Room and backups, so constants may be added but never renamed.
 */
enum class UserNoteGroupTone {
    NEUTRAL,
    PRIMARY,
    SUCCESS,
    WARNING,
    ERROR,
    TERTIARY,
    ;

    companion object {
        fun fromName(name: String?): UserNoteGroupTone =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: NEUTRAL
    }
}

/** One user-defined group in 备注管理. */
data class UserNoteGroup(
    val id: Long,
    val name: String,
    val tone: UserNoteGroupTone,
    val sortOrder: Int,
    val createdAtMillis: Long,
)

/** One noted member row, with optional cached username and group membership. */
data class UserNoteEntry(
    val uid: Long,
    val note: String,
    val userName: String? = null,
    val groupId: Long? = null,
    val updatedAtMillis: Long = 0L,
) {
    val displayName: String?
        get() = userName?.trim()?.takeIf(String::isNotEmpty)
}

/** Outcome of creating or renaming a group. */
sealed interface UserNoteGroupWriteResult {
    data class Saved(val group: UserNoteGroup) : UserNoteGroupWriteResult

    data object BlankName : UserNoteGroupWriteResult

    data object DuplicateName : UserNoteGroupWriteResult
}

/**
 * 备注: the reader's own line about a member, keyed by uid, with optional grouping and local backup.
 *
 * Kept on this device only and never sent anywhere — the site has no such field, and a note is the
 * kind of thing one writes precisely because nobody else will read it.
 */
class UserNoteStore(
    private val dao: UserNoteDao,
    private val clock: AppClock,
) {
    /** Serializes group and backup mutations so rapid taps cannot race past duplicate checks. */
    private val mutationMutex = Mutex()

    /** Every note, as uid → text. One map rather than a lookup per row: a feed draws fifty names. */
    val notes: Flow<Map<Long, String>> = dao.observeAll().map { rows -> rows.associate { it.uid to it.note } }

    /** All noted members, newest updated first. */
    val entries: Flow<List<UserNoteEntry>> = dao.observeAll().map { rows -> rows.map(UserNoteEntity::toModel) }

    /** All custom groups, in user order. */
    val groups: Flow<List<UserNoteGroup>> = dao.observeGroups().map { rows -> rows.map(UserNoteGroupEntity::toModel) }

    /**
     * Saves [note] for [uid]; a blank one deletes it, which is how the editor clears a note.
     * Preserves any existing cached username and group membership on the row.
     */
    suspend fun setNote(
        uid: Long,
        note: String,
    ) {
        val existing = dao.getByUid(uid)
        saveNote(
            uid = uid,
            note = note,
            userName = existing?.userName,
            groupId = existing?.groupId,
        )
    }

    /**
     * Saves [note], [userName], and [groupId] for [uid]; a blank [note] deletes the entry.
     *
     * When [userName] is null or blank, any cached name already stored on the row is kept so an
     * edit opened from a context without a resolved handle never erases it.
     */
    suspend fun saveNote(
        uid: Long,
        note: String,
        userName: String? = null,
        groupId: Long? = null,
    ) {
        val trimmed = note.trim().take(MAX_NOTE_LENGTH)
        if (trimmed.isEmpty()) {
            dao.delete(uid)
            return
        }
        val existing = dao.getByUid(uid)
        val resolvedName =
            userName?.trim()?.takeIf(String::isNotEmpty)
                ?: existing?.userName?.trim()?.takeIf(String::isNotEmpty)
        val validGroupId =
            groupId?.takeIf { target -> dao.listGroups().any { it.id == target } }
        dao.upsert(
            UserNoteEntity(
                uid = uid,
                note = trimmed,
                updatedAtMillis = clock.nowMillis(),
                userName = resolvedName,
                groupId = validGroupId,
            ),
        )
    }

    suspend fun deleteNote(uid: Long) = dao.delete(uid)

    suspend fun createGroup(
        name: String,
        tone: UserNoteGroupTone = UserNoteGroupTone.PRIMARY,
    ): UserNoteGroupWriteResult {
        val normalized = name.trim().take(MAX_GROUP_NAME_LENGTH)
        if (normalized.isEmpty()) return UserNoteGroupWriteResult.BlankName
        return mutationMutex.withLock {
            val inserted =
                dao.insertGroupIfUnique(
                    name = normalized,
                    tone = tone.name,
                    createdAtMillis = clock.nowMillis(),
                ) ?: return@withLock UserNoteGroupWriteResult.DuplicateName
            UserNoteGroupWriteResult.Saved(inserted.toModel())
        }
    }

    suspend fun updateGroup(
        id: Long,
        name: String,
        tone: UserNoteGroupTone,
    ): UserNoteGroupWriteResult {
        val normalized = name.trim().take(MAX_GROUP_NAME_LENGTH)
        if (normalized.isEmpty()) return UserNoteGroupWriteResult.BlankName
        return mutationMutex.withLock {
            when (val outcome = dao.updateGroupIfUnique(id = id, name = normalized, tone = tone.name)) {
                is UserNoteGroupUpdateOutcome.Updated -> UserNoteGroupWriteResult.Saved(outcome.entity.toModel())
                UserNoteGroupUpdateOutcome.NotFound -> UserNoteGroupWriteResult.BlankName
                UserNoteGroupUpdateOutcome.Duplicate -> UserNoteGroupWriteResult.DuplicateName
            }
        }
    }

    /** Deletes a group and moves its members to 未分组 without dropping their notes. */
    suspend fun deleteGroup(id: Long) = mutationMutex.withLock { dao.deleteGroupAndUnassign(id) }

    /**
     * Recovers missing usernames for legacy pre-v22 rows: first from locally cached posts and read
     * marks, then on demand through [fetchName] for anything still unknown.
     */
    suspend fun backfillMissingUserNames(fetchName: suspend (Long) -> String? = { null }) {
        val missing = dao.listAll().filter { it.userName.isNullOrBlank() }.map { it.uid }
        if (missing.isEmpty()) return
        val remaining = missing.toMutableSet()
        missing.chunked(SQLITE_IN_CHUNK).forEach { chunk ->
            val cached =
                buildMap {
                    dao.cachedAuthorNamesFromReadMarks(chunk).forEach { put(it.uid, it.name) }
                    dao.cachedAuthorNamesFromPosts(chunk).forEach { put(it.uid, it.name) }
                }
            cached.forEach { (uid, name) ->
                val trimmed = name.trim()
                if (trimmed.isNotEmpty()) {
                    dao.updateUserNameIfBlank(uid, trimmed)
                    remaining.remove(uid)
                }
            }
        }
        for (uid in remaining) {
            val resolved =
                runCatchingExceptCancellation { fetchName(uid) }
                    .getOrNull()
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
            if (resolved != null) {
                dao.updateUserNameIfBlank(uid, resolved)
            }
        }
    }

    /** Serializes all groups and notes to a portable JSON document the user can save or copy. */
    suspend fun exportBackup(siteSlug: String): String {
        val groups = dao.listGroups()
        val groupNamesById = groups.associate { it.id to it.name }
        val notes = dao.listAll()
        return UserNoteBackup.encode(
            UserNoteBackup(
                version = UserNoteBackup.VERSION,
                site = siteSlug,
                exportedAtMillis = clock.nowMillis(),
                groups = groups.map { UserNoteBackup.Group(name = it.name, tone = UserNoteGroupTone.fromName(it.tone).name) },
                notes =
                notes.map { row ->
                    UserNoteBackup.Note(
                        uid = row.uid,
                        userName = row.userName?.trim()?.takeIf(String::isNotEmpty),
                        note = row.note,
                        group = row.groupId?.let(groupNamesById::get),
                        updatedAtMillis = row.updatedAtMillis,
                    )
                },
            ),
        )
    }

    /**
     * Validates and atomically merges a JSON backup into the local store.
     *
     * Rejects backups belonging to another site so overlapping UIDs across NodeSeek and DeepFlood
     * never overwrite the wrong members. Groups match by case-insensitive name without duplicating;
     * notes merge by uid, keeping any existing username when the backup lacked one.
     */
    suspend fun importBackup(
        raw: String,
        expectedSiteSlug: String,
    ): UserNoteBackupImportOutcome {
        val backup = UserNoteBackup.decode(raw) ?: return UserNoteBackupImportOutcome.InvalidBackup
        val backupSite = backup.site?.trim()?.takeIf(String::isNotEmpty)
            ?: return UserNoteBackupImportOutcome.InvalidBackup
        if (!backupSite.equals(expectedSiteSlug.trim(), ignoreCase = true)) {
            return UserNoteBackupImportOutcome.SiteMismatch(backupSite)
        }
        val normalizedGroups =
            backup.groups.mapNotNull { group ->
                val name = group.name.trim().take(MAX_GROUP_NAME_LENGTH).takeIf(String::isNotEmpty) ?: return@mapNotNull null
                UserNoteBackupGroupRow(name = name, tone = UserNoteGroupTone.fromName(group.tone).name)
            }
        val seenUids = mutableSetOf<Long>()
        val normalizedNotes =
            backup.notes.mapNotNull { item ->
                if (item.uid <= 0L || !seenUids.add(item.uid)) return@mapNotNull null
                val trimmedNote = item.note.trim().take(MAX_NOTE_LENGTH)
                if (trimmedNote.isEmpty()) return@mapNotNull null
                val normalizedGroup = item.group?.trim()?.take(MAX_GROUP_NAME_LENGTH)?.takeIf(String::isNotEmpty)
                val normalizedUser = item.userName?.trim()?.takeIf(String::isNotEmpty)
                UserNoteBackupNoteRow(
                    uid = item.uid,
                    userName = normalizedUser,
                    note = trimmedNote,
                    groupName = normalizedGroup,
                    updatedAtMillis = item.updatedAtMillis?.takeIf { it > 0L },
                )
            }
        val counts =
            mutationMutex.withLock {
                dao.importBackupAtomically(
                    groups = normalizedGroups,
                    notes = normalizedNotes,
                    defaultTone = UserNoteGroupTone.NEUTRAL.name,
                    nowMillis = clock.nowMillis(),
                )
            }
        return UserNoteBackupImportOutcome.Imported(
            UserNoteImportResult(
                importedNotes = counts.importedNotes,
                importedGroups = counts.importedGroups,
            ),
        )
    }

    companion object {
        /** A tag beside a name, not a diary — long enough for "出过两次鸽子，慎重". */
        const val MAX_NOTE_LENGTH = 40

        /** Short enough to fit in a filter chip and a group header without truncating. */
        const val MAX_GROUP_NAME_LENGTH = 16

        private const val SQLITE_IN_CHUNK = 500
    }
}

private fun UserNoteEntity.toModel() =
    UserNoteEntry(
        uid = uid,
        note = note,
        userName = userName,
        groupId = groupId,
        updatedAtMillis = updatedAtMillis,
    )

private fun UserNoteGroupEntity.toModel() =
    UserNoteGroup(
        id = id,
        name = name,
        tone = UserNoteGroupTone.fromName(tone),
        sortOrder = sortOrder,
        createdAtMillis = createdAtMillis,
    )

/**
 * The words the reader watches thread titles for — to hide them ([TitleKeywordKind.BLOCK]) or to be
 * told about them ([TitleKeywordKind.ALERT]).
 *
 * Stored lower-cased, because that is the form the feed query and the alert poll both match against.
 */
class TitleKeywordStore(
    private val dao: TitleKeywordDao,
    private val clock: AppClock,
) {
    fun keywords(kind: TitleKeywordKind): Flow<List<String>> = dao.observe(kind).map { rows -> rows.map { it.keyword } }

    suspend fun current(kind: TitleKeywordKind): List<String> = dao.list(kind).map { it.keyword }

    /** False when [keyword] is blank once normalized — nothing was added. */
    suspend fun add(
        kind: TitleKeywordKind,
        keyword: String,
    ): Boolean {
        val normalized = normalizeKeyword(keyword) ?: return false
        dao.insert(TitleKeywordEntity(kind = kind, keyword = normalized, addedAtMillis = clock.nowMillis()))
        return true
    }

    suspend fun remove(
        kind: TitleKeywordKind,
        keyword: String,
    ) = dao.delete(kind, keyword)

    /** 屏蔽 › 标题: the plain keywords and the patterns together, in the order they were added. */
    val blockRules: Flow<List<TitleBlockRule>> =
        dao.observeBlockRules().map { rows ->
            rows.map { TitleBlockRule(text = it.keyword, isRegex = it.kind == TitleKeywordKind.BLOCK_REGEX) }
        }

    /**
     * Adds a 标题屏蔽 rule. False when there is nothing to add or, for a pattern, when it does not
     * compile — the caller says so rather than storing a rule that can never match.
     */
    suspend fun addBlockRule(
        text: String,
        isRegex: Boolean,
    ): Boolean {
        if (!isRegex) return add(TitleKeywordKind.BLOCK, text)
        val pattern = normalizePattern(text) ?: return false
        dao.insert(TitleKeywordEntity(kind = TitleKeywordKind.BLOCK_REGEX, keyword = pattern, addedAtMillis = clock.nowMillis()))
        rebuildRegexHits()
        return true
    }

    suspend fun removeBlockRule(rule: TitleBlockRule) {
        if (!rule.isRegex) return remove(TitleKeywordKind.BLOCK, rule.text)
        dao.delete(TitleKeywordKind.BLOCK_REGEX, rule.text)
        rebuildRegexHits()
    }

    private suspend fun rebuildRegexHits() =
        dao.rebuildRegexHits(TitleRegexRules(current(TitleKeywordKind.BLOCK_REGEX)))

    companion object {
        const val MAX_KEYWORD_LENGTH = 30
        const val MAX_PATTERN_LENGTH = 200

        /** The stored form of a pattern, or null when it is blank or does not compile. */
        fun normalizePattern(pattern: String): String? =
            pattern.trim().take(MAX_PATTERN_LENGTH).takeIf { it.isNotEmpty() && TitleRegexRules.compileOrNull(it) != null }

        /** The stored form of [keyword], or null when there is nothing left of it to match. */
        fun normalizeKeyword(keyword: String): String? = keyword.trim().lowercase().take(MAX_KEYWORD_LENGTH).ifEmpty { null }
    }
}

/** One 标题屏蔽 rule: a word a title must contain, or a pattern it must match. */
data class TitleBlockRule(
    val text: String,
    val isRegex: Boolean,
)

/**
 * A followed thread. [lastKnownCount] is the reply count the reader has been told about; negative
 * while it is not known yet — see [TrackedThreadStore.track].
 */
data class TrackedThread(
    val postId: Long,
    val title: String,
    val lastKnownCount: Int,
    val authorName: String? = null,
    val categoryTitle: String? = null,
    val categorySlug: String? = null,
)

/** 追踪新回复 — the threads the reader wants to hear about, and how far they have been told. */
class TrackedThreadStore(
    private val dao: TrackedThreadDao,
    private val clock: AppClock,
) {
    val tracked: Flow<List<TrackedThread>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    fun isTracked(postId: Long): Flow<Boolean> = dao.observeIsTracked(postId)

    suspend fun all(): List<TrackedThread> = dao.all().map { it.toModel() }

    /**
     * False when the list is already at [MAX_TRACKED] and nothing was added.
     *
     * [commentCount] is null when the caller cannot know the total — a thread read from page 1 of 40
     * has seen ten floors, not four hundred. The next poll then takes the count it finds as the
     * baseline instead of announcing four hundred new replies.
     */
    suspend fun track(
        postId: Long,
        title: String,
        commentCount: Int?,
        authorName: String? = null,
        categoryTitle: String? = null,
        categorySlug: String? = null,
    ): Boolean {
        if (dao.count() >= MAX_TRACKED) return false
        dao.upsert(
            TrackedThreadEntity(
                postId = postId,
                title = title,
                lastKnownCount = commentCount ?: UNKNOWN_COUNT,
                addedAtMillis = clock.nowMillis(),
                authorName = authorName,
                categoryTitle = categoryTitle,
                categorySlug = categorySlug,
            ),
        )
        return true
    }

    suspend fun untrack(postId: Long) = dao.delete(postId)

    /** What a list row said about a followed thread, for the parts of its row still blank. */
    suspend fun fillSnapshot(post: PostSummary) = dao.fillSnapshot(post.postId, post.authorName, post.categoryTitle, post.categorySlug)

    /** The reader now knows about [count] replies — by a notification, or by reading the thread. */
    suspend fun advance(
        postId: Long,
        count: Int,
    ) = dao.advance(postId, count)

    companion object {
        const val MAX_TRACKED = 50

        /** [TrackedThread.lastKnownCount] before any count has been seen. */
        const val UNKNOWN_COUNT = -1
    }
}

private fun TrackedThreadEntity.toModel() = TrackedThread(postId, title, lastKnownCount, authorName, categoryTitle, categorySlug)
