package io.github.nodyssey.di

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import coil3.SingletonImageLoader
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.NodysseyRelease
import io.github.nodyssey.core.Site
import io.github.nodyssey.core.net.AppDns
import io.github.nodyssey.core.net.AppProxyAuthenticator
import io.github.nodyssey.core.net.AppProxySelector
import io.github.nodyssey.core.net.AppSocksAuthenticator
import io.github.nodyssey.core.net.DynamicSignTransport
import io.github.nodyssey.core.net.LiveProxyConfig
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.core.net.SiteTransportLifetime
import io.github.nodyssey.core.net.SmartRoute
import io.github.nodyssey.core.net.WebViewChallengeSolver
import io.github.nodyssey.core.net.WebViewDohRoute
import io.github.nodyssey.core.net.dnsOverHttpsResolvers
import io.github.nodyssey.data.AppCacheStore
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AwardRepository
import io.github.nodyssey.data.BackgroundAlertChecker
import io.github.nodyssey.data.BookmarksSync
import io.github.nodyssey.data.CategoryRepository
import io.github.nodyssey.data.CoilImageCaches
import io.github.nodyssey.data.CollectedPostMetaStore
import io.github.nodyssey.data.CommunityRepository
import io.github.nodyssey.data.CreditRepository
import io.github.nodyssey.data.DefaultAppCacheStore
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
import io.github.nodyssey.data.calculator.VpsCalculatorRepository
import io.github.nodyssey.data.composer.CommentComposerRepository
import io.github.nodyssey.data.composer.DefaultCommentComposerRepository
import io.github.nodyssey.data.composer.DefaultPostComposerRepository
import io.github.nodyssey.data.composer.DefaultPostEditor
import io.github.nodyssey.data.composer.ImageHostUploader
import io.github.nodyssey.data.composer.ImagePreparer
import io.github.nodyssey.data.composer.ImageUploader
import io.github.nodyssey.data.composer.PostComposerRepository
import io.github.nodyssey.data.composer.PostEditor
import io.github.nodyssey.data.diagnostics.BrowserIdentities
import io.github.nodyssey.data.diagnostics.ForumResponseDiagnostics
import io.github.nodyssey.data.diagnostics.NetworkDiagnostics
import io.github.nodyssey.data.diagnostics.OkHttpNetworkDiagnostics
import io.github.nodyssey.data.diagnostics.PostResponseDiagnosticStore
import io.github.nodyssey.data.diagnostics.PostResponseDiagnosticsInterceptor
import io.github.nodyssey.data.diagnostics.SessionSummary
import io.github.nodyssey.data.diagnostics.WebViewTraceReader
import io.github.nodyssey.data.dns.DataStoreDohSettings
import io.github.nodyssey.data.dns.DataStoreWebAssistSettings
import io.github.nodyssey.data.dns.DohCapabilities
import io.github.nodyssey.data.dns.DohConfig
import io.github.nodyssey.data.dns.DohSettings
import io.github.nodyssey.data.dns.DohSupport
import io.github.nodyssey.data.dns.OkHttpDnsResolutionTester
import io.github.nodyssey.data.dns.ProxyAwareDoh
import io.github.nodyssey.data.imagehost.DataStoreImageHostSettings
import io.github.nodyssey.data.imagehost.DefaultImageHostRepository
import io.github.nodyssey.data.imagehost.ImageHostRepository
import io.github.nodyssey.data.imagehost.createOkHttpNodeImageAuthSession
import io.github.nodyssey.data.lottery.LotteryRepository
import io.github.nodyssey.data.lottery.LotteryStore
import io.github.nodyssey.data.lottery.NetworkLotteryRepository
import io.github.nodyssey.data.mail.DataStoreMailCredentialStore
import io.github.nodyssey.data.mail.DefaultMailRepository
import io.github.nodyssey.data.mail.MailRepository
import io.github.nodyssey.data.mail.SeekMailCookieJar
import io.github.nodyssey.data.offline.AndroidOfflineFileStore
import io.github.nodyssey.data.offline.OfflineSettingsStore
import io.github.nodyssey.data.offline.OkHttpOfflineImageSource
import io.github.nodyssey.data.offline.RoomOfflineLibrary
import io.github.nodyssey.data.offline.WorkManagerOfflineScheduler
import io.github.nodyssey.data.probe.DataStoreProbeCredentialStore
import io.github.nodyssey.data.probe.DefaultProbeRepository
import io.github.nodyssey.data.proxy.DataStoreProxySettings
import io.github.nodyssey.data.proxy.NetworkProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxyClientKind
import io.github.nodyssey.data.proxy.ProxyConnectionTester
import io.github.nodyssey.data.proxy.ProxySettings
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
import io.github.nodyssey.data.update.DefaultAppUpdateRepository
import io.github.nodyssey.notifications.AndroidLotteryPlatform
import io.github.nodyssey.notifications.lotteryDataStore
import io.github.nodyssey.platform.AndroidAccountCookies
import io.github.nodyssey.platform.AndroidApkInstaller
import io.github.nodyssey.platform.AndroidAttendanceCookies
import io.github.nodyssey.platform.AndroidProxyMonitor
import io.github.nodyssey.platform.DefaultImagePreparer
import io.github.nodyssey.platform.KeystoreSecretCipher
import io.github.nodyssey.platform.customTabsProvider
import io.github.nodyssey.platform.defaultBrowser
import io.github.nodyssey.platform.deviceIdentity
import io.github.nodyssey.platform.networkSnapshot
import io.github.nodyssey.platform.webViewProvider
import io.github.nodyssey.ui.login.WebViewNetworkState
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.AppVersion
import io.github.plaza.core.crash.CrashReportStore
import io.github.plaza.core.crash.FileCrashReportStore
import io.github.plaza.core.net.BrowserHeadersInterceptor
import io.github.plaza.core.net.ChallengeRecoveringTransport
import io.github.plaza.core.net.CookieScrubbingTransport
import io.github.plaza.core.net.CrossOriginRefererInterceptor
import io.github.plaza.core.net.OkHttpTransport
import io.github.plaza.core.net.REQUEST_ID_HEADER
import io.github.plaza.core.net.RetryingTransport
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.SiteHtmlClient
import io.github.plaza.core.net.UserAgent
import io.github.plaza.core.net.WebViewCookieJar
import io.github.plaza.core.net.WebViewCookieStore
import io.github.plaza.core.net.WebViewRequestRoute
import io.github.plaza.core.net.deviceAcceptLanguage
import io.github.plaza.core.net.resolveUserAgent
import io.github.plaza.core.readAppVersion
import io.github.plaza.core.runCatchingExceptCancellation
import io.github.plaza.core.update.ApkInstaller
import io.github.plaza.core.update.UpdateManifestSource
import io.github.plaza.core.update.isPreReleaseVersionName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.brotli.BrotliInterceptor
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * The members of the graph that name a type `:ui` cannot.
 *
 * The two `OkHttpClient`s are Coil's call factories, handed over in [io.github.nodyssey.NodysseyApp],
 * and [SessionCookies] is read off the same cookie jar the first is built with. None is reached from
 * a screen — see the note on [AppContainer] — so step D1 left them up here rather than widening the
 * common interface to a type that only exists on two of the four targets `:shared` builds for.
 */
interface AndroidAppContainer : AppContainer {
    /** A worker created during a site transition must wait for the replacement graph. */
    val isActive: Boolean get() = true
    suspend fun <T> runSiteWork(block: suspend () -> T): T = block()

    /** What the shared cookie store says about this session. See [SessionCookies]. */
    val sessionCookies: SessionCookies
    val okHttpClient: OkHttpClient

    /**
     * What an image from anywhere other than nodeseek.com loads over — the same browser headers as
     * [okHttpClient], minus the cookie jar. See the builder for why the jar is the one thing removed.
     */
    val imageContentClient: OkHttpClient

    /** 提醒关键词 and 追踪新回复's half of the background poll. Android-only: iOS has no poll yet. */
    val backgroundAlerts: BackgroundAlertChecker
}

class DefaultAppContainer(
    context: Context,
    override val dispatchers: AppDispatchers = AppDispatchers(),
    override val clock: AppClock = AppClock.System,
    private val databases: AndroidSiteDatabases = AndroidSiteDatabases(context),
    private val offlineFiles: AndroidOfflineFileStore = AndroidOfflineFileStore.of(context.filesDir),
    private val webViewNetworkState: (() -> StateFlow<WebViewNetworkState>)? = null,
) : AndroidAppContainer {
    private val appContext = context.applicationContext
    val site: Site = ActiveSite.current
    private val siteConfig = NodeSeekSite.configFor(site)
    private val lifetime = SiteTransportLifetime()
    private val accountRequests = AccountRequestGate()
    override val isActive: Boolean get() = lifetime.isActive
    override val probeTurnstileEnabled: Boolean get() = true
    private val clients = mutableListOf<OkHttpClient>()
    private val sessionClients = mutableListOf<OkHttpClient>()

    override suspend fun <T> runSiteWork(block: suspend () -> T): T {
        lifetime.checkActive()
        accountRepository.awaitReady()
        if (accountRepository.state.value.busy) throw CancellationException("Account is changing")
        val work = appScope.async { accountRequests.run(block) }
        return try {
            work.await()
        } finally {
            work.cancel()
        }
    }

    /** Stop the graph without signing out, deleting rows, or closing shared per-site Room handles. */
    suspend fun shutdown() {
        WebViewRequestRoute.unbind(this)
        challengeSolver.stop()
        try {
            webViewDohRoute.stop()
        } catch (_: TimeoutCancellationException) {
            // Best effort during container teardown; do not stall releasing the remaining resources.
        }
        sessionCookies.flush()
        lifetime.stop()
        val opened = synchronized(clients) { clients.toList() }
        opened.forEach { it.dispatcher.cancelAll() }
        appScope.coroutineContext[Job]?.cancelAndJoin()
        withContext(dispatchers.io) {
            opened.forEach { runCatching { it.cache?.close() } }
            connectionPool.evictAll()
        }
    }

    private fun ownClient(
        client: OkHttpClient,
        sessionScoped: Boolean = false,
    ): OkHttpClient = synchronized(clients) {
        if (!isActive) {
            client.cache?.close()
            lifetime.checkActive()
        }
        client.newBuilder().addNetworkInterceptor { chain ->
            val epoch = accountRequests.epoch
            val response = chain.proceed(chain.request())
            if (epoch != accountRequests.epoch) {
                response.close()
                throw IOException("Account changed")
            }
            response
        }.addInterceptor { chain ->
            if (!isActive) throw IOException("Site graph retired")
            val response = chain.proceed(chain.request())
            if (!isActive) {
                response.close()
                throw IOException("Site graph retired")
            }
            response
        }.build().also { owned ->
            clients += owned
            if (sessionScoped) sessionClients += owned
        }
    }

    private suspend fun stopClients(targets: List<OkHttpClient>) {
        challengeSolver.stop()
        webViewDohRoute.invalidate()
        targets.forEach { it.dispatcher.cancelAll() }
        withTimeout(10_000) {
            while (targets.any { it.dispatcher.runningCallsCount() > 0 }) delay(20)
        }
        // After the calls are cancelled: a call's end is not its intercept's, which still
        // has the answer's cookies to hand over — see [WebViewDohRoute.stop].
        webViewDohRoute.stop()
    }

    /**
     * The one store OkHttp and the sign-in WebView share, and the two things built on it: the
     * `CookieJar` OkHttp is configured with, and the session read model everything else asks.
     */
    private val cookieStore = WebViewCookieStore()

    override val sessionCookies: SessionCookies by lazy { SessionCookies(siteConfig, cookieStore) }

    /**
     * Eager, and the only member of the graph that must be: this is where the WebView provider gets
     * initialised, and that initialisation **waits on the main thread**.
     *
     * It was a `lazy` like everything else, and the combination deadlocked the app at launch — found
     * by the R8 smoke on CI, reproduced at 420dpi, and diagnosed from the ANR trace. The shape: the
     * first worker's constructor injection resolves `offlineLibrary` on a WorkManager thread, which
     * walks `htmlClient → transport → okHttpClient → userAgent` and, holding those lazy locks, calls
     * `WebSettings.getDefaultUserAgent` — whose provider init blocks until the main thread runs a
     * task for it. The main thread meanwhile is composing the first frame, creating a ViewModel whose
     * repository walks `jsonClient → transport` and parks on the lock the worker holds. Neither side
     * can move; the launch screen stays up forever. Whether the two collide is pure timing — screen
     * density changed layout timing enough to flip it — which is why it passed on one emulator and
     * hung on another.
     *
     * Resolving here instead — in the container's constructor, on the main thread, holding no lazy
     * lock — pays the provider-init cost at a moment that cannot deadlock, and every later reader on
     * any thread gets a plain value. If another main-thread-dependent initialisation ever joins the
     * graph, it needs this same treatment, not a `lazy`.
     */
    override val userAgent: UserAgent = resolveUserAgent(appContext, siteConfig)

    /**
     * The other header a browser always sends and OkHttp never does — see [deviceAcceptLanguage].
     *
     * Without it a Cloudflare-fronted image host answered the app with a challenge and a 403 while
     * serving every browser on the same connection, and post-879848's attachment failed for
     * everyone using the app.
     */
    private val acceptLanguage: String by lazy { deviceAcceptLanguage() }

    /**
     * Owns update downloads, live proxy settings and the DNS policy across screens. Shutdown of
     * this site's graph cancels its network monitor as well as its background work.
     */
    private val appScope = CoroutineScope(SupervisorJob() + dispatchers.default)

    override val proxySettings: ProxySettings by lazy {
        DataStoreProxySettings(appContext.proxyDataStore, KeystoreSecretCipher())
    }

    /**
     * One pool behind all three clients.
     *
     * Pooling is per-host and per-route, so nothing crosses between them — but owning it here means
     * [liveProxyConfig] can empty it when the proxy setting changes without reaching into a client
     * that may not have been built yet.
     */
    private val connectionPool = ConnectionPool()

    /**
     * See [LiveProxyConfig] — the synchronous read the clients' routing needs on their own threads.
     *
     * Evicting the pool on a change is what makes an edit take effect immediately: the selector below
     * only decides where new connections go, and a request that lands on a connection opened before
     * the change would otherwise still travel the old way.
     */
    private val liveProxyConfig: LiveProxyConfig by lazy {
        LiveProxyConfig(appScope, proxySettings.config, onRoutingChanged = connectionPool::evictAll)
    }

    private val dohSettings: DohSettings by lazy { DataStoreDohSettings(appContext.dnsDataStore) }

    private val effectiveDohConfig = MutableStateFlow<DohConfig?>(null)
    private val networkGeneration = MutableStateFlow(0L)
    private val externalProxy by lazy {
        AndroidProxyMonitor(appContext, appScope, site.origin) {
            networkGeneration.value++
            connectionPool.evictAll()
        }
    }
    private val dohPolicy by lazy {
        ProxyAwareDoh(
            scope = appScope,
            settings = dohSettings,
            appProxy = proxySettings.config,
            externalProxy = externalProxy.active,
            refreshExternalProxy = externalProxy::refresh,
            applyConfig = { effectiveDohConfig.value = it },
        )
    }

    private fun isDohPausedForProxy(): Boolean =
        externalProxy.refresh() || liveProxyConfig.value.let { it.enabled && it.isUsable }

    /**
     * The client 加密 DNS's own queries travel on, and the one client in the graph that must not use
     * [appDns].
     *
     * It is built here rather than derived from [okHttpClient] for three reasons, and each of them is
     * a way the shared one would be wrong: its dispatcher is its own, because a lookup blocks the
     * thread that asked for it and a query queued behind the calls waiting on it never returns; it
     * carries neither the forum's cookie jar nor its `Referer`, because the resolver is a third party
     * with no part in that session; and it has a cache, which is what turns a DoH server's TTL into
     * lookups that cost nothing. `DnsOverHttps` replaces this client's own resolver with the
     * bootstrap one, so there is no recursion to avoid beyond that.
     *
     * The proxy is shared, on the same reasoning as the image host's: a user routing the forum
     * through a node is usually on a network that reaches a DoH endpoint no better.
     */
    private val dohClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectionPool(connectionPool)
            .proxySelector(AppProxySelector(liveProxyConfig, ProxyClientKind.FORUM))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))
            // Small on purpose: a DNS answer is a few hundred bytes and the TTL throws it away
            // shortly anyway. 清除缓存 may delete this directory out from under the running cache,
            // which OkHttp recovers from by rebuilding its journal — the same deal `updates` has.
            .cache(Cache(File(appContext.cacheDir, "doh${site.storageSuffix}"), DOH_CACHE_BYTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build().let(::ownClient)
    }

    private val smartRoute by lazy {
        if (site != Site.NODESEEK) return@lazy null
        val fresh = dohClient.newBuilder().cache(null).callTimeout(4, TimeUnit.SECONDS).build()
        SmartRoute(
            scope = appScope,
            preferences = appContext.getSharedPreferences("nodeseek-route", Context.MODE_PRIVATE),
            clock = clock,
            network = { externalProxy.networkHandle },
            resolver = dnsOverHttpsResolvers { fresh },
        )
    }

    /**
     * The resolver behind all three clients below.
     *
     * Every one of them, rather than the forum's alone: an app whose posts arrive over a DoH-resolved
     * address while its avatars still ask the network's resolver is an app where the setting means
     * something different on every screen — the same argument `ProxyScope.EVERYTHING` is the default
     * for, minus the reason to opt out of it, since resolving a name costs nothing wherever it goes.
     */
    private val appDns: AppDns by lazy {
        // Start the policy even when the first network request precedes opening DNS settings.
        dohPolicy
        AppDns(
            scope = appScope,
            config = effectiveDohConfig.filterNotNull(),
            resolvers = dnsOverHttpsResolvers { dohClient },
            // A connection already open to an address the old resolver handed out would otherwise
            // keep carrying requests, and the change would look like it had done nothing.
            onResolverChanged = connectionPool::evictAll,
            clock = clock,
            proxyActive = ::isDohPausedForProxy,
            smartRoute = smartRoute,
        )
    }

    /**
     * Every capability is yes here, and the reason is the same one: on this platform the app *is*
     * the resolver. `AppDns` decides which record types to ask for, which server to ask next and what
     * to do when no answer comes — none of which is a question `NSURLSession` lets its side ask.
     */
    override val doh: DohSupport by lazy {
        DohSupport(
            settings = dohSettings,
            tester = OkHttpDnsResolutionTester(
                dns = { appDns.also { it.awaitApplied(dohPolicy.currentConfig()) } },
                client = { okHttpClient },
                origin = site.origin,
                dispatchers = dispatchers,
                clock = clock,
            ),
            capabilities = DohCapabilities(
                canChooseRecordTypes = true,
                canFallBackToSystem = true,
                triesServersInOrder = true,
            ),
            networkGeneration = networkGeneration,
            pausedForProxy = dohPolicy.pausedForProxy,
            webAssist = webAssistSettings,
        )
    }

    private val postResponseStore by lazy {
        PostResponseDiagnosticStore(
            appContext.getSharedPreferences("post-response-diagnostics-${site.name.lowercase()}", Context.MODE_PRIVATE),
            clock,
        )
    }

    private val postResponseDiagnostics by lazy {
        PostResponseDiagnosticsInterceptor(ForumResponseDiagnostics(siteConfig, clock) { kind, record -> postResponseStore.save(record, kind) })
    }

    /**
     * The forum and update clients take their actual routes, so FORUM_ONLY proxy users see both
     * paths measured separately. Saved post failures remain distinct from the home-page probe.
     */
    override val networkDiagnostics: NetworkDiagnostics by lazy {
        OkHttpNetworkDiagnostics(
            forumClient = { okHttpClient },
            updatesClient = { gitHubClient },
            updatesUrl = NodysseyRelease.UPDATES_BASE_URL + UpdateManifestSource.CHANGELOG_MANIFEST,
            device = deviceIdentity(),
            appVersion = appVersion.name,
            proxyConfig = proxySettings.config,
            dohConfig = flow { emit(dohPolicy.currentConfig()) },
            network = appContext::networkSnapshot,
            browsers = {
                BrowserIdentities(
                    customTabs = appContext.customTabsProvider(),
                    default = appContext.defaultBrowser(),
                )
            },
            // Names, never values — see [SessionSummary]. `peek` rather than the published state:
            // this screen reports what the jar says right now, and publishing from a diagnostics
            // read would invalidate caches and reload the feed behind it.
            session = {
                val state = sessionRepository.peek()
                SessionSummary(
                    signedIn = state.isSignedIn,
                    hasClearance = state.hasClearance,
                    cookieNames = sessionCookies.cookieNames(),
                    webView = appContext.webViewProvider(),
                )
            },
            dispatchers = dispatchers,
            postResponses = postResponseStore,
            webViewTrace = webViewNetworkState?.let { WebViewTraceReader(appContext, it) },
        )
    }

    override val okHttpClient: OkHttpClient by lazy {
        // SOCKS auth has no per-client hook, only this process-wide one — see [AppSocksAuthenticator].
        java.net.Authenticator.setDefault(AppSocksAuthenticator(liveProxyConfig))
        OkHttpClient
            .Builder()
            .cookieJar(WebViewCookieJar(cookieStore, siteConfig.unreplayableCookies))
            .connectionPool(connectionPool)
            // 加密 DNS, or the platform resolver while it is off — see [AppDns].
            .dns(appDns)
            .apply { smartRoute?.let { eventListenerFactory(it) } }
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // A ProxySelector, not `.proxy(Proxy)`: consulted on every call rather than baked in once,
            // so toggling or editing 代理设置 takes effect on the next request instead of needing this
            // client rebuilt.
            .proxySelector(AppProxySelector(liveProxyConfig, ProxyClientKind.FORUM))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))
            .addInterceptor(postResponseDiagnostics)
            .addNetworkInterceptor(postResponseDiagnostics.connectionInterceptor)
            // Applied to page *and* image requests, which both have to look like the mobile site.
            .addInterceptor(
                BrowserHeadersInterceptor(
                    userAgent = userAgent.value,
                    acceptLanguage = acceptLanguage,
                    referer = "${site.origin}/",
                ),
            )
            // A *network* interceptor, because it is about a hop the application layer never sees:
            // the `Referer` stamped above must not follow a redirect off the host it was addressed
            // to, or an image host that 302s to a CDN with hotlink protection refuses every image.
            // Last of the application interceptors, so [postResponseDiagnostics] above it samples the
            // decoded page: Cloudflare compresses HTML with Brotli for any client that asks.
            .addInterceptor(BrotliInterceptor)
            .addNetworkInterceptor(CrossOriginRefererInterceptor())
            .build().let { ownClient(it, sessionScoped = true) }
    }

    /** 代为加载 and 网页兼容模式 — off until the reader turns them on; see [DataStoreWebAssistSettings]. */
    private val webAssistSettings by lazy { DataStoreWebAssistSettings(appContext.dnsDataStore) }

    /** 代为加载's unseen web view — stopped before an account change and at shutdown. */
    private val challengeSolver by lazy { WebViewChallengeSolver(appContext, siteConfig.markers) }
    private val webRecovery by lazy { webAssistSettings.recovery.stateIn(appScope, SharingStarted.Eagerly, false) }
    private val webFirst by lazy { webAssistSettings.webFirst.stateIn(appScope, SharingStarted.Eagerly, false) }

    /**
     * The forum's web views' route onto 加密 DNS and ECH — the visible ones and 代为加载's unseen one; see [WebViewDohRoute]. [okHttpClient]'s
     * pool, DNS, jar, proxy and headers, without its failure records (a page the reader opened in
     * the web view is not the app's read that failed) and without following redirects.
     */
    private val webViewDohRoute by lazy {
        val client = okHttpClient.newBuilder()
            .apply {
                interceptors().remove(postResponseDiagnostics)
                networkInterceptors().remove(postResponseDiagnostics.connectionInterceptor)
            }
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
            .let { ownClient(it, sessionScoped = true) }
        // Paused with the account gate: while the session changes hands, site requests abort
        // instead of being forwarded or handed back to Chromium's own network stack.
        WebViewDohRoute(
            client = client,
            paused = { accountRequests.isPaused },
            active = { effectiveDohConfig.value?.enabled == true },
        )
    }

    init {
        WebViewRequestRoute.bind(
            owner = this,
            prepare = { view -> webViewDohRoute.prepare(view) },
            open = { view -> webViewDohRoute.open(view) },
            close = { sessionGeneration -> webViewDohRoute.close(sessionGeneration) },
        ) { request, fromWorker, sessionGeneration ->
            webViewDohRoute.intercept(request, fromWorker, sessionGeneration)
        }
    }

    /**
     * [okHttpClient] for images that live somewhere else — same headers, no cookie jar.
     *
     * A post can embed a picture from any host its author liked, and for years those loads rode the
     * forum's client. The cookies that jar sends are scoped per domain, so nothing of NodeSeek's
     * session ever left home — but the jar also *saves*, which is the half that matters: a `Set-Cookie`
     * from a third-party image host went into the shared WebView store and came back on every later
     * load, a persistent tracking identifier planted through an `<img>` tag. The project already made
     * this exact call once for the 图床 API ([imageHostClient], "the cookies are not its business");
     * this client is the same judgment applied to the images themselves. No jar configured means
     * OkHttp's `CookieJar.NO_COOKIES`: nothing sent, nothing saved.
     *
     * The `Referer` stays, deliberately — a browser rendering the page would send one to every
     * embedded image, hotlink-protected hosts that whitelist nodeseek.com depend on it, and
     * [CrossOriginRefererInterceptor] still strips it the moment a redirect leaves the addressed
     * host. The proxy kind is `THIRD_PARTY` for the same reason the 图床's is: `FORUM_ONLY` is the
     * user saying only the forum goes through the node, and these hosts are not the forum.
     */
    override val imageContentClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectionPool(connectionPool)
            .dns(appDns)
            .proxySelector(AppProxySelector(liveProxyConfig, ProxyClientKind.THIRD_PARTY))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .addInterceptor(
                BrowserHeadersInterceptor(
                    userAgent = userAgent.value,
                    acceptLanguage = acceptLanguage,
                    referer = "${site.origin}/",
                ),
            )
            .addNetworkInterceptor(CrossOriginRefererInterceptor())
            .build().let(::ownClient)
    }

    /**
     * The one place OkHttp is named on the way *up*: everything above this line is written against
     * `HttpTransport`, which is `commonMain`, and this is the Android implementation of it.
     *
     * The vote signature wraps it rather than sitting in the chain above. It was an interceptor
     * until step D3c, ordered after `BrowserHeadersInterceptor` so that it could read the finished
     * `User-Agent` off the chain; as a decorator it writes that header itself, which is what lets the
     * same code sign a request on a platform with no interceptors — see [DynamicSignTransport].
     */
    private val transport by lazy {
        // Retry sits outside the signature: a retried vote is signed once and sent once, because
        // [RetryingTransport] never repeats a write.
        accountRequests.guard(
            lifetime.guard(
                RetryingTransport(
                    DynamicSignTransport(
                        CookieScrubbingTransport(
                            ChallengeRecoveringTransport(
                                OkHttpTransport(okHttpClient),
                                challengeSolver,
                                siteConfig,
                                clock,
                                enabled = { webRecovery.value },
                                webFirst = { webFirst.value },
                            ) { sent, step ->
                                val id = sent.headers[REQUEST_ID_HEADER] ?: return@ChallengeRecoveringTransport
                                ForumResponseDiagnostics(siteConfig, clock) { _, _ -> }.requestKind("GET", sent.url)
                                    ?.let { postResponseStore.noteRecovery(step.name, id, it) }
                            },
                            sessionCookies,
                        ),
                        userAgent.value,
                    ),
                ),
            ),
        )
    }

    private val htmlClient by lazy { SiteHtmlClient(transport, dispatchers, siteConfig) }

    private val jsonClient by lazy { NodeSeekJsonClient(transport, dispatchers) }

    override val lotteryRepository: LotteryRepository by lazy {
        NetworkLotteryRepository(
            store = LotteryStore(appContext.lotteryDataStore, site),
            source = jsonClient,
            beaconTransport = lifetime.guard(OkHttpTransport(imageContentClient)),
            dispatchers = dispatchers,
            platform = AndroidLotteryPlatform(appContext, site),
            currentProfile = {
                if (!sessionRepository.peek().isSignedIn) throw SiteException(SiteError.LoginRequired)
                profileRepository.profile()
            },
            sessionFingerprint = { sessionRepository.peek().fingerprint },
            clearanceFingerprints = { sessionRepository.peek().clearanceFingerprints },
            clock = clock,
            site = site,
        )
    }

    override val proxyConnectionTester: ProxyConnectionTester by lazy {
        NetworkProxyConnectionTester(userAgent.value, acceptLanguage, dispatchers)
    }

    /** The offline-first SSOT. Everything below reads from it; only the data sources write to it. */
    private val database by lazy { databases.get(site) }

    private val remotePosts by lazy { NetworkPostDataSource(htmlClient, dispatchers, clock) }

    override val backgroundAlerts: BackgroundAlertChecker by lazy {
        BackgroundAlertChecker(
            loadList = { sort, page -> remotePosts.loadList(categorySlug = null, page = page, sort = sort).posts },
            keywords = titleKeywordStore,
            tracked = trackedThreadStore,
            settings = settingsRepository,
        )
    }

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
            // The downloaded copy, for the reads the network cannot serve. Handed over as the read
            // interface only: the repository must not be able to start a download.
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
            dataStore = appContext.settingsDataStore,
            // Whoever is running a `-dev.N` build was handed it on purpose, so that is what the
            // update check follows until they say otherwise: the stable manifest cannot name anything
            // newer than a test build cut ahead of it, and 已是最新 is what they would be told for as
            // long as that stays true. Flipping the switch off still sticks.
            devChannelDefault = isPreReleaseVersionName(appVersion.name),
            site = site,
        )
    }

    override val reportCompareStore: ReportCompareStore get() = settingsRepository.reportCompare

    override val notificationRepository: NotificationRepository by lazy {
        NotificationRepository(jsonClient)
    }

    override val messageRepository: MessageRepository by lazy {
        NetworkMessageRepository(jsonClient) {
            // Only consulted when a one-conversation inbox leaves the rows ambiguous, and allowed to
            // fail: a missing uid degrades the guess, it does not fail the screen.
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
        DefaultPostComposerRepository(appContext.postComposerDataStore(site), transport, dispatchers, clock)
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
            files = offlineFiles,
            // The app's own client, so a stored picture arrives under the same cookies and headers
            // as one on screen — see [OkHttpOfflineImageSource]. Lazily, because building it starts
            // the proxy machinery and a graph that never downloads anything should not pay for that.
            images = OkHttpOfflineImageSource({ okHttpClient }, dispatchers),
            collectedMeta = collectedPostMetaStore,
            settingsStore = OfflineSettingsStore(appContext.offlineDataStore),
            scheduler = WorkManagerOfflineScheduler(appContext),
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
        MultiAccountAttendance(accountRepository, settingsRepository.automaticAttendance, legacy, siteConfig, dispatchers, clock, appScope, attendanceWrites) { snapshot ->
            val jar = AndroidAttendanceCookies(snapshot, siteConfig)
            val isolated = okHttpClient.newBuilder().cookieJar(jar).cache(null).build()
            val session = SessionCookies(siteConfig, jar)
            AttendanceSession(
                lifetime.guard(RetryingTransport(DynamicSignTransport(CookieScrubbingTransport(OkHttpTransport(isolated), session), userAgent.value))),
                session,
                { jar.snapshot() },
                {},
            )
        }
    }

    override val assetsRepository: AssetsRepository by lazy {
        NetworkAssetsRepository(profileRepository, creditRepository, jsonClient, dispatchers, clock, attendanceWrites)
    }

    override val creditRepository: CreditRepository by lazy {
        NetworkCreditRepository(jsonClient, dispatchers)
    }

    override val stardustRepository: StardustRepository by lazy {
        NetworkStardustRepository(jsonClient, dispatchers)
    }

    override val inviteRepository: InviteRepository by lazy {
        NetworkInviteRepository(jsonClient, dispatchers)
    }

    override val awardRepository: AwardRepository by lazy {
        NetworkAwardRepository(htmlClient, dispatchers)
    }

    override val communityRepository: CommunityRepository by lazy {
        NetworkCommunityRepository(htmlClient, dispatchers)
    }

    override val termsRepository: TermsRepository by lazy {
        NetworkTermsRepository(htmlClient)
    }

    override val followRepository: FollowRepository by lazy {
        // The signed-in check is read off the published session state rather than the cookie store:
        // `/api/fans/*` answers a signed-out read with an empty list, and this is called on the main
        // thread. See [NetworkFollowRepository].
        NetworkFollowRepository(jsonClient, dispatchers) { sessionRepository.state.value.isSignedIn }
    }

    override val voteRepository: VoteRepository by lazy { NetworkVoteRepository(jsonClient) }

    override val rulingRepository: RulingRepository by lazy {
        NetworkRulingRepository(jsonClient, dispatchers)
    }

    override val commentComposerRepository: CommentComposerRepository by lazy {
        DefaultCommentComposerRepository(
            appContext.commentComposerDataStore(site),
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
            // `extend`, not `refresh`: the reader may have several pages loaded, and a refresh would
            // drop every one but the edited page out from under the scroll they are in.
            threads = postRepository::extendThread,
        )
    }

    /**
     * A client of its own for the image host, sharing with [okHttpClient] only what the user set once
     * for the whole app.
     *
     * That client carries the WebView cookie jar and stamps `Referer: nodeseek.com` on anything
     * without one. Neither is appropriate for a third-party host we hand an API key to: the key is
     * the credential, the cookies are not its business, and the referrer would tell nodeimage.com
     * about a browsing session it has no part in. What is shared is the connection pool, because
     * pooling is per-host anyway, and the proxy, because that one is a setting rather than a
     * property of this host.
     */
    private val imageHostClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectionPool(connectionPool)
            .dns(appDns)
            // The proxy is shared even though nothing else is: a user who routes the forum through a
            // node is usually on a network that reaches the image host no better. `FORUM_ONLY` is how
            // they say otherwise, and this selector is what reads it.
            .proxySelector(AppProxySelector(liveProxyConfig, ProxyClientKind.THIRD_PARTY))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))
            .connectTimeout(15, TimeUnit.SECONDS)
            // Uploads are the slow call here, and a photo on a weak connection takes longer than a
            // page read ever does.
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            // The UA is shared but the cookie jar is not, and that is the point: every host this
            // client reaches is a third party holding a bearer-equivalent secret, so the forum's
            // session must never ride along. `api.nodeimage.com` is behind a Cloudflare managed
            // challenge and OkHttp's default `okhttp/4.x` is the single most reliable way to be
            // served the interstitial instead of JSON, and a self-hosted host may well be behind one
            // too; the device's real browser UA is what a challenge expects to see.
            // No `referer`: see the comment above, and [BrowserHeadersInterceptor].
            .addInterceptor(
                BrowserHeadersInterceptor(userAgent = userAgent.value, acceptLanguage = acceptLanguage),
            ).build().let(::ownClient)
    }

    /** cAuth grants access despite being a GET; never follow redirects or auto-retry it. */
    private val forumAuthorizationHttp by lazy {
        val forumClient = ownClient(
            okHttpClient.newBuilder().followRedirects(false).retryOnConnectionFailure(false).build(),
            sessionScoped = true,
        )
        accountRequests.guard(
            lifetime.guard(CookieScrubbingTransport(OkHttpTransport(forumClient), sessionCookies)),
        )
    }

    override val imageHostRepository: ImageHostRepository by lazy {
        val supportsNodeImageAuth = site == Site.NODESEEK
        DefaultImageHostRepository(
            settings = DataStoreImageHostSettings(appContext.imageHostDataStore, KeystoreSecretCipher()),
            // Not wrapped in `DynamicSignTransport`: that signature is NodeSeek's, and these are six
            // third parties. [transport] is the forum's.
            http = OkHttpTransport(imageHostClient),
            dispatchers = dispatchers,
            forumAuthorizationHttp = if (supportsNodeImageAuth) forumAuthorizationHttp else null,
            createNodeImageAuthSession = if (supportsNodeImageAuth) {
                { createOkHttpNodeImageAuthSession(imageHostClient) }
            } else {
                null
            },
        )
    }

    override val vpsCalculatorRepository: VpsCalculatorRepository by lazy {
        DefaultVpsCalculatorRepository(
            dataStore = appContext.vpsCalculatorDataStore,
            http = lifetime.guard(OkHttpTransport(imageHostClient)),
            dispatchers = dispatchers,
            clock = clock,
        )
    }

    override val probeRepository by lazy {
        val client = ownClient(
            imageHostClient.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .build(),
        )
        DefaultProbeRepository(
            dataStore = appContext.probeDataStore,
            http = lifetime.guard(OkHttpTransport(client)),
            clock = clock,
            dispatchers = dispatchers,
            credentials = DataStoreProbeCredentialStore(appContext.probeCredentialsDataStore, KeystoreSecretCipher()),
        )
    }

    override val mailRepository: MailRepository by lazy {
        // A 307/308 must never forward the provider's signed payload to another origin.
        val apiClient = ownClient(imageHostClient.newBuilder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build())
        val mailClient = ownClient(apiClient.newBuilder().cookieJar(SeekMailCookieJar(cookieStore)).build())
        DefaultMailRepository(
            credentials = DataStoreMailCredentialStore(appContext.mailDataStore, KeystoreSecretCipher()),
            clock = clock,
            http = OkHttpTransport(apiClient),
            dispatchers = dispatchers,
            sessionCookies = cookieStore,
            sessionHttp = OkHttpTransport(mailClient),
            authorizationHttp = forumAuthorizationHttp,
        )
    }

    private val imagePreparer: ImagePreparer by lazy { DefaultImagePreparer(appContext, dispatchers) }

    override val imageUploader: ImageUploader by lazy {
        ImageHostUploader(repository = imageHostRepository, preparer = imagePreparer)
    }

    override val stickerLibrary: StickerLibrary by lazy {
        val thirdParty = OkHttpTransport(imageHostClient)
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

    /**
     * Shares the cookie jar rather than owning a store of its own: the cookies OkHttp sends and the
     * ones the WebView collects have to be the same cookies, or "am I signed in" gets two answers.
     */
    override val sessionRepository: SessionRepository by lazy { SessionRepository(sessionCookies) }

    override val accountRepository: AccountRepository by lazy {
        AccountRepository(
            store = SavedAccountStore(appContext.accountsDataStore, KeystoreSecretCipher(), site.name),
            cookies = AndroidAccountCookies(siteConfig),
            session = sessionRepository,
            requests = accountRequests,
            local = AccountLocalData(
                appContext.postComposerDataStore(site),
                appContext.commentComposerDataStore(site),
                postRepository,
                profileRepository,
                offlineLibrary,
                settingsRepository,
                clearMail = mailRepository::disconnect,
            ),
            currentProfile = { profileRepository.profile(refresh = it) },
            stopPlatformRequests = {
                stopClients(synchronized(clients) { clients.toList() })
                NotificationManagerCompat.from(appContext).cancelAll()
            },
            scope = CoroutineScope(appScope.coroutineContext + dispatchers.main),
            legacyAttendance = { settingsRepository.automaticAttendance.config.first() },
            stopSessionRequests = {
                stopClients(synchronized(clients) { sessionClients.toList() })
            },
            verifyProfile = { profileRepository.verifySignedInProfile() },
        )
    }

    override val accountSignOut: AccountSignOut by lazy { AccountSignOut { accountRepository.signOut() } }

    override val signInRepository: SignInRepository by lazy {
        NodeSeekSignInRepository(jsonClient, cookieWriteDiagnostics = {
            buildString {
                appendLine(cookieStore.responseWriteDiagnostics(siteConfig.sessionCookieNames))
                appendLine("Android API: ${android.os.Build.VERSION.SDK_INT}")
                appContext.webViewProvider()?.let { append("WebView: ${it.label} (${it.packageId})") }
            }
        })
    }

    /**
     * The same `crash/` directory `NodysseyCrashHandler` writes into — the handler is installed in
     * `NodysseyApp.onCreate` with a plain `File` because it must not touch this lazy graph while the
     * process is dying.
     */
    override val crashReportStore: CrashReportStore by lazy {
        FileCrashReportStore(File(appContext.filesDir, "crash"), dispatchers)
    }

    override val appVersion: AppVersion by lazy { readAppVersion(appContext) }

    /**
     * A third client, for github.com only.
     *
     * Same reasoning as [imageHostClient]: [okHttpClient] carries the NodeSeek session cookies and
     * stamps `Referer: nodeseek.com` on anything without one, and neither belongs on a call to a
     * host that has no part in that session. The User-Agent names the app and its version instead of
     * borrowing the device's browser UA — GitHub's API asks callers to identify themselves, and
     * there is no challenge here to impersonate a browser for.
     */
    private val gitHubClient: OkHttpClient by lazy {
        OkHttpClient
            .Builder()
            .connectionPool(connectionPool)
            .dns(appDns)
            // Same reasoning as `imageHostClient`: whatever reaches the forum is the user's best guess
            // at what reaches a release download too, unless they picked `FORUM_ONLY`.
            .proxySelector(AppProxySelector(liveProxyConfig, ProxyClientKind.THIRD_PARTY))
            .proxyAuthenticator(AppProxyAuthenticator(liveProxyConfig))
            .connectTimeout(15, TimeUnit.SECONDS)
            // An APK download is minutes of streaming, not a page read.
            .readTimeout(120, TimeUnit.SECONDS)
            .build().let(::ownClient)
    }

    override val appUpdateRepository: AppUpdateRepository by lazy {
        DefaultAppUpdateRepository(
            source =
            UpdateManifestSource(
                okHttpClient = gitHubClient,
                dispatchers = dispatchers,
                userAgent = "Nodyssey/${appVersion.name} (+https://github.com/${NodysseyRelease.REPOSITORY})",
                manifestBaseUrl = NodysseyRelease.UPDATES_BASE_URL,
                repository = NodysseyRelease.REPOSITORY,
            ),
            store = settingsRepository,
            clock = clock,
            dispatchers = dispatchers,
            scope = appScope,
            currentVersionName = appVersion.name,
            // The cache: an APK that has been installed is dead weight, and one that never got
            // installed is not worth keeping across a system cleanup either.
            downloadDirectory = File(appContext.cacheDir, "updates"),
            sourceId = NodysseyRelease.REPOSITORY,
        )
    }

    override val apkInstaller: ApkInstaller by lazy { AndroidApkInstaller(appContext, dispatchers) }

    private companion object {
        /** A DNS answer is a few hundred bytes; this holds far more of them than the app ever asks for. */
        const val DOH_CACHE_BYTES = 1L * 1024 * 1024
    }

    override val appCacheStore: AppCacheStore by lazy {
        DefaultAppCacheStore(
            cacheDirectory = appContext.cacheDir,
            dispatchers = dispatchers,
            imageCaches = { CoilImageCaches(SingletonImageLoader.get(appContext)) },
        )
    }
}
