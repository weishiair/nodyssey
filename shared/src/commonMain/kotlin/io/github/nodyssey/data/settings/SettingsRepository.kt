package io.github.nodyssey.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.MessageDraftStore
import io.github.nodyssey.data.NotificationCounts
import io.github.nodyssey.data.attendance.AutoAttendanceStore
import io.github.nodyssey.data.update.UpdateCheckStore
import io.github.nodyssey.model.FeedSort
import io.github.nodyssey.model.SearchHistoryEntry
import io.github.nodyssey.model.SearchTarget
import io.github.plaza.core.update.AppRelease
import io.github.plaza.core.update.UpdateCheckRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.IOException

/**
 * The single source of truth for user settings.
 *
 * Both [settings] and individual preferences read the same DataStore. Keeping a separate copy in
 * a ViewModel or an `object` cache lets the settings screen and the rest of the app drift apart.
 *
 * @param devChannelDefault what 接收 dev 版更新 reads as before anyone touches the switch. Wired to
 * "this build is itself a test build" rather than to a constant: a phone running `1.2.9-dev.3` that
 * checks the stable channel is asking whether a *release* has passed `1.2.9-dev.3`, and the honest
 * answer to that stays 已是最新 until `1.3.0` ships — so a tester who never found the switch would
 * sit on a build that has had four successors and be told there is nothing. The switch still wins
 * once it is touched, in both directions, which is what keeps turning it off from being undone here.
 * @param oneHandModeDefault the platform shell's default before the reader chooses a value.
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val devChannelDefault: Boolean = false,
    site: Site = ActiveSite.current,
    private val oneHandModeDefault: Boolean = true,
) : UpdateCheckStore {
    // Capture the site per graph; companion keys would keep the first site's suffix after a switch.
    private val hiddenHomeBoardsKey = stringPreferencesKey("hidden_home_boards${site.storageSuffix}")
    private val homeBoardOrderKey = stringPreferencesKey("home_board_order${site.storageSuffix}")
    private val disabledHomeBoardsKey = stringPreferencesKey("disabled_home_boards${site.storageSuffix}")
    private val alertLastPostIdKey = longPreferencesKey("keyword_alert_last_post_id${site.storageSuffix}")
    private val holidayThemeKey = booleanPreferencesKey("holiday_theme${site.storageSuffix}")
    private val skippedHolidaysKey = stringSetPreferencesKey("skipped_holidays${site.storageSuffix}")
    private val holidayStateMutex = Mutex()
    private val holidayFetchMutex = Mutex()
    private val holidayWriteMutex = Mutex()
    private var holidayEpoch: Long = 0L
    private var syncedHolidayFingerprint: Int? = null
    private var desiredHolidayTheme: Boolean? = null
    private var pendingHolidayWrite: Boolean = false

    val automaticAttendance = AutoAttendanceStore(dataStore, site)

    val messageDrafts = MessageDraftStore(dataStore, site)

    private val json = Json { ignoreUnknownKeys = true }

    /** 测评对比's basket, kept in this same store; see [ReportCompareStore]. */
    val reportCompare: ReportCompareStore = ReportCompareStore(dataStore)

    /** 表情管理's settings — CDN choice, group order — kept in this same store; see [StickerSettingsStore]. */
    val stickerSettings: StickerSettingsStore = StickerSettingsStore(dataStore)

    private val preferenceData = dataStore.data
        // A corrupt or unreadable store must not take the app down; fall back to defaults.
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }

    /** Coil checks each request, including cache hits. Avoid decoding themes and search history. */
    val imagesOnWifiOnly: Flow<Boolean> = preferenceData.map(::readImagesOnWifiOnly)

    /** 备注管理 list view: false = filter chips (default), true = collapsible friend-style groups. */
    val userNotesGroupedView: Flow<Boolean> = preferenceData.map { it[KEY_USER_NOTES_GROUPED_VIEW] ?: false }

    val settings: Flow<UserSettings> = preferenceData
        .map { preferences ->
            UserSettings(
                themeMode = preferences[KEY_THEME_MODE]
                    ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                    ?: ThemeMode.SYSTEM,
                appLanguage = AppLanguage.ofName(preferences[KEY_APP_LANGUAGE]),
                colorSource = preferences[KEY_COLOR_SOURCE]
                    ?.let(::decodeColorSource)
                    // 动态取色 used to be a bare switch. A store written by an older build has no
                    // 配色来源 at all, and the one thing it can say is whether that switch was on.
                    ?: if (preferences[KEY_DYNAMIC_COLOR] == true) ColorSource.WALLPAPER else ColorSource.PRESET,
                presetId = preferences[KEY_PRESET_ID] ?: DEFAULT_PRESET_ID,
                seedColor = preferences[KEY_SEED_COLOR] ?: DEFAULT_SEED_COLOR,
                wallpaperSeed = preferences[KEY_WALLPAPER_SEED],
                wallpaperSystemPalette = preferences[KEY_WALLPAPER_SYSTEM_PALETTE] ?: true,
                wallpaperAutoUpdate = preferences[KEY_WALLPAPER_AUTO_UPDATE] ?: false,
                paletteStyle = preferences[KEY_PALETTE_STYLE]
                    ?.let { runCatching { PaletteStyle.valueOf(it) }.getOrNull() }
                    ?: PaletteStyle.SOFT,
                savedThemes = decodeSavedThemes(preferences[KEY_SAVED_THEMES]),
                readMarkStyle = preferences[KEY_READ_MARK_STYLE]
                    ?.let { runCatching { ReadMarkStyle.valueOf(it) }.getOrNull() }
                    ?: ReadMarkStyle.BLOCK,
                readMarkColor = preferences[KEY_READ_MARK_COLOR],
                fontScale = preferences[KEY_FONT_SCALE] ?: 1f,
                oneHandMode = preferences[KEY_ONE_HAND_MODE] ?: oneHandModeDefault,
                einkMode = preferences[KEY_EINK_MODE] ?: false,
                frostedGlass = preferences[KEY_FROSTED_GLASS] ?: true,
                bottomBarStyle = preferences[KEY_BOTTOM_BAR_STYLE]
                    ?.let { runCatching { BottomBarStyle.valueOf(it) }.getOrNull() }
                    ?: BottomBarStyle.FLOATING,
                bottomBarPosition = preferences[KEY_BOTTOM_BAR_POSITION]
                    ?.let { runCatching { BottomBarPosition.valueOf(it) }.getOrNull() }
                    ?: BottomBarPosition.MEDIUM,
                sharedElementTransition = preferences[KEY_SHARED_ELEMENT_TRANSITION] ?: true,
                predictiveBack = preferences[KEY_PREDICTIVE_BACK] ?: true,
                postReplyStyle = preferences[KEY_POST_REPLY_STYLE]
                    ?.let { runCatching { PostReplyStyle.valueOf(it) }.getOrNull() }
                    ?: PostReplyStyle.CARDS,
                nestedReplyMode = preferences[KEY_NESTED_REPLY_MODE]
                    ?.let { runCatching { NestedReplyMode.valueOf(it) }.getOrNull() }
                    ?: NestedReplyMode.GROUPED,
                replyActionsSpread = preferences[KEY_REPLY_ACTIONS_SPREAD] ?: false,
                commentRewardsDisplayMode = preferences[KEY_COMMENT_REWARDS_DISPLAY_MODE]
                    ?.let { name -> CommentRewardsDisplayMode.entries.find { it.name == name } }
                    ?: when (preferences[KEY_SHOW_COMMENT_REWARDS]) {
                        true -> CommentRewardsDisplayMode.PILL
                        false -> CommentRewardsDisplayMode.OFF
                        null -> CommentRewardsDisplayMode.AFTER_REPLY
                    },
                keepCommentRewardsAfterLimit = preferences[KEY_KEEP_COMMENT_REWARDS_AFTER_LIMIT] ?: false,
                hideUserSignatures = preferences[KEY_HIDE_USER_SIGNATURES] ?: false,
                showAuthorAccountInfo = preferences[KEY_SHOW_AUTHOR_ACCOUNT_INFO] ?: true,
                accountBadgeStyle = preferences[KEY_ACCOUNT_BADGE_STYLE]
                    ?.let { runCatching { AccountBadgeStyle.valueOf(it) }.getOrNull() },
                displayRefreshRate = (preferences[KEY_DISPLAY_REFRESH_RATE] ?: 0)
                    .takeIf { it in DISPLAY_REFRESH_RATE_CHOICES } ?: 0,
                padLayoutMode = preferences[KEY_PAD_LAYOUT_MODE]
                    ?.let { runCatching { PadLayoutMode.valueOf(it) }.getOrNull() }
                    ?: PadLayoutMode.SPLIT,
                displayDensity = preferences[KEY_DISPLAY_DENSITY]
                    ?.let { runCatching { DisplayDensity.valueOf(it) }.getOrNull() }
                    ?: DisplayDensity.STANDARD,
                scrollDamping = preferences[KEY_SCROLL_DAMPING]
                    ?.let { runCatching { ScrollDamping.valueOf(it) }.getOrNull() }
                    ?: ScrollDamping.MODERATE,
                stickerUniformSize = preferences[KEY_STICKER_UNIFORM_SIZE] ?: true,
                stickerSize = (preferences[KEY_STICKER_SIZE] ?: DEFAULT_STICKER_SIZE_SP)
                    .coerceIn(MIN_STICKER_SIZE_SP, MAX_STICKER_SIZE_SP),
                showSearchAvatar = preferences[KEY_SEARCH_AVATAR] ?: true,
                searchAvatarSize = (preferences[KEY_SEARCH_AVATAR_DP] ?: DEFAULT_SEARCH_AVATAR_DP)
                    .coerceIn(MIN_SEARCH_AVATAR_DP, MAX_SEARCH_AVATAR_DP),
                imagesOnWifiOnly = readImagesOnWifiOnly(preferences),
                reportFormat = preferences[KEY_REPORT_FORMAT]
                    ?.let { runCatching { ReportFormat.valueOf(it) }.getOrNull() }
                    ?: ReportFormat.SOURCE,
                reportTheme = preferences[KEY_REPORT_THEME]
                    ?.let { name -> ReportTheme.entries.find { it.name == name } }
                    ?: ReportTheme.FOLLOW_APP,
                feedSort = preferences[KEY_FEED_SORT]
                    ?.let { runCatching { FeedSort.valueOf(it) }.getOrNull() }
                    ?: FeedSort.LAST_REPLY,
                homePageBar = preferences[KEY_HOME_PAGE_BAR] ?: true,
                showHomePinnedPosts = preferences[KEY_SHOW_HOME_PINNED_POSTS] ?: true,
                clipboardPostPrompt = preferences[KEY_CLIPBOARD_POST_PROMPT] ?: true,
                holidayTheme = preferences[holidayThemeKey] ?: false,
                skippedHolidays = preferences[skippedHolidaysKey].orEmpty(),
                searchHistory = decodeSearchHistory(preferences),
                searchHistoryLimit = searchHistoryLimit(preferences),
                recentBoards = decodeValues(preferences[KEY_RECENT_BOARDS]),
                hiddenHomeBoards =
                decodeValues(preferences[hiddenHomeBoardsKey])
                    // Only the three slugs the site allows can hide a board; anything else in the
                    // store (a renamed slug, a bad write) must not silently thin out the feed.
                    .filter { it in OPTIONAL_HOME_BOARD_SLUGS }
                    .toSet(),
                homeBoardOrder = decodeValues(preferences[homeBoardOrderKey]),
                disabledHomeBoards = decodeValues(preferences[disabledHomeBoardsKey]).toSet(),
                postToolbarActions = decodeValues(preferences[KEY_POST_TOOLBAR]),
                replyToolbarActions = decodeValues(preferences[KEY_REPLY_TOOLBAR]),
                messageToolbarActions = decodeValues(preferences[KEY_MESSAGE_TOOLBAR]),
                notificationsEnabled = preferences[KEY_NOTIFICATIONS_ENABLED] ?: false,
                notificationPollMinutes =
                (preferences[KEY_NOTIFICATION_POLL_MINUTES] ?: DEFAULT_POLL_MINUTES)
                    .let { minutes -> if (minutes in POLL_MINUTE_CHOICES) minutes else DEFAULT_POLL_MINUTES },
                notificationsWifiOnly = preferences[KEY_NOTIFICATIONS_WIFI_ONLY] ?: false,
                notificationQuietHours = preferences[KEY_NOTIFICATION_QUIET_HOURS] ?: true,
                notifyInteractions =
                preferences[KEY_NOTIFY_INTERACTIONS]
                    // The two switches this one replaces, for a device that has them: either one on
                    // means the reader wanted to hear about 互动. Read rather than rewritten, so the
                    // migration costs nothing and an older build finds its own keys intact.
                    ?: ((preferences[KEY_NOTIFY_MENTIONS] ?: true) || (preferences[KEY_NOTIFY_REPLIES] ?: true)),
                notifyMessages = preferences[KEY_NOTIFY_MESSAGES] ?: true,
                notifyMail = preferences[KEY_NOTIFY_MAIL] ?: false,
                notifyKeywordAlerts = preferences[KEY_NOTIFY_KEYWORD_ALERTS] ?: true,
                notifyTrackedThreads = preferences[KEY_NOTIFY_TRACKED_THREADS] ?: true,
                readHistoryLimit = readHistoryLimit(preferences),
                updateCheckOnLaunch = preferences[KEY_UPDATE_CHECK_ON_LAUNCH] ?: true,
                updateDevChannel = preferences[KEY_UPDATE_DEV_CHANNEL] ?: devChannelDefault,
                onboardingSeen = preferences[KEY_ONBOARDING_SEEN] ?: false,
                oneHandTipDismissed = preferences[KEY_ONE_HAND_TIP_DISMISSED] ?: false,
                newYear2027ThemeUnlocked = preferences[KEY_NEW_YEAR_2027_THEME_UNLOCKED] ?: false,
                newYear2027GreetingSeen = preferences[KEY_NEW_YEAR_2027_GREETING_SEEN] ?: false,
            )
        }

    /**
     * 临时显示被屏蔽内容 — deliberately *not* in DataStore.
     *
     * The site keeps this in the user menu as a momentary escape hatch, and d6 4/5 words the app's
     * version the same way: "重启 App 后恢复屏蔽". Local storage that survived the process would
     * quietly turn "show me, just for now" into "never block again", so the flag lives and dies with
     * the process on purpose.
     *
     * It is a *view* switch and nothing more: the block list is account state and the server is what
     * marks a post or a floor blocked. Flipping this reveals rows the app has already downloaded —
     * it never asks the site for anything, and it can never block or unblock anyone.
     */
    private val showBlockedContentState = MutableStateFlow(false)
    val showBlockedContent: StateFlow<Boolean> = showBlockedContentState.asStateFlow()

    fun setShowBlockedContent(enabled: Boolean) {
        showBlockedContentState.value = enabled
    }

    suspend fun setThemeMode(mode: ThemeMode) = edit { it[KEY_THEME_MODE] = mode.name }

    /**
     * 语言. Stored, and nothing more: applying it is the platform's half — see `ApplyAppLanguage` in
     * `:ui`, which is what turns this value into the locale the resources are read under.
     */
    suspend fun setAppLanguage(language: AppLanguage) = edit { it[KEY_APP_LANGUAGE] = language.name }

    suspend fun setColorSource(source: ColorSource) = edit { it[KEY_COLOR_SOURCE] = source.name }

    /*
     * One stored answer per source, rather than one shared between them.
     *
     * j1 asks for it in as many words — "切回「自定义」直接沿用 #2F6D8C，不用重新调色" — and the
     * alternative is worse than it sounds: with a single field, tapping 预设 · 初音未来 to see what
     * it looks like would silently overwrite a colour that took a minute in the picker to arrive at,
     * and 自定义 has no way to get it back.
     */

    /**
     * The preset 预设 is currently on, by id.
     *
     * An id rather than a seed since j2: five of the six are hand-written schemes and have no seed
     * to store. An id this build does not know resolves to the default preset — see `presetById`.
     */
    suspend fun setPresetId(id: String) = edit { it[KEY_PRESET_ID] = id }

    /**
     * The seed 自定义 expands into a scheme from. Stored as ARGB, and kept even while another source
     * is selected so that coming back to 自定义 returns the colour that was picked.
     */
    suspend fun setSeedColor(argb: Int) = edit { it[KEY_SEED_COLOR] = argb }

    /** Which of the wallpaper's candidates 动态取色 is on; absent means "the first one it finds". */
    suspend fun setWallpaperSeed(argb: Int) = edit { it[KEY_WALLPAPER_SEED] = argb }

    /**
     * 使用系统调色板 — hand the OS's own Monet scheme through instead of generating one from the
     * candidate above. On by default, and ignored below API 31 where there is no such palette.
     */
    suspend fun setWallpaperSystemPalette(enabled: Boolean) =
        edit { it[KEY_WALLPAPER_SYSTEM_PALETTE] = enabled }

    /** 壁纸变化时自动更新 — re-read the wallpaper on the next launch rather than keeping this seed. */
    suspend fun setWallpaperAutoUpdate(enabled: Boolean) =
        edit { it[KEY_WALLPAPER_AUTO_UPDATE] = enabled }

    /** 色彩风格 — how far the generated scheme travels from whichever seed is in force. */
    suspend fun setPaletteStyle(style: PaletteStyle) = edit { it[KEY_PALETTE_STYLE] = style.name }

    /** 已读标记 — how a thread that has been opened is drawn in the lists that carry it. */
    suspend fun setReadMarkStyle(style: ReadMarkStyle) = edit { it[KEY_READ_MARK_STYLE] = style.name }

    /**
     * 已读标记's colour, as ARGB, or null to follow the theme.
     *
     * Null is the default rather than a colour of its own, so that a reader who never opens this
     * setting gets a mark that stays inside their theme; a stored value is theirs alone and survives
     * a theme change exactly as 我的主题 does.
     */
    suspend fun setReadMarkColor(argb: Int?) =
        edit { preferences -> if (argb == null) preferences.remove(KEY_READ_MARK_COLOR) else preferences[KEY_READ_MARK_COLOR] = argb }

    /**
     * 我的主题 — appends, or renames in place when the colour is already saved.
     *
     * Keyed on the colour rather than on the name: two entries the reader cannot tell apart in the
     * chip row is the failure mode, and a name is what they would rename to tell them apart.
     */
    suspend fun saveTheme(name: String, argb: Int) =
        edit { preferences ->
            val existing = decodeSavedThemes(preferences[KEY_SAVED_THEMES])
            val without = existing.filterNot { it.color == argb }
            preferences[KEY_SAVED_THEMES] =
                json.encodeToString(
                    (without + SavedTheme(name = name.trim(), color = argb))
                        .takeLast(MAX_SAVED_THEMES),
                )
        }

    suspend fun deleteSavedTheme(argb: Int) =
        edit { preferences ->
            preferences[KEY_SAVED_THEMES] =
                json.encodeToString(
                    decodeSavedThemes(preferences[KEY_SAVED_THEMES]).filterNot { it.color == argb },
                )
        }

    private fun decodeSavedThemes(encoded: String?): List<SavedTheme> {
        if (encoded.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedTheme>>(encoded) }.getOrNull().orEmpty()
    }

    suspend fun setFontScale(scale: Float) =
        edit { it[KEY_FONT_SCALE] = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE) }

    /** 单手模式; see [UserSettings.oneHandMode] for what switching it off costs and buys. */
    suspend fun setOneHandMode(enabled: Boolean) = edit { it[KEY_ONE_HAND_MODE] = enabled }

    /** 墨水屏模式; see [UserSettings.einkMode] for everything it takes over. */
    suspend fun setEinkMode(enabled: Boolean) = edit { it[KEY_EINK_MODE] = enabled }

    /** 毛玻璃质感; see [UserSettings.frostedGlass]. */
    suspend fun setFrostedGlass(enabled: Boolean) = edit { it[KEY_FROSTED_GLASS] = enabled }

    suspend fun setBottomBarStyle(style: BottomBarStyle) = edit { it[KEY_BOTTOM_BAR_STYLE] = style.name }

    suspend fun setBottomBarPosition(position: BottomBarPosition) = edit { it[KEY_BOTTOM_BAR_POSITION] = position.name }

    suspend fun setDisplayRefreshRate(hertz: Int) =
        edit { it[KEY_DISPLAY_REFRESH_RATE] = hertz.takeIf { rate -> rate in DISPLAY_REFRESH_RATE_CHOICES } ?: 0 }

    /** 平板布局; see [UserSettings.padLayoutMode] for dual-pane vs full-page opening on wide screens. */
    suspend fun setPadLayoutMode(mode: PadLayoutMode) = edit { it[KEY_PAD_LAYOUT_MODE] = mode.name }

    /** 界面密度; see [UserSettings.displayDensity] for standard vs compact cards and floor spacing. */
    suspend fun setDisplayDensity(density: DisplayDensity) = edit { it[KEY_DISPLAY_DENSITY] = density.name }

    /** 滚动阻尼; see [UserSettings.scrollDamping]. */
    suspend fun setScrollDamping(damping: ScrollDamping) = edit { it[KEY_SCROLL_DAMPING] = damping.name }

    /**
     * 表情统一缩限. On — the default, and what every build before this one did — every inline sticker
     * is drawn in the same [stickerSize] square. Off, each is drawn at its own natural size, the way
     * the web does it.
     */
    suspend fun setStickerUniformSize(uniform: Boolean) =
        edit { it[KEY_STICKER_UNIFORM_SIZE] = uniform }

    /** The side of that square, in sp. Only read while 表情统一缩限 is on. */
    suspend fun setStickerSize(sizeSp: Int) =
        edit { it[KEY_STICKER_SIZE] = sizeSp.coerceIn(MIN_STICKER_SIZE_SP, MAX_STICKER_SIZE_SP) }

    /**
     * 搜索结果显示头像. On — the default — every post result draws its author's face at the head of
     * the card. Off is for the reader who wants the list tighter and every line of the title.
     */
    suspend fun setSearchAvatarEnabled(enabled: Boolean) = edit { it[KEY_SEARCH_AVATAR] = enabled }

    /** The side of that face, in dp. Only read while 搜索结果显示头像 is on. */
    suspend fun setSearchAvatarSize(sizeDp: Int) =
        edit { it[KEY_SEARCH_AVATAR_DP] = sizeDp.coerceIn(MIN_SEARCH_AVATAR_DP, MAX_SEARCH_AVATAR_DP) }

    suspend fun setImagesOnWifiOnly(enabled: Boolean) = edit { it[KEY_IMAGES_WIFI_ONLY] = enabled }

    suspend fun setReportFormat(format: ReportFormat) = edit { it[KEY_REPORT_FORMAT] = format.name }

    suspend fun setReportTheme(theme: ReportTheme) = edit { it[KEY_REPORT_THEME] = theme.name }

    /** 首页排序; see [UserSettings.feedSort] for why it is kept. */
    suspend fun setFeedSort(sort: FeedSort) = edit { it[KEY_FEED_SORT] = sort.name }

    /** 首页翻页栏; see [UserSettings.homePageBar] for what it adds. */
    suspend fun setHomePageBar(enabled: Boolean) = edit { it[KEY_HOME_PAGE_BAR] = enabled }

    suspend fun setShowHomePinnedPosts(enabled: Boolean) = edit { it[KEY_SHOW_HOME_PINNED_POSTS] = enabled }

    /** 识别剪贴板中的帖子; see [UserSettings.clipboardPostPrompt]. */
    suspend fun setClipboardPostPrompt(enabled: Boolean) = edit { it[KEY_CLIPBOARD_POST_PROMPT] = enabled }

    /**
     * The clipboard link 识别剪贴板中的帖子 last asked about, or null before it ever has.
     *
     * Bookkeeping rather than a setting, the way [keywordAlertBaseline] is — nothing on screen shows
     * it. Stored rather than held in memory because the moment the same link is most likely still on
     * the clipboard is the next cold start, and asking again about a link the reader already opened or
     * waved away is the nagging the "once per link" rule exists to prevent.
     */
    suspend fun lastClipboardPostLink(): String? = preferences()[KEY_LAST_CLIPBOARD_POST_LINK]

    suspend fun setLastClipboardPostLink(url: String) = edit { it[KEY_LAST_CLIPBOARD_POST_LINK] = url }

    /**
     * 新手引导 — written true when the guide is finished or skipped, and false by 再看一次引导 on
     * 使用帮助.
     *
     * Takes the value rather than being a one-way `markOnboardingSeen`, because the guide is worth
     * re-reading: it is the only place that says what the blank band under a second-level title is
     * for, and someone who skipped it on install has no other way back to that sentence.
     */
    suspend fun setOnboardingSeen(seen: Boolean) = edit { it[KEY_ONBOARDING_SEEN] = seen }

    /** The note in 通知's blank saying it is 单手模式 — closed once, closed for good. */
    suspend fun dismissOneHandTip() = edit { it[KEY_ONE_HAND_TIP_DISMISSED] = true }

    /** Records that the 2027 New Year easter egg theme has been unlocked on this device. */
    suspend fun unlockNewYear2027Theme() = edit { it[KEY_NEW_YEAR_2027_THEME_UNLOCKED] = true }

    /** Records that the seasonal 2027 New Year greeting banner on 我的 has been shown or dismissed. */
    suspend fun markNewYear2027GreetingSeen() = edit { it[KEY_NEW_YEAR_2027_GREETING_SEEN] = true }

    suspend fun setUpdateCheckOnLaunch(enabled: Boolean) =
        edit { it[KEY_UPDATE_CHECK_ON_LAUNCH] = enabled }

    /** 接收 dev 版更新; see [UserSettings.updateDevChannel] for what the user is agreeing to. */
    suspend fun setUpdateDevChannel(enabled: Boolean) =
        edit { it[KEY_UPDATE_DEV_CHANNEL] = enabled }

    suspend fun setNotificationsEnabled(enabled: Boolean) =
        edit { it[KEY_NOTIFICATIONS_ENABLED] = enabled }

    suspend fun setNotificationPollMinutes(minutes: Int) =
        edit {
            it[KEY_NOTIFICATION_POLL_MINUTES] =
                if (minutes in POLL_MINUTE_CHOICES) minutes else DEFAULT_POLL_MINUTES
        }

    suspend fun setNotificationsWifiOnly(enabled: Boolean) =
        edit { it[KEY_NOTIFICATIONS_WIFI_ONLY] = enabled }

    suspend fun setNotificationQuietHours(enabled: Boolean) =
        edit { it[KEY_NOTIFICATION_QUIET_HOURS] = enabled }

    suspend fun setNotifyInteractions(enabled: Boolean) =
        edit { it[KEY_NOTIFY_INTERACTIONS] = enabled }

    suspend fun setNotifyMessages(enabled: Boolean) = edit { it[KEY_NOTIFY_MESSAGES] = enabled }

    suspend fun setNotifyMail(enabled: Boolean) = edit { it[KEY_NOTIFY_MAIL] = enabled }

    suspend fun setNotifyKeywordAlerts(enabled: Boolean) = edit { it[KEY_NOTIFY_KEYWORD_ALERTS] = enabled }

    suspend fun setNotifyTrackedThreads(enabled: Boolean) = edit { it[KEY_NOTIFY_TRACKED_THREADS] = enabled }

    /**
     * The newest thread id 提醒关键词 has already looked at, or null before its first run. Worker
     * bookkeeping like [notificationSeenCounts], and per site: the two sites number threads apart.
     */
    suspend fun keywordAlertBaseline(): Long? = preferences()[alertLastPostIdKey]

    suspend fun setKeywordAlertBaseline(postId: Long) = edit { it[alertLastPostIdKey] = postId }

    /**
     * How long 浏览历史 remembers. Anything outside [READ_HISTORY_LIMIT_CHOICES] is refused rather
     * than stored, so a bad write cannot leave the history capped at some number no picker can undo.
     *
     * Lowering it does not itself delete anything — the rows go on the next
     * [io.github.nodyssey.data.PostRepository.trimReadHistory]. The caller that changes this setting
     * is expected to ask for that trim; see the history screen's ViewModel.
     *
     * It caps the stored reading places as well, on the same reasoning that it caps the history:
     * both answer "how many threads does this app remember", and a second number for one of them
     * would be a cap nobody set and no picker could reach. They are trimmed together, by the same
     * caller — see [io.github.nodyssey.data.PostRepository.trimReadHistory].
     */
    suspend fun setReadHistoryLimit(limit: Int) =
        edit {
            it[KEY_READ_HISTORY_LIMIT] =
                if (limit in READ_HISTORY_LIMIT_CHOICES) limit else DEFAULT_READ_HISTORY_LIMIT
        }

    suspend fun addSearchHistory(entry: SearchHistoryEntry) {
        val normalized = entry.copy(query = entry.query.trim())
        if (normalized.query.isEmpty()) return
        dataStore.edit { preferences ->
            val history = decodeSearchHistory(preferences)
            preferences[KEY_SEARCH_HISTORY] =
                json.encodeToString(
                    (listOf(normalized) + history.filterNot { it.key == normalized.key })
                        .limitSearchHistory(searchHistoryLimit(preferences))
                        .map(SearchHistoryEntry::toStored),
                )
        }
    }

    suspend fun setSharedElementTransition(enabled: Boolean) = edit { it[KEY_SHARED_ELEMENT_TRANSITION] = enabled }

    suspend fun setPredictiveBack(enabled: Boolean) = edit { it[KEY_PREDICTIVE_BACK] = enabled }

    suspend fun setPostReplyStyle(style: PostReplyStyle) = edit { it[KEY_POST_REPLY_STYLE] = style.name }

    /** 楼中楼显示模式; see [UserSettings.nestedReplyMode]. */
    suspend fun setNestedReplyMode(mode: NestedReplyMode) = edit { it[KEY_NESTED_REPLY_MODE] = mode.name }

    /** 回复操作栏两端铺开; see [UserSettings.replyActionsSpread]. */
    suspend fun setReplyActionsSpread(spread: Boolean) = edit { it[KEY_REPLY_ACTIONS_SPREAD] = spread }

    suspend fun setCommentRewardsDisplayMode(mode: CommentRewardsDisplayMode) = edit { it[KEY_COMMENT_REWARDS_DISPLAY_MODE] = mode.name }

    suspend fun setKeepCommentRewardsAfterLimit(enabled: Boolean) = edit { it[KEY_KEEP_COMMENT_REWARDS_AFTER_LIMIT] = enabled }

    suspend fun setHideUserSignatures(enabled: Boolean) = edit { it[KEY_HIDE_USER_SIGNATURES] = enabled }

    suspend fun setShowAuthorAccountInfo(enabled: Boolean) = edit { it[KEY_SHOW_AUTHOR_ACCOUNT_INFO] = enabled }

    /** 等级徽章颜色; see [UserSettings.accountBadgeStyle]. */
    suspend fun setAccountBadgeStyle(style: AccountBadgeStyle) = edit { it[KEY_ACCOUNT_BADGE_STYLE] = style.name }

    suspend fun setSearchHistoryLimit(limit: Int) {
        dataStore.edit { preferences ->
            val selected = limit.takeIf { it in SEARCH_HISTORY_LIMIT_CHOICES } ?: DEFAULT_SEARCH_HISTORY_LIMIT
            preferences[KEY_SEARCH_HISTORY_LIMIT] = selected
            preferences[KEY_SEARCH_HISTORY] = json.encodeToString(
                decodeSearchHistory(preferences).limitSearchHistory(selected).map(SearchHistoryEntry::toStored),
            )
        }
    }

    suspend fun removeSearchHistory(entry: SearchHistoryEntry) {
        dataStore.edit { preferences ->
            preferences[KEY_SEARCH_HISTORY] =
                json.encodeToString(
                    decodeSearchHistory(preferences)
                        .filterNot { it.key == entry.key }
                        .map(SearchHistoryEntry::toStored),
                )
        }
    }

    suspend fun clearSearchHistory(target: SearchTarget) {
        dataStore.edit { preferences ->
            preferences[KEY_SEARCH_HISTORY] =
                json.encodeToString(
                    decodeSearchHistory(preferences)
                        .filterNot { it.target == target }
                        .map(SearchHistoryEntry::toStored),
                )
        }
    }

    /**
     * The local mirror of the site's 首页版块 switches — Remote rows, cached so the feed can draw
     * itself without the network.
     *
     * Stored as the *hidden* set rather than the visible one because that is the shape of the site's
     * own preference: only 交易 / 生活 / 贴图 can be turned off, everything else is always on, and
     * the empty set — the default — means "hide nothing". [slug] outside
     * [OPTIONAL_HOME_BOARD_SLUGS] is refused here and filtered on read, so the store can never hide
     * a board the site would show.
     */
    suspend fun setHomeBoardHidden(slug: String, hidden: Boolean) {
        if (slug !in OPTIONAL_HOME_BOARD_SLUGS) return
        dataStore.edit { preferences ->
            val current = decodeValues(preferences[hiddenHomeBoardsKey]).toSet()
            val next = if (hidden) current + slug else current - slug
            if (next.isEmpty()) {
                preferences.remove(hiddenHomeBoardsKey)
            } else {
                preferences[hiddenHomeBoardsKey] =
                    encodeValues(next.toList(), OPTIONAL_HOME_BOARD_SLUGS.size)
            }
        }
    }

    /**
     * The home strip's own arrangement: what order the pills sit in, and which ones the user parked.
     *
     * Written as one pair because they are one edit. Splitting them into two `edit` calls would let
     * the flow emit an order that has already moved a board to the tail while it is still marked
     * enabled — a frame where the strip is visibly wrong, for no benefit.
     *
     * This is *not* the site's 首页版块 preference ([setHomeBoardHidden]). That one is the account's
     * and can only touch three boards; this one is local, covers every board, and is reversible from
     * the strip itself. The two narrow the list independently and on purpose.
     */
    suspend fun setHomeBoardArrangement(
        order: List<String>,
        disabled: Set<String>,
    ) {
        dataStore.edit { preferences ->
            if (order.isEmpty()) {
                preferences.remove(homeBoardOrderKey)
            } else {
                preferences[homeBoardOrderKey] = encodeValues(order, MAX_HOME_BOARDS)
            }
            // Only slugs the order still knows about; a disabled board with no rank would come back
            // as a fresh board on the next read and silently re-enable itself.
            val ranked = disabled.filter { it in order }
            if (ranked.isEmpty()) {
                preferences.remove(disabledHomeBoardsKey)
            } else {
                preferences[disabledHomeBoardsKey] = encodeValues(ranked, MAX_HOME_BOARDS)
            }
        }
    }

    /**
     * Stores one composer's strip. An empty list clears the preference rather than writing one, so
     * "I put it back the way it was" and "I never touched it" stay the same stored state.
     */
    suspend fun setComposerToolbar(
        surface: ComposerSurface,
        actions: List<String>,
    ) {
        val key = when (surface) {
            ComposerSurface.POST -> KEY_POST_TOOLBAR
            ComposerSurface.REPLY -> KEY_REPLY_TOOLBAR
            ComposerSurface.MESSAGE -> KEY_MESSAGE_TOOLBAR
        }
        edit { preferences ->
            if (actions.isEmpty()) {
                preferences.remove(key)
            } else {
                preferences[key] = encodeValues(actions, MAX_TOOLBAR_ACTIONS)
            }
        }
    }

    /** Local mirror of the site's Remote 启用节日主题 switch; the sync authority is the account. */
    suspend fun setHolidayTheme(enabled: Boolean) {
        holidayStateMutex.withLock {
            holidayEpoch += 1
            desiredHolidayTheme = null
            pendingHolidayWrite = false
            writeHolidayThemeLocal(enabled)
        }
    }

    private suspend fun writeHolidayThemeLocal(enabled: Boolean) = edit { preferences ->
        preferences[holidayThemeKey] = enabled
        if (!enabled) preferences.remove(skippedHolidaysKey)
    }

    /** Two festivals can overlap. Keep each local exception until the end of its year. */
    suspend fun setHolidaySkipped(occurrence: String, skipped: Boolean) = edit { preferences ->
        val year = occurrence.substringBefore(':')
        val current = preferences[skippedHolidaysKey].orEmpty().filterTo(mutableSetOf()) { it.startsWith("$year:") }
        preferences[skippedHolidaysKey] = if (skipped) current + occurrence else current - occurrence
    }

    /** Captures this account's holiday mirror and local skips before switching accounts. */
    internal suspend fun holidayPreferencesSnapshot(): Pair<Boolean, Set<String>> {
        val preferences = preferences()
        return (preferences[holidayThemeKey] ?: false) to preferences[skippedHolidaysKey].orEmpty()
    }

    /** Restores a returning account's holiday mirror and local skips without bleeding across users. */
    internal suspend fun restoreHolidayPreferences(enabled: Boolean, skipped: Set<String>) {
        holidayStateMutex.withLock {
            holidayEpoch += 1
            syncedHolidayFingerprint = null
            desiredHolidayTheme = null
            pendingHolidayWrite = false
            edit { preferences ->
                preferences[holidayThemeKey] = enabled
                if (skipped.isEmpty()) preferences.remove(skippedHolidaysKey) else preferences[skippedHolidaysKey] = skipped
            }
        }
    }

    /** Clears account-owned holiday state on sign-out or before loading another account. */
    internal suspend fun resetHolidayPreferences() {
        holidayStateMutex.withLock {
            holidayEpoch += 1
            syncedHolidayFingerprint = null
            desiredHolidayTheme = null
            pendingHolidayWrite = false
            edit { preferences ->
                preferences.remove(holidayThemeKey)
                preferences.remove(skippedHolidaysKey)
            }
        }
    }

    /**
     * Captures a monotonic token before starting a remote holiday read so [applyRemoteHolidayTheme]
     * can discard stale answers if the user toggles the switch or changes accounts meanwhile.
     */
    suspend fun captureHolidaySyncToken(): Long = holidayStateMutex.withLock {
        if (pendingHolidayWrite) INVALID_HOLIDAY_SYNC_TOKEN else holidayEpoch
    }

    /**
     * Applies a fetched remote holiday preference only if no local toggle, in-flight write, or
     * account transition has superseded [token]. Returns `true` when the mirror was updated.
     */
    suspend fun applyRemoteHolidayTheme(
        enabled: Boolean,
        token: Long,
        accountFingerprint: Int? = null,
    ): Boolean = holidayStateMutex.withLock {
        if (token == INVALID_HOLIDAY_SYNC_TOKEN || holidayEpoch != token || pendingHolidayWrite) {
            return@withLock false
        }
        writeHolidayThemeLocal(enabled)
        if (accountFingerprint != null) syncedHolidayFingerprint = accountFingerprint
        true
    }

    /**
     * Writes the user's holiday choice to the local mirror immediately — superseding any older
     * in-flight remote fetch — and serializes/coalesces remote pushes so rapid toggles converge on
     * the latest choice without out-of-order writes or stale error reports.
     */
    suspend fun updateHolidayTheme(
        enabled: Boolean,
        accountFingerprint: Int? = null,
        pushRemote: (suspend (Boolean) -> Unit)? = null,
    ): HolidayWriteResult {
        val myEpoch = holidayStateMutex.withLock {
            writeHolidayThemeLocal(enabled)
            val nextEpoch = holidayEpoch + 1
            holidayEpoch = nextEpoch
            if (pushRemote != null) {
                desiredHolidayTheme = enabled
                pendingHolidayWrite = true
            } else {
                desiredHolidayTheme = null
                pendingHolidayWrite = false
            }
            nextEpoch
        }
        if (pushRemote == null) return HolidayWriteResult.Applied

        var completed = false
        try {
            return holidayWriteMutex.withLock {
                val snapshot = holidayStateMutex.withLock {
                    if (holidayEpoch != myEpoch || !pendingHolidayWrite) {
                        null
                    } else {
                        desiredHolidayTheme
                    }
                } ?: run {
                    completed = true
                    return@withLock HolidayWriteResult.Superseded
                }

                val failure = try {
                    pushRemote(snapshot)
                    null
                } catch (throwable: Throwable) {
                    if (throwable is CancellationException) throw throwable
                    throwable
                }
                val result = holidayStateMutex.withLock {
                    if (holidayEpoch != myEpoch) {
                        HolidayWriteResult.Superseded
                    } else {
                        // Advance the epoch on completion as well so a remote read that raced with
                        // this write cannot overwrite the mirror with pre-write server state.
                        holidayEpoch += 1
                        pendingHolidayWrite = false
                        if (failure == null) {
                            desiredHolidayTheme = null
                            if (accountFingerprint != null) syncedHolidayFingerprint = accountFingerprint
                            HolidayWriteResult.Applied
                        } else {
                            HolidayWriteResult.Failed(failure)
                        }
                    }
                }
                completed = true
                result
            }
        } finally {
            if (!completed) {
                withContext(NonCancellable) {
                    holidayStateMutex.withLock {
                        if (holidayEpoch == myEpoch) {
                            holidayEpoch += 1
                            pendingHolidayWrite = false
                            desiredHolidayTheme = null
                        }
                    }
                }
            }
        }
    }

    /**
     * Pulls the signed-in account's remote holiday preference once per [accountFingerprint].
     *
     * Deduplicated on this repository so iOS — where every `UIViewController` mounts its own
     * `NodysseyChrome` — fetches once per sign-in or account switch rather than once per screen.
     * Coordinated via [holidayEpoch] so a slow startup fetch can never overwrite a newer user edit.
     */
    suspend fun syncHolidayThemeForAccount(
        accountFingerprint: Int,
        fetchRemoteHolidayTheme: suspend () -> Boolean,
    ) {
        holidayFetchMutex.withLock {
            val token = holidayStateMutex.withLock {
                if (syncedHolidayFingerprint == accountFingerprint || pendingHolidayWrite) return
                holidayEpoch
            }
            val remoteEnabled = fetchRemoteHolidayTheme()
            applyRemoteHolidayTheme(
                enabled = remoteEnabled,
                token = token,
                accountFingerprint = accountFingerprint,
            )
        }
    }

    /** Resets the once-per-account sync gate when the session signs out. */
    suspend fun clearHolidayAccountSync() {
        holidayStateMutex.withLock {
            holidayEpoch += 1
            syncedHolidayFingerprint = null
            desiredHolidayTheme = null
            pendingHolidayWrite = false
        }
    }

    /** Most-recently-scoped board, kept at the top of the range sheet. Null — the whole site — is not a board. */
    suspend fun recordRecentBoard(slug: String?) {
        if (slug.isNullOrBlank()) return
        dataStore.edit { preferences ->
            val recent = decodeValues(preferences[KEY_RECENT_BOARDS])
            preferences[KEY_RECENT_BOARDS] =
                encodeValues(listOf(slug) + recent.filterNot { it == slug }, MAX_RECENT_BOARDS)
        }
    }

    /**
     * The unread totals the poll worker most recently saw. Worker bookkeeping, not a user setting —
     * deliberately absent from [settings]; it lives here only because this class owns the DataStore.
     */
    suspend fun notificationSeenCounts(): NotificationCounts {
        val preferences = preferences()
        return NotificationCounts(
            replies = preferences[KEY_SEEN_REPLIES] ?: 0,
            mentions = preferences[KEY_SEEN_MENTIONS] ?: 0,
            messages = preferences[KEY_SEEN_MESSAGES] ?: 0,
            overlap = preferences[KEY_SEEN_OVERLAP] ?: 0,
        )
    }

    suspend fun setNotificationSeenCounts(counts: NotificationCounts) =
        edit {
            it[KEY_SEEN_REPLIES] = counts.replies
            it[KEY_SEEN_MENTIONS] = counts.mentions
            it[KEY_SEEN_MESSAGES] = counts.messages
            // Stored with the rest because the worker compares 互动 totals, and that total is
            // `replies + mentions - overlap`: keeping the two group numbers without the number of
            // pairs among them would make the next run read a merge as an arrival.
            it[KEY_SEEN_OVERLAP] = counts.overlap
        }

    /**
     * The last answer GitHub gave about a newer build — bookkeeping like [notificationSeenCounts],
     * not a user setting, and deliberately absent from [settings].
     *
     * It is stored at all so that "有新版本" is on screen the instant the app opens rather than a
     * network round trip later, and so a relaunch does not re-ask GitHub. A record that fails to
     * decode reads as "never checked", which costs one extra call and nothing else.
     */
    override suspend fun updateCheckRecord(): UpdateCheckRecord {
        val preferences = preferences()
        return UpdateCheckRecord(
            checkedAtMillis = preferences[KEY_UPDATE_CHECKED_AT] ?: 0L,
            devChannel = preferences[KEY_UPDATE_RECORD_DEV_CHANNEL] ?: false,
            sourceId = preferences[KEY_UPDATE_SOURCE] ?: "",
            release =
            preferences[KEY_UPDATE_RELEASE]?.let { stored ->
                runCatching { json.decodeFromString<AppRelease>(stored) }.getOrNull()
            },
        )
    }

    override suspend fun setUpdateCheckRecord(record: UpdateCheckRecord) =
        edit { preferences ->
            preferences[KEY_UPDATE_CHECKED_AT] = record.checkedAtMillis
            // The channel the answer came from, not the setting: the setting can change between two
            // checks, and that is exactly the case this field lets the repository notice.
            preferences[KEY_UPDATE_RECORD_DEV_CHANNEL] = record.devChannel
            preferences[KEY_UPDATE_SOURCE] = record.sourceId
            val release = record.release
            if (release == null) {
                preferences.remove(KEY_UPDATE_RELEASE)
            } else {
                preferences[KEY_UPDATE_RELEASE] = json.encodeToString(release)
            }
        }

    /**
     * The one version the user has said 稍后 to, kept as a version name rather than a timestamp.
     *
     * A version name is what makes "不再提醒这个版本" survive: the next release has a different name
     * and asks again on its own, with no expiry to tune and nothing to reset when one ships.
     */
    override suspend fun devChannelEnabled(): Boolean =
        preferences()[KEY_UPDATE_DEV_CHANNEL] ?: devChannelDefault

    override suspend fun postponedUpdateVersion(): String? = preferences()[KEY_UPDATE_POSTPONED]

    override suspend fun setPostponedUpdateVersion(versionName: String) =
        edit { it[KEY_UPDATE_POSTPONED] = versionName }

    private suspend fun preferences(): Preferences = preferenceData.first()

    private fun readImagesOnWifiOnly(preferences: Preferences): Boolean = preferences[KEY_IMAGES_WIFI_ONLY] ?: false

    suspend fun setUserNotesGroupedView(grouped: Boolean) = edit { it[KEY_USER_NOTES_GROUPED_VIEW] = grouped }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }

    private fun emptyPreferences() = androidx.datastore.preferences.core.emptyPreferences()

    companion object {
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.5f

        /*
         * 表情大小, in sp. The bottom of the range is the 20sp box a sticker has always had — the one
         * the body copy's 27sp line was designed around — and the top is the 90px the site's own
         * `img.sticker { max-width: 90px }` caps a sticker at, so the slider's far end and 表情统一缩限
         * switched off agree about how big the biggest sticker gets.
         */
        const val MIN_STICKER_SIZE_SP = 20
        const val MAX_STICKER_SIZE_SP = 90
        const val DEFAULT_STICKER_SIZE_SP = MIN_STICKER_SIZE_SP

        /*
         * 搜索结果头像大小, in dp. The bottom is the size a row's avatar has elsewhere in the app — the
         * feed's cards draw 20 — and the top is a user result's 44, so the range is the app's own
         * vocabulary rather than a new one. 36 is the middle the round settled on: big enough that a
         * face is the thing the eye lands on first, small enough to leave a two-line title its room.
         */
        const val MIN_SEARCH_AVATAR_DP = 20
        const val MAX_SEARCH_AVATAR_DP = 44
        const val DEFAULT_SEARCH_AVATAR_DP = 36

        /** WorkManager's own floor is 15 minutes, which is why the choices start there — board f4. */
        val POLL_MINUTE_CHOICES = listOf(15, 30, 60)
        const val DEFAULT_POLL_MINUTES = 30

        /**
         * 无上限, expressed as a limit so that every caller stays one `LIMIT :n` and one `trimTo(n)`.
         *
         * A sentinel of 0 was the obvious alternative and is the dangerous one: a stray 0 anywhere in
         * this chain would silently mean "keep nothing", and these rows are the unread baselines. The
         * failure mode of the largest possible number is that nothing gets trimmed.
         */
        const val READ_HISTORY_UNLIMITED = Int.MAX_VALUE

        /**
         * How many threads 浏览历史 keeps.
         *
         * A row is a handful of strings — a thousand of them is well under a megabyte — so the cap is
         * not really about storage. It is about the second job these rows do: they are the baselines
         * behind 已读变灰 and 「N 条新回复」, and a small cap makes threads look unread again while the
         * reader still cares. That is why the default is 300 rather than the 100 the list itself
         * would be tidier at.
         */
        val READ_HISTORY_LIMIT_CHOICES = listOf(100, 300, 1000, READ_HISTORY_UNLIMITED)
        const val DEFAULT_READ_HISTORY_LIMIT = 300

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")

        /** Read only to migrate a store written before 配色来源 existed; nothing writes it now. */
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val KEY_COLOR_SOURCE = stringPreferencesKey("color_source")
        private val KEY_PRESET_ID = stringPreferencesKey("preset_id")
        private val KEY_SEED_COLOR = intPreferencesKey("seed_color")
        private val KEY_WALLPAPER_SEED = intPreferencesKey("wallpaper_seed")
        private val KEY_WALLPAPER_SYSTEM_PALETTE = booleanPreferencesKey("wallpaper_system_palette")
        private val KEY_WALLPAPER_AUTO_UPDATE = booleanPreferencesKey("wallpaper_auto_update")
        private val KEY_PALETTE_STYLE = stringPreferencesKey("palette_style")
        private val KEY_SAVED_THEMES = stringPreferencesKey("saved_themes")
        private val KEY_READ_MARK_STYLE = stringPreferencesKey("read_mark_style")

        /** Absent means "the theme's colour"; see `setReadMarkColor`. */
        private val KEY_READ_MARK_COLOR = intPreferencesKey("read_mark_color")

        /** 石墨青, the colour the app has always been, now as the seed every scheme starts from. */
        const val DEFAULT_SEED_COLOR: Int = 0xFF35606E.toInt()

        /** Neutral white surfaces for fresh installs; an explicitly stored preset is preserved. */
        const val DEFAULT_PRESET_ID: String = "pure_white"

        /** Enough that the chip row still fits on a phone; past that it stops being a shortcut. */
        const val MAX_SAVED_THEMES = 12

        /**
         * Stored names outlived the words on the screen.
         *
         * 品牌色 became 预设 and 自选 became 自定义 when 主题 grew a preset grid, but a store written
         * before that says `BRAND` and `SEED`. Reading those as the source the reader chose — rather
         * than dropping them and landing everyone back on the default — is the whole job here.
         */
        private fun decodeColorSource(stored: String): ColorSource? =
            when (stored) {
                "BRAND" -> ColorSource.PRESET
                "SEED" -> ColorSource.CUSTOM
                else -> runCatching { ColorSource.valueOf(stored) }.getOrNull()
            }
        private val KEY_FONT_SCALE = floatPreferencesKey("font_scale")
        private val KEY_ONE_HAND_MODE = booleanPreferencesKey("one_hand_mode")
        private val KEY_EINK_MODE = booleanPreferencesKey("eink_mode")
        private val KEY_FROSTED_GLASS = booleanPreferencesKey("frosted_glass")
        private val KEY_BOTTOM_BAR_STYLE = stringPreferencesKey("bottom_bar_style")
        private val KEY_BOTTOM_BAR_POSITION = stringPreferencesKey("bottom_bar_position")
        private val KEY_SHARED_ELEMENT_TRANSITION = booleanPreferencesKey("shared_element_transition")
        private val KEY_PREDICTIVE_BACK = booleanPreferencesKey("predictive_back")
        private val KEY_POST_REPLY_STYLE = stringPreferencesKey("post_reply_style")
        private val KEY_NESTED_REPLY_MODE = stringPreferencesKey("nested_reply_mode")
        private val KEY_REPLY_ACTIONS_SPREAD = booleanPreferencesKey("reply_actions_spread")
        private val KEY_COMMENT_REWARDS_DISPLAY_MODE = stringPreferencesKey("comment_rewards_display_mode")
        private val KEY_SHOW_COMMENT_REWARDS = booleanPreferencesKey("show_comment_rewards")
        private val KEY_KEEP_COMMENT_REWARDS_AFTER_LIMIT = booleanPreferencesKey("keep_comment_rewards_after_limit")
        private val KEY_HIDE_USER_SIGNATURES = booleanPreferencesKey("hide_user_signatures")
        private val KEY_SHOW_AUTHOR_ACCOUNT_INFO = booleanPreferencesKey("show_author_account_info")
        private val KEY_ACCOUNT_BADGE_STYLE = stringPreferencesKey("account_badge_style")
        private val KEY_DISPLAY_REFRESH_RATE = intPreferencesKey("display_refresh_rate")
        private val KEY_PAD_LAYOUT_MODE = stringPreferencesKey("pad_layout_mode")
        private val KEY_DISPLAY_DENSITY = stringPreferencesKey("display_density")
        private val KEY_SCROLL_DAMPING = stringPreferencesKey("scroll_damping")

        /** Zero releases the window's refresh-rate preference to the OS. */
        val DISPLAY_REFRESH_RATE_CHOICES = listOf(0, 60, 90, 120, 144, 165)
        private val KEY_SEARCH_HISTORY_LIMIT = intPreferencesKey("search_history_limit")
        private val KEY_STICKER_UNIFORM_SIZE = booleanPreferencesKey("sticker_uniform_size")
        private val KEY_STICKER_SIZE = intPreferencesKey("sticker_size_sp")
        private val KEY_SEARCH_AVATAR = booleanPreferencesKey("search_avatar")
        private val KEY_SEARCH_AVATAR_DP = intPreferencesKey("search_avatar_dp")
        private val KEY_IMAGES_WIFI_ONLY = booleanPreferencesKey("images_on_wifi_only")
        private val KEY_REPORT_FORMAT = stringPreferencesKey("report_format")
        private val KEY_REPORT_THEME = stringPreferencesKey("report_theme")
        private val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_searches")
        private val KEY_SEARCH_HISTORY = stringPreferencesKey("search_history_v3")
        private val KEY_RECENT_BOARDS = stringPreferencesKey("recent_boards")

        /*
         * The three board keys are per-site; every other key in this store is shared.
         *
         * They hold slugs, and the two sites' slugs are different vocabularies that happen to
         * overlap in two places — `promotion` and `sandbox`. A shared arrangement would carry
         * NodeSeek's 交易 and 拼车 into DeepFlood's strip as boards it does not have, park
         * DeepFlood's 人工智能 on NodeSeek, and let a reader's careful ordering on one site quietly
         * rewrite the other's.
         *
         * The suffix is empty for NodeSeek, so an existing reader's arrangement is untouched — see
         * `Site.storageSuffix`. The per-site keys are instance members above, captured when the
         * shell builds the graph; returning to a site must not reuse the first site's key suffix.
         */
        private val KEY_POST_TOOLBAR = stringPreferencesKey("post_toolbar_actions")
        private val KEY_REPLY_TOOLBAR = stringPreferencesKey("reply_toolbar_actions")
        private val KEY_MESSAGE_TOOLBAR = stringPreferencesKey("message_toolbar_actions")
        private val KEY_FEED_SORT = stringPreferencesKey("feed_sort")
        private val KEY_HOME_PAGE_BAR = booleanPreferencesKey("home_page_bar")
        private val KEY_SHOW_HOME_PINNED_POSTS = booleanPreferencesKey("show_home_pinned_posts")
        private val KEY_CLIPBOARD_POST_PROMPT = booleanPreferencesKey("clipboard_post_prompt")
        private val KEY_LAST_CLIPBOARD_POST_LINK = stringPreferencesKey("last_clipboard_post_link")
        private val KEY_ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        private val KEY_ONE_HAND_TIP_DISMISSED = booleanPreferencesKey("one_hand_tip_dismissed")
        private val KEY_NEW_YEAR_2027_THEME_UNLOCKED = booleanPreferencesKey("new_year_2027_theme_unlocked")
        private val KEY_NEW_YEAR_2027_GREETING_SEEN = booleanPreferencesKey("new_year_2027_greeting_seen")
        private val KEY_NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        private val KEY_NOTIFICATION_POLL_MINUTES = intPreferencesKey("notification_poll_minutes")
        private val KEY_NOTIFICATIONS_WIFI_ONLY = booleanPreferencesKey("notifications_wifi_only")
        private val KEY_NOTIFICATION_QUIET_HOURS = booleanPreferencesKey("notification_quiet_hours")
        private val KEY_NOTIFY_INTERACTIONS = booleanPreferencesKey("notify_interactions")

        // Written by no build any more, read only to migrate: see `notifyInteractions` above.
        private val KEY_NOTIFY_MENTIONS = booleanPreferencesKey("notify_mentions")
        private val KEY_NOTIFY_REPLIES = booleanPreferencesKey("notify_replies")
        private val KEY_NOTIFY_MESSAGES = booleanPreferencesKey("notify_messages")
        private val KEY_NOTIFY_MAIL = booleanPreferencesKey("notify_mail")
        private val KEY_NOTIFY_KEYWORD_ALERTS = booleanPreferencesKey("notify_keyword_alerts")
        private val KEY_NOTIFY_TRACKED_THREADS = booleanPreferencesKey("notify_tracked_threads")
        private val KEY_SEEN_REPLIES = intPreferencesKey("notification_seen_replies")
        private val KEY_SEEN_MENTIONS = intPreferencesKey("notification_seen_mentions")
        private val KEY_SEEN_MESSAGES = intPreferencesKey("notification_seen_messages")
        private val KEY_SEEN_OVERLAP = intPreferencesKey("notification_seen_overlap")
        private val KEY_READ_HISTORY_LIMIT = intPreferencesKey("read_history_limit")
        private val KEY_UPDATE_CHECKED_AT = longPreferencesKey("update_checked_at")
        private val KEY_UPDATE_RELEASE = stringPreferencesKey("update_latest_release")
        private val KEY_UPDATE_POSTPONED = stringPreferencesKey("update_postponed_version")
        private val KEY_UPDATE_CHECK_ON_LAUNCH = booleanPreferencesKey("update_check_on_launch")
        private val KEY_UPDATE_DEV_CHANNEL = booleanPreferencesKey("update_dev_channel")
        private val KEY_UPDATE_RECORD_DEV_CHANNEL = booleanPreferencesKey("update_checked_dev_channel")
        private val KEY_UPDATE_SOURCE = stringPreferencesKey("update_source")
        private val KEY_USER_NOTES_GROUPED_VIEW = booleanPreferencesKey("user_notes_grouped_view")

        private const val RECENT_SEARCH_SEPARATOR = '\u001F'
        const val DEFAULT_SEARCH_HISTORY_LIMIT = 100
        val SEARCH_HISTORY_LIMIT_CHOICES = listOf(50, 100, 200, 500)

        private fun searchHistoryLimit(preferences: Preferences): Int =
            preferences[KEY_SEARCH_HISTORY_LIMIT]?.takeIf { it in SEARCH_HISTORY_LIMIT_CHOICES }
                ?: DEFAULT_SEARCH_HISTORY_LIMIT

        private fun List<SearchHistoryEntry>.limitSearchHistory(limit: Int): List<SearchHistoryEntry> {
            val counts = mutableMapOf<SearchTarget, Int>()
            return filter { entry ->
                val count = counts.getOrElse(entry.target) { 0 }
                counts[entry.target] = count + 1
                count < limit
            }
        }
        private const val MAX_RECENT_BOARDS = 6

        /** The site has fifteen boards. The cap is only here so a corrupt write cannot grow forever. */
        private const val MAX_HOME_BOARDS = 64

        /** Comfortably above `EditorAction.entries.size`; a stored strip can never need more. */
        private const val MAX_TOOLBAR_ACTIONS = 32

        private const val INVALID_HOLIDAY_SYNC_TOKEN = -1L

        /**
         * How many threads 浏览历史 keeps, which is also how many reading places are kept.
         *
         * One reader, and every caller goes through [settings]. A stored value outside
         * [READ_HISTORY_LIMIT_CHOICES] reads as the default here as well as in [setReadHistoryLimit],
         * so a bad write cannot cap either of them at a number no picker can undo.
         */
        private fun readHistoryLimit(preferences: Preferences): Int =
            (preferences[KEY_READ_HISTORY_LIMIT] ?: DEFAULT_READ_HISTORY_LIMIT)
                .let { limit -> if (limit in READ_HISTORY_LIMIT_CHOICES) limit else DEFAULT_READ_HISTORY_LIMIT }

        private fun decodeRecentSearches(value: String?): List<String> =
            value.orEmpty().split(RECENT_SEARCH_SEPARATOR).filter(String::isNotBlank)

        private fun decodeValues(value: String?): List<String> =
            value.orEmpty().split(RECENT_SEARCH_SEPARATOR).filter(String::isNotBlank)

        private fun encodeValues(
            values: List<String>,
            limit: Int,
        ): String =
            values
                .asSequence()
                .map { it.replace(RECENT_SEARCH_SEPARATOR.toString(), " ").trim() }
                .filter(String::isNotEmpty)
                .distinct()
                .take(limit)
                .joinToString(RECENT_SEARCH_SEPARATOR.toString())
    }

    /**
     * Deduplicated because decoding is lossy: a stored row's board list collapses to its first
     * board and the retired sorts fold into their [FeedSort] equivalents, so two rows written by an older
     * build can land on one domain entry. The list is read straight into a LazyColumn keyed on
     * [SearchHistoryEntry.key], which throws the moment a key repeats — and the first write after
     * this drops the collapsed twin from disk for good.
     */
    private fun decodeSearchHistory(preferences: Preferences): List<SearchHistoryEntry> {
        val stored =
            preferences[KEY_SEARCH_HISTORY]?.let { encoded ->
                runCatching { json.decodeFromString<List<StoredSearchHistory>>(encoded) }.getOrNull()
            }
        if (stored != null) {
            return stored.mapNotNull(StoredSearchHistory::toDomain).distinctBy(SearchHistoryEntry::key)
        }

        return decodeRecentSearches(preferences[KEY_RECENT_SEARCHES])
            .map { query -> SearchHistoryEntry(query = query, target = SearchTarget.POSTS) }
            .distinctBy(SearchHistoryEntry::key)
    }
}

/** Outcome of a user-initiated holiday preference update coordinated through [SettingsRepository]. */
sealed interface HolidayWriteResult {
    /** Local mirror and remote account (when requested) reflect this change. */
    data object Applied : HolidayWriteResult

    /** A newer local toggle or account transition took over before this write finished. */
    data object Superseded : HolidayWriteResult

    /** Local mirror updated, but pushing this latest state to the remote account failed. */
    data class Failed(val cause: Throwable) : HolidayWriteResult
}

/** Which composer's formatting strip a stored arrangement belongs to. */
enum class ComposerSurface { POST, REPLY, MESSAGE }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /**
     * 语言 — which translation the interface is drawn in, or [AppLanguage.SYSTEM] for the device's
     * own.
     *
     * The odd one out on this list: every other setting here is read by whatever it changes, and
     * this one is read by nothing but the row that sets it. What draws a screen in the chosen
     * language is the platform's own locale, which `ApplyAppLanguage` in `:ui` puts this value into
     * once per launch — so no string lookup anywhere has to know this field exists.
     */
    val appLanguage: AppLanguage = AppLanguage.SYSTEM,
    val colorSource: ColorSource = ColorSource.PRESET,
    /** The preset 预设 is on, by id; only read while [colorSource] is [ColorSource.PRESET]. */
    val presetId: String = SettingsRepository.DEFAULT_PRESET_ID,
    /** ARGB. Only read while [colorSource] is [ColorSource.CUSTOM]; see `setSeedColor`. */
    val seedColor: Int = SettingsRepository.DEFAULT_SEED_COLOR,
    /**
     * ARGB of the wallpaper candidate that was picked, or null for "whatever the wallpaper leads
     * with". Null on a fresh install and after 壁纸变化时自动更新 discards a stale choice.
     */
    val wallpaperSeed: Int? = null,
    /** 使用系统调色板 — the OS's own Monet scheme rather than one generated from [wallpaperSeed]. */
    val wallpaperSystemPalette: Boolean = true,
    /** 壁纸变化时自动更新 — re-read the wallpaper on the next launch instead of keeping a seed. */
    val wallpaperAutoUpdate: Boolean = false,
    /** 色彩风格 — applies to whichever seed is in force, and to all three sources alike. */
    val paletteStyle: PaletteStyle = PaletteStyle.SOFT,
    /** 我的主题 — hand-picked seeds the reader named and kept. Oldest first; see `saveTheme`. */
    val savedThemes: List<SavedTheme> = emptyList(),
    /**
     * 已读标记 — how a thread the reader has already opened is drawn in a list.
     *
     * [ReadMarkStyle.BLOCK] by default, which is what makes the answer visible at a glance: the card
     * itself changes colour rather than only its title. That is a deliberate departure from a
     * dimmed title alone, which shipped first and turned out to be indistinguishable in a scrolling
     * feed — one tonal step on one line of text is not a state, it is a slightly quieter line.
     */
    val readMarkStyle: ReadMarkStyle = ReadMarkStyle.BLOCK,
    /**
     * 已读标记's colour as ARGB, or null to follow the theme.
     *
     * Null on a fresh install: the mark then takes the scheme's own primary, so it belongs to the
     * theme until the reader says otherwise. A stored value is theirs and is used verbatim — the
     * mark is a statement about the list, not about the palette, and it is not meant to be re-derived
     * from the seed every time that changes.
     */
    val readMarkColor: Int? = null,
    val fontScale: Float = 1f,
    /**
     * 单手模式 — whether a second-level screen opens with its title dropped into a band of blank
     * within the thumb's reach, which the reader then drags to whatever height suits them.
     *
     * On by default on Android; the iOS shell defaults to off. Off turns all of them
     * back into ordinary pinned toolbars: nothing is hidden and nothing moves, the top of the screen
     * simply goes back to being content. It is one answer for the whole app rather than one per
     * screen, because it is a fact about the hand and not about the page — see `LocalOneHandMode`.
     */
    val oneHandMode: Boolean = true,
    /**
     * 墨水屏模式 — whether this app is being read on electronic paper.
     *
     * Off by default and asked for by hand rather than detected: the manufacturer whitelist that
     * would answer it automatically is a list somebody has to keep, and it is wrong in both
     * directions — a reader on a phone may want this, and a reader on a panel nobody has heard of
     * would not get it.
     *
     * On, it takes over three things that are otherwise separate settings. Colour: the whole scheme
     * becomes four greys and black, which is why 明暗 and 主题 are greyed out while it is on — a
     * panel has nothing to do with a seed colour. Motion: every animation snaps, the same answer
     * the OS's 移除动画 gets, because on e-ink each frame is a physical refresh. And light: it is
     * forced, because white-on-black leaves the heavier ghost and saves nothing on a reflective
     * screen — which is why paper books are not black.
     */
    val einkMode: Boolean = false,
    /**
     * 毛玻璃质感 — whether navigation bars and floating chrome controls wear a translucent
     * liquid-glass gradient, floating pill geometry, and a directional 1dp specular rim. Reading
     * cards and post floors stay solid so reading contrast is unchanged.
     */
    val frostedGlass: Boolean = true,
    val bottomBarStyle: BottomBarStyle = BottomBarStyle.FLOATING,
    val bottomBarPosition: BottomBarPosition = BottomBarPosition.MEDIUM,
    val sharedElementTransition: Boolean = true,
    val predictiveBack: Boolean = true,
    /** Reply presentation only; switching never changes floor keys, ordering or pagination. */
    val postReplyStyle: PostReplyStyle = PostReplyStyle.CARDS,
    /**
     * How replies referencing another floor are grouped in the thread view — see [NestedReplyMode].
     */
    val nestedReplyMode: NestedReplyMode = NestedReplyMode.GROUPED,
    /**
     * 回复操作栏两端铺开 — whether reply floor actions place reactions at the leading edge and
     * reply/more at the trailing edge instead of right-aligning every action like the opening post.
     *
     * Off by default so the lower-left thumb scrolling corridor stays clear of the one-way upvote button.
     */
    val replyActionsSpread: Boolean = false,
    val commentRewardsDisplayMode: CommentRewardsDisplayMode = CommentRewardsDisplayMode.AFTER_REPLY,
    /** Keep the collapsed pill after today's comment rewards have been exhausted. */
    val keepCommentRewardsAfterLimit: Boolean = false,
    /** Hide signatures on opening posts and replies without removing them from offline copies. */
    val hideUserSignatures: Boolean = false,
    /** Enrich thread authors with cached public account facts only while this is enabled. */
    val showAuthorAccountInfo: Boolean = true,
    /**
     * 等级徽章颜色, or null where the reader has never chosen: the badge then keeps the look it had
     * when 毛玻璃质感 decided it — natural with the glass in force, vivid without — so nobody's
     * threads change colour on the update that made it a setting of its own.
     */
    val accountBadgeStyle: AccountBadgeStyle? = null,
    /** Android window preference; zero follows the system and e-ink always releases the vote. */
    val displayRefreshRate: Int = 0,
    /**
     * 平板布局 — whether tapping a thread, notification or message on a wide tablet screen opens
     * side by side ([PadLayoutMode.SPLIT]) or full-window ([PadLayoutMode.SINGLE]).
     *
     * Exposed only on tablets/iPads; phones never enter a two-pane scene regardless of this value.
     */
    val padLayoutMode: PadLayoutMode = PadLayoutMode.SPLIT,
    /**
     * 界面密度 — shared layout density across the feed, 推荐阅读 and thread floors.
     *
     * [DisplayDensity.STANDARD] keeps the default three-line feed cards and airy thread floors;
     * [DisplayDensity.COMPACT] tightens feed rows into two-line light cards with full-width titles
     * and trims vertical chrome around thread floors while leaving prose typography untouched.
     */
    val displayDensity: DisplayDensity = DisplayDensity.STANDARD,
    /**
     * 滚动阻尼 — how hard a reading list's fling decelerates on Android, where Compose's own glide
     * misses the damping the ROM gives the system's lists. iOS keeps UIKit's and does not offer it.
     */
    val scrollDamping: ScrollDamping = ScrollDamping.MODERATE,
    /**
     * 表情统一缩限. True — the default — draws every inline sticker in the same [stickerSize] square,
     * which at its smallest is the 20sp box that keeps a sticker inside a line of body text. False
     * draws each sticker at its own natural size, capped the way the site caps it.
     */
    val stickerUniformSize: Boolean = true,
    /** The side of that square in sp, between [SettingsRepository.MIN_STICKER_SIZE_SP] and its max. */
    val stickerSize: Int = SettingsRepository.DEFAULT_STICKER_SIZE_SP,
    /**
     * 搜索结果显示头像 — whether a post result carries its author's face.
     *
     * A result list is read by scanning, and a face is found before a name is: this is the one
     * preference that makes the search screen look unlike the rest of the app, so it is asked for
     * rather than fixed. On is what the card was designed around.
     */
    val showSearchAvatar: Boolean = true,
    /** The side of that face in dp, between [SettingsRepository.MIN_SEARCH_AVATAR_DP] and its max. */
    val searchAvatarSize: Int = SettingsRepository.DEFAULT_SEARCH_AVATAR_DP,
    val imagesOnWifiOnly: Boolean = false,
    /** How a NodeQuality-style benchmark report is drawn in a post; see [ReportFormat]. */
    val reportFormat: ReportFormat = ReportFormat.SOURCE,
    val reportTheme: ReportTheme = ReportTheme.FOLLOW_APP,
    /**
     * 首页 › 排序 — 新评论 or 新帖子, kept across launches.
     *
     * The two orders are two different feeds, cached separately, so this also decides which of them
     * a cold start paints. That is the point: the reader who switched to 新帖子 last night wants the
     * app to open on 新帖子, not to re-pick it every launch.
     *
     * [FeedSort.LAST_REPLY] is the default because it is what the site itself serves with no
     * `sortBy` parameter.
     */
    val feedSort: FeedSort = FeedSort.LAST_REPLY,
    /**
     * Whether 首页 carries the same 翻页栏 the thread and 管理记录 have.
     *
     * On by default: 首页 is read by page number in the browser, and the reader who arrives from there
     * expects to be able to say "page 40" rather than fling for it. Switching it off is for the reader
     * who only scrolls, to whom a control naming the page is answering a question they never ask.
     *
     * It does not change how the feed loads either way. Pages still append while scrolling; the bar
     * only adds a way to arrive somewhere, which is the same pairing the comment thread uses.
     */
    val homePageBar: Boolean = true,
    /** Whether the home feeds, including their board tabs, show pinned threads. Search is unaffected. */
    val showHomePinnedPosts: Boolean = true,
    /**
     * 识别剪贴板中的帖子 (Android): on coming back to the app, offer to open a thread whose link is
     * on the clipboard. On by default — the prompt is a snackbar that asks once per link and goes
     * away on its own, and the reader who copied a thread link elsewhere almost always wants it.
     */
    val clipboardPostPrompt: Boolean = true,
    /** Local mirror of the account's Remote 启用节日主题 switch. */
    val holidayTheme: Boolean = false,
    val skippedHolidays: Set<String> = emptySet(),
    val searchHistory: List<SearchHistoryEntry> = emptyList(),
    val searchHistoryLimit: Int = SettingsRepository.DEFAULT_SEARCH_HISTORY_LIMIT,
    val recentBoards: List<String> = emptyList(),
    /** Boards switched off the home feed. Empty — the default — hides nothing; see `setHomeBoardHidden`. */
    val hiddenHomeBoards: Set<String> = emptySet(),
    /**
     * The strip's arrangement, as edited by long-pressing it. Empty means "never customised": the
     * boards keep the order the API returned them in and none of them are parked.
     */
    val homeBoardOrder: List<String> = emptyList(),
    /** Boards parked at the tail of the strip. A subset of [homeBoardOrder]; see `setHomeBoardArrangement`. */
    val disabledHomeBoards: Set<String> = emptySet(),
    /*
     * The three formatting strips, as laid out through the wrench on the toolbar. Stored as
     * `EditorAction` names in the order they appear; empty means "never customised" and the surface
     * falls back to its own default set. Separate per surface on purpose — a topic wants a list and a
     * link where a reply wants a quote and an @, and one shared arrangement would have to drop one of
     * those from somebody's defaults to exist at all.
     */
    val postToolbarActions: List<String> = emptyList(),
    val replyToolbarActions: List<String> = emptyList(),
    val messageToolbarActions: List<String> = emptyList(),
    /*
     * App notification polling (board f4). Off by default: polling costs battery and needs the
     * POST_NOTIFICATIONS runtime permission, so it starts only when the user asks for it.
     */
    val notificationsEnabled: Boolean = false,
    val notificationPollMinutes: Int = SettingsRepository.DEFAULT_POLL_MINUTES,
    val notificationsWifiOnly: Boolean = false,
    /** Fixed 23:00–07:00 window (board f4): the worker still fetches, but posts nothing. */
    val notificationQuietHours: Boolean = true,
    /**
     * 互动, one switch for the one list the screen shows — see `NotificationTab`.
     *
     * It used to be two, one per site group, and the site files the same comment under both: a reply
     * that opens with `@name #7` raised a notification from each, for one thing to read. Splitting
     * the switch could not fix that; only one posted notification per comment can.
     */
    val notifyInteractions: Boolean = true,
    val notifyMessages: Boolean = true,
    /** New-mail polling is opt-in; it uses the shared notification schedule when enabled. */
    val notifyMail: Boolean = false,
    /** 提醒关键词: a new thread whose title holds one of them. Off-able without deleting the words. */
    val notifyKeywordAlerts: Boolean = true,
    /** 追踪新回复: new replies on a thread the reader chose to follow. */
    val notifyTrackedThreads: Boolean = true,
    /** 浏览历史保留条数; [SettingsRepository.READ_HISTORY_UNLIMITED] for 无上限. */
    val readHistoryLimit: Int = SettingsRepository.DEFAULT_READ_HISTORY_LIMIT,
    /**
     * 启动时检查更新. On by default: an APK installed from Releases has nothing else to tell its owner
     * that a fix shipped, and the check is one conditional request every six hours at most.
     *
     * Off means neither the launch check nor the reminder it raises — 关于 still checks when opened and
     * on the 检查更新 button, which is a check the user asked for by being on that screen.
     */
    val updateCheckOnLaunch: Boolean = true,
    /**
     * 接收 dev 版更新 — whether the update check also offers the `vX.Y.Z-dev.N` test builds.
     *
     * Off, and opt-in on purpose: a dev tag is cut to try one thing out, it carries no CHANGELOG
     * section, and nothing promises it works. `.github/workflows/release.yml` publishes those as
     * GitHub prereleases, which is what keeps them away from everyone who has not turned this on.
     *
     * Turning it off does not undo an install: a device already running 1.3.0-dev.2 stays on it and
     * simply hears nothing further until a stable release passes that number.
     */
    val updateDevChannel: Boolean = false,
    /**
     * Whether the 新手引导 has been shown and dismissed.
     *
     * The one field on this list nothing on 设置 writes: it is a record of something that happened,
     * not a preference. It rides here anyway because what reads it is the root composable, which
     * already collects this flow — a second store and a second `catch` for one boolean would be more
     * moving parts than the boolean is worth.
     *
     * False on an upgrade as well as on a fresh install, and deliberately: the readers who take 单手
     * 模式 for a bug and never find 站内链接 are on builds that shipped before this existed, so they
     * are the ones the guide is for. It is four screens with a 跳过 on every one, and it is shown
     * once.
     */
    val onboardingSeen: Boolean = false,
    /**
     * Whether the note in 通知's one-hand blank has been closed. A record like [onboardingSeen]:
     * 通知 is where the blank is most often taken for a layout bug, so it is where the note sits.
     */
    val oneHandTipDismissed: Boolean = false,
    /** Whether the 2027 New Year easter egg memorial palette has been unlocked. */
    val newYear2027ThemeUnlocked: Boolean = false,
    /** Whether the seasonal 2027 New Year greeting card on 我的 has been seen or dismissed. */
    val newYear2027GreetingSeen: Boolean = false,
) {
    /**
     * Whether 毛玻璃质感 is active for the chosen bottom-bar style. Switching to the classic docked
     * bar disables glass across the app without overwriting the stored [frostedGlass] preference,
     * so returning to [BottomBarStyle.FLOATING] restores it automatically.
     */
    val effectiveFrostedGlass: Boolean
        get() = frostedGlass && bottomBarStyle == BottomBarStyle.FLOATING
}

/**
 * How 设置 · 主题 decides light or dark. [SYSTEM] is the default, and the only automatic one: the
 * site's own 定时（日落）night mode used to live here as a fourth entry, and a value stored back then
 * reads as [SYSTEM] again, which is what that setting was asking for anyway.
 */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class BottomBarStyle { FLOATING, STANDARD }

enum class BottomBarPosition { LOW, MEDIUM, HIGH }

/**
 * How list-detail destinations open on a wide tablet/iPad screen.
 *
 * Stored by name on disk, so a constant may be added but never renamed. [SPLIT] stays the default
 * (side-by-side list and detail), and [SINGLE] pushes every destination full-window instead.
 */
enum class PadLayoutMode { SPLIT, SINGLE }

/**
 * Overall layout density for feed cards and thread floors.
 *
 * Stored by name on disk, so a constant may be added but never renamed. [STANDARD] stays the
 * default; [COMPACT] switches feed rows to two-line light cards and tightens floor spacing inside
 * threads without altering body text size or line height.
 */
enum class DisplayDensity { STANDARD, COMPACT }

/**
 * 滚动阻尼's levels. Stored by name on disk, so a constant may be added but never renamed.
 * [STANDARD] is Compose's own fling; [MODERATE] is the default.
 */
enum class ScrollDamping { STANDARD, MODERATE, STRONG }

/**
 * How a thread's replies are drawn — see `PostDetailScreen`.
 *
 * Stored by name on disk, so a constant may be added but never renamed. [ORIGINAL] is the thread
 * layout the upstream build used before this fork: an opening-post card, then flat floors with the
 * avatar beside the whole reply. [CARDS] stays the default.
 */
enum class PostReplyStyle { FLAT, CARDS, ORIGINAL }

/**
 * How replies quoting an earlier floor are organised in the thread view.
 *
 * Stored by name on disk, so constants may be added but never renamed. [GROUPED] embeds replies
 * under their root floor and hides the duplicate top-level rows in the loaded window; [TREE]
 * expands replies inline under their direct parent as a collapsible multi-level thread tree;
 * [INLINE] embeds the same preview pod while keeping every floor in its original linear position;
 * [OFF] restores the site's flat numbered floor stream.
 */
enum class NestedReplyMode { OFF, GROUPED, TREE, INLINE }

/** Stored by name. Only [PILL] requests the daily quota while browsing. */
enum class CommentRewardsDisplayMode { OFF, AFTER_REPLY, PILL }

/**
 * How the author's 等级 badge is coloured: [VIVID] fills it with its rank's gradient, [NATURAL]
 * leaves a faint tint behind and colours only the rank.
 */
enum class AccountBadgeStyle { VIVID, NATURAL }

/**
 * Where the seed comes from: one of the six presets, the system wallpaper (API 31+), or a colour the
 * reader dialled in themselves. All three end up in the same generator.
 *
 * One choice rather than a switch per source — they are alternatives, and two of them being on at
 * once would have no answer. Each remembers its own seed, so switching between them to compare is
 * free; see `setPresetSeed` for why that matters.
 *
 * The names on disk are `BRAND` and `SEED` for the first and last, from the build where the first
 * one meant a hand-tuned palette rather than a preset. `SettingsRepository.decodeColorSource` reads
 * those; renaming the constants without it would land every upgrading phone back on the default.
 */
enum class ColorSource { PRESET, WALLPAPER, CUSTOM }

/**
 * 色彩风格 — the five Material variants, in the order the chip row offers them.
 *
 * A thin mirror of `PlazaPaletteStyle`: `:designsys` cannot see this module, and the stored name has
 * to survive a rename on either side of that line.
 */
enum class PaletteStyle { SOFT, VIBRANT, EXPRESSIVE, NEUTRAL, MONOCHROME }

/**
 * 已读标记 — what a list does with a thread the reader has already opened.
 *
 * Stored by name on disk, so a constant may be added but never renamed.
 *
 * [BLOCK] and [UNREAD_BLOCK] are the same tint pointed at opposite halves of the list: one marks
 * what has been read, the other what has not. Both exist because readers disagree about which half
 * is the one worth looking at — a feed being scanned for something new is looking for the blank
 * cards, and a feed being re-read is looking for the marked ones — and the code behind them differs
 * by one boolean.
 *
 * [DIM] is the behaviour that shipped before this setting: the title alone, one tonal step quieter.
 * Kept rather than replaced because it is the only option that adds no colour to the page at all,
 * which is the whole point on a busy theme or on a panel that cannot show a tint.
 */
enum class ReadMarkStyle { BLOCK, UNREAD_BLOCK, DIM, OFF }

/**
 * One entry of 我的主题.
 *
 * The name is optional on the way in — j1 labels the field 名称（可选） — and an empty one is drawn
 * as the hex instead, so a chip is never blank.
 */
@Serializable
data class SavedTheme(
    val name: String,
    /** ARGB, and the identity of the entry: saving the same colour twice renames it. */
    val color: Int,
)

/**
 * How a benchmark report inside a post is drawn.
 *
 * [ADAPTED] is the default: the report is read apart by
 * [io.github.nodyssey.core.report.QualityReportParser] and drawn again as ordinary rows, because
 * eighty columns of terminal art across a phone puts the type near 7sp.
 *
 * [SOURCE] draws it the way it was posted — the same terminal ground and fit-to-width type the
 * full-screen 查看原始报告 uses, inline in the floor. The scripts are versioned and the card is an
 * interpretation, so a reader who does not trust the interpretation gets to switch it off for good
 * rather than tapping through to the original on every report.
 */
enum class ReportFormat { ADAPTED, SOURCE }

/** Stored by name in DataStore. Renaming an entry requires migrating the saved preference. */
enum class ReportTheme { FOLLOW_APP, LIGHT, DARK }

/**
 * The stored field stays a list even though the domain now holds one board.
 *
 * Records written by the multi-select build are already on disk; keeping the shape means they still
 * decode, taking their first board as the scope, rather than every user losing their history to a
 * silent parse failure.
 */
@Serializable
private data class StoredSearchHistory(
    val query: String,
    val target: String,
    val categorySlugs: List<String> = emptyList(),
    val sort: String = FeedSort.POST_TIME.name,
) {
    fun toDomain(): SearchHistoryEntry? {
        val resolvedTarget = runCatching { SearchTarget.valueOf(target) }.getOrNull() ?: return null
        val resolvedSort =
            when (sort) {
                // The retired labels for the same two `sortBy` values the site has always taken.
                "TIME" -> FeedSort.POST_TIME

                "RELEVANCE" -> FeedSort.LAST_REPLY

                else -> runCatching { FeedSort.valueOf(sort) }.getOrDefault(FeedSort.LAST_REPLY)
            }
        return SearchHistoryEntry(
            query = query.trim(),
            target = resolvedTarget,
            categorySlug = categorySlugs.sorted().firstOrNull()?.ifBlank { null },
            sort = resolvedSort,
        ).takeIf { it.query.isNotEmpty() }
    }
}

private fun SearchHistoryEntry.toStored() =
    StoredSearchHistory(
        query = query,
        target = target.name,
        categorySlugs = listOfNotNull(categorySlug),
        sort = sort.name,
    )
