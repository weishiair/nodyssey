package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.data.FakePostRemoteDataSource
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The screen is handed [ReadingViewCache]'s projection rather than [readingView]'s, so the two must
 * never disagree. A projection kept past a change to something it reads would draw floors in an old
 * order, or leave the author filter's counter on a number from before the count arrived.
 */
class ReadingViewCacheTest {
    private fun floor(number: Int, hot: Boolean = false, author: Long = 8) =
        FakePostRemoteDataSource.content("floor $number").copy(
            commentId = number.toLong(),
            floor = "#$number",
            isHot = hot,
            authorUid = author,
        )

    // Out of reading order on purpose — the featured #3 belongs first — so the projection is a
    // reordered copy rather than the state handed back as it came.
    private val thread =
        PostDetailUiState(
            postId = 42,
            body = FakePostRemoteDataSource.content("body").copy(authorUid = 7),
            comments = listOf(floor(2, author = 7), floor(1), floor(3, hot = true), floor(4, author = 7)),
            commentPages = listOf(1, 1, 1, 1),
            lastLoadedPage = 1,
            totalPages = 2,
            hasNextPage = true,
        )

    @Test
    fun `every update gets the projection a fresh sort would give`() {
        val cache = ReadingViewCache()
        val updates =
            listOf(
                thread,
                thread.copy(isLoadingAuthorInfo = true),
                thread.copy(onlyAuthor = true),
                thread.copy(onlyAuthor = true, lastFloor = 40),
                thread.copy(
                    comments = thread.comments + floor(11, author = 7),
                    commentPages = thread.commentPages + 2,
                    lastLoadedPage = 2,
                    hasNextPage = false,
                ),
            )
        for (state in updates) assertEquals(state.readingView(), cache.viewOf(state))
    }
}
