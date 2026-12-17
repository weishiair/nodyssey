package io.github.nodyssey.ui.account

import io.github.nodyssey.data.session.AccountSignOut
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountSettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `concurrent and repeated sign out requests only commit once`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        var signOutCalls = 0
        val viewModel =
            AccountSettingsViewModel(
                account = FakeAccountSettingsRepository(),
                accountSignOut = AccountSignOut {
                    signOutCalls++
                    gate.await()
                },
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.signOut()
        runCurrent()
        assertTrue(viewModel.uiState.value.signingOut)
        assertFalse(viewModel.uiState.value.signedOut)

        // Repeated calls while in flight are ignored.
        viewModel.signOut()
        runCurrent()
        assertEquals(1, signOutCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.signingOut)
        assertTrue(viewModel.uiState.value.signedOut)

        // A late call before navigation pops the route does not run sign-out a second time.
        viewModel.signOut()
        advanceUntilIdle()
        assertEquals(1, signOutCalls)
        collector.cancel()
    }

    @Test
    fun `a failed sign out reports failure and clears signingOut so the user can retry`() = runTest(dispatcher) {
        var attempts = 0
        val viewModel =
            AccountSettingsViewModel(
                account = FakeAccountSettingsRepository(),
                accountSignOut = AccountSignOut {
                    attempts++
                    if (attempts <= 2) throw IllegalStateException("storage failed")
                },
            )
        val collector = backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.signOut()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.signingOut)
        assertFalse(viewModel.uiState.value.signedOut)
        assertTrue(viewModel.uiState.value.signOutFailed)

        viewModel.dismissSignOutFailure()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.signOutFailed)

        viewModel.signOut()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.signingOut)
        assertFalse(viewModel.uiState.value.signedOut)
        assertTrue(viewModel.uiState.value.signOutFailed)

        viewModel.signOut()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.signingOut)
        assertTrue(viewModel.uiState.value.signedOut)
        assertFalse(viewModel.uiState.value.signOutFailed)
        assertEquals(3, attempts)
        collector.cancel()
    }
}
