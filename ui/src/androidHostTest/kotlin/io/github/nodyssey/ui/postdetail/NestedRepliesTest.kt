package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NestedRepliesTest {
    private val stickerFallback = "[sticker]"

    private fun reply(
        floor: Int,
        author: String,
        nodes: List<RichNode>,
        pinned: Boolean = false,
        hot: Boolean = false,
    ) = PostContent(
        commentId = floor.toLong() * 10L,
        floor = "#$floor",
        authorName = author,
        authorUid = floor.toLong(),
        avatarUrl = null,
        isOriginalPoster = floor == 2,
        badges = emptyList(),
        createdAtText = "1分钟前",
        createdAtTitle = null,
        categoryTitle = null,
        nodes = nodes,
        isPinned = pinned,
        isHot = hot,
    )

    private fun ref(author: String, floor: Int) =
        InlineNode.QuoteRef(name = author, floor = "#$floor", url = "/post-1-1#$floor")

    private fun paragraph(vararg inlines: InlineNode) = RichNode.Paragraph(inlines.toList())

    @Test
    fun `chains flatten to two levels under their root while keeping each direct parent`() {
        val comments = listOf(
            reply(1, "轻舟", listOf(paragraph(InlineNode.Text("硬盘买不同批次")))),
            reply(2, "homelab_er", listOf(paragraph(ref("轻舟", 1), InlineNode.Text("太重要了")))),
            reply(3, "momo", listOf(paragraph(InlineNode.Text("机箱哪款？")))),
            reply(5, "过路人", listOf(paragraph(ref("homelab_er", 2), InlineNode.Text("定期 scrub")))),
            reply(8, "轻舟", listOf(paragraph(ref("过路人", 5), InlineNode.Text("赞同 ZFS")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 1, 1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 2), graph.visibleCommentIndices)
        val children = graph.inlinePodChildren(1)
        assertEquals(listOf(2, 5, 8), children.map { it.floorNumber })
        assertEquals(listOf(1, 2, 5), children.map { it.directParentFloor })
        assertEquals(listOf("轻舟", "homelab_er", "过路人"), children.map { it.replyToAuthor })
        assertEquals(1, graph.rootOf(8))
    }

    @Test
    fun `nested blockquote inside a quote targets the outer quoted floor instead of its ancestor`() {
        val outerQuote = RichNode.Quote(
            listOf(
                paragraph(ref("过路人", 5), InlineNode.Text(" 发布于 2026-12-14")),
                RichNode.Quote(
                    listOf(paragraph(ref("轻舟", 1), InlineNode.Text("最早的话"))),
                ),
                paragraph(InlineNode.Text("冷备盘定期校验")),
            ),
        )

        val targets = extractDirectQuoteTargets(listOf(outerQuote, paragraph(InlineNode.Text("收到"))))

        assertEquals(listOf(QuoteTarget(floor = 5, author = "过路人")), targets)
    }

    @Test
    fun `multi-target replies stay visible in the main stream and link into each referenced conversation`() {
        val comments = listOf(
            reply(1, "轻舟", listOf(paragraph(InlineNode.Text("第一条")))),
            reply(2, "momo", listOf(paragraph(InlineNode.Text("第二条")))),
            reply(
                3,
                "homelab_er",
                listOf(paragraph(ref("轻舟", 1), InlineNode.Text(" "), ref("momo", 2), InlineNode.Text("一起回复"))),
            ),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 1, 2), graph.visibleCommentIndices)
        assertTrue(graph.foldedCommentIndices.isEmpty())
        assertEquals(listOf(3), graph.conversationChildren(1).map { it.floorNumber })
        assertEquals(listOf(3), graph.conversationChildren(2).map { it.floorNumber })
        assertTrue(graph.conversationChildren(1).single().isMultiTarget)
    }

    @Test
    fun `pinned replies stay top-level anchors and accept their own nested replies`() {
        val comments = listOf(
            reply(2, "pinned", listOf(paragraph(ref("轻舟", 1), InlineNode.Text("置顶补充"))), pinned = true),
            reply(1, "轻舟", listOf(paragraph(InlineNode.Text("一楼")))),
            reply(4, "过路人", listOf(paragraph(ref("pinned", 2), InlineNode.Text("回复置顶")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 1), graph.visibleCommentIndices)
        assertTrue(graph.inlinePodChildren(1).isEmpty())
        assertEquals(listOf(4), graph.inlinePodChildren(2).map { it.floorNumber })
    }

    @Test
    fun `off mode keeps conversation graph for drawers while hiding inline pods and unfolding rows`() {
        val comments = listOf(
            reply(1, "轻舟", listOf(paragraph(InlineNode.Text("一楼")))),
            reply(2, "homelab_er", listOf(paragraph(ref("轻舟", 1), InlineNode.Text("二楼")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.OFF,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 1), graph.visibleCommentIndices)
        assertTrue(graph.inlinePodChildren(1).isEmpty())
        assertEquals(listOf(2), graph.conversationChildren(1).map { it.floorNumber })
    }

    @Test
    fun `inline mode keeps every row visible and marks nested replies with their root floor badge`() {
        val comments = listOf(
            reply(1, "轻舟", listOf(paragraph(InlineNode.Text("一楼")))),
            reply(2, "homelab_er", listOf(paragraph(ref("轻舟", 1), InlineNode.Text("二楼")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.INLINE,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 1), graph.visibleCommentIndices)
        assertEquals(listOf(2), graph.inlinePodChildren(1).map { it.floorNumber })
        assertNull(graph.inlineParentBadgeFloor(0))
        assertEquals(1, graph.inlineParentBadgeFloor(1))
    }

    @Test
    fun `cross-page peeked root links with loaded later-page reply without folding the loaded row away`() {
        val floor1 = reply(1, "轻舟", listOf(paragraph(InlineNode.Text("一楼原文"))))
        val floor122 = reply(122, "homelab_er", listOf(paragraph(ref("轻舟", 1), InlineNode.Text("跨页回复"))))

        val graph = buildNestedReplyGraph(
            comments = listOf(floor122),
            commentSourcePages = listOf(13),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
            peekedFloors = mapOf(1 to PeekedFloor(floor1, page = 1)),
        )

        // Floor #1 is not in the loaded page-13 window, so #122 must stay visible on screen.
        assertEquals(listOf(0), graph.visibleCommentIndices)
        val convo = graph.conversationChildren(1)
        assertEquals(listOf(122), convo.map { it.floorNumber })
        assertTrue(convo.single().isCrossPage)
        assertEquals(13, convo.single().sourcePage)
    }

    @Test
    fun `nested preview strips redundant parent quote reference and parent blockquote`() {
        val withLeadRef = reply(2, "homelab_er", listOf(paragraph(ref("轻舟", 1), InlineNode.Text(" 正文内容"))))
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("正文内容")),
            withLeadRef.nestedPreviewSummary(stickerFallback, directParentFloor = 1),
        )

        val withParentQuote = reply(
            3,
            "homelab_er",
            listOf(
                RichNode.Quote(listOf(paragraph(ref("轻舟", 1), InlineNode.Text("父楼旧话")))),
                paragraph(InlineNode.Text("我的新回复")),
            ),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("我的新回复")),
            withParentQuote.nestedPreviewSummary(stickerFallback, directParentFloor = 1),
        )

        val imageOnly = reply(4, "momo", listOf(RichNode.BlockImage("https://img.example/a.png", null)))
        assertEquals(NestedReplySummary.Image, imageOnly.nestedPreviewSummary(stickerFallback, directParentFloor = 1))
    }

    @Test
    fun `nested preview keeps real stickers inline without replacing identical typed text or quoted stickers`() {
        val chick = InlineNode.Sticker("https://img.example/009.gif", "  xhj009  ")
        val other = InlineNode.Sticker("https://img.example/01.png", "ac01")
        val comment = reply(
            7,
            "Dream-Painter",
            listOf(
                RichNode.Quote(listOf(paragraph(ref("fatcat8", 6), other))),
                paragraph(InlineNode.Text("  xhj009  "), chick, chick, InlineNode.Text("!")),
            ),
        )
        val expected = buildAnnotatedString {
            append("xhj009 ")
            appendInlineContent(chick.url, "xhj009")
            appendInlineContent(chick.url, "xhj009")
            append("!")
        }
        assertEquals(
            NestedReplySummary.Text(expected, setOf(chick.url)),
            comment.nestedPreviewSummary(stickerFallback, directParentFloor = 6),
        )
    }

    @Test
    fun `sticker only reply survives a missing label and a missing URL stays text`() {
        val url = "https://img.example/01.png"
        val comment = reply(7, "user", listOf(paragraph(ref("parent", 6), InlineNode.Sticker(url, null))))
        val expected = buildAnnotatedString { appendInlineContent(url, "[sticker]") }
        assertEquals(
            NestedReplySummary.Text(expected, setOf(url)),
            comment.nestedPreviewSummary(stickerFallback, directParentFloor = 6),
        )

        val unavailable = reply(8, "user", listOf(paragraph(InlineNode.Sticker("", "xhj009"))))
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("xhj009")),
            unavailable.nestedPreviewSummary(stickerFallback),
        )
    }

    @Test
    fun `blocked root keeps normal child replies visible in main stream until blocked content is shown`() {
        val comments = listOf(
            reply(1, "blocked_user", listOf(paragraph(InlineNode.Text("被屏蔽一楼")))).copy(isBlocked = true),
            reply(2, "normal_user", listOf(paragraph(ref("blocked_user", 1), InlineNode.Text("正常用户回复")))),
        )

        val hiddenRoot = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
            showBlockedContent = false,
        )
        assertEquals(listOf(0, 1), hiddenRoot.visibleCommentIndices)
        assertEquals(listOf(2), hiddenRoot.conversationChildren(1).map { it.floorNumber })

        val revealedRoot = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
            showBlockedContent = true,
        )
        assertEquals(listOf(0), revealedRoot.visibleCommentIndices)
    }

    @Test
    fun `reply targeting both opening post #0 and another floor stays visible as multi-target`() {
        val comments = listOf(
            reply(20, "轻舟", listOf(paragraph(InlineNode.Text("二十楼")))),
            reply(
                21,
                "homelab_er",
                listOf(paragraph(ref("op", 0), ref("轻舟", 20), InlineNode.Text(" 同时回复主帖和二十楼"))),
            ),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(2, 3),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        assertEquals(listOf(0, 1), graph.visibleCommentIndices)
        val convo = graph.conversationChildren(20)
        assertEquals(listOf(21), convo.map { it.floorNumber })
        assertTrue(convo.single().isMultiTarget)
    }

    @Test
    fun `cross-post quote ref is ignored during grouping and preview summary`() {
        val crossPostRef = InlineNode.QuoteRef(name = "他帖作者", floor = "#2", url = "/post-999-1#2")
        val comments = listOf(
            reply(2, "本帖二楼", listOf(paragraph(InlineNode.Text("本帖二楼内容")))),
            reply(5, "过路人", listOf(paragraph(crossPostRef, InlineNode.Text(" 详见隔壁帖子")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
            postId = 42L,
        )

        assertEquals(listOf(0, 1), graph.visibleCommentIndices)
        assertTrue(graph.conversationChildren(2).isEmpty())
        assertFalse(isSamePostQuoteRef(crossPostRef, currentPostId = 42L))
        assertTrue(isSamePostQuoteRef(InlineNode.QuoteRef("本帖作者", "#2", "/post-42-1#2"), currentPostId = 42L))
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("@他帖作者 #2 详见隔壁帖子")),
            comments[1].nestedPreviewSummary(stickerFallback, directParentFloor = 2, currentPostId = 42L),
        )
    }

    @Test
    fun `long linear reply chain resolves every floor to the root cleanly`() {
        val comments = buildList {
            add(reply(1, "user1", listOf(paragraph(InlineNode.Text("根楼")))))
            for (floor in 2..200) {
                add(reply(floor, "user$floor", listOf(paragraph(ref("user${floor - 1}", floor - 1), InlineNode.Text("第$floor 楼")))))
            }
        }

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = List(comments.size) { it / 10 + 1 },
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
            postId = 1L,
        )

        assertEquals(listOf(0), graph.visibleCommentIndices)
        assertEquals((2..200).toList(), graph.conversationChildren(1).map { it.floorNumber })
        assertEquals(1, graph.rootOf(200))
    }
}
