package io.github.nodyssey.ui.postdetail

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonSize
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.ThreadPreview
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.FreeChickenLegs
import io.github.nodyssey.data.composer.PostEditTarget
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.data.settings.NestedReplyMode
import io.github.nodyssey.data.settings.PostReplyStyle
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.model.PostReactions
import io.github.nodyssey.model.ReactionAction
import io.github.nodyssey.model.countOf
import io.github.nodyssey.model.hasSpent
import io.github.nodyssey.ui.assets.CommentRewardsHeight
import io.github.nodyssey.ui.assets.CommentRewardsPill
import io.github.nodyssey.ui.assets.CommentRewardsTopToast
import io.github.nodyssey.ui.assets.LocalCommentRewards
import io.github.nodyssey.ui.assets.commentRewardsState
import io.github.nodyssey.ui.common.BoardTag
import io.github.nodyssey.ui.common.BottomPullToRefreshBox
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.NodeSeekIcons
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.ReportOverlayBottomClearance
import io.github.nodyssey.ui.common.RoleBadgeRow
import io.github.nodyssey.ui.common.SiteErrorSnackbar
import io.github.nodyssey.ui.common.SiteErrorState
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.common.bottomBarClearance
import io.github.nodyssey.ui.common.describedAsLoading
import io.github.nodyssey.ui.common.postCardTitleStyle
import io.github.nodyssey.ui.common.rememberChallengeAction
import io.github.nodyssey.ui.common.rememberShareText
import io.github.nodyssey.ui.common.sharedThreadAuthor
import io.github.nodyssey.ui.common.sharedThreadAvatar
import io.github.nodyssey.ui.common.sharedThreadBoard
import io.github.nodyssey.ui.common.sharedThreadTitle
import io.github.nodyssey.ui.common.siteTimeLabel
import io.github.nodyssey.ui.common.withoutBottom
import io.github.nodyssey.ui.common.withoutTop
import io.github.nodyssey.ui.compare.LocalReportOrigin
import io.github.nodyssey.ui.compare.ReportOrigin
import io.github.nodyssey.ui.compare.ReportOriginFloor
import io.github.nodyssey.ui.composer.FloorReference
import io.github.nodyssey.ui.composer.ReplyComposerHost
import io.github.nodyssey.ui.composer.ReplyComposerViewModel
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_back
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_copy_link
import io.github.nodyssey.ui.resources.action_more
import io.github.nodyssey.ui.resources.action_open_in_browser
import io.github.nodyssey.ui.resources.action_refresh
import io.github.nodyssey.ui.resources.action_share
import io.github.nodyssey.ui.resources.action_view_latest_in_web
import io.github.nodyssey.ui.resources.chicken_dialog_body
import io.github.nodyssey.ui.resources.chicken_dialog_body_free
import io.github.nodyssey.ui.resources.chicken_dialog_confirm
import io.github.nodyssey.ui.resources.chicken_dialog_title
import io.github.nodyssey.ui.resources.dislike_dialog_body
import io.github.nodyssey.ui.resources.dislike_dialog_confirm
import io.github.nodyssey.ui.resources.dislike_dialog_title
import io.github.nodyssey.ui.resources.post_all_replies
import io.github.nodyssey.ui.resources.post_author_empty
import io.github.nodyssey.ui.resources.post_author_replies
import io.github.nodyssey.ui.resources.post_author_scan
import io.github.nodyssey.ui.resources.post_author_scan_retry
import io.github.nodyssey.ui.resources.post_auto_paging
import io.github.nodyssey.ui.resources.post_badge_awarded
import io.github.nodyssey.ui.resources.post_badge_hot
import io.github.nodyssey.ui.resources.post_badge_original_poster
import io.github.nodyssey.ui.resources.post_badge_pinned
import io.github.nodyssey.ui.resources.post_body_copied
import io.github.nodyssey.ui.resources.post_body_empty
import io.github.nodyssey.ui.resources.post_collect_action
import io.github.nodyssey.ui.resources.post_collected_action
import io.github.nodyssey.ui.resources.post_comment_blocked
import io.github.nodyssey.ui.resources.post_comment_blocked_show
import io.github.nodyssey.ui.resources.post_comments_empty
import io.github.nodyssey.ui.resources.post_comments_header
import io.github.nodyssey.ui.resources.post_copy_body
import io.github.nodyssey.ui.resources.post_copy_full_body
import io.github.nodyssey.ui.resources.post_copy_title
import io.github.nodyssey.ui.resources.post_edit_action
import io.github.nodyssey.ui.resources.post_edited
import io.github.nodyssey.ui.resources.post_edited_at
import io.github.nodyssey.ui.resources.post_floor_actions
import io.github.nodyssey.ui.resources.post_floor_number
import io.github.nodyssey.ui.resources.post_link_copied
import io.github.nodyssey.ui.resources.post_loading_earlier
import io.github.nodyssey.ui.resources.post_nested_mode_grouped_desc
import io.github.nodyssey.ui.resources.post_nested_mode_inline_desc
import io.github.nodyssey.ui.resources.post_nested_mode_off_desc
import io.github.nodyssey.ui.resources.post_nested_mode_tree_desc
import io.github.nodyssey.ui.resources.post_nested_replies_toggle
import io.github.nodyssey.ui.resources.post_nested_view_conversation
import io.github.nodyssey.ui.resources.post_new_replies_divider
import io.github.nodyssey.ui.resources.post_only_author
import io.github.nodyssey.ui.resources.post_open_original
import io.github.nodyssey.ui.resources.post_pin_action
import io.github.nodyssey.ui.resources.post_pin_body
import io.github.nodyssey.ui.resources.post_pin_confirm
import io.github.nodyssey.ui.resources.post_pin_success
import io.github.nodyssey.ui.resources.post_quote_floor
import io.github.nodyssey.ui.resources.post_reaction_chicken
import io.github.nodyssey.ui.resources.post_reaction_cost
import io.github.nodyssey.ui.resources.post_reaction_dislike
import io.github.nodyssey.ui.resources.post_reaction_feed
import io.github.nodyssey.ui.resources.post_reaction_free
import io.github.nodyssey.ui.resources.post_reaction_free_today
import io.github.nodyssey.ui.resources.post_reaction_irreversible
import io.github.nodyssey.ui.resources.post_reaction_like
import io.github.nodyssey.ui.resources.post_reaction_spent
import io.github.nodyssey.ui.resources.post_reading_end
import io.github.nodyssey.ui.resources.post_reply_action
import io.github.nodyssey.ui.resources.post_reply_to
import io.github.nodyssey.ui.resources.post_select_and_copy_body
import io.github.nodyssey.ui.resources.post_select_full_body
import io.github.nodyssey.ui.resources.post_share_image
import io.github.nodyssey.ui.resources.post_share_image_failed
import io.github.nodyssey.ui.resources.post_share_image_generating
import io.github.nodyssey.ui.resources.post_title_copied
import io.github.nodyssey.ui.resources.post_track_full
import io.github.nodyssey.ui.resources.post_track_thread
import io.github.nodyssey.ui.resources.post_tracked
import io.github.nodyssey.ui.resources.post_unpin_action
import io.github.nodyssey.ui.resources.post_unpin_body
import io.github.nodyssey.ui.resources.post_unpin_success
import io.github.nodyssey.ui.resources.security_check_stale_banner
import io.github.nodyssey.ui.resources.settings_nested_replies_grouped
import io.github.nodyssey.ui.resources.settings_nested_replies_inline
import io.github.nodyssey.ui.resources.settings_nested_replies_off
import io.github.nodyssey.ui.resources.settings_nested_replies_tree
import io.github.nodyssey.ui.resources.user_note_action
import io.github.nodyssey.ui.richtext.LocalPreparedReports
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.nodyssey.ui.settings.embeddedWebViewPassesSiteSecurityCheck
import io.github.nodyssey.ui.sticker.ImageActionsFrom
import io.github.nodyssey.ui.sticker.ImageActionsSheet
import io.github.nodyssey.ui.sticker.LocalImageActions
import io.github.nodyssey.ui.sticker.rememberImageActionsState
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.component.AdaptiveAlertDialog
import io.github.plaza.designsys.component.AdaptiveGlassTopBar
import io.github.plaza.designsys.component.AdaptivePullToRefreshBox
import io.github.plaza.designsys.component.AdaptivePullToRefreshIndicator
import io.github.plaza.designsys.component.AppendSpinner
import io.github.plaza.designsys.component.AvatarShape
import io.github.plaza.designsys.component.BadgeChip
import io.github.plaza.designsys.component.BadgeTone
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.GlassDropdownMenu
import io.github.plaza.designsys.component.GlassMenuAction
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerCardGap
import io.github.plaza.designsys.component.LayerCardRadius
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.MetaText
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSnackbarHost
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.QuotePreview
import io.github.plaza.designsys.component.ReadableTopBar
import io.github.plaza.designsys.component.SkeletonBar
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.TonalTile
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.component.liquidGlassInteractive
import io.github.plaza.designsys.component.rememberClipboardCopy
import io.github.plaza.designsys.component.rememberPlatformHaptics
import io.github.plaza.designsys.component.rememberReadingFlingBehavior
import io.github.plaza.designsys.richtext.FullTextSelectionActions
import io.github.plaza.designsys.richtext.LocalDeferBlockImages
import io.github.plaza.designsys.richtext.LocalRichTextAppearance
import io.github.plaza.designsys.richtext.RichTextAppearance
import io.github.plaza.designsys.theme.FloatingCapsuleShape
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.asSignature
import io.github.plaza.designsys.theme.backdropGlass
import io.github.plaza.designsys.theme.cardBorderStroke
import io.github.plaza.designsys.theme.cardOutlineStroke
import io.github.plaza.designsys.theme.cardShadow
import io.github.plaza.designsys.theme.glassChromeSurface
import io.github.plaza.designsys.theme.glassFloatingTopBarScrim
import io.github.plaza.designsys.theme.liquidGlassBackdropSource
import io.github.plaza.designsys.theme.nativeControls
import io.github.plaza.designsys.theme.readableWidth
import io.github.plaza.designsys.theme.rememberLiquidGlassBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun PostDetailRoute(
    viewModel: PostDetailViewModel,
    replyViewModel: ReplyComposerViewModel,
    /** Another page is on top of this one; see [ReplyComposerHost]'s `covered`. */
    replyCovered: Boolean,
    onBack: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    onImageClick: (List<String>, String) -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    /** Body/comment links. Separate from [onOpenBrowser] so our own URLs can stay in the app. */
    onLinkClick: (String) -> Unit = onOpenBrowser,
    /** Opens the tapped author's space. */
    onAuthorClick: (Long) -> Unit = {},
    /** Opens the editor on a floor this account wrote. */
    onEdit: (PostEditTarget) -> Unit = {},
    /** Draws the votes embedded in the thread; see [PostDetailScreen]. */
    voteContent: @Composable (Long) -> Unit = {},
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)? = null,
    /** 分享为图片's hand-off to the platform; null hides the row. See [PostDetailScreen]. */
    shareImage: (suspend (ImageBitmap, String?) -> Boolean)? = null,
    lotteryContent: @Composable (PostContent, String, Boolean) -> Unit = { _, _, _ -> },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.hasContent, state.totalPages, state.lastFloor, state.isLoading, state.isRefreshing) {
        if (!state.isLoading && !state.isRefreshing) viewModel.loadReplyCount()
    }
    val replyState by replyViewModel.uiState.collectAsStateWithLifecycle()
    val commentRewards = LocalCommentRewards.current
    val postUrl = viewModel.postUrl()
    PostDetailScreen(
        state = state,
        postUrl = postUrl,
        onBack = onBack,
        onOpenBrowser = onOpenBrowser,
        onLinkClick = onLinkClick,
        onAuthorClick = onAuthorClick,
        onSignIn = onSignIn,
        onVerify = { onVerify(postUrl) },
        onImageClick = { url -> onImageClick(state.imageGalleryFor(url), url) },
        onRetry = viewModel::refresh,
        onPullRefresh = viewModel::pullRefresh,
        onRefreshPage = viewModel::refreshPage,
        onLoadMore = viewModel::loadNextPage,
        onLoadPrevious = viewModel::loadPreviousPage,
        onToggleOnlyAuthor = viewModel::toggleOnlyAuthor,
        onToggleNestedReplies = viewModel::toggleNestedReplies,
        onSelectNestedReplyMode = viewModel::setNestedReplyMode,
        onToggleTreeBranchCollapsed = viewModel::toggleTreeBranchCollapsed,
        onExpandTreeAncestors = viewModel::expandTreeAncestorsOf,
        onPeekQuote = viewModel::peekQuoteRef,
        onRetryQuotePeek = viewModel::retryQuotePeek,
        onDismissQuotePeek = viewModel::dismissQuotePeek,
        onJumpFromQuotePeek = viewModel::jumpFromQuotePeek,
        onOpenConversation = viewModel::openConversation,
        onCloseConversation = viewModel::closeConversation,
        onScanConversationPages = viewModel::scanConversationPages,
        onJumpFromConversation = viewModel::jumpFromConversation,
        onReturnToOrigin = viewModel::returnToOrigin,
        onRefreshTail = viewModel::refreshTail,
        onLoadPage = viewModel::loadPage,
        onJumpToFloor = viewModel::jumpToFloor,
        onScrollHandled = viewModel::onScrollHandled,
        onReadingPositionChange = viewModel::recordReadingPosition,
        onVisibleAuthorsChange = viewModel::loadVisibleAuthors,
        onResumeReading = viewModel::resumeReading,
        showBackButton = showBackButton,
        // Replying needs an account; sending an anonymous reply into the void is the one outcome
        // the editor must not produce, so the sign-in page comes first.
        onReply = { target -> if (state.isSignedIn) replyViewModel.open(target) else onSignIn() },
        // 引用 needs the account for the same reason 回复 does, and it writes into the same editor.
        onQuote = { floor -> if (state.isSignedIn) replyViewModel.quote(floor) else onSignIn() },
        onEdit = onEdit,
        onReact = viewModel::react,
        onLoadFreeChickenLegs = viewModel::loadFreeChickenLegs,
        onReactionFailureShown = viewModel::onReactionFailureShown,
        onRequestCommentPin = viewModel::requestCommentPin,
        onConfirmCommentPin = viewModel::confirmCommentPin,
        onDismissCommentPin = viewModel::dismissCommentPin,
        onPinFailureShown = viewModel::onPinFailureShown,
        onPinMessageShown = viewModel::onPinMessageShown,
        onCollect = viewModel::toggleCollect,
        onCollectFailureShown = viewModel::onCollectFailureShown,
        onToggleTrack = viewModel::toggleTrack,
        onTrackMessageShown = viewModel::onTrackMessageShown,
        voteContent = voteContent,
        stardustContent = stardustContent,
        replyOpen = replyState.visible,
        replyCovered = replyCovered,
        replyPreviewing = replyState.visible && replyState.previewing,
        shareImage = shareImage,
        lotteryContent = {
            state.body?.takeIf { !it.isBlocked || state.showBlockedContent }?.let { lotteryContent(it, state.title, state.isSignedIn) }
        },
        modifier = modifier,
    )

    ReplyComposerHost(
        state = replyState,
        covered = replyCovered,
        onDismiss = replyViewModel::close,
        bodyState = replyViewModel.bodyState,
        onRemoveReplyTarget = replyViewModel::removeReplyTarget,
        onPreviewChange = replyViewModel::setPreviewing,
        onPickImages = replyViewModel::addImages,
        onRemoveAttachment = replyViewModel::removeAttachment,
        onRetryAttachment = replyViewModel::retryUpload,
        onRetryFailedUploads = replyViewModel::retryFailedUploads,
        // The floor number the site reports rides through to the jump: refresh() alone re-read the
        // window's first page, and on a multi-page thread the reply the reader just wrote stayed
        // out of sight. See [PostDetailViewModel.showPublishedReply].
        onPublish = {
            replyViewModel.publish { floor ->
                viewModel.showPublishedReply(floor)
                commentRewards?.published()
            }
        },
        onClearError = replyViewModel::clearPublishError,
        onSignIn = onSignIn,
        onVerify = { onVerify(postUrl) },
        onToolbarChange = replyViewModel::setToolbar,
        onToolbarReset = replyViewModel::resetToolbar,
        onCreateVote = replyViewModel::createVote,
        onDismissVoteCreation = replyViewModel::dismissVoteCreation,
        payeeUid = replyViewModel::receiveCodePayeeUid,
        onInsertReceiveCode = replyViewModel::insertReceiveCode,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostDetailScreen(
    state: PostDetailUiState,
    postUrl: String,
    onBack: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    /** [onRetry] as a pull gesture; separate so the view model can route it to its own indicator. */
    onPullRefresh: () -> Unit = onRetry,
    /** The same gesture at the other end of a finished thread — see [PostDetailViewModel.refreshTail]. */
    onRefreshTail: () -> Unit = {},
    /** Re-fetches the given page in place — the 刷新 menu item, aimed at the page on screen. */
    onRefreshPage: (Int) -> Unit = { onRetry() },
    onLoadPage: (Int) -> Unit = { onLoadMore() },
    /** Joins the previous page onto the list while keeping the current floor in place. */
    onLoadPrevious: () -> Unit = {},
    onToggleOnlyAuthor: () -> Unit = {},
    /** Scrolls to a floor, fetching its page first when that floor is not loaded. */
    onJumpToFloor: (String) -> Unit = {},
    /** Toggles the client-side two-level nested reply view for this thread. Null hides the toggle. */
    onToggleNestedReplies: (() -> Unit)? = null,
    /** Switches the nested reply mode directly from the comments header. Takes precedence over [onToggleNestedReplies]. */
    onSelectNestedReplyMode: ((NestedReplyMode) -> Unit)? = null,
    /** Collapses or expands a subtree branch in [NestedReplyMode.TREE]. */
    onToggleTreeBranchCollapsed: (Int) -> Unit = {},
    /** Uncollapses any ancestor branches hiding a floor targeted by a scroll once loaded. */
    onExpandTreeAncestors: ((Int) -> Unit)? = null,
    /** Opens the in-place quote preview card; null falls back directly to [onJumpToFloor]. */
    onPeekQuote: ((InlineNode.QuoteRef, Int, String?) -> Unit)? = null,
    onRetryQuotePeek: () -> Unit = {},
    onDismissQuotePeek: () -> Unit = {},
    onJumpFromQuotePeek: () -> Unit = {},
    onOpenConversation: (Int, Int?) -> Unit = { _, _ -> },
    onCloseConversation: () -> Unit = {},
    onScanConversationPages: () -> Unit = {},
    onJumpFromConversation: (String, Int, String?) -> Unit = { floor, _, _ -> onJumpToFloor(floor) },
    onReturnToOrigin: () -> Unit = {},
    onScrollHandled: () -> Unit = {},
    /** Reports where the reader is, so a later visit can offer to come back to it. */
    onReadingPositionChange: (Int, String?) -> Unit = { _, _ -> },
    /** Settled, visible replies only; cached profile requests never gate reading the thread. */
    onVisibleAuthorsChange: (Set<Long>) -> Unit = {},
    /** Returns to where a previous visit left off; only reachable when there was one. */
    onResumeReading: () -> Unit = {},
    showBackButton: Boolean = true,
    /** Opens the sign-in page. Separate from [onOpenBrowser] because "登录" is not "看看网页版". */
    onSignIn: () -> Unit = { onOpenBrowser(postUrl) },
    /** Clears a Cloudflare challenge on this thread's own URL. */
    onVerify: (String) -> Unit,
    /** `null` opens an empty reply; a floor addresses one (6d). The editor itself is hosted by the route. */
    onReply: (FloorReference?) -> Unit = {},
    /** Appends one more 引用 block to whatever the editor already holds. */
    onQuote: (FloorReference) -> Unit = {},
    /**
     * 编辑. Offered only where [PostContent.isMine] says the site itself would offer it, which is
     * also the only case where the endpoint would accept the write.
     */
    onEdit: (PostEditTarget) -> Unit = {},
    /** Spends one mark on a floor. Confirmation, where the site has one, happens before this. */
    onReact: (Long, ReactionAction) -> Unit = { _, _ -> },
    /** Asked for when a 投喂 confirmation opens, so it can say whether this one is free. */
    onLoadFreeChickenLegs: () -> Unit = {},
    onReactionFailureShown: () -> Unit = {},
    onRequestCommentPin: (Long) -> Unit = {},
    onConfirmCommentPin: () -> Unit = {},
    onDismissCommentPin: () -> Unit = {},
    onPinFailureShown: () -> Unit = {},
    onPinMessageShown: () -> Unit = {},
    /** Collects the thread, or takes it out. Whole-thread, so only the opening post offers it. */
    onCollect: () -> Unit = {},
    onCollectFailureShown: () -> Unit = {},
    /** 追踪新回复 / 取消追踪, from the overflow menu. */
    onToggleTrack: () -> Unit = {},
    onTrackMessageShown: () -> Unit = {},
    /**
     * Draws the votes embedded in the body and the comments.
     *
     * Supplied by the navigation layer, which is the only place that can reach [AppContainer] to
     * build a per-vote ViewModel. Defaults to nothing, which is what a preview or a screen test wants.
     */
    voteContent: @Composable (Long) -> Unit = {},
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)? = null,
    /** Hides the bottom toolbar while the editor covers it. */
    replyOpen: Boolean = false,
    replyCovered: Boolean = false,
    /** Hides the floating glass top bar while full-screen reply preview covers the thread. */
    replyPreviewing: Boolean = false,
    /** Body/comment links. Separate from [onOpenBrowser] so our own URLs can stay in the app. */
    onLinkClick: (String) -> Unit = onOpenBrowser,
    /** Opens the tapped author's space. */
    onAuthorClick: (Long) -> Unit = {},
    /**
     * Hands a picture of a floor to the platform's share sheet, answering whether it did. Null — a
     * preview, a test, a platform with no sheet — hides 分享为图片 from the floor panel.
     */
    shareImage: (suspend (ImageBitmap, String?) -> Boolean)? = null,
    lotteryContent: @Composable () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val readingControlsHeight = if (state.hasContent && !replyOpen) bottomBarClearance() else 0.dp
    val rewards = commentRewardsState()
    val pill = rewards?.takeIf { it.showFloatingPill && state.hasContent && !replyOpen }
    val readingClearance = readingControlsHeight + if (pill != null) CommentRewardsHeight else 0.dp
    ReportOverlayBottomClearance(readingClearance)
    val pullToRefreshState = rememberPullToRefreshState()
    var isScrollbarDragging by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var confirmTarget by remember { mutableStateOf<ReactionConfirm?>(null) }

    /** The floor whose 1c panel is open — from its ⋯, or a long press on its card. */
    var floorActions by remember { mutableStateOf<FloorActions?>(null) }
    var titleToCopy by rememberSaveable(state.postId) { mutableStateOf<String?>(null) }
    var showFullBodySelection by rememberSaveable(state.postId) { mutableStateOf(false) }
    val copy = rememberClipboardCopy()
    val bodyCopied = stringResource(Res.string.post_body_copied)
    val snackbarHostState = remember { SnackbarHostState() }

    /** The floor 分享为图片 is drawing, from the panel's tap until the share sheet has it. */
    var shareImageOf by remember { mutableStateOf<PostContent?>(null) }
    var showPageSheet by remember { mutableStateOf(false) }
    var highlightedFloor by remember { mutableStateOf<FloorHighlight?>(null) }
    LaunchedEffect(highlightedFloor) {
        if (highlightedFloor != null) {
            delay(1800)
            highlightedFloor = null
        }
    }
    val density = LocalDensity.current

    // Measure the title's actual bottom so a multiline title only enters the bar after it leaves
    // the viewport. The constant is only the first frame's answer, before placement.
    var collapsedTitleThreshold by remember { mutableIntStateOf(with(density) { 72.dp.roundToPx() }) }
    val showCollapsedTitle by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > collapsedTitleThreshold
        }
    }

    val readingIndex = state.readingIndex ?: remember(
        state.comments,
        state.commentPages,
        state.commentSourcePages,
        state.firstLoadedPage,
        state.body,
        state.showBlockedContent,
        state.nestedReplyMode,
        state.onlyAuthor,
        state.peekedFloors,
        state.collapsedTreeFloors,
    ) { ReadingIndex(state) }
    val latestIndex by rememberUpdatedState(readingIndex)
    val latestState by rememberUpdatedState(state)
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    val latestOnReadingPositionChange by rememberUpdatedState(onReadingPositionChange)
    LaunchedEffect(listState) {
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            val nearEnd = lastVisible >= layout.totalItemsCount - 4
            latestState.comments.size.takeIf { nearEnd && !isScrollbarDragging }
        }.collect { if (it != null) latestOnLoadMore() }
    }

    // Only the refresh action and position recorder need the current page, not the whole screen.
    val visiblePage by remember(listState) {
        derivedStateOf {
            val current = latestState
            val slot = listState.firstVisibleItemIndex - latestIndex.headerItemCount
            val treeRow = latestIndex.treeRows.getOrNull(slot)
            val commentIndex = latestIndex.visibleIndices.getOrNull(slot)
            when {
                slot < 0 -> current.firstLoadedPage

                treeRow != null && treeRow.depth > 0 && treeRow.rootFloor != null -> {
                    val rootSlot = latestIndex.floorPositions[treeRow.rootFloor]
                    val rootIndex = rootSlot?.let { latestIndex.visibleIndices.getOrNull(it) }
                    rootIndex?.let { current.commentPages.getOrNull(it) }
                        ?: commentIndex?.let { current.commentPages.getOrNull(it) }
                        ?: current.firstLoadedPage
                }

                commentIndex != null -> current.commentPages.getOrNull(commentIndex) ?: current.firstLoadedPage

                else -> current.lastLoadedPage
            }
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow {
            val current = latestState
            val index = latestIndex
            val page = visiblePage
            // Opening at the top and immediately leaving must not overwrite a previous position.
            if (!current.hasContent || (page == 1 && !listState.canScrollBackward)) return@snapshotFlow null
            val firstSlot = listState.firstVisibleItemIndex - index.headerItemCount
            val firstCommentIndex = index.visibleIndices.getOrNull(firstSlot)
            val firstFloor = firstCommentIndex?.let { current.comments.getOrNull(it)?.floor }
            val firstFloorPage = firstCommentIndex?.let { current.commentPages.getOrNull(it) } ?: page
            val visibleSlots =
                listState.layoutInfo.visibleItemsInfo.mapNotNull { item ->
                    val slot = item.index - index.headerItemCount
                    slot.takeIf { it in index.visibleIndices.indices }
                }
            val latestFloor = index.loadedFloor
            val reachedEnd =
                current.lastLoadedPage >= current.totalPages &&
                    (!listState.canScrollForward || visibleSlots.lastOrNull() == index.visibleIndices.lastIndex)
            if (reachedEnd && latestFloor > 0) {
                val lastVisibleIndex =
                    visibleSlots
                        .asReversed()
                        .map { index.visibleIndices[it] }
                        .firstOrNull { !current.isCrossPageHotCopy(it) }
                val lastVisiblePage = lastVisibleIndex?.let { current.commentPages.getOrNull(it) }
                val foldedLatestVisible =
                    latestFloor in index.foldedFloors &&
                        index.floorPositions[latestFloor]?.let { it in visibleSlots } == true
                if (foldedLatestVisible || (lastVisiblePage != null && lastVisiblePage > page)) {
                    return@snapshotFlow current.totalPages.coerceAtLeast(1) to "#$latestFloor"
                }
            }
            firstFloorPage to firstFloor
        }.collect { position ->
            if (position != null) latestOnReadingPositionChange(position.first, position.second)
        }
    }

    val latestVisibleAuthorsChange by rememberUpdatedState(onVisibleAuthorsChange)
    val latestReplyOpen by rememberUpdatedState(replyOpen)
    LaunchedEffect(listState) {
        snapshotFlow {
            if (listState.isScrollInProgress || latestReplyOpen) {
                emptySet()
            } else {
                val layout = listState.layoutInfo
                val keys = layout.visibleItemsInfo
                    .filter { it.offset < layout.viewportEndOffset && it.offset + it.size > layout.viewportStartOffset }
                    .map { it.key }.toSet()
                latestState.visibleReplyAuthorUids(keys, latestIndex)
            }
        }.distinctUntilChanged().collectLatest {
            delay(180)
            latestVisibleAuthorsChange(it)
        }
    }
    DisposableEffect(Unit) {
        onDispose { latestVisibleAuthorsChange(emptySet()) }
    }

    var prependAnchor by remember { mutableStateOf<PrependAnchor?>(null) }
    fun capturePrependAnchor(): PrependAnchor? {
        val current = latestState
        val index = latestIndex
        return listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index in index.headerItemCount until index.headerItemCount + index.visibleIndices.size }
            ?.let { item -> PrependAnchor(current.firstLoadedPage, item.key, item.offset) }
    }
    fun loadPrevious() {
        if (isScrollbarDragging) return
        if (!state.hasContent || state.firstLoadedPage <= 1) return
        if (state.isLoading || state.isAppending || state.isPrepending || state.isRefreshingTail) return
        if (prependAnchor != null) return
        // Always anchor the first visible reply before prepending a preceding page. LazyColumn's
        // built-in stable-key search only scans a small window around the previous index, so when
        // page 1 brings in a heavily segmented opening post (dozens or hundreds of header items),
        // relying on implicit key lookup can lose the anchor and jump the viewport into the body.
        prependAnchor = capturePrependAnchor()
        onLoadPrevious()
    }
    // Keep the anchor fresh while the user finishes their swipe or fling during a network prepend,
    // so landing the preceding page never yanks the viewport back to where the gesture began.
    // Skip updates while the header itself is still on screen: enabling `isPrepending` expands
    // CommentsHeader with a loading indicator and temporarily shifts replies downward.
    LaunchedEffect(state.isPrepending, state.firstLoadedPage) {
        if (!state.isPrepending) return@LaunchedEffect
        snapshotFlow {
            if (listState.firstVisibleItemIndex < latestIndex.headerItemCount) null else capturePrependAnchor()
        }.collect { fresh ->
            if (fresh != null && prependAnchor?.page == fresh.page) {
                prependAnchor = fresh
            }
        }
    }
    val shouldLoadPrevious by remember {
        derivedStateOf {
            listState.isScrollInProgress && listState.lastScrolledBackward &&
                listState.firstVisibleItemIndex <= latestIndex.headerItemCount + 1
        }
    }
    LaunchedEffect(shouldLoadPrevious, state.firstLoadedPage, isScrollbarDragging) {
        if (shouldLoadPrevious && !isScrollbarDragging && state.pendingScroll == null && state.error == null) loadPrevious()
    }
    LaunchedEffect(state.firstLoadedPage, state.error) {
        val anchor = prependAnchor ?: return@LaunchedEffect
        if (state.firstLoadedPage < anchor.page) {
            val position = readingIndex.positions[anchor.key]
            if (position != null && state.pendingScroll == null) {
                listState.requestScrollToItem(readingIndex.headerItemCount + position, -anchor.offset)
            }
            prependAnchor = null
        } else if (state.error != null) {
            prependAnchor = null
        }
    }

    /** Target last page while 到最新 is waiting for an unloaded tail page to arrive. */
    var pendingLatestPage by remember { mutableStateOf<Int?>(null) }

    /**
     * 到最新 — the newest floor, which is the foot of the last page rather than its head.
     *
     * Separate from 最后一页 because standing on that page and standing at the end of it are two
     * different places, and on a thread being replied to it is the second one people mean. The page
     * request outlives the fetch: the floors are not here yet when the last page has to be asked for,
     * so the unified scroll effect below lands directly on the newest floor once that page arrives.
     */
    fun goToLatest() {
        val last = state.totalPages.coerceAtLeast(1)
        if (last in state.firstLoadedPage..state.lastLoadedPage) {
            val latestFloor = readingIndex.loadedFloor
            val latestIsFolded = latestFloor in readingIndex.foldedFloors
            if (latestIsFolded && state.nestedReplyMode == NestedReplyMode.TREE && latestFloor > 0) {
                onJumpToFloor("#$latestFloor")
                return
            }
            val targetIndex = state.latestFloorItemIndex(readingIndex)
            val shouldHighlight = latestFloor > 0 && (latestIsFolded || targetIndex != state.lastItemIndex(readingIndex))
            scope.launch {
                if (shouldHighlight) highlightedFloor = FloorHighlight(latestFloor)
                listState.animateScrollToItem(targetIndex)
                latestOnReadingPositionChange(last, latestFloor.takeIf { it > 0 }?.let { "#$it" })
            }
        } else {
            pendingLatestPage = last
            onLoadPage(last)
        }
    }

    /**
     * 点标题看正文 — the way back to the opening post from a read that started past it.
     *
     * A cached opening post is retained for its metadata and actions, but only page 1 displays it.
     * A later-page window always offers the way back, even when that body was cached previously.
     * Loading a thread is not such a window, so the link waits until there is content to navigate.
     */
    val openOriginalPost: (() -> Unit)? =
        if ((state.firstLoadedPage > 1 || state.onlyAuthor) && state.hasContent) ({ onJumpToFloor("#0") }) else null

    // One unified scroll effect for both 到最新 (`pendingLatestPage`) and explicit jumps
    // (`pendingScroll`): a last-page fetch whose ViewModel also emits `PendingScroll(last, null)`
    // lands once on the newest floor and consumes that companion scroll instead of letting a second
    // effect snap back to the top of the last page.
    LaunchedEffect(
        pendingLatestPage,
        state.pendingScroll,
        state.commentPages,
        state.lastLoadedPage,
        state.isLoading,
        state.isAppending,
        state.error,
        state.body != null,
        state.collapsedTreeFloors,
    ) {
        if (state.isLoading) return@LaunchedEffect

        val requestedLatest = pendingLatestPage
        if (requestedLatest != null) {
            val pending = state.pendingScroll
            val supersededByExplicitJump =
                pending != null && (pending.floor != null || pending.page != requestedLatest)
            if (supersededByExplicitJump || state.error != null) {
                pendingLatestPage = null
            } else {
                // An adjacent last-page jump (e.g. page 39 -> 40) loads via append (`isAppending = true`),
                // so wait for the append to publish both the Room rows and its companion `PendingScroll`.
                if (state.isAppending || state.lastLoadedPage < requestedLatest || state.comments.isEmpty()) {
                    return@LaunchedEffect
                }
                val latestFloor = readingIndex.loadedFloor
                if (
                    state.nestedReplyMode == NestedReplyMode.TREE &&
                    latestFloor > 0 &&
                    latestFloor in readingIndex.foldedFloors &&
                    onExpandTreeAncestors != null &&
                    readingIndex.nestedGraph.ancestorFloorsOf(latestFloor).any { it in state.collapsedTreeFloors }
                ) {
                    onExpandTreeAncestors(latestFloor)
                    return@LaunchedEffect
                }
                val targetIndex = state.latestFloorItemIndex(readingIndex)
                listState.scrollToItem(targetIndex)
                if (latestFloor in readingIndex.foldedFloors || targetIndex != state.lastItemIndex(readingIndex)) {
                    if (latestFloor > 0) highlightedFloor = FloorHighlight(latestFloor)
                }
                latestOnReadingPositionChange(requestedLatest, latestFloor.takeIf { it > 0 }?.let { "#$it" })
                pendingLatestPage = null
                if (pending != null && pending.floor == null && pending.page == requestedLatest) {
                    onScrollHandled()
                }
                return@LaunchedEffect
            }
        }

        val target = state.pendingScroll ?: return@LaunchedEffect
        // The fetch has finished but the new comments may not have flowed out of Room yet; wait for
        // the emission that carries them rather than scrolling to a stale end-of-list.
        if (target.page !in state.firstLoadedPage..state.lastLoadedPage) return@LaunchedEffect
        // Holding the page and holding its floors are not the same thing, and page 1 is where they
        // come apart: an empty thread on its very first frame already reports 1..1, so a notification
        // about a floor on page 1 used to be answered against a list with nothing in it — scrolled to
        // the top, marked handled, and gone by the time the floors arrived. Waiting for a comment
        // from that page or later covers the deleted-page case too, where its own never turn up.
        val floor = NodeSeekSite.parseFloorNumber(target.floor)
        val openingPostReady = floor == 0 && state.body != null && !state.onlyAuthor
        if (!openingPostReady && state.commentPages.none { it >= target.page }) return@LaunchedEffect
        val blockingFloor = state.collapsedTreeFloorForPendingScroll(target, readingIndex)
        if (blockingFloor != null && onExpandTreeAncestors != null) {
            onExpandTreeAncestors(blockingFloor)
            return@LaunchedEffect
        }
        // The floor when the site named one and it is on the page; otherwise the page's own start.
        // A floor can be missing from the page it was computed for — it was deleted, or the thread
        // was renumbered under it — and landing on the right page beats not moving at all.
        val index = floor?.let { state.indexAtOrAfterFloor(it, target.page, readingIndex) }
            ?: state.firstIndexOfPage(target.page, readingIndex)
            ?: (readingIndex.headerItemCount + readingIndex.visibleIndices.size - 1).coerceAtLeast(0)
        listState.scrollToItem(index)
        highlightedFloor = floor?.let(::FloorHighlight)
        onScrollHandled()
    }
    /**
     * One mark on one floor, from wherever it was asked for — the floor's own row, or a tile of its
     * 1c panel. Both go through the same gates, so neither can spend what the other would have asked
     * about first.
     */
    val reactTo: (PostContent, ReactionAction) -> Unit = { content, action ->
        val commentId = content.commentId
        when {
            // Same rule as the editor: the account has to exist before the action, not after a
            // rejection that also spent the tap.
            !state.isSignedIn -> onSignIn()

            commentId == null -> Unit

            // 点赞 costs nothing and the site does not confirm it either.
            action == ReactionAction.Upvote -> onReact(commentId, action)

            else -> {
                confirmTarget = ReactionConfirm(content, commentId, action)
                if (action == ReactionAction.ChickenLeg) onLoadFreeChickenLegs()
            }
        }
    }

    val imageActions = rememberImageActionsState()
    ImageActionsSheet(imageActions, snackbarHostState)

    val currentFloor by remember(listState, readingIndex, state.firstLoadedPage, state.onlyAuthor) {
        derivedStateOf {
            val index = listState.layoutInfo.readingCommentIndex(
                readingIndex.headerItemCount,
                readingIndex.visibleIndices.size,
                atEnd = listState.canScrollBackward && !listState.canScrollForward,
            )
            index?.let { readingIndex.floors.getOrNull(it) }
                ?: if (state.firstLoadedPage > 1 || state.onlyAuthor) readingIndex.floors.firstOrNull() ?: 0 else 0
        }
    }
    val readerLoading =
        state.isLoading ||
            state.isAppending ||
            state.isPrepending ||
            state.isRefreshing ||
            state.isRefreshingTail
    val lastFloor = state.readerLastFloor(readingIndex.loadedFloor)
    val readingItemKeys = remember(readingIndex, state.isAppending, state.showReadingEnd) {
        state.readingItemKeys(readingIndex)
    }
    val readingLayoutReady by remember(listState, readingItemKeys) {
        derivedStateOf { listState.layoutInfo.matchesReadingItems(readingItemKeys) }
    }
    // Read floor changes in the controls' own composition scope, independently of the thread list.
    val readingOverlays: @Composable BoxScope.(Dp, Dp) -> Unit = { topInset, bottomInset ->
        val displayedFloor =
            rememberStableReadingFloor(
                currentFloor = currentFloor,
                loading = readerLoading,
                positionReady = state.hasContent && readingLayoutReady &&
                    state.pendingScroll == null && prependAnchor == null && pendingLatestPage == null,
            )
        if (state.hasContent && state.comments.isNotEmpty()) {
            LoadedReadingScrollbar(
                listState = listState,
                itemKeys = readingItemKeys,
                currentFloor = displayedFloor,
                onDraggingChanged = { isScrollbarDragging = it },
                // The list scrolls behind the glass header; this touch target starts below it.
                modifier = Modifier.align(Alignment.CenterEnd).padding(top = topInset, bottom = bottomInset),
            )
        }

        val peek = state.quotePeek
        if (peek != null && !replyOpen) {
            val livePeekContent =
                if (peek.floorNumber == 0) {
                    state.body
                } else {
                    readingIndex.nestedGraph.floorContentByNumber[peek.floorNumber]?.content
                }
            val convoRoot = readingIndex.nestedGraph.rootOf(peek.floorNumber)
            val convoCount = readingIndex.nestedGraph.conversationChildren(convoRoot).size
            QuotePeekOverlay(
                peek = peek,
                liveContent = livePeekContent,
                conversationCount = convoCount,
                postId = state.postId,
                showBlockedContent = state.showBlockedContent,
                onDismiss = onDismissQuotePeek,
                onRetry = onRetryQuotePeek,
                onOpenConversation = { floor -> onOpenConversation(floor, null) },
                onJump = onJumpFromQuotePeek,
                modifier =
                Modifier
                    .align(Alignment.BottomCenter)
                    .readableWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = bottomInset + readingControlsHeight + 8.dp),
            )
        }

        if (state.hasContent && state.conversationSheet == null) {
            CommentRewardsTopToast(
                current = rewards,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset + Spacing.sm, start = Spacing.lg, end = Spacing.lg),
            )
        }
        if (pill != null && peek == null && state.conversationSheet == null) {
            CommentRewardsPill(
                current = pill,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, end = 12.dp, bottom = bottomInset + readingControlsHeight),
            )
        }
        ThreadReadingControls(
            currentFloor = displayedFloor,
            lastFloor = lastFloor,
            onJump = { showPageSheet = true },
            onReply = { onReply(null) },
            visible = state.hasContent && !replyOpen,
            bottomInset = bottomInset,
            returnOrigin = state.returnOrigin,
            onReturnToOrigin = onReturnToOrigin,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    fun jumpToFloor(floor: String) {
        val number = NodeSeekSite.parseFloorNumber(floor) ?: return
        if (state.nestedReplyMode == NestedReplyMode.TREE && number in readingIndex.foldedFloors) {
            onJumpToFloor(floor)
            return
        }
        val index = state.indexOfFloor(number, readingIndex)
        if (index != null) {
            scope.launch {
                listState.animateScrollToItem(index)
                highlightedFloor = FloorHighlight(number)
            }
        } else {
            onJumpToFloor(floor)
        }
    }

    fun handleQuoteRefClick(
        ref: InlineNode.QuoteRef,
        originPage: Int,
        originFloor: String?,
    ) {
        if (!isSamePostQuoteRef(ref, state.postId)) {
            onLinkClick(NodeSeekSite.absoluteUrl(ref.url) ?: ref.url)
            return
        }
        if (onPeekQuote != null) {
            onPeekQuote(ref, originPage, originFloor)
        } else {
            jumpToFloor(ref.floor)
        }
    }

    val pageColor = threadPageColor(state.postReplyStyle)
    val threadBackdrop = rememberLiquidGlassBackdrop(pageColor)

    CompositionLocalProvider(
        LocalLiquidGlassBackdrop provides threadBackdrop,
        LocalPreparedReports provides state.reports,
    ) {
        Scaffold(
            modifier = modifier,
            containerColor = pageColor,
            snackbarHost = {
                PlazaSnackbarHost(
                    snackbarHostState,
                    Modifier.padding(bottom = readingClearance),
                )
            },
            topBar = {
                if (!replyPreviewing) {
                    DetailTopBar(
                        title = state.title,
                        showTitle = showCollapsedTitle,
                        onTitleClick = openOriginalPost,
                        postUrl = postUrl,
                        onBack = onBack,
                        onOpenInBrowser = { onOpenBrowser(postUrl) },
                        onRefresh = { onRefreshPage(visiblePage) },
                        showBackButton = showBackButton,
                        tracked = state.tracked,
                        onToggleTrack = onToggleTrack,
                        onOriginal = { jumpToFloor("#0") }.takeIf { state.hasContent },
                        collected = state.collected,
                        collectPending = state.collectPending,
                        onCollect = { if (state.isSignedIn) onCollect() else onSignIn() },
                        pageColor = pageColor,
                        contentUnderBar = listState.canScrollBackward,
                    )
                }
            },
        ) { padding ->
            // Keep the first row below the bar at rest, while allowing the glass to sample the
            // list as it scrolls underneath.
            val layers = LocalPlazaLayers.current
            val drawsUnderTopBar = nativeControls || layers.backdropGlass
            val topInset = if (drawsUnderTopBar) padding.calculateTopPadding() else 0.dp
            val bottomInset = padding.calculateBottomPadding()
            val viewportPadding = padding.withoutBottom()
            Box(
                Modifier
                    // Draw the list through the home-indicator area, not above an empty page strip.
                    .padding(if (drawsUnderTopBar) viewportPadding.withoutTop() else viewportPadding)
                    .fillMaxSize(),
            ) {
                // First in the Box, though it is never drawn: see [FloorShareCapture].
                val sharing = shareImageOf
                if (sharing != null && shareImage != null) {
                    val generating = stringResource(Res.string.post_share_image_generating)
                    val failed = stringResource(Res.string.post_share_image_failed)
                    val shareLabel = stringResource(Res.string.post_share_image)
                    LaunchedEffect(sharing) { snackbarHostState.showSnackbar(generating, duration = SnackbarDuration.Indefinite) }
                    FloorShareCapture(
                        content = sharing,
                        threadTitle = state.title,
                        postUrl = postUrl,
                        onCaptured = { image ->
                            scope.launch {
                                shareImageOf = null
                                snackbarHostState.currentSnackbarData?.dismiss()
                                val shared = image != null && shareImage(image, shareLabel)
                                if (!shared) snackbarHostState.showSnackbar(failed)
                            }
                        },
                    )
                }
                val error = state.error
                if (state.hasContent && error is SiteError.Cloudflare) {
                    val verify = rememberChallengeAction(error, onVerify, retry = null)
                    SiteErrorSnackbar(
                        error = error,
                        snackbarHostState = snackbarHostState,
                        onShown = {},
                        onVerify = { verify() },
                    )
                }
                val pressHaptics = rememberPlatformHaptics()
                // A thread already on screen stays there through the site's check: one short strip
                // says the page is the cached copy, and offers the web view for the latest.
                val staleBanner = stringResource(Res.string.security_check_stale_banner)
                val viewLatest = stringResource(Res.string.action_view_latest_in_web)
                val securityCheck = state.nestedSecurityCheck ?: (error as? SiteError.SecurityCheck)
                LaunchedEffect(securityCheck, state.hasContent) {
                    if (!state.hasContent || securityCheck == null) return@LaunchedEffect
                    val result = snackbarHostState.showSnackbar(
                        message = staleBanner,
                        actionLabel = viewLatest.takeIf { embeddedWebViewPassesSiteSecurityCheck },
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenBrowser(state.nestedSecurityCheck?.url ?: postUrl)
                }
                when {
                    /*
                     * Only where nothing told us anything about this thread — a notification, a deep
                     * link, a cold start into a restored destination.
                     *
                     * A thread opened from a list does *not* come through here, even while it is still
                     * loading. It goes straight to [ThreadList], which draws what the list already knew
                     * and grey bars for the rest. Sending it here instead would put the loading state
                     * and the thread in two different subtrees, and swapping one for the other disposes
                     * the four shared elements mid-landing and flies them again.
                     */
                    !state.hasContent && state.isLoading && state.preview == null ->
                        Box(Modifier.padding(top = topInset, bottom = bottomInset).readableWidth()) {
                            UnopenedThreadSkeleton()
                        }

                    !state.hasContent && error != null ->
                        Box(Modifier.padding(top = topInset, bottom = bottomInset)) {
                            SiteErrorState(
                                reloadsOnSessionChange = true,
                                error = error,
                                onRetry = onRetry,
                                // A locked thread is fixed by signing in, not by loading it again in a
                                // browser; a challenge is fixed on this thread's own URL. Both are named
                                // rather than folded into [onOpenBrowser] by a `when` here — picking the
                                // recovery per error is SiteErrorState's job, and the copy of that decision
                                // this used to hold is exactly the copy that goes stale.
                                onOpenBrowser = { onOpenBrowser(postUrl) },
                                onVerify = onVerify,
                                readablePageUrl = postUrl,
                                onSignIn = onSignIn,
                                // 等级不足 has no action that clears it, so the way out is the only button —
                                // and this screen, unlike a tab root, always has somewhere to go back to.
                                onBack = onBack.takeIf { showBackButton },
                            )
                        }

                    else ->
                        AdaptivePullToRefreshBox(
                            isRefreshing = state.isRefreshing || state.isPrepending,
                            onRefresh = {
                                pressHaptics.refreshTriggered()
                                if (state.firstLoadedPage > 1) loadPrevious() else onPullRefresh()
                            },
                            modifier = Modifier.liquidGlassBackdropSource(threadBackdrop),
                            state = pullToRefreshState,
                            indicator = {
                                AdaptivePullToRefreshIndicator(
                                    state = pullToRefreshState,
                                    isRefreshing = state.isRefreshing || state.isPrepending,
                                    modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset),
                                )
                            },
                        ) {
                            // The same gesture at the foot of a thread the site has no more pages of:
                            // where auto-append stops, dragging on re-reads the last page and brings in
                            // the floors posted since. Disabled while a next page exists, because there
                            // the drag already means "load it".
                            BottomPullToRefreshBox(
                                isRefreshing = state.isRefreshingTail,
                                onRefresh = onRefreshTail,
                                enabled = state.hasContent && !state.hasNextPage && !state.isAppending && !state.isPrepending,
                                indicatorBottomPadding = readingControlsHeight + bottomInset,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                // Which thread a report on these floors came from, for 测评对比's basket;
                                // each floor adds its own number on top. See [LocalReportOrigin].
                                CompositionLocalProvider(
                                    LocalReportOrigin provides ReportOrigin(state.postId, state.title),
                                    LocalDeferBlockImages provides true,
                                    // 1a: a long press on a picture in any floor opens the sheet above.
                                    LocalImageActions provides imageActions.open,
                                ) {
                                    ThreadList(
                                        state = state,
                                        readingIndex = readingIndex,
                                        listState = listState,
                                        onOpenOriginalPost = openOriginalPost,
                                        onLoadPrevious = ::loadPrevious,
                                        onToggleOnlyAuthor = onToggleOnlyAuthor,
                                        onToggleNestedReplies = onToggleNestedReplies,
                                        onSelectNestedReplyMode = onSelectNestedReplyMode,
                                        onToggleTreeBranchCollapsed = onToggleTreeBranchCollapsed,
                                        onJumpToFloor = ::jumpToFloor,
                                        onRetryAuthor = onRetry,
                                        highlightedFloor = highlightedFloor?.number,
                                        onOpenBrowser = onLinkClick,
                                        onImageClick = onImageClick,
                                        onQuoteRefClick = ::handleQuoteRefClick,
                                        onOpenConversation = onOpenConversation,
                                        onReact = reactTo,
                                        onOpenFloorActions = { floorActions = it },
                                        onSelectFullBody = { showFullBodySelection = true },
                                        onCopyFullBody = {
                                            val text = state.body?.nodes?.copyableText().orEmpty()
                                            if (text.isNotBlank()) copy("post", text, bodyCopied)
                                        },
                                        onReplyToFloor = onReply,
                                        onQuoteFloor = onQuote,
                                        onEditFloor = { target ->
                                            // Same gate as everything else that writes: an expired session is
                                            // discovered before the editor opens, not after a save is refused.
                                            if (state.isSignedIn) onEdit(target) else onSignIn()
                                        },
                                        onAuthorClick = onAuthorClick,
                                        // Same gate as the editor and the marks: the account has to exist before
                                        // the action, not after a rejection that also spent the tap.
                                        onCollect = { if (state.isSignedIn) onCollect() else onSignIn() },
                                        voteContent = voteContent,
                                        stardustContent = stardustContent,
                                        onTitleBottom = { collapsedTitleThreshold = it },
                                        lotteryContent = lotteryContent,
                                        modifier = Modifier.readableWidth(),
                                        topInset = topInset,
                                        bottomPadding = bottomInset + readingClearance + 16.dp,
                                    )
                                }
                            }
                        }
                }

                readingOverlays(topInset, bottomInset)

                // A jump replaces the whole list, so the append spinner at its foot would be pointing at
                // content that is on its way out. This says "a different page is coming" where the reader
                // is already looking — and it is the only feedback between the tap and the new page.
                // A pull-to-refresh is the one load excused: its own indicator is already saying it.
                if ((state.isLoading || state.pendingCommentPin != null) && !state.isRefreshing && state.hasContent) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).padding(top = topInset).describedAsLoading(),
                    )
                }
            }
        }
    }

    confirmTarget?.let { target ->
        ReactionConfirmDialog(
            target = target,
            freeChickenLegs = state.freeChickenLegs,
            onDismiss = { confirmTarget = null },
            onConfirm = {
                confirmTarget = null
                onReact(target.commentId, target.action)
            },
        )
    }

    floorActions?.let { target ->
        // The floor as it is now, not as it was when the panel opened: a mark landing while the
        // panel is up has to turn its tile to 已表态 rather than leave it offering a second spend.
        val live = state.contentWithId(target.content.commentId) ?: target.content
        FloorActionSheet(
            content = live,
            actions = target,
            pending = state.pendingReactionFor(live),
            freeChickenLegs = state.freeChickenLegs,
            onDismiss = { floorActions = null },
            onReact = { action ->
                floorActions = null
                reactTo(live, action)
            },
            onSelectTitle = { titleToCopy = it },
            onShareImage = if (shareImage != null && shareImageOf == null) ({ shareImageOf = live }) else null,
            onPin = if (state.isSignedIn && live.canPin && state.pendingCommentPin == null) {
                { live.commentId?.let(onRequestCommentPin) }
            } else {
                null
            },
        )
    }
    state.pinConfirmation?.let { target ->
        CommentPinDialog(target.pinned, onDismissCommentPin, onConfirmCommentPin)
    }
    titleToCopy?.let { title ->
        val copied = stringResource(Res.string.post_title_copied)
        PostTitleDialog(
            title = title,
            onDismiss = { titleToCopy = null },
            onCopyAll = {
                copy("title", title, copied)
                titleToCopy = null
            },
        )
    }
    if (showFullBodySelection) {
        val fullBodyText = remember(state.body) { state.body?.nodes?.copyableText()?.takeIf { it.isNotBlank() } }
        if (fullBodyText != null) {
            PostBodySelectionDialog(
                bodyText = fullBodyText,
                onDismiss = { showFullBodySelection = false },
                onCopyAll = {
                    copy("post", fullBodyText, bodyCopied)
                    showFullBodySelection = false
                },
            )
        } else {
            showFullBodySelection = false
        }
    }
    // The 投喂 tile says whether today's feed is free, which only the site knows. Asked for as the
    // panel opens — the same once-per-thread request the confirmation makes — and only for an
    // account that could spend one.
    val actionsOpen = floorActions != null
    LaunchedEffect(actionsOpen) {
        if (actionsOpen && state.isSignedIn) onLoadFreeChickenLegs()
    }

    // The site's own sentence is the whole value here — "鸡腿不足", "已经进行过加鸡腿操作" — so it is
    // shown verbatim, and our wording only stands in for the failures that never reached the site.
    //
    // A wall is the exception, and the reason this goes through [SiteErrorSnackbar]: Cloudflare and
    // a signed-out account send no sentence and are not cleared by pressing again, so they get the
    // control that does clear them. No 重试 — a mark is spent on one floor, and this far from the
    // tap there is nothing left to name.
    val failure = state.reactionFailure
    SiteErrorSnackbar(
        error = failure?.error,
        snackbarHostState = snackbarHostState,
        onShown = onReactionFailureShown,
        detail = failure?.detail,
        onVerify = onVerify,
        onSignIn = onSignIn,
    )

    // Same treatment for the star, kept separate so a refused collection and a refused mark cannot
    // clear each other's message.
    val collectFailure = state.collectFailure
    SiteErrorSnackbar(
        error = collectFailure?.error,
        snackbarHostState = snackbarHostState,
        onShown = onCollectFailureShown,
        detail = collectFailure?.detail,
        onVerify = onVerify,
        onSignIn = onSignIn,
        onRetry = onCollect,
    )

    val pinFailure = state.pinFailure
    SiteErrorSnackbar(
        error = pinFailure?.error,
        snackbarHostState = snackbarHostState,
        onShown = onPinFailureShown,
        detail = pinFailure?.detail,
        onVerify = onVerify,
        onSignIn = onSignIn,
    )
    val pinnedMessage = stringResource(Res.string.post_pin_success)
    val unpinnedMessage = stringResource(Res.string.post_unpin_success)
    LaunchedEffect(state.pinMessage) {
        val pinned = state.pinMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(if (pinned) pinnedMessage else unpinnedMessage)
        onPinMessageShown()
    }

    // Shown, then consumed — the order `SiteErrorSnackbar` uses, so clearing the message cannot
    // cancel the effect that is showing it.
    val trackTracked = stringResource(Res.string.post_tracked)
    val trackFull = stringResource(Res.string.post_track_full)
    LaunchedEffect(state.trackMessage) {
        val message = state.trackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(if (message == TrackMessage.TRACKED) trackTracked else trackFull)
        onTrackMessageShown()
    }

    state.conversationSheet?.let { sheet ->
        val graph = readingIndex.nestedGraph
        val effectiveRoot = graph.rootOf(sheet.rootFloor)
        val effectiveSheet =
            if (effectiveRoot != sheet.rootFloor) {
                sheet.copy(
                    rootFloor = effectiveRoot,
                    highlightFloor = sheet.highlightFloor ?: sheet.rootFloor,
                )
            } else {
                sheet
            }
        val rootEntry = graph.floorContentByNumber[effectiveSheet.rootFloor]
        val rootContent = rootEntry?.content
        val rootSourcePage = rootEntry?.page ?: NodeSeekSite.pageOfFloor(effectiveSheet.rootFloor)
        val children = graph.conversationChildren(effectiveSheet.rootFloor)
        val replyToFloor = { target: PostContent ->
            if (!state.isSignedIn) onCloseConversation()
            onReply(target.toFloorReference())
        }
        ConversationThreadSheet(
            sheet = effectiveSheet,
            covered = replyPreviewing || replyCovered,
            rootContent = rootContent,
            rootSourcePage = rootSourcePage,
            children = children,
            loadedPageCount = readingIndex.threadLoadedPageCount,
            totalPages = readingIndex.threadTotalPages,
            showBlockedContent = state.showBlockedContent,
            pendingReactionFor = state::pendingReactionFor,
            onDismiss = onCloseConversation,
            onRetryRoot = { onOpenConversation(effectiveSheet.rootFloor, effectiveSheet.highlightFloor) },
            onScanAllPages = onScanConversationPages,
            onOpenBrowser = onLinkClick,
            onImageClick = onImageClick,
            onQuoteRefClick = { ref, originPage, originFloor ->
                onCloseConversation()
                handleQuoteRefClick(ref, originPage, originFloor)
            },
            onJumpToFloor = { targetFloor ->
                val originPage = state.originPageOfFloor(currentFloor, visiblePage)
                onJumpFromConversation(targetFloor, originPage, "#$currentFloor")
            },
            onAuthorClick = { uid ->
                onCloseConversation()
                onAuthorClick(uid)
            },
            onReact = reactTo,
            onReplyToFloor = replyToFloor,
            onEditFloor = { target, page ->
                onCloseConversation()
                val id = target.commentId ?: return@ConversationThreadSheet
                if (state.isSignedIn) {
                    onEdit(PostEditTarget(state.postId, id, page, isOpeningPost = false))
                } else {
                    onSignIn()
                }
            },
            onOpenFloorActions = { target, page ->
                val edit = target.commentId
                    ?.takeIf { target.isMine }
                    ?.let { id ->
                        {
                            onCloseConversation()
                            if (state.isSignedIn) {
                                onEdit(PostEditTarget(state.postId, id, page, isOpeningPost = false))
                            } else {
                                onSignIn()
                            }
                        }
                    }
                val reply = { replyToFloor(target) }.takeIf { edit == null }
                val quote = {
                    if (!state.isSignedIn) onCloseConversation()
                    target.toFloorReference()?.let(onQuote) ?: Unit
                }
                floorActions = FloorActions(target, reply, quote, edit)
            },
            voteContent = voteContent,
            stardustContent = stardustContent,
        )
    }

    if (showPageSheet) {
        ThreadFloorJumpSheet(
            currentFloor = currentFloor,
            maxFloor = maxOf(lastFloor ?: 0, state.totalPages * NodeSeekSite.COMMENTS_PER_PAGE),
            onDismiss = { showPageSheet = false },
            onGo = { floor ->
                showPageSheet = false
                jumpToFloor("#$floor")
            },
            onOriginal = {
                showPageSheet = false
                jumpToFloor("#0")
            },
            onLatest = {
                showPageSheet = false
                goToLatest()
            },
            onResume = state.resumePosition?.takeUnless { state.onlyAuthor }?.let {
                {
                    showPageSheet = false
                    onResumeReading()
                }
            },
        )
    }
}

/** The official layout has no page inset behind its card; the two 1.3.4 layouts each pick their own. */
@Composable
private fun threadPageColor(style: PostReplyStyle = PostReplyStyle.CARDS): Color {
    val layers = LocalPlazaLayers.current
    if (style == PostReplyStyle.ORIGINAL) return layers.page
    if (style == PostReplyStyle.FLAT) return layers.card
    return if (layers.page == layers.card && layers.cardBorder == null) layers.inset else layers.page
}

/** A new landing restarts the highlight timer even when the same floor is tapped twice. */
private class FloorHighlight(val number: Int)

@Composable
private fun floorBackground(highlighted: Boolean, resting: Color): Color {
    val scheme = MaterialTheme.colorScheme
    val darkTheme = LocalPlazaDarkTheme.current
    val einkMode = LocalEinkMode.current
    val motionScheme = MaterialTheme.motionScheme
    val target =
        if (highlighted) {
            floorHighlightContainerColor(resting, scheme.primary, darkTheme, einkMode)
        } else {
            resting
        }
    if (einkMode) return target
    return animateColorAsState(
        targetValue = target,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "floorHighlight",
    ).value
}

/**
 * Subtle accent tint for a jumped-to floor.
 *
 * Replacing the floor surface with `primaryContainer` broke contrast on monochrome dark schemes
 * (where `primaryContainer` is a bright light grey while meta text stays `onSurfaceVariant`) and
 * flashed harshly on coloured themes. Blending a low share of `primary` into the existing surface
 * preserves `onSurface` and `onSurfaceVariant` readability in every palette; e-ink stays on paper
 * and relies on the crisp outline / leading accent bar instead of a dithered wash.
 */
internal fun floorHighlightContainerColor(
    baseColor: Color,
    primary: Color,
    darkTheme: Boolean,
    einkMode: Boolean,
): Color =
    if (einkMode) {
        baseColor
    } else {
        lerp(baseColor, primary, floorHighlightTintFraction(darkTheme))
    }

internal fun floorHighlightTintFraction(darkTheme: Boolean): Float = if (darkTheme) 0.12f else 0.10f

internal fun floorHighlightAccentAlpha(
    darkTheme: Boolean,
    einkMode: Boolean,
): Float =
    when {
        einkMode -> 1f
        darkTheme -> 0.42f
        else -> 0.35f
    }

internal fun Modifier.drawLeadingFloorAccent(color: Color): Modifier =
    drawWithContent {
        drawContent()
        val barWidth = 3.dp.toPx()
        val left = if (layoutDirection == LayoutDirection.Rtl) size.width - barWidth else 0f
        drawRect(color = color, topLeft = Offset(left, 0f), size = Size(barWidth, size.height))
    }

/**
 * The container one reply sits in for the two layouts added in 1.3.4 — 通栏's full-width row, or
 * 轻卡片's symmetric 16dp card. 原版 does not use this: its floors run flat with the avatar beside
 * the whole reply, so [OriginalCommentRow] draws its own row and hairline.
 *
 * In [NestedReplyMode.TREE], [treeStart] and [treeEnd] fuse all visible nodes of one root tree
 * into a single continuous rounded card when [cards] is true.
 */
@Composable
private fun ReplySurface(
    cards: Boolean,
    highlighted: Boolean,
    treeStart: Boolean = true,
    treeEnd: Boolean = true,
    content: @Composable () -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val darkTheme = LocalPlazaDarkTheme.current
    val einkMode = LocalEinkMode.current
    val motionScheme = MaterialTheme.motionScheme
    val containerColor by animateColorAsState(
        targetValue =
        if (highlighted) {
            floorHighlightContainerColor(layers.card, scheme.primary, darkTheme, einkMode)
        } else {
            layers.card
        },
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "floorHighlightContainer",
    )
    val accentAlpha by animateFloatAsState(
        targetValue = if (highlighted) floorHighlightAccentAlpha(darkTheme, einkMode) else 0f,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "floorHighlightAccent",
    )
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val cardGutter = if (compact) LayerPageGutter else 12.dp
    val accentColor = scheme.primary
    val standaloneCard = cards && treeStart && treeEnd
    val shape =
        when {
            !cards -> RectangleShape

            treeStart && treeEnd -> RoundedCornerShape(16.dp)

            else ->
                RoundedCornerShape(
                    topStart = if (treeStart) 16.dp else 0.dp,
                    topEnd = if (treeStart) 16.dp else 0.dp,
                    bottomEnd = if (treeEnd) 16.dp else 0.dp,
                    bottomStart = if (treeEnd) 16.dp else 0.dp,
                )
        }
    Surface(
        modifier =
        Modifier
            .padding(
                start = if (cards) cardGutter else 0.dp,
                end = if (cards) cardGutter else 0.dp,
                bottom = if (cards && treeEnd) (if (compact) LayerCardGap else 9.dp) else 0.dp,
            ).fillMaxWidth()
            .then(
                if (!standaloneCard && accentAlpha > 0.01f) {
                    Modifier.drawLeadingFloorAccent(accentColor.copy(alpha = accentAlpha))
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = containerColor,
        contentColor = scheme.onSurface,
        border = if (standaloneCard && accentAlpha > 0.01f) BorderStroke(1.dp, accentColor.copy(alpha = accentAlpha)) else null,
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopBar(
    title: String,
    showTitle: Boolean,
    /** Jumps to the opening post, for the reads that start on a page without one. Null when there is nothing to jump to. */
    onTitleClick: (() -> Unit)?,
    postUrl: String,
    onBack: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onRefresh: () -> Unit,
    showBackButton: Boolean,
    /** Null hides 追踪新回复: this build has nowhere to keep the list. */
    tracked: Boolean? = null,
    onToggleTrack: () -> Unit = {},
    onOriginal: (() -> Unit)?,
    collected: Boolean?,
    collectPending: Boolean,
    onCollect: () -> Unit,
    pageColor: Color,
    /** Whether the thread has scrolled under the bar: UIKit's bars stay clear at the scroll edge. */
    contentUnderBar: Boolean = true,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val shareText = rememberShareText()
    val copy = rememberClipboardCopy()
    val openOriginalPostLabel = stringResource(Res.string.post_open_original)
    val linkCopied = stringResource(Res.string.post_link_copied)
    val shareLabel = stringResource(Res.string.action_share)
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val backdrop = LocalLiquidGlassBackdrop.current

    val nativeMenu = buildList {
        onOriginal?.let {
            add(GlassMenuAction(openOriginalPostLabel, it, symbol = "arrow.up.to.line", icon = PlazaIcons.VerticalAlignTop))
        }
        collected?.let { saved ->
            add(
                GlassMenuAction(
                    label = stringResource(if (saved) Res.string.post_collected_action else Res.string.post_collect_action),
                    onClick = onCollect,
                    symbol = if (saved) "bookmark.fill" else "bookmark",
                    icon = if (saved) PlazaIcons.Bookmark else PlazaIcons.BookmarkBorder,
                    enabled = !collectPending,
                ),
            )
        }
        // The menu twin of pull-to-refresh, for the reader who is thirty floors down and
        // not about to scroll back up to pull.
        add(
            GlassMenuAction(stringResource(Res.string.action_refresh), onRefresh, symbol = "arrow.clockwise", icon = Icons.Default.Refresh),
        )
        add(
            GlassMenuAction(
                stringResource(Res.string.action_copy_link),
                { copy("post", postUrl, linkCopied) },
                symbol = "link",
                icon = PlazaIcons.Link,
            ),
        )
        add(
            GlassMenuAction(
                shareLabel,
                { shareText("$title\n$postUrl", shareLabel) },
                symbol = "square.and.arrow.up",
                icon = Icons.Default.Share,
            ),
        )
        tracked?.let { on ->
            add(
                GlassMenuAction(
                    label = stringResource(Res.string.post_track_thread),
                    onClick = onToggleTrack,
                    symbol = "bell",
                    icon = Icons.Outlined.Notifications,
                    selected = on,
                ),
            )
        }
    }
    ReadableTopBar { barInsets ->
        // One blur from the top of the screen down: the status bar is part of the bar's background,
        // not a solid strip above it. The buttons and title stay inside the insets.
        val statusBarHeight = with(LocalDensity.current) { barInsets.getTop(this).toDp() }
        AdaptiveGlassTopBar(
            title = title.takeIf { showTitle }.orEmpty(),
            titleAction = onTitleClick?.takeIf { showTitle }?.let { GlassAction(openOriginalPostLabel, it) },
            back = if (showBackButton) GlassAction(stringResource(Res.string.action_back), onBack, symbol = "chevron.backward") else null,
            actions = listOf(
                GlassAction(stringResource(Res.string.action_open_in_browser), onOpenInBrowser, symbol = "safari"),
                GlassAction(stringResource(Res.string.action_more), {}, symbol = "ellipsis", menu = nativeMenu),
            ),
            modifier = Modifier.fillMaxWidth().height(statusBarHeight + TopBarHeight),
            blurBackground = contentUnderBar,
            scrollEdgeColor = pageColor,
            barInsets = barInsets,
        ) {
            val topScrimAlpha by animateFloatAsState(
                targetValue = if (showTitle) 1f else 0f,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "detailTopBarScrim",
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .glassFloatingTopBarScrim(
                        layers = layers,
                        darkTheme = darkTheme,
                        backdrop = backdrop,
                        baseColor = pageColor,
                        scrimAlpha = topScrimAlpha,
                    ),
            ) {
                TopAppBar(
                    windowInsets = barInsets,
                    title = {
                        // Clickable only while the bar is actually showing the title: the collapsed bar is where
                        // a reader deep in someone else's page 7 meets the title at all, and an invisible tap
                        // target over an empty bar is worse than no affordance.
                        val jump = onTitleClick?.takeIf { showTitle }
                        Text(
                            text = if (showTitle) title else "",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                            if (jump != null) {
                                Modifier.clickable(onClick = jump).semantics {
                                    contentDescription = openOriginalPostLabel
                                }
                            } else {
                                Modifier
                            },
                        )
                    },
                    navigationIcon = {
                        if (showBackButton) {
                            IconButton(
                                onClick = onBack,
                                modifier =
                                if (layers.backdropGlass) {
                                    Modifier
                                        .padding(start = 6.dp)
                                        .minimumInteractiveComponentSize()
                                        .size(40.dp)
                                        .liquidGlassInteractive(CircleShape)
                                        .glassChromeSurface(
                                            layers = layers,
                                            darkTheme = darkTheme,
                                            shape = CircleShape,
                                            elevated = true,
                                            backdrop = backdrop,
                                        )
                                } else {
                                    Modifier
                                },
                            ) {
                                PlazaIcon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(Res.string.action_back),
                                    modifier = Modifier.size(TopBarIconSize),
                                )
                            }
                        }
                    },
                    actions = {
                        Box(
                            modifier =
                            if (layers.backdropGlass) {
                                Modifier.padding(end = 6.dp).liquidGlassInteractive(FloatingCapsuleShape)
                            } else {
                                Modifier
                            },
                        ) {
                            if (layers.backdropGlass) {
                                // Paint a 40dp capsule behind separate 48dp Material buttons. The
                                // smaller visual no longer constrains or overlaps their touch slots.
                                Box(
                                    Modifier.matchParentSize().padding(vertical = 4.dp).glassChromeSurface(
                                        layers = layers,
                                        darkTheme = darkTheme,
                                        shape = FloatingCapsuleShape,
                                        elevated = true,
                                        backdrop = backdrop,
                                    ),
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val actionIconTint =
                                    if (layers.backdropGlass) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                IconButton(
                                    onClick = onOpenInBrowser,
                                    modifier = if (layers.backdropGlass) Modifier.size(48.dp) else Modifier,
                                ) {
                                    PlazaIcon(
                                        PlazaIcons.OpenInNew,
                                        contentDescription = stringResource(Res.string.action_open_in_browser),
                                        tint = actionIconTint,
                                        modifier = Modifier.size(TopBarIconSize),
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { menuOpen = true },
                                        modifier = if (layers.backdropGlass) Modifier.size(48.dp) else Modifier,
                                    ) {
                                        PlazaIcon(
                                            Icons.Default.MoreVert,
                                            contentDescription = stringResource(Res.string.action_more),
                                            tint = actionIconTint,
                                            modifier = Modifier.size(TopBarIconSize),
                                        )
                                    }
                                    GlassDropdownMenu(
                                        expanded = menuOpen,
                                        onDismissRequest = { menuOpen = false },
                                        actions = nativeMenu,
                                    )
                                }
                            }
                        }
                    },
                    // Under frostedGlass, the outer Box draws a full-width frosted matte backdrop across the
                    // status bar and toolbar strip, while the left/right circular action buttons float on top.
                    colors =
                    TopAppBarDefaults.topAppBarColors(
                        containerColor = if (layers.backdropGlass) Color.Transparent else pageColor,
                        scrolledContainerColor = if (layers.backdropGlass) Color.Transparent else pageColor,
                    ),
                    // A step under Material's 64dp, as 2b draws it: the bar holds three icons and, once the title
                    // has scrolled away, one line of it. The buttons keep their 48dp targets.
                    expandedHeight = TopBarHeight,
                )
            }
        }
    }
}

private val TopBarHeight = 48.dp

private val TopBarIconSize = 20.dp

/**
 * The thread as one scroll.
 *
 * The site's pages join one continuous scroll in both directions. The footer carries page numbers,
 * keeping page boundaries out of the reply text and the opening post on its own first page.
 *
 * Title and tags form the thread header; the opening post and replies follow as full-width floors.
 * Keep the header and opening post in one lazy item so page and floor indices stay stable.
 */
@Composable
private fun ThreadList(
    state: PostDetailUiState,
    readingIndex: ReadingIndex,
    listState: LazyListState,
    /** See [PostDetailScreen]'s own — null when the opening post is already in the list. */
    onOpenOriginalPost: (() -> Unit)?,
    onLoadPrevious: () -> Unit,
    onToggleOnlyAuthor: () -> Unit,
    onToggleNestedReplies: (() -> Unit)?,
    onSelectNestedReplyMode: ((NestedReplyMode) -> Unit)?,
    onToggleTreeBranchCollapsed: (Int) -> Unit,
    onJumpToFloor: (String) -> Unit,
    onRetryAuthor: () -> Unit,
    highlightedFloor: Int?,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef, Int, String?) -> Unit,
    onOpenConversation: (Int, Int?) -> Unit,
    onReact: (PostContent, ReactionAction) -> Unit,
    /** Opens a floor's 1c panel — the marks and actions its own row has no room for. */
    onOpenFloorActions: (FloorActions) -> Unit,
    /** Opens the full-body selection dialog for segmented long opening posts. */
    onSelectFullBody: () -> Unit,
    /** Copies the full opening post text from a segmented slice's selection toolbar. */
    onCopyFullBody: () -> Unit,
    onReplyToFloor: (FloorReference?) -> Unit,
    onQuoteFloor: (FloorReference) -> Unit,
    onEditFloor: (PostEditTarget) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onCollect: () -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    /** Where the title ends inside the opening item, in px — see its use in [PostDetailScreen]. */
    onTitleBottom: (Int) -> Unit,
    lotteryContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    topInset: Dp = 0.dp,
    bottomPadding: Dp,
) {
    val original = state.postReplyStyle == PostReplyStyle.ORIGINAL
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val openingReference = remember(state.body) { state.body?.takeUnless { it.isMine }?.toFloorReference() }
    val isSegmentedOpening = readingIndex.openingSegments.size > 1
    val openingHasCopyableText = remember(isSegmentedOpening, state.body) {
        isSegmentedOpening && state.body?.nodes?.hasCopyableText() == true
    }
    val selectFullBodyLabel = stringResource(Res.string.post_select_full_body)
    val copyFullBodyLabel = stringResource(Res.string.post_copy_full_body)
    // Only segmented opening posts lose cross-slice selection; short single-item posts keep the
    // platform's native Select all untouched.
    val openingFullSelection = remember(
        openingHasCopyableText,
        selectFullBodyLabel,
        copyFullBodyLabel,
        onSelectFullBody,
        onCopyFullBody,
    ) {
        if (openingHasCopyableText) {
            FullTextSelectionActions(
                selectFullLabel = selectFullBodyLabel,
                copyFullLabel = copyFullBodyLabel,
                onSelectFull = onSelectFullBody,
                onCopyFull = onCopyFullBody,
            )
        } else {
            null
        }
    }
    LazyColumn(
        // No bounce under pull-to-refresh, at either end of the thread; see the feed's list in
        // `PostListScreen`.
        overscrollEffect = null,
        flingBehavior = rememberReadingFlingBehavior(),
        state = listState,
        contentPadding =
        if (original) {
            // The official page's own 8dp gutter; each floor adds its 10dp inset inside it.
            PaddingValues(start = LayerPageGutter, end = LayerPageGutter, top = topInset + Spacing.xs, bottom = bottomPadding)
        } else {
            PaddingValues(top = topInset + if (compact) Spacing.xs else Spacing.sm, bottom = bottomPadding)
        },
        modifier = modifier.fillMaxHeight(),
    ) {
        /*
         * Present whether or not the thread has arrived — which is the whole reason the first
         * segment (`key = "body"`) is never guarded on `state.body != null`.
         *
         * The title, the avatar and the author's name inside it are shared elements, still settling
         * out of their flight from a feed row while the thread is on its way. A guard here would
         * dispose them the instant the body landed and compose fresh ones in a new subtree; the
         * shared-element machinery reads that as a *second* transition and flies them again, from
         * wherever the new node happened to be measured first. Only overflow slices of unusually
         * long opening posts receive additional keys (`body:1`, `body:2`, …) so `LazyColumn`
         * virtualizes them cleanly.
         */
        itemsIndexed(
            items = readingIndex.openingSegments,
            key = { _, segment -> segment.key },
            contentType = { _, segment -> if (segment.isFirst) "body" else "body-segment" },
        ) { _, segment ->
            val body = state.body
            val showOpeningPost = state.firstLoadedPage == 1 && !state.onlyAuthor
            // The opening post is always on page 1, wherever the reader currently is.
            val onEdit = body?.commentId
                ?.takeIf { body.isMine }
                ?.let { id ->
                    {
                        onEditFloor(
                            PostEditTarget(
                                postId = state.postId,
                                commentId = id,
                                page = 1,
                                isOpeningPost = true,
                            ),
                        )
                    }
                }
            val onReply = openingReference?.let { target ->
                { onReplyToFloor(target) }
            }
            val onMore = body?.let {
                {
                    onOpenFloorActions(
                        FloorActions(
                            it,
                            onReply = onReply,
                            onQuote = null,
                            onEdit = onEdit,
                            postTitle = state.title,
                            onSelectBody = onSelectFullBody.takeIf { openingFullSelection != null },
                        ),
                    )
                }
            }
            if (original) {
                OriginalOpeningPost(
                    segment = segment,
                    fullTextSelection = openingFullSelection,
                    title = state.title,
                    isAwarded = state.isAwarded,
                    onOpenOriginalPost = onOpenOriginalPost,
                    body = body,
                    preview = state.preview,
                    postId = state.postId,
                    authorLevel = state.authorLevel,
                    authorJoinedDays = state.authorJoinedDays,
                    showAuthorAccountInfo = state.showAuthorAccountInfo,
                    showBlockedContent = state.showBlockedContent,
                    onOpenBrowser = onOpenBrowser,
                    onImageClick = onImageClick,
                    onQuoteRefClick = { ref -> onQuoteRefClick(ref, 1, body?.floor ?: "#0") },
                    pendingReaction = body?.let { state.pendingReactionFor(it) },
                    onReact = { action -> body?.let { onReact(it, action) } },
                    onAuthorClick = onAuthorClick,
                    onReply = onReply,
                    onMore = onMore,
                    collected = state.collected,
                    collectionCount = state.collectionCount,
                    collectPending = state.collectPending,
                    onCollect = onCollect,
                    voteContent = voteContent,
                    stardustContent = stardustContent,
                    onTitleBottom = onTitleBottom,
                    showOpeningPost = showOpeningPost,
                    highlighted = showOpeningPost && highlightedFloor == 0,
                )
            } else {
                ThreadOpeningPost(
                    segment = segment,
                    fullTextSelection = openingFullSelection,
                    title = state.title,
                    isAwarded = state.isAwarded,
                    onOpenOriginalPost = onOpenOriginalPost,
                    body = body,
                    preview = state.preview,
                    postId = state.postId,
                    authorLevel = state.authorLevel,
                    authorJoinedDays = state.authorJoinedDays,
                    showAuthorAccountInfo = state.showAuthorAccountInfo,
                    replyStyle = state.postReplyStyle,
                    showBlockedContent = state.showBlockedContent,
                    onOpenBrowser = onOpenBrowser,
                    onImageClick = onImageClick,
                    onQuoteRefClick = { ref -> onQuoteRefClick(ref, 1, body?.floor ?: "#0") },
                    pendingReaction = body?.let { state.pendingReactionFor(it) },
                    onReact = { action -> body?.let { onReact(it, action) } },
                    onAuthorClick = onAuthorClick,
                    onReply = onReply,
                    onMore = onMore,
                    collected = state.collected,
                    collectionCount = state.collectionCount,
                    collectPending = state.collectPending,
                    onCollect = onCollect,
                    voteContent = voteContent,
                    stardustContent = stardustContent,
                    onTitleBottom = onTitleBottom,
                    showOpeningPost = showOpeningPost,
                    highlighted = showOpeningPost && highlightedFloor == 0,
                )
            }
            if (showOpeningPost && segment.isLast) lotteryContent()
            if (state.postReplyStyle == PostReplyStyle.FLAT && segment.isLast) {
                Spacer(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainer))
            }
        }

        if (state.hasContent) {
            item(key = "comments-header", contentType = "comments-header") {
                CommentsHeader(
                    state = state,
                    onLoadPrevious = onLoadPrevious,
                    onToggleOnlyAuthor = onToggleOnlyAuthor,
                    onToggleNestedReplies = onToggleNestedReplies,
                    onSelectNestedReplyMode = onSelectNestedReplyMode,
                    onRetryAuthor = onRetryAuthor,
                    original = original,
                )
            }
        } else {
            // "共 0 条回复" would be a claim, and nobody has counted yet.
            item(key = "comments-skeleton", contentType = "comments-skeleton") { CommentSkeletons() }
        }

        val visibleIndices = readingIndex.visibleIndices
        val treeRows = readingIndex.treeRows
        itemsIndexed(
            items = visibleIndices,
            key = { slot, _ -> readingIndex.keys[slot] },
            // A type of its own, apart from the opening post above: the list averages how long an
            // item takes per type to decide whether a prefetch fits the frame, and a long first
            // floor counted as a reply would make every reply look too slow to prefetch.
            contentType = { slot, index ->
                val comment = state.comments[index]
                val blocked = comment.isBlocked && !state.showBlockedContent
                when {
                    slot in treeRows.indices -> if (blocked) "tree-blocked" else "tree-comment"
                    blocked -> "blocked"
                    else -> "comment"
                }
            },
        ) { slot, index ->
            val comment = state.comments[index]
            val treeRow = treeRows.getOrNull(slot)
            // The site page this floor came from, which is the only page whose `__config__` carries
            // its Markdown. Read from the index rather than derived from the floor number: the list
            // is one scroll over several pages, and the two disagree as soon as a floor above has
            // been deleted.
            val onEdit = comment.commentId
                ?.takeIf { comment.isMine }
                ?.let { id ->
                    {
                        onEditFloor(
                            PostEditTarget(
                                postId = state.postId,
                                commentId = id,
                                page = state.commentSourcePages.getOrNull(index) ?: state.commentPages.getOrNull(index) ?: state.lastLoadedPage,
                                isOpeningPost = false,
                            ),
                        )
                    }
                }
            // 回复 gives way to 编辑 on this account's own floor, which is what the site does.
            val onReply = { onReplyToFloor(comment.toFloorReference()) }.takeIf { onEdit == null }
            val onQuote = { comment.toFloorReference()?.let(onQuoteFloor) ?: Unit }
            val floorNumber = NodeSeekSite.parseFloorNumber(comment.floor)
            val isHotCopy = state.isCrossPageHotCopy(index)
            val nestedChildren =
                if (treeRow == null && state.nestedReplyMode != NestedReplyMode.OFF && !state.onlyAuthor && floorNumber != null && !isHotCopy) {
                    readingIndex.nestedGraph.inlinePodChildren(floorNumber)
                } else {
                    emptyList()
                }
            val inlineParentFloor =
                if (state.nestedReplyMode == NestedReplyMode.INLINE && !state.onlyAuthor) {
                    readingIndex.nestedGraph.inlineParentBadgeFloor(index)
                } else {
                    null
                }
            val hasUnscannedPages = readingIndex.threadLoadedPageCount < readingIndex.threadTotalPages
            val openFloorActions: () -> Unit = {
                val viewConversation =
                    floorNumber
                        ?.takeUnless { isHotCopy }
                        ?.let { floor ->
                            val graph = readingIndex.nestedGraph
                            val root = graph.rootOf(floor)
                            if (
                                graph.conversationChildren(root).isNotEmpty() ||
                                inlineParentFloor != null ||
                                hasUnscannedPages
                            ) {
                                { onOpenConversation(root, floor.takeIf { it != root }) }
                            } else {
                                null
                            }
                        }
                onOpenFloorActions(FloorActions(comment, onReply, onQuote, onEdit, onViewConversation = viewConversation))
            }
            // Inside this floor's own item rather than an item of its own, so every index helper
            // below that mirrors the list's order stays one comment, one row.
            if (state.startsNewReplies(slot, readingIndex)) NewRepliesDivider()
            val highlighted = highlightedFloor != null && state.matchesFloor(index, highlightedFloor)
            val rowOriginPage =
                state.commentSourcePages.getOrNull(index)
                    ?: state.commentPages.getOrNull(index)
                    ?: floorNumber?.let(NodeSeekSite::pageOfFloor)
                    ?: state.firstLoadedPage
            val rowQuoteClick: (InlineNode.QuoteRef) -> Unit = { ref -> onQuoteRefClick(ref, rowOriginPage, comment.floor) }
            if (treeRow != null) {
                val isCards = state.postReplyStyle == PostReplyStyle.CARDS
                val showTreeDivider = !isCards && treeRow.isTreeEnd && slot < visibleIndices.lastIndex
                val treeContent: @Composable () -> Unit = {
                    TreeCommentItem(
                        comment = comment,
                        row = treeRow,
                        authorInfo = comment.authorUid?.let(state.replyAuthors::get),
                        showAuthorAccountInfo = state.showAuthorAccountInfo,
                        showBlockedContent = state.showBlockedContent,
                        highlighted = highlighted,
                        spreadActions = state.replyActionsSpread,
                        postId = state.postId,
                        original = original,
                        cards = isCards,
                        showDivider = showTreeDivider,
                        hasUnscannedPages = hasUnscannedPages,
                        pendingReaction = state.pendingReactionFor(comment),
                        onReact = { action -> onReact(comment, action) },
                        onReply = onReply,
                        onEdit = onEdit,
                        onMore = openFloorActions,
                        onAuthorClick = onAuthorClick,
                        onOpenBrowser = onOpenBrowser,
                        onImageClick = onImageClick,
                        onQuoteRefClick = rowQuoteClick,
                        onJumpToFloor = onJumpToFloor,
                        onToggleCollapse = onToggleTreeBranchCollapsed,
                        onOpenConversation = onOpenConversation,
                        voteContent = voteContent,
                        stardustContent = stardustContent,
                    )
                }
                if (original) {
                    treeContent()
                } else {
                    ReplySurface(
                        cards = isCards,
                        highlighted = highlighted,
                        treeStart = treeRow.isTreeStart,
                        treeEnd = treeRow.isTreeEnd,
                        content = treeContent,
                    )
                }
            } else if (original) {
                BlockAware(content = comment, revealed = state.showBlockedContent, original = true) {
                    OriginalCommentRow(
                        comment = comment,
                        authorInfo = comment.authorUid?.let(state.replyAuthors::get),
                        showAuthorAccountInfo = state.showAuthorAccountInfo,
                        onOpenBrowser = onOpenBrowser,
                        onImageClick = onImageClick,
                        onQuoteRefClick = rowQuoteClick,
                        pendingReaction = state.pendingReactionFor(comment),
                        onReact = { action -> onReact(comment, action) },
                        onReply = onReply,
                        onEdit = onEdit,
                        onMore = openFloorActions,
                        onAuthorClick = onAuthorClick,
                        voteContent = voteContent,
                        stardustContent = stardustContent,
                        highlighted = highlighted,
                        spreadActions = state.replyActionsSpread,
                        postId = state.postId,
                        nestedChildren = nestedChildren,
                        inlineParentFloor = inlineParentFloor,
                        showBlockedContent = state.showBlockedContent,
                        highlightedFloor = highlightedFloor,
                        onOpenConversation = onOpenConversation,
                    )
                }
            } else {
                ReplySurface(
                    cards = state.postReplyStyle == PostReplyStyle.CARDS,
                    highlighted = highlighted,
                ) {
                    BlockAware(content = comment, revealed = state.showBlockedContent) {
                        CommentRow(
                            comment = comment,
                            authorInfo = comment.authorUid?.let(state.replyAuthors::get),
                            showAuthorAccountInfo = state.showAuthorAccountInfo,
                            onOpenBrowser = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = rowQuoteClick,
                            pendingReaction = state.pendingReactionFor(comment),
                            onReact = { action -> onReact(comment, action) },
                            onReply = onReply,
                            onEdit = onEdit,
                            showDivider = state.postReplyStyle == PostReplyStyle.FLAT && slot < visibleIndices.lastIndex,
                            onMore = openFloorActions,
                            onAuthorClick = onAuthorClick,
                            voteContent = voteContent,
                            stardustContent = stardustContent,
                            spreadActions = state.replyActionsSpread,
                            postId = state.postId,
                            nestedChildren = nestedChildren,
                            inlineParentFloor = inlineParentFloor,
                            showBlockedContent = state.showBlockedContent,
                            highlightedFloor = highlightedFloor,
                            onOpenConversation = onOpenConversation,
                        )
                    }
                }
            }
        }

        if (state.isAppending) {
            item(key = "appending", contentType = "appending") { AppendSpinner() }
        } else if (state.showReadingEnd) {
            item(key = "thread-end", contentType = "thread-end") {
                Text(
                    stringResource(Res.string.post_reading_end),
                    Modifier.fillMaxWidth().padding(vertical = Spacing.lg),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Draws [floor], or the one-line stand-in the site's block list has earned it.
 *
 * A blocked floor is *kept*, not dropped: NodeSeek sends it and hides it, so the app collapses it the
 * same way. Dropping it would renumber nothing — floors carry their own numbers — but it would leave
 * a reply quoting #12 pointing at a floor that, as far as the reader can tell, never existed.
 *
 * [revealed] is 临时显示被屏蔽内容 and opens every floor at once; the row's own 显示 opens exactly one
 * and forgets it when the item scrolls out of the composition, which is the lighter of the two ways
 * to answer "what did they actually say".
 */
@Composable
private fun BlockAware(
    content: PostContent,
    revealed: Boolean,
    /** 原版's rows sit 10dp in and separate with a full-width hairline; the 1.3.4 rows carry their own. */
    original: Boolean = false,
    floor: @Composable () -> Unit,
) {
    var openedHere by rememberSaveable(content.commentId) { mutableStateOf(false) }
    if (!content.isBlocked || revealed || openedHere) {
        floor()
    } else if (original) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.padding(horizontal = OriginalFloorInset, vertical = Spacing.sm)) {
                BlockedFloorRow(floor = content.floor, isHot = content.isHot, onShow = { openedHere = true })
            }
            HorizontalDivider(color = LocalPlazaLayers.current.divider.copy(alpha = 0.5f))
        }
    } else {
        // A row like the floor it stands in for, but a slim one: it is a line, not a post.
        FloorRow(verticalPadding = 0.dp) {
            BlockedFloorRow(floor = content.floor, isHot = content.isHot, onShow = { openedHere = true })
        }
    }
}

@Composable
internal fun BlockedFloorRow(
    floor: String?,
    onShow: () -> Unit,
    isHot: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        PlazaIcon(
            PlazaIcons.VisibilityOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
        if (isHot) HotReplyBadge()
        Text(
            text = floor?.let { "$it · " }.orEmpty() + stringResource(Res.string.post_comment_blocked),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onShow) {
            Text(stringResource(Res.string.post_comment_blocked_show))
        }
    }
}

/**
 * Full-width opening punctuation draws its ink in the right half of the em box, so a title like
 * 「【出】92折出SG落地机」 starts a good half character right of everything under it. That gap was
 * invisible while the opening post sat in its own container — the title and the container were on
 * different left edges anyway — and became the most obvious misalignment on the screen once they
 * shared one. Hanging the first line out by half an em puts the bracket's ink back on the margin.
 */
private val HANGING_PUNCTUATION = setOf('【', '「', '『', '《', '〈', '（', '〔', '“', '‘')

private fun TextStyle.hangLeadingPunctuation(text: String): TextStyle =
    if (text.firstOrNull() in HANGING_PUNCTUATION) {
        copy(textIndent = TextIndent(firstLine = fontSize * -0.5f))
    } else {
        this
    }

/** Board tags introduce the title, which keeps the feed's reading size through navigation. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadHeader(
    title: String,
    postId: Long,
    body: PostContent?,
    isAwarded: Boolean,
    /**
     * What the list that opened this thread already said about it, drawn wherever [body] cannot yet.
     * See [io.github.nodyssey.PostDetailKey.preview].
     */
    preview: ThreadPreview?,
    modifier: Modifier = Modifier,
    /** Fetches page 1 and scrolls to the opening post; null when it is already on screen. */
    onOpenOriginalPost: (() -> Unit)? = null,
    onTitlePlaced: (LayoutCoordinates) -> Unit = {},
) {
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    Column(
        modifier =
        modifier.then(if (onOpenOriginalPost != null) Modifier.clickable(onClick = onOpenOriginalPost) else Modifier),
        verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else Spacing.sm),
    ) {
        val category = body?.categoryTitle ?: preview?.categoryTitle
        // The row that opened this thread names its own key namespace; see THREAD_ORIGIN_*.
        // Empty for a notification, a deep link or a saved thread from before the field existed,
        // which matches no row and leaves the header as it was.
        val origin = preview?.origin ?: ""
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                // The slug comes from the preview even once the body has arrived: the thread page's
                // own markup carries the board's name but not its slug, and the tag colours read the
                // slug first. Without it a tag would change colour under the reader the moment the
                // network answered — and it is the same tag, still in flight from the row.
                BoardTag(
                    title = category,
                    slug = preview?.categorySlug,
                    modifier = Modifier.sharedThreadBoard(postId, origin),
                )
                // A labelled tag rather than the list's bare diamond: here there is room to name the thing.
                if (isAwarded) {
                    TonalTag(
                        text = stringResource(Res.string.post_badge_awarded),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        // The list's diamond, so the mark reads as the same one on both screens.
                        icon = NodeSeekIcons.Award,
                    )
                }
            }
            if (onOpenOriginalPost != null) {
                TextButton(onClick = onOpenOriginalPost, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                    Text(stringResource(Res.string.post_open_original), style = MaterialTheme.typography.labelSmall)
                    PlazaIcon(PlazaIcons.OpenInNew, contentDescription = null, modifier = Modifier.padding(start = 3.dp).size(13.dp))
                }
            }
        }
        Text(
            text = title,
            style = postCardTitleStyle().hangLeadingPunctuation(title),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .sharedThreadTitle(postId, origin)
                .onPlaced(onTitlePlaced),
        )
    }
}

/**
 * Who wrote a thread, at the size the opening post states it.
 *
 * Extracted because the loading state draws it too, from what the list already knew, and the two
 * have to agree to the pixel: the avatar and the name are mid-flight from a feed row when the
 * loading state is on screen, and they land again — without moving — when the thread replaces it.
 * Two hand-matched copies of this geometry would drift, and the drift would show as a twitch at the
 * exact moment the reader is watching.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadAuthorRow(
    postId: Long,
    /** The list the flight started from; see [ThreadHeader]'s origin. */
    origin: String,
    avatarUrl: String?,
    authorName: String,
    modifier: Modifier = Modifier,
    avatarSize: Dp = ThreadAvatarSize,
    gap: Dp = Spacing.md,
    /** 原版 keeps the site's squircle; the 1.3.4 layouts round the opening post's avatar. */
    avatarShape: Shape = CircleShape,
    /** Put on the avatar and the name only — the badges, note and time beside them are not a way in. */
    identity: Modifier = Modifier,
    accountBadge: @Composable () -> Unit = {},
    badges: @Composable () -> Unit = {},
    /** The line under the name — a reply's time, or the opening post's in the official layout. */
    subtitle: @Composable () -> Unit = {},
) {
    Row(
        // Top, not centred: the avatar is shorter than the name and time beside it, and centring it
        // would tie where it lands to how tall that text measures — which changes the moment badges
        // arrive with the thread, under an avatar still settling out of its flight.
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(gap),
        modifier = modifier,
    ) {
        UserAvatar(
            url = avatarUrl,
            name = authorName,
            size = avatarSize,
            shape = avatarShape,
            modifier = Modifier
                .sharedThreadAvatar(postId, origin)
                .then(identity)
                // The name beside it is the same way in, and the one a screen reader is told about.
                .clearAndSetSemantics {},
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            // Keep the name, account facts and role badges together, wrapping only when space runs out.
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = authorName,
                    style = floorNameStyle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedThreadAuthor(postId, origin).then(identity),
                )
                accountBadge()
                badges()
            }
            subtitle()
        }
    }
}

/**
 * The thread header followed by the opening floor, with the feed preview kept while loading.
 *
 * A null [body] is the thread still loading, and this draws it rather than handing the screen over
 * to a separate skeleton, because the title, the avatar and the author's name here are shared
 * elements landing out of a flight from a feed row. Two composables would mean two sets of nodes,
 * and swapping one for the other the moment the body arrived would look to the shared-element
 * machinery like a fresh transition — it would fly them a second time, from wherever the replacement
 * was first measured. One call site whose arguments change is the whole fix: nothing is disposed, so
 * nothing moves.
 */
@Composable
private fun ThreadOpeningPost(
    segment: OpeningPostSegment,
    fullTextSelection: FullTextSelectionActions? = null,
    title: String,
    isAwarded: Boolean,
    onOpenOriginalPost: (() -> Unit)?,
    body: PostContent?,
    preview: ThreadPreview?,
    postId: Long,
    authorLevel: Int?,
    authorJoinedDays: Int?,
    showBlockedContent: Boolean,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    pendingReaction: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onReply: (() -> Unit)?,
    /** Opens the post's 1c panel; null until there is a post to act on. */
    onMore: (() -> Unit)?,
    /* Collection is whole-thread, so it belongs on the opening post and nowhere else. */
    collected: Boolean?,
    collectionCount: Int?,
    collectPending: Boolean,
    onCollect: () -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    /** Where the title ends inside this lazy item, in px, each time the two are laid out. */
    onTitleBottom: (Int) -> Unit = {},
    /** A retained body belongs to page 1; it must never be repeated above a later-page window. */
    showOpeningPost: Boolean = true,
    highlighted: Boolean = false,
    showAuthorAccountInfo: Boolean = true,
    /** 通栏 lets the opening post run to the screen edges; 轻卡片 keeps it on its card. */
    replyStyle: PostReplyStyle = PostReplyStyle.CARDS,
) {
    // [BlockAware]'s job, done here rather than around this composable: a wrapper that swapped the
    // whole opening post out would take the shared elements with it, which is the thing this
    // arrangement exists to prevent. A blocked author is the one case where they *should* go — the
    // point of blocking is that the name and the face are not shown. The title stays: it is the
    // thread's, not the author's.
    var revealedHere by rememberSaveable(body?.commentId) { mutableStateOf(false) }
    val blocked = body != null && body.isBlocked && !showBlockedContent && !revealedHere
    val longPress = onMore.takeIf { showOpeningPost && !blocked }
    // Read in the title's placement callback, never in composition; the opening item is placed first.
    val opening = remember { OpeningCoordinates() }

    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val contentInset = if (compact) CompactThreadContentInset else ThreadContentInset
    val cardGutter = if (compact) LayerPageGutter else 12.dp
    val shape =
        if (replyStyle == PostReplyStyle.FLAT) {
            RectangleShape
        } else {
            openingCardShape(segment, 16.dp)
        }

    Column(
        modifier = Modifier
            .padding(horizontal = if (replyStyle == PostReplyStyle.FLAT) 0.dp else cardGutter)
            .clip(shape)
            .background(floorBackground(highlighted, LocalPlazaLayers.current.card))
            .fillMaxWidth()
            .then(if (segment.isFirst) Modifier.onPlaced { opening.coordinates = it } else Modifier)
            .floorLongPressSemantics(longPress),
    ) {
        if (segment.isFirst) {
            ThreadHeader(
                title = title,
                postId = postId,
                body = body,
                isAwarded = isAwarded,
                preview = preview,
                onOpenOriginalPost = onOpenOriginalPost,
                onTitlePlaced = { title ->
                    opening.coordinates?.takeIf { it.isAttached }?.let { coordinates ->
                        val bottom = coordinates.localPositionOf(title, Offset(0f, title.size.height.toFloat())).y
                        onTitleBottom(bottom.roundToInt())
                    }
                },
                modifier = Modifier
                    .padding(horizontal = contentInset, vertical = if (compact) Spacing.md else Spacing.lg)
                    .floorLongPress(longPress),
            )
        }
        if (!showOpeningPost) return@Column
        Column(
            modifier = Modifier.padding(
                start = contentInset,
                end = contentInset,
                top = if (segment.isFirst) 0.dp else segment.topGapDp.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else Spacing.lg),
        ) opening@{
            if (body != null && blocked) {
                if (segment.isFirst) BlockedFloorRow(floor = body.floor, onShow = { revealedHere = true })
                return@opening
            }

            if (segment.isFirst) {
                Row(
                    modifier = Modifier.floorLongPress(longPress),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    // The avatar and the name open the author's space; the rest of the row does not.
                    ThreadAuthorRow(
                        postId = postId,
                        origin = preview?.origin ?: "",
                        avatarUrl = body?.avatarUrl ?: preview?.avatarUrl,
                        authorName = body?.authorName ?: preview?.authorName.orEmpty(),
                        modifier = Modifier.weight(1f),
                        avatarSize = if (compact) CompactThreadAvatarSize else ThreadAvatarSize,
                        gap = if (compact) 8.dp else Spacing.md,
                        identity = Modifier.authorClickable(body?.authorUid, onAuthorClick),
                        accountBadge = { if (showAuthorAccountInfo) AuthorAccountBadge(authorLevel, authorJoinedDays) },
                        badges = {
                            if (body != null) {
                                FloorBadges(body, hasAccountLevel = showAuthorAccountInfo && authorLevel != null)
                            }
                            if (body != null) {
                                UserNoteTag(body.authorUid)
                            }
                        },
                    )
                    if (body != null) FloorMetadata(body) else MetaLinePlaceholder()
                }
            }

            if (body == null) {
                if (segment.isFirst) {
                    Column(
                        modifier = Modifier.padding(bottom = Spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        listOf(0.98f, 0.94f, 0.99f, 0.62f).forEach { SkeletonBar(it, 14.dp) }
                    }
                }
                return@opening
            }

            if (segment.nodes.isEmpty()) {
                if (segment.isFirst) {
                    Text(
                        text = stringResource(Res.string.post_body_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                ReportOriginFloor(body.floor) {
                    ImageActionsFrom(body.authorName, body.floor) {
                        PostRichContent(
                            nodes = segment.nodes,
                            onLinkClick = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = onQuoteRefClick,
                            textStyle = replyBodyStyle(),
                            voteContent = voteContent,
                            stardustContent = stardustContent,
                            fullTextSelection = fullTextSelection,
                        )
                    }
                }
            }
            if (!segment.isLast) return@opening
            UserSignature(
                nodes = body.signatureNodes,
                bodyStyle = replyBodyStyle(),
                onOpenBrowser = onOpenBrowser,
                onImageClick = onImageClick,
                onQuoteRefClick = onQuoteRefClick,
            )
            OpeningPostActions(
                reactions = body.reactions,
                pending = pendingReaction,
                onReact = onReact,
                collected = collected,
                collectionCount = collectionCount,
                collectPending = collectPending,
                onCollect = onCollect,
                onReply = onReply,
                onMore = onMore,
                compact = compact,
                modifier = Modifier
                    .padding(bottom = if (compact) Spacing.xs else 0.dp)
                    .floorLongPress(longPress),
            )
        }
    }
}

/**
 * The opening post as the upstream build drew it: one [LayerCard] on the page, its text 14dp inside
 * the card and the page's 8dp gutter outside, with the title, author, body and actions stacked at a
 * 10dp gap. This is the part of 原版 the 1.3.4 layouts replaced with their own full-width or card
 * treatments; everything inside — shared elements, tags, reactions, collection — is the current one.
 */
@Composable
private fun OriginalOpeningPost(
    segment: OpeningPostSegment,
    fullTextSelection: FullTextSelectionActions? = null,
    title: String,
    isAwarded: Boolean,
    onOpenOriginalPost: (() -> Unit)?,
    body: PostContent?,
    preview: ThreadPreview?,
    postId: Long,
    authorLevel: Int?,
    authorJoinedDays: Int?,
    showAuthorAccountInfo: Boolean,
    showBlockedContent: Boolean,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    pendingReaction: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onReply: (() -> Unit)?,
    /** Opens the post's 1c panel; null until there is a post to act on. */
    onMore: (() -> Unit)?,
    collected: Boolean?,
    collectionCount: Int?,
    collectPending: Boolean,
    onCollect: () -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    onTitleBottom: (Int) -> Unit = {},
    /** A retained body belongs to page 1; it must never be repeated above a later-page window. */
    showOpeningPost: Boolean = true,
    highlighted: Boolean = false,
) {
    // See [ThreadOpeningPost] on why the blocked state is handled inside the shared card rather
    // than by wrapping this composable: the title and its shared elements must stay put.
    var revealedHere by rememberSaveable(body?.commentId) { mutableStateOf(false) }
    val blocked = body != null && body.isBlocked && !showBlockedContent && !revealedHere
    val longPress = onMore.takeIf { showOpeningPost && !blocked }
    val opening = remember { OpeningCoordinates() }
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val layers = LocalPlazaLayers.current
    val containerColor = floorBackground(highlighted, layers.card)
    val spacing = Arrangement.spacedBy(if (compact) 6.dp else OriginalOpeningGap)

    val cardContent: @Composable ColumnScope.() -> Unit = cardContent@{
        if (segment.isFirst) {
            ThreadHeader(
                title = title,
                postId = postId,
                body = body,
                isAwarded = isAwarded,
                preview = preview,
                onOpenOriginalPost = onOpenOriginalPost,
                onTitlePlaced = { titleCoordinates ->
                    opening.coordinates?.takeIf { it.isAttached }?.let { coordinates ->
                        val bottom = coordinates.localPositionOf(titleCoordinates, Offset(0f, titleCoordinates.size.height.toFloat())).y
                        onTitleBottom(bottom.roundToInt())
                    }
                },
                modifier = Modifier.floorLongPress(longPress),
            )
        }
        if (!showOpeningPost) return@cardContent
        if (body != null && blocked) {
            if (segment.isFirst) BlockedFloorRow(floor = body.floor, onShow = { revealedHere = true })
            return@cardContent
        }

        if (segment.isFirst) {
            Row(
                modifier = Modifier.floorLongPress(longPress),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                // The avatar and the name open the author's space; the rest of the row does not.
                ThreadAuthorRow(
                    postId = postId,
                    origin = preview?.origin ?: "",
                    avatarUrl = body?.avatarUrl ?: preview?.avatarUrl,
                    authorName = body?.authorName ?: preview?.authorName.orEmpty(),
                    modifier = Modifier.weight(1f),
                    avatarSize = Sizes.avatarOriginalPost,
                    avatarShape = AvatarShape,
                    identity = Modifier.authorClickable(body?.authorUid, onAuthorClick),
                    accountBadge = { if (showAuthorAccountInfo) AuthorAccountBadge(authorLevel, authorJoinedDays) },
                    badges = {
                        if (body != null) {
                            FloorBadges(body, hasAccountLevel = showAuthorAccountInfo && authorLevel != null)
                        }
                        if (body != null) {
                            UserNoteTag(body.authorUid)
                        }
                    },
                    // The official opening post puts the time under the name, not at the far edge.
                    subtitle = { if (body != null) FloorTimeLine(body) else MetaLinePlaceholder() },
                )
                body?.let { FloorLabel(it) }
            }
        }

        if (body == null) {
            if (segment.isFirst) {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    listOf(0.98f, 0.94f, 0.99f, 0.62f).forEach { SkeletonBar(it, 14.dp) }
                }
            }
            return@cardContent
        }

        if (segment.nodes.isEmpty()) {
            if (segment.isFirst) {
                Text(
                    text = stringResource(Res.string.post_body_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ReportOriginFloor(body.floor) {
                ImageActionsFrom(body.authorName, body.floor) {
                    PostRichContent(
                        nodes = segment.nodes,
                        onLinkClick = onOpenBrowser,
                        onImageClick = onImageClick,
                        onQuoteRefClick = onQuoteRefClick,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        voteContent = voteContent,
                        stardustContent = stardustContent,
                        fullTextSelection = fullTextSelection,
                    )
                }
            }
        }
        if (!segment.isLast) return@cardContent
        UserSignature(
            nodes = body.signatureNodes,
            bodyStyle = MaterialTheme.typography.bodyMedium,
            onOpenBrowser = onOpenBrowser,
            onImageClick = onImageClick,
            onQuoteRefClick = onQuoteRefClick,
        )
        OriginalOpeningActions(
            reactions = body.reactions,
            pending = pendingReaction,
            onReact = onReact,
            collected = collected,
            collectionCount = collectionCount,
            collectPending = collectPending,
            onCollect = onCollect,
            onReply = onReply,
            onMore = onMore,
            modifier = Modifier.floorLongPress(longPress),
        )
    }

    // Keep one consistent root container for the opening segment whether it is still a loading
    // placeholder (1 segment) or expands into multiple segments once a long body arrives; swapping
    // LayerCard for a different subtree would dispose and re-fly the shared title and avatar.
    val singleSegment = segment.isFirst && segment.isLast
    val horizontalPadding = if (compact) Spacing.md else 14.dp
    val topPadding = if (segment.isFirst) (if (compact) 10.dp else 14.dp) else segment.topGapDp.dp
    val bottomPadding = if (segment.isLast) (if (compact) 6.dp else Spacing.sm) else 0.dp
    val shape = openingCardShape(segment, LayerCardRadius)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardShadow(shape, enabled = singleSegment && layers.shadows)
            .clip(shape)
            .background(containerColor, shape)
            .openingCardOutline(segment, LayerCardRadius, layers.cardOutlineStroke)
            .then(if (segment.isFirst) Modifier.onPlaced { opening.coordinates = it } else Modifier)
            .floorLongPressSemantics(longPress)
            .padding(start = horizontalPadding, end = horizontalPadding, top = topPadding, bottom = bottomPadding),
        verticalArrangement = spacing,
        content = cardContent,
    )
}

private fun openingCardShape(
    segment: OpeningPostSegment,
    radius: Dp,
): Shape =
    when {
        segment.isFirst && segment.isLast -> RoundedCornerShape(radius)
        segment.isFirst -> RoundedCornerShape(topStart = radius, topEnd = radius)
        segment.isLast -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        else -> RectangleShape
    }

/** Draws a full perimeter border for single-segment cards, or continuous side/cap borders across splits. */
private fun Modifier.openingCardOutline(
    segment: OpeningPostSegment,
    radius: Dp,
    stroke: BorderStroke?,
): Modifier {
    if (stroke == null) return this
    if (segment.isFirst && segment.isLast) {
        return border(stroke, RoundedCornerShape(radius))
    }
    return drawWithContent {
        drawContent()
        val strokePx = stroke.width.toPx()
        val half = strokePx / 2f
        val brush = stroke.brush
        when {
            segment.isFirst && !segment.isLast -> {
                clipRect(bottom = size.height) {
                    val outline = RoundedCornerShape(topStart = radius, topEnd = radius)
                        .createOutline(Size(size.width - strokePx, size.height + strokePx * 2f), layoutDirection, this)
                    translate(left = half, top = half) {
                        drawOutline(outline = outline, brush = brush, style = Stroke(width = strokePx))
                    }
                }
            }

            !segment.isFirst && segment.isLast -> {
                clipRect(top = 0f) {
                    val outline = RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
                        .createOutline(Size(size.width - strokePx, size.height + strokePx * 2f), layoutDirection, this)
                    translate(left = half, top = -strokePx * 2f - half) {
                        drawOutline(outline = outline, brush = brush, style = Stroke(width = strokePx))
                    }
                }
            }

            else -> {
                drawLine(brush = brush, start = Offset(half, 0f), end = Offset(half, size.height), strokeWidth = strokePx)
                drawLine(
                    brush = brush,
                    start = Offset(size.width - half, 0f),
                    end = Offset(size.width - half, size.height),
                    strokeWidth = strokePx,
                )
            }
        }
    }
}

/** The opening item as last placed — see `onTitleBottom` on [ThreadOpeningPost]. */
private class OpeningCoordinates {
    var coordinates: LayoutCoordinates? = null
}

/** Names stay readable above the smaller badges and timestamps. */
@Composable
internal fun floorNameStyle(): TextStyle = MaterialTheme.typography.titleSmall.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize, fontWeight = FontWeight.SemiBold)

/**
 * Main text uses the same reading size in the opening post and every reply.
 */
@Composable
internal fun replyBodyStyle(): TextStyle = MaterialTheme.typography.bodyMedium

private val ThreadContentInset = Spacing.lg

private val CompactThreadContentInset = 14.dp

private val ThreadAvatarSize = 32.dp

private val CompactThreadAvatarSize = 24.dp

/**
 * The official build's reply size: `bodyMedium` stepped down to 14/22, one step under the opening
 * post's 15/25. The two 1.3.4 layouts set replies at the opening post's size; 原版 keeps the step.
 */
@Composable
internal fun originalReplyBodyStyle(): TextStyle =
    MaterialTheme.typography.bodyMedium.let {
        it.copy(fontSize = it.fontSize * (14f / 15f), lineHeight = it.lineHeight * (22f / 25f))
    }

/**
 * The official build's geometry: the list sits 8dp off each edge and every floor adds 10dp, so a
 * reply's name and body start 18dp in — closer to the page than the 1.3.4 layouts' 24dp.
 */
internal val OriginalFloorInset = 10.dp

private val OriginalOpeningGap = 8.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentsHeader(
    state: PostDetailUiState,
    onLoadPrevious: () -> Unit,
    onToggleOnlyAuthor: () -> Unit,
    onToggleNestedReplies: (() -> Unit)?,
    onSelectNestedReplyMode: ((NestedReplyMode) -> Unit)?,
    onRetryAuthor: () -> Unit,
    /** 原版 uses the upstream's 评论 · N header and its tighter floor inset. */
    original: Boolean = false,
) {
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    FlowRow(
        modifier =
        Modifier
            .fillMaxWidth()
            .padding(
                start = if (original) OriginalFloorInset else 16.dp,
                end = if (original) OriginalFloorInset else 12.dp,
                top = if (compact || original) Spacing.xs else 6.dp,
                bottom = if (original) 0.dp else 2.dp,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        val plus = if (state.onlyAuthor && (state.isScanningAuthor || state.authorScanError != null)) "+" else ""
        val title =
            if (original) {
                val count = state.replyCount ?: state.comments.indices.count { !state.isCrossPageHotCopy(it) }
                stringResource(Res.string.post_comments_header, count) + plus
            } else {
                stringResource(if (state.onlyAuthor) Res.string.post_author_replies else Res.string.post_all_replies) +
                    state.replyCount?.let { " $it" }.orEmpty() + plus
            }
        Text(
            title,
            style =
            if (original) {
                MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = TABULAR_FIGURES)
            } else {
                MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
            },
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!state.onlyAuthor && (onSelectNestedReplyMode != null || onToggleNestedReplies != null)) {
                val nestedEnabled = state.nestedReplyMode != NestedReplyMode.OFF
                if (onSelectNestedReplyMode != null) {
                    var menuOpen by remember { mutableStateOf(false) }
                    val modeLabel =
                        when (state.nestedReplyMode) {
                            NestedReplyMode.OFF -> stringResource(Res.string.post_nested_replies_toggle)
                            NestedReplyMode.GROUPED -> stringResource(Res.string.settings_nested_replies_grouped)
                            NestedReplyMode.TREE -> stringResource(Res.string.settings_nested_replies_tree)
                            NestedReplyMode.INLINE -> stringResource(Res.string.settings_nested_replies_inline)
                        }
                    Box {
                        ToggleButton(
                            checked = nestedEnabled,
                            onCheckedChange = { menuOpen = true },
                            buttonSize = ToggleButtonSize.ExtraSmall,
                            colors = ToggleButtonDefaults.colors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                checkedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                            elevation = null,
                            contentPadding = PaddingValues(start = 10.dp, end = 6.dp),
                        ) {
                            Text(modeLabel, style = MaterialTheme.typography.labelMedium)
                            PlazaIcon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        GlassDropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            actions = listOf(
                                GlassMenuAction(
                                    label = stringResource(Res.string.settings_nested_replies_off),
                                    subtitle = stringResource(Res.string.post_nested_mode_off_desc),
                                    selected = state.nestedReplyMode == NestedReplyMode.OFF,
                                    onClick = { onSelectNestedReplyMode(NestedReplyMode.OFF) },
                                ),
                                GlassMenuAction(
                                    label = stringResource(Res.string.settings_nested_replies_grouped),
                                    subtitle = stringResource(Res.string.post_nested_mode_grouped_desc),
                                    selected = state.nestedReplyMode == NestedReplyMode.GROUPED,
                                    onClick = { onSelectNestedReplyMode(NestedReplyMode.GROUPED) },
                                ),
                                GlassMenuAction(
                                    label = stringResource(Res.string.settings_nested_replies_tree),
                                    subtitle = stringResource(Res.string.post_nested_mode_tree_desc),
                                    selected = state.nestedReplyMode == NestedReplyMode.TREE,
                                    onClick = { onSelectNestedReplyMode(NestedReplyMode.TREE) },
                                ),
                                GlassMenuAction(
                                    label = stringResource(Res.string.settings_nested_replies_inline),
                                    subtitle = stringResource(Res.string.post_nested_mode_inline_desc),
                                    selected = state.nestedReplyMode == NestedReplyMode.INLINE,
                                    onClick = { onSelectNestedReplyMode(NestedReplyMode.INLINE) },
                                ),
                            ),
                        )
                    }
                } else if (onToggleNestedReplies != null) {
                    ToggleButton(
                        checked = nestedEnabled,
                        onCheckedChange = { onToggleNestedReplies() },
                        buttonSize = ToggleButtonSize.ExtraSmall,
                        icon = if (nestedEnabled) {
                            { PlazaIcon(Icons.Default.Check, contentDescription = null) }
                        } else {
                            null
                        },
                        colors = ToggleButtonDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        elevation = null,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                    ) {
                        Text(stringResource(Res.string.post_nested_replies_toggle), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            ToggleButton(
                checked = state.onlyAuthor,
                onCheckedChange = { onToggleOnlyAuthor() },
                buttonSize = ToggleButtonSize.ExtraSmall,
                icon = if (state.onlyAuthor) {
                    { PlazaIcon(Icons.Default.Check, contentDescription = null) }
                } else {
                    null
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.primary,
                    checkedContainerColor = Color.Transparent,
                    checkedContentColor = MaterialTheme.colorScheme.primary,
                ),
                elevation = null,
                contentPadding = PaddingValues(horizontal = Spacing.xs),
            ) {
                Text(stringResource(Res.string.post_only_author), style = MaterialTheme.typography.labelMedium)
            }
            if (original) {
                Text(
                    text = stringResource(Res.string.post_auto_paging),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
    if (state.isScanningAuthor || state.isPrepending) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (original) OriginalFloorInset else 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlazaSpinner(size = 14.dp, strokeWidth = 1.5.dp)
            Text(
                if (state.isScanningAuthor) {
                    stringResource(Res.string.post_author_scan, state.authorScanChecked, state.authorScanTotal)
                } else {
                    stringResource(Res.string.post_loading_earlier)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else if (state.authorScanError != null || (state.firstLoadedPage > 1 && state.error != null)) {
        TextButton(onClick = if (state.onlyAuthor) onRetryAuthor else onLoadPrevious, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.post_author_scan_retry), style = MaterialTheme.typography.labelSmall)
        }
    }
    if (state.comments.isEmpty() && !state.isScanningAuthor && !state.isLoading) {
        Text(
            stringResource(if (state.onlyAuthor) Res.string.post_author_empty else Res.string.post_comments_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * One reply, with a separate identity header, full-width content, and trailing actions.
 *
 * Real replies on this forum are anywhere between two characters and several screens, so the avatar
 * stands beside the name and badges, with time and floor at the far end. The body starts below
 * the whole header so images, quotes and long text can use the full reading width.
 *
 * The foot carries 点赞, 投喂 and 回复, with a ⋯ for 引用, 反对 and the remaining
 * actions. [FloorActionSheet] also shows each reaction's price. A long press on
 * the header or the foot opens the same panel; on the text it selects, as it always has — see
 * [floorLongPress] for why the row as a whole does not listen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentRow(
    comment: PostContent,
    authorInfo: ReplyAuthorInfo?,
    showAuthorAccountInfo: Boolean,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    pendingReaction: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    /** Null on this account's own floor, where [onEdit] takes its place. */
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    showDivider: Boolean = true,
    onMore: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    spreadActions: Boolean = false,
    postId: Long = 0L,
    nestedChildren: List<NestedReplyEntry> = emptyList(),
    inlineParentFloor: Int? = null,
    showBlockedContent: Boolean = false,
    highlightedFloor: Int? = null,
    onOpenConversation: (Int, Int?) -> Unit = { _, _ -> },
) {
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val floorNumber = NodeSeekSite.parseFloorNumber(comment.floor)
    FloorRow(
        modifier = Modifier.floorLongPressSemantics(onMore),
        bottomPadding = if (compact) Spacing.xs else 0.dp,
        showDivider = showDivider,
    ) {
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth().floorLongPress(onMore),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UserAvatar(
                    url = comment.avatarUrl,
                    name = comment.authorName,
                    size = CompactThreadAvatarSize,
                    shape = CircleShape,
                    modifier = Modifier
                        .authorClickable(comment.authorUid, onAuthorClick)
                        .clearAndSetSemantics {},
                )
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
                    if (showAuthorAccountInfo) AuthorAccountBadge(authorInfo?.level, authorInfo?.joinedDays)
                    FloorBadges(comment, hasAccountLevel = showAuthorAccountInfo && authorInfo?.level != null)
                    UserNoteTag(comment.authorUid)
                    inlineParentFloor?.let { parent ->
                        InlineParentFloorBadge(parent) { onOpenConversation(parent, floorNumber) }
                    }
                    FloorTimeLine(comment)
                }
                FloorLabel(comment)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().floorLongPress(onMore),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                UserAvatar(
                    url = comment.avatarUrl,
                    name = comment.authorName,
                    size = ThreadAvatarSize,
                    shape = CircleShape,
                    modifier = Modifier
                        .authorClickable(comment.authorUid, onAuthorClick)
                        // The name beside it is the same way in, and the one a screen reader is told about.
                        .clearAndSetSemantics {},
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    FlowRow(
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
                        if (showAuthorAccountInfo) AuthorAccountBadge(authorInfo?.level, authorInfo?.joinedDays)
                        FloorBadges(comment, hasAccountLevel = showAuthorAccountInfo && authorInfo?.level != null)
                        UserNoteTag(comment.authorUid)
                        inlineParentFloor?.let { parent ->
                            InlineParentFloorBadge(parent) { onOpenConversation(parent, floorNumber) }
                        }
                    }
                    FloorTimeLine(comment)
                }
                FloorLabel(comment)
            }
        }
        ReportOriginFloor(comment.floor) {
            ImageActionsFrom(comment.authorName, comment.floor) {
                PostRichContent(
                    nodes = comment.nodes,
                    onLinkClick = onOpenBrowser,
                    onImageClick = onImageClick,
                    onQuoteRefClick = onQuoteRefClick,
                    textStyle = replyBodyStyle(),
                    voteContent = voteContent,
                    stardustContent = stardustContent,
                )
            }
        }
        UserSignature(
            nodes = comment.signatureNodes,
            bodyStyle = replyBodyStyle(),
            onOpenBrowser = onOpenBrowser,
            onImageClick = onImageClick,
            onQuoteRefClick = onQuoteRefClick,
        )
        CommentFoot(
            reactions = comment.reactions,
            pending = pendingReaction,
            onReact = onReact,
            onReply = onReply,
            onEdit = onEdit,
            onMore = onMore,
            spreadActions = spreadActions,
            compact = compact,
            modifier = Modifier.floorLongPress(onMore),
        )
        if (nestedChildren.isNotEmpty() && floorNumber != null) {
            InlineNestedRepliesPod(
                rootFloor = floorNumber,
                children = nestedChildren,
                postId = postId,
                showBlockedContent = showBlockedContent,
                highlightedFloor = highlightedFloor,
                onOpenConversation = onOpenConversation,
                onQuoteRefClick = onQuoteRefClick,
                modifier = Modifier.padding(bottom = if (compact) Spacing.xs else Spacing.md),
            )
        }
    }
}

/**
 * One floor as the upstream build drew it: the avatar stands beside the whole reply — header, body,
 * signature and actions — rather than beside the name only, and a full-width hairline separates it
 * from the next. The 1.3.4 layouts moved the body below the header and gave each reply a surface;
 * this is the layout the official app used before the fork.
 *
 * Everything the fork added still lives here: the 等级/注册天数 badge, the note tag, the report
 * origin, the reaction row and the long-press panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OriginalCommentRow(
    comment: PostContent,
    authorInfo: ReplyAuthorInfo?,
    showAuthorAccountInfo: Boolean,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    pendingReaction: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    /** Null on this account's own floor, where [onEdit] takes its place. */
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    voteContent: @Composable (Long) -> Unit,
    stardustContent: (@Composable (RichNode.StardustReceive) -> Unit)?,
    highlighted: Boolean,
    spreadActions: Boolean = false,
    postId: Long = 0L,
    nestedChildren: List<NestedReplyEntry> = emptyList(),
    inlineParentFloor: Int? = null,
    showBlockedContent: Boolean = false,
    highlightedFloor: Int? = null,
    onOpenConversation: (Int, Int?) -> Unit = { _, _ -> },
) {
    val scheme = MaterialTheme.colorScheme
    val darkTheme = LocalPlazaDarkTheme.current
    val einkMode = LocalEinkMode.current
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val floorNumber = NodeSeekSite.parseFloorNumber(comment.floor)
    val motionScheme = MaterialTheme.motionScheme
    val tintAlpha by animateFloatAsState(
        targetValue = if (highlighted && !einkMode) floorHighlightTintFraction(darkTheme) else 0f,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "originalFloorHighlightTint",
    )
    val accentAlpha by animateFloatAsState(
        targetValue = if (highlighted) floorHighlightAccentAlpha(darkTheme, einkMode) else 0f,
        animationSpec = if (highlighted) motionScheme.fastEffectsSpec() else motionScheme.slowEffectsSpec(),
        label = "originalFloorHighlightAccent",
    )
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (tintAlpha > 0.001f) scheme.primary.copy(alpha = tintAlpha) else Color.Transparent)
                .then(
                    if (accentAlpha > 0.01f) {
                        Modifier.drawLeadingFloorAccent(scheme.primary.copy(alpha = accentAlpha))
                    } else {
                        Modifier
                    },
                )
                .padding(
                    start = OriginalFloorInset,
                    end = OriginalFloorInset,
                    top = if (compact) 6.dp else 8.dp,
                    bottom = 0.dp,
                ).floorLongPressSemantics(onMore),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            UserAvatar(
                url = comment.avatarUrl,
                name = comment.authorName,
                size = Sizes.avatarComment,
                modifier = Modifier
                    .authorClickable(comment.authorUid, onAuthorClick)
                    // The name beside it is the same way in, and the one a screen reader is told about.
                    .clearAndSetSemantics {},
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Column(Modifier.floorLongPress(onMore)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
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
                            if (showAuthorAccountInfo) AuthorAccountBadge(authorInfo?.level, authorInfo?.joinedDays)
                            FloorBadges(comment, hasAccountLevel = showAuthorAccountInfo && authorInfo?.level != null)
                            UserNoteTag(comment.authorUid)
                            inlineParentFloor?.let { parent ->
                                InlineParentFloorBadge(parent) { onOpenConversation(parent, floorNumber) }
                            }
                        }
                        FloorLabel(comment)
                    }
                    FloorTimeLine(comment)
                }
                ReportOriginFloor(comment.floor) {
                    ImageActionsFrom(comment.authorName, comment.floor) {
                        PostRichContent(
                            nodes = comment.nodes,
                            onLinkClick = onOpenBrowser,
                            onImageClick = onImageClick,
                            onQuoteRefClick = onQuoteRefClick,
                            textStyle = originalReplyBodyStyle(),
                            voteContent = voteContent,
                            stardustContent = stardustContent,
                        )
                    }
                }
                UserSignature(
                    nodes = comment.signatureNodes,
                    bodyStyle = originalReplyBodyStyle(),
                    onOpenBrowser = onOpenBrowser,
                    onImageClick = onImageClick,
                    onQuoteRefClick = onQuoteRefClick,
                )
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
                if (nestedChildren.isNotEmpty() && floorNumber != null) {
                    InlineNestedRepliesPod(
                        rootFloor = floorNumber,
                        children = nestedChildren,
                        postId = postId,
                        showBlockedContent = showBlockedContent,
                        highlightedFloor = highlightedFloor,
                        onOpenConversation = onOpenConversation,
                        onQuoteRefClick = onQuoteRefClick,
                        modifier = Modifier.padding(top = Spacing.xs, bottom = Spacing.sm),
                    )
                }
            }
        }
        HorizontalDivider(color = LocalPlazaLayers.current.divider.copy(alpha = 0.5f))
    }
}

/**
 * The official floor's foot: right-aligned by default to keep one-way upvotes out of the lower-left
 * scroll corridor, or spread across both edges when [spreadActions] is enabled. It is a step shorter
 * than the 1.3.4 foot, which is what keeps the official floor's rows as tight as the pre-fork
 * build's; 引用 stays in the ⋯ panel.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OriginalCommentFoot(
    reactions: PostReactions?,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    spreadActions: Boolean = false,
) {
    // The official row is 30dp tall; Material's 48dp minimum touch target would put the gap back
    // between the body and the divider that this style is meant to remove.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            // Keep default actions physically right-aligned even in RTL so the lower-left scroll path stays clear.
            horizontalArrangement =
            if (spreadActions) {
                Arrangement.spacedBy(Spacing.xs)
            } else {
                Arrangement.Absolute.spacedBy(Spacing.xs, AbsoluteAlignment.Right)
            },
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(ReactionAction.Upvote, ReactionAction.ChickenLeg).forEach { action ->
                FloorActionButton(
                    icon = action.icon(filled = reactions?.hasSpent(action) == true),
                    label = action.labelRes(),
                    count = reactions?.countOf(action)?.takeIf { it > 0 }?.toString().orEmpty(),
                    spent = reactions?.hasSpent(action) == true,
                    pending = pending == action,
                    onClick = if (reactions != null && pending == null) ({ onReact(action) }) else null,
                    compact = true,
                )
            }
            if (spreadActions) Spacer(Modifier.weight(1f))
            when {
                onEdit != null -> FloorActionButton(Icons.Default.Edit, Res.string.post_edit_action, onClick = onEdit, compact = true)
                onReply != null -> FloorActionButton(PlazaIcons.Reply, Res.string.post_reply_action, onClick = onReply, compact = true)
            }
            FloorMoreButton(onMore, compact = true)
        }
    }
}

/**
 * Shared floor content and gutters. A reply surface provides its own separation; standalone rows
 * and shared-image captures can retain the optional divider.
 */
@Composable
private fun FloorRow(
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 14.dp,
    bottomPadding: Dp = verticalPadding,
    showDivider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val compact = LocalDisplayDensity.current == DisplayDensity.COMPACT
    val inset = if (compact) CompactThreadContentInset else ThreadContentInset
    val topPad = if (compact && verticalPadding > 0.dp) 10.dp else verticalPadding
    val bottomPad = if (compact && bottomPadding >= 14.dp) 10.dp else bottomPadding
    Column(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = inset, end = inset, top = topPad, bottom = bottomPad),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else Spacing.md),
            content = content,
        )
        if (showDivider) HorizontalDivider(color = LocalPlazaLayers.current.divider.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = inset))
    }
}

/** The time and floor belong together at the opposite edge from the author's identity. */
@Composable
private fun FloorMetadata(content: PostContent) {
    Column(
        modifier = Modifier.widthIn(max = 136.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        FloorTimeLine(content)
        FloorLabel(content)
    }
}

/** Supplied by [io.github.nodyssey.NodysseyChrome]. Signatures are visible by default. */
internal val LocalHideUserSignatures = staticCompositionLocalOf { false }

/**
 * NodeSeek's public Markdown signature, visually separated from the floor's actual content.
 *
 * [bodyStyle] is the style of the floor this signature hangs off, which [asSignature] steps down
 * from — a signature is a footer to *that* text, so it has to stay smaller than it at any reading
 * size rather than sit at a size of its own.
 */
@Composable
internal fun UserSignature(
    nodes: List<RichNode>,
    bodyStyle: TextStyle,
    onOpenBrowser: (String) -> Unit,
    onImageClick: (String) -> Unit,
    onQuoteRefClick: (InlineNode.QuoteRef) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (nodes.isEmpty() || LocalHideUserSignatures.current) return

    val layers = LocalPlazaLayers.current
    val scheme = MaterialTheme.colorScheme
    val appearance = if (layers.frostedGlass) {
        RichTextAppearance(
            linkColor = lerp(scheme.onSurfaceVariant, scheme.primary, 0.45f),
            strongFontWeight = FontWeight.Medium,
        )
    } else {
        LocalRichTextAppearance.current
    }
    Column(modifier) {
        HorizontalDivider(
            color = layers.divider.let { if (layers.frostedGlass) it.copy(alpha = it.alpha * 0.5f) else it },
            modifier = Modifier.padding(bottom = Spacing.sm),
        )
        CompositionLocalProvider(LocalRichTextAppearance provides appearance) {
            PostRichContent(
                nodes = nodes,
                onLinkClick = onOpenBrowser,
                onImageClick = onImageClick,
                onQuoteRefClick = onQuoteRefClick,
                textStyle = bodyStyle.asSignature().copy(color = scheme.onSurfaceVariant),
            )
        }
    }
}

/** Tappable only when the uid was actually parsed; a dead ripple would promise a screen we cannot open. */
internal fun Modifier.authorClickable(uid: Long?, onAuthorClick: (Long) -> Unit): Modifier =
    if (uid == null) this else clickable { onAuthorClick(uid) }

/**
 * A long press on a floor's header or foot opens its 1c panel.
 *
 * Put on those two and not on the card: the body and the signature are selectable text, and a
 * selection's long press does not consume the pointer, so a detector on the card timed out on the
 * same press and the panel rose over the selection the reader had just started — both fired, every
 * time. Nothing inside the header or the foot is selectable, so there the press means the panel.
 *
 * A `combinedClickable` on the whole floor would also intercept taps: a floor
 * whose tap does nothing would still ripple on every tap a reader makes while reading. A gesture
 * detector that listens only for the long press leaves the tap alone. Screen readers get the action
 * on the card as a whole, from [floorLongPressSemantics], beside the ⋯ that is always there.
 */
@Composable
internal fun Modifier.floorLongPress(onLongPress: (() -> Unit)?): Modifier {
    if (onLongPress == null) return this
    val haptics = LocalHapticFeedback.current
    val current by rememberUpdatedState(onLongPress)
    return pointerInput(Unit) {
        detectTapGestures(
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                current()
            },
        )
    }
}

/** The [floorLongPress] panel as a screen reader's long-click action, on the whole card. */
@Composable
internal fun Modifier.floorLongPressSemantics(onLongPress: (() -> Unit)?): Modifier {
    if (onLongPress == null) return this
    val current by rememberUpdatedState(onLongPress)
    val label = stringResource(Res.string.post_floor_actions)
    return semantics {
        onLongClick(label) {
            current()
            true
        }
    }
}

/** Thread actions share the replies' quiet, trailing pills. Unknown collection state stays absent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpeningPostActions(
    reactions: PostReactions?,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    collected: Boolean?,
    collectionCount: Int?,
    collectPending: Boolean,
    onCollect: () -> Unit,
    onReply: (() -> Unit)?,
    onMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val row: @Composable () -> Unit = {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(ReactionAction.Upvote, ReactionAction.ChickenLeg).forEach { action ->
                ReactionButton(action, reactions, pending, onReact, showZeroCount = true, compact = compact)
            }
            if (collected != null) {
                FloorActionButton(
                    icon = if (collected) PlazaIcons.Bookmark else PlazaIcons.BookmarkBorder,
                    label = if (collected) Res.string.post_collected_action else Res.string.post_collect_action,
                    count = collectionCount?.toString().orEmpty(),
                    selected = collected,
                    pending = collectPending,
                    onClick = onCollect.takeUnless { collectPending },
                    compact = compact,
                )
            }
            if (onReply != null) FloorActionButton(PlazaIcons.Reply, Res.string.post_reply_action, onClick = onReply, compact = compact)
            if (onMore != null) FloorMoreButton(onMore, compact = compact)
        }
    }
    if (compact) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp, content = row)
    } else {
        row()
    }
}

/**
 * The official opening post's compact action row: 点赞 and 投喂 with their tallies, then the
 * bookmark and ⋯ against the far edge. All reading layouts use quiet, transparent actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OriginalOpeningActions(
    reactions: PostReactions?,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    collected: Boolean?,
    collectionCount: Int?,
    collectPending: Boolean,
    onCollect: () -> Unit,
    onReply: (() -> Unit)?,
    onMore: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(ReactionAction.Upvote, ReactionAction.ChickenLeg).forEach { action ->
                val count = reactions?.countOf(action)?.toString()
                val text =
                    if (action == ReactionAction.ChickenLeg) {
                        listOfNotNull(stringResource(Res.string.post_reaction_feed), count).joinToString(" ")
                    } else {
                        count.orEmpty()
                    }
                OriginalReactionButton(
                    action = action,
                    text = text,
                    spent = reactions?.hasSpent(action) == true,
                    pending = pending == action,
                    onClick = if (reactions != null && pending == null) ({ onReact(action) }) else null,
                )
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (collected != null) {
                    FloorActionButton(
                        icon = if (collected) PlazaIcons.Bookmark else PlazaIcons.BookmarkBorder,
                        label = if (collected) Res.string.post_collected_action else Res.string.post_collect_action,
                        count = collectionCount?.toString().orEmpty(),
                        selected = collected,
                        pending = collectPending,
                        onClick = onCollect.takeUnless { collectPending },
                        compact = true,
                    )
                }
                if (onReply != null) FloorActionButton(PlazaIcons.Reply, Res.string.post_reply_action, onClick = onReply, compact = true)
                if (onMore != null) FloorMoreButton(onMore, compact = true)
            }
        }
    }
}

/** One transparent action of the official opening row, retaining its compact height. */
@Composable
private fun OriginalReactionButton(
    action: ReactionAction,
    text: String,
    spent: Boolean,
    pending: Boolean,
    onClick: (() -> Unit)?,
) {
    val scheme = MaterialTheme.colorScheme
    val content = if (spent) scheme.primary else scheme.onSurfaceVariant
    TextButton(
        onClick = onClick ?: {},
        enabled = onClick != null && !spent && !pending,
        colors =
        ButtonDefaults.textButtonColors(
            contentColor = content,
            disabledContentColor = if (spent) content else content.copy(alpha = 0.45f),
        ),
        shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 10.dp),
        modifier = Modifier.height(32.dp),
    ) {
        if (pending) {
            PlazaSpinner(modifier = Modifier.describedAsLoading(), strokeWidth = 2.dp, size = 16.dp)
        } else {
            PlazaIcon(action.icon(filled = spent), contentDescription = stringResource(action.labelRes()), modifier = Modifier.size(16.dp))
        }
        if (text.isNotEmpty()) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp, fontFeatureSettings = TABULAR_FIGURES),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 5.dp),
            )
        }
    }
}

/** A spent reaction stays accented and inert; the existing confirmation gate still owns spending. */
@Composable
private fun ReactionButton(
    action: ReactionAction,
    reactions: PostReactions?,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    showZeroCount: Boolean = false,
    compact: Boolean = false,
) {
    FloorActionButton(
        icon = action.icon(filled = reactions?.hasSpent(action) == true),
        label = action.labelRes(),
        count = reactions?.countOf(action)?.takeIf { showZeroCount || it > 0 }?.toString().orEmpty(),
        spent = reactions?.hasSpent(action) == true,
        pending = pending == action,
        onClick = if (reactions != null && pending == null) ({ onReact(action) }) else null,
        compact = compact,
    )
}

/**
 * Wrap complete buttons at large text sizes, keeping every action reachable.
 *
 * Right-aligned by default so the lower-left scrolling corridor stays clear of one-way upvotes;
 * [spreadActions] restores the split layout with reactions on the leading edge.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentFoot(
    reactions: PostReactions?,
    pending: ReactionAction?,
    onReact: (ReactionAction) -> Unit,
    onReply: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    spreadActions: Boolean = false,
    compact: Boolean = false,
) {
    val row: @Composable () -> Unit = {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            // Keep default actions physically right-aligned even in RTL so the lower-left scroll path stays clear.
            horizontalArrangement =
            if (spreadActions) {
                Arrangement.spacedBy(Spacing.xs)
            } else {
                Arrangement.Absolute.spacedBy(Spacing.xs, AbsoluteAlignment.Right)
            },
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ReactionButton(ReactionAction.Upvote, reactions, pending, onReact, compact = compact)
            ReactionButton(ReactionAction.ChickenLeg, reactions, pending, onReact, compact = compact)
            if (spreadActions) Spacer(Modifier.weight(1f))
            when {
                onEdit != null -> FloorActionButton(Icons.Default.Edit, Res.string.post_edit_action, onClick = onEdit, compact = compact)
                onReply != null -> FloorActionButton(PlazaIcons.Reply, Res.string.post_reply_action, onClick = onReply, compact = compact)
            }
            FloorMoreButton(onMore, compact = compact)
        }
    }
    if (compact) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp, content = row)
    } else {
        row()
    }
}

/** The same explicit entry to all floor actions remains available beside the quick actions. */
@Composable
private fun FloorMoreButton(onClick: () -> Unit, compact: Boolean = false) {
    FloorActionButton(PlazaIcons.MoreHoriz, Res.string.post_floor_actions, onClick = onClick, compact = compact)
}

/** Transparent Material buttons retain touch targets and accent completed or selected actions. */
@Composable
private fun FloorActionButton(
    icon: ImageVector,
    label: StringResource,
    count: String = "",
    spent: Boolean = false,
    selected: Boolean = false,
    pending: Boolean = false,
    onClick: (() -> Unit)?,
    /** The official floor's foot sits a step shorter than the 1.3.4 rows; see [OriginalCommentFoot]. */
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val accented = spent || selected
    val content = if (accented) scheme.primary else scheme.onSurfaceVariant
    val description = stringResource(label)
    TextButton(
        onClick = onClick ?: {},
        enabled = onClick != null && !spent && !pending,
        shape = CircleShape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = content,
            disabledContentColor = if (accented || pending) content else content.copy(alpha = 0.45f),
        ),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
        modifier = Modifier
            .height(if (compact) 30.dp else 44.dp)
            .widthIn(min = if (compact) 30.dp else 44.dp)
            .semantics { contentDescription = description },
    ) {
        if (pending) {
            PlazaSpinner(modifier = Modifier.describedAsLoading(), strokeWidth = 2.dp, size = 18.dp)
        } else {
            // ThumbUp fills almost its whole viewport, so use a smaller box to match the other
            // glyphs while keeping every button on the same minimum touch target.
            val glyphSize =
                if (compact) {
                    when (label) {
                        Res.string.post_reaction_like -> 14.dp
                        else -> 16.dp
                    }
                } else {
                    when (label) {
                        Res.string.post_reaction_like -> 16.dp
                        else -> 20.dp
                    }
                }
            val glyphOffset = when (label) {
                Res.string.post_reaction_like -> 1.dp
                Res.string.post_reply_action -> (-0.5).dp
                else -> 0.dp
            }
            PlazaIcon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(glyphSize).offset(y = glyphOffset),
            )
        }
        if (count.isNotEmpty()) {
            Text(count, style = footLabelStyle(), modifier = Modifier.padding(start = Spacing.xs))
        } else if (label == Res.string.post_reply_action || label == Res.string.post_edit_action) {
            Text(description, style = footLabelStyle(), modifier = Modifier.padding(start = 4.dp))
        }
    }
}

@Composable
private fun footLabelStyle(): TextStyle =
    MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = TABULAR_FIGURES)

/** Reading rows outline an unspent upvote; action-sheet tiles keep their filled glyphs. */
private fun ReactionAction.icon(filled: Boolean = true): ImageVector =
    when (this) {
        ReactionAction.Upvote -> if (filled) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp
        ReactionAction.ChickenLeg -> NodeSeekIcons.ChickenLeg
        ReactionAction.Dislike -> PlazaIcons.ThumbDown
    }

private fun ReactionAction.labelRes(): StringResource =
    when (this) {
        ReactionAction.Upvote -> Res.string.post_reaction_like
        ReactionAction.ChickenLeg -> Res.string.post_reaction_chicken
        ReactionAction.Dislike -> Res.string.post_reaction_dislike
    }

/** The floor a confirmation is asking about, and what it would spend on it. */
private data class ReactionConfirm(
    val content: PostContent,
    val commentId: Long,
    val action: ReactionAction,
)

/**
 * The one gate in front of an irreversible spend.
 *
 * Only 加鸡腿 and 反对 get one, matching the site: 点赞 costs nothing and is sent on the tap. The body
 * has to name the price: 反对 costs *two*, which is the kind of thing a reader discovers
 * afterwards if the dialog only says "确定吗".
 */
@Composable
private fun ReactionConfirmDialog(
    target: ReactionConfirm,
    freeChickenLegs: FreeChickenLegs?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val isChicken = target.action == ReactionAction.ChickenLeg
    // Only claim it is free when the site told us so; an unread quota says nothing either way, and
    // "免费" that turns out to have cost a chicken leg is the worse of the two mistakes.
    val free = isChicken && freeChickenLegs != null && freeChickenLegs.remaining > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            PlazaIcon(
                if (isChicken) NodeSeekIcons.ChickenLeg else PlazaIcons.ThumbDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                stringResource(
                    if (isChicken) Res.string.chicken_dialog_title else Res.string.dislike_dialog_title,
                ),
            )
        },
        text = {
            Text(
                when {
                    free ->
                        stringResource(
                            Res.string.chicken_dialog_body_free,
                            target.content.authorName,
                            freeChickenLegs.remaining,
                        )

                    isChicken -> stringResource(Res.string.chicken_dialog_body, target.content.authorName)

                    else -> stringResource(Res.string.dislike_dialog_body)
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(
                        if (isChicken) Res.string.chicken_dialog_confirm else Res.string.dislike_dialog_confirm,
                    ),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    )
}

@Composable
private fun CommentPinDialog(pinned: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AdaptiveAlertDialog(
        onDismiss = onDismiss,
        icon = PlazaIcons.PushPin,
        title = stringResource(if (pinned) Res.string.post_pin_action else Res.string.post_unpin_action),
        message = stringResource(if (pinned) Res.string.post_pin_body else Res.string.post_unpin_body),
        confirmLabel = stringResource(if (pinned) Res.string.post_pin_confirm else Res.string.post_unpin_action),
        onConfirm = onConfirm,
        dismissLabel = stringResource(Res.string.action_cancel),
    )
}

/**
 * What a floor's 1c panel can do besides the three marks, as that floor's own row already wired it.
 *
 * Built with the row, which knows the floor's author, page and available actions.
 */
private class FloorActions(
    val content: PostContent,
    val onReply: (() -> Unit)?,
    val onQuote: (() -> Unit)?,
    val onEdit: (() -> Unit)?,
    /** Only the opening post offers the thread title for copying. */
    val postTitle: String? = null,
    /** Only segmented long opening posts offer a full-body free-selection dialog. */
    val onSelectBody: (() -> Unit)? = null,
    val onViewConversation: (() -> Unit)? = null,
)

/**
 * 楼层互动 (1c): the floor quoted at the top, its three marks as tiles that say what each costs, and
 * the floor's other actions as a list.
 *
 * The set is the site's and fixed — 点赞 / 投喂鸡腿 / 点踩, then 回复 (编辑 on your own floor) and 引用
 * — with copying for the floor's text and, on the opening post, the thread title. A tile only asks
 * for the mark: [onReact] closes the panel and goes through the same gates the row does, so 投喂
 * and 点踩 still stop at their confirmations and a signed-out reader still goes to sign in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FloorActionSheet(
    content: PostContent,
    actions: FloorActions,
    pending: ReactionAction?,
    freeChickenLegs: FreeChickenLegs?,
    onDismiss: () -> Unit,
    onReact: (ReactionAction) -> Unit,
    onSelectTitle: (String) -> Unit,
    /** 分享为图片; null where this platform has no share sheet, or while one is already being drawn. */
    onShareImage: (() -> Unit)? = null,
    onPin: (() -> Unit)? = null,
) {
    val copy = rememberClipboardCopy()
    val copied = stringResource(Res.string.post_body_copied)
    val notes = LocalUserNotes.current
    PlazaSheet(
        onDismiss = onDismiss,
        sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                // A landscape phone, a split screen or a large text size is shorter than the panel,
                // and the sheet only clips what it cannot show — 复制正文 and the note under it
                // were simply out of reach there. The sheet hands the scroll its drag first.
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.md, end = Spacing.md, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // The panel's head: whose floor this is, and the first line of it, so the reader knows
            // what they are marking.
            QuotePreview(
                title = listOfNotNull(content.authorName, content.floor).joinToString(" · "),
                excerpt = content.nodes.excerpt(),
                leading = { UserAvatar(url = content.avatarUrl, name = content.authorName, size = FloorSheetAvatar) },
            )
            // One height for the three, since a label or a price may take a second line.
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                listOf(ReactionAction.Upvote, ReactionAction.ChickenLeg, ReactionAction.Dislike).forEach { action ->
                    val reactions = content.reactions
                    ReactionTile(
                        action = action,
                        count = reactions?.countOf(action),
                        price = action.price(freeChickenLegs),
                        spent = reactions?.hasSpent(action) == true,
                        pending = pending == action,
                        // Same rule as the row: tallies never read are marks we cannot say are unspent.
                        onClick = if (reactions != null && pending == null) ({ onReact(action) }) else null,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }
            }
            val rows =
                buildList {
                    onPin?.let {
                        add(Triple(PlazaIcons.PushPin, stringResource(if (content.isPinned) Res.string.post_unpin_action else Res.string.post_pin_action), it))
                    }
                    actions.onEdit?.let { add(Triple(Icons.Default.Edit, stringResource(Res.string.post_edit_action), it)) }
                        ?: actions.onReply?.let {
                            add(Triple(PlazaIcons.Reply, stringResource(Res.string.post_reply_to, content.authorName), it))
                        }
                    actions.onQuote?.let {
                        add(Triple(PlazaIcons.FormatQuote, stringResource(Res.string.post_quote_floor), it))
                    }
                    actions.onViewConversation?.let {
                        add(Triple(PlazaIcons.Forum, stringResource(Res.string.post_nested_view_conversation), it))
                    }
                    actions.postTitle?.takeIf { it.isNotBlank() }?.let { title ->
                        add(
                            Triple(PlazaIcons.Title, stringResource(Res.string.post_copy_title)) {
                                onSelectTitle(title)
                            },
                        )
                    }
                    actions.onSelectBody?.let { selectBody ->
                        add(
                            Triple(PlazaIcons.Title, stringResource(Res.string.post_select_and_copy_body), selectBody),
                        )
                    }
                    // The whole floor, code and lists and tables included — see [copyableText]. A floor
                    // with no text at all (a picture, a poll) has nothing to offer here: a row that
                    // copied an empty string, or only a picture's address, would still say it had
                    // copied the body.
                    if (content.nodes.hasCopyableText()) {
                        val bodyText = content.nodes.copyableText()
                        add(
                            Triple(PlazaIcons.ContentCopy, stringResource(Res.string.post_copy_body)) {
                                copy("post", bodyText, copied)
                            },
                        )
                    }
                    onShareImage?.let {
                        add(Triple(PlazaIcons.Image, stringResource(Res.string.post_share_image), it))
                    }
                    // 备注 is about other people; a note on yourself has nobody to remind.
                    val uid = content.authorUid
                    if (uid != null && !content.isMine) {
                        add(
                            Triple(PlazaIcons.Badge, stringResource(Res.string.user_note_action)) {
                                notes.edit(uid, content.authorName)
                            },
                        )
                    }
                }
            Column {
                rows.forEachIndexed { index, (icon, label, action) ->
                    GroupedListItem(
                        first = index == 0,
                        last = index == rows.lastIndex,
                        onClick = {
                            onDismiss()
                            action()
                        },
                        leadingContent = { PlazaIcon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                        headlineContent = {
                            Text(label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium))
                        },
                        // Three short verbs under the tiles, a step under a settings page's 56dp rows.
                        // 3a draws them at 44; an interactive list row keeps Material's 48dp target.
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        modifier = Modifier.heightIn(min = Sizes.minTouchTarget),
                    )
                }
            }
            Text(
                text = stringResource(Res.string.post_reaction_irreversible),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * One mark as a tile: glyph, name and tally, and under them what it costs — 免费, 今日免费 N 次, 扣 2
 * 鸡腿 — or 已表态 once spent. The price is on the tile because the tile is where the choice is made;
 * the confirmation still says it again before anything is spent.
 */
@Composable
private fun ReactionTile(
    action: ReactionAction,
    count: Int?,
    price: String,
    spent: Boolean,
    pending: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val (container, ink) =
        when (action) {
            ReactionAction.Upvote -> scheme.primaryContainer to scheme.onPrimaryContainer
            ReactionAction.ChickenLeg -> scheme.tertiaryContainer to scheme.onTertiaryContainer
            ReactionAction.Dislike -> scheme.surfaceContainerHigh to scheme.onSurface
        }
    TonalTile(
        onClick = onClick ?: {},
        containerColor = container,
        contentColor = ink,
        enabled = onClick != null && !spent && !pending,
        border = LocalPlazaLayers.current.cardBorderStroke,
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier,
    ) {
        if (pending) {
            PlazaSpinner(modifier = Modifier.describedAsLoading(), strokeWidth = 2.dp, size = ReactionTileIcon)
        } else {
            PlazaIcon(action.icon(), contentDescription = null, modifier = Modifier.size(ReactionTileIcon))
        }
        // Two lines for the label and the price rather than one: a third of a phone's width holds
        // 点赞 and 扣 2 鸡腿, but not "Send a drumstick" or "Costs 2 drumsticks", and the price is the
        // thing this tile is here to say.
        //
        // The tally always has a line of its own under the label. It used to share the label's line
        // in a FlowRow and wrap under it when too wide, but the panel gives the three tiles one height
        // through IntrinsicSize.Min, and measured that way the FlowRow came out a line short whenever
        // it wrapped: at 360dp a four-digit 投喂 tally pushed 今日免费 1 次 out through the bottom of
        // its tile. A Column's intrinsic height is just its lines, so the tiles grow with it — and the
        // three are built alike whatever their tallies, where the FlowRow could put one tally beside
        // its label and the next one under it.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(action.labelRes()),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            count?.let {
                Text(
                    it.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                    maxLines = 1,
                )
            }
        }
        Text(
            text = if (spent) stringResource(Res.string.post_reaction_spent) else price,
            style = MaterialTheme.typography.labelSmall,
            color = if (action == ReactionAction.Dislike) scheme.onSurfaceVariant else ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The floor's face at the head of the 楼层互动 panel, as 3a draws it. */
private val FloorSheetAvatar = 24.dp

/** A mark's glyph on its tile, as 3a draws it: a hair under Material's 24. */
private val ReactionTileIcon = 22.dp

/**
 * What a mark costs, as the tile states it.
 *
 * 投喂 is only called free when the site said today's allowance covers it; an unread quota says the
 * full price, which is what the confirmation says in the same case.
 */
@Composable
private fun ReactionAction.price(freeChickenLegs: FreeChickenLegs?): String =
    when {
        this == ReactionAction.Upvote -> stringResource(Res.string.post_reaction_free)

        this == ReactionAction.ChickenLeg && freeChickenLegs != null && freeChickenLegs.remaining > 0 ->
            stringResource(Res.string.post_reaction_free_today, freeChickenLegs.remaining)

        else -> stringResource(Res.string.post_reaction_cost, chickenLegCost)
    }

/**
 * The header's badge chips: everything the parser read, with 楼主 prepended when the page marked
 * the author as OP some other way (the opening post itself carries no `is-poster` span on page 1
 * of some templates). Capped at three plus a +N chip — see [RoleBadgeRow].
 */
@Composable
internal fun FloorBadges(content: PostContent, hasAccountLevel: Boolean = false) {
    val opLabel = stringResource(Res.string.post_badge_original_poster)
    val labels =
        if (content.isOriginalPoster && content.badges.none { it == opLabel }) {
            listOf(opLabel) + content.badges
        } else {
            content.badges
        }
    val remaining = if (hasAccountLevel) labels.filterNot { ACCOUNT_LEVEL_BADGE.matches(it) } else labels
    if (remaining.isNotEmpty()) RoleBadgeRow(remaining)
}

private val ACCOUNT_LEVEL_BADGE = Regex("Lv\\.?\\s*\\d+", RegexOption.IGNORE_CASE)

/** Match stable keys rather than indices, which can still describe the previous prepended window. */
internal fun PostDetailUiState.visibleReplyAuthorUids(
    keys: Set<Any>,
    index: ReadingIndex = readingIndex ?: ReadingIndex(this),
): Set<Long> = keys.flatMapTo(mutableSetOf()) { key ->
    val slot = index.positions[key] ?: return@flatMapTo emptyList()
    val commentIndex = index.visibleIndices.getOrNull(slot) ?: return@flatMapTo emptyList()
    val comment = comments[commentIndex]
    val floorNumber = NodeSeekSite.parseFloorNumber(comment.floor)
    val nested =
        if (nestedReplyMode != NestedReplyMode.OFF && !onlyAuthor && floorNumber != null && !isCrossPageHotCopy(commentIndex)) {
            index.nestedGraph.inlinePodChildren(floorNumber).take(2).map(NestedReplyEntry::comment)
        } else {
            emptyList()
        }
    (listOf(comment) + nested).mapNotNull { item ->
        item.authorUid?.takeIf { it > 0 && (!item.isBlocked || showBlockedContent) }
    }
}

/**
 * The floor's time, and after it the dashed-underline 已编辑 marker (b1 §8).
 *
 * A [FlowRow], so at a large text size the marker moves under the time whole instead of both being
 * folded into columns a word wide.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FloorTimeLine(
    content: PostContent,
    modifier: Modifier = Modifier,
) {
    if (content.createdAtText == null && !content.isEdited) return
    FlowRow(
        modifier = modifier,
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.End),
    ) {
        content.createdAtText?.let { MetaText(siteTimeLabel(it)) }
        if (content.isEdited) {
            if (content.createdAtText != null) MetaText("·")
            EditedMarker(content)
        }
    }
}

/**
 * 已编辑, and after it the moment — `编辑于 5min ago`, the same claim the site prints.
 *
 * The time is dropped rather than invented when the page did not carry one: some floors carry a bare
 * marker, and "编辑于" with nothing after it would read as a truncation.
 */
@Composable
private fun EditedMarker(content: PostContent) {
    val plain = stringResource(Res.string.post_edited)
    val label = content.editedAtText?.let { stringResource(Res.string.post_edited_at, siteTimeLabel(it)) } ?: plain
    // The absolute stamp is the accessible name where the page gave one — a relative label read
    // aloud out of context ("5min ago", from a screen opened ten minutes back) dates itself.
    // Without one, the drawn label is spoken.
    val spoken = content.editedAtTitle?.let { stringResource(Res.string.post_edited_at, it) } ?: label
    val underline = MaterialTheme.colorScheme.outlineVariant
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
        Modifier
            .semantics { contentDescription = spoken }
            .drawBehind {
                // TextDecoration has no dashed variant, so the spec's dashed underline is drawn.
                val y = size.height - 0.5.dp.toPx()
                drawLine(
                    color = underline,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())),
                )
            },
    )
}

/**
 * The context the reply editor opens with.
 *
 * `null` for a floor with no number — an answer that says "回复 #" answers nothing, and the editor
 * handles a missing target perfectly well by opening empty.
 */
private fun PostContent.toFloorReference(): FloorReference? {
    val number = floor?.trimStart('#')?.toIntOrNull() ?: return null
    return FloorReference(
        floor = number,
        author = authorName,
        excerpt = nodes.excerpt(),
        // The absolute timestamp, not the "3小时前" one: the quote outlives the moment it was written.
        postedAt = createdAtTitle,
    )
}

/**
 * The floor's readable text, in full.
 *
 * Deliberately not truncated here: the same string is the chip's label, the preview's quote block
 * *and* the blockquote that goes on the wire, and only the first of those wants to be short. The
 * chip ellipsizes at render time; publishing a quote cut to 40 characters with a `…` would put a
 * mangled quote into a real thread the moment the comment endpoint is wired up.
 */
private fun List<RichNode>.excerpt(): String = mapNotNull { node ->
    when (node) {
        is RichNode.Paragraph -> node.inlines.plainText()
        is RichNode.Heading -> node.inlines.plainText()
        else -> null
    }?.trim()?.takeIf(String::isNotBlank)
}.joinToString("\n")

private fun List<InlineNode>.plainText(): String = joinToString("") { inline ->
    when (inline) {
        is InlineNode.Text -> inline.text
        is InlineNode.Link -> inline.text
        else -> ""
    }
}

/**
 * The floor number and any labels NodeSeek placed next to it.
 *
 * The site draws only the glyph — an `svg` with `title="置顶"` — so the word travels as the icon's
 * accessible name here: "2楼" on its own neither reads nor looks pinned.
 */
@Composable
internal fun FloorLabel(content: PostContent) {
    val floor = content.floor ?: return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (content.isPinned) {
            PlazaIcon(
                imageVector = PlazaIcons.PushPin,
                contentDescription = stringResource(Res.string.post_badge_pinned),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp),
            )
        }
        if (content.isHot) HotReplyBadge()
        Text(
            text = stringResource(Res.string.post_floor_number, floor.removePrefix("#")),
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HotReplyBadge() {
    val label = stringResource(Res.string.post_badge_hot)
    BadgeChip(
        text = "HOT",
        tone = BadgeTone.Caution,
        modifier = Modifier.clearAndSetSemantics { contentDescription = label },
    )
}

/** A new footer must not copy every reply key when an append starts or finishes. */
internal fun PostDetailUiState.readingItemKeys(reading: ReadingIndex): List<Any> {
    val openingSegments = reading.openingSegments
    val openingCount = openingSegments.size
    val headerCount = reading.headerItemCount
    val keys = reading.keys
    val footer = when {
        isAppending -> "appending"
        showReadingEnd -> "thread-end"
        else -> null
    }
    return object : AbstractList<Any>() {
        override val size = headerCount + keys.size + (if (footer != null) 1 else 0)

        override fun get(index: Int): Any = when {
            index < openingCount -> openingSegments[index].key
            index == openingCount -> "comments-header"
            footer != null && index == lastIndex -> footer
            else -> keys[index - headerCount]
        }

        override fun indexOf(element: Any): Int = when {
            element == "body" -> 0

            element == "comments-header" -> openingCount

            footer != null && element == footer -> lastIndex

            element is String && element.startsWith("body:") ->
                element.removePrefix("body:").toIntOrNull()?.takeIf { it in 1 until openingCount } ?: -1

            else -> reading.positions[element]?.plus(headerCount) ?: -1
        }
    }
}

private data class PrependAnchor(val page: Int, val key: Any, val offset: Int)

/** The floor with [commentId] among what is loaded, the opening post included. */
private fun PostDetailUiState.contentWithId(commentId: Long?): PostContent? =
    commentId?.let { id -> body?.takeIf { it.commentId == id } ?: comments.firstOrNull { it.commentId == id } }

/** The mark in flight on [content], if any — only one floor at a time can have one. */
private fun PostDetailUiState.pendingReactionFor(content: PostContent): ReactionAction? =
    pendingReaction?.takeIf { it.commentId == content.commentId }?.action

/** The last row of the list — the newest floor when the last page is loaded. */
private fun PostDetailUiState.lastItemIndex(reading: ReadingIndex): Int =
    (reading.headerItemCount + reading.visibleIndices.size - 1).coerceAtLeast(0)

/**
 * The row holding the highest loaded floor number. Usually identical to [lastItemIndex], except in
 * [NestedReplyMode.GROUPED] when the newest reply was folded into an earlier root floor's pod.
 */
private fun PostDetailUiState.latestFloorItemIndex(reading: ReadingIndex): Int =
    reading.loadedFloor
        .takeIf { it > 0 }
        ?.let { indexOfFloor(it, reading) }
        ?: lastItemIndex(reading)

/** True site page of [floorNumber], used when parking a return pill so page boundaries stay exact. */
private fun PostDetailUiState.originPageOfFloor(
    floorNumber: Int,
    fallback: Int,
): Int {
    if (floorNumber <= 0) return 1
    val index = comments.indices.firstOrNull { matchesFloor(it, floorNumber) }
    if (index != null) {
        return commentSourcePages.getOrNull(index)
            ?: commentPages.getOrNull(index)
            ?: NodeSeekSite.pageOfFloor(floorNumber)
    }
    return NodeSeekSite.pageOfFloor(floorNumber).takeIf { it > 0 } ?: fallback
}

private val PostDetailUiState.showReadingEnd: Boolean
    get() = comments.isNotEmpty() && !hasNextPage && !isLoading && !isScanningAuthor && authorScanError == null && error == null

/**
 * Whether 以下是新回复 belongs above the visible row at [slot]: the first loaded floor at or past
 * [PostDetailUiState.firstNewFloor]. "At or past" because the floor it names may have been deleted,
 * and the line still belongs above whatever came after it.
 */
private fun PostDetailUiState.startsNewReplies(slot: Int, reading: ReadingIndex): Boolean {
    val first = firstNewFloor ?: return false
    if (reading.treeRows.getOrNull(slot)?.depth?.let { it > 0 } == true) return false
    val index = reading.visibleIndices[slot]
    if (isFeaturedReply(index)) return false
    val number = NodeSeekSite.parseFloorNumber(comments[index].floor) ?: return false
    if (number < first) return false
    val previousSlot = (slot - 1 downTo 0).firstOrNull { candidate ->
        !isFeaturedReply(reading.visibleIndices[candidate]) &&
            reading.treeRows.getOrNull(candidate)?.depth?.let { it > 0 } != true
    }
    val previous = previousSlot?.let { NodeSeekSite.parseFloorNumber(comments[reading.visibleIndices[it]].floor) }
    // The top of a window that starts mid-thread: only where the new floors begin, not wherever a
    // jump happened to land among them.
    if (previous == null) return previousSlot == null && NodeSeekSite.pageOfFloor(first) == NodeSeekSite.pageOfFloor(number)
    return previous < first
}

/**
 * A wavy rule with 以下是新回复 across it — where this visit's unseen floors begin.
 *
 * Material has no wavy divider; the wave is Expressive's [LinearWavyProgressIndicator], pinned full
 * with no track. [WavyProgressIndicatorDefaults.indicatorAmplitude] flattens the wave at 100%, so
 * the amplitude is held at full, and the speed is zero so a reading list has nothing crawling in it.
 * Swap this for a real divider component if Material ever ships one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewRepliesDivider() {
    val color = MaterialTheme.colorScheme.primary
    val wave: @Composable RowScope.() -> Unit = {
        LinearWavyProgressIndicator(
            progress = { 1f },
            modifier = Modifier.weight(1f),
            color = color,
            trackColor = Color.Transparent,
            stopSize = 0.dp,
            amplitude = { 1f },
            waveSpeed = 0.dp,
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ThreadContentInset, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        wave()
        Text(
            text = stringResource(Res.string.post_new_replies_divider),
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
        wave()
    }
}

/** A deleted floor lands on the next surviving reply instead of the start of its server page. */
private fun PostDetailUiState.indexAtOrAfterFloor(number: Int, page: Int, reading: ReadingIndex): Int? {
    val exact = indexOfFloor(number, reading)
    if (exact != null) return exact
    val next = reading.visibleIndices.indices.asSequence()
        .filter { slot ->
            val index = reading.visibleIndices[slot]
            !isCrossPageHotCopy(index) && (commentPages.getOrNull(index) ?: firstLoadedPage) >= page
        }
        .mapNotNull { slot ->
            val nextFloor = reading.floors[slot]
            nextFloor?.takeIf { it >= number }?.let { slot to it }
        }
        .minByOrNull { it.second }
    return next?.first?.plus(reading.headerItemCount)
}

/** Mirrors [ThreadList]'s item order so a quote reference can scroll to the floor it points at. */
private fun PostDetailUiState.indexOfFloor(number: Int, reading: ReadingIndex): Int? {
    if (number == 0) return 0.takeIf { firstLoadedPage == 1 && !onlyAuthor }
    return reading.floorPositions[number]?.plus(reading.headerItemCount)
}

/**
 * The list index where [page] starts, or null when no loaded comment belongs to it yet. `>=` rather
 * than `==` so a page whose comments were all deleted resolves to the next page instead of nowhere.
 *
 * The slice's first page resolves to the first comment rather than to the top of the list: the title
 * and the opening post sit above every page, and a reader who asked for page 12 asked for its floors,
 * not for the post they have already read. Page 1 keeps the whole top, which is where it begins.
 */
internal fun PostDetailUiState.firstIndexOfPage(page: Int, reading: ReadingIndex): Int? {
    if (page <= firstLoadedPage) return if (firstLoadedPage > 1) reading.headerItemCount else 0
    val slot =
        if (reading.treeRows.isNotEmpty()) {
            fun pageAt(slotIndex: Int): Int =
                commentPages.getOrNull(reading.visibleIndices[slotIndex]) ?: firstLoadedPage
            val slots = reading.visibleIndices.indices
            val effectivePage = slots
                .asSequence()
                .filter { !isCrossPageHotCopy(reading.visibleIndices[it]) }
                .map(::pageAt)
                .filter { it >= page }
                .minOrNull()
            if (effectivePage != null) {
                slots.firstOrNull {
                    !isCrossPageHotCopy(reading.visibleIndices[it]) &&
                        reading.treeRows.getOrNull(it)?.depth == 0 &&
                        pageAt(it) == effectivePage
                } ?: slots.firstOrNull {
                    !isCrossPageHotCopy(reading.visibleIndices[it]) && pageAt(it) == effectivePage
                }
            } else {
                null
            }
        } else {
            reading.visibleIndices.indexOfFirst { (commentPages.getOrNull(it) ?: firstLoadedPage) >= page }
                .takeIf { it >= 0 }
        }
    return slot?.plus(reading.headerItemCount)
}

/**
 * A bar standing in for the posting time, in a box exactly as tall as the line it replaces.
 *
 * The height matters and the bar's own does not: the author's name is centred against this column,
 * so a placeholder even a dp off centres the name a dp high and drops it into place the moment the
 * thread arrives — one visible step, in an element the reader has just watched fly across the
 * screen.
 *
 * The height comes from the style the real line is drawn in, so it follows the reading-size
 * preference along with the text it stands in for. A single-line [MetaText] is exactly its style's
 * `lineHeight` tall.
 */
@Composable
private fun MetaLinePlaceholder() {
    val lineHeight = with(LocalDensity.current) {
        MaterialTheme.typography.labelSmall.lineHeight.toDp()
    }
    Box(Modifier.height(lineHeight), contentAlignment = Alignment.CenterStart) {
        SkeletonBar(0.22f, 10.dp)
    }
}

/**
 * The skeleton for a thread nothing told us anything about — a notification, a deep link, a cold
 * start straight into a restored destination.
 *
 * Grey all the way down, because grey is the only honest thing this screen can draw when it is
 * holding no facts. Nothing is in flight either, so unlike its sibling above this one owes the
 * final layout nothing.
 */
@Composable
private fun UnopenedThreadSkeleton() {
    Column(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(horizontal = ThreadContentInset, vertical = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            SkeletonBar(0.92f, 22.dp)
            SkeletonBar(0.55f, 22.dp)
            SkeletonBar(0.18f, 18.dp)
        }
        HorizontalDivider(color = LocalPlazaLayers.current.divider)
        FloorRow {
            FloorHeaderPlaceholder()
            listOf(0.98f, 0.94f, 0.99f, 0.62f).forEach { SkeletonBar(it, 14.dp) }
        }
        CommentSkeletons()
    }
}

/** Loading floors use the same header and full-width text edges as the content they replace. */
@Composable
private fun CommentSkeletons() {
    Column(Modifier.padding(top = Spacing.sm + 40.dp)) {
        repeat(3) {
            FloorRow {
                FloorHeaderPlaceholder()
                SkeletonBar(0.95f, 14.dp)
                SkeletonBar(0.65f, 14.dp)
            }
        }
    }
}

@Composable
private fun FloorHeaderPlaceholder() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(ThreadAvatarSize).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            SkeletonBar(0.35f, 12.dp)
            SkeletonBar(0.22f, 10.dp)
        }
    }
}

// -------------------------------------------------------------------------------------------------

private fun previewContent(
    floor: String,
    author: String,
    text: String,
    op: Boolean = false,
    quote: Pair<String, String>? = null,
) = PostContent(
    commentId = floor.hashCode().toLong(),
    floor = floor,
    authorName = author,
    authorUid = 1,
    avatarUrl = null,
    isOriginalPoster = op,
    badges = emptyList(),
    createdAtText = "47分钟前",
    createdAtTitle = null,
    categoryTitle = "日常",
    nodes =
    listOf(
        RichNode.Paragraph(
            buildList {
                quote?.let { (name, target) ->
                    add(InlineNode.QuoteRef(name = name, floor = target, url = "/post-1$target"))
                }
                add(InlineNode.Text(text))
            },
        ),
    ),
)

internal val previewState =
    PostDetailUiState(
        title = "为啥nodequality复制格式非常慢，是电脑问题还是怎么回事",
        body =
        previewContent(
            floor = "#0",
            author = "花田错不错",
            text = "nodequality出来的结果，复制格式，后台等了半个小时都没复制好，因为一直没有显示文件下载。",
            op = true,
        ),
        comments =
        listOf(
            previewContent("#1", "jkjoy", "服务器原因吧"),
            previewContent("#2", "linda", "你自己的问题，自查"),
            previewContent("#3", "zhh123", "你试试前台等"),
            previewContent(
                "#4",
                "花田错不错",
                " 只等了几分钟，等不及就后台了",
                op = true,
                quote = "zhh123" to "#3",
            ),
        ),
    )

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "Post detail")
@Composable
private fun PostDetailPreview() {
    PlazaTheme {
        PostDetailScreen(
            state = previewState,
            postUrl = "https://www.nodeseek.com/post-1-1",
            onBack = {},
            onOpenBrowser = {},
            onVerify = {},
            onImageClick = {},
            onRetry = {},
            onLoadMore = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "Post detail · dark")
@Composable
private fun PostDetailDarkPreview() {
    PlazaTheme(darkTheme = true) {
        PostDetailScreen(
            state = previewState,
            postUrl = "https://www.nodeseek.com/post-1-1",
            onBack = {},
            onOpenBrowser = {},
            onVerify = {},
            onImageClick = {},
            onRetry = {},
            onLoadMore = {},
        )
    }
}

/**
 * Every block image in the thread, in reading order and without duplicates.
 *
 * Reading order is what makes the viewer's "2 / 4" mean anything: it has to match the order the images
 * appear while scrolling, so a tap on the third screenshot opens page three. Inline stickers are left
 * out — nobody opens a full-screen viewer for an emoji.
 *
 * Collapsed floors contribute nothing, for the same reason: paging past a hidden floor's screenshot
 * would show the reader exactly what the block spared them.
 */
internal fun PostDetailUiState.imageUrls(): List<String> =
    (listOfNotNull(body) + comments)
        .filter { showBlockedContent || !it.isBlocked }
        .flatMap { content -> content.nodes.imageUrls() }
        .distinct()

/**
 * Picks the gallery handed to the image viewer for a tapped [url].
 *
 * Inside an open conversation sheet, cross-page floors from [peekedFloors] are not part of the
 * main thread's [imageUrls]; scoping the gallery to that conversation (or falling back to a single
 * image when [url] is not in the loaded list) prevents the viewer from snapping to the thread's
 * first unrelated image.
 */
internal fun PostDetailUiState.imageGalleryFor(url: String): List<String> {
    val sheet = conversationSheet
    if (sheet != null) {
        val graph = readingIndex?.nestedGraph ?: ReadingIndex(this).nestedGraph
        val root = graph.rootOf(sheet.rootFloor)
        val contents =
            listOfNotNull(graph.floorContentByNumber[root]?.content) +
                graph.conversationChildren(root).map(NestedReplyEntry::comment)
        val sheetImages =
            contents
                .filter { showBlockedContent || !it.isBlocked }
                .flatMap { it.nodes.imageUrls() }
                .distinct()
        if (url in sheetImages) return sheetImages
    }
    val threadImages = readingIndex?.images ?: imageUrls()
    return if (url in threadImages) threadImages else listOf(url)
}

private fun List<RichNode>.imageUrls(): List<String> =
    flatMap { node ->
        when (node) {
            is RichNode.BlockImage -> listOf(node.url)

            is RichNode.Quote -> node.children.imageUrls()

            is RichNode.ListBlock -> node.items.flatMap { it.imageUrls() }

            // Cell thumbnails open the same viewer, so they page with everything else. Left out,
            // a tapped screenshot was "not in the list" and the viewer fell back to page one —
            // every image in a layout table opened as the post's first badge.
            is RichNode.Table ->
                node.content.flatten().flatMap { cell ->
                    cell.filterIsInstance<InlineNode.Image>().map { it.url }
                }

            is RichNode.Tabs -> node.tabs.flatMap { it.children.imageUrls() }

            // A 折叠 is where a 测评 files its 三网测速 screenshots — post-910421 is three of them.
            // Left out, every image inside one was "not in the list" and opened as page one, the
            // same way a table cell's did before the branch above existed. Counted whether or not
            // the fold is open: what the reader tapped has to be findable, and a viewer that paged
            // past the images of a fold it was opened from would be counting a different post.
            is RichNode.Fold -> node.children.imageUrls()

            else -> emptyList()
        }
    }

@Suppress("UnusedPrivateMember")
@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "Post detail · skeleton")
@Composable
private fun PostDetailSkeletonPreview() {
    PlazaTheme { UnopenedThreadSkeleton() }
}

@Suppress("UnusedPrivateMember")
@Preview(showBackground = true, widthDp = 360, heightDp = 400, name = "Post detail · loading spinner")
@Composable
private fun LoadingStatePreview() {
    PlazaTheme { LoadingState() }
}
