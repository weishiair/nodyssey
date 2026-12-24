package io.github.nodyssey

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.settings.ColorSource
import io.github.nodyssey.data.settings.ScrollDamping
import io.github.nodyssey.data.settings.ThemeMode
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.account.AccountMessage
import io.github.nodyssey.ui.common.ApplyDisplayRefreshRate
import io.github.nodyssey.ui.common.LocalAppName
import io.github.nodyssey.ui.common.LocalBottomBarPosition
import io.github.nodyssey.ui.common.LocalBottomBarStyle
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.LocalReadMarkPaint
import io.github.nodyssey.ui.common.ProvideUserNotes
import io.github.nodyssey.ui.common.ReadMarkPaint
import io.github.nodyssey.ui.common.SystemBarsMatchTheme
import io.github.nodyssey.ui.common.clearFocusOnBlankTap
import io.github.nodyssey.ui.common.dismissesKeyboardOnBlankTap
import io.github.nodyssey.ui.common.rememberBrowserLinks
import io.github.nodyssey.ui.common.rememberReducedMotionEnabled
import io.github.nodyssey.ui.compare.LocalReportCompareBasket
import io.github.nodyssey.ui.compare.rememberReportCompareBasket
import io.github.nodyssey.ui.composer.LocalImageHostRepository
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.nodyssey.ui.onboarding.OnboardingScreen
import io.github.nodyssey.ui.postdetail.LocalAccountBadgeStyle
import io.github.nodyssey.ui.postdetail.LocalHideUserSignatures
import io.github.nodyssey.ui.postdetail.accountBadgeStyleInForce
import io.github.nodyssey.ui.richtext.LocalReportFormat
import io.github.nodyssey.ui.richtext.LocalReportTheme
import io.github.nodyssey.ui.richtext.ReportThemePreference
import io.github.nodyssey.ui.settings.ApplyAppLanguage
import io.github.nodyssey.ui.settings.ProvideAppLanguage
import io.github.nodyssey.ui.settings.rememberAppLinkHandlingEnabled
import io.github.nodyssey.ui.settings.rememberAppLinkSettingsLauncher
import io.github.nodyssey.ui.settings.theme.HolidayActions
import io.github.nodyssey.ui.settings.theme.HolidaySyncResult
import io.github.nodyssey.ui.settings.theme.LocalActiveHoliday
import io.github.nodyssey.ui.settings.theme.LocalHolidayActions
import io.github.nodyssey.ui.settings.theme.LocalHolidayDate
import io.github.nodyssey.ui.settings.theme.activeCharacterPalette
import io.github.nodyssey.ui.settings.theme.activeHoliday
import io.github.nodyssey.ui.settings.theme.activePreset
import io.github.nodyssey.ui.settings.theme.collectHolidayAccountSync
import io.github.nodyssey.ui.settings.theme.colorScheme
import io.github.nodyssey.ui.settings.theme.holidayOn
import io.github.nodyssey.ui.settings.theme.occurrence
import io.github.nodyssey.ui.settings.theme.rememberActiveSeed
import io.github.nodyssey.ui.settings.theme.rememberHolidayDate
import io.github.nodyssey.ui.settings.theme.saveHolidayThemePreference
import io.github.nodyssey.ui.settings.theme.toPlaza
import io.github.nodyssey.ui.sticker.LocalStickerLibrary
import io.github.plaza.designsys.component.LocalLinkPrefetcher
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.ProvideReadingFling
import io.github.plaza.designsys.component.ReadingFlingFriction
import io.github.plaza.designsys.richtext.DismissTextSelectionOnTap
import io.github.plaza.designsys.richtext.LocalStickerSizing
import io.github.plaza.designsys.richtext.StickerSizing
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Uses the current theme while the Android shell disposes the previous site's navigation. */
@Composable
fun NodysseySiteSwitchPlaceholder(container: AppContainer, initialSettings: UserSettings?) {
    NodysseyChrome(container, initialSettings) {
        AccountSwitchPlaceholder()
    }
}

@Composable
internal fun AccountSwitchPlaceholder() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.Center) { PlazaSpinner() }
    }
}

/**
 * Everything the app draws, from the theme down.
 *
 * This is the whole of what a platform shell has to call: on Android that is `MainActivity`, which
 * since step D1 does nothing but resolve the intent it was started with and hand the result over.
 * Keeping the theme here rather than there is what lets the five theme helpers below stay `internal`
 * to this module — a shell that reaches into `ui.settings.theme` to build a `ColorScheme` is a shell
 * that has opinions about the app.
 *
 * @param initialSettings what the store held when the shell asked, before this composition existed,
 * or null if it could not get an answer. The one thing a shell is asked to fetch itself, because the
 * store answers asynchronously and the first frame cannot wait for it without going out in the
 * factory colours. Required rather than defaulted: a shell that forgets it is a shell that flashes.
 */
@Composable
fun NodysseyRoot(
    container: AppContainer,
    initialSettings: UserSettings?,
    initialTab: TopLevelDestination,
    launchRequest: LaunchRequest?,
    onLaunchRequestHandled: () -> Unit,
    modifier: Modifier = Modifier,
) {
    NodysseyChrome(container, initialSettings, modifier) { storedSettings ->
        Box {
            AccountBoundary(container) {
                MainNavigation(
                    container = container,
                    initialSettings = storedSettings ?: initialSettings,
                    initialTab = initialTab,
                    launchRequest = launchRequest,
                    onLaunchRequestHandled = onLaunchRequestHandled,
                )
            }
            /*
             * 新手引导, over the app rather than instead of it.
             *
             * Two reasons it is not an `if/else` around `MainNavigation`. A cold start would otherwise
             * have to paint something before the store has answered, and the only honest something is
             * blank — the very white flash 1.2.13 got rid of. And 再看一次引导 on 使用帮助 clears this
             * flag from two screens deep in the back stack: swapping `MainNavigation` out would take
             * that stack with it, so finishing the guide would land on 首页 rather than back where it
             * was asked for.
             *
             * The nullable read, not the defaulted `settings`: `onboardingSeen` is false before the
             * store has been read as well as after, and drawing the guide over that frame would show it
             * to everyone, once, on every launch.
             */
            if (storedSettings?.onboardingSeen == false) {
                val appLinksEnabled = rememberAppLinkHandlingEnabled()
                val openAppLinkSettings = rememberAppLinkSettingsLauncher()
                val scope = rememberCoroutineScope()
                OnboardingScreen(
                    onFinish = {
                        scope.launch { container.settingsRepository.setOnboardingSeen(true) }
                    },
                    appLinksEnabled = appLinksEnabled,
                    onOpenAppLinkSettings = openAppLinkSettings,
                )
            }
        }
    }
}

/**
 * The theme, the language and the app-wide composition locals, around whatever [content] is.
 *
 * Split out of [NodysseyRoot] because the iOS shell gives every screen its own `UIViewController`,
 * and so its own composition: each of those needs exactly this around it, and nothing of the
 * navigation [NodysseyRoot] puts inside it. [content] is handed the store's nullable answer for the
 * reason the comments below give — "not read yet" and "跟随系统" are different things.
 */
@Composable
internal fun NodysseyChrome(
    container: AppContainer,
    initialSettings: UserSettings?,
    modifier: Modifier = Modifier,
    content: @Composable (storedSettings: UserSettings?) -> Unit,
) {
    LotteryEffect(container)
    AutomaticAttendanceEffect(container)
    // Theme reads the settings SSOT directly. No copy is kept anywhere, so changing the setting can
    // never leave part of the app on the old value.
    //
    // [initialSettings] is that same store, read once before this composition existed, and it is
    // what stops a cold start from painting one frame in the factory settings. The store is read
    // asynchronously, so without it the first frame goes out on `UserSettings()` — pure white, and
    // 字体大小, 单手模式 and 墨水屏模式 at their defaults too — and the app visibly changes
    // colour a frame later when the disk answers.
    //
    // Still nullable, because a shell that could not get an answer in time hands over null rather
    // than a placeholder: 语言 has to be able to tell "the reader chose 跟随系统" from "nobody has
    // said yet", and a `UserSettings()` standing in for the second says the first. See the note on
    // `ApplyAppLanguage`.
    val storedSettings: UserSettings? by container.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = initialSettings)
    val settings = storedSettings ?: UserSettings()
    val session by container.sessionRepository.state.collectAsStateWithLifecycle()
    val today = rememberHolidayDate(container.clock)
    val holiday = remember(today, settings.holidayTheme, settings.skippedHolidays, settings.einkMode) {
        settings.activeHoliday(today)
    }

    // Pull the signed-in account's remote holiday preference once per sign-in or account switch,
    // waiting until any active AccountRepository transition has resumed AccountRequestGate.
    LaunchedEffect(container) {
        collectHolidayAccountSync(
            sessionState = container.sessionRepository.state,
            accountsState = container.accountRepository?.state ?: flowOf(null),
            settings = container.settingsRepository,
            fetchRemoteHolidayTheme = { container.accountSettingsRepository.holidayTheme() },
        )
    }

    ApplyDisplayRefreshRate(if (settings.einkMode) 0 else settings.displayRefreshRate)

    // 语言, put into the platform's own idea of a locale — the notification bodies `:app` posts,
    // what a WebView reports, `Accept-Language`, the separators a grouped number is written with.
    // Everything Compose draws is answered by `ProvideAppLanguage` below instead, which is why
    // nothing here recreates anything.
    ApplyAppLanguage(storedSettings?.appLanguage)

    val darkTheme = when {
        // 墨水屏模式 decides this rather than 明暗, and it decides it here rather than inside the theme
        // so that all four readers of the answer agree: the scheme, `LocalPlazaDarkTheme` (the Custom
        // Tab toolbar), `SystemBarsMatchTheme` (the status bar icons) and the site's own colour-scheme
        // cookie below. White on black leaves the heavier ghost on a reflective panel and saves
        // nothing, so an e-ink reader gets paper. 明暗 is greyed out on the settings screen while this
        // is on rather than left as a control that no longer moves anything.
        settings.einkMode -> false

        else -> when (settings.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    }

    // The site's own light/dark cookie, written into the jar every request and the in-app browser
    // share. It is here because this is the line that resolved 跟随系统 into an answer — and it is
    // written at all because the account endpoint refuses to include anybody's readme without it, so
    // an app that never writes it draws 「没有找到readme」on every profile. See
    // `SessionCookies.applyColorScheme`.
    LaunchedEffect(darkTheme) { container.sessionRepository.applyColorScheme(darkTheme) }

    // Outside the theme, because the strings its own screens read resolve against this and because
    // a language is not a colour. Changing it recomposes the tree underneath in the new language —
    // no restart, no black frame, and the scroll position and back stack stay where they were.
    // The nullable read, not the defaulted `settings`: handing the placeholder's SYSTEM to a frame
    // the store has not answered yet would reset the language `attachBaseContext` already applied,
    // and flash the device's language on every cold start — the same reason `ApplyAppLanguage`
    // above takes the nullable.
    ProvideAppLanguage(storedSettings?.appLanguage) {
        PlazaTheme(
            darkTheme = darkTheme,
            schemeOverride = holiday?.colorScheme(darkTheme),
            // The three sources differ only in where the seed came from; 动态取色 is the one that can
            // also skip the generator and take the OS's palette whole.
            seedColor = Color(rememberActiveSeed(settings)),
            paletteStyle = settings.paletteStyle.toPlaza(),
            // 角色预设 is the one answer that is not a seed at all: five whole schemes written by hand,
            // which is why they win over both of the lines above.
            characterPalette = activeCharacterPalette(settings),
            softPalette = activePreset(settings)?.softPalette,
            pureWhite = activePreset(settings)?.pureWhite == true,
            inkPaper = activePreset(settings)?.inkPaper == true,
            useSystemPalette =
            settings.colorSource == ColorSource.WALLPAPER && settings.wallpaperSystemPalette,
            fontScale = settings.fontScale,
            // 单手模式 reaches the twenty-odd screens that carry a `OneHandTopAppBar` through a
            // composition local, so none of them has to be told about the setting.
            oneHandMode = settings.oneHandMode,
            // Two questions with one answer. The OS's remove-animations setting is not an in-app
            // one — whoever asked the system for no motion asked every app — and 墨水屏模式 is not an
            // accessibility setting, but on electronic paper every frame is a physical refresh, so
            // both want the same snapped motion scheme.
            reducedMotion = rememberReducedMotionEnabled() || settings.einkMode,
            einkMode = settings.einkMode,
            frostedGlass = settings.effectiveFrostedGlass,
        ) {
            // Inside the theme on purpose: the system bar icons follow the answer PlazaTheme was just
            // given, not the OS's night mode — the same rule the Custom Tab colours already follow.
            SystemBarsMatchTheme(darkTheme)
            // Every link that leaves the app goes through LocalUriHandler — the explicit `openUri` calls
            // in Navigation and the ones Compose resolves for a link inside post text alike. Overriding
            // it here, inside the theme so the tab can match the colours on screen, is what makes
            // 外部链接打开方式 apply everywhere at once. 测评报告 and 表情大小 ride along for the same
            // reason: both are decided per post body, a post body turns up on six screens, and only this
            // one place has to read the setting.
            val stickerSizing =
                remember(settings.stickerUniformSize, settings.stickerSize) {
                    StickerSizing(
                        uniform = settings.stickerUniformSize,
                        uniformSize = settings.stickerSize.sp,
                    )
                }
            // The handler and the prefetcher are one object because on Android they are one connection
            // to the browser: what gets warmed on press is what the tab is then launched through.
            val browserLinks = rememberBrowserLinks()
            // 测评对比's basket rides here for the reason 测评报告 does: a report turns up wherever a
            // post body does, and the card is what adds to it.
            val reportCompareBasket = rememberReportCompareBasket(container.reportCompareStore)
            val scope = rememberCoroutineScope()
            val reportTheme = remember(settings.reportTheme, container, scope) {
                ReportThemePreference(settings.reportTheme) { theme ->
                    scope.launch { container.settingsRepository.setReportTheme(theme) }
                }
            }
            var holidaySyncError by remember(session.isSignedIn, session.accountFingerprint) {
                mutableStateOf<AccountMessage?>(null)
            }
            val holidayActions = remember(
                settings.holidayTheme,
                settings.einkMode,
                settings.skippedHolidays,
                session.isSignedIn,
                holidaySyncError,
                today,
                container,
                scope,
            ) {
                HolidayActions(
                    holidayThemeEnabled = settings.holidayTheme,
                    einkMode = settings.einkMode,
                    isSignedIn = session.isSignedIn,
                    skippedHolidays = settings.skippedHolidays,
                    syncError = holidaySyncError,
                    onToggleHolidayTheme = { enabled ->
                        holidaySyncError = null
                        scope.launch {
                            when (
                                val result = saveHolidayThemePreference(
                                    enabled = enabled,
                                    signedIn = session.isSignedIn,
                                    settings = container.settingsRepository,
                                    account = container.accountSettingsRepository,
                                    accountFingerprint = session.accountFingerprint,
                                )
                            ) {
                                HolidaySyncResult.Synced -> holidaySyncError = null
                                HolidaySyncResult.Superseded -> Unit
                                is HolidaySyncResult.Failed -> holidaySyncError = result.message
                            }
                        }
                    },
                    onRetryHolidaySync = {
                        holidaySyncError = null
                        scope.launch {
                            val latest = container.settingsRepository.settings.first().holidayTheme
                            when (
                                val result = saveHolidayThemePreference(
                                    enabled = latest,
                                    signedIn = session.isSignedIn,
                                    settings = container.settingsRepository,
                                    account = container.accountSettingsRepository,
                                    accountFingerprint = session.accountFingerprint,
                                )
                            ) {
                                HolidaySyncResult.Synced -> holidaySyncError = null
                                HolidaySyncResult.Superseded -> Unit
                                is HolidaySyncResult.Failed -> holidaySyncError = result.message
                            }
                        }
                    },
                    onDismissSyncError = { holidaySyncError = null },
                    onHolidayPaused = { paused ->
                        val period = holidayOn(today) ?: return@HolidayActions
                        scope.launch { container.settingsRepository.setHolidaySkipped(period.occurrence, paused) }
                    },
                )
            }
            CompositionLocalProvider(
                LocalHolidayDate provides today,
                LocalActiveHoliday provides holiday,
                LocalHolidayActions provides holidayActions,
                LocalUriHandler provides browserLinks.uriHandler,
                LocalBottomBarStyle provides settings.bottomBarStyle,
                LocalBottomBarPosition provides settings.bottomBarPosition,
                LocalLinkPrefetcher provides browserLinks.prefetcher,
                LocalReportFormat provides settings.reportFormat,
                LocalReportTheme provides reportTheme,
                LocalReportCompareBasket provides reportCompareBasket,
                LocalStickerSizing provides stickerSizing,
                LocalDisplayDensity provides settings.displayDensity,
                // 已读标记 rides here for the same reason 表情大小 does: three list surfaces paint a
                // card and none of them owns the setting, so the answer has to arrive from above or
                // it would drift between the feed and the search results. Null colour = the theme's.
                LocalReadMarkPaint provides ReadMarkPaint(
                    style = settings.readMarkStyle,
                    color = settings.readMarkColor?.let { Color(it) },
                ),
                LocalHideUserSignatures provides settings.hideUserSignatures,
                // 等级徽章颜色: a badge is drawn on every floor of a thread, by four row layouts.
                LocalAccountBadgeStyle provides settings.accountBadgeStyleInForce(),
                // 我的表情 rides here for the reason the basket does: three editors draw the panel and
                // every post body's long press can add to it. See `LocalStickerLibrary`.
                LocalStickerLibrary providesComputed { container.stickerLibrary },
                // The editors' 图床 key, for the same reason: three screens, no ViewModel of theirs.
                LocalImageHostRepository providesComputed { container.imageHostRepository },
                // The one thing on this list that is not a setting: it is what the platform says this
                // build is called, so that a debug build's screens say "Nodyssey·D" like its launcher
                // icon does. See `LocalAppName`.
                LocalAppName provides container.appVersion.label,
            ) {
                // 备注 rides here for the reason 测评报告 does: a name is drawn on five screens.
                ProvideUserNotes(container.userNoteStore) {
                    val focusManager = LocalFocusManager.current
                    Surface(
                        modifier =
                        modifier
                            .fillMaxSize()
                            .then(if (dismissesKeyboardOnBlankTap) Modifier.clearFocusOnBlankTap(focusManager) else Modifier),
                        color = MaterialTheme.colorScheme.background,
                    ) {
                        // A post body turns up on six screens, and a selection in any of them should go
                        // when the reader taps somewhere else — not only somewhere inside that body.
                        DismissTextSelectionOnTap {
                            ProvideReadingFling(settings.scrollDamping.flingFriction()) {
                                content(storedSettings)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 滚动阻尼's level as a multiple of the platform's fling friction; see [ReadingFlingFriction]. */
private fun ScrollDamping.flingFriction(): Float =
    when (this) {
        ScrollDamping.STANDARD -> ReadingFlingFriction.STANDARD
        ScrollDamping.MODERATE -> ReadingFlingFriction.MODERATE
        ScrollDamping.STRONG -> ReadingFlingFriction.STRONG
    }
