package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.countOf
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.notification_preview_sticker
import io.github.nodyssey.ui.resources.post_badge_original_poster
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_nested_also_replied_floor
import io.github.nodyssey.ui.resources.post_nested_also_replied_more
import io.github.nodyssey.ui.resources.post_nested_also_replied_op
import io.github.nodyssey.ui.resources.post_nested_grouped_under
import io.github.nodyssey.ui.resources.post_nested_reply_count
import io.github.nodyssey.ui.resources.post_nested_reply_count_cross_page
import io.github.nodyssey.ui.resources.post_nested_reply_to_author
import io.github.nodyssey.ui.resources.post_nested_summary_code
import io.github.nodyssey.ui.resources.post_nested_summary_image
import io.github.nodyssey.ui.resources.post_nested_summary_media
import io.github.nodyssey.ui.resources.post_nested_summary_vote
import io.github.nodyssey.ui.resources.post_nested_target_op
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.designsys.component.ImageFallback
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.image.AnimatedAsyncImage
import io.github.plaza.designsys.image.ImagesDeferredException
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource
import coil3.size.Size as CoilSize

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
    postId: Long = 0L,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit = {},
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
                postId = postId,
                showBlockedContent = showBlockedContent,
                highlighted = rowHighlighted,
                darkTheme = darkTheme,
                eink = eink,
                onClick = { onOpenConversation(rootFloor, entry.floorNumber) },
                onQuoteRefClick = onQuoteRefClick,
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
    postId: Long,
    showBlockedContent: Boolean,
    highlighted: Boolean,
    darkTheme: Boolean,
    eink: Boolean,
    onClick: () -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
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
    val hasSingleOtherTarget = !blocked && entry.otherTargets.size == 1

    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(highlightBg)
            .then(if (highlighted && eink) Modifier.border(1.dp, scheme.onSurface, RoundedCornerShape(8.dp)) else Modifier)
            .clickable(onClick = onClick)
            .padding(
                start = 2.dp,
                end = 2.dp,
                top = 2.dp,
                bottom = if (hasSingleOtherTarget) 0.dp else 2.dp,
            ),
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

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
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

            NestedReplyPreview(
                content = entry.comment,
                postId = postId,
                directParentFloor = entry.directParentFloor,
                lineHeight = 19.sp,
                maxLines = 2,
                modifier = Modifier.padding(start = 23.dp),
            )
        }

        if (entry.otherTargets.isNotEmpty()) {
            InlineOtherTargetsLine(
                otherTargets = entry.otherTargets,
                onPeekTarget = { target ->
                    onQuoteRefClick(
                        InlineNode.QuoteRef(
                            name = target.author,
                            floor = "#${target.floor}",
                            url = "#${target.floor}",
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun InlineOtherTargetsLine(
    otherTargets: List<QuoteTarget>,
    onPeekTarget: (QuoteTarget) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val singleTarget = otherTargets.singleOrNull()
    val label =
        if (singleTarget != null) {
            val targetToken =
                if (singleTarget.floor == 0) {
                    stringResource(Res.string.post_nested_target_op)
                } else {
                    "#${singleTarget.floor}"
                }
            val full =
                stringResource(
                    if (singleTarget.floor == 0) {
                        Res.string.post_nested_also_replied_op
                    } else {
                        Res.string.post_nested_also_replied_floor
                    },
                    targetToken,
                )
            val start = full.indexOf(targetToken)
            buildAnnotatedString {
                append(full)
                if (start >= 0) {
                    addStyle(
                        style =
                        SpanStyle(
                            color = scheme.primary,
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = if (singleTarget.floor > 0) TABULAR_FIGURES else null,
                        ),
                        start = start,
                        end = start + targetToken.length,
                    )
                }
            }
        } else {
            AnnotatedString(stringResource(Res.string.post_nested_also_replied_more, otherTargets.size))
        }

    if (singleTarget != null) {
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier =
            Modifier
                .padding(start = 17.dp)
                .heightIn(min = 28.dp)
                .clip(RoundedCornerShape(6.dp))
                .clickable { onPeekTarget(singleTarget) }
                .padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 23.dp, top = 4.dp, bottom = 1.dp),
        )
    }
}

@Composable
internal fun NestedReplyPreview(
    content: PostContent,
    postId: Long,
    lineHeight: TextUnit,
    maxLines: Int,
    modifier: Modifier = Modifier,
    directParentFloor: Int? = null,
    blocked: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodySmall.copy(lineHeight = lineHeight)
    if (blocked) {
        Text(
            text = stringResource(Res.string.post_comment_blocked),
            style = style,
            color = scheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }

    val stickerFallback = stringResource(Res.string.notification_preview_sticker)
    val summary = remember(content.nodes, directParentFloor, postId, stickerFallback) {
        content.nestedPreviewSummary(stickerFallback, directParentFloor, postId)
    }
    val text = when (summary) {
        is NestedReplySummary.Text -> summary.text
        NestedReplySummary.Image -> AnnotatedString(stringResource(Res.string.post_nested_summary_image))
        NestedReplySummary.Code -> AnnotatedString(stringResource(Res.string.post_nested_summary_code))
        NestedReplySummary.Media -> AnnotatedString(stringResource(Res.string.post_nested_summary_media))
        NestedReplySummary.Vote -> AnnotatedString(stringResource(Res.string.post_nested_summary_vote))
        NestedReplySummary.Empty -> return
    }
    val urls = (summary as? NestedReplySummary.Text)?.stickerUrls.orEmpty()
    val context = LocalPlatformContext.current
    val stickers = remember(context, urls) {
        urls.associateWith { url ->
            val request = ImageRequest.Builder(context).data(url).size(CoilSize.ORIGINAL).build()
            InlineTextContent(Placeholder(18.sp, 18.sp, PlaceholderVerticalAlign.TextCenter)) { label ->
                var failure by remember(request) { mutableStateOf<Throwable?>(null) }
                if (failure != null) {
                    ImageFallback(Modifier.fillMaxSize(), deferred = failure is ImagesDeferredException)
                    return@InlineTextContent
                }
                AnimatedAsyncImage(
                    model = request,
                    contentDescription = label,
                    modifier = Modifier.fillMaxSize(),
                    onError = { failure = it.result.throwable },
                )
            }
        }
    }
    Text(
        text = text,
        inlineContent = stickers,
        style = style,
        color = scheme.onSurface,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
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

@Composable
internal fun MiniOpTag() {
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

internal fun Modifier.drawLeadingNestedRail(
    color: Color,
    width: Dp,
): Modifier =
    drawWithContent {
        drawContent()
        val widthPx = width.toPx()
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - widthPx else 0f
        drawRect(color = color, topLeft = Offset(left, 0f), size = Size(widthPx, size.height))
    }
