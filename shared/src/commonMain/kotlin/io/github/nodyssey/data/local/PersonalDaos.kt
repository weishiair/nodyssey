package io.github.nodyssey.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.nodyssey.model.TitleKeywordKind
import kotlinx.coroutines.flow.Flow

@Dao
interface UserNoteDao {
    @Query("SELECT * FROM user_notes ORDER BY updatedAtMillis DESC, uid ASC")
    fun observeAll(): Flow<List<UserNoteEntity>>

    @Query("SELECT * FROM user_notes ORDER BY updatedAtMillis DESC, uid ASC")
    suspend fun listAll(): List<UserNoteEntity>

    @Query("SELECT * FROM user_notes WHERE uid = :uid")
    suspend fun getByUid(uid: Long): UserNoteEntity?

    @Upsert
    suspend fun upsert(note: UserNoteEntity)

    @Upsert
    suspend fun upsertAll(notes: List<UserNoteEntity>)

    @Query("DELETE FROM user_notes WHERE uid = :uid")
    suspend fun delete(uid: Long)

    @Query(
        """
        UPDATE user_notes
        SET userName = :userName
        WHERE uid = :uid AND (userName IS NULL OR TRIM(userName) = '')
        """,
    )
    suspend fun updateUserNameIfBlank(
        uid: Long,
        userName: String,
    )

    @Query("UPDATE user_notes SET groupId = NULL WHERE groupId = :groupId")
    suspend fun clearGroupFromNotes(groupId: Long)

    @Query("SELECT * FROM user_note_groups ORDER BY sortOrder ASC, id ASC")
    fun observeGroups(): Flow<List<UserNoteGroupEntity>>

    @Query("SELECT * FROM user_note_groups ORDER BY sortOrder ASC, id ASC")
    suspend fun listGroups(): List<UserNoteGroupEntity>

    @Query("SELECT COALESCE(MAX(sortOrder) + 1, 0) FROM user_note_groups")
    suspend fun nextGroupSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGroup(group: UserNoteGroupEntity): Long

    @Query("UPDATE user_note_groups SET name = :name, tone = :tone WHERE id = :id")
    suspend fun updateGroup(
        id: Long,
        name: String,
        tone: String,
    )

    @Query("DELETE FROM user_note_groups WHERE id = :id")
    suspend fun deleteGroupRow(id: Long)

    /** Deleting a group unassigns its members rather than deleting their notes. */
    @Transaction
    suspend fun deleteGroupAndUnassign(id: Long) {
        clearGroupFromNotes(id)
        deleteGroupRow(id)
    }

    /** Inserts a new group only when no case-insensitive duplicate already exists. */
    @Transaction
    suspend fun insertGroupIfUnique(
        name: String,
        tone: String,
        createdAtMillis: Long,
    ): UserNoteGroupEntity? {
        if (listGroups().any { it.name.equals(name, ignoreCase = true) }) return null
        val sortOrder = nextGroupSortOrder()
        val id =
            insertGroup(
                UserNoteGroupEntity(
                    name = name,
                    tone = tone,
                    sortOrder = sortOrder,
                    createdAtMillis = createdAtMillis,
                ),
            )
        return UserNoteGroupEntity(
            id = id,
            name = name,
            tone = tone,
            sortOrder = sortOrder,
            createdAtMillis = createdAtMillis,
        )
    }

    /** Updates a group's name and tone inside a transaction so duplicate checks cannot race. */
    @Transaction
    suspend fun updateGroupIfUnique(
        id: Long,
        name: String,
        tone: String,
    ): UserNoteGroupUpdateOutcome {
        val existing = listGroups()
        val current = existing.firstOrNull { it.id == id } ?: return UserNoteGroupUpdateOutcome.NotFound
        if (existing.any { it.id != id && it.name.equals(name, ignoreCase = true) }) {
            return UserNoteGroupUpdateOutcome.Duplicate
        }
        updateGroup(id = id, name = name, tone = tone)
        return UserNoteGroupUpdateOutcome.Updated(current.copy(name = name, tone = tone))
    }

    /** Atomically creates missing backup groups and upserts all valid notes in one transaction. */
    @Transaction
    suspend fun importBackupAtomically(
        groups: List<UserNoteBackupGroupRow>,
        notes: List<UserNoteBackupNoteRow>,
        defaultTone: String,
        nowMillis: Long,
    ): UserNoteBackupMergeCounts {
        val groupIdByLowerName =
            listGroups().associate { it.name.trim().lowercase() to it.id }.toMutableMap()
        var nextOrder = nextGroupSortOrder()
        var createdGroups = 0

        suspend fun ensureGroup(
            normalizedName: String?,
            tone: String,
        ): Long? {
            if (normalizedName == null) return null
            val key = normalizedName.lowercase()
            groupIdByLowerName[key]?.let { return it }
            val id =
                insertGroup(
                    UserNoteGroupEntity(
                        name = normalizedName,
                        tone = tone,
                        sortOrder = nextOrder++,
                        createdAtMillis = nowMillis,
                    ),
                )
            groupIdByLowerName[key] = id
            createdGroups++
            return id
        }

        groups.forEach { group ->
            ensureGroup(group.name, group.tone)
        }

        val existingNotesByUid = listAll().associateBy { it.uid }
        val toUpsert =
            notes.map { item ->
                val groupId = ensureGroup(item.groupName, defaultTone)
                val existing = existingNotesByUid[item.uid]
                val resolvedName =
                    item.userName
                        ?: existing?.userName?.trim()?.takeIf(String::isNotEmpty)
                UserNoteEntity(
                    uid = item.uid,
                    note = item.note,
                    updatedAtMillis = item.updatedAtMillis ?: nowMillis,
                    userName = resolvedName,
                    groupId = groupId,
                )
            }
        if (toUpsert.isNotEmpty()) {
            upsertAll(toUpsert)
        }
        return UserNoteBackupMergeCounts(importedNotes = toUpsert.size, importedGroups = createdGroups)
    }

    @Query(
        """
        SELECT authorUid AS uid, authorName AS name
        FROM posts
        WHERE authorUid IN (:uids) AND authorName != ''
        GROUP BY authorUid
        """,
    )
    suspend fun cachedAuthorNamesFromPosts(uids: List<Long>): List<CachedAuthorName>

    @Query(
        """
        SELECT authorUid AS uid, authorName AS name
        FROM post_read_marks
        WHERE authorUid IN (:uids) AND authorName IS NOT NULL AND authorName != ''
        GROUP BY authorUid
        """,
    )
    suspend fun cachedAuthorNamesFromReadMarks(uids: List<Long>): List<CachedAuthorName>
}

sealed interface UserNoteGroupUpdateOutcome {
    data class Updated(val entity: UserNoteGroupEntity) : UserNoteGroupUpdateOutcome

    data object NotFound : UserNoteGroupUpdateOutcome

    data object Duplicate : UserNoteGroupUpdateOutcome
}

data class UserNoteBackupGroupRow(
    val name: String,
    val tone: String,
)

data class UserNoteBackupNoteRow(
    val uid: Long,
    val userName: String?,
    val note: String,
    val groupName: String?,
    val updatedAtMillis: Long?,
)

data class UserNoteBackupMergeCounts(
    val importedNotes: Int,
    val importedGroups: Int,
)

data class CachedAuthorName(
    val uid: Long,
    val name: String,
)

@Dao
interface TitleKeywordDao {
    @Query("SELECT * FROM title_keywords WHERE kind = :kind ORDER BY addedAtMillis ASC")
    fun observe(kind: TitleKeywordKind): Flow<List<TitleKeywordEntity>>

    @Query("SELECT * FROM title_keywords WHERE kind = :kind ORDER BY addedAtMillis ASC")
    suspend fun list(kind: TitleKeywordKind): List<TitleKeywordEntity>

    /** Ignoring a duplicate keeps the original's place in the list rather than moving it to the end. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(keyword: TitleKeywordEntity)

    @Query("DELETE FROM title_keywords WHERE kind = :kind AND keyword = :keyword")
    suspend fun delete(
        kind: TitleKeywordKind,
        keyword: String,
    )

    /** Both kinds of 标题屏蔽 rule, oldest first — the one list the 屏蔽 › 标题 tab draws. */
    @Query("SELECT * FROM title_keywords WHERE kind IN ('BLOCK', 'BLOCK_REGEX') ORDER BY addedAtMillis ASC")
    fun observeBlockRules(): Flow<List<TitleKeywordEntity>>

    @Query("SELECT postId, title FROM posts")
    suspend fun postTitles(): List<PostTitle>

    @Query("DELETE FROM title_regex_hits")
    suspend fun clearRegexHits()

    @Query("DELETE FROM title_regex_hits WHERE postId IN (:postIds)")
    suspend fun deleteRegexHits(postIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRegexHits(hits: List<TitleRegexHitEntity>)

    /**
     * Re-matches every cached title against [rules] in one transaction, so the feed never re-queries
     * between the old hits going and the new ones landing — that would flash every hidden row.
     */
    @Transaction
    suspend fun rebuildRegexHits(rules: TitleRegexRules) {
        clearRegexHits()
        if (rules.isEmpty) return
        insertRegexHits(postTitles().filter { rules.matches(it.title) }.map { TitleRegexHitEntity(it.postId) })
    }
}

data class PostTitle(
    val postId: Long,
    val title: String,
)

@Dao
interface TrackedThreadDao {
    @Query("SELECT * FROM tracked_threads ORDER BY addedAtMillis DESC")
    fun observeAll(): Flow<List<TrackedThreadEntity>>

    @Query("SELECT * FROM tracked_threads")
    suspend fun all(): List<TrackedThreadEntity>

    @Query("SELECT COUNT(*) FROM tracked_threads")
    suspend fun count(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM tracked_threads WHERE postId = :postId)")
    fun observeIsTracked(postId: Long): Flow<Boolean>

    @Upsert
    suspend fun upsert(thread: TrackedThreadEntity)

    @Query("DELETE FROM tracked_threads WHERE postId = :postId")
    suspend fun delete(postId: Long)

    /** Fills in what the row does not know yet; never overwrites what it does. */
    @Query(
        """
        UPDATE tracked_threads SET
            authorName = COALESCE(authorName, :authorName),
            categoryTitle = COALESCE(categoryTitle, :categoryTitle),
            categorySlug = COALESCE(categorySlug, :categorySlug)
        WHERE postId = :postId
        """,
    )
    suspend fun fillSnapshot(
        postId: Long,
        authorName: String?,
        categoryTitle: String?,
        categorySlug: String?,
    )

    /** Only ever forwards: a stale count arriving late must not re-arm a notification already sent. */
    @Query("UPDATE tracked_threads SET lastKnownCount = :count WHERE postId = :postId AND lastKnownCount < :count")
    suspend fun advance(
        postId: Long,
        count: Int,
    )
}
