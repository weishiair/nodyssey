package io.github.nodyssey.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.ui.common.AttendanceBoardDialog
import io.github.nodyssey.ui.common.AttendanceModeDialog
import io.github.nodyssey.ui.common.LevelProgressLine
import io.github.nodyssey.ui.common.LocalFloatingBottomBarHeight
import io.github.nodyssey.ui.common.LocalIosPad
import io.github.nodyssey.ui.common.LocalIosPadLandscape
import io.github.nodyssey.ui.common.MediumButton
import io.github.nodyssey.ui.common.SiteErrorSnackbar
import io.github.nodyssey.ui.common.SiteErrorState
import io.github.nodyssey.ui.common.UpdateDot
import io.github.nodyssey.ui.common.WideTabMinWidth
import io.github.nodyssey.ui.common.bottomWithFloatingBar
import io.github.nodyssey.ui.common.describedAsLoading
import io.github.nodyssey.ui.common.siteName
import io.github.nodyssey.ui.common.tabContentMaxWidth
import io.github.nodyssey.ui.common.withoutBottom
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.accounts_switch
import io.github.nodyssey.ui.resources.accounts_title
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.action_sign_in
import io.github.nodyssey.ui.resources.assets_signed_in
import io.github.nodyssey.ui.resources.assets_signing_in
import io.github.nodyssey.ui.resources.imagehost_title
import io.github.nodyssey.ui.resources.lottery_title
import io.github.nodyssey.ui.resources.lottery_unread_results
import io.github.nodyssey.ui.resources.mail_title
import io.github.nodyssey.ui.resources.mail_unread
import io.github.nodyssey.ui.resources.probe_title
import io.github.nodyssey.ui.resources.profile_attendance_board
import io.github.nodyssey.ui.resources.profile_attendance_checking
import io.github.nodyssey.ui.resources.profile_attendance_done
import io.github.nodyssey.ui.resources.profile_attendance_modes
import io.github.nodyssey.ui.resources.profile_attendance_title
import io.github.nodyssey.ui.resources.profile_chicken
import io.github.nodyssey.ui.resources.profile_guest_benefit_attendance
import io.github.nodyssey.ui.resources.profile_guest_benefit_attendance_hint
import io.github.nodyssey.ui.resources.profile_guest_benefit_messages
import io.github.nodyssey.ui.resources.profile_guest_benefit_messages_hint
import io.github.nodyssey.ui.resources.profile_guest_benefit_post
import io.github.nodyssey.ui.resources.profile_guest_benefit_post_hint
import io.github.nodyssey.ui.resources.profile_level
import io.github.nodyssey.ui.resources.profile_level_unknown
import io.github.nodyssey.ui.resources.profile_member_since
import io.github.nodyssey.ui.resources.profile_member_uid
import io.github.nodyssey.ui.resources.profile_section_community
import io.github.nodyssey.ui.resources.profile_section_content
import io.github.nodyssey.ui.resources.profile_section_settings
import io.github.nodyssey.ui.resources.profile_session_active
import io.github.nodyssey.ui.resources.profile_sign_in
import io.github.nodyssey.ui.resources.profile_sign_in_hint
import io.github.nodyssey.ui.resources.profile_signed_out_body
import io.github.nodyssey.ui.resources.profile_signed_out_title
import io.github.nodyssey.ui.resources.profile_space
import io.github.nodyssey.ui.resources.profile_stars
import io.github.nodyssey.ui.resources.profile_tile_about
import io.github.nodyssey.ui.resources.profile_tile_about_community
import io.github.nodyssey.ui.resources.profile_tile_account
import io.github.nodyssey.ui.resources.profile_tile_award
import io.github.nodyssey.ui.resources.profile_tile_block
import io.github.nodyssey.ui.resources.profile_tile_collections
import io.github.nodyssey.ui.resources.profile_tile_comments
import io.github.nodyssey.ui.resources.profile_tile_followers
import io.github.nodyssey.ui.resources.profile_tile_following
import io.github.nodyssey.ui.resources.profile_tile_friends
import io.github.nodyssey.ui.resources.profile_tile_history
import io.github.nodyssey.ui.resources.profile_tile_invite
import io.github.nodyssey.ui.resources.profile_tile_lucky
import io.github.nodyssey.ui.resources.profile_tile_notifications
import io.github.nodyssey.ui.resources.profile_tile_providers
import io.github.nodyssey.ui.resources.profile_tile_ruling
import io.github.nodyssey.ui.resources.profile_tile_theme
import io.github.nodyssey.ui.resources.profile_tile_topics
import io.github.nodyssey.ui.resources.profile_tile_user_notes
import io.github.nodyssey.ui.resources.profile_tile_vps_calculator
import io.github.nodyssey.ui.resources.profile_tools
import io.github.nodyssey.ui.resources.settings_title
import io.github.nodyssey.ui.resources.status_session_stale_body
import io.github.nodyssey.ui.resources.status_session_stale_title
import io.github.nodyssey.ui.resources.tab_profile
import io.github.nodyssey.ui.settings.NewYear2027FireworksOverlay
import io.github.nodyssey.ui.settings.NewYear2027ProfileBanner
import io.github.nodyssey.ui.settings.theme.LocalHolidayDate
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.component.AdaptiveGlassButton
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerCardGap
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.LoadingState
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSnackbarHost
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.ReadableTopBar
import io.github.plaza.designsys.component.TonalTile
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.theme.ControlShape
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.cardShadow
import io.github.plaza.designsys.theme.floatShadow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun ProfileRoute(
    viewModel: ProfileViewModel,
    destinations: ProfileDestinations,
    onSignIn: () -> Unit,
    hasAppUpdate: Boolean,
    onOpenWebsite: () -> Unit,
    /**
     * Clears a Cloudflare challenge, then returns here.
     *
     * Separate from [onOpenWebsite]: 访问网站 is an invitation to go read the forum and stays open
     * until the reader leaves, while a wall is an errand that ends when the pass arrives. One
     * callback served both, so 去验证 opened the reading web view — which never closes itself and
     * carries a way out to a real browser, where a pass earned is a pass the app cannot see.
     */
    onVerify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasUnreadLotteryResults by viewModel.hasUnreadLotteryResults.collectAsStateWithLifecycle()
    val hasUnreadMail by viewModel.hasUnreadMail.collectAsStateWithLifecycle()
    val today = LocalHolidayDate.current
    val siteToday by remember(viewModel) { viewModel.siteDates() }
        .collectAsStateWithLifecycle(
            initialValue = remember(viewModel) { viewModel.currentSiteDate() },
            minActiveState = Lifecycle.State.RESUMED,
        )
    LaunchedEffect(viewModel, today) { viewModel.onDateChanged(today) }
    LaunchedEffect(viewModel, siteToday) { viewModel.onSiteDateChanged(siteToday) }
    RefreshOnReturnToForeground(viewModel::refreshAttendance)
    ProfileScreen(
        state = state,
        destinations = destinations,
        onSignIn = onSignIn,
        onRetry = viewModel::refresh,
        hasAppUpdate = hasAppUpdate,
        hasUnreadLotteryResults = hasUnreadLotteryResults,
        hasUnreadMail = hasUnreadMail,
        onOpenWebsite = onOpenWebsite,
        onVerify = onVerify,
        onAttendance = viewModel::requestAttendance,
        onSignInForToday = viewModel::signInForToday,
        onDismissAttendanceChooser = viewModel::dismissAttendanceChooser,
        onAttendanceFailureShown = viewModel::attendanceFailureShown,
        onAttendanceBoard = viewModel::openAttendanceBoard,
        onDismissAttendanceBoard = viewModel::dismissAttendanceBoard,
        onRetryAttendanceBoard = viewModel::loadAttendanceBoard,
        onDismissNewYear2027Banner = viewModel::dismissNewYear2027Banner,
        onConsumeNewYear2027Celebration = viewModel::consumeNewYear2027Celebration,
        modifier = modifier,
    )
}

/**
 * Runs [onForeground] when the app comes back to the foreground — and only then.
 *
 * `LifecycleEventEffect(ON_RESUME)` would not do: this entry has no lifecycle of its own (the tabs
 * share the activity's), and `LifecycleRegistry` replays the up-events an already-resumed owner has
 * passed to every observer that joins late. Since 我的 leaves composition on each tab switch and
 * re-enters on the way back, that replay made "returning to the tab" indistinguishable from
 * "returning to the app", and fired the callback on every visit. The replayed event is dropped here;
 * the real transitions after it are the ones worth reacting to.
 */
@Composable
internal fun RefreshOnReturnToForeground(onForeground: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnForeground by rememberUpdatedState(onForeground)
    DisposableEffect(lifecycleOwner) {
        var replay = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        val observer =
            LifecycleEventObserver { _, event ->
                if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
                if (replay) replay = false else currentOnForeground()
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * 我的 — artboards 2b (signed in) and 9f (signed out).
 *
 * A directory, not a menu: the account sits on one card at the top — who, how much, how far to the
 * next level — and the twenty-one things it can reach are laid out below as four cards of icons, one
 * tap each. The six-row list this once replaced sent half of them through an intermediate page, and
 * the hop was the whole cost of finding anything.
 *
 * The four groups are no longer headed. 2b separates them by the gap between cards alone, and a
 * heading over each would say "内容 / 资产 / 社区 / 设置" about tiles whose own labels already say it.
 *
 * Two tiles an older board drew are still not here. 草稿箱 and 离线下载 name features the app does not
 * have: there is one draft, restored by the composer itself, and offline copies are a switch inside
 * 收藏. Drawing a tile for either would promise a screen that does not exist.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    state: ProfileUiState,
    destinations: ProfileDestinations,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
    onOpenWebsite: () -> Unit,
    /** Clears a Cloudflare challenge; see [ProfileRoute] for why it is not [onOpenWebsite]. */
    onVerify: (String) -> Unit,
    onAttendance: () -> Unit,
    onAttendanceBoard: () -> Unit,
    modifier: Modifier = Modifier,
    /** 应用内更新 found something; the gear in the app bar carries the dot that leads to it. */
    hasAppUpdate: Boolean = false,
    hasUnreadLotteryResults: Boolean = false,
    hasUnreadMail: Boolean = false,
    onSignInForToday: (AttendanceMode) -> Unit = {},
    onDismissAttendanceChooser: () -> Unit = {},
    onAttendanceFailureShown: () -> Unit = {},
    onDismissAttendanceBoard: () -> Unit = {},
    onRetryAttendanceBoard: () -> Unit = {},
    onDismissNewYear2027Banner: () -> Unit = {},
    onConsumeNewYear2027Celebration: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val isIosPad = LocalIosPad.current
    val allowTwoColumns =
        !isIosPad || (LocalIosPadLandscape.current ?: LocalWindowInfo.current.containerSize.let { it.width > it.height })
    // The sign-in request now runs on this screen, so its refusals have to land here too — and
    // through [SiteErrorSnackbar], because a bare sentence is the wrong answer to a wall: 领鸡腿
    // refused with 需要确认一下你不是机器人 and nothing to press left the reader knowing what was
    // wrong and not that a web view fixes it.
    SiteErrorSnackbar(
        error = state.attendanceFailure,
        snackbarHostState = snackbarHostState,
        onShown = onAttendanceFailureShown,
        onVerify = onVerify,
        onSignIn = onSignIn,
        // The chooser, not the request: the mode picked is not kept once the sheet closes, so the
        // only honest retry is the one that asks again.
        onRetry = onAttendance,
    )
    val openNewYear2027About = {
        onDismissNewYear2027Banner()
        destinations.about()
    }
    Box(modifier = modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                BoxWithConstraints {
                    val showTitle = isIosPad && maxWidth >= WideTabMinWidth
                    ReadableTopBar(
                        maxContentWidth = profileContentWidth(maxWidth, isIosPad, allowTwoColumns),
                    ) { barInsets ->
                        TopAppBar(
                            windowInsets = barInsets,
                            title = { if (showTitle) Text(stringResource(Res.string.tab_profile)) },
                            actions = { SettingsAction(hasAppUpdate = hasAppUpdate, onClick = destinations.settings) },
                            colors =
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                scrolledContainerColor = MaterialTheme.colorScheme.background,
                            ),
                        )
                    }
                }
            },
            snackbarHost = {
                PlazaSnackbarHost(
                    snackbarHostState,
                    modifier = Modifier.padding(bottom = LocalFloatingBottomBarHeight.current),
                )
            },
        ) { padding ->
            if (!state.isSignedIn) {
                SignedOutProfile(
                    onSignIn = onSignIn,
                    destinations = destinations,
                    hasUnreadLotteryResults = hasUnreadLotteryResults,
                    hasUnreadMail = hasUnreadMail,
                    allowTwoColumns = allowTwoColumns,
                    showNewYear2027Banner = state.showNewYear2027Banner,
                    onExploreNewYear2027 = openNewYear2027About,
                    onDismissNewYear2027Banner = onDismissNewYear2027Banner,
                    modifier = Modifier.padding(padding),
                )
                return@Scaffold
            }

            if (!state.hasProfile && (state.isLoading || state.error != null)) {
                Column(
                    modifier = Modifier.padding(padding).fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (state.isLoading) {
                        LoadingState(modifier = Modifier.weight(1f))
                    } else {
                        SiteErrorState(
                            reloadsOnSessionChange = true,
                            error = checkNotNull(state.error),
                            onRetry = onRetry,
                            onOpenBrowser = onOpenWebsite,
                            onVerify = onVerify,
                            onSignIn = onSignIn,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    destinations.accounts?.let { open ->
                        TextButton(onClick = open, modifier = Modifier.padding(bottom = Spacing.md)) {
                            Text(stringResource(Res.string.accounts_title))
                        }
                    }
                }
                return@Scaffold
            }

            val account: @Composable () -> Unit = {
                AccountCard(
                    state,
                    onOpenSpace = destinations.space,
                    onCredit = destinations.credit,
                    onStardust = destinations.stardust,
                    onAssets = destinations.assets,
                    onSwitchAccount = destinations.accounts,
                )
            }
            val sessionStaleBanner: (@Composable () -> Unit)? =
                if (state.error == SiteError.SessionUnrecognised || state.error == SiteError.LoginRequired) {
                    {
                        SessionStaleBanner(
                            onSignIn = onSignIn,
                            onRetry = onRetry,
                        )
                    }
                } else {
                    null
                }
            val attendance: @Composable () -> Unit = { AttendanceBanner(state, onAttendance, onAttendanceBoard) }
            val newYear2027Banner: (@Composable () -> Unit)? =
                if (state.showNewYear2027Banner) {
                    {
                        NewYear2027ProfileBanner(
                            signedIn = true,
                            onExploreAbout = openNewYear2027About,
                            onDismiss = onDismissNewYear2027Banner,
                        )
                    }
                } else {
                    null
                }
            val sections = profileSections(destinations, hasUnreadLotteryResults, hasUnreadMail)
            val bottom = Spacing.lg + padding.bottomWithFloatingBar()
            // Under the bottom bar rather than stopping at it — see [withoutBottom].
            BoxWithConstraints(Modifier.padding(padding.withoutBottom()).fillMaxSize()) {
                val contentWidth = profileContentWidth(maxWidth, isIosPad, allowTwoColumns)
                if (allowTwoColumns && maxWidth >= PROFILE_TWO_COLUMN_MIN_WIDTH) {
                /*
                 * A tablet's width. One 640dp column down the middle of it left two empty margins
                 * as wide as the column itself, so the page splits instead: who you are on the left,
                 * where you can go on the right — the left one short enough to stay put while the
                 * grid beside it scrolls.
                 */
                    Row(
                        modifier =
                        Modifier
                            .fillMaxSize()
                            .wrapContentWidth(Alignment.CenterHorizontally)
                            .widthIn(max = contentWidth)
                            .padding(horizontal = LayerPageGutter),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                    ) {
                        Column(
                            modifier =
                            Modifier
                                .weight(PROFILE_ACCOUNT_COLUMN_WEIGHT)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = bottom),
                            verticalArrangement = Arrangement.spacedBy(LayerCardGap),
                        ) {
                            newYear2027Banner?.invoke()
                            account()
                            sessionStaleBanner?.invoke()
                            attendance()
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f - PROFILE_ACCOUNT_COLUMN_WEIGHT).fillMaxHeight(),
                            contentPadding = PaddingValues(bottom = bottom),
                            verticalArrangement = Arrangement.spacedBy(LayerCardGap),
                        ) {
                            sections.forEach { section ->
                                item(key = section.title.key) { ProfileGridCard(section.tiles) }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = contentWidth),
                        contentPadding = PaddingValues(start = LayerPageGutter, end = LayerPageGutter, bottom = bottom),
                        verticalArrangement = Arrangement.spacedBy(LayerCardGap),
                    ) {
                        // Keep the seasonal banner inside the "account" slot so dynamic insertion after
                        // check-in stays pinned to the top viewport instead of scrolling above the anchor.
                        item(key = "account") {
                            if (newYear2027Banner != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(LayerCardGap)) {
                                    newYear2027Banner()
                                    account()
                                }
                            } else {
                                account()
                            }
                        }
                        if (sessionStaleBanner != null) {
                            item(key = "session-stale") { sessionStaleBanner() }
                        }
                        item(key = "attendance") { attendance() }
                        sections.forEach { section ->
                            item(key = section.title.key) { ProfileGridCard(section.tiles) }
                        }
                    }
                }
            }
        }
        NewYear2027FireworksOverlay(
            burstKey = state.newYear2027CelebrationKey,
            onFinished = onConsumeNewYear2027Celebration,
        )
    }

    if (state.choosingAttendanceMode) {
        AttendanceModeDialog(
            onPick = onSignInForToday,
            onDismiss = onDismissAttendanceChooser,
        )
    }

    if (state.boardOpen) {
        AttendanceBoardDialog(
            isLoading = state.isLoadingBoard,
            entries = state.board,
            error = state.boardError,
            onRetry = onRetryAttendanceBoard,
            onDismiss = onDismissAttendanceBoard,
            selfUid = state.uid,
        )
    }
}

@Composable
private fun SettingsAction(
    hasAppUpdate: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(Res.string.settings_title)
    AdaptiveGlassButton(
        action = GlassAction(
            label = label,
            onClick = onClick,
            symbol = "gearshape",
            badge = hasAppUpdate,
        ),
        modifier = Modifier.size(Sizes.minTouchTarget),
    ) {
        Box {
            IconButton(onClick = onClick) {
                PlazaIcon(
                    Icons.Default.Settings,
                    contentDescription = label,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (hasAppUpdate) {
                UpdateDot(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 8.dp),
                )
            }
        }
    }
}

/**
 * The account, on one card: who, the three balances, and how far the chicken count is from the next
 * level. The identity row opens 个人主页. Each balance opens its own ledger — 鸡腿 to 鸡腿流水, 星辰 to
 * 星辰流水, where 转账 also lives — and 等级 opens 账户与成长, where the level is explained. The ledgers
 * used to be tiles of a 资产 group further down as well, which made two ways to the same page.
 */
@Composable
private fun AccountCard(
    state: ProfileUiState,
    onOpenSpace: () -> Unit,
    onCredit: () -> Unit,
    onStardust: () -> Unit,
    onAssets: () -> Unit,
    onSwitchAccount: (() -> Unit)?,
) {
    LayerCard(
        shape = MaterialTheme.shapes.largeIncreased,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        IdentityRow(state, onOpenSpace, onSwitchAccount)
        Row(horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
            val scheme = MaterialTheme.colorScheme
            val balances =
                listOf(
                    BalanceTile(Res.string.profile_chicken, state.chickenCount?.toString() ?: UNKNOWN, scheme.tertiaryContainer, onCredit),
                    BalanceTile(Res.string.profile_stars, state.starCount?.toString() ?: UNKNOWN, scheme.secondaryContainer, onStardust),
                    BalanceTile(
                        Res.string.profile_level,
                        state.level ?: stringResource(Res.string.profile_level_unknown),
                        scheme.primaryContainer,
                        onAssets,
                    ),
                )
            balances.forEachIndexed { index, (label, value, container, onClick) ->
                TonalTile(
                    onClick = onClick,
                    containerColor = container,
                    shape = connectedBalanceShape(index, balances.lastIndex),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.Top,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(label), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium))
                    val valueStyle =
                        MaterialTheme.typography.titleLarge.copy(
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = TABULAR_FIGURES,
                        )
                    Text(
                        text = value,
                        style = valueStyle,
                        maxLines = 1,
                        // Stepped down to fit rather than cut: a third of a phone holds 「344」, not a
                        // six-digit balance, and clipped digits are a different, wrong number.
                        autoSize = TextAutoSize.StepBased(minFontSize = BALANCE_MIN_FONT_SIZE, maxFontSize = valueStyle.fontSize),
                    )
                }
            }
        }
        state.levelProgress?.let { LevelProgressLine(it) }
    }
}

private data class BalanceTile(
    val label: StringResource,
    val value: String,
    val container: Color,
    val onClick: () -> Unit,
)

/**
 * The three balances drawn as one strip, the way the account card had them before the redesign and
 * the way Material's connected button group joins its buttons: large corners on the outside of the
 * strip, small ones where two tiles meet, the group's 2dp between them.
 *
 * The button group's own shapes are not borrowed whole. Their outer corners are fully round, sized
 * for a 40dp button; on a tile two lines tall they bite into the label in its corner.
 */
@Composable
private fun connectedBalanceShape(
    index: Int,
    lastIndex: Int,
): Shape {
    val outer = MaterialTheme.shapes.large
    val inner = MaterialTheme.shapes.extraSmall
    return when (index) {
        0 -> outer.copy(topEnd = inner.topEnd, bottomEnd = inner.bottomEnd)
        lastIndex -> outer.copy(topStart = inner.topStart, bottomStart = inner.bottomStart)
        else -> inner
    }
}

/** How far a balance steps down before it gives up fitting — still larger than the label above it. */
private val BALANCE_MIN_FONT_SIZE = 13.sp

@Composable
private fun IdentityRow(
    state: ProfileUiState,
    onOpenSpace: () -> Unit,
    onSwitchAccount: (() -> Unit)?,
) {
    // The identity opens the profile; the inline switch button consumes its own click.
    Row(
        modifier =
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.largeIncreased)
            .clickable(onClickLabel = stringResource(Res.string.profile_space), onClick = onOpenSpace),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        UserAvatar(url = state.avatarUrl, name = state.displayName, size = 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Text(
                    text = state.displayName,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                onSwitchAccount?.let { AccountSwitchButton(onClick = it) }
            }
            Text(
                text = when {
                    // uid is only ever set from a loaded profile, so its absence is the
                    // signed-in-but-still-loading window the session line covers.
                    state.uid == null -> stringResource(Res.string.profile_session_active, siteName)

                    state.registeredYear != null && state.registeredMonth != null ->
                        stringResource(
                            Res.string.profile_member_since,
                            state.registeredYear,
                            state.registeredMonth,
                            state.uid,
                        )

                    else -> stringResource(Res.string.profile_member_uid, state.uid)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onSwitchAccount == null) {
            PlazaIcon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccountSwitchButton(onClick: () -> Unit) {
    val height = ButtonDefaults.ExtraSmallContainerHeight
    val description = stringResource(Res.string.accounts_title)
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapesFor(height),
        colors =
        ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
        modifier = Modifier.heightIn(min = height).semantics { contentDescription = description },
    ) {
        PlazaIcon(PlazaIcons.SwapHoriz, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(stringResource(Res.string.accounts_switch), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SessionStaleBanner(
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
) {
    Surface(
        shape = ControlShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                PlazaIcon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = stringResource(Res.string.status_session_stale_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
            }
            Text(
                text = stringResource(Res.string.status_session_stale_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onSignIn,
                    colors =
                    ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(stringResource(Res.string.action_sign_in))
                }
                TextButton(
                    onClick = onRetry,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                ) {
                    Text(stringResource(Res.string.action_retry))
                }
            }
        }
    }
}

/**
 * Sign-in, drawn as the one filled block on the page — the daily action, one thumb's reach below the
 * balances it adds to — with 签到榜 at its trailing edge.
 *
 * Three states, as before: unknown (a spinner while today's receipt is read), not yet (opens the site's
 * mode chooser), and done (tonal, and the whole banner then opens today's board, since there is
 * nothing left to sign). The board button is there in all three: who signed in today is worth a look
 * whether or not you have.
 */
@Composable
private fun AttendanceBanner(
    state: ProfileUiState,
    onAttendance: () -> Unit,
    onAttendanceBoard: () -> Unit,
) {
    val done = state.hasSignedInToday
    val busy = state.isSigningIn || state.isAttendanceUnknown
    val layers = LocalPlazaLayers.current
    val shape = ControlShape
    val container = if (done) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary
    val content = if (done) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary
    Surface(
        onClick = if (done) onAttendanceBoard else onAttendance,
        enabled = !busy,
        shape = shape,
        color = container,
        contentColor = content,
        modifier =
        Modifier
            .fillMaxWidth()
            // Only the unsigned banner floats: it is the call to action. Once done it is a receipt
            // and sits flat on the page like any other card-level thing.
            .then(if (done) Modifier.cardShadow(shape, layers.shadows) else Modifier.floatShadow(shape, layers.shadows)),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp).padding(start = Spacing.lg, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                when {
                    busy -> PlazaSpinner(Modifier.describedAsLoading(), size = 18.dp, color = content)
                    done -> PlazaIcon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(22.dp))
                    else -> PlazaIcon(PlazaIcons.EventAvailable, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Column(Modifier.weight(1f).padding(vertical = Spacing.sm)) {
                Text(
                    text =
                    when {
                        state.isSigningIn -> stringResource(Res.string.assets_signing_in)

                        done ->
                            state.attendanceGain?.let { stringResource(Res.string.assets_signed_in, it) }
                                ?: state.attendanceMessage
                                ?: stringResource(Res.string.profile_attendance_done)

                        else -> stringResource(Res.string.profile_attendance_title)
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle =
                    when {
                        state.isAttendanceUnknown -> stringResource(Res.string.profile_attendance_checking)
                        !done && !state.isSigningIn -> stringResource(Res.string.profile_attendance_modes)
                        else -> null
                    }
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.9f),
                    )
                }
            }
            TextButton(
                onClick = onAttendanceBoard,
                colors = ButtonDefaults.textButtonColors(contentColor = content),
            ) {
                Text(
                    stringResource(Res.string.profile_attendance_board),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

/** One group of tiles; [title] names it for the lazy key, not on screen. */
private data class ProfileSection(
    val title: StringResource,
    val tiles: List<ProfileTile>,
)

private data class ProfileTile(
    val label: StringResource,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val hasUnreadResults: Boolean = false,
    val unreadDescription: StringResource = Res.string.lottery_unread_results,
)

/**
 * The three groups: 内容, 社区, 设置.
 *
 * There is no 资产 group. 鸡腿流水 and 星辰流水 are the balances on the account card above, 星辰转账 is
 * the 转账 on 星辰流水, and 邀请码 — bought with chicken, but a way into the community — is in 社区.
 *
 * 社区 carries 友站, which the older boards did not draw. It was the sixth link on 社区工具, and that
 * page is not reached from here while signed in — dropping the tile would have quietly deleted the
 * destination rather than moved it.
 */
private fun profileSections(destinations: ProfileDestinations, hasUnreadLotteryResults: Boolean, hasUnreadMail: Boolean): List<ProfileSection> =
    listOf(
        ProfileSection(
            title = Res.string.profile_section_content,
            tiles =
            listOf(
                ProfileTile(Res.string.profile_tile_topics, PlazaIcons.Article, destinations.topics),
                ProfileTile(Res.string.profile_tile_comments, PlazaIcons.ChatBubble, destinations.comments),
                ProfileTile(Res.string.profile_tile_collections, PlazaIcons.Bookmark, destinations.collections),
                ProfileTile(Res.string.profile_tile_history, PlazaIcons.History, destinations.history),
                ProfileTile(Res.string.profile_tile_following, Icons.Default.Person, destinations.following),
                ProfileTile(Res.string.profile_tile_followers, PlazaIcons.Group, destinations.followers),
                ProfileTile(Res.string.profile_tile_user_notes, PlazaIcons.Label, destinations.userNotes),
            ),
        ),
        ProfileSection(
            title = Res.string.profile_section_community,
            tiles =
            listOfNotNull(
                ProfileTile(Res.string.profile_tile_award, PlazaIcons.MenuBook, destinations.award),
                ProfileTile(Res.string.lottery_title, PlazaIcons.Alarm, destinations.lotteryAssistant, hasUnreadLotteryResults),
                ProfileTile(Res.string.profile_tile_lucky, PlazaIcons.Casino, destinations.lucky),
                ProfileTile(Res.string.profile_tile_ruling, PlazaIcons.Gavel, destinations.ruling),
                ProfileTile(Res.string.profile_tile_providers, Icons.Default.ShoppingCart, destinations.providers),
                ProfileTile(Res.string.profile_tile_friends, PlazaIcons.Link, destinations.friends),
                ProfileTile(Res.string.profile_tile_block, PlazaIcons.Block, destinations.blockList),
                ProfileTile(Res.string.profile_tile_invite, PlazaIcons.ConfirmationNumber, destinations.invite),
                ProfileTile(Res.string.mail_title, Icons.Default.Email, destinations.mail, hasUnreadMail, Res.string.mail_unread),
                destinations.vpsCalculator?.let { ProfileTile(Res.string.profile_tile_vps_calculator, PlazaIcons.Calculate, it) },
                ProfileTile(Res.string.imagehost_title, PlazaIcons.CloudUpload, destinations.imageHost),
                destinations.serverProbe?.let { ProfileTile(Res.string.probe_title, PlazaIcons.Dns, it) },
                ProfileTile(Res.string.profile_tile_about_community, PlazaIcons.Forum, destinations.aboutCommunity),
            ),
        ),
        ProfileSection(
            title = Res.string.profile_section_settings,
            tiles =
            listOf(
                ProfileTile(Res.string.profile_tile_account, PlazaIcons.Badge, destinations.accountSettings),
                ProfileTile(
                    Res.string.profile_tile_notifications,
                    Icons.Default.Notifications,
                    destinations.notificationSettings,
                ),
                ProfileTile(Res.string.profile_tile_theme, PlazaIcons.Palette, destinations.themeSettings),
                ProfileTile(Res.string.profile_tile_about, Icons.Default.Info, destinations.about),
            ),
        ),
    )

private const val PROFILE_GRID_COLUMNS = 4

/** From here 我的 is two columns; Material's expanded width, where Android draws two panes too. */
private val PROFILE_TWO_COLUMN_MIN_WIDTH = 840.dp

/** The two columns together stop growing here, centred, so a 13-inch landscape window is not all gap. */
private val PROFILE_TWO_COLUMN_MAX_WIDTH = 1040.dp

private fun profileContentWidth(availableWidth: Dp, isIosPad: Boolean, allowTwoColumns: Boolean): Dp =
    when {
        isIosPad && availableWidth >= WideTabMinWidth -> minOf(tabContentMaxWidth(isIosPad, landscape = allowTwoColumns), availableWidth - Spacing.lg * 2)
        allowTwoColumns && availableWidth >= PROFILE_TWO_COLUMN_MIN_WIDTH -> PROFILE_TWO_COLUMN_MAX_WIDTH
        else -> Sizes.readableContentWidth
    }

/** The account column's share of the row; the grid gets the rest. */
private const val PROFILE_ACCOUNT_COLUMN_WEIGHT = 0.42f

/**
 * One card of tiles, four to a row.
 *
 * A [Grid] rather than `LazyVerticalGrid`: this whole screen is one `LazyColumn`, and a lazy grid
 * nested in it scrolls on the same axis — the combination throws. The counts here are fixed and small,
 * so there is nothing to be lazy about anyway.
 *
 * Not a `FlowRow` of `fillMaxWidth(1f / 4)` tiles, which is what this was: each quarter is rounded to
 * the nearest pixel on its own, so on a card whose width in pixels leaves 2 or 3 over a multiple of
 * four, four tiles come to more than the row and the fourth wraps — three to a row with a hole on the
 * right, on some phones and not others. [Grid] shares the `fr` tracks out so they sum to the width,
 * and a short last row stays on the columns of the rows above it without filler. Explicit zero
 * track minima keep a long label from widening its column and squeezing its neighbours.
 */
@Composable
private fun ProfileGridCard(tiles: List<ProfileTile>) {
    LayerCard(contentPadding = PaddingValues(Spacing.xs), verticalArrangement = Arrangement.Top) {
        Grid(
            config = { repeat(PROFILE_GRID_COLUMNS) { column(minmax(0.dp, 1.fr)) } },
            modifier = Modifier.fillMaxWidth(),
        ) {
            // A cell hands its item loose constraints; the tile fills it so the whole quarter is the target.
            tiles.forEach { tile -> ProfileGridTile(tile, Modifier.fillMaxWidth()) }
        }
    }
}

@Composable
private fun ProfileGridTile(
    tile: ProfileTile,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(tile.label)
    Column(
        modifier =
        modifier
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            // The whole tile, icon and caption together, is the target: a bare 20dp glyph is far
            // under Material's minimum, and the caption is what the eye aims at.
            .clickable(onClickLabel = label, onClick = tile.onClick)
            .padding(vertical = Spacing.sm, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterVertically),
    ) {
        BadgedBox(
            badge = {
                if (tile.hasUnreadResults) {
                    val description = stringResource(tile.unreadDescription)
                    Badge(Modifier.semantics { contentDescription = description })
                }
            },
        ) {
            PlazaIcon(tile.icon, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, lineBreak = LineBreak.Heading),
            textAlign = TextAlign.Center,
            // A translated calculator caption has an explicit line break. Fit both lines
            // inside their quarter of the grid, including at larger system text sizes.
            autoSize = if (tile.label == Res.string.profile_tile_vps_calculator) {
                TextAutoSize.StepBased(minFontSize = 1.sp, maxFontSize = MaterialTheme.typography.labelSmall.fontSize)
            } else {
                null
            },
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 9f: the useful signed-out version of 我的 — why to sign in, the button, and the community tools a
 * guest can already use.
 */
@Composable
private fun SignedOutProfile(
    onSignIn: () -> Unit,
    destinations: ProfileDestinations,
    hasUnreadLotteryResults: Boolean,
    hasUnreadMail: Boolean,
    allowTwoColumns: Boolean,
    showNewYear2027Banner: Boolean,
    onExploreNewYear2027: () -> Unit,
    onDismissNewYear2027Banner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val newYear2027Banner: (@Composable () -> Unit)? =
        if (showNewYear2027Banner) {
            {
                NewYear2027ProfileBanner(
                    signedIn = false,
                    onExploreAbout = onExploreNewYear2027,
                    onDismiss = onDismissNewYear2027Banner,
                )
            }
        } else {
            null
        }
    val welcome: @Composable () -> Unit = {
        LayerCard(
            shape = MaterialTheme.shapes.extraLarge,
            contentPadding = PaddingValues(start = 20.dp, top = 24.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                WelcomeMark()
                Text(
                    text = stringResource(Res.string.profile_signed_out_title, siteName),
                    // Balanced rather than greedy: a heading this long otherwise leaves one character on
                    // its second line.
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, lineBreak = LineBreak.Heading),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 16.dp).semantics { heading() },
                )
                Text(
                    text = stringResource(Res.string.profile_signed_out_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
    val benefits: @Composable () -> Unit = {
        LayerCard(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SignedOutBenefit(
                icon = Icons.Default.Edit,
                title = stringResource(Res.string.profile_guest_benefit_post),
                subtitle = stringResource(Res.string.profile_guest_benefit_post_hint),
            )
            SignedOutBenefit(
                icon = Icons.Default.Email,
                title = stringResource(Res.string.profile_guest_benefit_messages),
                subtitle = stringResource(Res.string.profile_guest_benefit_messages_hint),
            )
            SignedOutBenefit(
                icon = PlazaIcons.EventAvailable,
                title = stringResource(Res.string.profile_guest_benefit_attendance),
                subtitle = stringResource(Res.string.profile_guest_benefit_attendance_hint),
            )
        }
    }
    val signIn: @Composable () -> Unit = {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MediumButton(onClick = onSignIn, icon = PlazaIcons.Login, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.profile_sign_in, siteName))
            }
            destinations.accounts?.let { open ->
                TextButton(onClick = open) { Text(stringResource(Res.string.accounts_title)) }
            }
            Text(
                text = stringResource(Res.string.profile_sign_in_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    val guestTools: @Composable () -> Unit = {
        // The four tools 9f draws, then 社区工具 itself: that page also holds 友站, 关于社区 and
        // 邀请好友, which a guest used to reach through it and still should.
        ProfileGridCard(
            listOfNotNull(
                ProfileTile(Res.string.profile_tile_award, PlazaIcons.MenuBook, destinations.award),
                ProfileTile(Res.string.profile_tile_ruling, PlazaIcons.Gavel, destinations.ruling),
                ProfileTile(Res.string.lottery_title, PlazaIcons.Alarm, destinations.lotteryAssistant, hasUnreadLotteryResults),
                ProfileTile(Res.string.profile_tile_lucky, PlazaIcons.Casino, destinations.lucky),
                ProfileTile(
                    Res.string.profile_tile_providers,
                    Icons.Default.ShoppingCart,
                    destinations.providers,
                ),
                ProfileTile(Res.string.profile_tools, PlazaIcons.DashboardCustomize, destinations.tools),
                ProfileTile(Res.string.mail_title, Icons.Default.Email, destinations.mail, hasUnreadMail, Res.string.mail_unread),
                destinations.serverProbe?.let { ProfileTile(Res.string.probe_title, PlazaIcons.Dns, it) },
            ),
        )
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val contentWidth = profileContentWidth(maxWidth, LocalIosPad.current, allowTwoColumns)
        if (allowTwoColumns && maxWidth >= PROFILE_TWO_COLUMN_MIN_WIDTH) {
            // The signed-in page's split, for the same reason: why to sign in on the left, what a
            // guest can already use on the right.
            Row(
                modifier =
                Modifier
                    .fillMaxSize()
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = contentWidth)
                    .padding(horizontal = LayerPageGutter),
                horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
            ) {
                Column(
                    modifier =
                    Modifier
                        .weight(PROFILE_ACCOUNT_COLUMN_WEIGHT)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    newYear2027Banner?.invoke()
                    welcome()
                    benefits()
                    signIn()
                }
                Column(
                    modifier =
                    Modifier
                        .weight(1f - PROFILE_ACCOUNT_COLUMN_WEIGHT)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 24.dp),
                ) {
                    guestTools()
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = contentWidth),
                contentPadding = PaddingValues(start = LayerPageGutter, end = LayerPageGutter, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "welcome") {
                    if (newYear2027Banner != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            newYear2027Banner()
                            welcome()
                        }
                    } else {
                        welcome()
                    }
                }
                item(key = "benefits") { benefits() }
                item(key = "sign-in") { signIn() }
                item(key = "guest-tools") { guestTools() }
            }
        }
    }
}

/** 9f's mark: a person on a leaf-shaped blob. Decorative — the heading under it says everything. */
@Composable
private fun WelcomeMark() {
    Surface(
        modifier = Modifier.size(96.dp),
        shape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 50, bottomStartPercent = 0),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            PlazaIcon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(40.dp))
        }
    }
}

@Composable
private fun SignedOutBenefit(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(
            modifier = Modifier.size(40.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlazaIcon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val UNKNOWN = "—"

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "n1 我的 · 分区图标直达")
@Composable
private fun ProfileSignedInPreview() {
    PlazaTheme {
        ProfileScreen(
            state =
            ProfileUiState(
                isSignedIn = true,
                uid = 88423,
                displayName = "nodyssey_dev",
                level = "Lv 3",
                registeredYear = 2023,
                registeredMonth = 5,
                chickenCount = 1_284,
                starCount = 356,
            ),
            destinations = ProfileDestinations(),
            onSignIn = {},
            onRetry = {},
            onOpenWebsite = {},
            onVerify = {},
            onAttendance = {},
            onAttendanceBoard = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800, name = "c7 我的 · 未登录")
@Preview(
    showBackground = true,
    widthDp = 360,
    heightDp = 800,
    // `uiMode = UI_MODE_NIGHT_YES` used to be here; that constant is `android.content.res`, and the
    // preview is the only thing in this file that ever named it. The dark variant is one theme
    // parameter away — see the preview body — so the tooling flag is not what it was buying.
    name = "c7 我的 · 未登录 · dark",
)
@Composable
private fun ProfileSignedOutPreview() {
    PlazaTheme {
        ProfileScreen(
            state = ProfileUiState(),
            destinations = ProfileDestinations(),
            onSignIn = {},
            onRetry = {},
            onOpenWebsite = {},
            onVerify = {},
            onAttendance = {},
            onAttendanceBoard = {},
        )
    }
}
