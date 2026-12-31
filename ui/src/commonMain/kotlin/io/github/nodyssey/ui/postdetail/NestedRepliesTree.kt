package io.github.nodyssey.ui.postdetail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.compare.ReportOriginFloor
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.post_nested_page_badge
import io.github.nodyssey.ui.resources.post_nested_reply_to_author
import io.github.nodyssey.ui.resources.post_nested_tree_collapse
import io.github.nodyssey.ui.resources.post_nested_tree_expand
import io.github.nodyssey.ui.resources.post_nested_tree_more_cross_page
import io.github.nodyssey.ui.resources.post_nested_tree_scan_conversation
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.nodyssey.ui.sticker.ImageActionsFrom
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * One reply rendered inside a multi-level collapsible [io.github.nodyssey.data.settings.NestedReplyMode.TREE]
 * thread.
 *
 * Each row is an independent `LazyColumn` item so long branches stay virtualized and floor jumps
 * land directly on any child node. Ancestor rails and curved L-elbow connectors are drawn from the
 * exact layout coordinates measured in [TreeRowFrame], keeping the vertical rails continuous across
 * sibling rows without using `IntrinsicSize` around rich text.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TreeCommentItem(
    comment: PostContent,
    row: TreeCommentRow,
    authorInfo: ReplyAuthorInfo?,
    showAuthorAccountInfo: Boolean,
    showBlockedContent: Boolean,
    highlighted: Boolean,
    spreadActions: Boolean,
    postId: Long,
    original: Boolean,
    cards: Boolean,
    showDivider: Boolean,
    hasUnscannedPages: Boolean,
    pendingReaction: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    onJumpToFloor: (String) -> Unit,
    onToggleCollapse: (Int) -> Unit,
    onOpenConversation: (Int, Int?) -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val eink = LocalEinkMode.current
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val motionScheme = MaterialTheme.motionScheme

    var revealedHere by rememberSaveable(comment.commentId) { mutableStateOf(false) }
    val blocked = comment.isBlocked && !showBlockedContent && !revealedHere

    val metrics = rememberTreeMetrics(compact = compact, original = original, cards = cards)
    val railColor =
        when {
            eink -> scheme.onSurface.copy(alpha = 0.45f)
            darkTheme -> scheme.outline.copy(alpha = 0.45f)
            else -> scheme.outline.copy(alpha = 0.36f)
        }
    val showMoreCrossPage = row.isTreeEnd && row.extraCrossPageCount > 0 && row.rootFloor != null
    val showScanConversation =
        !showMoreCrossPage &&
            hasUnscannedPages &&
            row.isTreeEnd &&
            row.depth > 0 &&
            row.rootFloor != null
    val hasBottomConversationLink = showMoreCrossPage || showScanConversation
    val bottomPadding =
        when {
            hasBottomConversationLink -> if (compact) 2.dp else 4.dp
            row.isTreeEnd -> if (compact) 8.dp else 10.dp
            else -> if (compact) 2.dp else 4.dp
        }

    val topPadding =
        when {
            row.depth == 0 -> if (compact) 8.dp else 12.dp
            else -> if (compact) 6.dp else 8.dp
        }
    val tintAlpha by animateFloatAsState(
        targetValue = if (original && highlighted && !eink) floorHighlightTintFraction(darkTheme) else 0f,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "treeOriginalHighlightTint",
    )
    val accentAlpha by animateFloatAsState(
        targetValue = if (original && highlighted) floorHighlightAccentAlpha(darkTheme, eink) else 0f,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "treeOriginalHighlightAccent",
    )

    val avatarSize = if (row.depth == 0) metrics.rootAvatar else metrics.childAvatar
    val bodyStyle = if (original) originalReplyBodyStyle() else replyBodyStyle()
    val displayNodes =
        remember(comment.nodes, row.depth, row.directParentFloor, postId) {
            if (row.depth > 0 && row.directParentFloor != null) {
                nodesWithoutDirectParentQuote(comment.nodes, row.directParentFloor, postId)
            } else {
                comment.nodes
            }
        }
    val toggleFloor = row.floorNumber?.takeIf { row.hasChildren }

    Column(
        modifier =
        modifier
            .fillMaxWidth()
            .then(
                if (original && tintAlpha > 0.001f) {
                    Modifier.background(scheme.primary.copy(alpha = tintAlpha))
                } else {
                    Modifier
                },
            )
            .then(
                if (original && accentAlpha > 0.01f) {
                    Modifier.drawLeadingFloorAccent(scheme.primary.copy(alpha = accentAlpha))
                } else {
                    Modifier
                },
            )
            .then(if (blocked) Modifier else Modifier.floorLongPressSemantics(onMore)),
    ) {
        TreeRowFrame(
            row = row,
            metrics = metrics,
            railColor = railColor,
            railStrokeWidth = if (eink) 1.dp else 1.25.dp,
            topPadding = topPadding,
            bottomPadding = bottomPadding,
            avatar = {
                if (blocked) {
                    Box(
                        modifier =
                        Modifier
                            .size(avatarSize)
                            .clip(CircleShape)
                            .background(if (eink) layers.card else layers.inset),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlazaIcon(
                            PlazaIcons.VisibilityOff,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(if (row.depth == 0) 16.dp else 13.dp),
                        )
                    }
                } else {
                    UserAvatar(
                        url = comment.avatarUrl,
                        name = comment.authorName,
                        size = avatarSize,
                        shape = CircleShape,
                        modifier =
                        Modifier
                            .authorClickable(comment.authorUid, onAuthorClick)
                            .clearAndSetSemantics {},
                    )
                }
            },
            content = {
                if (blocked) {
                    BlockedFloorRow(
                        floor = comment.floor,
                        isHot = comment.isHot,
                        onShow = { revealedHere = true },
                    )
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().floorLongPress(onMore),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            FlowRow(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = comment.authorName,
                                    style = floorNameStyle(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.authorClickable(comment.authorUid, onAuthorClick),
                                )
                                if (showAuthorAccountInfo) {
                                    AuthorAccountBadge(authorInfo?.level, authorInfo?.joinedDays)
                                }
                                FloorBadges(
                                    comment,
                                    hasAccountLevel = showAuthorAccountInfo && authorInfo?.level != null,
                                )
                                UserNoteTag(comment.authorUid)
                                if (row.depth > MAX_TREE_INDENT_DEPTH && !row.replyToAuthor.isNullOrBlank()) {
                                    val targetFloor = row.directParentFloor
                                    Text(
                                        text = stringResource(Res.string.post_nested_reply_to_author, row.replyToAuthor),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier =
                                        if (targetFloor != null) {
                                            Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .clickable { onJumpToFloor("#$targetFloor") }
                                                .padding(horizontal = 2.dp)
                                        } else {
                                            Modifier
                                        },
                                    )
                                }
                                if (row.isCrossPage) {
                                    Surface(
                                        shape = RoundedCornerShape(5.dp),
                                        color = if (eink) layers.card else layers.inset,
                                        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.post_nested_page_badge, row.sourcePage),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontFeatureSettings = TABULAR_FIGURES,
                                            ),
                                            color = scheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                FloorTimeLine(comment)
                            }
                            FloorLabel(comment)
                        }

                        ReportOriginFloor(comment.floor) {
                            ImageActionsFrom(comment.authorName, comment.floor) {
                                PostRichContent(
                                    nodes = displayNodes,
                                    onLinkClick = onOpenBrowser,
                                    onImageClick = onImageClick,
                                    onQuoteRefClick = onQuoteRefClick,
                                    textStyle = bodyStyle,
                                    voteContent = voteContent,
                                    stardustContent = stardustContent,
                                )
                            }
                        }

                        UserSignature(
                            nodes = comment.signatureNodes,
                            bodyStyle = bodyStyle,
                            onOpenBrowser = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = onQuoteRefClick,
                        )
                    }
                }
            },
            footer = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (!blocked) {
                        OriginalCommentFoot(
                            reactions = comment.reactions,
                            pending = pendingReaction,
                            onReact = onReact,
                            onReply = onReply,
                            onEdit = onEdit,
                            onMore = onMore,
                            spreadActions = spreadActions,
                            modifier = Modifier.floorLongPress(onMore),
                        )
                    }
                    if (row.isCollapsed && row.totalDescendantCount > 0 && row.floorNumber != null) {
                        TreeCollapsedHint(
                            count = row.totalDescendantCount,
                            onExpand = { onToggleCollapse(row.floorNumber) },
                        )
                    }
                }
            },
            toggle =
            if (toggleFloor != null) {
                {
                    TreeCollapseButton(
                        collapsed = row.isCollapsed,
                        hiddenCount = row.totalDescendantCount,
                        railColor = railColor,
                        onClick = { onToggleCollapse(toggleFloor) },
                    )
                }
            } else {
                null
            },
        )
        val conversationRootFloor = row.rootFloor.takeIf { hasBottomConversationLink }
        if (conversationRootFloor != null) {
            Box(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = metrics.contentStart(0),
                        end = metrics.endInset,
                        bottom = if (compact) 6.dp else 8.dp,
                    ),
            ) {
                TreeConversationLink(
                    text =
                    if (showMoreCrossPage) {
                        stringResource(Res.string.post_nested_tree_more_cross_page, row.extraCrossPageCount)
                    } else {
                        stringResource(Res.string.post_nested_tree_scan_conversation)
                    },
                    onClick = { onOpenConversation(conversationRootFloor, null) },
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                color = layers.divider.copy(alpha = 0.5f),
                modifier = if (original) Modifier else Modifier.padding(horizontal = metrics.baseInset),
            )
        }
    }
}

private class TreeMetrics(
    val baseInset: Dp,
    val endInset: Dp,
    val rootAvatar: Dp,
    val childAvatar: Dp,
    val rootAvatarGap: Dp,
    val childAvatarGap: Dp,
    val elbowSpan: Dp,
    val elbowAvatarGap: Dp,
) {
    fun avatarSize(depth: Int): Dp = if (depth == 0) rootAvatar else childAvatar

    fun avatarGap(depth: Int): Dp = if (depth == 0) rootAvatarGap else childAvatarGap

    fun avatarStart(visualDepth: Int): Dp {
        if (visualDepth <= 0) return baseInset
        return railX(visualDepth - 1) + elbowSpan
    }

    fun railX(visualDepth: Int): Dp = avatarStart(visualDepth) + avatarSize(visualDepth) / 2

    fun contentStart(visualDepth: Int): Dp =
        avatarStart(visualDepth) + avatarSize(visualDepth) + avatarGap(visualDepth)
}

@Composable
private fun rememberTreeMetrics(
    compact: Boolean,
    original: Boolean,
    cards: Boolean,
): TreeMetrics =
    remember(compact, original, cards) {
        val baseInset =
            when {
                original -> OriginalFloorInset
                cards -> if (compact) 10.dp else 12.dp
                else -> if (compact) 12.dp else 14.dp
            }
        TreeMetrics(
            baseInset = baseInset,
            endInset = baseInset,
            rootAvatar = if (compact) 26.dp else 32.dp,
            childAvatar = if (compact) 20.dp else 24.dp,
            rootAvatarGap = if (compact) 8.dp else 10.dp,
            childAvatarGap = 8.dp,
            elbowSpan = if (compact) 10.dp else 12.dp,
            elbowAvatarGap = 3.dp,
        )
    }

/** Mutable layout measurements shared between [TreeRowFrame]'s measure pass and its `drawBehind`. */
private class TreeRailGeometry {
    var avatarCenterY: Float = 0f
    var avatarBottomY: Float = 0f
    var toggleCenterY: Float = 0f
    var hasToggle: Boolean = false
}

/**
 * Single-pass layout for one tree row: positions avatar, content, footer and optional collapse
 * toggle directly on the parent's rail column, then draws ancestor rails, the smooth curved elbow
 * into the avatar, and the vertical stem linking the avatar to `⊖/⊕` and to children below.
 */
@Composable
private fun TreeRowFrame(
    row: TreeCommentRow,
    metrics: TreeMetrics,
    railColor: Color,
    railStrokeWidth: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    avatar: @Composable () -> Unit,
    content: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    toggle: (@Composable () -> Unit)?,
) {
    val geometry = remember { TreeRailGeometry() }
    val toggleVisualRadius = TreeToggleCircleDiameter / 2
    val visualDepth = row.visualDepth
    val hasToggle = toggle != null

    Layout(
        content = {
            Box { avatar() }
            Box { content() }
            Box { footer() }
            if (toggle != null) {
                Box { toggle() }
            }
        },
        modifier =
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val rtl = layoutDirection == LayoutDirection.Rtl
                fun mapX(ltrPx: Float): Float = if (rtl) size.width - ltrPx else ltrPx

                val strokePx = railStrokeWidth.toPx()
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                val stemGapPx = 2.dp.toPx()
                val toggleRadiusPx = toggleVisualRadius.toPx()

                // 1. Straight vertical rails for ancestors further left than our direct parent.
                for (level in 0 until (visualDepth - 1)) {
                    if (row.hasOutgoingRail(level)) {
                        val x = mapX(metrics.railX(level).toPx())
                        drawLine(
                            color = railColor,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = strokePx,
                        )
                    }
                }

                // 2. Direct parent rail + smooth curved L-elbow into this child's avatar.
                if (visualDepth > 0) {
                    val parentLevel = visualDepth - 1
                    val parentRailLtr = metrics.railX(parentLevel).toPx()
                    val avatarLeftLtr = metrics.avatarStart(visualDepth).toPx()
                    val elbowEndLtr = (avatarLeftLtr - metrics.elbowAvatarGap.toPx()).coerceAtLeast(parentRailLtr)
                    val horizontalSpan = (elbowEndLtr - parentRailLtr).coerceAtLeast(0f)
                    val targetY = geometry.avatarCenterY
                    val radius = minOf(horizontalSpan, targetY)
                    val continuesBelow = row.hasOutgoingRail(parentLevel)

                    val railX = mapX(parentRailLtr)
                    val elbowEndX = mapX(elbowEndLtr)
                    val elbowTurnX = mapX(parentRailLtr + radius)
                    val curveStartY = (targetY - radius).coerceAtLeast(0f)

                    if (continuesBelow) {
                        drawLine(
                            color = railColor,
                            start = Offset(railX, 0f),
                            end = Offset(railX, size.height),
                            strokeWidth = strokePx,
                        )
                        val branch =
                            Path().apply {
                                moveTo(railX, curveStartY)
                                quadraticTo(railX, targetY, elbowTurnX, targetY)
                                if (elbowTurnX != elbowEndX) lineTo(elbowEndX, targetY)
                            }
                        drawPath(path = branch, color = railColor, style = stroke)
                    } else {
                        val elbow =
                            Path().apply {
                                moveTo(railX, 0f)
                                lineTo(railX, curveStartY)
                                quadraticTo(railX, targetY, elbowTurnX, targetY)
                                if (elbowTurnX != elbowEndX) lineTo(elbowEndX, targetY)
                            }
                        drawPath(path = elbow, color = railColor, style = stroke)
                    }
                }

                // 3. This node's own vertical rail: avatar bottom -> ⊖/⊕ toggle -> children below.
                if (geometry.hasToggle) {
                    val ownX = mapX(metrics.railX(visualDepth).toPx())
                    val upperStart = geometry.avatarBottomY + stemGapPx
                    val upperEnd = geometry.toggleCenterY - toggleRadiusPx - stemGapPx
                    if (upperEnd > upperStart) {
                        drawLine(
                            color = railColor,
                            start = Offset(ownX, upperStart),
                            end = Offset(ownX, upperEnd),
                            strokeWidth = strokePx,
                            cap = StrokeCap.Round,
                        )
                    }
                    if (row.hasOutgoingRail(visualDepth)) {
                        val lowerStart = geometry.toggleCenterY + toggleRadiusPx + stemGapPx
                        if (size.height > lowerStart) {
                            drawLine(
                                color = railColor,
                                start = Offset(ownX, lowerStart),
                                end = Offset(ownX, size.height),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            },
    ) { measurables, constraints ->
        val maxWidth = constraints.maxWidth
        val topPadPx = topPadding.roundToPx()
        val bottomPadPx = bottomPadding.roundToPx()
        val avatarStartPx = metrics.avatarStart(visualDepth).roundToPx()
        val contentStartPx = metrics.contentStart(visualDepth).roundToPx()
        val endPadPx = metrics.endInset.roundToPx()
        val bodyWidth = (maxWidth - contentStartPx - endPadPx).coerceAtLeast(0)
        val looseBody = Constraints(minWidth = 0, maxWidth = bodyWidth, minHeight = 0, maxHeight = Constraints.Infinity)
        val looseAny = Constraints(minWidth = 0, maxWidth = maxWidth, minHeight = 0, maxHeight = Constraints.Infinity)

        val avatarPlaceable = measurables[0].measure(looseAny)
        val contentPlaceable = measurables[1].measure(looseBody)
        val footerPlaceable = measurables[2].measure(looseBody)
        val togglePlaceable = if (hasToggle && measurables.size > 3) measurables[3].measure(looseAny) else null

        val contentBottom = topPadPx + maxOf(avatarPlaceable.height, contentPlaceable.height)
        val footerGapPx = if (footerPlaceable.height > 0) 2.dp.roundToPx() else 0
        val footerTop = contentBottom + footerGapPx
        val footerBottom = footerTop + footerPlaceable.height

        // Anchor ⊖/⊕ vertically to the compact action row at the top of the footer so an expand
        // hint or cross-page link underneath does not drag the icon off the action bar's baseline.
        val actionRowAnchorHeight =
            if (footerPlaceable.height > 0) {
                minOf(footerPlaceable.height, TreeActionRowHeight.roundToPx())
            } else {
                togglePlaceable?.height ?: 0
            }
        val toggleCenterY = footerTop + actionRowAnchorHeight / 2f
        val toggleTop = togglePlaceable?.let { (toggleCenterY - it.height / 2f).roundToInt() } ?: footerTop
        val toggleBottom = togglePlaceable?.let { toggleTop + it.height } ?: footerBottom

        geometry.avatarCenterY = topPadPx + avatarPlaceable.height / 2f
        geometry.avatarBottomY = (topPadPx + avatarPlaceable.height).toFloat()
        geometry.toggleCenterY = toggleCenterY
        geometry.hasToggle = togglePlaceable != null

        val totalHeight = maxOf(footerBottom, toggleBottom) + bottomPadPx
        val railCenterPx = metrics.railX(visualDepth).roundToPx()

        layout(maxWidth, totalHeight) {
            avatarPlaceable.placeRelative(avatarStartPx, topPadPx)
            contentPlaceable.placeRelative(contentStartPx, topPadPx)
            footerPlaceable.placeRelative(contentStartPx, footerTop)
            togglePlaceable?.let { toggleNode ->
                val x = (railCenterPx - toggleNode.width / 2).coerceIn(0, (maxWidth - toggleNode.width).coerceAtLeast(0))
                toggleNode.placeRelative(x, toggleTop)
            }
        }
    }
}

private val TreeToggleCircleDiameter = 15.dp
private val TreeToggleTouchTarget = 32.dp
private val TreeActionRowHeight = 30.dp

/**
 * Delicate circular `⊖` / `⊕` toggle riding the parent's vertical rail aligned with the action bar.
 *
 * Drawn directly with Canvas so its stroke weight matches the guide rails across Android, Desktop,
 * iOS, and e-ink without relying on filled Material icons or additional SF Symbols.
 */
@Composable
private fun TreeCollapseButton(
    collapsed: Boolean,
    hiddenCount: Int,
    railColor: Color,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val eink = LocalEinkMode.current
    val description =
        if (collapsed) {
            stringResource(Res.string.post_nested_tree_expand, hiddenCount)
        } else {
            stringResource(Res.string.post_nested_tree_collapse)
        }
    val strokeColor =
        when {
            eink -> scheme.onSurface
            collapsed -> scheme.primary
            else -> lerp(railColor, scheme.onSurfaceVariant, 0.28f)
        }
    val fillColor =
        when {
            collapsed && !eink -> scheme.primary.copy(alpha = 0.10f)
            else -> Color.Transparent
        }
    Box(
        modifier =
        Modifier
            .size(TreeToggleTouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(TreeToggleCircleDiameter)) {
            val strokePx = if (eink) 1.15.dp.toPx() else 1.25.dp.toPx()
            val radius = (size.minDimension - strokePx) / 2f
            if (fillColor != Color.Transparent) {
                drawCircle(color = fillColor, radius = radius)
            }
            drawCircle(
                color = strokeColor,
                radius = radius,
                style = Stroke(width = strokePx),
            )
            val halfBar = radius * 0.48f
            val center = this.center
            drawLine(
                color = strokeColor,
                start = Offset(center.x - halfBar, center.y),
                end = Offset(center.x + halfBar, center.y),
                strokeWidth = strokePx,
                cap = StrokeCap.Round,
            )
            if (collapsed) {
                drawLine(
                    color = strokeColor,
                    start = Offset(center.x, center.y - halfBar),
                    end = Offset(center.x, center.y + halfBar),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun TreeCollapsedHint(
    count: Int,
    onExpand: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val eink = LocalEinkMode.current
    Surface(
        onClick = onExpand,
        shape = RoundedCornerShape(8.dp),
        color = if (eink) layers.card else layers.inset,
        contentColor = if (eink) scheme.onSurface else scheme.primary,
        border = if (eink) BorderStroke(1.dp, scheme.outlineVariant) else null,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(Res.string.post_nested_tree_expand, count),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = TABULAR_FIGURES,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PlazaIcon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun TreeConversationLink(
    text: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 3.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Medium,
                fontFeatureSettings = TABULAR_FIGURES,
            ),
            color = scheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        PlazaIcon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(15.dp),
        )
    }
}
