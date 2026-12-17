package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.common.siteTimeLabel
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_nested_view_conversation
import io.github.nodyssey.ui.resources.post_nested_view_conversation_count
import io.github.nodyssey.ui.resources.post_quote_peek_failed
import io.github.nodyssey.ui.resources.post_quote_peek_jump
import io.github.nodyssey.ui.resources.post_quote_peek_jump_op
import io.github.nodyssey.ui.resources.post_quote_peek_loading
import io.github.nodyssey.ui.resources.post_quote_peek_missing
import io.github.nodyssey.ui.resources.post_quote_peek_title
import io.github.nodyssey.ui.resources.post_quote_peek_title_op
import io.github.plaza.designsys.component.MetaText
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource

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
    postId: Long = 0L,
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
                            content.createdAtText?.let { MetaText("· " + siteTimeLabel(it)) }
                        }

                        val previewText =
                            if (blocked) {
                                stringResource(Res.string.post_comment_blocked)
                            } else {
                                content.nestedPreviewSummary(currentPostId = postId).localizedText()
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
