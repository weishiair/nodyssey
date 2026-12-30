package io.github.nodyssey

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.ui.compare.ReportCompareRoute
import io.github.nodyssey.ui.compare.ReportCompareViewModel
import io.github.nodyssey.ui.login.WebViewGoal
import io.github.nodyssey.ui.lottery.LotteryRoute
import io.github.nodyssey.ui.lottery.LotteryViewModel
import io.github.nodyssey.ui.mail.MailComposeRoute
import io.github.nodyssey.ui.mail.MailComposeViewModel
import io.github.nodyssey.ui.mail.MailDetailRoute
import io.github.nodyssey.ui.mail.MailDetailViewModel
import io.github.nodyssey.ui.mail.MailDraftsRoute
import io.github.nodyssey.ui.mail.MailDraftsViewModel
import io.github.nodyssey.ui.mail.MailInboxRoute
import io.github.nodyssey.ui.mail.MailInboxViewModel
import io.github.nodyssey.ui.tools.AwardRoute
import io.github.nodyssey.ui.tools.AwardViewModel
import io.github.nodyssey.ui.tools.CommunityToolsScreen
import io.github.nodyssey.ui.tools.InviteRoute
import io.github.nodyssey.ui.tools.InviteViewModel
import io.github.nodyssey.ui.tools.LuckyRoute
import io.github.nodyssey.ui.tools.LuckyViewModel
import io.github.nodyssey.ui.tools.ProbeNodeRoute
import io.github.nodyssey.ui.tools.ProbeRoute
import io.github.nodyssey.ui.tools.ProbeViewModel
import io.github.nodyssey.ui.tools.RulingRoute
import io.github.nodyssey.ui.tools.RulingViewModel
import io.github.nodyssey.ui.tools.VpsCalculatorRoute
import io.github.nodyssey.ui.tools.VpsCalculatorViewModel
import io.github.nodyssey.ui.viewer.rememberImageGallerySaver

/**
 * 社区工具 and the boards behind it: 加精, 抽奖, 邀请, 仲裁, 测评对比, and 关于社区.
 *
 * One of the region files `Navigation.kt`'s `destinationProvider` assembles; see [StackEntryScope]
 * for the capture rules they all share.
 */
internal fun EntryProviderScope<NavKey>.toolsEntries(nav: StackEntryScope) = with(nav) {
    entry<CommunityToolsKey> {
        CommunityToolsScreen(
            onBack = backStack.rememberEntryBack(CommunityToolsKey),
            onAward = { backStack.add(AwardKey) },
            onProviders = { openWebUrl(NodeSeekSite.BASE_URL + NodeSeekSite.PROVIDERS_PATH) },
            onFriends = { openWebUrl(NodeSeekSite.BASE_URL + NodeSeekSite.FRIENDS_PATH) },
            onLucky = { backStack.add(LuckyKey) },
            onInvite = { backStack.add(InviteKey) },
            onRuling = { backStack.add(RulingKey) },
            onReportCompare = { backStack.add(ReportCompareKey) },
            onAboutCommunity = { backStack.add(AboutCommunityKey) },
            onMail = { backStack.add(MailInboxKey) },
            onVpsCalculator = if (container.vpsCalculatorRepository != null) ({ backStack.add(VpsCalculatorKey) }) else null,
            onProbe = if (container.probeRepository != null) ({ backStack.add(ServerProbeKey) }) else null,
        )
    }

    entry<VpsCalculatorKey> {
        val repository = container.vpsCalculatorRepository
        if (repository != null) {
            val saver = rememberImageGallerySaver(container.dispatchers)
            VpsCalculatorRoute(
                viewModel = viewModel(factory = VpsCalculatorViewModel.factory(container)),
                saveImage = { bitmap -> saver.save(bitmap, "vps-calculator-${container.clock.nowMillis()}.png") },
                onBack = backStack.rememberEntryBack(VpsCalculatorKey),
            )
        }
    }

    entry<ServerProbeKey> {
        container.probeRepository?.let { repository ->
            ProbeRoute(
                viewModel = viewModel(factory = ProbeViewModel.factory(repository)),
                turnstileEnabled = container.probeTurnstileEnabled,
                userAgent = container.userAgent,
                onBack = backStack.rememberEntryBack(ServerProbeKey),
                onOpenNode = { panelId, nodeId -> backStack.add(ServerProbeNodeKey(panelId, nodeId)) },
            )
        }
    }

    entry<ServerProbeNodeKey> { key ->
        container.probeRepository?.let { repository ->
            ProbeNodeRoute(
                viewModel = viewModel(factory = ProbeViewModel.factory(repository)),
                panelId = key.panelId,
                nodeId = key.nodeId,
                turnstileUserAgent = container.userAgent.takeIf { container.probeTurnstileEnabled },
                onBack = backStack.rememberEntryBack(key),
            )
        }
    }

    entry<MailInboxKey> { key ->
        val viewModel: MailInboxViewModel = viewModel(factory = MailInboxViewModel.factory(container))
        MailInboxRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key, list = true),
            onOpenMail = { mail ->
                backStack.openFromList(key, MailDetailKey(mail.mailboxId, mail.id), isListDetailExpanded())
            },
            onCompose = { generation, mailboxId -> backStack.add(MailComposeKey(generation, mailboxId)) },
            onOpenDrafts = { generation -> backStack.add(MailDraftsKey(generation)) },
            onOpenWebsite = openExternalUrl,
            session = container.sessionRepository,
            userAgent = container.userAgent,
        )
    }

    entry<MailComposeKey> { key ->
        val viewModel: MailComposeViewModel =
            viewModel(factory = MailComposeViewModel.factory(container, key.generation, key.mailboxId, key.draftId))
        MailComposeRoute(
            viewModel = viewModel,
            onClose = backStack.rememberEntryBack(key),
            onOpenDrafts = { backStack.add(MailDraftsKey(key.generation)) },
        )
    }

    entry<MailDraftsKey> { key ->
        val viewModel: MailDraftsViewModel = viewModel(factory = MailDraftsViewModel.factory(container.mailRepository, key.generation))
        MailDraftsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key),
            onOpen = { id ->
                if (!backStack.popIfTop(key)) return@MailDraftsRoute
                val composer = backStack.last()
                if (composer is MailComposeKey) backStack.popIfTop(composer)
                backStack.add(MailComposeKey(key.generation, null, id))
            },
        )
    }

    entry<MailDetailKey> { key ->
        val viewModel: MailDetailViewModel = viewModel(
            factory = MailDetailViewModel.factory(container, key.mailboxId, key.mailId),
        )
        MailDetailRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key),
            onOpenWebsite = openExternalUrl,
        )
    }

    entry<ReportCompareKey> {
        val viewModel: ReportCompareViewModel =
            viewModel(factory = ReportCompareViewModel.factory(container))
        ReportCompareRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(ReportCompareKey),
            onOpenPost = { postId, floor -> backStack.add(PostDetailKey(postId, floor = floor)) },
        )
    }

    entry<AwardKey> {
        val viewModel: AwardViewModel =
            viewModel(factory = AwardViewModel.factory(container))
        AwardRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(AwardKey),
            onPostClick = { backStack.add(PostDetailKey(it)) },
            // Reading and verifying split here: the page itself is read in MANAGE like every
            // other screen, while a challenge is solved in CHALLENGE — MANAGE waits for no
            // cookie, so it would have left the wall open with nothing saying the errand was
            // finished.
            onOpenBrowser = openWebUrl,
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            onSignIn = { backStack.add(SignInKey) },
        )
    }

    entry<LotteryKey> {
        LotteryRoute(
            viewModel = viewModel(factory = LotteryViewModel.factory(container)),
            onBack = backStack.rememberEntryBack(LotteryKey),
            onOpenThread = { backStack.add(PostDetailKey(it)) },
            onOpenBrowser = openWebUrl,
            onSignIn = { backStack.add(SignInKey) },
            onVerify = { backStack.add(WebKey(it, siteTitle, WebViewGoal.CHALLENGE)) },
            onCreate = { backStack.add(LuckyKey) },
        )
    }

    entry<LuckyKey> {
        val viewModel: LuckyViewModel =
            viewModel(factory = LuckyViewModel.factory(container))
        LuckyRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(LuckyKey),
            onOpenBrowser = openWebUrl,
        )
    }

    entry<InviteKey> {
        val viewModel: InviteViewModel =
            viewModel(factory = InviteViewModel.factory(container))
        InviteRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(InviteKey),
            onBuyOnSite = { backStack.add(inviteWebKey(siteTitle)) },
        )
    }

    entry<RulingKey> {
        val viewModel: RulingViewModel =
            viewModel(factory = RulingViewModel.factory(container))
        RulingRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(RulingKey),
            onPostClick = { postId, floor ->
                backStack.add(PostDetailKey(postId, floor = floor?.let { "#$it" }))
            },
            onUserClick = openSpace,
            onOpenBrowser = openWebUrl,
            onVerify = { url ->
                backStack.add(WebKey(url, siteTitle, WebViewGoal.CHALLENGE))
            },
            onSignIn = { backStack.add(SignInKey) },
        )
    }
}

/** Buying an invite code is a site-side spend; the app only confirms it. */
private fun inviteWebKey(title: String): WebKey =
    WebKey(NodeSeekSite.BASE_URL + NodeSeekSite.INVITE_PATH, title, WebViewGoal.MANAGE)
