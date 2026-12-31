package io.github.nodyssey

import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.model.TitleKeywordKind
import io.github.nodyssey.ui.login.WebViewGoal
import io.github.nodyssey.ui.onboarding.HelpRoute
import io.github.nodyssey.ui.settings.AboutAppRoute
import io.github.nodyssey.ui.settings.AboutAppViewModel
import io.github.nodyssey.ui.settings.AboutCommunityScreen
import io.github.nodyssey.ui.settings.AppLinks
import io.github.nodyssey.ui.settings.ChangelogRoute
import io.github.nodyssey.ui.settings.ChangelogViewModel
import io.github.nodyssey.ui.settings.CommunityLinks
import io.github.nodyssey.ui.settings.DohSettingsRoute
import io.github.nodyssey.ui.settings.DohSettingsViewModel
import io.github.nodyssey.ui.settings.NetworkCheckRoute
import io.github.nodyssey.ui.settings.NetworkCheckViewModel
import io.github.nodyssey.ui.settings.NotificationSettingsRoute
import io.github.nodyssey.ui.settings.NotificationSettingsViewModel
import io.github.nodyssey.ui.settings.OpenSourceLicensesScreen
import io.github.nodyssey.ui.settings.PrivacyRoute
import io.github.nodyssey.ui.settings.PrivacyViewModel
import io.github.nodyssey.ui.settings.ProxySettingsRoute
import io.github.nodyssey.ui.settings.ProxySettingsViewModel
import io.github.nodyssey.ui.settings.SettingsRoute
import io.github.nodyssey.ui.settings.SettingsViewModel
import io.github.nodyssey.ui.settings.TitleKeywordsRoute
import io.github.nodyssey.ui.settings.TitleKeywordsViewModel
import io.github.nodyssey.ui.settings.TrackedThreadsRoute
import io.github.nodyssey.ui.settings.TrackedThreadsViewModel
import io.github.nodyssey.ui.settings.theme.DynamicColorRoute
import io.github.nodyssey.ui.settings.theme.ThemeSettingsRoute
import io.github.nodyssey.ui.settings.theme.ThemeSettingsViewModel
import io.github.plaza.designsys.component.rememberSilentClipboardCopy
import kotlinx.coroutines.launch

/**
 * 设置 and everything under it: appearance, notifications, network, and the 关于 pages.
 *
 * One of the region files `Navigation.kt`'s `destinationProvider` assembles; see [StackEntryScope]
 * for the capture rules they all share.
 */
internal fun EntryProviderScope<NavKey>.settingsEntries(nav: StackEntryScope) = with(nav) {
    entry<SettingsKey> {
        val viewModel: SettingsViewModel =
            viewModel(factory = SettingsViewModel.factory(container))
        SettingsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(SettingsKey),
            onOpenTheme = { backStack.add(ThemeSettingsKey) },
            onOpenNotifications = { backStack.add(NotificationSettingsKey) },
            onOpenProxy = { backStack.add(ProxySettingsKey) },
            onOpenDoh = { backStack.add(DohSettingsKey) },
            onOpenNetworkCheck = { backStack.add(NetworkCheckKey) },
            onOpenImageHost = { backStack.add(ImageHostKey) },
            onOpenStickers = { backStack.add(StickerManageKey) },
            onOpenAbout = { backStack.add(AboutAppKey) },
            onOpenLicenses = { backStack.add(OpenSourceLicensesKey) },
            onOpenBlockKeywords = { backStack.add(AccountBlockListKey(titles = true)) },
        )
    }

    entry<TitleKeywordsKey> { key ->
        val kind = if (key.alerts) TitleKeywordKind.ALERT else TitleKeywordKind.BLOCK
        val viewModel: TitleKeywordsViewModel =
            viewModel(key = "title-keywords-$kind", factory = TitleKeywordsViewModel.factory(container, kind))
        TitleKeywordsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(key),
        )
    }

    entry<ThemeSettingsKey> {
        val viewModel: ThemeSettingsViewModel =
            viewModel(factory = ThemeSettingsViewModel.factory(container))
        ThemeSettingsRoute(
            viewModel = viewModel,
            onOpenPreferences = { backStack.add(AccountPreferencesKey) },
            onBack = backStack.rememberEntryBack(ThemeSettingsKey),
        )
    }

    // Nothing navigates here since 主题 took these controls inline; kept so that a back stack saved
    // while it was on top still restores. See `DynamicColorScreen`.
    entry<DynamicColorKey> {
        val viewModel: ThemeSettingsViewModel =
            viewModel(factory = ThemeSettingsViewModel.factory(container))
        DynamicColorRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(DynamicColorKey),
        )
    }

    entry<NotificationSettingsKey> {
        val viewModel: NotificationSettingsViewModel =
            viewModel(factory = NotificationSettingsViewModel.factory(container))
        NotificationSettingsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(NotificationSettingsKey),
            // 绑定 Telegram lives on 联系方式 (d6 3/4), the site's own binding entry.
            onOpenTelegram = { backStack.add(AccountContactKey) },
            onOpenAlertKeywords = { backStack.add(TitleKeywordsKey(alerts = true)) },
            onOpenTrackedThreads = { backStack.add(TrackedThreadsKey) },
            onOpenLottery = if (container.lotteryRepository != null) ({ backStack.add(LotteryKey) }) else null,
        )
    }

    entry<TrackedThreadsKey> {
        val viewModel: TrackedThreadsViewModel =
            viewModel(factory = TrackedThreadsViewModel.factory(container))
        TrackedThreadsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(TrackedThreadsKey),
            onOpenThread = { postId -> backStack.add(PostDetailKey(postId)) },
        )
    }

    entry<ProxySettingsKey> {
        val viewModel: ProxySettingsViewModel =
            viewModel(factory = ProxySettingsViewModel.factory(container))
        ProxySettingsRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(ProxySettingsKey),
        )
    }

    entry<DohSettingsKey> {
        // Null on a platform that cannot apply a DoH server at all, where the row in 设置
        // that leads here is not drawn either. Nothing is drawn if it is reached some other
        // way, which is the honest answer for a screen whose every control would write a
        // setting nothing reads.
        container.doh?.let { doh ->
            val viewModel: DohSettingsViewModel =
                viewModel(factory = DohSettingsViewModel.factory(doh, container.clock))
            DohSettingsRoute(
                viewModel = viewModel,
                onBack = backStack.rememberEntryBack(DohSettingsKey),
            )
        }
    }

    entry<NetworkCheckKey> {
        // Null where the platform has no implementation, where the row in 设置 that leads
        // here is not drawn either — the same treatment DohSettingsKey above gets, for the
        // same reason.
        container.networkDiagnostics?.let { diagnostics ->
            val viewModel: NetworkCheckViewModel =
                viewModel(factory = NetworkCheckViewModel.factory(diagnostics))
            NetworkCheckRoute(
                viewModel = viewModel,
                onBack = backStack.rememberEntryBack(NetworkCheckKey),
            )
        }
    }

    entry<AboutAppKey> {
        val viewModel: AboutAppViewModel =
            viewModel(factory = AboutAppViewModel.factory(container))
        AboutAppRoute(
            viewModel = viewModel,
            onBack = backStack.rememberEntryBack(AboutAppKey),
            onOpenChangelog = { backStack.add(ChangelogKey) },
            onOpenHelp = { backStack.add(HelpKey) },
            onOpenLicenses = { backStack.add(OpenSourceLicensesKey) },
            onOpenUri = openExternalUrl,
        )
    }

    entry<HelpKey> {
        val scope = rememberCoroutineScope()
        HelpRoute(
            onBack = backStack.rememberEntryBack(HelpKey),
            // Clearing the flag is the whole of "show it again": the root draws 新手引导 whenever it
            // is false, and 使用帮助 is two screens deep in the stack it draws over. Popping to the
            // root as well would be a second answer to the same question, and the wrong one — the
            // guide is over in four taps and Back should land where it was opened from.
            onReplayGuide = { scope.launch { container.settingsRepository.setOnboardingSeen(false) } },
        )
    }

    entry<AboutCommunityKey> {
        val copyRss = rememberSilentClipboardCopy()
        AboutCommunityScreen(
            onBack = backStack.rememberEntryBack(AboutCommunityKey),
            onOpenAboutSite = {
                backStack.add(
                    WebKey(
                        NodeSeekSite.BASE_URL + NodeSeekSite.ABOUT_PATH,
                        aboutSiteTitle,
                        WebViewGoal.MANAGE,
                    ),
                )
            },
            onOpenPrivacy = { backStack.add(PrivacyKey) },
            onOpenUri = { uri ->
                if (NodeSeekSite.isExternalWebUrl(uri)) {
                    openExternalUrl(uri)
                } else if (uri == CommunityLinks.EMAIL) {
                    runCatching { uriHandler.openUri(uri) }
                }
            },
            // The screen shows its own snackbar, so this is the copy that stays quiet.
            onCopyRss = { copyRss(rssLabel, CommunityLinks.RSS) },
        )
    }

    entry<PrivacyKey> {
        val privacyViewModel: PrivacyViewModel =
            viewModel(factory = PrivacyViewModel.factory(container))
        PrivacyRoute(
            viewModel = privacyViewModel,
            onBack = backStack.rememberEntryBack(PrivacyKey),
            // 「在浏览器中打开原文」 says the browser and means it — the terms are a public
            // page, and a reader checking what they agreed to may well want it outside the
            // app that is quoting it. The web view below is the fallback for when no
            // browser takes the intent.
            onOpenOriginal = {
                openExternalUrl(NodeSeekSite.BASE_URL + NodeSeekSite.TERMS_OF_SERVICE_PATH)
            },
            onOpenWebFallback = {
                backStack.add(
                    WebKey(
                        NodeSeekSite.BASE_URL + NodeSeekSite.TERMS_OF_SERVICE_PATH,
                        privacyTitle,
                        WebViewGoal.MANAGE,
                    ),
                )
            },
        )
    }

    entry<ChangelogKey> {
        val changelogViewModel: ChangelogViewModel =
            viewModel(factory = ChangelogViewModel.factory(container))
        ChangelogRoute(
            viewModel = changelogViewModel,
            onBack = backStack.rememberEntryBack(ChangelogKey),
            onOpenReleases = { openExternalUrl(AppLinks.RELEASES) },
            onOpenUri = { openExternalUrl(it) },
        )
    }

    entry<OpenSourceLicensesKey> {
        OpenSourceLicensesScreen(
            onBack = backStack.rememberEntryBack(OpenSourceLicensesKey),
            onOpenUri = openExternalUrl,
        )
    }
}
