package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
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
    /** Other same-post floors this multi-target reply addressed besides [directParentFloor] and [rootFloor]. */
    val otherTargets: List<QuoteTarget> = emptyList(),
)

/**
 * Maximum visual indentation depth for [NestedReplyMode.TREE] on narrow screens.
 *
 * Depths `0..3` indent successively with elbow connectors; deeper replies align under depth 3 and
 * display a `▸ author` target label so body prose remains comfortably readable.
 */
internal const val MAX_TREE_INDENT_DEPTH = 3

/**
 * One flattened row of a [NestedReplyMode.TREE] conversation forest, aligned 1:1 with
 * [NestedReplyGraph.visibleCommentIndices].
 */
@Immutable
data class TreeCommentRow(
    val commentIndex: Int,
    val floorNumber: Int?,
    val rootFloor: Int?,
    val directParentFloor: Int?,
    val replyToAuthor: String?,
    val depth: Int,
    val visualDepth: Int,
    /**
     * Bitmask of visual rails (`0 until MAX_TREE_INDENT_DEPTH`) that exit the bottom edge of this
     * row into the next visible row of the same root tree.
     */
    val outgoingRailsMask: Int,
    val hasChildren: Boolean,
    val isCollapsed: Boolean,
    val totalDescendantCount: Int,
    val isTreeStart: Boolean,
    val isTreeEnd: Boolean,
    val isCrossPage: Boolean,
    val sourcePage: Int,
    /** Out-of-band cross-page replies in this root's conversation not currently in loaded `comments`. */
    val extraCrossPageCount: Int = 0,
) {
    /** True when the guide rail for visual column [level] continues below this row. */
    fun hasOutgoingRail(level: Int): Boolean =
        level in 0 until MAX_TREE_INDENT_DEPTH && (outgoingRailsMask and (1 shl level)) != 0
}

/**
 * Client-side conversation index built from loaded (and optionally peeked) floors.
 *
 * [childrenByRootFloor] is always computed so quote peek and conversation drawers work even when
 * [mode] is [NestedReplyMode.OFF]. Presentation-specific fields ([foldedCommentIndices],
 * [visibleCommentIndices], [treeRows], and [inlinePodChildren]) depend on the active mode.
 */
@Immutable
data class NestedReplyGraph(
    val mode: NestedReplyMode = NestedReplyMode.OFF,
    val onlyAuthor: Boolean = false,
    val childrenByRootFloor: Map<Int, List<NestedReplyEntry>> = emptyMap(),
    val rootFloorByCommentIndex: Map<Int, Int> = emptyMap(),
    val rootFloorByFloorNumber: Map<Int, Int> = emptyMap(),
    val directParentFloorByFloor: Map<Int, Int> = emptyMap(),
    val foldedCommentIndices: Set<Int> = emptySet(),
    val collapsedAnchorByCommentIndex: Map<Int, Int> = emptyMap(),
    val visibleCommentIndices: List<Int> = emptyList(),
    val treeRows: List<TreeCommentRow> = emptyList(),
    val floorContentByNumber: Map<Int, PeekedFloor> = emptyMap(),
) {
    /** Replies rendered inside a parent floor's inline pod; empty outside GROUPED / INLINE modes. */
    fun inlinePodChildren(rootFloor: Int): List<NestedReplyEntry> {
        if (onlyAuthor || (mode != NestedReplyMode.GROUPED && mode != NestedReplyMode.INLINE)) return emptyList()
        return childrenByRootFloor[rootFloor].orEmpty()
    }

    /** Replies shown in the full conversation sheet regardless of whether inline pods are enabled. */
    fun conversationChildren(rootFloor: Int): List<NestedReplyEntry> =
        childrenByRootFloor[rootFloor].orEmpty()

    /** The root floor of a conversation containing [floorNumber], or [floorNumber] itself if root. */
    fun rootOf(floorNumber: Int): Int = rootFloorByFloorNumber[floorNumber] ?: floorNumber

    /** Ancestor floors (nearest parent first) of [floorNumber] in the single-parent reply chain. */
    fun ancestorFloorsOf(floorNumber: Int): List<Int> {
        val result = mutableListOf<Int>()
        val visited = HashSet<Int>(4).apply { add(floorNumber) }
        var current = directParentFloorByFloor[floorNumber]
        while (current != null && visited.add(current)) {
            result += current
            current = directParentFloorByFloor[current]
        }
        return result
    }

    /** Visible floor that currently represents [foldedCommentIndex] when it is folded or collapsed. */
    fun foldedAnchorFloor(foldedCommentIndex: Int): Int? =
        collapsedAnchorByCommentIndex[foldedCommentIndex] ?: rootFloorByCommentIndex[foldedCommentIndex]

    /** Non-null in [NestedReplyMode.INLINE] when this linear floor is also nested under an earlier root. */
    fun inlineParentBadgeFloor(commentIndex: Int): Int? =
        if (!onlyAuthor && mode == NestedReplyMode.INLINE) rootFloorByCommentIndex[commentIndex] else null

    /** Non-null in [NestedReplyMode.TREE] for the rendered row at [slot]. */
    fun treeRowAt(slot: Int): TreeCommentRow? = treeRows.getOrNull(slot)

    companion object {
        val EMPTY = NestedReplyGraph()
    }
}

/** Semantic summary of a nested reply body so callers localize non-text fallbacks cleanly. */
@Immutable
sealed interface NestedReplySummary {
    data class Text(val text: AnnotatedString, val stickerUrls: Set<String> = emptySet()) : NestedReplySummary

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
 * Extracts consecutive leading same-post reply headers from [nodes] — the exact set of leading
 * quote references and quoted blocks that [nestedPreviewSummary] strips before the first real body
 * content, excluding mid-body mentions and cross-post references.
 */
internal fun extractLeadingQuoteTargets(
    nodes: List<RichNode>,
    selfFloor: Int?,
    currentPostId: Long = 0L,
): List<QuoteTarget> {
    val result = mutableListOf<QuoteTarget>()
    val seenFloors = HashSet<Int>()

    fun recordIfHeader(ref: InlineNode.QuoteRef): Boolean {
        if (!isSamePostQuoteRef(ref, currentPostId)) return false
        val refFloor = NodeSeekSite.parseFloorNumber(ref.floor) ?: return false
        if (selfFloor != null && refFloor !in 0 until selfFloor) return false
        if (refFloor >= 0 && seenFloors.add(refFloor)) {
            result += QuoteTarget(floor = refFloor, author = ref.name)
        }
        return true
    }

    for (node in nodes) {
        when (node) {
            is RichNode.Quote -> {
                val quoteRef = node.children
                    .filterIsInstance<RichNode.Paragraph>()
                    .firstOrNull()
                    ?.inlines
                    ?.firstOrNull() as? InlineNode.QuoteRef
                if (quoteRef != null && recordIfHeader(quoteRef)) continue
                return result
            }

            is RichNode.Paragraph -> {
                for (inline in node.inlines) {
                    when (inline) {
                        is InlineNode.Text -> if (inline.text.isNotBlank()) return result
                        InlineNode.LineBreak -> Unit
                        is InlineNode.QuoteRef -> if (!recordIfHeader(inline)) return result
                        is InlineNode.Link -> if (inline.text.isNotBlank()) return result
                        is InlineNode.Image -> if (!inline.alt.isNullOrBlank()) return result
                        is InlineNode.Sticker -> return result
                    }
                }
            }

            else -> return result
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
    collapsedTreeFloors: Set<Int> = emptySet(),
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
    val directParentByFloor = HashMap<Int, Int>()
    val directAuthorByFloor = HashMap<Int, String>()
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
            directParentByFloor[floor] = direct.floor
            directAuthorByFloor[floor] = parentAuthor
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
            // Group by resolved root and prefer the root itself when both a root and its child are
            // quoted so the attached entry does not depend on the author's quote order.
            val targetsByRoot = LinkedHashMap<Int, MutableList<QuoteTarget>>()
            for (target in targets) {
                if (target.floor <= 0 || target.floor !in floorContentByNumber) continue
                val rootFloor = resolveRoot(target.floor) ?: target.floor
                targetsByRoot.getOrPut(rootFloor) { mutableListOf() }.add(target)
            }
            val leadingTargets = extractLeadingQuoteTargets(
                nodes = item.content.nodes,
                selfFloor = floor,
                currentPostId = postId,
            )
            val leadingFloors = leadingTargets.mapTo(HashSet(leadingTargets.size)) { it.floor }
            for ((rootFloor, rootTargets) in targetsByRoot) {
                val candidates = rootTargets.filter { it.floor in leadingFloors }.ifEmpty { rootTargets }
                val primaryTarget = candidates.firstOrNull { it.floor == rootFloor } ?: candidates.first()
                val rootSourcePage = floorContentByNumber[rootFloor]?.page ?: NodeSeekSite.pageOfFloor(rootFloor)
                val parentAuthor = floorContentByNumber[primaryTarget.floor]?.content?.authorName
                    ?.takeIf(String::isNotBlank)
                    ?: primaryTarget.author
                val otherTargets = leadingTargets.filter { it.floor != primaryTarget.floor && it.floor != rootFloor }
                groupedByRoot.getOrPut(rootFloor) { mutableListOf() }.add(
                    NestedReplyEntry(
                        commentIndex = commentIndex,
                        comment = item.content,
                        floorNumber = floor,
                        sourcePage = item.page,
                        directParentFloor = primaryTarget.floor,
                        rootFloor = rootFloor,
                        replyToAuthor = parentAuthor,
                        isCrossPage = item.page != rootSourcePage,
                        isMultiTarget = true,
                        otherTargets = otherTargets,
                    ),
                )
            }
        }
    }

    val sortedChildren = groupedByRoot.mapValues { (_, list) ->
        list.sortedBy(NestedReplyEntry::floorNumber)
    }

    if (!onlyAuthor && mode == NestedReplyMode.TREE) {
        val treeProjection =
            buildTreeProjection(
                comments = comments,
                commentSourcePages = commentSourcePages,
                isCrossPageHotCopy = isCrossPageHotCopy,
                loadedIndexByFloor = loadedIndexByFloor,
                floorContentByNumber = floorContentByNumber,
                directParentByFloor = directParentByFloor,
                directAuthorByFloor = directAuthorByFloor,
                sortedChildrenByRoot = sortedChildren,
                showBlockedContent = showBlockedContent,
                collapsedTreeFloors = collapsedTreeFloors,
            )
        return NestedReplyGraph(
            mode = mode,
            onlyAuthor = false,
            childrenByRootFloor = sortedChildren,
            rootFloorByCommentIndex = rootByCommentIndex,
            rootFloorByFloorNumber = resolvedRootByFloor,
            directParentFloorByFloor = directParentByFloor,
            foldedCommentIndices = treeProjection.collapsedCommentIndices,
            collapsedAnchorByCommentIndex = treeProjection.collapsedAnchorByCommentIndex,
            visibleCommentIndices = treeProjection.visibleCommentIndices,
            treeRows = treeProjection.treeRows,
            floorContentByNumber = floorContentByNumber,
        )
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
        directParentFloorByFloor = directParentByFloor,
        foldedCommentIndices = foldedIndices,
        visibleCommentIndices = visibleIndices,
        floorContentByNumber = floorContentByNumber,
    )
}

private class TreeProjection(
    val visibleCommentIndices: List<Int>,
    val treeRows: List<TreeCommentRow>,
    val collapsedCommentIndices: Set<Int>,
    val collapsedAnchorByCommentIndex: Map<Int, Int>,
)

private class PendingTreeRow(
    val commentIndex: Int,
    val floorNumber: Int?,
    val rootFloor: Int?,
    val directParentFloor: Int?,
    val replyToAuthor: String?,
    val depth: Int,
    val visualDepth: Int,
    val hasChildren: Boolean,
    val isCollapsed: Boolean,
    val totalDescendantCount: Int,
    val isCrossPage: Boolean,
    val sourcePage: Int,
)

private class TreeVisitFrame(
    val commentIndex: Int,
    val floor: Int?,
    val depth: Int,
    val directParentFloor: Int?,
    val replyToAuthor: String?,
)

private fun buildTreeProjection(
    comments: List<PostContent>,
    commentSourcePages: List<Int>,
    isCrossPageHotCopy: (Int) -> Boolean,
    loadedIndexByFloor: Map<Int, Int>,
    floorContentByNumber: Map<Int, PeekedFloor>,
    directParentByFloor: Map<Int, Int>,
    directAuthorByFloor: Map<Int, String>,
    sortedChildrenByRoot: Map<Int, List<NestedReplyEntry>>,
    showBlockedContent: Boolean,
    collapsedTreeFloors: Set<Int>,
): TreeProjection {
    val attachedChildIndices = HashSet<Int>()
    val loadedChildrenByParentFloor = HashMap<Int, MutableList<Int>>()
    val nearestLoadedForUnloaded = HashMap<Int, Int>()
    val loadedRootByFloor = HashMap<Int, Int>(loadedIndexByFloor.size)

    fun nearestLoadedParentFloor(floor: Int): Int? {
        val firstParent = directParentByFloor[floor] ?: return null
        if (firstParent in loadedIndexByFloor) return firstParent
        nearestLoadedForUnloaded[firstParent]?.let { cached ->
            return cached.takeIf { it > 0 }
        }
        var current: Int = firstParent
        var path: MutableList<Int>? = null
        val visited = HashSet<Int>(4).apply { add(floor) }
        var resolved = 0
        while (visited.add(current)) {
            if (current in loadedIndexByFloor) {
                resolved = current
                break
            }
            val cached = nearestLoadedForUnloaded[current]
            if (cached != null) {
                resolved = cached
                break
            }
            if (path == null) path = mutableListOf(current) else path.add(current)
            current = directParentByFloor[current] ?: break
        }
        path?.forEach { node -> nearestLoadedForUnloaded[node] = resolved }
        return resolved.takeIf { it > 0 }
    }

    // Path-compressed resolution guarantees amortized O(n) work even on deep linear reply chains.
    fun loadedRootFloorOf(startLoadedFloor: Int): Int {
        loadedRootByFloor[startLoadedFloor]?.let { return it }
        val firstParent = nearestLoadedParentFloor(startLoadedFloor)
            ?: run {
                loadedRootByFloor[startLoadedFloor] = startLoadedFloor
                return startLoadedFloor
            }
        loadedRootByFloor[firstParent]?.let { cachedRoot ->
            loadedRootByFloor[startLoadedFloor] = cachedRoot
            return cachedRoot
        }
        var current: Int = firstParent
        var path: MutableList<Int>? = null
        val visited = HashSet<Int>(4).apply { add(startLoadedFloor) }
        while (true) {
            loadedRootByFloor[current]?.let { cachedRoot ->
                current = cachedRoot
                break
            }
            if (!visited.add(current)) break
            val next = nearestLoadedParentFloor(current) ?: break
            if (path == null) path = mutableListOf(current) else path.add(current)
            current = next
        }
        loadedRootByFloor[startLoadedFloor] = current
        loadedRootByFloor[current] = current
        path?.forEach { node -> loadedRootByFloor[node] = current }
        return current
    }

    for (index in comments.indices) {
        if (isCrossPageHotCopy(index)) continue
        val floor = NodeSeekSite.parseFloorNumber(comments[index].floor) ?: continue
        // Build the on-screen tree strictly from loaded ancestors so peeking an unloaded cross-page
        // root (e.g. #1 while reading page 2's #11 -> #12) never detaches #12 from #11.
        val loadedParent = nearestLoadedParentFloor(floor) ?: continue
        val loadedRootFloor = loadedRootFloorOf(loadedParent)
        loadedRootByFloor[floor] = loadedRootFloor
        val loadedRootContent = floorContentByNumber[loadedRootFloor]?.content
        val rootIsHiddenBlocked = loadedRootContent?.isBlocked == true && !showBlockedContent
        if (rootIsHiddenBlocked) continue
        attachedChildIndices += index
        loadedChildrenByParentFloor.getOrPut(loadedParent) { mutableListOf() }.add(index)
    }

    loadedChildrenByParentFloor.values.forEach { children ->
        children.sortBy { NodeSeekSite.parseFloorNumber(comments[it].floor) ?: Int.MAX_VALUE }
    }

    val descendantCounts = HashMap<Int, Int>(loadedChildrenByParentFloor.size)
    fun countDescendants(startFloor: Int): Int {
        descendantCounts[startFloor]?.let { return it }
        val pending = ArrayDeque<Int>()
        val order = ArrayList<Int>()
        pending.addLast(startFloor)
        while (pending.isNotEmpty()) {
            val floor = pending.removeLast()
            if (floor in descendantCounts) continue
            val children = loadedChildrenByParentFloor[floor]
            if (children == null) {
                descendantCounts[floor] = 0
                continue
            }
            order += floor
            for (childIndex in children) {
                val childFloor = NodeSeekSite.parseFloorNumber(comments[childIndex].floor)
                if (childFloor != null && childFloor !in descendantCounts) {
                    pending.addLast(childFloor)
                }
            }
        }
        for (i in order.lastIndex downTo 0) {
            val floor = order[i]
            var total = 0
            for (childIndex in loadedChildrenByParentFloor[floor].orEmpty()) {
                total += 1
                val childFloor = NodeSeekSite.parseFloorNumber(comments[childIndex].floor)
                if (childFloor != null) total += descendantCounts[childFloor] ?: 0
            }
            descendantCounts[floor] = total
        }
        return descendantCounts[startFloor] ?: 0
    }

    val visibleIndices = ArrayList<Int>(comments.size)
    val rows = ArrayList<TreeCommentRow>(comments.size)
    val collapsedIndices = HashSet<Int>()
    val collapsedAnchors = HashMap<Int, Int>()

    fun recordCollapsedSubtree(parentFloor: Int, anchorFloor: Int) {
        val stack = ArrayDeque<Int>()
        loadedChildrenByParentFloor[parentFloor]?.forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val childIndex = stack.removeLast()
            if (collapsedIndices.add(childIndex)) {
                collapsedAnchors[childIndex] = anchorFloor
                val childFloor = NodeSeekSite.parseFloorNumber(comments[childIndex].floor)
                if (childFloor != null) {
                    loadedChildrenByParentFloor[childFloor]?.forEach(stack::addLast)
                }
            }
        }
    }

    for (rootIndex in comments.indices) {
        if (rootIndex in attachedChildIndices) continue
        val isHotCopy = isCrossPageHotCopy(rootIndex)
        val rootFloor = NodeSeekSite.parseFloorNumber(comments[rootIndex].floor)
        val rootPage = commentSourcePages.getOrNull(rootIndex)
            ?: rootFloor?.let(NodeSeekSite::pageOfFloor)
            ?: 1
        val treeBuffer = ArrayList<PendingTreeRow>()
        val visitStack = ArrayDeque<TreeVisitFrame>()
        visitStack.addLast(
            TreeVisitFrame(
                commentIndex = rootIndex,
                floor = rootFloor,
                depth = 0,
                directParentFloor = null,
                replyToAuthor = null,
            ),
        )
        while (visitStack.isNotEmpty()) {
            val frame = visitStack.removeLast()
            val children =
                if (!isHotCopy && frame.floor != null) {
                    loadedChildrenByParentFloor[frame.floor].orEmpty()
                } else {
                    emptyList()
                }
            val hasChildren = children.isNotEmpty()
            val isCollapsed = hasChildren && frame.floor != null && frame.floor in collapsedTreeFloors
            val totalDescendants = if (hasChildren && frame.floor != null) countDescendants(frame.floor) else 0
            val commentPage = commentSourcePages.getOrNull(frame.commentIndex)
                ?: frame.floor?.let(NodeSeekSite::pageOfFloor)
                ?: rootPage
            treeBuffer +=
                PendingTreeRow(
                    commentIndex = frame.commentIndex,
                    floorNumber = frame.floor,
                    rootFloor = rootFloor,
                    directParentFloor = frame.directParentFloor,
                    replyToAuthor = frame.replyToAuthor,
                    depth = frame.depth,
                    visualDepth = frame.depth.coerceAtMost(MAX_TREE_INDENT_DEPTH),
                    hasChildren = hasChildren,
                    isCollapsed = isCollapsed,
                    totalDescendantCount = totalDescendants,
                    isCrossPage = frame.depth > 0 && commentPage != rootPage,
                    sourcePage = commentPage,
                )
            if (hasChildren && frame.floor != null) {
                if (isCollapsed) {
                    recordCollapsedSubtree(frame.floor, anchorFloor = frame.floor)
                } else {
                    for (i in children.lastIndex downTo 0) {
                        val childIndex = children[i]
                        val childFloor = NodeSeekSite.parseFloorNumber(comments[childIndex].floor)
                        val trueParent = childFloor?.let(directParentByFloor::get) ?: frame.floor
                        val targetAuthor =
                            childFloor?.let(directAuthorByFloor::get)
                                ?: floorContentByNumber[trueParent]?.content?.authorName
                        visitStack.addLast(
                            TreeVisitFrame(
                                commentIndex = childIndex,
                                floor = childFloor,
                                depth = frame.depth + 1,
                                directParentFloor = trueParent,
                                replyToAuthor = targetAuthor,
                            ),
                        )
                    }
                }
            }
        }

        val outgoingMasks = IntArray(treeBuffer.size)
        var activeBelow = 0
        for (i in treeBuffer.lastIndex downTo 0) {
            outgoingMasks[i] = activeBelow
            val v = treeBuffer[i].visualDepth
            activeBelow = activeBelow and ((1 shl v) - 1)
            if (v > 0) activeBelow = activeBelow or (1 shl (v - 1))
        }

        val extraCrossPage =
            if (!isHotCopy && rootFloor != null) {
                sortedChildrenByRoot[rootFloor].orEmpty().count { it.commentIndex == null }
            } else {
                0
            }

        for (i in treeBuffer.indices) {
            val pending = treeBuffer[i]
            val isEnd = i == treeBuffer.lastIndex
            visibleIndices += pending.commentIndex
            rows +=
                TreeCommentRow(
                    commentIndex = pending.commentIndex,
                    floorNumber = pending.floorNumber,
                    rootFloor = pending.rootFloor,
                    directParentFloor = pending.directParentFloor,
                    replyToAuthor = pending.replyToAuthor,
                    depth = pending.depth,
                    visualDepth = pending.visualDepth,
                    outgoingRailsMask = outgoingMasks[i],
                    hasChildren = pending.hasChildren,
                    isCollapsed = pending.isCollapsed,
                    totalDescendantCount = pending.totalDescendantCount,
                    isTreeStart = i == 0,
                    isTreeEnd = isEnd,
                    isCrossPage = pending.isCrossPage,
                    sourcePage = pending.sourcePage,
                    extraCrossPageCount = if (isEnd) extraCrossPage else 0,
                )
        }
    }

    return TreeProjection(
        visibleCommentIndices = visibleIndices,
        treeRows = rows,
        collapsedCommentIndices = collapsedIndices,
        collapsedAnchorByCommentIndex = collapsedAnchors,
    )
}

/**
 * Strips the redundant outer blockquote and/or leading `@parent #N` quote reference that merely
 * repeat [directParentFloor] when this reply is already positioned directly under that parent in
 * [NestedReplyMode.TREE]. Falls back to [nodes] untouched if stripping would leave an empty body.
 */
internal fun nodesWithoutDirectParentQuote(
    nodes: List<RichNode>,
    directParentFloor: Int,
    currentPostId: Long = 0L,
): List<RichNode> {
    if (nodes.isEmpty() || directParentFloor <= 0) return nodes
    var strippedQuote = false
    var strippedLeadingRef = false
    val result = ArrayList<RichNode>(nodes.size)

    for (node in nodes) {
        when (node) {
            is RichNode.Quote -> {
                if (!strippedQuote && !strippedLeadingRef && result.isEmpty()) {
                    val quoteRef = node.children
                        .filterIsInstance<RichNode.Paragraph>()
                        .firstOrNull()
                        ?.inlines
                        ?.firstOrNull() as? InlineNode.QuoteRef
                    val quoteFloor = quoteRef
                        ?.takeIf { isSamePostQuoteRef(it, currentPostId) }
                        ?.let { NodeSeekSite.parseFloorNumber(it.floor) }
                    if (quoteFloor == directParentFloor) {
                        strippedQuote = true
                        continue
                    }
                }
                result += node
            }

            is RichNode.Paragraph -> {
                if (!strippedLeadingRef && result.isEmpty()) {
                    val trimmed = stripLeadingParentRef(node.inlines, directParentFloor, currentPostId)
                    if (trimmed != null) {
                        strippedLeadingRef = true
                        if (trimmed.isNotEmpty()) result += RichNode.Paragraph(trimmed)
                        continue
                    }
                }
                result += node
            }

            else -> result += node
        }
    }
    return result.ifEmpty { nodes }
}

private fun stripLeadingParentRef(
    inlines: List<InlineNode>,
    directParentFloor: Int,
    currentPostId: Long,
): List<InlineNode>? {
    var refIndex = -1
    for (i in inlines.indices) {
        when (val inline = inlines[i]) {
            is InlineNode.Text -> if (inline.text.isNotBlank()) return null

            InlineNode.LineBreak -> continue

            is InlineNode.QuoteRef -> {
                if (!isSamePostQuoteRef(inline, currentPostId)) return null
                if (NodeSeekSite.parseFloorNumber(inline.floor) != directParentFloor) return null
                refIndex = i
                break
            }

            else -> return null
        }
    }
    if (refIndex < 0) return null
    val remaining = ArrayList<InlineNode>(inlines.size - refIndex - 1)
    var trimmingLead = true
    for (i in (refIndex + 1) until inlines.size) {
        val inline = inlines[i]
        if (trimmingLead) {
            when (inline) {
                InlineNode.LineBreak -> continue

                is InlineNode.Text -> {
                    val trimmed = inline.text.trimStart()
                    if (trimmed.isNotEmpty()) {
                        remaining += InlineNode.Text(trimmed)
                        trimmingLead = false
                    }
                }

                else -> {
                    remaining += inline
                    trimmingLead = false
                }
            }
        } else {
            remaining += inline
        }
    }
    return remaining
}

/**
 * Produces a concise summary for an inline nested-reply preview row, stripping leading same-post
 * reply headers (consecutive quote references and quoted blocks) while preserving mid-body and
 * cross-post references.
 */
internal fun PostContent.nestedPreviewSummary(
    stickerFallback: String,
    directParentFloor: Int? = null,
    currentPostId: Long = 0L,
): NestedReplySummary {
    val selfFloor = NodeSeekSite.parseFloorNumber(floor)
    val stickerUrls = mutableSetOf<String>()

    fun isLeadingReplyRef(ref: InlineNode.QuoteRef): Boolean {
        if (!isSamePostQuoteRef(ref, currentPostId)) return false
        val refFloor = NodeSeekSite.parseFloorNumber(ref.floor) ?: return false
        if (directParentFloor != null && refFloor == directParentFloor) return true
        return selfFloor == null || refFloor in 0 until selfFloor
    }

    val text = buildAnnotatedString {
        var inLeadingHeader = true
        val pending = StringBuilder()

        // Normalize whitespace before inserting each sticker so its inline range stays intact.
        fun flushText(last: Boolean = false) {
            val part = pending.toString().replace(WHITESPACE_RUN, " ")
            val trimmed = if (length == 0) part.trimStart() else part
            append(if (last) trimmed.trimEnd() else trimmed)
            pending.clear()
        }

        fun appendLine(inlines: List<InlineNode>, stripLeadingRefs: Boolean = false) {
            if (!inLeadingHeader) pending.append(' ')
            for (inline in inlines) {
                when (inline) {
                    is InlineNode.Text -> {
                        if (stripLeadingRefs && inLeadingHeader && inline.text.isBlank()) continue
                        if (inline.text.isNotBlank()) inLeadingHeader = false
                        pending.append(inline.text)
                    }

                    is InlineNode.Link -> {
                        if (inline.text.isNotBlank()) inLeadingHeader = false
                        pending.append(inline.text)
                    }

                    is InlineNode.Image -> {
                        inline.alt?.let { alt ->
                            if (alt.isNotBlank()) inLeadingHeader = false
                            pending.append(alt)
                        }
                    }

                    InlineNode.LineBreak -> {
                        if (stripLeadingRefs && inLeadingHeader) continue
                        pending.append(' ')
                    }

                    is InlineNode.QuoteRef -> {
                        if (stripLeadingRefs && inLeadingHeader && isLeadingReplyRef(inline)) {
                            continue
                        }
                        inLeadingHeader = false
                        pending.append("@${inline.name} ${inline.floor}")
                    }

                    is InlineNode.Sticker -> {
                        inLeadingHeader = false
                        val label = inline.alt?.trim().orEmpty().ifEmpty { stickerFallback }
                        if (inline.url.isBlank()) {
                            pending.append(label)
                            continue
                        }
                        flushText()
                        stickerUrls.add(inline.url)
                        appendInlineContent(inline.url, label)
                    }
                }
            }
        }

        fun appendParagraphs(blocks: List<RichNode>) {
            for (block in blocks) {
                when (block) {
                    is RichNode.Paragraph -> appendLine(block.inlines)
                    is RichNode.Heading -> appendLine(block.inlines)
                    else -> Unit
                }
            }
        }

        for (node in nodes) {
            when (node) {
                is RichNode.Quote -> {
                    // Skip leading blockquotes that quote earlier floors in this thread.
                    val quoteRef = node.children
                        .filterIsInstance<RichNode.Paragraph>()
                        .firstOrNull()
                        ?.inlines
                        ?.firstOrNull() as? InlineNode.QuoteRef
                    if (inLeadingHeader && quoteRef != null && isLeadingReplyRef(quoteRef)) continue
                    inLeadingHeader = false
                    appendParagraphs(node.children)
                }

                is RichNode.Paragraph -> appendLine(node.inlines, stripLeadingRefs = true)

                is RichNode.Heading -> {
                    inLeadingHeader = false
                    appendLine(node.inlines)
                }

                is RichNode.ListBlock -> {
                    inLeadingHeader = false
                    node.items.firstOrNull()?.let(::appendParagraphs)
                }

                else -> inLeadingHeader = false
            }
        }
        flushText(last = true)
    }

    if (text.isNotEmpty()) return NestedReplySummary.Text(text, stickerUrls)
    return when {
        nodes.any { it is RichNode.BlockImage } -> NestedReplySummary.Image
        nodes.any { it is RichNode.CodeBlock } -> NestedReplySummary.Code
        nodes.any { it is RichNode.EmbeddedMedia } -> NestedReplySummary.Media
        nodes.any { it is RichNode.VotePlaceholder } -> NestedReplySummary.Vote
        else -> NestedReplySummary.Empty
    }
}

private val WHITESPACE_RUN = Regex("""\s+""")
