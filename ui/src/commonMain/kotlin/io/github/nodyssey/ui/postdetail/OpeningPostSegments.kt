package io.github.nodyssey.ui.postdetail

import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode

/**
 * One virtualized slice of the opening post rendered as its own `LazyColumn` item.
 *
 * Normal posts stay in a single segment (`key = "body"`, `isFirst && isLast`) so titles, shared
 * transition bounds, cards and actions keep their exact layout. Only unusually long opening posts
 * — whether a single paragraph packed with hundreds of `<br>` line breaks or hundreds of separate
 * blocks — split into bounded chunks so Compose only lays out and draws what sits near the viewport.
 */
internal data class OpeningPostSegment(
    val nodes: List<RichNode>,
    val index: Int,
    val total: Int,
    /** Inter-block gap preserved above this slice; zero when a paragraph split replaced a line break. */
    val topGapDp: Int = 0,
) {
    val isFirst: Boolean get() = index == 0
    val isLast: Boolean get() = index == total - 1
    val key: String get() = if (isFirst) "body" else "body:$index"
}

/**
 * Splits a displayed opening post into bounded [OpeningPostSegment] slices for `LazyColumn`.
 *
 * Computed inside [ReadingIndex] on a background dispatcher so even multi-thousand-line posts are
 * partitioned off the UI thread and cached across unrelated state updates.
 */
internal fun PostDetailUiState.openingPostSegments(): List<OpeningPostSegment> {
    val opening = body
    val nodes = opening?.nodes.orEmpty()
    if (
        opening == null ||
        nodes.isEmpty() ||
        firstLoadedPage != 1 ||
        onlyAuthor ||
        (opening.isBlocked && !showBlockedContent)
    ) {
        return listOf(OpeningPostSegment(nodes = nodes, index = 0, total = 1))
    }

    val rawSegments = mutableListOf(RawSegment())
    var prevBlock: RichNode? = null

    fun startNewSegment(topGapDp: Int) {
        if (rawSegments.last().nodes.isNotEmpty()) {
            rawSegments.add(RawSegment(topGapDp = topGapDp))
        }
    }

    for (block in nodes) {
        if (block is RichNode.Paragraph) {
            val split = splitLongParagraph(block)
            if (split != null && split.size > 1) {
                val current = rawSegments.last()
                if (current.nodes.isNotEmpty() && current.estimatedLines >= MAX_LINES_PER_SEGMENT / 2) {
                    startNewSegment(topGapDp = prevBlock?.let { blockGapDp(it, block) } ?: 0)
                }
                split.forEachIndexed { chunkIndex, chunkParagraph ->
                    if (chunkIndex > 0) startNewSegment(topGapDp = 0)
                    val target = rawSegments.last()
                    target.nodes.add(chunkParagraph)
                    target.estimatedLines += estimateInlineLines(chunkParagraph.inlines)
                }
                prevBlock = block
                continue
            }
        }

        val weight = estimateBlockLines(block)
        val current = rawSegments.last()
        val keepAdjacentImagesTogether = prevBlock is RichNode.BlockImage && block is RichNode.BlockImage
        val keepWithLeadingHeading = current.nodes.size == 1 && current.nodes.first() is RichNode.Heading
        if (
            current.nodes.isNotEmpty() &&
            !keepAdjacentImagesTogether &&
            !keepWithLeadingHeading &&
            shouldStartNewSegment(current, block, weight)
        ) {
            startNewSegment(topGapDp = prevBlock?.let { blockGapDp(it, block) } ?: 0)
        }

        val target = rawSegments.last()
        target.nodes.add(block)
        target.estimatedLines += weight
        prevBlock = block
    }

    if (rawSegments.size == 1) {
        return listOf(OpeningPostSegment(nodes = nodes, index = 0, total = 1))
    }
    return rawSegments.mapIndexed { index, raw ->
        OpeningPostSegment(
            nodes = raw.nodes,
            index = index,
            total = rawSegments.size,
            topGapDp = raw.topGapDp,
        )
    }
}

private class RawSegment(
    val nodes: MutableList<RichNode> = mutableListOf(),
    val topGapDp: Int = 0,
    var estimatedLines: Int = 0,
)

private fun shouldStartNewSegment(
    current: RawSegment,
    next: RichNode,
    nextWeight: Int,
): Boolean =
    current.estimatedLines >= MAX_LINES_PER_SEGMENT ||
        current.nodes.size >= MAX_BLOCKS_PER_SEGMENT ||
        (next is RichNode.Heading && current.estimatedLines >= HEADING_FLUSH_LINES) ||
        (
            current.estimatedLines + nextWeight > MAX_LINES_PER_SEGMENT + OVERFLOW_MARGIN_LINES &&
                current.estimatedLines >= MIN_LINES_BEFORE_OVERFLOW_SPLIT
            )

/** Matches `RichContent`'s `blockSpacing(prev, current)` so split boundaries keep the same rhythm. */
private fun blockGapDp(
    prev: RichNode,
    current: RichNode,
): Int =
    when {
        current is RichNode.Heading -> 18
        prev is RichNode.Heading -> 6
        else -> 10
    }

private fun estimateBlockLines(node: RichNode): Int =
    when (node) {
        is RichNode.Paragraph -> estimateInlineLines(node.inlines)

        is RichNode.Heading -> estimateInlineLines(node.inlines) + 1

        is RichNode.BlockImage, is RichNode.EmbeddedMedia, is RichNode.VotePlaceholder, is RichNode.StardustReceive -> 4

        is RichNode.Divider -> 1

        is RichNode.CodeBlock -> (node.code.count { it == '\n' } + 2).coerceAtMost(MAX_LINES_PER_SEGMENT)

        is RichNode.Quote -> node.children.sumOf(::estimateBlockLines).coerceIn(2, MAX_LINES_PER_SEGMENT)

        is RichNode.ListBlock ->
            node.items.sumOf { item -> item.sumOf(::estimateBlockLines).coerceAtLeast(1) }.coerceIn(2, MAX_LINES_PER_SEGMENT)

        is RichNode.Table -> (node.content.size + 1).coerceIn(2, MAX_LINES_PER_SEGMENT)

        is RichNode.Tabs -> 4

        is RichNode.Fold ->
            if (node.open) node.children.sumOf(::estimateBlockLines).coerceIn(2, MAX_LINES_PER_SEGMENT) else 2
    }

private fun estimateInlineLines(inlines: List<InlineNode>): Int {
    if (inlines.isEmpty()) return 1
    var explicitLines = 1
    var chars = 0
    for (inline in inlines) {
        when (inline) {
            InlineNode.LineBreak -> explicitLines++

            is InlineNode.Text -> {
                explicitLines += inline.text.count { it == '\n' }
                chars += inline.text.length
            }

            is InlineNode.Link -> chars += inline.text.length

            is InlineNode.QuoteRef -> chars += inline.name.length + inline.floor.length + 2

            is InlineNode.Sticker -> chars += 2

            is InlineNode.Image -> chars += inline.alt?.length ?: 6
        }
    }
    return maxOf(explicitLines, (chars / CHARS_PER_ESTIMATED_LINE) + 1)
}

/**
 * Splits a single huge [RichNode.Paragraph] at explicit line breaks ([InlineNode.LineBreak] or
 * embedded `\n` in [InlineNode.Text]) into bounded paragraphs. Never splits mid-sentence so
 * wrapping, links and inline styles stay intact.
 */
private fun splitLongParagraph(paragraph: RichNode.Paragraph): List<RichNode.Paragraph>? {
    if (estimateInlineLines(paragraph.inlines) <= MAX_LINES_PER_SEGMENT) return null

    val flattened = expandEmbeddedNewlines(paragraph.inlines)
    val chunks = mutableListOf<RichNode.Paragraph>()
    var current = mutableListOf<InlineNode>()
    var currentLines = 1
    var currentLineChars = 0

    for ((index, inline) in flattened.withIndex()) {
        if (inline is InlineNode.LineBreak) {
            val wrappedThisLine = (currentLineChars / CHARS_PER_ESTIMATED_LINE)
            currentLines += wrappedThisLine
            currentLineChars = 0
            val hasMore = index < flattened.lastIndex
            if (hasMore && currentLines >= MAX_LINES_PER_SEGMENT && current.isNotEmpty()) {
                chunks.add(RichNode.Paragraph(current))
                current = mutableListOf()
                currentLines = 1
            } else {
                current.add(inline)
                currentLines++
            }
        } else {
            current.add(inline)
            currentLineChars += inlineCharLength(inline)
        }
    }
    if (current.isNotEmpty()) {
        chunks.add(RichNode.Paragraph(current))
    }
    return chunks.takeIf { it.size > 1 }
}

private fun expandEmbeddedNewlines(inlines: List<InlineNode>): List<InlineNode> {
    if (inlines.none { it is InlineNode.Text && '\n' in it.text }) return inlines
    val expanded = ArrayList<InlineNode>(inlines.size + 16)
    for (inline in inlines) {
        if (inline is InlineNode.Text && '\n' in inline.text) {
            val parts = inline.text.split('\n')
            parts.forEachIndexed { index, part ->
                if (part.isNotEmpty()) expanded.add(InlineNode.Text(part, inline.style))
                if (index < parts.lastIndex) expanded.add(InlineNode.LineBreak)
            }
        } else {
            expanded.add(inline)
        }
    }
    return expanded
}

private fun inlineCharLength(inline: InlineNode): Int =
    when (inline) {
        is InlineNode.Text -> inline.text.length
        is InlineNode.Link -> inline.text.length
        is InlineNode.QuoteRef -> inline.name.length + inline.floor.length + 2
        is InlineNode.Sticker -> 2
        is InlineNode.Image -> inline.alt?.length ?: 6
        InlineNode.LineBreak -> 0
    }

private const val MAX_LINES_PER_SEGMENT = 28
private const val MAX_BLOCKS_PER_SEGMENT = 10
private const val HEADING_FLUSH_LINES = 18
private const val OVERFLOW_MARGIN_LINES = 14
private const val MIN_LINES_BEFORE_OVERFLOW_SPLIT = 12
private const val CHARS_PER_ESTIMATED_LINE = 48
