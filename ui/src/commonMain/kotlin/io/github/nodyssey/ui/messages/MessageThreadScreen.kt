package io.github.nodyssey.ui.messages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.NodeSeekStickers
import io.github.nodyssey.data.MessageConversation
import io.github.nodyssey.data.MessageRecovery
import io.github.nodyssey.data.composer.ImageAttachment
import io.github.nodyssey.data.composer.PickedImage
import io.github.nodyssey.data.contentPreview
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.SiteErrorState
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.common.shortMessage
import io.github.nodyssey.ui.common.siteErrorRecovery
import io.github.nodyssey.ui.common.webViewUrl
import io.github.nodyssey.ui.composer.AttachmentTray
import io.github.nodyssey.ui.composer.HostedImagePickerSheet
import io.github.nodyssey.ui.composer.NodeSeekEmojiPanel
import io.github.nodyssey.ui.composer.rememberImagePicker
import io.github.nodyssey.ui.composer.rememberReplyKeyboardInsetDp
import io.github.nodyssey.ui.composer.rememberStickerPictures
import io.github.nodyssey.ui.notifications.previewText
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_back
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_copy
import io.github.nodyssey.ui.resources.action_more
import io.github.nodyssey.ui.resources.action_open_in_browser
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.action_sign_in
import io.github.nodyssey.ui.resources.action_verify
import io.github.nodyssey.ui.resources.composer_image_default_name
import io.github.nodyssey.ui.resources.message_bubble_actions
import io.github.nodyssey.ui.resources.message_copied
import io.github.nodyssey.ui.resources.message_discard_failed
import io.github.nodyssey.ui.resources.message_draft_save_failed
import io.github.nodyssey.ui.resources.message_input_hint
import io.github.nodyssey.ui.resources.message_new_messages
import io.github.nodyssey.ui.resources.message_quote_action
import io.github.nodyssey.ui.resources.message_quote_chip
import io.github.nodyssey.ui.resources.message_quote_chip_mine
import io.github.nodyssey.ui.resources.message_quote_remove
import io.github.nodyssey.ui.resources.message_retry_later
import io.github.nodyssey.ui.resources.message_send
import io.github.nodyssey.ui.resources.message_status_failed
import io.github.nodyssey.ui.resources.message_status_sending
import io.github.nodyssey.ui.resources.message_status_sent
import io.github.nodyssey.ui.resources.message_status_uncertain
import io.github.nodyssey.ui.resources.message_sync_paused
import io.github.nodyssey.ui.resources.message_thread_empty
import io.github.nodyssey.ui.resources.message_thread_note_add
import io.github.nodyssey.ui.resources.message_thread_note_edit
import io.github.nodyssey.ui.resources.message_thread_note_empty
import io.github.nodyssey.ui.resources.message_thread_note_section
import io.github.nodyssey.ui.resources.message_thread_open_space
import io.github.nodyssey.ui.resources.message_thread_profile
import io.github.nodyssey.ui.resources.message_thread_profile_caution
import io.github.nodyssey.ui.resources.message_thread_subtitle
import io.github.nodyssey.ui.resources.message_thread_title_unknown
import io.github.nodyssey.ui.resources.message_tool_customize
import io.github.nodyssey.ui.resources.message_tools
import io.github.nodyssey.ui.resources.messages_scam_caution_general
import io.github.nodyssey.ui.resources.messages_scam_caution_summary
import io.github.nodyssey.ui.resources.messages_scam_caution_title
import io.github.nodyssey.ui.resources.messages_scam_details
import io.github.nodyssey.ui.resources.messages_scam_warning_both
import io.github.nodyssey.ui.resources.messages_scam_warning_both_summary
import io.github.nodyssey.ui.resources.messages_scam_warning_low_level
import io.github.nodyssey.ui.resources.messages_scam_warning_low_level_summary
import io.github.nodyssey.ui.resources.messages_scam_warning_new_account
import io.github.nodyssey.ui.resources.messages_scam_warning_new_account_summary
import io.github.nodyssey.ui.resources.messages_scam_warning_title
import io.github.nodyssey.ui.resources.messages_thread_joined_days
import io.github.nodyssey.ui.resources.notification_time_pair
import io.github.nodyssey.ui.resources.user_note_action
import io.github.nodyssey.ui.resources.user_notes_ungrouped
import io.github.nodyssey.ui.richtext.PostRichContent
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.core.richtext.linkifyPlainText
import io.github.plaza.core.richtext.parseMarkdown
import io.github.plaza.designsys.component.AdaptiveGlassButton
import io.github.plaza.designsys.component.BadgeChip
import io.github.plaza.designsys.component.BadgeTone
import io.github.plaza.designsys.component.EditorTextField
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.GlassMenuAction
import io.github.plaza.designsys.component.GlassMenuItems
import io.github.plaza.designsys.component.LayerCardShape
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.PlazaBackHandler
import io.github.plaza.designsys.component.PlazaDropdownMenu
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSheetDefaults
import io.github.plaza.designsys.component.QuotePreview
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.component.rememberClipboardCopy
import io.github.plaza.designsys.component.rememberReadingFlingBehavior
import io.github.plaza.designsys.editor.EditorAction
import io.github.plaza.designsys.editor.EmojiPanelHandoff
import io.github.plaza.designsys.editor.InlinePictures
import io.github.plaza.designsys.editor.KeyboardPanelSlot
import io.github.plaza.designsys.editor.MarkdownEditorState
import io.github.plaza.designsys.editor.ToolbarCustomizeSheet
import io.github.plaza.designsys.editor.dispatch
import io.github.plaza.designsys.editor.emojiPanelScope
import io.github.plaza.designsys.editor.icon
import io.github.plaza.designsys.editor.label
import io.github.plaza.designsys.editor.rememberEmojiPanelHandoff
import io.github.plaza.designsys.editor.rememberMarkdownEditorState
import io.github.plaza.designsys.theme.LocalPlazaExtraColors
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.cardBorder
import io.github.plaza.designsys.theme.cardBorderStroke
import io.github.plaza.designsys.theme.cardShadow
import io.github.plaza.designsys.theme.readableWidth
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun MessageThreadRoute(
    viewModel: MessageThreadViewModel,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    onOpenBrowser: (String) -> Unit,
    onOpenSpace: () -> Unit,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
    /** Bubble-content links. Separate from [onOpenBrowser] so our own URLs can stay in the app. */
    onLinkClick: (String) -> Unit = onOpenBrowser,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.startPolling()
        onPauseOrDispose { viewModel.stopPolling() }
    }
    MessageThreadScreen(
        state = state,
        draftState = viewModel.draftState,
        onBack = onBack,
        showBackButton = showBackButton,
        onSignIn = onSignIn,
        onVerify = onVerify,
        onOpenBrowser = onOpenBrowser,
        onOpenSpace = onOpenSpace,
        onLinkClick = onLinkClick,
        onRetryLoad = viewModel::refresh,
        onSend = viewModel::send,
        onRetrySend = viewModel::retry,
        onDismissFailed = viewModel::dismissFailed,
        onQuote = viewModel::quote,
        onRemoveQuote = viewModel::removeQuote,
        onPickImages = viewModel::addImages,
        onRemoveAttachment = viewModel::removeAttachment,
        onRetryAttachment = viewModel::retryUpload,
        onToolbarChange = viewModel::setToolbar,
        onToolbarReset = viewModel::resetToolbar,
        modifier = modifier,
    )
}

/**
 * Board 7f, redrawn as 3d and 3e — full screen, so the tab bar stays out of a conversation.
 *
 * The top bar floats: a white card over the thread rather than a strip above it, so the newest
 * messages have the whole height of the window and the older ones scroll away underneath it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageThreadScreen(
    state: MessageThreadUiState,
    draftState: TextFieldState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    onOpenBrowser: (String) -> Unit,
    /** The other side's space. The title block is the handle onto it; see the top bar. */
    onOpenSpace: () -> Unit,
    onRetryLoad: () -> Unit,
    onSend: () -> Unit,
    onRetrySend: (String) -> Unit,
    /** 引用: holds the bubble over the message bar. See `MessageThreadViewModel.quote`. */
    onQuote: (MessageBubble) -> Unit,
    /** The ✕ on a quote card, by bubble id. */
    onRemoveQuote: (String) -> Unit,
    onPickImages: (List<PickedImage>) -> Unit,
    onRemoveAttachment: (ImageAttachment) -> Unit,
    onRetryAttachment: (ImageAttachment) -> Unit,
    onToolbarChange: (List<EditorAction>) -> Unit,
    onToolbarReset: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Whether the conversation draws its own way back.
     *
     * False when it is the detail half of a two-pane layout: the list it came from is still on
     * screen beside it, so there is nothing for an arrow to return to.
     */
    showBackButton: Boolean = true,
    /** Bubble-content links. Separate from [onOpenBrowser] so our own URLs can stay in the app. */
    onLinkClick: (String) -> Unit = onOpenBrowser,
    onDismissFailed: (String) -> Unit = {},
) {
    val webUrl = NodeSeekSite.BASE_URL + NodeSeekSite.messageThreadWebPath(state.uid)
    var customizing by rememberSaveable { mutableStateOf(false) }
    var pickingHosted by rememberSaveable { mutableStateOf(false) }
    val editorState = rememberMarkdownEditorState()
    val handoff = rememberEmojiPanelHandoff(editorState, rememberReplyKeyboardInsetDp())
    Scaffold(
        modifier = modifier,
        topBar = {
            ThreadTopBar(
                state = state,
                showBackButton = showBackButton,
                onBack = {
                    handoff.closePanels()
                    onBack()
                },
                onOpenSpace = onOpenSpace,
                onOpenBrowser = { onOpenBrowser(webUrl) },
            )
        },
    ) { padding ->
        // The bar floats, so its height is not taken off the top of the body: the thread runs up
        // underneath it and only the list's own content padding keeps the oldest message clear.
        // The bottom inset and IME padding sit inside [MessageComposer]'s surface so its background
        // fills the home-indicator area rather than leaving an empty strip below the bar.
        val topClearance = padding.calculateTopPadding()
        val bottomInset = padding.calculateBottomPadding()
        val direction = LocalLayoutDirection.current
        val showScamBanner =
            state.userName != MessageConversation.SYSTEM_NAME &&
                (!state.isLoading || state.messages.isNotEmpty()) &&
                (state.error == null || state.messages.isNotEmpty())
        val effectiveTopClearance = if (showScamBanner) 0.dp else topClearance
        Column(
            Modifier
                // Keep horizontal safe-area / side navigation bar insets clear of the thread and
                // composer controls; the bottom inset is handled inside [MessageComposer].
                .padding(
                    start = padding.calculateStartPadding(direction),
                    end = padding.calculateEndPadding(direction),
                )
                .fillMaxSize(),
        ) {
            if (showScamBanner) {
                ScamReminderBanner(
                    state = state,
                    modifier =
                    Modifier
                        .readableWidth()
                        .padding(
                            top = topClearance + Spacing.xs,
                            start = THREAD_GUTTER,
                            end = THREAD_GUTTER,
                            bottom = Spacing.xs,
                        ),
                )
            }
            // fillMaxWidth, or the box is only as wide as whatever is inside it — which for the
            // empty state is one line of text, and centring inside that put it against the left edge.
            Box(Modifier.weight(1f).fillMaxWidth().readableWidth()) {
                when {
                    state.isLoading && state.messages.isEmpty() ->
                        LoadingState(Modifier.padding(top = effectiveTopClearance))

                    state.error != null && state.messages.isEmpty() ->
                        Box(Modifier.padding(top = effectiveTopClearance)) {
                            SiteErrorState(
                                error = state.error,
                                onRetry = onRetryLoad,
                                // SiteErrorState picks the recovery per error, which is the whole
                                // reason it takes all three.
                                onOpenBrowser = { onOpenBrowser(state.error.webViewUrl(webUrl)) },
                                onVerify = onVerify,
                                readablePageUrl = webUrl,
                                onSignIn = onSignIn,
                            )
                        }

                    state.messages.isEmpty() ->
                        Text(
                            stringResource(Res.string.message_thread_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = Spacing.xl),
                        )

                    else -> MessageBubbles(
                        state,
                        effectiveTopClearance,
                        onLinkClick,
                        onRetrySend = { id ->
                            val failure = state.messages.firstOrNull { it.id == id }?.failure
                            when (failure?.recovery) {
                                MessageRecovery.SIGN_IN -> onSignIn()
                                MessageRecovery.VERIFY -> onVerify(failure.verificationUrl ?: webUrl)
                                MessageRecovery.NONE -> Unit
                                else -> onRetrySend(id)
                            }
                        },
                        onQuote = onQuote,
                        onDismissFailed = onDismissFailed,
                    )
                }
            }
            state.syncError?.let { error ->
                val recovery = siteErrorRecovery(error, onVerify = onVerify, onSignIn = onSignIn, onRetry = onRetryLoad)
                ListItem(
                    modifier = Modifier.readableWidth(),
                    leadingContent = { PlazaIcon(PlazaIcons.ErrorCircle, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    trailingContent = { recovery?.let { action -> TextButton(onClick = action.onClick) { Text(action.label) } } },
                    colors = ListItemDefaults.colors(containerColor = LocalPlazaLayers.current.raised),
                ) {
                    Text(stringResource(Res.string.message_sync_paused, error.shortMessage()), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (state.draftSaveFailed) {
                Text(
                    stringResource(Res.string.message_draft_save_failed),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.readableWidth().padding(horizontal = THREAD_GUTTER, vertical = Spacing.xs),
                )
            }
            MessageComposer(
                draftState = draftState,
                state = state,
                editorState = editorState,
                handoff = handoff,
                bottomInset = bottomInset,
                onSend = onSend,
                onRemoveQuote = onRemoveQuote,
                onPickImages = onPickImages,
                onPickHostedImages = { pickingHosted = true },
                onRemoveAttachment = onRemoveAttachment,
                onRetryAttachment = onRetryAttachment,
                onCustomize = { customizing = true },
            )
        }
    }

    if (pickingHosted) {
        HostedImagePickerSheet(bodyState = draftState, onDismiss = { pickingHosted = false })
    }

    if (customizing) {
        ToolbarCustomizeSheet(
            layout = state.toolbar,
            onChange = onToolbarChange,
            onReset = onToolbarReset,
            onDismiss = { customizing = false },
        )
    }
}

/**
 * Anti-scam reminder strip shown at the top of every non-system private message thread:
 * - Red (`errorContainer`) when the peer is Lv.0/Lv.1 or joined < 100 days ago.
 * - Amber (`warningContainer`) for all other conversations as a general precaution.
 */
@Composable
private fun ScamReminderBanner(
    state: MessageThreadUiState,
    modifier: Modifier = Modifier,
) {
    var detailsOpen by rememberSaveable(state.uid) { mutableStateOf(false) }
    val lowLevel = state.level?.takeIf { it in 0..1 }
    val newAccountDays = state.joinedDays?.takeIf { it in 0..<100 }
    val isHighRisk = lowLevel != null || newAccountDays != null
    val extra = LocalPlazaExtraColors.current
    val title: String
    val summary: String
    val body: String
    val containerColor =
        if (isHighRisk) MaterialTheme.colorScheme.errorContainer else extra.warningContainer
    val contentColor =
        if (isHighRisk) MaterialTheme.colorScheme.onErrorContainer else extra.onWarningContainer
    if (isHighRisk) {
        title = stringResource(Res.string.messages_scam_warning_title)
        summary =
            when {
                lowLevel != null && newAccountDays != null ->
                    stringResource(Res.string.messages_scam_warning_both_summary, lowLevel, newAccountDays)

                lowLevel != null ->
                    stringResource(Res.string.messages_scam_warning_low_level_summary, lowLevel)

                else ->
                    stringResource(Res.string.messages_scam_warning_new_account_summary, newAccountDays!!)
            }
        body =
            when {
                lowLevel != null && newAccountDays != null ->
                    stringResource(Res.string.messages_scam_warning_both, lowLevel, newAccountDays)

                lowLevel != null ->
                    stringResource(Res.string.messages_scam_warning_low_level, lowLevel)

                else ->
                    stringResource(Res.string.messages_scam_warning_new_account, newAccountDays!!)
            }
    } else {
        title = stringResource(Res.string.messages_scam_caution_title)
        summary = stringResource(Res.string.messages_scam_caution_summary)
        body = stringResource(Res.string.messages_scam_caution_general)
    }
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.2f)),
    ) {
        ListItem(
            onClick = { detailsOpen = true },
            leadingContent = {
                PlazaIcon(Icons.Default.Warning, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
            },
            trailingContent = {
                PlazaIcon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(Res.string.messages_scam_details),
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
            },
            supportingContent = {
                Text(summary, style = MaterialTheme.typography.bodySmall, color = contentColor)
            },
            verticalAlignment = Alignment.Top,
            colors = ListItemDefaults.colors(containerColor = containerColor),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = contentColor)
        }
    }
    if (detailsOpen) {
        MessageInfoSheet(title = title, onDismiss = { detailsOpen = false }) {
            Text(body, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/**
 * The floating title card keeps only the peer's name and account age. The profile sheet holds the
 * UID and the route to their space, leaving the app bar readable with a long name or large text.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThreadTopBar(
    state: MessageThreadUiState,
    showBackButton: Boolean,
    onBack: () -> Unit,
    onOpenSpace: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    var profileOpen by rememberSaveable(state.uid) { mutableStateOf(false) }
    val isSystem = state.userName == MessageConversation.SYSTEM_NAME
    val userNotes = LocalUserNotes.current
    val peerNote = userNotes.entryFor(state.uid)
    val peerGroup = userNotes.groupFor(state.uid)
    val onEditNote = { userNotes.edit(state.uid, state.userName) }
    val layers = LocalPlazaLayers.current
    val page = layers.page
    val statusBars = WindowInsets.statusBars
    Box(
        Modifier
            .fillMaxWidth()
            // The thread scrolls up under this card and on past it, and nothing else stands between
            // the oldest messages and the status bar's clock and icons: the page's colour does.
            .drawBehind { drawRect(page, size = Size(size.width, statusBars.getTop(this).toFloat())) }
            // Top and sides, as a TopAppBar's own insets are: in landscape the navigation bar can be
            // at the side, and the card's ⋮ would sit under it.
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .readableWidth()
            .padding(horizontal = THREAD_GUTTER, vertical = 4.dp),
    ) {
        Surface(
            shape = LayerCardShape,
            color = layers.raised,
            border = layers.cardBorderStroke,
            modifier = Modifier.fillMaxWidth().cardShadow(LayerCardShape, layers.shadows),
        ) {
            TopAppBar(
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = layers.raised),
                navigationIcon = {
                    if (showBackButton) {
                        AdaptiveGlassButton(
                            action = GlassAction(label = stringResource(Res.string.action_back), onClick = onBack, symbol = "chevron.backward"),
                            modifier = Modifier.size(40.dp),
                        ) {
                            IconButton(onClick = onBack) {
                                PlazaIcon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(Res.string.action_back),
                                )
                            }
                        }
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        // The name and avatar share one profile target. The UID and route to the
                        // peer's space live in that sheet rather than crowding this app bar.
                        modifier =
                        Modifier
                            .clip(MaterialTheme.shapes.medium)
                            .clickable(
                                onClickLabel = stringResource(Res.string.message_thread_profile),
                            ) { profileOpen = true }
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                    ) {
                        UserAvatar(url = state.avatarUrl, name = state.userName, size = 40.dp)
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    // Blank until the thread loads when it was opened by a link, which
                                    // names a uid and nothing else; every other way in knows the name.
                                    if (state.userName.isBlank()) {
                                        stringResource(Res.string.message_thread_title_unknown)
                                    } else {
                                        state.userName
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (!isSystem) {
                                    UserNoteTag(state.uid, Modifier.weight(1f, fill = false))
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                if (state.level == null && state.joinedDays == null) {
                                    Text(
                                        text = stringResource(Res.string.message_thread_subtitle, state.uid),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                state.level?.let { level ->
                                    if (level in 0..1) {
                                        BadgeChip(text = "Lv.$level", tone = BadgeTone.Warning)
                                    } else {
                                        Text(
                                            text = "Lv.$level",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                state.joinedDays?.let { days ->
                                    val joinedLabel = stringResource(Res.string.messages_thread_joined_days, days)
                                    if (days in 0..<100) {
                                        BadgeChip(text = joinedLabel, tone = BadgeTone.Warning)
                                    } else {
                                        Text(
                                            text = if (state.level == null) joinedLabel else "· $joinedLabel",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                actions = {
                    ThreadMenu(
                        onOpenBrowser = onOpenBrowser,
                        onEditNote = if (isSystem) null else onEditNote,
                    )
                },
            )
        }
    }
    if (profileOpen) {
        MessageInfoSheet(
            title = stringResource(Res.string.message_thread_profile),
            onDismiss = { profileOpen = false },
        ) {
            ListItem(
                leadingContent = { UserAvatar(url = state.avatarUrl, name = state.userName, size = 48.dp) },
                supportingContent = { Text(stringResource(Res.string.message_thread_subtitle, state.uid)) },
                colors = ListItemDefaults.colors(containerColor = layers.card),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(state.userName.ifBlank { stringResource(Res.string.message_thread_title_unknown) })
            }
            state.level?.let { level ->
                Text("Lv.$level", style = MaterialTheme.typography.bodyMedium)
            }
            state.joinedDays?.let { days ->
                Text(stringResource(Res.string.messages_thread_joined_days, days), style = MaterialTheme.typography.bodyMedium)
            }
            if (!isSystem) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(Res.string.message_thread_note_section),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = {
                                    profileOpen = false
                                    onEditNote()
                                },
                            ) {
                                Text(
                                    stringResource(
                                        if (peerNote != null) {
                                            Res.string.message_thread_note_edit
                                        } else {
                                            Res.string.message_thread_note_add
                                        },
                                    ),
                                )
                            }
                        }
                        if (peerNote != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                UserNoteTag(state.uid, Modifier.weight(1f, fill = false))
                                Text(
                                    text = peerGroup?.name ?: stringResource(Res.string.user_notes_ungrouped),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(Res.string.message_thread_note_empty),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Text(
                stringResource(Res.string.message_thread_profile_caution),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
                onClick = {
                    profileOpen = false
                    onOpenSpace()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.message_thread_open_space))
            }
        }
    }
}

/** Native sheet dismissal, focus and insets; the content can scroll at large text sizes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageInfoSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LocalPlazaLayers.current.card,
        shape = PlazaSheetDefaults.shape,
        dragHandle = { PlazaSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = {
                    scope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                }) {
                    PlazaIcon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close))
                }
            }
            content()
        }
    }
}

@Composable
private fun MessageBubbles(
    state: MessageThreadUiState,
    topClearance: Dp,
    onLinkClick: (String) -> Unit,
    onRetrySend: (String) -> Unit,
    onQuote: (MessageBubble) -> Unit,
    onDismissFailed: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    /*
     * The rows are built up front rather than emitted inline because the day separators are items
     * too. Scrolling to `messages.lastIndex` stopped short by one position per separator, which on a
     * conversation spanning a few days left the newest message off screen — the one place the screen
     * must always land.
     */
    val rows = remember(state.messages, state.nowMillis) { threadRows(state.messages, state.nowMillis) }
    /*
     * Anchored at the bottom rather than scrolled there.
     *
     * `reverseLayout` measures from the last row up, so the newest message stays against the message
     * bar whatever happens to the viewport — which is the answer to the keyboard as much as to a new
     * message. Scrolling to the end in an effect could not be: the keyboard shrinks the list over
     * several frames, and a scroll that finished on the first of them left the thread short.
     *
     * `asReversed()` is a view, not a copy, and it puts row 0 at the bottom — so the day separators
     * still read in the order they were built.
     */
    val newestFirst = remember(rows) { rows.asReversed() }
    val scope = rememberCoroutineScope()
    var hasNewMessages by remember { mutableStateOf(false) }
    var lastScrollRequest by remember { mutableLongStateOf(state.scrollToLatestRequest) }
    val newestIncomingId = state.messages.lastOrNull { !it.isMine }?.id
    val latestOutgoingId = state.messages.lastOrNull { it.isMine }?.id
    // Capture before the new rows are measured: stable lazy keys will then preserve the old bubble
    // when a new one arrives at index 0. Reading the position after layout would miss that anchor.
    val wasAtBottom = remember(state.messages) { !listState.canScrollBackward }
    LaunchedEffect(newestIncomingId, state.scrollToLatestRequest) {
        val sentMessage = lastScrollRequest != state.scrollToLatestRequest
        lastScrollRequest = state.scrollToLatestRequest
        if (wasAtBottom || sentMessage) {
            hasNewMessages = false
            if (rows.isNotEmpty()) listState.animateScrollToItem(0)
        } else if (newestIncomingId != null) {
            hasNewMessages = true
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollBackward }.collect { canScroll ->
            if (!canScroll) hasNewMessages = false
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            flingBehavior = rememberReadingFlingBehavior(),
            modifier = Modifier.fillMaxSize(),
            // Keep the oldest messages clear of the floating title bar.
            contentPadding =
            PaddingValues(start = THREAD_GUTTER, end = THREAD_GUTTER, top = topClearance + Spacing.sm, bottom = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(newestFirst, key = ThreadRow::key) { row ->
                when (row) {
                    is ThreadRow.Day -> DayDivider(row.label)

                    is ThreadRow.Bubble ->
                        MessageBubbleRow(
                            message = row.message,
                            showDeliveryStatus = row.message.id == latestOutgoingId,
                            onLinkClick = onLinkClick,
                            onRetrySend = { onRetrySend(row.message.id) },
                            onQuote = { onQuote(row.message) },
                            onDismissFailed = { onDismissFailed(row.message.id) },
                            nowMillis = state.nowMillis,
                        )
                }
            }
        }
        if (hasNewMessages) {
            FilledTonalButton(
                onClick = { scope.launch { listState.animateScrollToItem(0) } },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.sm),
            ) {
                Text(stringResource(Res.string.message_new_messages))
            }
        }
    }
}

internal sealed interface ThreadRow {
    val key: String

    data class Day(val label: String) : ThreadRow {
        override val key get() = "day-$label"
    }

    data class Bubble(val message: MessageBubble) : ThreadRow {
        override val key get() = message.id
    }
}

/** A separator opens the thread and reappears whenever the conversation crosses into a new day. */
internal fun threadRows(
    messages: List<MessageBubble>,
    nowMillis: Long,
): List<ThreadRow> {
    val rows = mutableListOf<ThreadRow>()
    var currentDay: String? = null
    messages.forEach { message ->
        val label = message.sentAtMillis?.let { TimeFormat.messageDivider(it, nowMillis) }
        // The label carries a clock as well as a day, so only the day half decides.
        val day = label?.substringBefore(' ')
        if (label != null && day != currentDay) {
            rows += ThreadRow.Day(label)
            currentDay = day
        }
        rows += ThreadRow.Bubble(message)
    }
    return rows
}

/** 3d's date pill: a step up from the page, so it reads as a label on it rather than as a bubble. */
@Composable
private fun DayDivider(label: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = label.substringBefore(' '),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }
}

/**
 * The clock and delivery state sit below the bubble, aligned with its side of the conversation.
 *
 * The other side's bubbles are cards with a small native elevation, and mine are
 * `primaryContainer`: 3d tells the two apart by colour first and by side second, which is what makes
 * a long run of one person's messages still read at a glance. A message that failed to send is drawn
 * faded, so the eye goes to the red line under it rather than to its text.
 */
@Composable
private fun MessageBubbleRow(
    message: MessageBubble,
    showDeliveryStatus: Boolean,
    onLinkClick: (String) -> Unit,
    onRetrySend: () -> Unit,
    onQuote: () -> Unit,
    onDismissFailed: () -> Unit,
    nowMillis: Long,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val layers = LocalPlazaLayers.current
    val shape = if (message.isMine) MINE_SHAPE else THEIRS_SHAPE
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            shape = shape,
            color = if (message.isMine) MaterialTheme.colorScheme.primaryContainer else layers.card,
            border = layers.cardBorderStroke,
            shadowElevation = if (!message.isMine && layers.shadows) 1.dp else 0.dp,
            modifier =
            Modifier
                .fillMaxWidth(BUBBLE_MAX_WIDTH)
                .wrapContentWidthTo(message.isMine),
        ) {
            Column(
                modifier =
                Modifier
                    // Keep the indication inside Surface's shape clipping, including its corners.
                    .combinedClickable(
                        // Nothing on a plain tap: the bubble is not a destination, and the whole point of
                        // the gesture is that it is the *long* press. It goes through `combinedClickable`
                        // rather than a raw `pointerInput` for what that brings with it — the ripple that
                        // says the press registered, and a long-click action TalkBack can announce and
                        // perform, which a hand-rolled detector gives a screen reader no way to reach.
                        onClick = {},
                        onLongClick = { menuOpen = true },
                        onLongClickLabel = stringResource(Res.string.message_bubble_actions),
                    )
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = if (message.isMine) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val textStyle =
                    MaterialTheme.typography.bodyLarge.copy(
                        color =
                        if (message.isMine) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                val contentModifier = if (message.status == SendStatus.FAILED) Modifier.alpha(FAILED_ALPHA) else Modifier
                val nodes = remember(message.content, message.isMarkdown) {
                    if (message.isMarkdown) {
                        // The API returns the typed source, including unexpanded sticker shortcodes.
                        parseMarkdown(message.content, linkify = true, shortcode = NodeSeekStickers::urlFor)
                    } else {
                        val inlines = linkifyPlainText(message.content)
                        if (inlines.any { it is InlineNode.Link }) listOf(RichNode.Paragraph(inlines)) else emptyList()
                    }
                }
                if (nodes.isEmpty() && !message.isMarkdown) {
                    Text(message.content, style = textStyle, modifier = contentModifier)
                } else {
                    PostRichContent(
                        nodes = nodes,
                        onLinkClick = { url ->
                            // Markdown destinations can be site-relative; the content router takes absolute URLs.
                            if (url.startsWith('/')) NodeSeekSite.absoluteUrl(url)?.let(onLinkClick) else onLinkClick(url)
                        },
                        onImageClick = onLinkClick,
                        textStyle = textStyle,
                        // The long press belongs to the bubble's copy/quote menu, not text selection.
                        selectable = false,
                        onLinkLongClick = { menuOpen = true },
                        modifier = contentModifier,
                    )
                }
                BubbleMenu(
                    expanded = menuOpen,
                    onDismiss = { menuOpen = false },
                    content = message.content,
                    onQuote = onQuote,
                    onDiscard = onDismissFailed.takeIf { message.status == SendStatus.FAILED },
                )
            }
        }
        MessageStatusLine(message = message, showDeliveryStatus = showDeliveryStatus, onRetrySend = onRetrySend, nowMillis = nowMillis)
    }
}

/**
 * 复制 and 引用, on the long press: 3e's white menu card under the bubble.
 *
 * A Material [DropdownMenu] in the redesign's colours — 3e draws it as a raised white card with an
 * icon per action, and the menu already knows how to sit under its anchor, flip above it near the
 * bottom of the window, and close on back or on a tap elsewhere.
 *
 * Copies the message's source rather than what is on screen: a bubble that renders `[看这个](/post-1-1)`
 * as one blue word is a bubble whose link survives only in the Markdown, and 引用 quotes that same
 * string — pasting one and quoting the other would be two different messages.
 */
@Composable
private fun BubbleMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    content: String,
    onQuote: () -> Unit,
    onDiscard: (() -> Unit)?,
) {
    val copy = rememberClipboardCopy()
    val copied = stringResource(Res.string.message_copied)
    val layers = LocalPlazaLayers.current
    PlazaDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.largeIncreased,
        containerColor = layers.raised,
        // Paper draws no shadow; the outline is what separates the card from the thread there.
        shadowElevation = if (layers.shadows) 8.dp else 0.dp,
        border = layers.cardBorderStroke,
        modifier = Modifier.widthIn(min = MENU_MIN_WIDTH),
    ) {
        BubbleMenuItem(
            icon = PlazaIcons.ContentCopy,
            label = stringResource(Res.string.action_copy),
            onClick = {
                copy("message", content, copied)
                onDismiss()
            },
        )
        BubbleMenuItem(
            icon = PlazaIcons.FormatQuote,
            label = stringResource(Res.string.message_quote_action),
            onClick = {
                onDismiss()
                onQuote()
            },
        )
        onDiscard?.let { discard ->
            BubbleMenuItem(
                icon = Icons.Default.Close,
                label = stringResource(Res.string.message_discard_failed),
                onClick = {
                    onDismiss()
                    discard()
                },
            )
        }
    }
}

@Composable
private fun BubbleMenuItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium)) },
        leadingIcon = { PlazaIcon(icon, contentDescription = null) },
        onClick = onClick,
    )
}

/**
 * The clock and delivery state below the bubble; failures make the full line a retry target.
 *
 * `21:34 · 已发送`, `10:52 · 发送中` with a clock face, or the failure in the error colour with recovery
 * after it. The other side's bubbles only ever carry the time.
 */
@Composable
private fun MessageStatusLine(
    message: MessageBubble,
    showDeliveryStatus: Boolean,
    onRetrySend: () -> Unit,
    nowMillis: Long,
) {
    val clock = message.sentAtMillis?.let(TimeFormat::clock) ?: message.sentAtText
    val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val failure = message.failure
    val waiting = failure?.recovery == MessageRecovery.WAIT && nowMillis < failure.retryAtMillis
    val retryLabel = when (failure?.recovery) {
        MessageRecovery.SIGN_IN -> stringResource(Res.string.action_sign_in)
        MessageRecovery.VERIFY -> stringResource(Res.string.action_verify)
        MessageRecovery.WAIT -> stringResource(if (waiting) Res.string.message_retry_later else Res.string.action_retry)
        MessageRecovery.NONE -> null
        else -> stringResource(Res.string.action_retry)
    }
    Row(
        modifier =
        if (message.status == SendStatus.FAILED) {
            // The whole line is the one target, 「⚠ 发送失败 · 重试」 together: wide enough on its own,
            // and its words end where every other status line's do. A 48dp box for 重试 alone would
            // leave empty space under a bubble of mine, pushing the line in from the screen's end.
            Modifier
                .widthIn(max = 320.dp)
                .heightIn(min = Sizes.minTouchTarget)
                .then(if (retryLabel != null) Modifier.clickable(enabled = !waiting, onClickLabel = retryLabel, role = Role.Button, onClick = onRetrySend) else Modifier)
                .padding(horizontal = 6.dp)
        } else {
            Modifier.padding(horizontal = 6.dp)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (message.status) {
            SendStatus.SENDING -> {
                val sending = stringResource(Res.string.message_status_sending)
                Text(
                    text = clock?.let { stringResource(Res.string.notification_time_pair, it, sending) } ?: sending,
                    style = style,
                    color = muted,
                )
                PlazaIcon(PlazaIcons.Schedule, contentDescription = null, tint = muted, modifier = Modifier.size(13.dp))
            }

            SendStatus.FAILED -> {
                PlazaIcon(
                    PlazaIcons.ErrorCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    // The server's reason when it gave one — retrying a block never succeeds.
                    text = failure?.detail ?: message.failureReason ?: stringResource(if (failure?.uncertain == true) Res.string.message_status_uncertain else Res.string.message_status_failed),
                    style = style,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (retryLabel != null) {
                    Text(text = "·", style = style, color = MaterialTheme.colorScheme.error)
                    Text(
                        text = retryLabel,
                        style = style.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            SendStatus.SENT ->
                when {
                    message.isMine && showDeliveryStatus && clock != null ->
                        Text(stringResource(Res.string.message_status_sent, clock), style = style, color = muted)

                    clock != null -> Text(clock, style = style, color = muted)
                }
        }
    }
}

/**
 * Everything under the thread: uploads in flight, the quote cards, the message bar, and the panel
 * that takes the keyboard's place when the + key is on (3d, 3e).
 *
 * 3e folds the formatting keys, the photo picker and the emoji key into one grid of tiles behind the +
 * key, so the bar at rest is three things — +, the field, send — and the conversation keeps the height
 * a strip of keys would take. The grid's keys are the arranged ones (`state.toolbar`), and the wrench
 * is its last tile.
 *
 * 3e also draws the site's MD On/Off switch in the grid. It is left out: a message always goes out
 * as Markdown — see where `MessageThreadViewModel` delivers one.
 */
@Composable
private fun MessageComposer(
    draftState: TextFieldState,
    state: MessageThreadUiState,
    editorState: MarkdownEditorState,
    handoff: EmojiPanelHandoff,
    bottomInset: Dp,
    onSend: () -> Unit,
    onRemoveQuote: (String) -> Unit,
    onPickImages: (List<PickedImage>) -> Unit,
    onPickHostedImages: () -> Unit,
    onRemoveAttachment: (ImageAttachment) -> Unit,
    onRetryAttachment: (ImageAttachment) -> Unit,
    onCustomize: () -> Unit,
) {
    val pickImages =
        rememberImagePicker(
            maxItems = MAX_IMAGES_PER_PICK,
            fallbackName = stringResource(Res.string.composer_image_default_name),
            onPicked = onPickImages,
        )
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val fieldFocus = remember { FocusRequester() }
    val stickerPictures = rememberStickerPictures()
    // The grid is this bar's format card, and the emoji panel takes its place as it does under the
    // post editor's: [MarkdownEditorState] keeps the two exclusive.
    val panelOpen = editorState.formatOpen || editorState.emojiOpen
    // The panel stands in for the keyboard, and a keyboard is the one thing back is always expected
    // to dismiss before it leaves the screen.
    PlazaBackHandler(enabled = panelOpen, onBack = handoff::closePanels)

    val layers = LocalPlazaLayers.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = layers.raised,
        border = layers.cardBorderStroke,
        shadowElevation = if (layers.shadows) 1.dp else 0.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            Column(Modifier.readableWidth()) {
                AttachmentTray(
                    attachments = state.attachments,
                    onRemove = onRemoveAttachment,
                    onRetry = onRetryAttachment,
                )
                // One quoted message waiting over the bar (3e): whose words, the first line of them, and a
                // ✕. The excerpt goes through the conversation list's [previewText], so a quoted picture or
                // sticker reads as [图片] or [表情] rather than as the Markdown that carries it.
                state.quotes.forEach { quoted ->
                    QuotePreview(
                        title =
                        if (quoted.isMine) {
                            stringResource(Res.string.message_quote_chip_mine)
                        } else {
                            stringResource(Res.string.message_quote_chip, state.userName)
                        },
                        excerpt = previewText(contentPreview(quoted.content)),
                        titleColor = MaterialTheme.colorScheme.primary,
                        leading = {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        },
                        onRemove = { onRemoveQuote(quoted.id) },
                        removeLabel = stringResource(Res.string.message_quote_remove),
                        modifier = Modifier.padding(start = LayerPageGutter, end = LayerPageGutter, top = Spacing.xs),
                    )
                }
                MessageInputBar(
                    draftState = draftState,
                    stickerPictures = stickerPictures,
                    canSend = state.canSend,
                    panelOpen = panelOpen,
                    emojiOpen = handoff.emojiSelected,
                    onTogglePanel = {
                        if (panelOpen) {
                            handoff.closePanels()
                        } else {
                            // Focus goes with the keyboard: a field that kept it would bring the keyboard
                            // straight back up over the grid on the next recomposition, and tapping the field
                            // is how the grid closes.
                            focusManager.clearFocus()
                            keyboard?.hide()
                            editorState.toggleFormat()
                        }
                    },
                    onToggleEmoji = {
                        handoff.onEmojiTap {
                            focusManager.clearFocus()
                            keyboard?.hide()
                        }
                    },
                    fieldFocus = fieldFocus,
                    onFieldFocused = handoff::onFieldFocused,
                    onSend = onSend,
                )
                if (editorState.formatOpen) {
                    ToolGrid(
                        state = state,
                        onAction = { action ->
                            handoff.dispatch(
                                action = action,
                                bodyState = draftState,
                                onPickImages = pickImages,
                                onPickHostedImages = onPickHostedImages,
                                // Straight back to the field: the placeholder the key inserted is selected,
                                // and the next keystroke is meant to replace it.
                                onFormatted = {
                                    fieldFocus.requestFocus()
                                },
                                hideKeyboard = { keyboard?.hide() },
                            )
                        },
                        onCustomize = onCustomize,
                    )
                }
            }
            KeyboardPanelSlot(handoff, bottomInset) {
                val panel = editorState.emojiPanelScope(draftState, stickerPictures)
                NodeSeekEmojiPanel(
                    onInsert = panel.onInsert,
                    onBackspace = panel.onBackspace,
                    recent = panel.recent,
                    onRecentChange = panel.onRecentChange,
                )
            }
        }
    }
}

/**
 * The message bar: +, one pill for the text, and the send key, sitting on its bottom line (3d).
 *
 * Built out of a `BasicTextField` and a `Surface` rather than a filled `TextField`, because a filled
 * field reserves the room a floating label would need and is 56dp tall before it holds anything —
 * next to a 48dp send key that read as three mismatched blocks. The field grows with the draft up to
 * [MAX_INPUT_LINES] and the two keys stay on the last line, which is what makes the row settle.
 */
@Composable
private fun MessageInputBar(
    draftState: TextFieldState,
    stickerPictures: InlinePictures,
    canSend: Boolean,
    panelOpen: Boolean,
    emojiOpen: Boolean,
    onTogglePanel: () -> Unit,
    onToggleEmoji: () -> Unit,
    fieldFocus: FocusRequester,
    onFieldFocused: () -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .padding(start = THREAD_GUTTER, end = THREAD_GUTTER, top = Spacing.sm, bottom = Spacing.sm),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // A toggle, so the key says which way it will go: + while the grid is away, ✕ on a tonal
        // disc while it is up, as 3e draws it.
        AdaptiveGlassButton(
            action = GlassAction(label = stringResource(Res.string.message_tools), onClick = onTogglePanel, symbol = if (panelOpen) "xmark" else "plus"),
            modifier = Modifier.size(INPUT_CONTROL_SIZE),
        ) {
            IconToggleButton(
                checked = panelOpen,
                onCheckedChange = { onTogglePanel() },
                colors =
                IconButtonDefaults.iconToggleButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.size(INPUT_CONTROL_SIZE),
            ) {
                PlazaIcon(
                    if (panelOpen) Icons.Default.Close else Icons.Default.Add,
                    contentDescription = stringResource(Res.string.message_tools),
                )
            }
        }
        MessageDraftField(
            draftState = draftState,
            stickerPictures = stickerPictures,
            emojiOpen = emojiOpen,
            onToggleEmoji = onToggleEmoji,
            modifier =
            Modifier
                .weight(1f)
                .focusRequester(fieldFocus)
                .onFocusChanged { if (it.isFocused) onFieldFocused() },
        )
        AdaptiveGlassButton(
            action = GlassAction(label = stringResource(Res.string.message_send), onClick = onSend, symbol = "arrow.up", enabled = canSend, prominent = true),
            modifier = Modifier.size(INPUT_CONTROL_SIZE),
        ) {
            FilledIconButton(
                onClick = onSend,
                enabled = canSend,
                colors =
                IconButtonDefaults.filledIconButtonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier.size(INPUT_CONTROL_SIZE),
            ) {
                PlazaIcon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(Res.string.message_send),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MessageDraftField(
    draftState: TextFieldState,
    stickerPictures: InlinePictures,
    emojiOpen: Boolean,
    onToggleEmoji: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layers = LocalPlazaLayers.current
    EditorTextField(
        state = draftState,
        hint = stringResource(Res.string.message_input_hint),
        textStyle =
        MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.onSurface,
        ),
        // One line of placeholder, elided: the pill is 48dp tall when empty and a wrapping hint
        // would grow it before anything has been typed.
        hintMaxLines = 1,
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = MAX_INPUT_LINES),
        inlinePictures = stickerPictures,
        modifier = modifier,
        container = { content ->
            Surface(
                shape = RoundedCornerShape(INPUT_CONTROL_SIZE / 2),
                color = layers.inset,
                border = layers.cardBorderStroke,
            ) {
                Row(
                    modifier =
                    Modifier
                        .heightIn(min = INPUT_CONTROL_SIZE)
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        content()
                    }
                    IconToggleButton(
                        checked = emojiOpen,
                        onCheckedChange = { onToggleEmoji() },
                        modifier = Modifier.size(40.dp),
                    ) {
                        PlazaIcon(
                            EditorAction.EMOJI.icon,
                            contentDescription = stringResource(EditorAction.EMOJI.label),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        },
    )
}

/** The tiles that insert something rather than format, which lead the grid. */
private val INSERT_TILES = setOf(EditorAction.IMAGE, EditorAction.HOSTED_IMAGE, EditorAction.EMOJI)

/**
 * 3e's grid behind the + key, four tiles to a row.
 *
 * The keys that open something — 相册 and 表情 — lead, then the formatting keys in the order the
 * wrench arranged them, then the wrench itself.
 *
 * 3e also draws a 拍照 tile. The composers pick images through the platform photo picker and nothing
 * else, so there is no camera for a tile to open; it is left out rather than drawn as a dead key.
 */
@Composable
private fun ToolGrid(
    state: MessageThreadUiState,
    onAction: (EditorAction) -> Unit,
    onCustomize: () -> Unit,
) {
    val tiles = buildList<@Composable () -> Unit> {
        state.toolbar.enabled.filter { it in INSERT_TILES }.forEach { action ->
            add {
                ToolTile(
                    icon = if (action == EditorAction.IMAGE) PlazaIcons.PhotoLibrary else action.icon,
                    label = stringResource(action.label),
                    onClick = { onAction(action) },
                )
            }
        }
        state.toolbar.enabled.filterNot { it in INSERT_TILES }.forEach { action ->
            add {
                ToolTile(icon = action.icon, label = stringResource(action.label), onClick = { onAction(action) })
            }
        }
        add {
            ToolTile(
                icon = Icons.Default.Build,
                label = stringResource(Res.string.message_tool_customize),
                onClick = onCustomize,
            )
        }
    }
    Column(Modifier.fillMaxWidth()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.sm, bottom = Spacing.xl),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        ) {
            // A plain grid rather than a lazy one: there are never more than a dozen tiles, and a
            // lazy grid inside this column would need a fixed height to measure at all. Not a
            // FlowRow of fillMaxWidth(1f / 4) cells either — each quarter rounds to a whole pixel on
            // its own, and on some widths four of them overflow the row and the fourth wraps.
            Grid(
                config = {
                    repeat(TOOL_COLUMNS) { column(1.fr) }
                    rowGap(Spacing.lg)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                tiles.forEach { tile -> tile() }
            }
        }
    }
}

/** One tile of the grid: a 60dp rounded square with its name under it. */
@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val layers = LocalPlazaLayers.current
    // The press shows on the rounded square, not on the whole cell's rectangle: the cell is the
    // target, but a ripple over the caption and the gaps drew a box none of the tiles look like.
    val interactionSource = remember { MutableInteractionSource() }
    // The whole cell is the target, not only the square, so the caption under it is one too.
    Column(
        modifier =
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            modifier =
            Modifier
                .size(TOOL_TILE_SIZE)
                .cardShadow(MaterialTheme.shapes.largeIncreased, layers.shadows)
                .clip(MaterialTheme.shapes.largeIncreased)
                .background(layers.raised)
                .indication(interactionSource, ripple())
                .cardBorder(layers, MaterialTheme.shapes.largeIncreased),
            contentAlignment = Alignment.Center,
        ) {
            PlazaIcon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // Held to its quarter of the row and wrapped there. Let spill past it, a caption at a
            // large text size or in English ran over the captions either side and off the screen.
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ThreadMenu(
    onOpenBrowser: () -> Unit,
    onEditNote: (() -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val layers = LocalPlazaLayers.current
    val action = threadMenuAction(onEditNote = onEditNote, onOpenBrowser = onOpenBrowser)
    AdaptiveGlassButton(action = action, modifier = Modifier.size(40.dp)) {
        Box {
            IconButton(onClick = { expanded = true }) {
                PlazaIcon(Icons.Default.MoreVert, contentDescription = stringResource(Res.string.action_more))
            }
            PlazaDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = MaterialTheme.shapes.largeIncreased,
                containerColor = layers.raised,
                shadowElevation = if (layers.shadows) 8.dp else 0.dp,
                border = layers.cardBorderStroke,
            ) {
                GlassMenuItems(action.menu, onDismissRequest = { expanded = false })
            }
        }
    }
}

@Composable
internal fun threadMenuAction(
    onEditNote: (() -> Unit)? = null,
    onOpenBrowser: () -> Unit,
): GlassAction =
    GlassAction(
        label = stringResource(Res.string.action_more),
        onClick = {},
        symbol = "ellipsis",
        menu =
        buildList {
            if (onEditNote != null) {
                add(
                    GlassMenuAction(
                        label = stringResource(Res.string.user_note_action),
                        onClick = onEditNote,
                        symbol = "tag",
                        icon = PlazaIcons.Label,
                    ),
                )
            }
            add(
                GlassMenuAction(
                    label = stringResource(Res.string.action_open_in_browser),
                    onClick = onOpenBrowser,
                    symbol = "safari",
                    icon = PlazaIcons.OpenInNew,
                ),
            )
        },
    )

/**
 * A bubble hugs its text; only the 86 % cap comes from the parent.
 *
 * `fillMaxWidth` claims the fraction and `wrapContentWidth` then releases the minimum-width
 * constraint it would otherwise impose — the same two-step the readable-width cap uses.
 */
private fun Modifier.wrapContentWidthTo(isMine: Boolean): Modifier =
    this.wrapContentWidth(align = if (isMine) Alignment.End else Alignment.Start)

private const val BUBBLE_MAX_WIDTH = 0.86f

private val THREAD_GUTTER = 12.dp

/** 3d's bubble corners: 20dp all round but the one pointing at its sender, which tucks in to 6dp. */
private val THEIRS_SHAPE: Shape = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
private val MINE_SHAPE: Shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)

/** How far a failed message fades, so the red line under it is what the eye lands on. */
private const val FAILED_ALPHA = 0.72f

private val MENU_MIN_WIDTH = 200.dp
private const val TOOL_COLUMNS = 4
private val TOOL_TILE_SIZE = 60.dp
private const val MAX_INPUT_LINES = 5
private const val MAX_IMAGES_PER_PICK = 9

/** One height for +, the send key and the empty draft pill, so the bar reads as a row. */
private val INPUT_CONTROL_SIZE = 48.dp

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun MessageThreadPreview() {
    val now = 1_785_000_000_000L
    PlazaTheme {
        MessageThreadScreen(
            state =
            MessageThreadUiState(
                uid = 4471,
                userName = "iwil",
                level = 4,
                nowMillis = now,
                messages =
                listOf(
                    MessageBubble(
                        id = "1",
                        isMine = false,
                        content = "改名的事我问过管理，说要等 UID 显示上线",
                        sentAtMillis = now - 40 * 60_000L,
                        sentAtText = null,
                        isMarkdown = true,
                        status = SendStatus.SENT,
                    ),
                    MessageBubble(
                        id = "2",
                        isMine = true,
                        content = "那大概什么时候？我这 ID 打错字快两年了",
                        sentAtMillis = now - 37 * 60_000L,
                        sentAtText = null,
                        isMarkdown = true,
                        status = SendStatus.SENT,
                    ),
                    MessageBubble(
                        id = "3",
                        isMine = false,
                        content = "没给时间点。你可以先在 [求教如何改用户名](/post-1-1) 里顶一下",
                        sentAtMillis = now - 29 * 60_000L,
                        sentAtText = null,
                        isMarkdown = true,
                        status = SendStatus.SENT,
                    ),
                    MessageBubble(
                        id = "4",
                        isMine = true,
                        content = "行，我发个投票试试",
                        sentAtMillis = now - 60_000L,
                        sentAtText = null,
                        isMarkdown = true,
                        status = SendStatus.SENDING,
                    ),
                    MessageBubble(
                        id = "5",
                        isMine = true,
                        content = "顺便问下星辰能转账吗",
                        sentAtMillis = now,
                        sentAtText = null,
                        isMarkdown = true,
                        status = SendStatus.FAILED,
                    ),
                ),
            ),
            draftState = remember { TextFieldState() },
            onBack = {},
            onSignIn = {},
            onVerify = {},
            onOpenBrowser = {},
            onOpenSpace = {},
            onRetryLoad = {},
            onSend = {},
            onRetrySend = {},
            onQuote = {},
            onRemoveQuote = {},
            onPickImages = {},
            onRemoveAttachment = {},
            onRetryAttachment = {},
            onToolbarChange = {},
            onToolbarReset = {},
        )
    }
}
