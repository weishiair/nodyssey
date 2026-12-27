package io.github.nodyssey.ui.postdetail

import io.github.nodyssey.data.FakePostRemoteDataSource
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.InlineStyle
import io.github.plaza.core.richtext.RichNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies opening-post segmentation for both single-paragraph line-break walls and multi-block
 * long posts, and checks that lazy-list keys and page jumps account for the variable header count.
 */
class OpeningPostSegmentsTest {
    private fun stateWithBody(
        nodes: List<RichNode>,
        firstLoadedPage: Int = 1,
        onlyAuthor: Boolean = false,
        isBlocked: Boolean = false,
        showBlockedContent: Boolean = false,
    ): PostDetailUiState {
        val body =
            FakePostRemoteDataSource.content("opening").copy(
                commentId = 100L,
                floor = "#0",
                authorUid = 7L,
                nodes = nodes,
                isBlocked = isBlocked,
            )
        val comments =
            listOf(
                FakePostRemoteDataSource.content("reply 1").copy(commentId = 1L, floor = "#1", authorUid = 8L),
                FakePostRemoteDataSource.content("reply 11").copy(commentId = 11L, floor = "#11", authorUid = 9L),
            )
        return PostDetailUiState(
            postId = 1155324L,
            body = body,
            comments = comments,
            commentPages = listOf(1, 2),
            firstLoadedPage = firstLoadedPage,
            lastLoadedPage = 2,
            totalPages = 2,
            hasNextPage = false,
            onlyAuthor = onlyAuthor,
            showBlockedContent = showBlockedContent,
        )
    }

    @Test
    fun `single paragraph with many hard breaks splits into bounded segments without losing content`() {
        val lineCount = 120
        val inlines = buildList {
            for (i in 1..lineCount) {
                if (i == 50) {
                    add(InlineNode.Link("link-$i", "https://example.com/$i"))
                } else {
                    add(InlineNode.Text("line-$i"))
                }
                if (i < lineCount) add(InlineNode.LineBreak)
            }
        }
        val state = stateWithBody(listOf(RichNode.Paragraph(inlines)))
        val index = ReadingIndex(state)
        val segments = index.openingSegments

        assertTrue("Expected multiple segments, got ${segments.size}", segments.size >= 4)
        assertEquals("body", segments.first().key)
        assertEquals("body:1", segments[1].key)
        assertTrue(segments.first().isFirst)
        assertTrue(segments.last().isLast)
        assertTrue(segments.drop(1).all { it.topGapDp == 0 })

        val flattenedText = segments.flatMap { seg ->
            seg.nodes.filterIsInstance<RichNode.Paragraph>().flatMap { p ->
                p.inlines.mapNotNull { inline ->
                    when (inline) {
                        is InlineNode.Text -> inline.text
                        is InlineNode.Link -> inline.text
                        else -> null
                    }
                }
            }
        }
        assertEquals((1..lineCount).map { if (it == 50) "link-$it" else "line-$it" }, flattenedText)

        // List keys and page-2 index must shift by the actual opening segment count + comments header.
        val keys = state.readingItemKeys(index)
        assertEquals(segments.size + 1, index.headerItemCount)
        assertEquals("comments-header", keys[segments.size])
        assertEquals(1L, keys[index.headerItemCount])
        assertEquals(11L, keys[index.headerItemCount + 1])
        assertEquals(segments.size, keys.indexOf("comments-header"))
        assertEquals(1, keys.indexOf("body:1"))
        assertEquals(index.headerItemCount + 1, state.firstIndexOfPage(2, index))
    }

    @Test
    fun `embedded newlines inside a single text node also split cleanly while preserving style`() {
        val bold = InlineStyle(bold = true)
        val text = (1..90).joinToString("\n") { "row-$it" }
        val state = stateWithBody(listOf(RichNode.Paragraph(listOf(InlineNode.Text(text, bold)))))
        val segments = state.openingPostSegments()

        assertTrue("Expected multiple segments, got ${segments.size}", segments.size >= 3)
        val recovered = segments.flatMap { seg ->
            seg.nodes.filterIsInstance<RichNode.Paragraph>().flatMap { p ->
                p.inlines.filterIsInstance<InlineNode.Text>()
            }
        }
        assertEquals((1..90).map { "row-$it" }, recovered.map { it.text })
        assertTrue(recovered.all { it.style == bold })
    }

    @Test
    fun `many separate short paragraphs split into bounded segments with preserved block spacing`() {
        val blocks = (1..60).map { i ->
            if (i == 25) {
                RichNode.Heading(2, listOf(InlineNode.Text("Section $i")))
            } else {
                RichNode.Paragraph(listOf(InlineNode.Text("Paragraph $i")))
            }
        }
        val state = stateWithBody(blocks)
        val segments = state.openingPostSegments()

        assertTrue("Expected multiple segments for 60 separate blocks, got ${segments.size}", segments.size >= 4)
        assertEquals(blocks, segments.flatMap { it.nodes })
        // Split boundaries between top-level blocks keep non-zero vertical rhythm.
        assertTrue(segments.drop(1).all { it.topGapDp in setOf(6, 10, 18) })
    }

    @Test
    fun `adjacent block images stay in one segment so image flows are not torn apart`() {
        val prefix = (1..10).map { RichNode.Paragraph(listOf(InlineNode.Text("intro-$it"))) }
        val badges = (1..6).map { RichNode.BlockImage("https://example.com/badge-$it.png", "b$it") }
        val suffix = (1..12).map { RichNode.Paragraph(listOf(InlineNode.Text("outro-$it"))) }
        val state = stateWithBody(prefix + badges + suffix)
        val segments = state.openingPostSegments()

        assertTrue(segments.size >= 2)
        val badgeOwners = segments.filter { seg -> seg.nodes.any { it is RichNode.BlockImage } }
        assertEquals("All consecutive BlockImages must remain in one segment", 1, badgeOwners.size)
        assertEquals(badges, badgeOwners.single().nodes.filterIsInstance<RichNode.BlockImage>())
    }

    @Test
    fun `later page, author filter and blocked opening post keep a single header item`() {
        val longInlines = buildList {
            for (i in 1..100) {
                add(InlineNode.Text("line-$i"))
                if (i < 100) add(InlineNode.LineBreak)
            }
        }
        val nodes = listOf(RichNode.Paragraph(longInlines))

        val page2 = stateWithBody(nodes, firstLoadedPage = 2)
        val page2Index = ReadingIndex(page2)
        assertEquals(1, page2Index.openingSegments.size)
        assertEquals(2, page2Index.headerItemCount)
        assertEquals(2, page2.firstIndexOfPage(2, page2Index))

        val authorOnly = stateWithBody(nodes, onlyAuthor = true)
        assertEquals(1, ReadingIndex(authorOnly).openingSegments.size)

        val blocked = stateWithBody(nodes, isBlocked = true, showBlockedContent = false)
        assertEquals(1, ReadingIndex(blocked).openingSegments.size)

        val revealed = stateWithBody(nodes, isBlocked = true, showBlockedContent = true)
        assertTrue(ReadingIndex(revealed).openingSegments.size >= 3)
    }

    @Test
    fun `reading view cache reuses opening segments when only reply display state changes`() {
        val longInlines = buildList {
            for (i in 1..120) {
                add(InlineNode.Text("line-$i"))
                if (i < 120) add(InlineNode.LineBreak)
            }
        }
        val initial = stateWithBody(listOf(RichNode.Paragraph(longInlines)))
        val cache = ReadingViewCache()

        val firstView = cache.viewOf(initial)
        val firstSegments = requireNotNull(firstView.readingIndex).openingSegments
        assertTrue(firstSegments.size >= 4)

        // Switching nested reply mode, collapsing a tree branch or adding a peeked floor rebuilds
        // ReadingIndex, yet must reuse the cached opening-post segments without re-splitting.
        val treeView = cache.viewOf(initial.copy(nestedReplyMode = NestedReplyMode.TREE))
        assertSame(firstSegments, requireNotNull(treeView.readingIndex).openingSegments)

        val collapsedView = cache.viewOf(initial.copy(nestedReplyMode = NestedReplyMode.TREE, collapsedTreeFloors = setOf(1)))
        assertSame(firstSegments, requireNotNull(collapsedView.readingIndex).openingSegments)

        val peekedView = cache.viewOf(
            initial.copy(
                peekedFloors = mapOf(11 to PeekedFloor(initial.comments[1], page = 2)),
            ),
        )
        assertSame(firstSegments, requireNotNull(peekedView.readingIndex).openingSegments)

        // Changing a display condition that affects the opening post must recompute segments.
        val authorOnlyView = cache.viewOf(initial.copy(onlyAuthor = true))
        val authorSegments = requireNotNull(authorOnlyView.readingIndex).openingSegments
        assertNotSame(firstSegments, authorSegments)
        assertEquals(1, authorSegments.size)
    }
}
