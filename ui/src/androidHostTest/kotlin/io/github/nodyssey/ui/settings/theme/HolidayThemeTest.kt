package io.github.nodyssey.ui.settings.theme

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.session.AccountRequestGate
import io.github.nodyssey.data.session.AccountsState
import io.github.nodyssey.data.session.SessionRepository
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.ColorSource
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.data.testSettingsRepository
import io.github.nodyssey.ui.account.AccountMessage
import io.github.nodyssey.ui.account.FakeAccountSettingsRepository
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.SessionCookieStore
import io.github.plaza.core.net.SessionCookies
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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

@OptIn(ExperimentalCoroutinesApi::class)
class HolidayThemeTest {
    private val dispatcher = StandardTestDispatcher()
    private val zone = TimeZone.currentSystemDefault()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `an open screen enters and leaves Christmas at local midnight`() = runTest(dispatcher) {
        val midnight = LocalDate(2026, 12, 24).atStartOfDayIn(zone).toEpochMilliseconds()
        val clock = AppClock { midnight - 1 + testScheduler.currentTime }
        val settings = UserSettings(holidayTheme = true, presetId = "miku")
        val dates = holidayDates(clock).take(5).map { settings.activeHoliday(it) }.toList()
        assertEquals(listOf(null, Holiday.CHRISTMAS, Holiday.CHRISTMAS, Holiday.CHRISTMAS, null), dates)
        assertEquals(LocalDate(2026, 12, 27).atStartOfDayIn(zone).toEpochMilliseconds(), clock.nowMillis())
    }

    @Test
    fun `the account switch and e-ink both take precedence on a holiday`() {
        val day = LocalDate(2026, 12, 25)
        val settings = UserSettings(holidayTheme = true)
        assertEquals(Holiday.CHRISTMAS, settings.activeHoliday(day))
        assertNull(settings.copy(einkMode = true).activeHoliday(day))
        assertNull(settings.copy(holidayTheme = false).activeHoliday(day))
    }

    @Test
    fun `a manual colour survives account sync and skips only this Christmas`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        store.setHolidayTheme(true)
        val day = LocalDate(2026, 12, 25)
        val clock = AppClock { day.atStartOfDayIn(zone).toEpochMilliseconds() }
        val vm = ThemeSettingsViewModel(store, clock)
        vm.selectCustomSeed(0xFF245568.toInt())
        store.settings.first { it.skippedHolidays.isNotEmpty() }
        store.setHolidayTheme(true)
        val settings = store.settings.first()
        assertNull(settings.activeHoliday(LocalDate(2026, 12, 26)))
        assertEquals(ColorSource.CUSTOM, settings.colorSource)
        assertEquals(0xFF245568.toInt(), settings.seedColor)
        assertEquals(Holiday.NEW_YEAR, settings.activeHoliday(LocalDate(2027, 1, 1)))
        assertEquals(Holiday.CHRISTMAS, settings.activeHoliday(LocalDate(2027, 12, 25)))
        vm.setHolidayPaused(false)
        assertEquals(Holiday.CHRISTMAS, store.settings.first { it.skippedHolidays.isEmpty() }.activeHoliday(day))
    }

    @Test
    fun `ending Mid-Autumn early does not bring back a skipped National Day week`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        store.setHolidayTheme(true)
        var day = LocalDate(2028, 10, 2)
        val vm = ThemeSettingsViewModel(store, AppClock { day.atStartOfDayIn(zone).toEpochMilliseconds() })
        vm.setHolidayPaused(true)
        day = LocalDate(2028, 10, 3)
        assertEquals(Holiday.MID_AUTUMN, store.settings.first { it.skippedHolidays.isNotEmpty() }.activeHoliday(day))
        vm.setHolidayPaused(true)
        val settings = store.settings.first { it.activeHoliday(day) == null }
        assertNull(settings.activeHoliday(LocalDate(2028, 10, 4)))
    }

    @Test
    fun `toggling holiday theme off clears skipped holidays and restores on next enable`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        store.setHolidayTheme(true)
        val day = LocalDate(2026, 12, 25)
        val vm = ThemeSettingsViewModel(store, AppClock { day.atStartOfDayIn(zone).toEpochMilliseconds() })
        vm.setHolidayPaused(true)
        store.settings.first { it.skippedHolidays.isNotEmpty() }
        vm.setHolidayTheme(false)
        store.settings.first { !it.holidayTheme && it.skippedHolidays.isEmpty() }
        vm.setHolidayTheme(true)
        assertEquals(Holiday.CHRISTMAS, store.settings.first { it.holidayTheme }.activeHoliday(day))
    }

    @Test
    fun `remote sync failure surfaces an error without discarding the local toggle, and retry clears it`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val fakeAccount = FakeAccountSettingsRepository(failWith = { SiteException(SiteError.Network) })
        val vm = ThemeSettingsViewModel(store, AppClock.System, account = fakeAccount)

        vm.setHolidayTheme(true)
        advanceUntilIdle()

        assertTrue(store.settings.first().holidayTheme)
        assertEquals(AccountMessage.Failure(SiteError.Network), vm.uiState.first { it.holidaySyncError != null }.holidaySyncError)
        assertEquals(listOf("setHolidayTheme"), fakeAccount.calls)

        fakeAccount.failWith = null
        vm.retryHolidaySync()
        advanceUntilIdle()

        assertNull(vm.uiState.first { it.holidaySyncError == null }.holidaySyncError)
        assertEquals(listOf("setHolidayTheme", "setHolidayTheme"), fakeAccount.calls)
    }

    @Test
    fun `signed-out toggle updates locally without firing a failing remote call`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val fakeAccount = FakeAccountSettingsRepository.failing()
        val guestSession = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, EmptyCookieStore))
        val vm = ThemeSettingsViewModel(store, AppClock.System, account = fakeAccount, session = guestSession)

        vm.setHolidayTheme(true)
        advanceUntilIdle()

        assertTrue(store.settings.first().holidayTheme)
        assertNull(vm.uiState.value.holidaySyncError)
        assertEquals(emptyList<String>(), fakeAccount.calls)
    }

    @Test
    fun `once-per-account remote sync pulls on sign-in, deduplicates same account, and re-syncs after reset`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        var fetches = 0

        store.syncHolidayThemeForAccount(accountFingerprint = 101) {
            fetches += 1
            true
        }
        store.syncHolidayThemeForAccount(accountFingerprint = 101) {
            fetches += 1
            false
        }
        assertEquals(1, fetches)
        assertTrue(store.settings.first().holidayTheme)

        // Switching to a different account fetches once for that new account.
        store.syncHolidayThemeForAccount(accountFingerprint = 202) {
            fetches += 1
            false
        }
        assertEquals(2, fetches)
        assertFalse(store.settings.first().holidayTheme)

        // Signing out clears the gate so signing back into account 101 syncs again.
        store.clearHolidayAccountSync()
        store.syncHolidayThemeForAccount(accountFingerprint = 101) {
            fetches += 1
            true
        }
        assertEquals(3, fetches)
        assertTrue(store.settings.first().holidayTheme)
    }

    @Test
    fun `stale startup remote fetch does not overwrite a newer manual user toggle`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val fakeAccount = FakeAccountSettingsRepository()
        val vm = ThemeSettingsViewModel(store, AppClock.System, account = fakeAccount)
        val startupFetchStarted = CompletableDeferred<Unit>()
        val startupFetchResult = CompletableDeferred<Boolean>()

        val startupJob = launch {
            store.syncHolidayThemeForAccount(accountFingerprint = 101) {
                startupFetchStarted.complete(Unit)
                startupFetchResult.await()
            }
        }
        startupFetchStarted.await()

        // User turns holiday theme ON while the slow startup read is still in flight.
        vm.setHolidayTheme(true)
        advanceUntilIdle()
        assertTrue(store.settings.first().holidayTheme)

        // Slow startup read finishes with the stale server value (false); it must be discarded.
        startupFetchResult.complete(false)
        startupJob.join()
        advanceUntilIdle()

        assertTrue(store.settings.first().holidayTheme)
    }

    @Test
    fun `rapid consecutive toggles coalesce obsolete writes and ignore superseded failures`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val firstPushStarted = CompletableDeferred<Unit>()
        val releaseFirstPush = CompletableDeferred<Unit>()
        val secondPushDone = CompletableDeferred<Unit>()
        val pushedValues = mutableListOf<Boolean>()
        val fakeAccount = FakeAccountSettingsRepository().apply {
            onSetHolidayTheme = { target ->
                pushedValues += target
                if (pushedValues.size == 1) {
                    firstPushStarted.complete(Unit)
                    releaseFirstPush.await()
                    throw SiteException(SiteError.Network)
                } else {
                    secondPushDone.complete(Unit)
                }
            }
        }
        val vm = ThemeSettingsViewModel(store, AppClock.System, account = fakeAccount)
        val collector = backgroundScope.launch { vm.uiState.collect {} }

        // Toggle 1 (ON) starts on the network and will fail slowly.
        vm.setHolidayTheme(true)
        withTimeout(5_000) { firstPushStarted.await() }

        // While toggle 1 is still in flight, user taps OFF then ON rapidly.
        // DataStore edits run on real IO outside TestCoroutineScheduler, so await each local write.
        vm.setHolidayTheme(false)
        withTimeout(5_000) { store.settings.first { !it.holidayTheme } }
        vm.setHolidayTheme(true)
        withTimeout(5_000) { store.settings.first { it.holidayTheme } }

        // Release toggle 1 (fails) -> toggle 2 (OFF) is coalesced and skipped -> toggle 3 (ON) succeeds.
        releaseFirstPush.complete(Unit)
        withTimeout(5_000) { secondPushDone.await() }
        advanceUntilIdle()

        assertEquals(listOf(true, true), pushedValues)
        assertTrue(store.settings.first().holidayTheme)
        assertNull(vm.uiState.value.holidaySyncError)
        collector.cancel()
    }

    @Test
    fun `account switch waits for AccountRequestGate resume before pulling remote holiday theme`() = runTest(dispatcher) {
        val store = testSettingsRepository(backgroundScope)
        val gate = AccountRequestGate()
        val sessionFlow = MutableStateFlow(
            SessionState(isSignedIn = true, fingerprint = 101, accountFingerprint = 101, hasClearance = true),
        )
        val accountsFlow = MutableStateFlow<AccountsState?>(
            AccountsState(ready = true, activeUid = 1L, busy = false, revision = 0L, navigationKey = "a"),
        )
        val remoteByAccount = mapOf(101 to false, 202 to true)
        var fetchCount = 0
        var blockedDuringPause = 0
        val accountASynced = CompletableDeferred<Unit>()
        val accountBSynced = CompletableDeferred<Unit>()

        val syncJob = backgroundScope.launch {
            collectHolidayAccountSync(
                sessionState = sessionFlow,
                accountsState = accountsFlow,
                settings = store,
                fetchRemoteHolidayTheme = {
                    if (gate.isPaused) blockedDuringPause += 1
                    gate.run {
                        fetchCount += 1
                        val fp = sessionFlow.value.accountFingerprint
                        val result = remoteByAccount.getValue(fp)
                        if (fp == 101) accountASynced.complete(Unit)
                        if (fp == 202) accountBSynced.complete(Unit)
                        result
                    }
                },
            )
        }
        withTimeout(5_000) { accountASynced.await() }
        advanceUntilIdle()
        assertEquals(1, fetchCount)
        assertFalse(store.settings.first().holidayTheme)

        // Exact AccountRepository.transition sequence:
        // 1. Mark busy & pause normal network requests.
        accountsFlow.value = accountsFlow.value!!.copy(busy = true, switchingUid = 2L)
        gate.pause()
        advanceUntilIdle()

        // 2. Clear local holiday preferences & publish Account B's session while gate is still paused.
        store.setHolidayTheme(false)
        store.clearHolidayAccountSync()
        sessionFlow.value = SessionState(
            isSignedIn = true,
            fingerprint = 202,
            accountFingerprint = 202,
            hasClearance = true,
            generation = 1,
        )
        advanceUntilIdle()

        // Nothing may run while the gate is paused.
        assertEquals(0, blockedDuringPause)
        assertEquals(1, fetchCount)

        // 3. Account transition finishes: resume gate, then publish post-transition state.
        gate.resume()
        accountsFlow.value = accountsFlow.value!!.copy(
            activeUid = 2L,
            busy = false,
            switchingUid = null,
            revision = 1L,
            navigationKey = "b",
        )
        withTimeout(5_000) { accountBSynced.await() }
        withTimeout(5_000) { store.settings.first { it.holidayTheme } }
        advanceUntilIdle()

        assertEquals(0, blockedDuringPause)
        assertEquals(2, fetchCount)
        assertTrue(store.settings.first().holidayTheme)
        syncJob.cancel()
    }

    @Test
    fun `cancelling a queued second toggle while waiting on the write lock does not block future remote sync`() =
        runTest(dispatcher) {
            val store = testSettingsRepository(backgroundScope)
            val firstPushStarted = CompletableDeferred<Unit>()
            val releaseFirstPush = CompletableDeferred<Unit>()

            // Toggle 1 (ON) enters the write lock and suspends on the network.
            val firstWrite = launch {
                store.updateHolidayTheme(enabled = true) {
                    firstPushStarted.complete(Unit)
                    releaseFirstPush.await()
                }
            }
            withTimeout(5_000) { firstPushStarted.await() }

            // Toggle 2 (OFF) commits locally and queues on holidayWriteMutex waiting for toggle 1.
            val secondWrite = launch {
                store.updateHolidayTheme(enabled = false) {
                    error("second write should be cancelled while waiting for the write lock")
                }
            }
            withTimeout(5_000) { store.settings.first { !it.holidayTheme } }
            advanceUntilIdle()
            assertEquals(-1L, store.captureHolidaySyncToken())

            // Leaving the screen cancels both coroutines while toggle 2 is still waiting on holidayWriteMutex.
            secondWrite.cancel()
            firstWrite.cancel()
            secondWrite.join()
            firstWrite.join()

            // pendingHolidayWrite must have been cleared so future remote syncs succeed cleanly.
            val token = store.captureHolidaySyncToken()
            assertTrue("Expected a valid sync token after queued cancellation, got $token", token >= 0L)
            assertTrue(store.applyRemoteHolidayTheme(enabled = true, token = token, accountFingerprint = 303))
            assertTrue(store.settings.first().holidayTheme)

            var syncedFetches = 0
            store.syncHolidayThemeForAccount(accountFingerprint = 404) {
                syncedFetches += 1
                false
            }
            assertEquals(1, syncedFetches)
            assertFalse(store.settings.first().holidayTheme)
        }
}

private object EmptyCookieStore : SessionCookieStore {
    override fun cookieHeader(url: String): String? = null

    override fun setCookie(url: String, cookie: String) = Unit

    override suspend fun removeAll() = Unit

    override fun flush() = Unit
}
