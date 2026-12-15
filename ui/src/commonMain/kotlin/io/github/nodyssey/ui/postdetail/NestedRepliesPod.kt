package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.countOf
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.post_badge_original_poster
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_nested_grouped_under
import io.github.nodyssey.ui.resources.post_nested_reply_count
import io.github.nodyssey.ui.resources.post_nested_reply_count_cross_page
import io.github.nodyssey.ui.resources.post_nested_reply_to_author
import io.github.nodyssey.ui.resources.post_nested_summary_code
import io.github.nodyssey.ui.resources.post_nested_summary_image
import io.github.nodyssey.ui.resources.post_nested_summary_media
import io.github.nodyssey.ui.resources.post_nested_summary_vote
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.TABULAR_FIGURES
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
    postId: Long = 0L,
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

        val summaryText = entry.comment.nestedPreviewSummary(entry.directParentFloor, postId).localizedText()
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

@Composable
internal fun NestedReplySummary.localizedText(): String =
    when (this) {
        is NestedReplySummary.Text -> text
        NestedReplySummary.Image -> stringResource(Res.string.post_nested_summary_image)
        NestedReplySummary.Code -> stringResource(Res.string.post_nested_summary_code)
        NestedReplySummary.Media -> stringResource(Res.string.post_nested_summary_media)
        NestedReplySummary.Vote -> stringResource(Res.string.post_nested_summary_vote)
        NestedReplySummary.Empty -> ""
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
