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
        assertEquals(listOf(QuoteTarget(floor = 2, author = "momo")), graph.conversationChildren(1).single().otherTargets)
        assertEquals(listOf(QuoteTarget(floor = 1, author = "轻舟")), graph.conversationChildren(2).single().otherTargets)
    }

    @Test
    fun `multi-target otherTargets keeps opening post and unloaded floors while excluding its own root`() {
        val comments = listOf(
            reply(10, "segukami", listOf(paragraph(InlineNode.Text("十楼")))),
            reply(11, "Dream-Painter", listOf(paragraph(ref("segukami", 10), InlineNode.Text("回复十楼")))),
            reply(20, "轻舟", listOf(paragraph(InlineNode.Text("二十楼")))),
            reply(
                21,
                "homelab_er",
                listOf(paragraph(ref("op", 0), ref("轻舟", 20), InlineNode.Text(" 同时回复主帖和二十楼"))),
            ),
            reply(
                22,
                "alice",
                listOf(paragraph(ref("early", 5), ref("轻舟", 20), InlineNode.Text(" 跨页关联未加载楼层"))),
            ),
            reply(
                25,
                "bob",
                listOf(
                    paragraph(
                        ref("Dream-Painter", 11),
                        InlineNode.Text(" "),
                        ref("segukami", 10),
                        InlineNode.Text(" "),
                        ref("轻舟", 20),
                        InlineNode.Text(" 同时回复子楼、根楼与另楼"),
                    ),
                ),
            ),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 2, 2, 3, 3, 3),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        // Single-target reply #11 has no otherTargets.
        val floor11Under10 = graph.conversationChildren(10).first { it.floorNumber == 11 }
        assertTrue(floor11Under10.otherTargets.isEmpty())

        // #21 under #20 keeps #0 (opening post) even though #0 is not in floorContentByNumber.
        val floor21Under20 = graph.conversationChildren(20).first { it.floorNumber == 21 }
        assertEquals(listOf(QuoteTarget(floor = 0, author = "op")), floor21Under20.otherTargets)

        // #22 under #20 keeps unloaded #5 so QuotePeek can fetch page 1 on demand.
        val floor22Under20 = graph.conversationChildren(20).first { it.floorNumber == 22 }
        assertEquals(listOf(QuoteTarget(floor = 5, author = "early")), floor22Under20.otherTargets)

        // #25 targets #11 (child of #10), #10 (root), and #20. Under #10's pod it prefers #10 as
        // directParentFloor regardless of quote order and exposes both #11 and #20 as otherTargets.
        val floor25Under10 = graph.conversationChildren(10).first { it.floorNumber == 25 }
        assertEquals(10, floor25Under10.directParentFloor)
        assertEquals(
            listOf(QuoteTarget(floor = 11, author = "Dream-Painter"), QuoteTarget(floor = 20, author = "轻舟")),
            floor25Under10.otherTargets,
        )

        // Under #20's pod, #25 sees the other two targets (#11 and #10).
        val floor25Under20 = graph.conversationChildren(20).first { it.floorNumber == 25 }
        assertEquals(
            listOf(QuoteTarget(floor = 11, author = "Dream-Painter"), QuoteTarget(floor = 10, author = "segukami")),
            floor25Under20.otherTargets,
        )
    }

    @Test
    fun `quoting a root and its child yields identical directParentFloor and otherTargets in either order`() {
        val base = listOf(
            reply(10, "segukami", listOf(paragraph(InlineNode.Text("十楼")))),
            reply(11, "Dream-Painter", listOf(paragraph(ref("segukami", 10), InlineNode.Text("回复十楼")))),
        )
        val rootFirst = reply(
            12,
            "okmomakz",
            listOf(paragraph(ref("segukami", 10), InlineNode.Text(" "), ref("Dream-Painter", 11), InlineNode.Text(" 同意"))),
        )
        val childFirst = reply(
            12,
            "okmomakz",
            listOf(paragraph(ref("Dream-Painter", 11), InlineNode.Text(" "), ref("segukami", 10), InlineNode.Text(" 同意"))),
        )

        val graphRootFirst = buildNestedReplyGraph(
            comments = base + rootFirst,
            commentSourcePages = listOf(1, 2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )
        val graphChildFirst = buildNestedReplyGraph(
            comments = base + childFirst,
            commentSourcePages = listOf(1, 2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        val entryRootFirst = graphRootFirst.conversationChildren(10).first { it.floorNumber == 12 }
        val entryChildFirst = graphChildFirst.conversationChildren(10).first { it.floorNumber == 12 }
        assertEquals(10, entryRootFirst.directParentFloor)
        assertEquals(10, entryChildFirst.directParentFloor)
        assertEquals(listOf(QuoteTarget(floor = 11, author = "Dream-Painter")), entryRootFirst.otherTargets)
        assertEquals(listOf(QuoteTarget(floor = 11, author = "Dream-Painter")), entryChildFirst.otherTargets)
    }

    @Test
    fun `otherTargets counts only stripped leading reply headers and ignores mid-body mentions`() {
        val comments = listOf(
            reply(5, "tester", listOf(paragraph(InlineNode.Text("测试结果")))),
            reply(10, "segukami", listOf(paragraph(InlineNode.Text("十楼")))),
            reply(11, "Dream-Painter", listOf(paragraph(InlineNode.Text("十一楼")))),
            reply(
                12,
                "okmomakz",
                listOf(
                    paragraph(ref("segukami", 10)),
                    paragraph(ref("Dream-Painter", 11)),
                    paragraph(
                        InlineNode.Text("我同意你们的看法，具体可以参考 "),
                        ref("tester", 5),
                        InlineNode.Text(" 的测试结果。"),
                    ),
                ),
            ),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        // Under #10, mid-body #5 stays visible in the preview body, so otherTargets keeps only #11.
        val under10 = graph.conversationChildren(10).single()
        assertEquals(listOf(QuoteTarget(floor = 11, author = "Dream-Painter")), under10.otherTargets)

        // Under #11, otherTargets keeps only #10.
        val under11 = graph.conversationChildren(11).single()
        assertEquals(listOf(QuoteTarget(floor = 10, author = "segukami")), under11.otherTargets)

        // Graph attachment under #5 is preserved, and its otherTargets reflects the two stripped headers.
        val under5 = graph.conversationChildren(5).single()
        assertEquals(
            listOf(QuoteTarget(floor = 10, author = "segukami"), QuoteTarget(floor = 11, author = "Dream-Painter")),
            under5.otherTargets,
        )
    }

    @Test
    fun `mid-body mention of the root floor does not hijack directParentFloor from a leading child reply`() {
        val comments = listOf(
            reply(5, "other", listOf(paragraph(InlineNode.Text("五楼")))),
            reply(10, "segukami", listOf(paragraph(InlineNode.Text("十楼")))),
            reply(11, "Dream-Painter", listOf(paragraph(ref("segukami", 10), InlineNode.Text("回复十楼")))),
            reply(
                12,
                "okmomakz",
                listOf(
                    paragraph(ref("Dream-Painter", 11)),
                    paragraph(ref("other", 5)),
                    paragraph(
                        InlineNode.Text("我同意你们的观点，具体可以参考 "),
                        ref("segukami", 10),
                        InlineNode.Text(" 的数据。"),
                    ),
                ),
            ),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.GROUPED,
            onlyAuthor = false,
        )

        // Under #10, #12 replied to leading #11 and only mentioned #10 mid-body: directParentFloor
        // must stay #11 and otherTargets must keep only #5 (matching the no-mention case).
        val under10 = graph.conversationChildren(10).first { it.floorNumber == 12 }
        assertEquals(11, under10.directParentFloor)
        assertEquals(listOf(QuoteTarget(floor = 5, author = "other")), under10.otherTargets)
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
    fun `nested preview strips consecutive leading same-post headers while preserving mid-body and cross-post refs`() {
        val multiParagraphLead = reply(
            12,
            "okmomakz",
            listOf(
                paragraph(ref("segukami", 10)),
                paragraph(ref("Dream-Painter", 11)),
                paragraph(InlineNode.Text("确实，贵点的家宽很多人不愿意买")),
            ),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("确实，贵点的家宽很多人不愿意买")),
            multiParagraphLead.nestedPreviewSummary(stickerFallback, directParentFloor = 10, currentPostId = 1L),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("确实，贵点的家宽很多人不愿意买")),
            multiParagraphLead.nestedPreviewSummary(stickerFallback, directParentFloor = 11, currentPostId = 1L),
        )

        val lineBreakLeadWithMidBodyRef = reply(
            12,
            "okmomakz",
            listOf(
                paragraph(
                    ref("segukami", 10),
                    InlineNode.LineBreak,
                    ref("Dream-Painter", 11),
                    InlineNode.Text(" 同意前面说的，顺便补充 "),
                    ref("other", 5),
                    InlineNode.Text(" 的观点"),
                ),
            ),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("同意前面说的，顺便补充 @other #5 的观点")),
            lineBreakLeadWithMidBodyRef.nestedPreviewSummary(stickerFallback, directParentFloor = 10, currentPostId = 1L),
        )

        val multiLeadingQuotes = reply(
            12,
            "okmomakz",
            listOf(
                RichNode.Quote(listOf(paragraph(ref("segukami", 10), InlineNode.Text("十楼旧话")))),
                RichNode.Quote(listOf(paragraph(ref("Dream-Painter", 11), InlineNode.Text("十一楼旧话")))),
                paragraph(InlineNode.Text("综合回应")),
            ),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("综合回应")),
            multiLeadingQuotes.nestedPreviewSummary(stickerFallback, directParentFloor = 10, currentPostId = 1L),
        )

        val samePostThenCrossPost = reply(
            12,
            "okmomakz",
            listOf(
                paragraph(
                    ref("segukami", 10),
                    InlineNode.Text(" "),
                    InlineNode.QuoteRef("他帖作者", "#2", "/post-999-1#2"),
                    InlineNode.Text(" 详见隔壁"),
                ),
            ),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("@他帖作者 #2 详见隔壁")),
            samePostThenCrossPost.nestedPreviewSummary(stickerFallback, directParentFloor = 10, currentPostId = 1L),
        )

        // Opening post (#0) edited to mention a later floor must not lose that leading reference.
        val openingPostMentioningReply = reply(
            0,
            "op",
            listOf(paragraph(ref("alice", 5), InlineNode.Text(" 感谢提醒，已更新主帖"))),
        )
        assertEquals(
            NestedReplySummary.Text(AnnotatedString("@alice #5 感谢提醒，已更新主帖")),
            openingPostMentioningReply.nestedPreviewSummary(stickerFallback, directParentFloor = null, currentPostId = 1L),
        )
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

    @Test
    fun `tree mode orders branches in pre-order DFS and tracks continuous outgoing rail masks across siblings`() {
        val comments = listOf(
            reply(1, "路远湖平", listOf(paragraph(InlineNode.Text("一楼根回复")))),
            reply(2, "feelym", listOf(paragraph(InlineNode.Text("二楼根回复")))),
            reply(3, "kyrie", listOf(paragraph(ref("路远湖平", 1), InlineNode.Text(" 回复一楼")))),
            reply(4, "kyrie", listOf(paragraph(ref("feelym", 2), InlineNode.Text(" 回复二楼")))),
            reply(6, "momo", listOf(paragraph(ref("路远湖平", 1), InlineNode.Text(" 一楼第二个子回复")))),
            reply(13, "路远湖平", listOf(paragraph(ref("kyrie", 3), InlineNode.Text(" 回复三楼")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = listOf(1, 1, 1, 1, 1, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
        )

        // Pre-order DFS: (#1 -> #3 -> #13, #6), then (#2 -> #4).
        assertEquals(listOf(0, 2, 5, 4, 1, 3), graph.visibleCommentIndices)
        assertEquals(listOf(1, 3, 13, 6, 2, 4), graph.treeRows.map { it.floorNumber })
        assertEquals(listOf(0, 1, 2, 1, 0, 1), graph.treeRows.map { it.depth })
        assertEquals(listOf(true, false, false, false, true, false), graph.treeRows.map { it.isTreeStart })
        assertEquals(listOf(false, false, false, true, false, true), graph.treeRows.map { it.isTreeEnd })
        assertTrue(graph.inlinePodChildren(1).isEmpty())

        // #1 has child #3 below -> rail 0 exits bottom.
        assertTrue(graph.treeRows[0].hasOutgoingRail(0))
        // #3 has child #13 below (rail 1) AND uncle sibling #6 later (rail 0).
        assertTrue(graph.treeRows[1].hasOutgoingRail(0))
        assertTrue(graph.treeRows[1].hasOutgoingRail(1))
        // #13 is last child of #3 (rail 1 stops), while #1's sibling #6 still needs rail 0.
        assertTrue(graph.treeRows[2].hasOutgoingRail(0))
        assertFalse(graph.treeRows[2].hasOutgoingRail(1))
        assertTrue(graph.treeRows[2].isCrossPage)
        assertEquals(2, graph.treeRows[2].sourcePage)
        // #6 finishes #1's tree -> no outgoing rails.
        assertEquals(0, graph.treeRows[3].outgoingRailsMask)
        // #2 -> #4.
        assertTrue(graph.treeRows[4].hasOutgoingRail(0))
        assertEquals(0, graph.treeRows[5].outgoingRailsMask)
    }

    @Test
    fun `tree mode clamps indentation beyond max depth while preserving rail continuity to uncle branches`() {
        val comments = listOf(
            reply(1, "u1", listOf(paragraph(InlineNode.Text("d0")))),
            reply(2, "u2", listOf(paragraph(ref("u1", 1), InlineNode.Text(" d1")))),
            reply(3, "u3", listOf(paragraph(ref("u2", 2), InlineNode.Text(" d2")))),
            reply(4, "u4", listOf(paragraph(ref("u3", 3), InlineNode.Text(" d3")))),
            reply(5, "u5", listOf(paragraph(ref("u4", 4), InlineNode.Text(" d4")))),
            reply(6, "u6", listOf(paragraph(ref("u5", 5), InlineNode.Text(" d5")))),
            reply(7, "u7", listOf(paragraph(ref("u2", 2), InlineNode.Text(" sibling of #3")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = List(comments.size) { 1 },
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
        )

        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), graph.treeRows.map { it.floorNumber })
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 2), graph.treeRows.map { it.depth })
        assertEquals(listOf(0, 1, 2, 3, 3, 3, 2), graph.treeRows.map { it.visualDepth })
        assertEquals("u5", graph.treeRows[5].replyToAuthor)
        assertEquals(5, graph.treeRows[5].directParentFloor)

        // While walking clamped nodes #4 -> #5 -> #6, rail 2 connects them down to #6 and rail 1
        // stays continuously alive down to uncle sibling #7.
        assertTrue(graph.treeRows[3].hasOutgoingRail(1))
        assertTrue(graph.treeRows[3].hasOutgoingRail(2))
        assertTrue(graph.treeRows[4].hasOutgoingRail(1))
        assertTrue(graph.treeRows[4].hasOutgoingRail(2))
        // #6 finishes the depth>=3 run (rail 2 stops) while rail 1 continues into #7.
        assertTrue(graph.treeRows[5].hasOutgoingRail(1))
        assertFalse(graph.treeRows[5].hasOutgoingRail(2))
        assertEquals(0, graph.treeRows[6].outgoingRailsMask)
    }

    @Test
    fun `collapsing a tree branch hides its descendants and anchors them to the collapsed floor`() {
        val comments = listOf(
            reply(1, "u1", listOf(paragraph(InlineNode.Text("root")))),
            reply(3, "u3", listOf(paragraph(ref("u1", 1), InlineNode.Text(" mid")))),
            reply(5, "u5", listOf(paragraph(ref("u3", 3), InlineNode.Text(" child")))),
            reply(6, "u6", listOf(paragraph(ref("u1", 1), InlineNode.Text(" sibling")))),
            reply(8, "u8", listOf(paragraph(ref("u5", 5), InlineNode.Text(" grandchild")))),
        )

        val graph = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = List(comments.size) { 1 },
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
            collapsedTreeFloors = setOf(3),
        )

        assertEquals(listOf(1, 3, 6), graph.treeRows.map { it.floorNumber })
        assertEquals(setOf(2, 4), graph.foldedCommentIndices)
        assertEquals(3, graph.foldedAnchorFloor(2))
        assertEquals(3, graph.foldedAnchorFloor(4))
        assertEquals(listOf(5, 3, 1), graph.ancestorFloorsOf(8))

        val collapsedRow = graph.treeRows[1]
        assertTrue(collapsedRow.isCollapsed)
        assertTrue(collapsedRow.hasChildren)
        assertEquals(2, collapsedRow.totalDescendantCount)
        // Rail 1 stops because #3 is collapsed; rail 0 continues to sibling #6.
        assertFalse(collapsedRow.hasOutgoingRail(1))
        assertTrue(collapsedRow.hasOutgoingRail(0))
    }

    @Test
    fun `tree mode keeps normal children visible when root is blocked and surfaces extra peeked cross-page count`() {
        val blockedRoot = reply(1, "blocked", listOf(paragraph(InlineNode.Text("blocked")))).copy(isBlocked = true)
        val childOfBlocked = reply(2, "normal", listOf(paragraph(ref("blocked", 1), InlineNode.Text(" reply"))))
        val openRoot = reply(3, "open", listOf(paragraph(InlineNode.Text("open root"))))
        val peekedCrossPage = reply(15, "later", listOf(paragraph(ref("open", 3), InlineNode.Text(" page 2 reply"))))

        val graph = buildNestedReplyGraph(
            comments = listOf(blockedRoot, childOfBlocked, openRoot),
            commentSourcePages = listOf(1, 1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            showBlockedContent = false,
            postId = 1L,
            peekedFloors = mapOf(15 to PeekedFloor(peekedCrossPage, page = 2)),
        )

        // Child of hidden blocked root stays top-level (depth 0).
        assertEquals(listOf(1, 2, 3), graph.treeRows.map { it.floorNumber })
        assertEquals(listOf(0, 0, 0), graph.treeRows.map { it.depth })
        // Open root surfaces the out-of-band cross-page reply count on its tree end row.
        assertEquals(1, graph.treeRows[2].extraCrossPageCount)
    }

    @Test
    fun `nodesWithoutDirectParentQuote strips redundant direct parent quote and leading ref without blanking bodies`() {
        val leadRefOnly = listOf(paragraph(ref("路远湖平", 1), InlineNode.Text(" 有现成的肯定用现成的")))
        assertEquals(
            listOf(paragraph(InlineNode.Text("有现成的肯定用现成的"))),
            nodesWithoutDirectParentQuote(leadRefOnly, directParentFloor = 1, currentPostId = 1L),
        )

        val quoteAndLeadRef = listOf(
            RichNode.Quote(listOf(paragraph(ref("路远湖平", 1), InlineNode.Text(" 原话")))),
            paragraph(ref("路远湖平", 1), InlineNode.Text(" 同意")),
        )
        assertEquals(
            listOf(paragraph(InlineNode.Text("同意"))),
            nodesWithoutDirectParentQuote(quoteAndLeadRef, directParentFloor = 1, currentPostId = 1L),
        )

        val differentFloorRef = listOf(paragraph(ref("momo", 2), InlineNode.Text(" 顺便看二楼")))
        assertEquals(
            differentFloorRef,
            nodesWithoutDirectParentQuote(differentFloorRef, directParentFloor = 1, currentPostId = 1L),
        )

        val midSentenceRef = listOf(paragraph(InlineNode.Text("我赞同 "), ref("路远湖平", 1), InlineNode.Text(" 的看法")))
        assertEquals(
            midSentenceRef,
            nodesWithoutDirectParentQuote(midSentenceRef, directParentFloor = 1, currentPostId = 1L),
        )

        val bareRef = listOf(paragraph(ref("路远湖平", 1)))
        assertEquals(
            bareRef,
            nodesWithoutDirectParentQuote(bareRef, directParentFloor = 1, currentPostId = 1L),
        )
    }

    @Test
    fun `peeking an unloaded cross-page root keeps loaded tree branches intact and preserves collapse state`() {
        val floor1 = reply(1, "u1", listOf(paragraph(InlineNode.Text("第一页根楼"))))
        val floor11 = reply(11, "u11", listOf(paragraph(ref("u1", 1), InlineNode.Text(" 第二页回复一楼"))))
        val floor12 = reply(12, "u12", listOf(paragraph(ref("u11", 11), InlineNode.Text(" 回复十一楼"))))

        val beforePeek = buildNestedReplyGraph(
            comments = listOf(floor11, floor12),
            commentSourcePages = listOf(2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
            collapsedTreeFloors = setOf(11),
        )
        assertEquals(listOf(11), beforePeek.treeRows.map { it.floorNumber })
        assertEquals(setOf(1), beforePeek.foldedCommentIndices)

        val afterPeekCollapsed = buildNestedReplyGraph(
            comments = listOf(floor11, floor12),
            commentSourcePages = listOf(2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
            peekedFloors = mapOf(1 to PeekedFloor(floor1, page = 1)),
            collapsedTreeFloors = setOf(11),
        )
        assertEquals(listOf(11), afterPeekCollapsed.treeRows.map { it.floorNumber })
        assertEquals(setOf(1), afterPeekCollapsed.foldedCommentIndices)
        assertTrue(afterPeekCollapsed.treeRows.single().isCollapsed)

        val afterPeekExpanded = buildNestedReplyGraph(
            comments = listOf(floor11, floor12),
            commentSourcePages = listOf(2, 2),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
            peekedFloors = mapOf(1 to PeekedFloor(floor1, page = 1)),
        )
        assertEquals(listOf(11, 12), afterPeekExpanded.treeRows.map { it.floorNumber })
        assertEquals(listOf(0, 1), afterPeekExpanded.treeRows.map { it.depth })
        assertEquals(11, afterPeekExpanded.treeRows[1].directParentFloor)
    }

    @Test
    fun `deep linear reply chain resolves roots with path compression and preserves collapsed and blocked behavior`() {
        val chainLength = 2_000
        val comments = ArrayList<PostContent>(chainLength)
        comments += reply(1, "u1", listOf(paragraph(InlineNode.Text("root"))))
        for (floor in 2..chainLength) {
            comments += reply(
                floor = floor,
                author = "u$floor",
                nodes = listOf(paragraph(ref("u${floor - 1}", floor - 1), InlineNode.Text(" reply $floor"))),
            )
        }
        val pages = List(chainLength) { index -> (index / 10) + 1 }

        val expanded = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = pages,
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
        )
        assertEquals(chainLength, expanded.treeRows.size)
        assertEquals(0, expanded.treeRows.first().depth)
        assertEquals(chainLength - 1, expanded.treeRows.first().totalDescendantCount)
        assertEquals(chainLength - 1, expanded.treeRows.last().depth)
        assertEquals(MAX_TREE_INDENT_DEPTH, expanded.treeRows.last().visualDepth)
        assertEquals(chainLength - 1, expanded.treeRows.last().directParentFloor)

        val collapsed = buildNestedReplyGraph(
            comments = comments,
            commentSourcePages = pages,
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            postId = 1L,
            collapsedTreeFloors = setOf(1),
        )
        assertEquals(listOf(1), collapsed.treeRows.map { it.floorNumber })
        assertEquals(chainLength - 1, collapsed.foldedCommentIndices.size)

        // Blocked root protection must keep the whole descendant chain top-level when showBlockedContent=false.
        val blockedChain = listOf(
            comments[0].copy(isBlocked = true),
            comments[1],
            comments[2],
        )
        val blockedGraph = buildNestedReplyGraph(
            comments = blockedChain,
            commentSourcePages = listOf(1, 1, 1),
            isFeatured = { false },
            isCrossPageHotCopy = { false },
            mode = NestedReplyMode.TREE,
            onlyAuthor = false,
            showBlockedContent = false,
            postId = 1L,
        )
        assertEquals(listOf(1, 2, 3), blockedGraph.treeRows.map { it.floorNumber })
        assertEquals(listOf(0, 0, 0), blockedGraph.treeRows.map { it.depth })
    }
}
