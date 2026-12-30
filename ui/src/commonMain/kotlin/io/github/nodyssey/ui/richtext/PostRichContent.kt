package io.github.nodyssey.ui.richtext

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.report.QualityReportParser
import io.github.nodyssey.data.settings.ReportFormat
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.richtext.CodeBlockView
import io.github.plaza.designsys.richtext.FullTextSelectionActions
import io.github.plaza.designsys.richtext.RichContent
import io.github.plaza.designsys.richtext.StardustReceiveCard
import io.github.plaza.designsys.richtext.VotePlaceholderCard
import io.github.plaza.designsys.theme.PostBody
import io.github.plaza.designsys.theme.Spacing

/**
 * [RichContent] with the one thing NodeSeek adds to a code block: benchmark reports.
 *
 * The renderer in `:designsys` draws a fenced block as a fenced block, which is all it can honestly
 * do — that a particular eighty-column ASCII layout is a NodeQuality report, and that the app knows
 * how to redraw it as cards, is knowledge about the 测评 board. It arrives through the
 * `codeBlockContent` slot.
 *
 * Every screen goes through this rather than calling [RichContent] directly, because a report can
 * turn up anywhere a code block can — a direct message, a signature, a space readme — and a wrapper
 * used by six screens out of seven would be a bug waiting for the seventh.
 */
@Composable
fun PostRichContent(
    nodes: List<RichNode>,
    onLinkClick: (String) -> Unit,
    onImageClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = PostBody,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit = { onLinkClick(it.url) },
    voteContent: @Composable (Long) -> Unit = { VotePlaceholderCard() },
    /**
     * Draws a 收款码, or null for the static card without the live tally or the 付款 button.
     *
     * Unlike [voteContent] the fallback is worth having everywhere: the marker carries the whole ask,
     * so a signature or a direct message still shows who is collecting how much and what for. What it
     * adds over `:designsys`'s own default is the avatar, because turning a uid into a picture URL is
     * a fact about NodeSeek and belongs on this side of the module line.
     *
     * Nullable rather than defaulted because the thread screen hands it down through five layers of
     * private composables that have no business restating what the fallback is. Null means "whatever
     * this wrapper thinks", which is exactly what those layers know.
     */
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)? = null,
    /** Passed straight through; see [RichContent]. The message thread is the one caller that says no. */
    selectable: Boolean = true,
    onLinkLongClick: (() -> Unit)? = null,
    fullTextSelection: FullTextSelectionActions? = null,
) {
    RichContent(
        nodes = nodes,
        onLinkClick = onLinkClick,
        onImageClick = onImageClick,
        modifier = modifier,
        textStyle = textStyle,
        onQuoteRefClick = onQuoteRefClick,
        voteContent = voteContent,
        codeBlockContent = { CodeOrReport(it) },
        stardustContent = stardustContent ?: { StardustReceiveCard(it, avatarUrl = NodeSeekSite.avatarUrl(it.memberId)) },
        selectable = selectable,
        onLinkLongClick = onLinkLongClick,
        fullTextSelection = fullTextSelection,
    )
}

/** Prepared with the thread snapshot so landing on a report never changes the floor's height. */
internal val LocalPreparedReports = compositionLocalOf<Map<RichNode.CodeBlock, List<QualityReportParser.Part>>> { emptyMap() }

/**
 * Draws a benchmark report as a report and everything else as code.
 *
 * The test is whether [QualityReportParser] can make sense of the text, not what language the site
 * tagged it with: `language-ansi` is also how an unrelated coloured terminal paste arrives, and that
 * is not a report. Outside a thread (e.g. an editor preview), remember the parse on the node.
 *
 * It is still parsed under 原文 ([ReportFormat.SOURCE]): the parse is what says this block is a
 * report at all rather than an ordinary code block, and its title is what the inline block is
 * labelled with.
 */
@Composable
private fun CodeOrReport(node: RichNode.CodeBlock) {
    val parts = LocalPreparedReports.current[node] ?: remember(node) { QualityReportParser.parseAll(node.code, node.spans) }
    if (parts.isEmpty()) {
        CodeBlockView(node)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        parts.forEach { part -> ReportPart(part) }
    }
}

@Composable
private fun ReportPart(part: QualityReportParser.Part) {
    val report = part.report
    var showingSource by rememberSaveable(part.source) { mutableStateOf(false) }

    when (LocalReportFormat.current) {
        ReportFormat.ADAPTED -> ReportCard(report = report, onShowSource = { showingSource = true })

        ReportFormat.SOURCE ->
            ReportSourceBlock(
                title = report.title,
                target = report.target,
                source = part.source,
                spans = part.spans,
                onExpand = { showingSource = true },
            )
    }

    if (showingSource) {
        ReportSourceDialog(
            title = report.title,
            target = report.target,
            source = part.source,
            spans = part.spans,
            onDismiss = { showingSource = false },
        )
    }
}
