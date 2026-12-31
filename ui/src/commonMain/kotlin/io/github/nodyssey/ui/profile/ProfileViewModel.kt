package io.github.nodyssey.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.LevelProgress
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AttendanceBoardEntry
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.AttendanceStatus
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.lottery.LotteryRepository
import io.github.nodyssey.data.mail.MailRepository
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.nodyssey.ui.settings.isNewYear2027GuestSeason
import io.github.nodyssey.ui.settings.isNewYear2027Season
import io.github.nodyssey.ui.settings.theme.localDate
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * State holder for "我的".
 *
 * It derives its state from [SessionRepository] rather than keeping a flag of its own, so signing out
 * from here and signing in through the WebView cannot disagree about which one happened last.
 */
/*
 * No `signOut` here any more. Board n1 replaced the menu this screen used to end with — 退出登录
 * included — with the grid, and the one button that signs out now lives on 账号设置, one tile away.
 * Two entry points into [AccountSignOut] was one more than the screen needed.
 */
class ProfileViewModel(
    private val session: SessionRepository,
    private val profileRepository: ProfileRepository,
    private val assetsRepository: AssetsRepository,
    lotteryRepository: LotteryRepository? = null,
    mailRepository: MailRepository? = null,
    private val settings: SettingsRepository? = null,
    private val clock: AppClock = AppClock.System,
    private val recoverSession: suspend () -> Boolean = { false },
) : ViewModel() {
    private var loadJob: Job? = null
    private var profileJob: Job? = null
    private var attendanceJob: Job? = null
    private var attendanceBoardJob: Job? = null
    private var signInJob: Job? = null
    private var attendanceCheckedUid: Long? = null
    private var signedInDate: LocalDate? = null
    private var latestSettings: UserSettings? = null
    private var currentDate: LocalDate = clock.localDate()
    private var lastSiteDate: LocalDate = currentSiteDate()
    private var newYear2027CelebratedThisSession = false
    private var recoveringFromGeneration: Int? = null
    private val _uiState =
        MutableStateFlow(
            ProfileUiState(
                isSignedIn = session.state.value.isSignedIn,
                isLoading = session.state.value.isSignedIn,
            ),
        )
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()
    val hasUnreadLotteryResults: StateFlow<Boolean> =
        (lotteryRepository?.entries ?: flowOf(emptyList()))
            .map { entries -> entries.any { it.outcome != null && !it.resultRead } }
            // A badge's local store being unavailable must not take down the profile screen.
            .catch { emit(false) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val hasUnreadMail: StateFlow<Boolean> =
        (
            mailRepository?.let { mail ->
                combine(mail.inboxUpdates, mail.readStates, mail.connection) { inbox, reads, connection ->
                    connection.connected && inbox != null && inbox.generation == connection.generation &&
                        inbox.page.messages.any { !(reads.values.takeIf { reads.generation == inbox.generation }?.get(it.id) ?: it.isRead) }
                }
            } ?: flowOf(false)
            ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    init {
        settings?.settings
            ?.onEach { prefs ->
                latestSettings = prefs
                refreshNewYear2027Banner(fromCheckIn = false)
            }?.launchIn(viewModelScope)
        assetsRepository
            .observeAttendanceStatus()
            .filterNotNull()
            .onEach(::applyAttendanceStatus)
            .launchIn(viewModelScope)
        session.state
            .distinctUntilChangedBy { it.generation }
            .onEach { value ->
                if (value.isSignedIn) {
                    val fromRecovery =
                        recoveringFromGeneration != null && value.generation != recoveringFromGeneration
                    if (fromRecovery) recoveringFromGeneration = null
                    observeAndRefresh(value.fingerprint, allowRecovery = !fromRecovery)
                } else {
                    recoveringFromGeneration = null
                    loadJob?.cancel()
                    profileJob?.cancel()
                    attendanceJob?.cancel()
                    attendanceBoardJob?.cancel()
                    signInJob?.cancel()
                    attendanceCheckedUid = null
                    signedInDate = null
                    _uiState.value = ProfileUiState()
                    refreshNewYear2027Banner(fromCheckIn = false)
                }
            }.launchIn(viewModelScope)
    }

    fun refresh() {
        if (!session.state.value.isSignedIn) return
        refresh(session.state.value.fingerprint)
    }

    /** Re-checks today's receipt and seasonal greeting date when the profile tab returns to foreground. */
    fun refreshAttendance() {
        val localDate = clock.localDate()
        val siteToday = currentSiteDate()
        val changed = currentDate != localDate || lastSiteDate != siteToday
        currentDate = localDate
        lastSiteDate = siteToday
        _uiState.value.uid?.let(::refreshAttendance)
        if (changed) refreshNewYear2027Banner(fromCheckIn = false)
    }

    /** Emits NodeSeek's calendar day (Asia/Shanghai) immediately and at each site midnight. */
    internal fun siteDates(): Flow<LocalDate> = siteDates(clock)

    /** Re-evaluates the guest seasonal greeting across device-local midnight changes. */
    fun onDateChanged(date: LocalDate) {
        val localChanged = currentDate != date
        currentDate = date
        if (localChanged) {
            refreshNewYear2027Banner(fromCheckIn = false)
        }
    }

    /** Refreshes attendance and signed-in greeting eligibility across Asia/Shanghai midnight. */
    fun onSiteDateChanged(siteDate: LocalDate) {
        val siteChanged = lastSiteDate != siteDate
        lastSiteDate = siteDate
        if (siteChanged) {
            _uiState.value.uid?.let(::refreshAttendance)
            refreshNewYear2027Banner(fromCheckIn = false)
        }
    }

    private fun observeAndRefresh(
        sessionFingerprint: Int,
        allowRecovery: Boolean = true,
    ) {
        loadJob?.cancel()
        profileJob?.cancel()
        attendanceJob?.cancel()
        attendanceBoardJob?.cancel()
        signInJob?.cancel()
        attendanceCheckedUid = null
        signedInDate = null
        _uiState.value = ProfileUiState(isSignedIn = true, isLoading = true)
        profileJob =
            profileRepository
                .observeProfile(sessionFingerprint)
                .filterNotNull()
                .onEach { profile ->
                    _uiState.update { current ->
                        profile.toUiState().copy(
                            isLoading = current.isLoading,
                            error = current.error,
                            isCheckingAttendance =
                            current.isCheckingAttendance.takeIf { current.uid == profile.uid } ?: false,
                            attendanceKnown =
                            current.attendanceKnown.takeIf { current.uid == profile.uid } ?: false,
                            hasSignedInToday =
                            current.hasSignedInToday.takeIf { current.uid == profile.uid } ?: false,
                            attendanceGain =
                            current.attendanceGain.takeIf { current.uid == profile.uid },
                            attendanceMessage =
                            current.attendanceMessage.takeIf { current.uid == profile.uid },
                            choosingAttendanceMode =
                            current.choosingAttendanceMode.takeIf { current.uid == profile.uid } ?: false,
                            isSigningIn = current.isSigningIn.takeIf { current.uid == profile.uid } ?: false,
                            attendanceFailure =
                            current.attendanceFailure.takeIf { current.uid == profile.uid },
                            boardOpen = current.boardOpen.takeIf { current.uid == profile.uid } ?: false,
                            isLoadingBoard =
                            current.isLoadingBoard.takeIf { current.uid == profile.uid } ?: false,
                            board = current.board.takeIf { current.uid == profile.uid }.orEmpty(),
                            boardError = current.boardError.takeIf { current.uid == profile.uid },
                            showNewYear2027Banner = current.showNewYear2027Banner,
                            newYear2027CelebrationKey = current.newYear2027CelebrationKey,
                        )
                    }
                    if (attendanceCheckedUid != profile.uid) refreshAttendance(profile.uid)
                    refreshNewYear2027Banner(fromCheckIn = false)
                }.launchIn(viewModelScope)
        refresh(sessionFingerprint, allowRecovery = allowRecovery)
    }

    private fun refresh(
        sessionFingerprint: Int,
        allowRecovery: Boolean = true,
    ) {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isSignedIn = true, isLoading = true, error = null) }
                loadProfile(sessionFingerprint, allowRecovery)
            }
    }

    private suspend fun loadProfile(
        sessionFingerprint: Int,
        allowRecovery: Boolean,
    ) {
        runCatchingExceptCancellation {
            profileRepository.refreshProfile(sessionFingerprint)
            // The write above is complete, but Room delivers invalidations asynchronously.
            // Read the same SSOT flow before clearing loading so an empty frame cannot appear.
            profileRepository.observeProfile(sessionFingerprint).filterNotNull().first()
        }.onSuccess { profile ->
            _uiState.update { current ->
                profile.toUiState().copy(
                    isCheckingAttendance = current.isCheckingAttendance,
                    attendanceKnown = current.attendanceKnown,
                    hasSignedInToday = current.hasSignedInToday,
                    attendanceGain = current.attendanceGain,
                    attendanceMessage = current.attendanceMessage,
                    choosingAttendanceMode = current.choosingAttendanceMode,
                    isSigningIn = current.isSigningIn,
                    attendanceFailure = current.attendanceFailure,
                    boardOpen = current.boardOpen,
                    isLoadingBoard = current.isLoadingBoard,
                    board = current.board,
                    boardError = current.boardError,
                    showNewYear2027Banner = current.showNewYear2027Banner,
                    newYear2027CelebrationKey = current.newYear2027CelebrationKey,
                )
            }
        }.onFailure { throwable ->
            val error = throwable.toSiteError()
            val authFailure =
                error == SiteError.LoginRequired || error == SiteError.SessionUnrecognised
            if (authFailure && allowRecovery && session.state.value.isSignedIn) {
                // Keep the existing cookies instead of signing out on a single anonymous response.
                // Try restoring the saved account snapshot and verify the profile once more first.
                val generationBefore = session.state.value.generation
                recoveringFromGeneration = generationBefore
                val recovered =
                    try {
                        runCatchingExceptCancellation { recoverSession() }.getOrDefault(false)
                    } finally {
                        if (session.state.value.generation == generationBefore) {
                            recoveringFromGeneration = null
                        }
                    }
                val currentSession = session.state.value
                if (currentSession.generation != generationBefore) {
                    // The `session.state` collector owns the single post-recovery refresh for the
                    // updated cookie fingerprint, with `allowRecovery = false`.
                    return
                }
                if (!currentSession.isSignedIn) return
                loadProfile(
                    sessionFingerprint = if (recovered) currentSession.fingerprint else sessionFingerprint,
                    allowRecovery = false,
                )
            } else {
                val displayError =
                    if (error == SiteError.LoginRequired && session.state.value.isSignedIn) {
                        SiteError.SessionUnrecognised
                    } else {
                        error
                    }
                _uiState.update {
                    it.copy(isLoading = false, error = displayError)
                }
            }
        }
    }

    private fun refreshAttendance(uid: Long) {
        attendanceJob?.cancel()
        attendanceCheckedUid = uid
        attendanceJob =
            viewModelScope.launch {
                _uiState.update { current ->
                    if (current.uid == uid) current.copy(isCheckingAttendance = true) else current
                }
                runCatchingExceptCancellation { assetsRepository.refreshAttendanceStatus(uid) }
                    .onSuccess(::applyAttendanceStatus)
                    .onFailure {
                        _uiState.update { current ->
                            if (current.uid == uid) current.copy(isCheckingAttendance = false) else current
                        }
                    }
            }
    }

    private fun applyAttendanceStatus(status: AttendanceStatus) {
        if (_uiState.value.uid == status.uid) {
            signedInDate = if (status.hasSignedIn) status.date else null
        }
        _uiState.update { current ->
            if (current.uid != status.uid) {
                current
            } else {
                current.copy(
                    isCheckingAttendance = false,
                    attendanceKnown = true,
                    hasSignedInToday = status.hasSignedIn,
                    attendanceGain = status.gain,
                )
            }
        }
        refreshNewYear2027Banner(fromCheckIn = false)
    }

    fun requestAttendance() {
        _uiState.update { it.copy(choosingAttendanceMode = true) }
    }

    fun dismissAttendanceChooser() {
        _uiState.update { it.copy(choosingAttendanceMode = false) }
    }

    /**
     * Signs in for the day without leaving 我的.
     *
     * The button used to push 账户与成长 with the chooser pre-opened, which turned one tap into a
     * screen the user then had to back out of — and, because the pushed key still asked for the
     * chooser, backing out reopened it. The sign-in itself is one request against a repository this
     * screen already holds, so it happens here and the shared [AttendanceStatus] keeps 账户与成长 in
     * agreement.
     */
    fun signInForToday(mode: AttendanceMode) {
        if (signInJob?.isActive == true) return
        signInJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isSigningIn = true, choosingAttendanceMode = false) }
                runCatchingExceptCancellation { assetsRepository.signInForToday(mode) }
                    .onSuccess { result ->
                        _uiState.update {
                            it.copy(
                                isSigningIn = false,
                                attendanceKnown = true,
                                hasSignedInToday = true,
                                attendanceGain = result.gain ?: it.attendanceGain,
                                attendanceMessage = result.message,
                            )
                        }
                        signedInDate = currentSiteDate()
                        refreshNewYear2027Banner(fromCheckIn = true)
                        // Chicken earned is chicken the header is showing, so the profile is re-read
                        // rather than patched locally.
                        refresh()
                    }.onFailure { throwable ->
                        _uiState.update {
                            it.copy(isSigningIn = false, attendanceFailure = throwable.toSiteError())
                        }
                    }
            }
    }

    /** Dismisses the one-time seasonal 2027 greeting card on 我的 and persists the dismissal. */
    fun dismissNewYear2027Banner() {
        _uiState.update { it.copy(showNewYear2027Banner = false, newYear2027CelebrationKey = 0) }
        val repo = settings ?: return
        viewModelScope.launch { repo.markNewYear2027GreetingSeen() }
    }

    /** Clears the one-shot celebration key after playback or tab disposal so returning never replays it. */
    fun consumeNewYear2027Celebration() {
        _uiState.update { current ->
            if (current.newYear2027CelebrationKey != 0) current.copy(newYear2027CelebrationKey = 0) else current
        }
    }

    private fun refreshNewYear2027Banner(fromCheckIn: Boolean) {
        val prefs = latestSettings ?: return
        if (prefs.newYear2027GreetingSeen || prefs.newYear2027ThemeUnlocked) {
            _uiState.update { current ->
                if (current.showNewYear2027Banner || current.newYear2027CelebrationKey != 0) {
                    current.copy(showNewYear2027Banner = false, newYear2027CelebrationKey = 0)
                } else {
                    current
                }
            }
            return
        }
        val today = currentDate
        val siteToday = currentSiteDate()
        val checkedInDate = signedInDate
        _uiState.update { current ->
            val eligible = if (current.isSignedIn) {
                isNewYear2027Season(siteToday) &&
                    checkedInDate != null &&
                    isNewYear2027Season(checkedInDate) &&
                    (fromCheckIn || current.hasSignedInToday)
            } else {
                isNewYear2027GuestSeason(today)
            }
            if (!eligible) {
                if (current.showNewYear2027Banner || current.newYear2027CelebrationKey != 0) {
                    current.copy(showNewYear2027Banner = false, newYear2027CelebrationKey = 0)
                } else {
                    current
                }
            } else {
                val shouldCelebrate = (fromCheckIn || !current.showNewYear2027Banner) && !newYear2027CelebratedThisSession
                if (shouldCelebrate) newYear2027CelebratedThisSession = true
                current.copy(
                    showNewYear2027Banner = true,
                    newYear2027CelebrationKey =
                    if (shouldCelebrate) current.newYear2027CelebrationKey + 1 else current.newYear2027CelebrationKey,
                )
            }
        }
    }

    internal fun currentSiteDate(): LocalDate = clock.siteDate()

    /** Clears the sign-in failure once its snackbar has been shown. */
    fun attendanceFailureShown() {
        _uiState.update { it.copy(attendanceFailure = null) }
    }

    fun openAttendanceBoard() {
        _uiState.update { it.copy(boardOpen = true) }
        if (_uiState.value.board.isEmpty()) loadAttendanceBoard()
    }

    fun dismissAttendanceBoard() {
        _uiState.update { it.copy(boardOpen = false) }
    }

    fun loadAttendanceBoard() {
        attendanceBoardJob?.cancel()
        attendanceBoardJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isLoadingBoard = true, boardError = null) }
                runCatchingExceptCancellation { assetsRepository.attendanceBoard() }
                    .onSuccess { entries ->
                        _uiState.update {
                            it.copy(
                                isLoadingBoard = false,
                                board = entries,
                            )
                        }
                    }.onFailure { throwable ->
                        _uiState.update {
                            it.copy(
                                isLoadingBoard = false,
                                boardError = throwable.toSiteError(),
                            )
                        }
                    }
            }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    ProfileViewModel(
                        session = container.sessionRepository,
                        profileRepository = container.profileRepository,
                        assetsRepository = container.assetsRepository,
                        lotteryRepository = container.lotteryRepository,
                        mailRepository = container.mailRepository,
                        settings = container.settingsRepository,
                        clock = container.clock,
                        recoverSession = { container.accountRepository?.restoreActiveSessionCookies() ?: false },
                    )
                }
            }
    }
}

private fun UserProfile.toUiState(): ProfileUiState {
    // Year and month travel as numbers and the screen owns the wording — the one label this used
    // to format here was the only user-visible copy a ViewModel in this module built by hand.
    val match = createdAt?.let(REGISTERED_YEAR_MONTH::find)
    val year = match?.groupValues?.get(1)?.toIntOrNull()
    val month = match?.groupValues?.get(2)?.toIntOrNull()
    val complete = year != null && month != null
    return ProfileUiState(
        isSignedIn = true,
        uid = uid,
        displayName = name,
        avatarUrl = avatarUrl,
        level = rank?.let { "Lv $it" },
        rank = rank,
        registeredYear = if (complete) year else null,
        registeredMonth = if (complete) month else null,
        chickenCount = chickenCount,
        starCount = starCount,
    )
}

data class ProfileUiState(
    val isSignedIn: Boolean = false,
    val isLoading: Boolean = false,
    val error: SiteError? = null,
    val uid: Long? = null,
    val displayName: String = "",
    val avatarUrl: String? = null,
    val level: String? = null,
    /** The number behind [level], which the level bar on the account card is drawn from. */
    val rank: Int? = null,
    /** Both set or both null: a year without its month is not worth half a label. */
    val registeredYear: Int? = null,
    val registeredMonth: Int? = null,
    val chickenCount: Int? = null,
    val starCount: Int? = null,
    val isCheckingAttendance: Boolean = false,
    /** Whether today's receipt has been read at least once; a re-check never un-answers it. */
    val attendanceKnown: Boolean = false,
    val hasSignedInToday: Boolean = false,
    val attendanceGain: Int? = null,
    /** The site's own sentence about today's sign-in, shown when it did not answer with a count. */
    val attendanceMessage: String? = null,
    /** True while the 随机 / 固定 5 个 chooser is on screen. */
    val choosingAttendanceMode: Boolean = false,
    val isSigningIn: Boolean = false,
    val attendanceFailure: SiteError? = null,
    val boardOpen: Boolean = false,
    val isLoadingBoard: Boolean = false,
    val board: List<AttendanceBoardEntry> = emptyList(),
    val boardError: SiteError? = null,
    val showNewYear2027Banner: Boolean = false,
    val newYear2027CelebrationKey: Int = 0,
) {
    val hasProfile: Boolean
        get() = uid != null && displayName.isNotBlank()

    /**
     * Whether the sign-in button has nothing to show yet.
     *
     * Only this may put the button into its spinner: a check running over an answer we already have
     * is a background refresh, and regressing 已签到 to 检查中… on every visit was the bug.
     */
    val isAttendanceUnknown: Boolean
        get() = isCheckingAttendance && !attendanceKnown

    /**
     * Where the chicken count sits in its level — the site's own span, see
     * [NodeSeekSite.levelChickenSpan], and the same one 账户与成长 draws.
     */
    val levelProgress: LevelProgress?
        get() = LevelProgress.of(chickenCount, rank?.let(NodeSeekSite::levelChickenSpan))
}

private val REGISTERED_YEAR_MONTH = Regex("""^(\d{4})-(\d{2})""")
private val NODESEEK_ZONE: TimeZone = TimeZone.of("Asia/Shanghai")

private fun AppClock.siteDate(): LocalDate =
    Instant.fromEpochMilliseconds(nowMillis())
        .toLocalDateTime(NODESEEK_ZONE)
        .date

internal fun siteDates(clock: AppClock): Flow<LocalDate> = flow {
    while (true) {
        val now = clock.nowMillis()
        val date = clock.siteDate()
        emit(date)
        val midnight = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(NODESEEK_ZONE)
        delay((midnight.toEpochMilliseconds() - now).coerceAtLeast(1L))
    }
}
