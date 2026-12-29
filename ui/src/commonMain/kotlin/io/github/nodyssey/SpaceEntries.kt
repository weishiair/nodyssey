package io.github.nodyssey

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.SpacePost
import io.github.nodyssey.ui.assets.AssetsRoute
import io.github.nodyssey.ui.assets.AssetsViewModel
import io.github.nodyssey.ui.assets.CreditRoute
import io.github.nodyssey.ui.assets.CreditViewModel
import io.github.nodyssey.ui.assets.StardustRoute
import io.github.nodyssey.ui.assets.StardustViewModel
import io.github.nodyssey.ui.bookmarks.BookmarksRoute
import io.github.nodyssey.ui.bookmarks.BookmarksViewModel
import io.github.nodyssey.ui.common.THREAD_ORIGIN_MY_TOPICS
import io.github.nodyssey.ui.common.spaceOrigin
import io.github.nodyssey.ui.history.ReadHistoryRoute
import io.github.nodyssey.ui.history.ReadHistoryViewModel
import io.github.nodyssey.ui.login.WebViewGoal
import io.github.nodyssey.ui.mycontent.MyCommentsRoute
import io.github.nodyssey.ui.mycontent.MyCommentsViewModel
import io.github.nodyssey.ui.mycontent.MyTopicsRoute
import io.github.nodyssey.ui.mycontent.MyTopicsViewModel
import io.github.nodyssey.ui.space.FollowRoute
import io.github.nodyssey.ui.space.FollowViewModel
import io.github.nodyssey.ui.space.UserSpaceRoute
import io.github.nodyssey.ui.space.UserSpaceViewModel
import io.github.nodyssey.ui.usernotes.UserNotesRoute
import io.github.nodyssey.ui.usernotes.UserNotesViewModel

/**
 * A person and their things: the space page, and the 我的 lists — 收藏, 浏览历史, 关注, 资产.
 *
 * One of the region files `Navigation.kt`'s `destinationProvider` assembles; see [StackEntryScope]
 * for the capture rules they all share.
 */
internal fun EntryProviderScope<NavKey>.spaceEntries(nav: StackEntryScope) = with(nav) {
    entry<UserSpaceKey> { key ->
        val viewModel: UserSpaceViewModel =
            viewModel(
                // The landing tab is part of the identity: 我的主页 and 我的收藏 are the same
                // uid, and without it in the key the second would reuse the first's tab.
                key = "space-${key.uid}-${key.openCollections}",
                factory =
                UserSpaceViewModel.factory(container, key.uid, key.isSelf, key.openCollections),
            )
        UserSpaceRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            onPostClick = { post, floor ->
                backStack.openFromList(
                    key,
                    PostDetailKey(
                        post.postId,
                        floor = floor,
                        preview = post.threadPreview(spaceOrigin(key.uid)),
                    ),
                    isListDetailExpanded(),
                )
            },
            // A comment has only the thread and the floor to open; there is nothing in the row for
            // the header to draw on its first frame, so it keeps the ordinary slide.
            onCommentClick = { postId, floor -> backStack.openFromList(key, PostDetailKey(postId, floor), isListDetailExpanded()) },
            // The same conversation screen 私信 opens from the notification tab (board 7f).
            // It reads and writes this thread through the site's own message endpoints, so
            // there is nothing here the web view was needed for.
            onMessage = { uid, name -> backStack.openFromList(key, MessageThreadKey(uid, name), isListDetailExpanded()) },
            // 空间页右上角的笔是「编辑资料」，直接进资料编辑页，不是账号设置的目录页。
            onEditProfile = { backStack.add(AccountProfileFieldsKey) },
            onOpenBrowser = openWebUrl,
            onLinkClick = openContentUrl,
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { backStack.add(WebKey(it, siteTitle, WebViewGoal.CHALLENGE)) },
        )
    }

    entry<BookmarksKey> { key ->
        val viewModel: BookmarksViewModel =
            viewModel(factory = BookmarksViewModel.factory(container))
        val selfUid by container.profileRepository.selfUid.collectAsStateWithLifecycle()
        BookmarksRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            onPostClick = { postId -> backStack.openFromList(key, PostDetailKey(postId), isListDetailExpanded()) },
            onOpenBrowser = openWebUrl,
            webPageUrl = selfUid?.let { NodeSeekSite.BASE_URL + NodeSeekSite.spaceTabPath(it, NodeSeekSite.SPACE_TAB_COLLECTIONS) } ?: NodeSeekSite.BASE_URL,
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
        )
    }

    entry<ReadHistoryKey> { key ->
        val viewModel: ReadHistoryViewModel =
            viewModel(factory = ReadHistoryViewModel.factory(container))
        ReadHistoryRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            onPostClick = { postId -> backStack.openFromList(key, PostDetailKey(postId), isListDetailExpanded()) },
        )
    }

    entry<MyTopicsKey> { key ->
        val viewModel: MyTopicsViewModel =
            viewModel(factory = MyTopicsViewModel.factory(container))
        val selfUid by container.profileRepository.selfUid.collectAsStateWithLifecycle()
        MyTopicsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            onPostClick = { post ->
                backStack.openFromList(key, PostDetailKey(post.postId, preview = post.threadPreview(THREAD_ORIGIN_MY_TOPICS)), isListDetailExpanded())
            },
            onBrowseFeed = openHomeTab,
            // `/space` needs the session's cookies, so a wall here is cleared in the app's own web
            // view rather than in the cookie-less system browser.
            // Reading is MANAGE like everywhere else; only the verify run is CHALLENGE.
            onOpenBrowser = openWebUrl,
            webPageUrl = selfUid?.let { NodeSeekSite.BASE_URL + NodeSeekSite.spaceTabPath(it, NodeSeekSite.SPACE_TAB_DISCUSSIONS) } ?: NodeSeekSite.BASE_URL,
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { backStack.add(WebKey(it, siteTitle, WebViewGoal.CHALLENGE)) },
        )
    }

    entry<MyCommentsKey> { key ->
        val viewModel: MyCommentsViewModel =
            viewModel(factory = MyCommentsViewModel.factory(container))
        val selfUid by container.profileRepository.selfUid.collectAsStateWithLifecycle()
        MyCommentsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            // The floor rides along, so the thread opens on the comment rather than at its top.
            onCommentClick = { postId, floor -> backStack.openFromList(key, PostDetailKey(postId, floor), isListDetailExpanded()) },
            onBrowseFeed = openHomeTab,
            onOpenBrowser = openWebUrl,
            webPageUrl = selfUid?.let { NodeSeekSite.BASE_URL + NodeSeekSite.spaceTabPath(it, NodeSeekSite.SPACE_TAB_COMMENTS) } ?: NodeSeekSite.BASE_URL,
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { backStack.add(WebKey(it, siteTitle, WebViewGoal.CHALLENGE)) },
        )
    }

    entry<FollowKey> { key ->
        val viewModel: FollowViewModel =
            viewModel(
                // The landing tab is part of the identity, as it is for a space page: 我的关注 and
                // 我的粉丝 are two tiles in 我的 and would otherwise share one view model whose tab
                // was set by whichever was opened first.
                key = "follow-${key.showFollowers}",
                factory = FollowViewModel.factory(container, key.showFollowers),
            )
        FollowRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key),
            onUserClick = openSpace,
            // `/fans` only exists for the signed-in user, so it follows the app's rule for
            // authenticated pages: the session's own web view, never the system browser.
            // Reading and verifying split here: the page is read in MANAGE like every other
            // screen, while a challenge is solved in CHALLENGE — the goal that closes itself
            // once the wall is down.
            onOpenBrowser = openWebUrl,
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            onSignIn = { backStack.add(SignInKey) },
        )
    }

    entry<UserNotesKey> {
        val viewModel: UserNotesViewModel =
            viewModel(factory = UserNotesViewModel.factory(container))
        UserNotesRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(UserNotesKey),
            onOpenUser = openSpace,
            onMessageUser = { uid, name -> backStack.add(MessageThreadKey(uid, name)) },
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
        )
    }

    entry<AssetsKey> {
        val viewModel: AssetsViewModel =
            viewModel(factory = AssetsViewModel.factory(container))
        val attendance = pendingAttendance.pending
        LaunchedEffect(attendance) { pendingAttendance.take()?.let(viewModel::signInForToday) }
        AssetsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(AssetsKey),
            onChickenLedger = { backStack.add(CreditKey) },
            onStardust = { backStack.add(StardustKey) },
            // In-app, not the system browser: a Cloudflare pass earned out there lands in
            // Chrome's cookie store, and the app's own retry keeps failing forever. Reading is
            // MANAGE like everywhere else; only the verify run is CHALLENGE.
            onOpenBrowser = openWebUrl,
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            onSignIn = { backStack.add(SignInKey) },
        )
    }

    entry<CreditKey> {
        val viewModel: CreditViewModel =
            viewModel(factory = CreditViewModel.factory(container))
        CreditRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(CreditKey),
            // `/credit` needs the session's cookies, so it opens in the app's own web view
            // like every other authenticated page.
            //
            // Reading and verifying split here: the page itself is read in MANAGE like every
            // other screen, while a challenge is solved in CHALLENGE — solving it is the whole
            // errand there, and MANAGE waits for no cookie, so it sat there after the wall came
            // down and left the reader to work out they were done.
            onOpenBrowser = openWebUrl,
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            onSignIn = { backStack.add(SignInKey) },
        )
    }

    entry<StardustKey> {
        val viewModel: StardustViewModel = viewModel(factory = StardustViewModel.factory(container))
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        // The ledger URL is per-member, so it exists only once the profile call has said who
        // we are; before that "在网页打开" can only offer the site's front page.
        val ledgerUrl = state.uid?.let { NodeSeekSite.BASE_URL + NodeSeekSite.stardustPath(it) }
        StardustRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(StardustKey),
            // The ledger needs the session's cookies, so it opens in-app like every other
            // authenticated page rather than in the cookie-less system browser.
            onOpenBrowser = {
                backStack.add(
                    WebKey(ledgerUrl ?: NodeSeekSite.BASE_URL, siteTitle, WebViewGoal.MANAGE),
                )
            },
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            webPageUrl = ledgerUrl,
        )
    }
}

/**
 * What a space or 我的主题帖 row already knows about the thread it opens.
 *
 * The thread header draws these before the request returns, and they are what the row's title,
 * name and board tag fly into. A row the site gave no author is not a preview with a blank name —
 * the header would show that blank until the request corrected it — so it hands back nothing, and
 * the thread keeps its ordinary slide the way a notification or a deep link does. The avatar is
 * absent for the same reason it is absent from the row: this payload carries none.
 */
internal fun SpacePost.threadPreview(origin: String): ThreadPreview? =
    authorName?.let { author ->
        ThreadPreview(
            title = title,
            authorName = author,
            categoryTitle = categoryTitle,
            categorySlug = categorySlug,
            replyCount = commentCount,
            origin = origin,
        )
    }
