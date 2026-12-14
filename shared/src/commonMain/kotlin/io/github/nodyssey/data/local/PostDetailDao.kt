package io.github.nodyssey.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.PostReactions
import io.github.nodyssey.model.ThreadSnapshot
import kotlinx.coroutines.flow.Flow

/** Keep the JSON intact until the collector can compare it with the previous emission. */
data class CachedThread(
    val postId: Long,
    val title: String,
    val body: String?,
    val totalPages: Int,
    val firstLoadedPage: Int,
    @ColumnInfo(name = "loadedPages") val lastLoadedPage: Int,
    val collected: Boolean?,
    val collectionCount: Int?,
    val isAwarded: Boolean?,
    val cachedAtMillis: Long,
    @Relation(parentColumn = "postId", entityColumn = "postId", entity = CommentEntity::class)
    val comments: List<CachedComment>,
)

data class CachedComment(
    val postId: Long,
    val page: Int,
    val position: Int,
    val content: String,
)

private val commentOrder = compareBy<CachedComment>({ it.page }, { it.position })

/**
 * One cache per thread collector, bounded by the current window. Room invalidates the entire
 * relation even on a single reaction. Compare the JSON before decoding rich content;
 * a featured copy and its original can share an id but have different badges.
 */
internal class ThreadSnapshotDecoder(
    private val decodeContent: (String) -> PostContent = RichContentConverters()::jsonToContent,
) {
    private class Floor(val json: String, val content: PostContent)

    private var body: Floor? = null
    private var comments = emptyMap<Pair<Int, Int>, Floor>()

    private fun decodeFloor(json: String, previous: Floor?): Floor =
        previous?.takeIf { it.json == json } ?: Floor(json, decodeContent(json))

    fun decode(row: CachedThread?): ThreadSnapshot? {
        if (row == null) {
            body = null
            comments = emptyMap()
            return null
        }
        body = row.body?.let { decodeFloor(it, body) }
        val ordered = row.comments.sortedWith(commentOrder)
        val next = HashMap<Pair<Int, Int>, Floor>(ordered.size)
        val content = ArrayList<PostContent>(ordered.size)
        val pages = ArrayList<Int>(ordered.size)
        for (comment in ordered) {
            val key = comment.page to comment.position
            val floor = decodeFloor(comment.content, comments[key])
            next[key] = floor
            content.add(floor.content)
            pages.add(comment.page)
        }
        comments = next
        return ThreadSnapshot(
            postId = row.postId,
            title = row.title,
            body = body?.content,
            comments = content,
            commentPages = pages,
            firstLoadedPage = row.firstLoadedPage,
            lastLoadedPage = row.lastLoadedPage,
            totalPages = row.totalPages,
            cachedAtMillis = row.cachedAtMillis,
            collected = row.collected,
            collectionCount = row.collectionCount,
            isAwarded = row.isAwarded,
        )
    }
}

// Older builds cached framed 404s as fresh threads. A later page may have replies but no body.
private const val READABLE_THREAD = """
    SELECT * FROM post_details WHERE postId = :postId
    AND (body IS NOT NULL OR EXISTS (SELECT 1 FROM post_comments WHERE postId = :postId))
"""

@Dao
interface PostDetailDao {
    @Transaction
    @Query(READABLE_THREAD)
    fun observeThread(postId: Long): Flow<CachedThread?>

    @Query(READABLE_THREAD)
    suspend fun findDetail(postId: Long): PostDetailEntity?

    /**
     * Writes one fetched comment page into the thread.
     *
     * Three rules, each of which was a bug waiting to happen:
     *
     * - **A null [body] preserves the stored one.** NodeSeek renders the opening post on page 1
     *   only, so appending page 2 would otherwise blank out the post the user is reading.
     * - **[replacesWindow] decides what survives.** A *refresh* — the first read of a thread, a retry,
     *   or a jump to a page nowhere near the cached ones — makes [page] the whole of the cache. Every
     *   other page goes, because a deleted comment shifts every floor after it up by one and the
     *   pages either side of it now describe content that has moved. An *extend* — the next page as
     *   the reader scrolls, or the previous one as they page back — replaces only itself.
     * - **[PostDetailEntity.firstLoadedPage]..[PostDetailEntity.lastLoadedPage] stays contiguous.**
     *   An extend may only widen the window by adjoining it; a page with a gap between it and the
     *   window is not an extend at all and is stored as a refresh, or the list would read as one
     *   scroll while silently skipping the floors in between.
     */
    @Transaction
    suspend fun saveThreadPage(
        postId: Long,
        title: String,
        body: PostContent?,
        totalPages: Int,
        page: Int,
        comments: List<CommentEntity>,
        nowMillis: Long,
        replacesWindow: Boolean,
        collected: Boolean? = null,
        collectionCount: Int? = null,
        isAwarded: Boolean? = null,
    ) {
        val existing = findDetail(postId)
        val replaces =
            replacesWindow ||
                existing == null ||
                page < existing.firstLoadedPage - 1 ||
                page > existing.lastLoadedPage + 1
        upsertDetail(
            PostDetailEntity(
                postId = postId,
                title = title.ifBlank { existing?.title.orEmpty() },
                body = body ?: existing?.body,
                totalPages = totalPages,
                firstLoadedPage = if (replaces) page else minOf(existing.firstLoadedPage, page),
                lastLoadedPage = if (replaces) page else maxOf(existing.lastLoadedPage, page),
                // Same rule as [body]: a page that said nothing about the collection must not erase
                // what an earlier page did say. Every page observed so far carries these, but the
                // fallback costs nothing and is the difference between a stale star and a missing one.
                collected = collected ?: existing?.collected,
                collectionCount = collectionCount ?: existing?.collectionCount,
                // Same rule again, and here it is the load-bearing one: only page 1 carries the 加精
                // corner, so a scroll into page 2 would otherwise unmark the thread on screen.
                isAwarded = isAwarded ?: existing?.isAwarded,
                cachedAtMillis = nowMillis,
            ),
        )
        if (replaces) deleteAllComments(postId) else deleteCommentPage(postId, page)
        upsertComments(comments)
    }

    /**
     * Applies [transform] to one floor's tallies, in a transaction.
     *
     * Read-modify-write rather than a targeted `UPDATE`: a floor is stored as a serialized
     * [PostContent] blob, so there is no tally column to set and no `commentId` column to match on.
     * The transaction is what keeps two reactions sent in quick succession from each writing back a
     * copy of the row they read, dropping whichever landed first.
     *
     * The opening post is a floor too — it lives on [PostDetailEntity.body] and carries its own
     * `commentId`, so it is checked before the comment rows. A [commentId] matching neither is a
     * no-op: the thread was re-fetched or trimmed while the request was in flight, and the answer we
     * are holding no longer describes anything on screen.
     */
    @Transaction
    suspend fun updateReactions(
        postId: Long,
        commentId: Long,
        transform: (PostReactions?) -> PostReactions,
    ) {
        val detail = findDetail(postId) ?: return
        val body = detail.body
        if (body != null && body.commentId == commentId) {
            upsertDetail(detail.copy(body = body.copy(reactions = transform(body.reactions))))
            return
        }
        val rows = matchingComments(postId, commentId)
        upsertComments(rows.map { it.copy(content = it.content.copy(reactions = transform(it.content.reactions))) })
    }

    /**
     * Writes back a collection toggle the site accepted.
     *
     * A targeted `UPDATE` rather than [updateReactions]' read-modify-write, because collection state
     * lives in its own columns instead of inside a serialized [PostContent]. No row means the thread
     * was trimmed while the request was in flight, and there is nothing left to correct.
     */
    @Query("UPDATE post_details SET collected = :collected, collectionCount = :count WHERE postId = :postId")
    suspend fun updateCollection(
        postId: Long,
        collected: Boolean,
        count: Int?,
    )

    // Android's system SQLite need not have JSON functions. Narrow the rows before Room decodes
    // them, then match the actual id: the same digits may occur in a quote or a longer id.
    @Query("SELECT * FROM post_comments WHERE postId = :postId AND instr(content, CAST(:commentId AS TEXT)) > 0")
    suspend fun findCommentCandidates(postId: Long, commentId: Long): List<CommentEntity>

    private suspend fun matchingComments(postId: Long, commentId: Long): List<CommentEntity> =
        findCommentCandidates(postId, commentId).filter { it.content.commentId == commentId }

    /** Keep an accepted write visible even if the following page-1 read fails. */
    @Transaction
    suspend fun updateCommentPin(postId: Long, commentId: Long, pinned: Boolean) {
        val detail = findDetail(postId) ?: return
        // Pinning changes page membership. The old window stays readable, but is no longer fresh.
        upsertDetail(detail.copy(cachedAtMillis = 0))
        val rows = matchingComments(postId, commentId)
        upsertComments(rows.map { it.copy(content = it.content.copy(isPinned = pinned)) })
    }

    @Upsert
    suspend fun upsertDetail(detail: PostDetailEntity)

    @Upsert
    suspend fun upsertComments(comments: List<CommentEntity>)

    @Query("DELETE FROM post_comments WHERE postId = :postId")
    suspend fun deleteAllComments(postId: Long)

    @Query("DELETE FROM post_comments WHERE postId = :postId AND page = :page")
    suspend fun deleteCommentPage(
        postId: Long,
        page: Int,
    )

    /** Withdraws the freshness claim on every cached thread, keeping the content readable meanwhile. */
    @Query("UPDATE post_details SET cachedAtMillis = 0")
    suspend fun expireAllThreads()

    @Query("DELETE FROM post_details")
    suspend fun clearAllThreads()

    /** Keeps the [keep] most recently read threads and drops the rest, so the cache stays bounded. */
    @Query(
        """
        DELETE FROM post_details
        WHERE postId NOT IN (
            SELECT postId FROM post_details ORDER BY cachedAtMillis DESC LIMIT :keep
        )
        """,
    )
    suspend fun trimTo(keep: Int)
}
