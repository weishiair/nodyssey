package io.github.nodyssey.ios

import coil3.PlatformContext
import coil3.SingletonImageLoader
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.core.net.DynamicSignTransport
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.AppCacheStore
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AwardRepository
import io.github.nodyssey.data.BookmarksSync
import io.github.nodyssey.data.CategoryRepository
import io.github.nodyssey.data.CollectedPostMetaStore
import io.github.nodyssey.data.CommunityRepository
import io.github.nodyssey.data.CreditRepository
import io.github.nodyssey.data.FollowRepository
import io.github.nodyssey.data.InviteRepository
import io.github.nodyssey.data.MessageRepository
import io.github.nodyssey.data.NetworkAssetsRepository
import io.github.nodyssey.data.NetworkAwardRepository
import io.github.nodyssey.data.NetworkCommunityRepository
import io.github.nodyssey.data.NetworkCreditRepository
import io.github.nodyssey.data.NetworkFollowRepository
import io.github.nodyssey.data.NetworkInviteRepository
import io.github.nodyssey.data.NetworkMessageRepository
import io.github.nodyssey.data.NetworkPostDataSource
import io.github.nodyssey.data.NetworkProfileRepository
import io.github.nodyssey.data.NetworkRulingRepository
import io.github.nodyssey.data.NetworkSearchRepository
import io.github.nodyssey.data.NetworkStardustRepository
import io.github.nodyssey.data.NetworkTermsRepository
import io.github.nodyssey.data.NetworkUserSpaceRepository
import io.github.nodyssey.data.NetworkVoteRepository
import io.github.nodyssey.data.NotificationRepository
import io.github.nodyssey.data.OfflineFirstPostRepository
import io.github.nodyssey.data.OfflineLibrary
import io.github.nodyssey.data.OfflineThreadReader
import io.github.nodyssey.data.PostCollectionWriter
import io.github.nodyssey.data.PostPinWriter
import io.github.nodyssey.data.PostReactionWriter
import io.github.nodyssey.data.PostRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.ReadingHistoryAccounts
import io.github.nodyssey.data.ReadingPositionStore
import io.github.nodyssey.data.RoomCollectedPostMetaStore
import io.github.nodyssey.data.RoomReadingPositionStore
import io.github.nodyssey.data.RulingRepository
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.StardustRepository
import io.github.nodyssey.data.TermsRepository
import io.github.nodyssey.data.TitleKeywordStore
import io.github.nodyssey.data.TrackedThreadStore
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.data.UserSpaceRepository
import io.github.nodyssey.data.VoteRepository
import io.github.nodyssey.data.account.AccountSettingsRepository
import io.github.nodyssey.data.account.NetworkAccountSettingsRepository
import io.github.nodyssey.data.attendance.AttendanceSession
import io.github.nodyssey.data.attendance.AttendanceWriteGate
import io.github.nodyssey.data.attendance.AutoAttendance
import io.github.nodyssey.data.attendance.MultiAccountAttendance
import io.github.nodyssey.data.calculator.DefaultVpsCalculatorRepository
import io.github.nodyssey.data.composer.CommentComposerRepository
import io.github.nodyssey.data.composer.DefaultCommentComposerRepository
import io.github.nodyssey.data.composer.DefaultPostComposerRepository
import io.github.nodyssey.data.composer.DefaultPostEditor
import io.github.nodyssey.data.composer.ImageHostUploader
import io.github.nodyssey.data.composer.ImagePreparer
import io.github.nodyssey.data.composer.ImageUploader
import io.github.nodyssey.data.composer.PostComposerRepository
import io.github.nodyssey.data.composer.PostEditor
import io.github.nodyssey.data.createPreferenceDataStore
import io.github.nodyssey.data.diagnostics.AppIdentity
import io.github.nodyssey.data.diagnostics.ForumResponseDiagnostics
import io.github.nodyssey.data.diagnostics.NetworkDiagnostics
import io.github.nodyssey.data.diagnostics.SessionSummary
import io.github.nodyssey.data.dns.DataStoreDohSettings
import io.github.nodyssey.data.dns.DohCapabilities
import io.github.nodyssey.data.dns.DohSettings
import io.github.nodyssey.data.dns.DohSupport
import io.github.nodyssey.data.dns.ProxyAwareDoh
import io.github.nodyssey.data.dns.resolvesOverHttps
import io.github.nodyssey.data.imagehost.DataStoreImageHostSettings
import io.github.nodyssey.data.imagehost.DefaultImageHostRepository
import io.github.nodyssey.data.imagehost.ImageHostRepository
import io.github.nodyssey.data.imagehost.NodeImageAuthSession
import io.github.nodyssey.data.local.createNodeSeekDatabase
import io.github.nodyssey.data.lottery.LotteryRepository
import io.github.nodyssey.data.lottery.LotteryStore
import io.github.nodyssey.data.lottery.NetworkLotteryRepository
import io.github.nodyssey.data.mail.DataStoreMailCredentialStore
import io.github.nodyssey.data.mail.DefaultMailRepository
import io.github.nodyssey.data.mail.MailRepository
import io.github.nodyssey.data.offline.OfflineImageSource
import io.github.nodyssey.data.offline.OfflineSettingsStore
import io.github.nodyssey.data.offline.OfflineWorkScheduler
import io.github.nodyssey.data.offline.RoomOfflineLibrary
import io.github.nodyssey.data.probe.DataStoreProbeCredentialStore
import io.github.nodyssey.data.probe.DefaultProbeRepository
import io.github.nodyssey.data.proxy.DataStoreProxySettings
import io.github.nodyssey.data.proxy.ProxyClientKind
import io.github.nodyssey.data.proxy.ProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxySettings
import io.github.nodyssey.data.proxy.ProxyType
import io.github.nodyssey.data.proxy.routes
import io.github.nodyssey.data.security.LegacySecretMigration
import io.github.nodyssey.data.security.PlaintextSecretCipher
import io.github.nodyssey.data.session.AccountLocalData
import io.github.nodyssey.data.session.AccountRepository
import io.github.nodyssey.data.session.AccountRequestGate
import io.github.nodyssey.data.session.AccountSignOut
import io.github.nodyssey.data.session.NodeSeekSignInRepository
import io.github.nodyssey.data.session.SavedAccountStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.session.SignInRepository
import io.github.nodyssey.data.settings.ReportCompareStore
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.data.sticker.GitHubStickerSource
import io.github.nodyssey.data.sticker.StickerLibrary
import io.github.nodyssey.data.update.AppUpdateRepository
import io.github.nodyssey.data.update.ExternalAppUpdateRepository
import io.github.nodyssey.di.AppContainer
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.AppVersion
import io.github.plaza.core.crash.CrashReportStore
import io.github.plaza.core.crash.NoCrashReports
import io.github.plaza.core.net.AppleAccountCookies
import io.github.plaza.core.net.AppleCookieStore
import io.github.plaza.core.net.AppleEchResponse
import io.github.plaza.core.net.AppleEchTransport
import io.github.plaza.core.net.AppleProxyMonitor
import io.github.plaza.core.net.CookieScrubbingTransport
import io.github.plaza.core.net.EncryptedNameResolution
import io.github.plaza.core.net.EncryptedResolver
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.NSUrlSessionTransport
import io.github.plaza.core.net.ProxiedUrlSession
import io.github.plaza.core.net.ProxyRoute
import io.github.plaza.core.net.ProxyRouteType
import io.github.plaza.core.net.RetryingTransport
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.SiteHtmlClient
import io.github.plaza.core.net.UploadProgress
import io.github.plaza.core.net.UserAgent
import io.github.plaza.core.net.WebUrl
import io.github.plaza.core.net.appleEphemeralUrlSession
import io.github.plaza.core.net.appleUrlSession
import io.github.plaza.core.net.deviceAcceptLanguage
import io.github.plaza.core.readAppVersion
import io.github.plaza.core.runCatchingExceptCancellation
import io.github.plaza.core.update.ApkInstaller
import io.github.plaza.core.update.IosUpdateManifestSource
import io.github.plaza.core.update.isPreReleaseVersionName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import platform.Foundation.NSHTTPCookieStorage
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.UserNotifications.UNUserNotificationCenter

/**
 * The dependency graph on iOS — the counterpart of `DefaultAppContainer` in `:app`.
 *
 * Read side by side with that file, the interesting thing is how little differs. D3b counted thirty
 * of the thirty-six members as the same expression on both platforms, because steps A5–A7 put the
 * repositories, the database and the network contracts in `commonMain`; D3c sent the six image-host
 * clients and the vote signature after them, so [imageHostRepository] joined them. What is left here
 * is two sessions, a cookie jar, three directories and the platform services below.
 *
 * **Two sessions, where Android has three clients.** The split is the same one and drawn for the same
 * reason: [forumSession] carries the NodeSeek cookies and stamps the forum's `Referer`, and
 * [imageHostSession] carries neither, because every host behind it is a third party holding a
 * bearer-equivalent secret. The GitHub update check also uses the cookie-free session.
 *
 * **The proxy is a rebuilt session rather than a selector.** `NSURLSession` takes its proxy in
 * `connectionProxyDictionary`, which is part of the configuration a session is created from, so a
 * saved edit in 代理设置 cannot be applied to a live one — see [ProxiedUrlSession]. Both sessions read
 * the same setting and honour [ProxyScope] the same way the two Android clients do.
 *
 * @param userAgent resolved before the graph is built — see [NodysseyApp] and `resolveWebKitUserAgent`
 *   for why it cannot be read synchronously and must not be guessed at.
 * @param offlineScheduler passed in rather than built here because it is registered with
 *   `BGTaskScheduler` before this graph exists — see [NodysseyApp.registerBackgroundTasks]. Its own
 *   handlers close back over the container through the same lazy resolver, so one instance serves
 *   both the engine that queues work and the tasks that drain it.
 */
class IosAppContainer(
    override val userAgent: UserAgent,
    private val offlineScheduler: OfflineWorkScheduler,
    private val lotteryScheduler: BgTaskLotteryScheduler,
    override val dispatchers: AppDispatchers = AppDispatchers(),
    override val clock: AppClock = AppClock.System,
) : AppContainer {
    /**
     * The jar `NSURLSession` reads — and the same one `WebViewScreen.ios.kt` points its
     * [io.github.plaza.core.net.WebKitCookieBridge] at.
     *
     * That the two name `sharedHTTPCookieStorage` rather than share an object is the whole of what the
     * bridge is for: WebKit writes somewhere else, and a jar the app reads and a jar the sign-in
     * browser writes are only the same jar on Android.
     */
    private val cookieStore = AppleCookieStore(NSHTTPCookieStorage.sharedHTTPCookieStorage)

    private val sessionCookies: SessionCookies by lazy { SessionCookies(NodeSeekSite.CONFIG, cookieStore) }

    /** See `DeviceAcceptLanguage.kt` — a request without this one is a request no browser makes. */
    private val acceptLanguage: String by lazy { deviceAcceptLanguage() }

    /** Collects proxy/DNS settings and monitors network state for as long as the process lives. */
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val accountRequests = AccountRequestGate()
    private val accountStore by lazy { protectedAccountStore() }
    private val postDraftStore by lazy { createPreferenceDataStore("post-composer") }
    private val commentDraftStore by lazy { createPreferenceDataStore("comment-composer") }

    /**
     * 代理设置 as a route, or null when this kind of client is meant to go direct.
     *
     * The Apple counterpart of `AppProxySelector`, and it answers exactly the same question — it just
     * answers it once per saved edit instead of once per request, because that is as often as a
     * session can be told. `distinctUntilChanged` on the whole route is what keeps a keystroke in the
     * 备注 field from rebuilding two sessions.
     */
    private fun proxyRoute(kind: ProxyClientKind): Flow<ProxyRoute?> =
        proxySettings.config
            .map { config ->
                if (!config.routes(kind)) {
                    null
                } else {
                    ProxyRoute(
                        type = when (config.type) {
                            ProxyType.HTTP -> ProxyRouteType.HTTP
                            ProxyType.SOCKS -> ProxyRouteType.SOCKS
                        },
                        host = config.host,
                        port = config.port,
                        username = config.username,
                        password = config.password,
                    )
                }
            }.distinctUntilChanged()

    /**
     * The session the forum, its JSON and its pictures all go through.
     *
     * Internal rather than private because the image loader is built outside this class and has to be
     * given it: `:app` puts its `OkHttpClient` on `AndroidAppContainer` for the same reason, and for
     * the same reason it is not on `AppContainer` — no screen reads it.
     */
    internal val forumSession by lazy {
        ProxiedUrlSession(appScope, proxyRoute(ProxyClientKind.FORUM)) { proxy ->
            appleUrlSession(
                userAgent = userAgent.value,
                acceptLanguage = acceptLanguage,
                // Applied to page *and* image requests, which both have to look like the mobile site —
                // the same argument `DefaultAppContainer` makes for its `BrowserHeadersInterceptor`. The
                // image half is not theoretical: without it an attachment host answers
                // 「只允许将图片嵌入网页」 with a 403, which is what the first run of this shell drew.
                referer = "${NodeSeekSite.BASE_URL}/",
                proxy = proxy,
            )
        }
    }

    /** What the image loader and the offline downloader read; the current one, not the first one. */
    internal val urlSession: NSURLSession get() = forumSession.current

    private val encryptedTransport by lazy {
        AppleEchTransport(
            routeNetwork = IosImageNetworkMonitor::routeNetwork,
            fallback = NSUrlSessionTransport { forumSession.current },
            config = { dohPolicy.currentConfig() },
            usesProxy = { proxySettings.config.first().routes(ProxyClientKind.FORUM) },
            userAgent = userAgent.value,
            acceptLanguage = acceptLanguage,
            referer = "${NodeSeekSite.BASE_URL}/",
            sessionCookies = sessionCookies,
            byteSession = { forumSession.current },
            forumResponses = ForumResponseDiagnostics(NodeSeekSite.CONFIG, clock, forumFailureStore::save),
        )
    }

    private val cookieScrubbingTransport by lazy { CookieScrubbingTransport(encryptedTransport, sessionCookies) }

    internal suspend fun fetchForumImage(url: String, maxBytes: Long = 32L * 1024 * 1024): AppleEchResponse? =
        runCatchingExceptCancellation {
            encryptedTransport.executeBytes(HttpRequest(url), maxBytes = maxBytes.coerceIn(0, 32L * 1024 * 1024).toInt())
        }.getOrNull()

    /**
     * A session of its own for the six image hosts, sharing with [forumSession] only what the user
     * set once for the whole app.
     *
     * The reasoning is `DefaultAppContainer`'s `imageHostClient`, line for line. That client carries
     * the WebView cookie jar and stamps `Referer: nodeseek.com` on anything without one; neither is
     * appropriate for a third party we hand an API key to — the key is the credential, the cookies are
     * not its business, and the referrer would tell nodeimage.com about a browsing session it has no
     * part in. What *is* shared is the proxy, because that one is a setting rather than a property of
     * this host, and the user agent, because `api.nodeimage.com` sits behind a Cloudflare managed
     * challenge and a device's real browser UA is what a challenge expects to see.
     *
     * The longer timeout is the other difference: an upload on a weak connection takes longer than a
     * page read ever does.
     */
    private val imageHostSession by lazy {
        ProxiedUrlSession(appScope, proxyRoute(ProxyClientKind.THIRD_PARTY)) { proxy ->
            appleUrlSession(
                userAgent = userAgent.value,
                acceptLanguage = acceptLanguage,
                referer = null,
                timeoutSeconds = IMAGE_HOST_TIMEOUT_SECONDS,
                cookies = null,
                proxy = proxy,
            )
        }
    }

    /**
     * The forum's transport, signed.
     *
     * [DynamicSignTransport] is what makes the `/api/vote/` family answer anything but 403, and until D3c
     * it was an OkHttp interceptor that only Android had — which is why the D3b notes recorded voting
     * as expected to fail here. It wraps the forum's transport only: the signature is NodeSeek's, and
     * the image hosts are six other people's.
     */
    private val transport by lazy {
        accountRequests.guard(
            RetryingTransport(
                DynamicSignTransport(
                    cookieScrubbingTransport,
                    userAgent.value,
                ),
            ),
        )
    }

    private val htmlClient by lazy { SiteHtmlClient(transport, dispatchers, NodeSeekSite.CONFIG) }

    private val jsonClient by lazy { NodeSeekJsonClient(transport, dispatchers) }

    override val vpsCalculatorRepository by lazy {
        DefaultVpsCalculatorRepository(
            dataStore = createPreferenceDataStore("vps-calculator"),
            http = NSUrlSessionTransport { imageHostSession.current },
            dispatchers = dispatchers,
            clock = clock,
        )
    }

    override val probeRepository by lazy {
        val session = ProxiedUrlSession(appScope, proxyRoute(ProxyClientKind.THIRD_PARTY)) { proxy ->
            appleUrlSession(
                userAgent = userAgent.value,
                acceptLanguage = acceptLanguage,
                cookies = null,
                proxy = proxy,
                followRedirects = false,
            )
        }
        DefaultProbeRepository(
            dataStore = createPreferenceDataStore("server-probes"),
            http = NSUrlSessionTransport { session.current },
            clock = clock,
            dispatchers = dispatchers,
            credentials = DataStoreProbeCredentialStore(secretStore("server-probe-credentials"), secretCipher),
        )
    }

    override val lotteryRepository: LotteryRepository by lazy {
        val site = ActiveSite.current
        NetworkLotteryRepository(
            dispatchers = dispatchers,
            store = LotteryStore(createPreferenceDataStore("lottery"), site),
            source = jsonClient,
            beaconTransport = NSUrlSessionTransport { imageHostSession.current },
            platform = IosLotteryPlatform(site, lotteryScheduler),
            currentProfile = {
                if (!sessionRepository.peek().isSignedIn) throw SiteException(SiteError.LoginRequired)
                profileRepository.profile()
            },
            sessionFingerprint = { sessionRepository.peek().fingerprint },
            clock = clock,
            site = site,
        )
    }

    private val database by lazy { createNodeSeekDatabase() }

    private val remotePosts by lazy { NetworkPostDataSource(htmlClient, dispatchers, clock) }

    /*
     * The two stores that hold a credential — the proxy password and each image host's token. The
     * credential goes in as typed and the store goes where backups leave it out, which is what the
     * Keychain used to give; see `KeychainLegacySecrets` for why it no longer does. The migration
     * carries across whatever a build that still used it saved.
     */
    private val secretCipher by lazy { PlaintextSecretCipher(KeychainLegacySecrets::read) }

    private fun secretStore(name: String) =
        createPreferenceDataStore(
            name,
            keepOutOfBackup = true,
            migrations = listOf(LegacySecretMigration(KeychainLegacySecrets::read)),
        )

    override val proxySettings: ProxySettings by lazy {
        DataStoreProxySettings(secretStore("proxy"), secretCipher)
    }

    override val proxyConnectionTester: ProxyConnectionTester by lazy { IosProxyConnectionTester(jsonClient) }

    private val dohSettings: DohSettings by lazy { DataStoreDohSettings(createPreferenceDataStore("dns")) }

    /** Native requests own their DoH chain and record selection; WebKit retains the privacy context. */
    override val doh: DohSupport by lazy {
        DohSupport(
            settings = dohSettings,
            tester = IosDnsResolutionTester(
                session = { forumSession.current },
                url = NodeSeekSite.BASE_URL,
                host = WebUrl.parse(NodeSeekSite.BASE_URL)?.host.orEmpty(),
                clock = clock,
                encrypted = { if (encryptedTransport.isEnabled()) encryptedTransport.executeBytes(HttpRequest(NodeSeekSite.BASE_URL)).remoteAddress else null },
                usesEncrypted = { encryptedTransport.isEnabled() },
            ),
            capabilities = DohCapabilities(
                canChooseRecordTypes = true,
                canFallBackToSystem = false,
                triesServersInOrder = true,
            ),
            pausedForProxy = dohPolicy.pausedForProxy,
        )
    }

    private val forumFailureStore by lazy { IosForumFailureStore(ActiveSite.current, clock) }

    /** The probes follow the same transport and proxy settings as forum and update reads. */
    override val networkDiagnostics: NetworkDiagnostics by lazy {
        IosNetworkDiagnostics(
            forum = cookieScrubbingTransport,
            updates = NSUrlSessionTransport { imageHostSession.current },
            userAgent = userAgent,
            updatesUrl = UPDATE_MANIFEST_BASE_URL + IosUpdateManifestSource.MANIFEST,
            appVersion = appVersion.name,
            proxyConfig = { proxySettings.config.first() },
            dohConfig = { dohPolicy.currentConfig() },
            session = {
                val state = sessionRepository.peek()
                SessionSummary(state.isSignedIn, state.hasClearance, sessionCookies.cookieNames(), AppIdentity("WKWebView", "WebKit"))
            },
            failures = forumFailureStore,
        )
    }

    /**
     * Start the policy at construction so WebKit receives the effective resolver before a native
     * request is needed. Lazily initializing it through the settings screen would leave browser-only
     * login using an obsolete DNS context.
     */
    private val encryptedNameResolution = EncryptedNameResolution()
    private val externalProxy = AppleProxyMonitor(appScope, NodeSeekSite.BASE_URL)
    private val dohPolicy = ProxyAwareDoh(
        scope = appScope,
        settings = dohSettings,
        appProxy = proxySettings.config,
        externalProxy = externalProxy.active,
        refreshExternalProxy = externalProxy::refresh,
        applyConfig = { config ->
            // The system privacy context takes one resolver. Clear it too while a proxy is active,
            // so disabling the Rust route cannot leave URLSession using app-enforced DoH.
            val resolver = config.chain.firstOrNull()?.takeIf { config.resolvesOverHttps() }?.let {
                EncryptedResolver(url = it.url, serverAddresses = it.bootstrap)
            }
            encryptedNameResolution.apply(resolver)
        },
    )

    private val historyAccounts by lazy { ReadingHistoryAccounts(database) { sessionRepository.state.value } }

    override val postRepository: PostRepository by lazy {
        OfflineFirstPostRepository(
            database,
            remotePosts,
            clock,
            PostReactionWriter(jsonClient),
            settingsRepository.showBlockedContent,
            PostCollectionWriter(jsonClient),
            settingsRepository.settings.map { it.readHistoryLimit }.distinctUntilChanged(),
            offlineLibrary as? OfflineThreadReader,
            collectedPostMetaStore,
            historyAccounts = historyAccounts,
            showHomePinnedPosts = settingsRepository.settings.map { it.showHomePinnedPosts }.distinctUntilChanged(),
            pins = PostPinWriter(jsonClient),
            onCollectionChanged = { bookmarksSync.invalidate() },
        )
    }

    override val bookmarksSync: BookmarksSync by lazy {
        BookmarksSync(userSpaceRepository, collectedPostMetaStore, offlineLibrary, clock, appScope, accountRequests)
    }

    override val collectedPostMetaStore: CollectedPostMetaStore by lazy {
        RoomCollectedPostMetaStore(database.collectedPostMetaDao(), clock)
    }

    override val userNoteStore: UserNoteStore by lazy { UserNoteStore(database.userNoteDao(), clock) }
    override val titleKeywordStore: TitleKeywordStore by lazy { TitleKeywordStore(database.titleKeywordDao(), clock) }
    override val trackedThreadStore: TrackedThreadStore by lazy { TrackedThreadStore(database.trackedThreadDao(), clock) }

    override val readingPositionStore: ReadingPositionStore by lazy {
        RoomReadingPositionStore(database.readingPositionDao(), clock, historyAccounts)
    }

    override val categoryRepository: CategoryRepository by lazy {
        CategoryRepository(jsonClient, database.boardDao(), clock)
    }

    override val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(
            dataStore = createPreferenceDataStore("settings"),
            devChannelDefault = isPreReleaseVersionName(appVersion.name),
            oneHandModeDefault = false,
        )
    }

    override val reportCompareStore: ReportCompareStore get() = settingsRepository.reportCompare

    override val notificationRepository: NotificationRepository by lazy { NotificationRepository(jsonClient) }

    override val messageRepository: MessageRepository by lazy {
        NetworkMessageRepository(jsonClient) {
            runCatchingExceptCancellation { profileRepository.profile().uid }.getOrNull()
        }
    }

    override val profileRepository: ProfileRepository by lazy {
        NetworkProfileRepository(
            htmlSource = htmlClient,
            jsonSource = jsonClient,
            profileDao = database.profileDao(),
            currentSessionFingerprint = { sessionRepository.state.value.fingerprint },
            isSignedIn = { sessionRepository.state.value.isSignedIn },
            clock = clock,
            onAccountIdentified = historyAccounts::identify,
        )
    }

    override val searchRepository: SearchRepository by lazy {
        NetworkSearchRepository(jsonClient, htmlClient, dispatchers)
    }

    override val postComposerRepository: PostComposerRepository by lazy {
        DefaultPostComposerRepository(postDraftStore, transport, dispatchers, clock)
    }

    override val accountSettingsRepository: AccountSettingsRepository by lazy {
        NetworkAccountSettingsRepository(
            jsonApi = jsonClient,
            multipartWriteSource = jsonClient,
            htmlSource = htmlClient,
            profileRepository = profileRepository,
        )
    }

    override val userSpaceRepository: UserSpaceRepository by lazy {
        NetworkUserSpaceRepository(jsonClient, dispatchers)
    }

    override val offlineLibrary: OfflineLibrary by lazy {
        RoomOfflineLibrary(
            dao = database.offlineDao(),
            remote = remotePosts,
            files = IosOfflineFileStore.of(applicationSupportDirectory()),
            // The app's own session, so a stored picture arrives under the same cookies and headers
            // as one on screen. Lazily for the reason the Android container gives about its client.
            images = object : OfflineImageSource {
                override suspend fun fetch(url: String, maxBytes: Long): ByteArray? =
                    fetchForumImage(url, maxBytes)?.takeIf { it.code in 200..299 }?.body
            },
            collectedMeta = collectedPostMetaStore,
            settingsStore = OfflineSettingsStore(createPreferenceDataStore("offline")),
            scheduler = offlineScheduler,
            clock = clock,
            dispatchers = dispatchers,
        )
    }

    private val attendanceWrites = AttendanceWriteGate()
    override val automaticAttendance by lazy {
        val legacy = AutoAttendance(
            settingsRepository.automaticAttendance,
            sessionRepository,
            profileRepository,
            assetsRepository,
            clock,
            appScope,
        )
        MultiAccountAttendance(accountRepository, settingsRepository.automaticAttendance, legacy, NodeSeekSite.CONFIG, dispatchers, clock, appScope, attendanceWrites) { snapshot ->
            val storage = checkNotNull(NSURLSessionConfiguration.ephemeralSessionConfiguration.HTTPCookieStorage)
            val saved = AppleAccountCookies(NodeSeekSite.CONFIG, storage, webKit = null)
            saved.replace(snapshot)
            val sessionScope = CoroutineScope(appScope.coroutineContext + SupervisorJob(appScope.coroutineContext[kotlinx.coroutines.Job]))
            val isolated = ProxiedUrlSession(sessionScope, proxyRoute(ProxyClientKind.FORUM), initialRoute = proxyRoute(ProxyClientKind.FORUM).first()) { proxy ->
                appleUrlSession(userAgent.value, acceptLanguage, "${NodeSeekSite.BASE_URL}/", cookies = storage, proxy = proxy)
            }
            val cookies = SessionCookies(NodeSeekSite.CONFIG, AppleCookieStore(storage))
            val encrypted = AppleEchTransport(
                routeNetwork = IosImageNetworkMonitor::routeNetwork,
                fallback = NSUrlSessionTransport { isolated.current }, config = { dohPolicy.currentConfig() },
                usesProxy = { proxySettings.config.first().routes(ProxyClientKind.FORUM) },
                userAgent = userAgent.value, acceptLanguage = acceptLanguage, referer = "${NodeSeekSite.BASE_URL}/",
                sessionCookies = cookies, byteSession = { isolated.current }, storage = storage,
            )
            AttendanceSession(
                RetryingTransport(DynamicSignTransport(CookieScrubbingTransport(encrypted, cookies), userAgent.value)),
                cookies,
                { saved.capture() },
                {
                    sessionScope.cancel()
                    isolated.invalidate()
                },
            )
        }
    }

    override val assetsRepository: AssetsRepository by lazy {
        NetworkAssetsRepository(profileRepository, creditRepository, jsonClient, dispatchers, clock, attendanceWrites)
    }

    override val creditRepository: CreditRepository by lazy { NetworkCreditRepository(jsonClient, dispatchers) }

    override val stardustRepository: StardustRepository by lazy { NetworkStardustRepository(jsonClient, dispatchers) }

    override val inviteRepository: InviteRepository by lazy { NetworkInviteRepository(jsonClient, dispatchers) }

    override val awardRepository: AwardRepository by lazy { NetworkAwardRepository(htmlClient, dispatchers) }

    override val communityRepository: CommunityRepository by lazy { NetworkCommunityRepository(htmlClient, dispatchers) }

    override val termsRepository: TermsRepository by lazy { NetworkTermsRepository(htmlClient) }

    override val followRepository: FollowRepository by lazy {
        NetworkFollowRepository(jsonClient, dispatchers) { sessionRepository.state.value.isSignedIn }
    }

    override val voteRepository: VoteRepository by lazy { NetworkVoteRepository(jsonClient) }

    override val rulingRepository: RulingRepository by lazy { NetworkRulingRepository(jsonClient, dispatchers) }

    override val commentComposerRepository: CommentComposerRepository by lazy {
        DefaultCommentComposerRepository(
            commentDraftStore,
            transport,
            dispatchers,
            clock,
            postRepository::noteOwnReplyPublished,
        )
    }

    override val postEditor: PostEditor by lazy {
        DefaultPostEditor(
            remote = remotePosts,
            posts = postComposerRepository,
            comments = commentComposerRepository,
            threads = postRepository::extendThread,
        )
    }

    private val forumAuthorizationTransport by lazy {
        val noRedirectFallback = object : HttpTransport {
            override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
                val proxy = proxyRoute(ProxyClientKind.FORUM).first()
                val session = appleUrlSession(
                    userAgent = userAgent.value,
                    acceptLanguage = acceptLanguage,
                    referer = "${NodeSeekSite.BASE_URL}/",
                    proxy = proxy,
                    followRedirects = false,
                )
                return try {
                    NSUrlSessionTransport { session }.execute(request, onUploadProgress)
                } finally {
                    session.finishTasksAndInvalidate()
                }
            }
        }
        val encryptedNoRedirect = AppleEchTransport(
            routeNetwork = IosImageNetworkMonitor::routeNetwork,
            fallback = noRedirectFallback,
            config = { dohPolicy.currentConfig() },
            usesProxy = { proxySettings.config.first().routes(ProxyClientKind.FORUM) },
            userAgent = userAgent.value,
            acceptLanguage = acceptLanguage,
            referer = "${NodeSeekSite.BASE_URL}/",
            sessionCookies = sessionCookies,
            byteSession = { forumSession.current },
            followRedirects = false,
        )
        accountRequests.guard(CookieScrubbingTransport(encryptedNoRedirect, sessionCookies))
    }

    override val imageHostRepository: ImageHostRepository by lazy {
        val supportsNodeImageAuth = ActiveSite.current == Site.NODESEEK
        DefaultImageHostRepository(
            settings = DataStoreImageHostSettings(secretStore("imagehost"), secretCipher),
            http = NSUrlSessionTransport { imageHostSession.current },
            dispatchers = dispatchers,
            forumAuthorizationHttp = if (supportsNodeImageAuth) forumAuthorizationTransport else null,
            createNodeImageAuthSession = if (supportsNodeImageAuth) {
                {
                    val proxy = proxyRoute(ProxyClientKind.THIRD_PARTY).first()
                    val session = appleEphemeralUrlSession(
                        userAgent = userAgent.value,
                        acceptLanguage = acceptLanguage,
                        proxy = proxy,
                        followRedirects = false,
                    )
                    object : NodeImageAuthSession {
                        override val http = NSUrlSessionTransport { session }
                        override fun close() {
                            session.finishTasksAndInvalidate()
                        }
                    }
                }
            } else {
                null
            },
        )
    }

    override val imageUploader: ImageUploader by lazy {
        ImageHostUploader(repository = imageHostRepository, preparer = imagePreparer)
    }

    override val mailRepository: MailRepository by lazy {
        val apiSession = ProxiedUrlSession(appScope, proxyRoute(ProxyClientKind.THIRD_PARTY)) { proxy ->
            appleUrlSession(userAgent.value, acceptLanguage, cookies = null, proxy = proxy, followRedirects = false)
        }
        val mailSession = ProxiedUrlSession(appScope, proxyRoute(ProxyClientKind.THIRD_PARTY)) { proxy ->
            appleUrlSession(
                userAgent = userAgent.value,
                acceptLanguage = acceptLanguage,
                proxy = proxy,
                followRedirects = false,
            )
        }
        DefaultMailRepository(
            credentials = DataStoreMailCredentialStore(secretStore("seek-mail"), secretCipher),
            http = NSUrlSessionTransport { apiSession.current },
            dispatchers = dispatchers,
            sessionCookies = cookieStore,
            sessionHttp = NSUrlSessionTransport { mailSession.current },
        )
    }

    private val imagePreparer: ImagePreparer by lazy { IosImagePreparer(dispatchers) }

    override val stickerLibrary: StickerLibrary by lazy {
        val thirdParty = NSUrlSessionTransport { imageHostSession.current }
        StickerLibrary(
            dao = database.stickerDao(),
            github = GitHubStickerSource(thirdParty, dispatchers),
            settingsStore = settingsRepository.stickerSettings,
            imageHost = imageHostRepository,
            preparer = imagePreparer,
            http = thirdParty,
            dispatchers = dispatchers,
            clock = clock,
            scope = appScope,
        )
    }

    override val sessionRepository: SessionRepository by lazy { SessionRepository(sessionCookies) }

    override val accountRepository: AccountRepository by lazy {
        AccountRepository(
            store = SavedAccountStore(accountStore, PlaintextSecretCipher(), ActiveSite.current.name),
            cookies = AppleAccountCookies(NodeSeekSite.CONFIG),
            session = sessionRepository,
            requests = accountRequests,
            local = AccountLocalData(
                postDraftStore,
                commentDraftStore,
                postRepository,
                profileRepository,
                offlineLibrary,
                settingsRepository,
                clearMail = mailRepository::disconnect,
            ),
            currentProfile = { profileRepository.profile(refresh = it) },
            stopPlatformRequests = {
                forumSession.cancelRequests()
                imageHostSession.cancelRequests()
                UNUserNotificationCenter.currentNotificationCenter().removeAllDeliveredNotifications()
            },
            scope = CoroutineScope(appScope.coroutineContext + dispatchers.main),
            legacyAttendance = { settingsRepository.automaticAttendance.config.first() },
        )
    }

    override val accountSignOut: AccountSignOut by lazy { AccountSignOut { accountRepository.signOut() } }

    override val signInRepository: SignInRepository by lazy { NodeSeekSignInRepository(jsonClient) }

    override val appVersion: AppVersion by lazy { readAppVersion() }

    override val appUpdateRepository: AppUpdateRepository by lazy {
        val repository = "weishiair/nodyssey"
        val source = IosUpdateManifestSource(
            transport = NSUrlSessionTransport { imageHostSession.current },
            manifestBaseUrl = UPDATE_MANIFEST_BASE_URL,
            repository = repository,
        )
        ExternalAppUpdateRepository(
            loadReleases = source::releases,
            store = settingsRepository,
            clock = clock,
            scope = CoroutineScope(appScope.coroutineContext + dispatchers.main),
            currentVersionName = appVersion.name,
            sourceId = "pages:$repository:ios",
        )
    }

    override val apkInstaller: ApkInstaller get() = NoApkInstaller

    // Not wired yet, not can't-be-wired: capture here means `setUnhandledExceptionHook` for the
    // Kotlin side plus something for NSException/signal crashes, and neither exists today. The
    // 关于 screen reads this as "no record" and shows no 导出 row.
    override val crashReportStore: CrashReportStore get() = NoCrashReports

    private companion object {
        const val UPDATE_MANIFEST_BASE_URL = "https://weishiair.github.io/nodyssey/"

        /** Sixty seconds, as `DefaultAppContainer` gives its image-host client, and for its reason. */
        const val IMAGE_HOST_TIMEOUT_SECONDS = 60.0
    }

    override val appCacheStore: AppCacheStore by lazy {
        IosAppCacheStore(
            cacheDirectory = cachesDirectory(),
            dispatchers = dispatchers,
            // The singleton the screens draw through, not a loader of this store's own: emptying a
            // cache the app is not reading would report success and free nothing.
            imageCaches = { IosImageCaches { SingletonImageLoader.get(PlatformContext.INSTANCE) } },
        )
    }
}
