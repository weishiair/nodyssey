package io.github.nodyssey.ui.profile

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.AssetsRepository
import io.github.nodyssey.data.AttendanceBoardEntry
import io.github.nodyssey.data.AttendanceMode
import io.github.nodyssey.data.AttendanceResult
import io.github.nodyssey.data.AttendanceStatus
import io.github.nodyssey.data.GrowthSnapshot
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.testSettingsRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val cookies = FakeSessionCookieStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=test")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `mail badge follows optimistic reads and rollback and ignores a previous account snapshot`() = runTest(dispatcher) {
        val mail = io.github.nodyssey.ui.mail.FakeMailRepository()
        val viewModel = ProfileViewModel(
            session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, FakeSessionCookieStore())),
            profileRepository = FakeProfileRepository(),
            assetsRepository = FakeAssetsRepository(),
            mailRepository = mail,
        )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.hasUnreadMail.collect {} }
        val message = io.github.nodyssey.data.mail.MailMessage(21, 7)
        mail.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(
            1,
            7,
            io.github.nodyssey.data.mail.MailPage(listOf(message), null, 1),
        )
        runCurrent()
        assertEquals(true, viewModel.hasUnreadMail.value)

        val gate = CompletableDeferred<Unit>()
        mail.readAnswer = {
            gate.await()
            throw io.github.nodyssey.data.mail.MailException(io.github.nodyssey.data.mail.MailError.PERMISSION)
        }
        val read = backgroundScope.launch { runCatching { mail.markRead(1, message, true) } }
        runCurrent()
        assertFalse(viewModel.hasUnreadMail.value)
        gate.complete(Unit)
        read.join()
        runCurrent()
        assertEquals(true, viewModel.hasUnreadMail.value)
        mail.connect("synthetic")
        runCurrent()
        assertFalse(viewModel.hasUnreadMail.value)
        mail.inboxUpdates.value = io.github.nodyssey.data.mail.MailInboxSnapshot(
            2,
            7,
            io.github.nodyssey.data.mail.MailPage(listOf(message), null, 1),
        )
        runCurrent()
        assertEquals(true, viewModel.hasUnreadMail.value)
        mail.disconnect()
        runCurrent()
        assertFalse(viewModel.hasUnreadMail.value)
    }

    @Test
    fun `keeps a typed error when profile loading fails`() =
        runTest(dispatcher) {
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        error = SiteException(SiteError.Network),
                    ),
                    assetsRepository = FakeAssetsRepository(),
                )

            advanceUntilIdle()

            assertEquals(SiteError.Network, viewModel.uiState.value.error)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `restores saved cookies and loads the profile when the first request is unrecognised`() =
        runTest(dispatcher) {
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val expected =
                UserProfile(
                    uid = 31037,
                    name = "缭雾",
                    avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                )
            val profileRepository =
                FakeProfileRepository(
                    profile = expected,
                    refreshFailures = ArrayDeque(listOf(SiteException(SiteError.SessionUnrecognised))),
                )
            var recoverCalls = 0
            val viewModel =
                ProfileViewModel(
                    session = session,
                    profileRepository = profileRepository,
                    assetsRepository = FakeAssetsRepository(),
                    recoverSession = {
                        recoverCalls++
                        cookies.setCookie(NodeSeekSite.BASE_URL, "session=restored")
                        session.sync()
                        true
                    },
                )

            advanceUntilIdle()

            assertEquals(1, recoverCalls)
            assertEquals(2, profileRepository.refreshCount)
            assertTrue(session.state.value.isSignedIn)
            assertTrue(viewModel.uiState.value.hasProfile)
            assertEquals("缭雾", viewModel.uiState.value.displayName)
            assertNull(viewModel.uiState.value.error)
        }

    @Test
    fun `retries once without clearing cookies when recovery keeps the same session generation`() =
        runTest(dispatcher) {
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val expected =
                UserProfile(
                    uid = 31037,
                    name = "缭雾",
                    avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                )
            val profileRepository =
                FakeProfileRepository(
                    profile = expected,
                    refreshFailures = ArrayDeque(listOf(SiteException(SiteError.LoginRequired))),
                )
            var recoverCalls = 0
            val viewModel =
                ProfileViewModel(
                    session = session,
                    profileRepository = profileRepository,
                    assetsRepository = FakeAssetsRepository(),
                    recoverSession = {
                        recoverCalls++
                        false
                    },
                )

            advanceUntilIdle()

            assertEquals(1, recoverCalls)
            assertEquals(2, profileRepository.refreshCount)
            assertTrue(session.state.value.isSignedIn)
            assertTrue(viewModel.uiState.value.hasProfile)
            assertNull(viewModel.uiState.value.error)
        }

    @Test
    fun `keeps cookies and reports an unrecognised session when retry still fails with guest page`() =
        runTest(dispatcher) {
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val profileRepository =
                FakeProfileRepository(
                    error = SiteException(SiteError.LoginRequired),
                )
            var recoverCalls = 0
            val viewModel =
                ProfileViewModel(
                    session = session,
                    profileRepository = profileRepository,
                    assetsRepository = FakeAssetsRepository(),
                    recoverSession = {
                        recoverCalls++
                        false
                    },
                )

            advanceUntilIdle()

            assertEquals(1, recoverCalls)
            assertEquals(2, profileRepository.refreshCount)
            assertTrue(session.state.value.isSignedIn)
            assertTrue(viewModel.uiState.value.isSignedIn)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(SiteError.SessionUnrecognised, viewModel.uiState.value.error)
        }

    @Test
    fun `stops after one recovery retry when the restored session is still unrecognised`() =
        runTest(dispatcher) {
            val session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
            val profileRepository =
                FakeProfileRepository(
                    error = SiteException(SiteError.SessionUnrecognised),
                )
            var recoverCalls = 0
            val viewModel =
                ProfileViewModel(
                    session = session,
                    profileRepository = profileRepository,
                    assetsRepository = FakeAssetsRepository(),
                    recoverSession = {
                        recoverCalls++
                        cookies.setCookie(NodeSeekSite.BASE_URL, "session=restored-$recoverCalls")
                        session.sync()
                        true
                    },
                )

            advanceUntilIdle()

            assertEquals(1, recoverCalls)
            assertEquals(2, profileRepository.refreshCount)
            assertTrue(session.state.value.isSignedIn)
            assertTrue(viewModel.uiState.value.isSignedIn)
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(SiteError.SessionUnrecognised, viewModel.uiState.value.error)
        }

    @Test
    fun `shows the persisted profile while its refresh is still running`() =
        runTest(dispatcher) {
            val gate = CompletableDeferred<Unit>()
            val cached =
                UserProfile(
                    uid = 31037,
                    name = "缓存名字",
                    avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                    chickenCount = 292,
                )
            val fresh = cached.copy(name = "网络新名字", chickenCount = 305)
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        profile = fresh,
                        cachedProfile = cached,
                        refreshGate = gate,
                    ),
                    assetsRepository = FakeAssetsRepository(),
                )

            runCurrent()

            assertEquals("缓存名字", viewModel.uiState.value.displayName)
            assertEquals(292, viewModel.uiState.value.chickenCount)
            assertEquals(true, viewModel.uiState.value.hasProfile)

            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals("网络新名字", viewModel.uiState.value.displayName)
            assertEquals(305, viewModel.uiState.value.chickenCount)
            assertFalse(viewModel.uiState.value.isLoading)
        }

    @Test
    fun `keeps today's receipt on screen while a re-check runs`() =
        runTest(dispatcher) {
            val assets = FakeAssetsRepository(gain = 7)
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                )
            advanceUntilIdle()

            // What returning to the foreground does. The button must not fall back to 检查中… — the
            // answer it is already showing stays true until the ledger says otherwise.
            viewModel.refreshAttendance()
            runCurrent()

            assertFalse(viewModel.uiState.value.isAttendanceUnknown)
            assertEquals(true, viewModel.uiState.value.hasSignedInToday)
            assertEquals(7, viewModel.uiState.value.attendanceGain)

            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isAttendanceUnknown)
            assertEquals(7, viewModel.uiState.value.attendanceGain)
        }

    @Test
    fun `signs in for the day from the profile state without navigation`() =
        runTest(dispatcher) {
            val assets =
                FakeAssetsRepository(signInResult = AttendanceResult(gain = 6, message = "签到成功"))
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                )
            advanceUntilIdle()

            viewModel.requestAttendance()
            assertEquals(true, viewModel.uiState.value.choosingAttendanceMode)

            viewModel.signInForToday(AttendanceMode.FIXED_FIVE)
            advanceUntilIdle()

            assertEquals(AttendanceMode.FIXED_FIVE, assets.signedInMode)
            assertFalse(viewModel.uiState.value.choosingAttendanceMode)
            assertFalse(viewModel.uiState.value.isSigningIn)
            assertEquals(true, viewModel.uiState.value.hasSignedInToday)
            assertEquals(6, viewModel.uiState.value.attendanceGain)
            assertEquals("签到成功", viewModel.uiState.value.attendanceMessage)
        }

    @Test
    fun `first check-in in 2027 week shows seasonal banner once and persists dismissal`() =
        runTest(dispatcher) {
            val store = testSettingsRepository(backgroundScope)
            val siteZone = TimeZone.of("Asia/Shanghai")
            val jan1 = LocalDate(2027, 1, 1).atStartOfDayIn(siteZone).toEpochMilliseconds()
            val assets =
                FakeAssetsRepository(
                    signInResult = AttendanceResult(gain = 10, message = "签到成功"),
                    attendanceDate = LocalDate(2027, 1, 1),
                )
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                    settings = store,
                    clock = AppClock { jan1 },
                )
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showNewYear2027Banner)

            viewModel.signInForToday(AttendanceMode.RANDOM)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.showNewYear2027Banner)
            assertEquals(1, viewModel.uiState.value.newYear2027CelebrationKey)

            viewModel.consumeNewYear2027Celebration()
            assertEquals(0, viewModel.uiState.value.newYear2027CelebrationKey)

            viewModel.dismissNewYear2027Banner()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.showNewYear2027Banner)
            assertEquals(0, viewModel.uiState.value.newYear2027CelebrationKey)
            assertTrue(store.settings.first { it.newYear2027GreetingSeen }.newYear2027GreetingSeen)
        }

    @Test
    fun `guest profile banner follows local date across New Year midnight and window end`() =
        runTest(dispatcher) {
            val store = testSettingsRepository(backgroundScope)
            val zone = TimeZone.currentSystemDefault()
            val dec31 = LocalDate(2026, 12, 31)
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, FakeSessionCookieStore())),
                    profileRepository = FakeProfileRepository(),
                    assetsRepository = FakeAssetsRepository(),
                    settings = store,
                    clock = AppClock { dec31.atStartOfDayIn(zone).toEpochMilliseconds() },
                )
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.showNewYear2027Banner)

            viewModel.onDateChanged(LocalDate(2027, 1, 1))
            assertTrue(viewModel.uiState.value.showNewYear2027Banner)
            assertEquals(1, viewModel.uiState.value.newYear2027CelebrationKey)

            viewModel.consumeNewYear2027Celebration()
            assertEquals(0, viewModel.uiState.value.newYear2027CelebrationKey)

            viewModel.onDateChanged(LocalDate(2027, 1, 4))
            assertFalse(viewModel.uiState.value.showNewYear2027Banner)
        }

    @Test
    fun `signed-in user crossing midnight with Dec 31 check-in does not misfire 2027 banner until 2027 check-in`() =
        runTest(dispatcher) {
            val store = testSettingsRepository(backgroundScope)
            val siteZone = TimeZone.of("Asia/Shanghai")
            var nowMillis = LocalDate(2026, 12, 31).atStartOfDayIn(siteZone).toEpochMilliseconds()
            val assets =
                FakeAssetsRepository(
                    gain = 5,
                    signInResult = AttendanceResult(gain = 10, message = "签到成功"),
                    attendanceDate = LocalDate(2026, 12, 31),
                )
            val viewModel =
                ProfileViewModel(
                    session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies)),
                    profileRepository =
                    FakeProfileRepository(
                        UserProfile(
                            uid = 31037,
                            name = "缭雾",
                            avatarUrl = "https://www.nodeseek.com/avatar/31037.png",
                        ),
                    ),
                    assetsRepository = assets,
                    settings = store,
                    clock = AppClock { nowMillis },
                )
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.hasSignedInToday)
            assertFalse(viewModel.uiState.value.showNewYear2027Banner)

            // Crossing Asia/Shanghai midnight refreshes today's attendance receipt so the button
            // becomes actionable again, while never misfiring the 2027 greeting off Dec 31's receipt.
            nowMillis = LocalDate(2027, 1, 1).atStartOfDayIn(siteZone).toEpochMilliseconds()
            assets.attendanceDate = LocalDate(2027, 1, 1)
            assets.gain = null
            viewModel.onSiteDateChanged(LocalDate(2027, 1, 1))
            advanceUntilIdle()

            assertEquals(2, assets.refreshCount)
            assertFalse(viewModel.uiState.value.hasSignedInToday)
            assertFalse(viewModel.uiState.value.showNewYear2027Banner)
            assertEquals(0, viewModel.uiState.value.newYear2027CelebrationKey)

            // Completing an actual 2027 check-in via the chooser flow triggers the greeting once.
            viewModel.requestAttendance()
            assertTrue(viewModel.uiState.value.choosingAttendanceMode)
            viewModel.signInForToday(AttendanceMode.RANDOM)
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value.hasSignedInToday)
            assertTrue(viewModel.uiState.value.showNewYear2027Banner)
            assertEquals(1, viewModel.uiState.value.newYear2027CelebrationKey)
        }

    @Test
    fun `siteDates schedules refresh at Asia Shanghai midnight regardless of device timezone`() =
        runTest(dispatcher) {
            val siteZone = TimeZone.of("Asia/Shanghai")
            val siteMidnight = LocalDate(2027, 1, 1).atStartOfDayIn(siteZone).toEpochMilliseconds()
            // Start 1 ms before Asia/Shanghai midnight (e.g. 00:59:59.999 in Asia/Tokyo).
            val clock = AppClock { siteMidnight - 1 + testScheduler.currentTime }

            val emitted = siteDates(clock).take(2).toList()
            assertEquals(listOf(LocalDate(2026, 12, 31), LocalDate(2027, 1, 1)), emitted)
            assertEquals(siteMidnight, clock.nowMillis())
        }
}

private class FakeAssetsRepository(
    var gain: Int? = null,
    private val signInResult: AttendanceResult? = null,
    var attendanceDate: LocalDate = TODAY,
) : AssetsRepository {
    private val status = MutableStateFlow<AttendanceStatus?>(null)
    var refreshCount = 0
        private set
    var signedInMode: AttendanceMode? = null
        private set

    override fun observeAttendanceStatus(): StateFlow<AttendanceStatus?> = status

    override suspend fun growth(): GrowthSnapshot = error("Not used")

    override suspend fun commentQuota(): Nothing = error("Not used")

    override suspend fun refreshAttendanceStatus(uid: Long): AttendanceStatus {
        refreshCount++
        return AttendanceStatus(
            uid = uid,
            date = attendanceDate,
            hasSignedIn = gain != null,
            gain = gain,
        ).also { status.value = it }
    }

    override suspend fun signInForToday(mode: AttendanceMode): AttendanceResult {
        signedInMode = mode
        val result = requireNotNull(signInResult) { "Not used" }
        // The real repository publishes today's receipt as part of signing in, and 账户与成长 reads
        // the same flow — so does the screen under test.
        status.value = AttendanceStatus(uid = 31037, date = attendanceDate, hasSignedIn = true, gain = result.gain)
        return result
    }

    override suspend fun attendanceBoard(page: Int): List<AttendanceBoardEntry> = error("Not used")

    private companion object {
        val TODAY: LocalDate = LocalDate(2026, 8, 2)
    }
}

private class FakeProfileRepository(
    private val profile: UserProfile? = null,
    cachedProfile: UserProfile? = null,
    private val error: Throwable? = null,
    private val refreshFailures: ArrayDeque<Throwable> = ArrayDeque(),
    private val refreshGate: CompletableDeferred<Unit>? = null,
) : ProfileRepository {
    private val stored = MutableStateFlow(cachedProfile)
    var refreshCount = 0
        private set

    override fun observeProfile(sessionFingerprint: Int): Flow<UserProfile?> = stored

    override suspend fun refreshProfile(sessionFingerprint: Int) {
        refreshCount++
        refreshGate?.await()
        refreshFailures.removeFirstOrNull()?.let { throw it }
        error?.let { throw it }
        stored.value = requireNotNull(profile)
    }

    override suspend fun profile(refresh: Boolean): UserProfile {
        error?.let { throw it }
        return requireNotNull(profile)
    }

    override suspend fun profile(uid: Long): UserProfile = profile()
}
