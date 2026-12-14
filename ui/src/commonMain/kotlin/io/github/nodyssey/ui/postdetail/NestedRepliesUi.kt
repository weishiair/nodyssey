package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.countOf
import io.github.nodyssey.model.hasSpent
import io.github.nodyssey.ui.common.NodeSeekIcons
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.compare.ReportOriginFloor
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.post_author_scan_retry
import io.github.nodyssey.ui.resources.post_badge_original_poster
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_comment_blocked_show
import io.github.nodyssey.ui.resources.post_conversation_list_header
import io.github.nodyssey.ui.resources.post_conversation_reply_placeholder
import io.github.nodyssey.ui.resources.post_conversation_root_label
import io.github.nodyssey.ui.resources.post_conversation_root_loading
import io.github.nodyssey.ui.resources.post_conversation_root_missing
import io.github.nodyssey.ui.resources.post_conversation_scan_action
import io.github.nodyssey.ui.resources.post_conversation_scan_done
import io.github.nodyssey.ui.resources.post_conversation_scan_hint
import io.github.nodyssey.ui.resources.post_conversation_scanning
import io.github.nodyssey.ui.resources.post_conversation_subtitle
import io.github.nodyssey.ui.resources.post_conversation_subtitle_empty
import io.github.nodyssey.ui.resources.post_conversation_title
import io.github.nodyssey.ui.resources.post_edit_action
import io.github.nodyssey.ui.resources.post_floor_actions
import io.github.nodyssey.ui.resources.post_floor_number
import io.github.nodyssey.ui.resources.post_nested_grouped_under
import io.github.nodyssey.ui.resources.post_nested_page_badge
import io.github.nodyssey.ui.resources.post_nested_reply_count
import io.github.nodyssey.ui.resources.post_nested_reply_count_cross_page
import io.github.nodyssey.ui.resources.post_nested_reply_to_author
import io.github.nodyssey.ui.resources.post_nested_summary_code
import io.github.nodyssey.ui.resources.post_nested_summary_image
import io.github.nodyssey.ui.resources.post_nested_summary_media
import io.github.nodyssey.ui.resources.post_nested_summary_vote
import io.github.nodyssey.ui.resources.post_nested_view_conversation
import io.github.nodyssey.ui.resources.post_nested_view_conversation_count
import io.github.nodyssey.ui.resources.post_quote_peek_failed
import io.github.nodyssey.ui.resources.post_quote_peek_jump
import io.github.nodyssey.ui.resources.post_quote_peek_jump_op
import io.github.nodyssey.ui.resources.post_quote_peek_loading
import io.github.nodyssey.ui.resources.post_quote_peek_missing
import io.github.nodyssey.ui.resources.post_quote_peek_title
import io.github.nodyssey.ui.resources.post_quote_peek_title_op
import io.github.nodyssey.ui.resources.post_reaction_chicken
import io.github.nodyssey.ui.resources.post_reaction_like
import io.github.nodyssey.ui.resources.post_reply_action
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.nodyssey.ui.sticker.ImageActionsFrom
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.component.MetaText
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.nativeControls
import org.jetbrains.compose.resources.stringResource

private const val MAX_INLINE_NESTED_PREVIEW = 2

/**
 * Compact recessed pod embedded at the foot of a parent floor, previewing up to two nested replies
 * and opening [ConversationThreadSheet] for the complete two-level conversation.
 */
@Composable
internal fun InlineNestedRepliesPod(
    rootFloor: Int,
    children: List<NestedReplyEntry>,
    showBlockedContent: Boolean,
    highlightedFloor: Int?,
    onOpenConversation: (Int, Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (children.isEmpty()) return
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val darkTheme = LocalPlazaDarkTheme.current
    val eink = LocalEinkMode.current
    val shape = RoundedCornerShape(12.dp)
    val railColor = if (eink) scheme.onSurface else scheme.primary.copy(alpha = 0.30f)

    // Keep the preview compact while ensuring a highlighted child past index 1 still surfaces in view.
    val preview =
        remember(children, highlightedFloor) {
            val base = children.take(MAX_INLINE_NESTED_PREVIEW)
            val target = highlightedFloor?.let { target -> children.firstOrNull { it.floorNumber == target } }
            if (target != null && base.none { it.floorNumber == target.floorNumber }) base + target else base
        }
    val hasMore = children.size > MAX_INLINE_NESTED_PREVIEW
    val hasCrossPage = remember(children) { children.any(NestedReplyEntry::isCrossPage) }

    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (eink) layers.card else layers.inset)
            .then(if (eink) Modifier.border(1.dp, scheme.outlineVariant, shape) else Modifier)
            .drawLeadingNestedRail(color = railColor, width = 2.5.dp)
            .padding(start = 11.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        preview.forEachIndexed { index, entry ->
            if (index > 0) {
                HorizontalDivider(color = layers.divider.copy(alpha = if (eink) 0.8f else 0.55f))
            }
            val rowHighlighted = highlightedFloor != null && entry.floorNumber == highlightedFloor
            InlineNestedReplyRow(
                rootFloor = rootFloor,
                entry = entry,
                showBlockedContent = showBlockedContent,
                highlighted = rowHighlighted,
                darkTheme = darkTheme,
                eink = eink,
                onClick = { onOpenConversation(rootFloor, entry.floorNumber) },
            )
        }

        if (hasMore || hasCrossPage) {
            HorizontalDivider(color = layers.divider.copy(alpha = if (eink) 0.8f else 0.55f))
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenConversation(rootFloor, null) }
                    .padding(vertical = 3.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text =
                    stringResource(
                        if (hasCrossPage) Res.string.post_nested_reply_count_cross_page else Res.string.post_nested_reply_count,
                        children.size,
                    ),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                PlazaIcon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun InlineNestedReplyRow(
    rootFloor: Int,
    entry: NestedReplyEntry,
    showBlockedContent: Boolean,
    highlighted: Boolean,
    darkTheme: Boolean,
    eink: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val highlightBg =
        if (highlighted) {
            floorHighlightContainerColor(if (eink) layers.card else layers.inset, scheme.primary, darkTheme, eink)
        } else {
            Color.Transparent
        }
    val blocked = entry.comment.isBlocked && !showBlockedContent

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(highlightBg)
            .then(if (highlighted && eink) Modifier.border(1.dp, scheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (blocked) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlazaIcon(
                    PlazaIcons.VisibilityOff,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "#${entry.floorNumber} · " + stringResource(Res.string.post_comment_blocked),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            return
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                UserAvatar(
                    url = entry.comment.avatarUrl,
                    name = entry.comment.authorName,
                    size = 18.dp,
                    shape = CircleShape,
                )
                Text(
                    text = entry.comment.authorName,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                if (entry.comment.isOriginalPoster) {
                    MiniOpTag()
                }
                if (entry.directParentFloor != rootFloor && !entry.replyToAuthor.isNullOrBlank()) {
                    Text(
                        text = stringResource(Res.string.post_nested_reply_to_author, entry.replyToAuthor),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            val upvotes = entry.comment.reactions?.countOf(ReactionAction.Upvote) ?: 0
            Text(
                text = buildString {
                    append('#').append(entry.floorNumber)
                    if (upvotes > 0) append(" · ").append(upvotes)
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
            )
        }

        val summaryText = entry.comment.nestedPreviewSummary(entry.directParentFloor).localizedText()
        if (summaryText.isNotEmpty()) {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 23.dp),
            )
        }
    }
}

/** Small inline tag shown on a linear floor when [io.github.nodyssey.data.settings.NestedReplyMode.INLINE] is active. */
@Composable
internal fun InlineParentFloorBadge(
    rootFloor: Int,
    onClick: () -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    val shape = RoundedCornerShape(6.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (eink) layers.card else layers.inset,
        contentColor = scheme.onSurfaceVariant,
        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
    ) {
        Text(
            text = stringResource(Res.string.post_nested_grouped_under, rootFloor),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontFeatureSettings = TABULAR_FIGURES),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/**
 * Full conversation bottom sheet anchored on [sheet.rootFloor], displaying the root post, all
 * linked replies in floor order, cross-page scan trigger, and a docked quick-reply strip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConversationThreadSheet(
    sheet: ConversationSheetState,
    rootContent: PostContent?,
    rootSourcePage: Int,
    children: List<NestedReplyEntry>,
    loadedPageCount: Int,
    totalPages: Int,
    showBlockedContent: Boolean,
    pendingReactionFor: (PostContent) -> ReactionAction?,
    onDismiss: () -> Unit,
    onRetryRoot: () -> Unit,
    onScanAllPages: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    onJumpToFloor: (String) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onReact: (PostContent, ReactionAction) -> Unit,
    onReplyToFloor: (PostContent) -> Unit,
    onEditFloor: (PostContent, Int) -> Unit,
    onOpenFloorActions: (PostContent, Int) -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val darkTheme = LocalPlazaDarkTheme.current
    val eink = LocalEinkMode.current
    val listState = rememberLazyListState()

    // Scroll straight to a requested child floor when opening from a specific nested preview row.
    LaunchedEffect(sheet.rootFloor, sheet.highlightFloor, children.size) {
        val target = sheet.highlightFloor ?: return@LaunchedEffect
        val index = children.indexOfFirst { it.floorNumber == target }
        if (index >= 0) {
            listState.scrollToItem(index + 2)
        }
    }

    val title = stringResource(Res.string.post_conversation_title, sheet.rootFloor)
    val subtitle =
        if (children.isEmpty()) {
            stringResource(Res.string.post_conversation_subtitle_empty)
        } else {
            stringResource(Res.string.post_conversation_subtitle, children.size)
        }

    PlazaSheet(
        onDismiss = onDismiss,
        containerColor = layers.card,
        title = title,
        subtitle = subtitle,
        preferLargeNativeSheet = true,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        action = {
            IconButton(onClick = onDismiss) {
                PlazaIcon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(Res.string.action_close),
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        },
    ) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "root") {
                    when {
                        sheet.isLoadingRoot -> {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                PlazaSpinner(size = 16.dp, strokeWidth = 1.8.dp)
                                Text(
                                    text = stringResource(Res.string.post_conversation_root_loading, sheet.rootFloor),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }

                        rootContent == null -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (eink) layers.card else layers.inset,
                                border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.post_conversation_root_missing, sheet.rootFloor),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (sheet.rootError != null) {
                                        TextButton(onClick = onRetryRoot) {
                                            Text(stringResource(Res.string.action_retry))
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            ConversationRootCard(
                                rootFloor = sheet.rootFloor,
                                content = rootContent,
                                showBlockedContent = showBlockedContent,
                                pending = pendingReactionFor(rootContent),
                                onJumpToRoot = { onJumpToFloor("#${sheet.rootFloor}") },
                                onAuthorClick = onAuthorClick,
                                onOpenBrowser = onOpenBrowser,
                                onImageClick = onImageClick,
                                onQuoteRefClick = onQuoteRefClick,
                                onReact = { onReact(rootContent, it) },
                                onReply = if (rootContent.isMine) null else ({ onReplyToFloor(rootContent) }),
                                onEdit = if (rootContent.isMine) ({ onEditFloor(rootContent, rootSourcePage) }) else null,
                                onMore = { onOpenFloorActions(rootContent, rootSourcePage) },
                                voteContent = voteContent,
                                stardustContent = stardustContent,
                            )
                        }
                    }
                }

                if (children.isNotEmpty()) {
                    item(key = "header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(Res.string.post_conversation_list_header),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = scheme.onSurfaceVariant,
                            )
                            if (totalPages > 1) {
                                ConversationHeaderScanControl(
                                    loadedPageCount = loadedPageCount.coerceAtMost(totalPages),
                                    totalPages = totalPages,
                                    isScanning = sheet.isScanningAllPages,
                                    scanChecked = sheet.scanChecked,
                                    scanTotal = sheet.scanTotal,
                                    hasError = sheet.scanError != null,
                                    onScanAllPages = onScanAllPages,
                                )
                            }
                        }
                    }
                }

                itemsIndexed(
                    items = children,
                    key = { _, entry -> "child-${entry.floorNumber}" },
                ) { index, entry ->
                    val highlighted = sheet.highlightFloor == entry.floorNumber
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (index > 0) {
                            HorizontalDivider(color = layers.divider.copy(alpha = 0.55f))
                        }
                        ConversationChildItem(
                            rootFloor = sheet.rootFloor,
                            entry = entry,
                            showBlockedContent = showBlockedContent,
                            highlighted = highlighted,
                            darkTheme = darkTheme,
                            eink = eink,
                            pending = pendingReactionFor(entry.comment),
                            onJumpToFloor = { onJumpToFloor("#${entry.floorNumber}") },
                            onAuthorClick = onAuthorClick,
                            onOpenBrowser = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = onQuoteRefClick,
                            onReact = { onReact(entry.comment, it) },
                            onReply = if (entry.comment.isMine) null else ({ onReplyToFloor(entry.comment) }),
                            onEdit = if (entry.comment.isMine) ({ onEditFloor(entry.comment, entry.sourcePage) }) else null,
                            onMore = { onOpenFloorActions(entry.comment, entry.sourcePage) },
                            voteContent = voteContent,
                            stardustContent = stardustContent,
                        )
                    }
                }

                if (children.isEmpty() && totalPages > 1) {
                    item(key = "scan-strip") {
                        ConversationScanStrip(
                            loadedPageCount = loadedPageCount.coerceAtMost(totalPages),
                            totalPages = totalPages,
                            isScanning = sheet.isScanningAllPages,
                            scanChecked = sheet.scanChecked,
                            scanTotal = sheet.scanTotal,
                            hasError = sheet.scanError != null,
                            onScanAllPages = onScanAllPages,
                        )
                    }
                }
            }

            if (rootContent != null && !rootContent.isMine) {
                HorizontalDivider(color = layers.divider)
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (nativeControls) Modifier else Modifier.navigationBarsPadding())
                        .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Surface(
                        onClick = { onReplyToFloor(rootContent) },
                        shape = CircleShape,
                        color = if (eink) layers.card else layers.inset,
                        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
                        modifier = Modifier.weight(1f).heightIn(min = 40.dp),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text =
                                stringResource(
                                    Res.string.post_conversation_reply_placeholder,
                                    rootContent.authorName,
                                    sheet.rootFloor,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = { onReplyToFloor(rootContent) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(stringResource(Res.string.post_reply_action))
                    }
                }
            } else if (!nativeControls) {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
private fun ConversationRootCard(
    rootFloor: Int,
    content: PostContent,
    showBlockedContent: Boolean,
    pending: ReactionAction?,
    onJumpToRoot: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    var revealedHere by rememberSaveable(content.commentId) { mutableStateOf(false) }
    val blocked = content.isBlocked && !showBlockedContent && !revealedHere

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (eink) layers.card else layers.inset,
        border = if (eink) BorderStroke(1.dp, scheme.onSurface) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UserAvatar(
                    url = content.avatarUrl,
                    name = content.authorName,
                    size = 26.dp,
                    shape = CircleShape,
                    modifier = content.authorUid?.let { uid -> Modifier.clickable { onAuthorClick(uid) } } ?: Modifier,
                )
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = content.authorName,
                            style = floorNameStyle(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = content.authorUid?.let { uid -> Modifier.clickable { onAuthorClick(uid) } } ?: Modifier,
                        )
                        if (content.isOriginalPoster) MiniOpTag()
                        UserNoteTag(content.authorUid)
                    }
                    content.createdAtText?.let { MetaText(TimeFormat.withoutAgo(it)) }
                }
                Text(
                    text = stringResource(Res.string.post_conversation_root_label, rootFloor),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = TABULAR_FIGURES,
                    ),
                    color = scheme.primary,
                    modifier =
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onJumpToRoot)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }

            if (blocked) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(Res.string.post_comment_blocked),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { revealedHere = true }) {
                        Text(stringResource(Res.string.post_comment_blocked_show))
                    }
                }
            } else {
                ReportOriginFloor(content.floor) {
                    ImageActionsFrom(content.authorName, content.floor) {
                        PostRichContent(
                            nodes = content.nodes,
                            onLinkClick = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = onQuoteRefClick,
                            textStyle = replyBodyStyle(),
                            voteContent = voteContent,
                            stardustContent = stardustContent,
                        )
                    }
                }
            }

            ConversationRowActions(
                content = content,
                pending = pending,
                onReact = onReact,
                onReply = onReply,
                onEdit = onEdit,
                onMore = onMore,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConversationChildItem(
    rootFloor: Int,
    entry: NestedReplyEntry,
    showBlockedContent: Boolean,
    highlighted: Boolean,
    darkTheme: Boolean,
    eink: Boolean,
    pending: ReactionAction?,
    onJumpToFloor: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val railColor = if (eink) scheme.onSurface else scheme.primary.copy(alpha = 0.28f)
    val bg =
        if (highlighted) {
            floorHighlightContainerColor(layers.card, scheme.primary, darkTheme, eink)
        } else {
            Color.Transparent
        }
    var revealedHere by rememberSaveable(entry.comment.commentId) { mutableStateOf(false) }
    val blocked = entry.comment.isBlocked && !showBlockedContent && !revealedHere

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .drawLeadingNestedRail(color = if (highlighted) scheme.primary else railColor, width = if (highlighted) 3.dp else 2.dp)
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            UserAvatar(
                url = entry.comment.avatarUrl,
                name = entry.comment.authorName,
                size = 22.dp,
                shape = CircleShape,
                modifier = entry.comment.authorUid?.let { uid -> Modifier.clickable { onAuthorClick(uid) } } ?: Modifier,
            )
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = entry.comment.authorName,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = entry.comment.authorUid?.let { uid -> Modifier.clickable { onAuthorClick(uid) } } ?: Modifier,
                )
                if (entry.comment.isOriginalPoster) MiniOpTag()
                if (entry.directParentFloor != rootFloor && !entry.replyToAuthor.isNullOrBlank()) {
                    Text(
                        text = stringResource(Res.string.post_nested_reply_to_author, entry.replyToAuthor),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.isCrossPage) {
                    Surface(
                        shape = RoundedCornerShape(5.dp),
                        color = if (eink) layers.card else layers.inset,
                        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
                    ) {
                        Text(
                            text = stringResource(Res.string.post_nested_page_badge, entry.sourcePage),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = TABULAR_FIGURES),
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Text(
                text = stringResource(Res.string.post_floor_number, entry.floorNumber.toString()),
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                color = scheme.primary,
                modifier =
                Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onJumpToFloor)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )
        }

        if (blocked) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.post_comment_blocked),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                TextButton(onClick = { revealedHere = true }) {
                    Text(stringResource(Res.string.post_comment_blocked_show))
                }
            }
        } else {
            ReportOriginFloor(entry.comment.floor) {
                ImageActionsFrom(entry.comment.authorName, entry.comment.floor) {
                    PostRichContent(
                        nodes = entry.comment.nodes,
                        onLinkClick = onOpenBrowser,
                        onImageClick = onImageClick,
                        onQuoteRefClick = onQuoteRefClick,
                        textStyle = replyBodyStyle(),
                        voteContent = voteContent,
                        stardustContent = stardustContent,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entry.comment.createdAtText?.let { MetaText(TimeFormat.withoutAgo(it)) }
            Spacer(Modifier.weight(1f))
            ConversationRowActions(
                content = entry.comment,
                pending = pending,
                onReact = onReact,
                onReply = onReply,
                onEdit = onEdit,
                onMore = onMore,
            )
        }
    }
}

@Composable
private fun ConversationRowActions(
    content: PostContent,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(ReactionAction.Upvote, ReactionAction.ChickenLeg).forEach { action ->
                val reactions = content.reactions
                val spent = reactions?.hasSpent(action) == true
                val count = reactions?.countOf(action)?.takeIf { it > 0 }?.toString().orEmpty()
                val label = stringResource(
                    if (action == ReactionAction.Upvote) Res.string.post_reaction_like else Res.string.post_reaction_chicken,
                )
                val icon =
                    when (action) {
                        ReactionAction.Upvote -> if (spent) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp
                        ReactionAction.ChickenLeg -> NodeSeekIcons.ChickenLeg
                        ReactionAction.Dislike -> PlazaIcons.ThumbDown
                    }
                TextButton(
                    onClick = { onReact(action) },
                    enabled = reactions != null && !spent && pending == null,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (spent) scheme.primary else scheme.onSurfaceVariant,
                        disabledContentColor = if (spent) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.height(30.dp),
                ) {
                    if (pending == action) {
                        PlazaSpinner(size = 14.dp, strokeWidth = 1.6.dp)
                    } else {
                        PlazaIcon(icon, contentDescription = label, modifier = Modifier.size(15.dp))
                    }
                    if (count.isNotEmpty()) {
                        Text(
                            text = count,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
            when {
                onEdit != null -> {
                    TextButton(
                        onClick = onEdit,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurfaceVariant),
                        modifier = Modifier.height(30.dp),
                    ) {
                        PlazaIcon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(
                            stringResource(Res.string.post_edit_action),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 3.dp),
                        )
                    }
                }

                onReply != null -> {
                    TextButton(
                        onClick = onReply,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurfaceVariant),
                        modifier = Modifier.height(30.dp),
                    ) {
                        PlazaIcon(PlazaIcons.Reply, contentDescription = null, modifier = Modifier.size(15.dp))
                        Text(
                            stringResource(Res.string.post_reply_action),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(start = 3.dp),
                        )
                    }
                }
            }
            TextButton(
                onClick = onMore,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = scheme.onSurfaceVariant),
                modifier = Modifier.height(30.dp).widthIn(min = 30.dp),
            ) {
                PlazaIcon(
                    PlazaIcons.MoreHoriz,
                    contentDescription = stringResource(Res.string.post_floor_actions),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ConversationHeaderScanControl(
    loadedPageCount: Int,
    totalPages: Int,
    isScanning: Boolean,
    scanChecked: Int,
    scanTotal: Int,
    hasError: Boolean,
    onScanAllPages: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        when {
            isScanning -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PlazaSpinner(size = 12.dp, strokeWidth = 1.5.dp)
                    Text(
                        text = stringResource(Res.string.post_conversation_scanning, scanChecked, scanTotal),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            hasError -> {
                TextButton(
                    onClick = onScanAllPages,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.post_author_scan_retry),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }

            loadedPageCount < totalPages -> {
                TextButton(
                    onClick = onScanAllPages,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.post_conversation_scan_action),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }

            else -> {
                Text(
                    text = stringResource(Res.string.post_conversation_scan_done, totalPages),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ConversationScanStrip(
    loadedPageCount: Int,
    totalPages: Int,
    isScanning: Boolean,
    scanChecked: Int,
    scanTotal: Int,
    hasError: Boolean,
    onScanAllPages: () -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (eink) layers.card else layers.inset,
        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                isScanning -> {
                    PlazaSpinner(size = 14.dp, strokeWidth = 1.6.dp)
                    Text(
                        text = stringResource(Res.string.post_conversation_scanning, scanChecked, scanTotal),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                    )
                }

                hasError -> {
                    Text(
                        text = stringResource(Res.string.post_author_scan_retry),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                        modifier = Modifier.clickable(onClick = onScanAllPages),
                    )
                }

                loadedPageCount < totalPages -> {
                    Text(
                        text = stringResource(Res.string.post_conversation_scan_hint, loadedPageCount, totalPages),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = onScanAllPages,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.post_conversation_scan_action),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }

                else -> {
                    Text(
                        text = stringResource(Res.string.post_conversation_scan_done, totalPages),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Floating in-place preview card anchored above [ThreadReadingControls] when tapping `@user #N` or
 * a quote block header, allowing the reader to inspect the quoted floor or open its conversation
 * without discarding the current reading page.
 */
@Composable
internal fun QuotePeekOverlay(
    peek: QuotePeekState,
    liveContent: PostContent?,
    conversationCount: Int,
    showBlockedContent: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenConversation: (Int) -> Unit,
    onJump: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    val content = liveContent ?: peek.content
    val borderColor = if (eink) scheme.onSurface else scheme.primary.copy(alpha = 0.36f)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = layers.card,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = if (eink) 0.dp else 6.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(scheme.primary))
                Text(
                    text =
                    if (peek.floorNumber == 0) {
                        stringResource(Res.string.post_quote_peek_title_op)
                    } else {
                        stringResource(Res.string.post_quote_peek_title, peek.floorNumber, peek.targetPage)
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = TABULAR_FIGURES,
                    ),
                    color = scheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    PlazaIcon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(Res.string.action_close),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().padding(end = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    peek.isLoading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            PlazaSpinner(size = 16.dp, strokeWidth = 1.8.dp)
                            Text(
                                text = stringResource(Res.string.post_quote_peek_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }

                    peek.error != null -> {
                        Text(
                            text = stringResource(Res.string.post_quote_peek_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onRetry,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(stringResource(Res.string.action_retry), maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onJump,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text =
                                    if (peek.floorNumber == 0) {
                                        stringResource(Res.string.post_quote_peek_jump_op)
                                    } else {
                                        stringResource(Res.string.post_quote_peek_jump, peek.floorNumber)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    content == null -> {
                        Text(
                            text = stringResource(Res.string.post_quote_peek_missing, peek.floorNumber),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        FilledTonalButton(
                            onClick = onJump,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text =
                                if (peek.floorNumber == 0) {
                                    stringResource(Res.string.post_quote_peek_jump_op)
                                } else {
                                    stringResource(Res.string.post_quote_peek_jump, peek.floorNumber)
                                },
                                maxLines = 1,
                            )
                        }
                    }

                    else -> {
                        val blocked = content.isBlocked && !showBlockedContent
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            UserAvatar(
                                url = content.avatarUrl,
                                name = content.authorName,
                                size = 20.dp,
                                shape = CircleShape,
                            )
                            Text(
                                text = content.authorName,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (content.isOriginalPoster) MiniOpTag()
                            content.createdAtText?.let { MetaText("· " + TimeFormat.withoutAgo(it)) }
                        }

                        val previewText =
                            if (blocked) {
                                stringResource(Res.string.post_comment_blocked)
                            } else {
                                content.nestedPreviewSummary().localizedText()
                            }
                        if (previewText.isNotEmpty()) {
                            Text(
                                text = previewText,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                                color = if (blocked) scheme.onSurfaceVariant else scheme.onSurface,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (peek.floorNumber > 0) {
                                FilledTonalButton(
                                    onClick = { onOpenConversation(peek.floorNumber) },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text =
                                        if (conversationCount > 0) {
                                            stringResource(Res.string.post_nested_view_conversation_count, conversationCount)
                                        } else {
                                            stringResource(Res.string.post_nested_view_conversation)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onJump,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text =
                                    if (peek.floorNumber == 0) {
                                        stringResource(Res.string.post_quote_peek_jump_op)
                                    } else {
                                        stringResource(Res.string.post_quote_peek_jump, peek.floorNumber)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniOpTag() {
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (eink) scheme.onSurface else scheme.primary,
        contentColor = if (eink) scheme.surface else scheme.onPrimary,
    ) {
        Text(
            text = stringResource(Res.string.post_badge_original_poster),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun NestedReplySummary.localizedText(): String =
    when (this) {
        is NestedReplySummary.Text -> text
        NestedReplySummary.Image -> stringResource(Res.string.post_nested_summary_image)
        NestedReplySummary.Code -> stringResource(Res.string.post_nested_summary_code)
        NestedReplySummary.Media -> stringResource(Res.string.post_nested_summary_media)
        NestedReplySummary.Vote -> stringResource(Res.string.post_nested_summary_vote)
        NestedReplySummary.Empty -> ""
    }

private fun Modifier.drawLeadingNestedRail(
    color: Color,
    width: Dp,
): Modifier =
    drawWithContent {
        drawContent()
        val widthPx = width.toPx()
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - widthPx else 0f
        drawRect(color = color, topLeft = Offset(left, 0f), size = Size(widthPx, size.height))
    }
