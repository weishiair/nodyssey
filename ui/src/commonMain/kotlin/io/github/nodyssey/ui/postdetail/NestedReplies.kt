package io.github.nodyssey.ui.postdetail

import androidx.compose.runtime.Immutable
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.model.PostContent
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode

/** Direct reference extracted from a comment body to an earlier numbered floor. */
@Immutable
data class QuoteTarget(
    val floor: Int,
    val author: String,
)

/** A single floor fetched out-of-band (via quote peek) outside the active Room reading window. */
@Immutable
data class PeekedFloor(
    val content: PostContent,
    val page: Int,
)

/**
 * One reply attached to a root floor's conversation.
 *
 * NodeSeek comments are flat numbered floors, so chains such as `#1 <- #2 <- #5` are flattened to
 * two levels: the root floor (`#1`) and its chronological child stream (`#2`, `#5`), with
 * [directParentFloor] and [replyToAuthor] naming who each child answered.
 */
@Immutable
data class NestedReplyEntry(
    /** Index inside [PostDetailUiState.comments], or null when known only from [PeekedFloor]. */
    val commentIndex: Int?,
    val comment: PostContent,
    val floorNumber: Int,
    val sourcePage: Int,
    val directParentFloor: Int,
    val rootFloor: Int,
    val replyToAuthor: String?,
    val isCrossPage: Boolean,
    /** Multi-target replies stay visible in the main stream and also appear in referenced drawers. */
    val isMultiTarget: Boolean = false,
)

/**
 * Client-side conversation index built from loaded (and optionally peeked) floors.
 *
 * [childrenByRootFloor] is always computed so quote peek and conversation drawers work even when
 * [mode] is [NestedReplyMode.OFF]. Only [foldedCommentIndices] and [inlinePodChildren] depend on
 * the active presentation mode.
 */
@Immutable
data class NestedReplyGraph(
    val mode: NestedReplyMode = NestedReplyMode.OFF,
    val onlyAuthor: Boolean = false,
    val childrenByRootFloor: Map<Int, List<NestedReplyEntry>> = emptyMap(),
    val rootFloorByCommentIndex: Map<Int, Int> = emptyMap(),
    val rootFloorByFloorNumber: Map<Int, Int> = emptyMap(),
    val foldedCommentIndices: Set<Int> = emptySet(),
    val visibleCommentIndices: List<Int> = emptyList(),
    val floorContentByNumber: Map<Int, PeekedFloor> = emptyMap(),
) {
    /** Replies rendered inside a parent floor's inline pod; empty when nested presentation is off. */
    fun inlinePodChildren(rootFloor: Int): List<NestedReplyEntry> {
        if (onlyAuthor || mode == NestedReplyMode.OFF) return emptyList()
        return childrenByRootFloor[rootFloor].orEmpty()
    }

    /** Replies shown in the full conversation sheet regardless of whether inline pods are enabled. */
    fun conversationChildren(rootFloor: Int): List<NestedReplyEntry> =
        childrenByRootFloor[rootFloor].orEmpty()

    /** The root floor of a conversation containing [floorNumber], or [floorNumber] itself if root. */
    fun rootOf(floorNumber: Int): Int = rootFloorByFloorNumber[floorNumber] ?: floorNumber

    /** Non-null in [NestedReplyMode.INLINE] when this linear floor is also nested under an earlier root. */
    fun inlineParentBadgeFloor(commentIndex: Int): Int? =
        if (!onlyAuthor && mode == NestedReplyMode.INLINE) rootFloorByCommentIndex[commentIndex] else null

    companion object {
        val EMPTY = NestedReplyGraph()
    }
}

/** Semantic summary of a nested reply body so callers localize non-text fallbacks cleanly. */
@Immutable
sealed interface NestedReplySummary {
    data class Text(val text: String) : NestedReplySummary

    data object Image : NestedReplySummary

    data object Code : NestedReplySummary

    data object Media : NestedReplySummary

    data object Vote : NestedReplySummary

    data object Empty : NestedReplySummary
}

/**
 * Whether [ref] targets a floor inside [currentPostId].
 *
 * Bare `#N` anchors and links pointing at [currentPostId] stay inside this thread; links to a
 * different post or an external site are cross-post references and must neither group into this
 * thread's floors nor open an in-place peek for this thread.
 */
internal fun isSamePostQuoteRef(
    ref: InlineNode.QuoteRef,
    currentPostId: Long,
): Boolean {
    val trimmed = ref.url.trim()
    if (trimmed.isEmpty() || trimmed.startsWith('#')) return true
    val postRoute = NodeSeekSite.absoluteUrl(trimmed)
        ?.let(NodeSeekSite::parseInternalRoute) as? NodeSeekSite.InternalRoute.Post
    if (postRoute != null) return currentPostId <= 0L || postRoute.postId == currentPostId
    if (trimmed.startsWith('/')) {
        NodeSeekSite.parsePostRoute(trimmed)?.let { route ->
            return currentPostId <= 0L || route.postId == currentPostId
        }
    }
    return false
}

/**
 * Extracts direct floor references from a comment's own content within [currentPostId].
 *
 * Only top-level paragraphs and the outer level of top-level quote blocks are inspected: a nested
 * `> > @alice #1` inside `> @bob #5` belongs to `#5`'s quotation, not to the current reply's direct
 * target, so ignoring nested quotes preserves the actual reply chain `#1 <- #5 <- #8`.
 *
 * Floor `#0` (the opening post) is retained so replies targeting both `#0` and another floor
 * (`@op #0 @alice #20`) are recognized as multi-target rather than folded into `#20`.
 */
internal fun extractDirectQuoteTargets(
    nodes: List<RichNode>,
    currentPostId: Long = 0L,
): List<QuoteTarget> {
    val result = mutableListOf<QuoteTarget>()
    val seenFloors = HashSet<Int>()

    fun record(inlines: List<InlineNode>) {
        for (inline in inlines) {
            if (inline is InlineNode.QuoteRef) {
                if (!isSamePostQuoteRef(inline, currentPostId)) continue
                val floor = NodeSeekSite.parseFloorNumber(inline.floor) ?: continue
                if (floor >= 0 && seenFloors.add(floor)) {
                    result += QuoteTarget(floor = floor, author = inline.name)
                }
            }
        }
    }

    for (node in nodes) {
        when (node) {
            is RichNode.Paragraph -> record(node.inlines)

            is RichNode.Quote -> {
                val headerRef = node.children
                    .filterIsInstance<RichNode.Paragraph>()
                    .firstOrNull()
                    ?.inlines
                    ?.firstOrNull() as? InlineNode.QuoteRef
                if (headerRef != null) {
                    record(listOf(headerRef))
                } else {
                    node.children.filterIsInstance<RichNode.Paragraph>().forEach { record(it.inlines) }
                }
            }

            else -> Unit
        }
    }
    return result
}

/**
 * Builds the two-level conversation graph over [comments] and any out-of-band [peekedFloors].
 *
 * Pinned replies, page-1 featured copies and multi-target replies are never folded away from the
 * main stream. Single-target replies whose ancestor chain resolves to a loaded visible root floor
 * are attached to that root and folded out of top-level rows when [mode] is [NestedReplyMode.GROUPED]
 * and the root itself is not collapsed as a blocked user's floor.
 */
internal fun buildNestedReplyGraph(
    comments: List<PostContent>,
    commentSourcePages: List<Int>,
    isFeatured: (Int) -> Boolean,
    isCrossPageHotCopy: (Int) -> Boolean,
    mode: NestedReplyMode,
    onlyAuthor: Boolean,
    showBlockedContent: Boolean = false,
    postId: Long = 0L,
    peekedFloors: Map<Int, PeekedFloor> = emptyMap(),
): NestedReplyGraph {
    if (comments.isEmpty() && peekedFloors.isEmpty()) return NestedReplyGraph(mode = mode, onlyAuthor = onlyAuthor)

    val loadedIndexByFloor = LinkedHashMap<Int, Int>(comments.size)
    val floorContentByNumber = LinkedHashMap<Int, PeekedFloor>(comments.size + peekedFloors.size)

    for (index in comments.indices) {
        if (isCrossPageHotCopy(index)) continue
        val floor = NodeSeekSite.parseFloorNumber(comments[index].floor) ?: continue
        if (floor <= 0) continue
        if (floor !in loadedIndexByFloor) {
            loadedIndexByFloor[floor] = index
            val page = commentSourcePages.getOrNull(index) ?: NodeSeekSite.pageOfFloor(floor)
            floorContentByNumber[floor] = PeekedFloor(comments[index], page)
        }
    }
    for ((floor, peeked) in peekedFloors) {
        if (floor > 0 && floor !in floorContentByNumber) {
            floorContentByNumber[floor] = peeked
        }
    }

    fun isTopLevelAnchor(floor: Int): Boolean {
        val index = loadedIndexByFloor[floor] ?: return false
        val comment = comments[index]
        return comment.isPinned || isFeatured(index)
    }

    val targetsByFloor = HashMap<Int, List<QuoteTarget>>(floorContentByNumber.size)
    for ((floor, item) in floorContentByNumber) {
        val targets = extractDirectQuoteTargets(item.content.nodes, postId).filter { it.floor in 0 until floor }
        if (targets.isNotEmpty()) targetsByFloor[floor] = targets
    }

    fun directSingleParent(floor: Int): QuoteTarget? {
        if (isTopLevelAnchor(floor)) return null
        val targets = targetsByFloor[floor] ?: return null
        return targets.singleOrNull()?.takeIf { it.floor > 0 && it.floor in floorContentByNumber }
    }

    val resolvedRootByFloor = HashMap<Int, Int>(floorContentByNumber.size)
    val nonChildFloors = HashSet<Int>()

    // Path-compressed resolution guarantees O(n) total work even on long linear reply chains.
    fun resolveRoot(floor: Int): Int? {
        resolvedRootByFloor[floor]?.let { return it }
        if (floor in nonChildFloors) return null
        val firstParent = directSingleParent(floor)
        if (firstParent == null) {
            nonChildFloors += floor
            return null
        }
        var current = firstParent.floor
        var path: MutableList<Int>? = null
        val visited = HashSet<Int>(4).apply { add(floor) }
        while (true) {
            resolvedRootByFloor[current]?.let { cachedRoot ->
                current = cachedRoot
                break
            }
            if (current in nonChildFloors) break
            if (!visited.add(current)) break
            val next = directSingleParent(current)
            if (next == null) {
                nonChildFloors += current
                break
            }
            if (path == null) path = mutableListOf(current) else path.add(current)
            current = next.floor
        }
        if (current == floor || current !in floorContentByNumber) {
            nonChildFloors += floor
            return null
        }
        resolvedRootByFloor[floor] = current
        path?.forEach { node ->
            if (node != current) resolvedRootByFloor[node] = current
        }
        return current
    }

    val groupedByRoot = LinkedHashMap<Int, MutableList<NestedReplyEntry>>()
    val rootByCommentIndex = HashMap<Int, Int>()
    val foldedIndices = HashSet<Int>()

    for ((floor, item) in floorContentByNumber) {
        val commentIndex = loadedIndexByFloor[floor]
        val targets = targetsByFloor[floor].orEmpty()
        if (targets.isEmpty()) continue

        if (targets.size == 1) {
            val direct = targets.single()
            if (direct.floor <= 0) continue
            val rootFloor = resolveRoot(floor) ?: continue
            val rootContent = floorContentByNumber[rootFloor]?.content
            val rootSourcePage = floorContentByNumber[rootFloor]?.page ?: NodeSeekSite.pageOfFloor(rootFloor)
            val rootIsHiddenBlocked = rootContent?.isBlocked == true && !showBlockedContent
            val parentAuthor = floorContentByNumber[direct.floor]?.content?.authorName
                ?.takeIf(String::isNotBlank)
                ?: direct.author
            val entry =
                NestedReplyEntry(
                    commentIndex = commentIndex,
                    comment = item.content,
                    floorNumber = floor,
                    sourcePage = item.page,
                    directParentFloor = direct.floor,
                    rootFloor = rootFloor,
                    replyToAuthor = parentAuthor,
                    isCrossPage = item.page != rootSourcePage,
                    isMultiTarget = false,
                )
            groupedByRoot.getOrPut(rootFloor) { mutableListOf() }.add(entry)
            if (commentIndex != null && rootFloor in loadedIndexByFloor) {
                rootByCommentIndex[commentIndex] = rootFloor
                // Never hide normal replies under a blocked root floor that BlockAware collapses.
                if (!onlyAuthor && mode == NestedReplyMode.GROUPED && !rootIsHiddenBlocked) {
                    foldedIndices += commentIndex
                }
            }
        } else {
            // Multi-target replies stay visible in the main stream, while also showing up inside
            // each referenced root's conversation so readers inspecting a thread do not miss them.
            val attachedRoots = HashSet<Int>()
            for (target in targets) {
                if (target.floor <= 0 || target.floor !in floorContentByNumber) continue
                val rootFloor = resolveRoot(target.floor) ?: target.floor
                if (!attachedRoots.add(rootFloor)) continue
                val rootSourcePage = floorContentByNumber[rootFloor]?.page ?: NodeSeekSite.pageOfFloor(rootFloor)
                val parentAuthor = floorContentByNumber[target.floor]?.content?.authorName
                    ?.takeIf(String::isNotBlank)
                    ?: target.author
                groupedByRoot.getOrPut(rootFloor) { mutableListOf() }.add(
                    NestedReplyEntry(
                        commentIndex = commentIndex,
                        comment = item.content,
                        floorNumber = floor,
                        sourcePage = item.page,
                        directParentFloor = target.floor,
                        rootFloor = rootFloor,
                        replyToAuthor = parentAuthor,
                        isCrossPage = item.page != rootSourcePage,
                        isMultiTarget = true,
                    ),
                )
            }
        }
    }

    val sortedChildren = groupedByRoot.mapValues { (_, list) ->
        list.sortedBy(NestedReplyEntry::floorNumber)
    }
    val visibleIndices =
        if (foldedIndices.isEmpty()) {
            comments.indices.toList()
        } else {
            comments.indices.filterNot(foldedIndices::contains)
        }

    return NestedReplyGraph(
        mode = mode,
        onlyAuthor = onlyAuthor,
        childrenByRootFloor = sortedChildren,
        rootFloorByCommentIndex = rootByCommentIndex,
        rootFloorByFloorNumber = resolvedRootByFloor,
        foldedCommentIndices = foldedIndices,
        visibleCommentIndices = visibleIndices,
        floorContentByNumber = floorContentByNumber,
    )
}

/**
 * Produces a concise summary for an inline nested-reply preview row, stripping the redundant
 * leading quote reference and quoted block that merely repeat the parent floor above it.
 */
internal fun PostContent.nestedPreviewSummary(
    directParentFloor: Int? = null,
    currentPostId: Long = 0L,
): NestedReplySummary {
    val text = buildString {
        var strippedLeadingRef = false
        for (node in nodes) {
            when (node) {
                is RichNode.Quote -> {
                    // Skip the outer blockquote when it repeats the parent we are already sitting under.
                    val quoteRef = node.children
                        .filterIsInstance<RichNode.Paragraph>()
                        .firstOrNull()
                        ?.inlines
                        ?.firstOrNull() as? InlineNode.QuoteRef
                    val quoteFloor = quoteRef
                        ?.takeIf { isSamePostQuoteRef(it, currentPostId) }
                        ?.let { NodeSeekSite.parseFloorNumber(it.floor) }
                    if (directParentFloor != null && quoteFloor == directParentFloor) continue
                    val nestedText = node.children.plainParagraphText()
                    if (nestedText.isNotEmpty()) appendSeparated(nestedText)
                }

                is RichNode.Paragraph -> {
                    val line = buildString {
                        for (inline in node.inlines) {
                            if (inline is InlineNode.QuoteRef && !strippedLeadingRef && isSamePostQuoteRef(inline, currentPostId)) {
                                val refFloor = NodeSeekSite.parseFloorNumber(inline.floor)
                                if (directParentFloor == null || refFloor == directParentFloor) {
                                    strippedLeadingRef = true
                                    continue
                                }
                            }
                            when (inline) {
                                is InlineNode.Text -> append(inline.text)
                                is InlineNode.Link -> append(inline.text)
                                is InlineNode.QuoteRef -> append("@${inline.name} ${inline.floor}")
                                is InlineNode.Sticker -> inline.alt?.let(::append)
                                is InlineNode.Image -> inline.alt?.let(::append)
                                InlineNode.LineBreak -> append(' ')
                            }
                        }
                    }.trim()
                    if (line.isNotEmpty()) appendSeparated(line)
                }

                is RichNode.Heading -> {
                    val heading = node.inlines.inlineSummaryText()
                    if (heading.isNotEmpty()) appendSeparated(heading)
                }

                is RichNode.ListBlock -> {
                    val first = node.items.firstOrNull()?.plainParagraphText().orEmpty()
                    if (first.isNotEmpty()) appendSeparated(first)
                }

                else -> Unit
            }
        }
    }.replace(WHITESPACE_RUN, " ").trim()

    if (text.isNotEmpty()) return NestedReplySummary.Text(text)
    return when {
        nodes.any { it is RichNode.BlockImage } -> NestedReplySummary.Image
        nodes.any { it is RichNode.CodeBlock } -> NestedReplySummary.Code
        nodes.any { it is RichNode.EmbeddedMedia } -> NestedReplySummary.Media
        nodes.any { it is RichNode.VotePlaceholder } -> NestedReplySummary.Vote
        else -> NestedReplySummary.Empty
    }
}

private fun StringBuilder.appendSeparated(part: String) {
    if (isNotEmpty()) append(' ')
    append(part)
}

private fun List<RichNode>.plainParagraphText(): String =
    mapNotNull { node ->
        when (node) {
            is RichNode.Paragraph -> node.inlines.inlineSummaryText().takeIf(String::isNotBlank)
            is RichNode.Heading -> node.inlines.inlineSummaryText().takeIf(String::isNotBlank)
            else -> null
        }
    }.joinToString(" ")

private fun List<InlineNode>.inlineSummaryText(): String =
    buildString {
        for (inline in this@inlineSummaryText) {
            when (inline) {
                is InlineNode.Text -> append(inline.text)
                is InlineNode.Link -> append(inline.text)
                is InlineNode.QuoteRef -> append("@${inline.name} ${inline.floor}")
                is InlineNode.Sticker -> inline.alt?.let(::append)
                is InlineNode.Image -> inline.alt?.let(::append)
                InlineNode.LineBreak -> append(' ')
            }
        }
    }.trim()

private val WHITESPACE_RUN = Regex("""\s+""")
