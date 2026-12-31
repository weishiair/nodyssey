package io.github.nodyssey.ui.postdetail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.countOf
import io.github.nodyssey.model.hasSpent
import io.github.nodyssey.ui.assets.CommentRewardsHeight
import io.github.nodyssey.ui.assets.CommentRewardsPill
import io.github.nodyssey.ui.assets.CommentRewardsTopToast
import io.github.nodyssey.ui.assets.commentRewardsState
import io.github.nodyssey.ui.common.NodeSeekIcons
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.common.contentSwipeBackSupported
import io.github.nodyssey.ui.common.sheetDismissGestures
import io.github.nodyssey.ui.common.siteTimeLabel
import io.github.nodyssey.ui.compare.ReportOriginFloor
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.post_author_scan_retry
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
import io.github.nodyssey.ui.resources.post_nested_page_badge
import io.github.nodyssey.ui.resources.post_nested_reply_to_author
import io.github.nodyssey.ui.resources.post_reaction_chicken
import io.github.nodyssey.ui.resources.post_reaction_like
import io.github.nodyssey.ui.resources.post_reply_action
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.nodyssey.ui.sticker.ImageActionsFrom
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

/**
 * Full conversation bottom sheet anchored on [sheet.rootFloor], displaying the root post, all
 * linked replies in floor order, cross-page scan trigger, and a docked quick-reply strip.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ConversationThreadSheet(
    sheet: ConversationSheetState,
    covered: Boolean,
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
    onQuoteRefClick: (InlineNode.QuoteRef, Int, String?) -> Unit,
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

    // Scans must not pull a reader back to the opening highlight after a drag. Publishing is
    // an explicit request to see a different floor, even after scrolling through the thread.
    var scrolledHighlight by remember { mutableStateOf<Int?>(null) }
    var userHasScrolled by remember { mutableStateOf(false) }
    val programmaticScrolling = remember { mutableStateOf(false) }
    // The full-screen preview lives below modal windows. Keep the list position while it is up.
    if (covered) return
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                userHasScrolled = true
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress && !programmaticScrolling.value }.collect { userScrolling ->
            if (userScrolling) {
                userHasScrolled = true
            }
        }
    }
    val target = sheet.publishedFloor ?: sheet.highlightFloor
    val index = children.indexOfFirst { it.floorNumber == target }
    LaunchedEffect(target, index) {
        if (target == null || scrolledHighlight == target) return@LaunchedEffect
        if (userHasScrolled && sheet.publishedFloor == null) return@LaunchedEffect
        if (index >= 0) {
            programmaticScrolling.value = true
            try {
                listState.scrollToItem(index + 2)
                scrolledHighlight = target
            } finally {
                programmaticScrolling.value = false
            }
        }
    }

    val title = stringResource(Res.string.post_conversation_title, sheet.rootFloor)
    val subtitle =
        if (children.isEmpty()) {
            stringResource(Res.string.post_conversation_subtitle_empty)
        } else {
            stringResource(Res.string.post_conversation_subtitle, children.size)
        }

    // Reserve top safe-area clearance outside ModalBottomSheet's draggable Surface and exclude Top
    // from contentWindowInsets, paired with a fixed-height weighted LazyColumn below:
    // 1. Material 3's internal SheetWindowInsets subtracts the sheet's drag offset from Top insets;
    //    when a wrap-content sheet sits near full screen, shrinking Top mid-drag shrinks the sheet,
    //    re-triggers DraggableAnchorsNode.updateAnchors -> trySnapTo(Expanded), and causes a
    //    vertical jitter loop on downward drag.
    // 2. If updateAnchors runs while AnchoredDraggableState.dragMutex is held (e.g. during a drag,
    //    fling, or page-scan resize), trySnapTo fails and leaves dragTarget non-null; subsequent
    //    1-arg anchoredDrag calls never clear dragTarget, leaving isAnimationRunning stuck true so
    //    AnchoredDraggableNode consumes all drags in PointerEventPass.Initial and locks LazyColumn
    //    upward scrolling at 0px. Keeping the sheet height constant prevents both failure modes.
    PlazaSheet(
        onDismiss = onDismiss,
        modifier =
        Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(top = Spacing.md),
        containerColor = layers.card,
        title = title,
        subtitle = subtitle,
        preferLargeNativeSheet = true,
        contentWindowInsets = { WindowInsets.navigationBars },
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
        val nativeDismissGestures = nativeControls && contentSwipeBackSupported
        val rewards = commentRewardsState()
        val pill = rewards?.takeIf { it.showFloatingPill }
        Box(
            modifier =
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .sheetDismissGestures(
                    enabled = nativeDismissGestures,
                    isAtTop = { !listState.canScrollBackward && !listState.isScrollInProgress },
                    onDismiss = onDismiss,
                ),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.sm,
                    bottom = Spacing.sm + if (pill != null) CommentRewardsHeight + Spacing.md else 0.dp,
                ),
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
                                onQuoteRefClick = { ref -> onQuoteRefClick(ref, rootSourcePage, "#${sheet.rootFloor}") },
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
                    val highlighted = target == entry.floorNumber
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
                            onQuoteRefClick = { ref -> onQuoteRefClick(ref, entry.sourcePage, "#${entry.floorNumber}") },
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
            if (pill != null) CommentRewardsPill(pill, Modifier.align(Alignment.BottomStart).padding(Spacing.md))
            CommentRewardsTopToast(
                current = rewards,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = Spacing.sm, start = Spacing.md, end = Spacing.md),
            )
        }

        if (rootContent != null && !rootContent.isMine) {
            HorizontalDivider(color = layers.divider)
            Row(
                modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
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
        } else {
            Spacer(Modifier.navigationBarsPadding())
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
                    content.createdAtText?.let { MetaText(siteTimeLabel(it)) }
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
            entry.comment.createdAtText?.let { MetaText(siteTimeLabel(it)) }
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
