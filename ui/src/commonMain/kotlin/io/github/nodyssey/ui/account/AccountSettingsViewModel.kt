package io.github.nodyssey.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.account.AccountSettingsRepository
import io.github.nodyssey.data.session.AccountSignOut
import io.github.nodyssey.di.AppContainer
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State holder for 账号设置 (8g).
 *
 * The screen is a destination hub. Page-level summaries are static and only the blocked-user count is
 * a live value, so opening the hub does not prefetch data owned by its profile, security, contact, and
 * preference destinations.
 *
 * A failure to read the blocked-user count is not an error state. The row still navigates, because a
 * summary failure must not block access to the destination itself.
 */
class AccountSettingsViewModel(
    private val account: AccountSettingsRepository,
    private val accountSignOut: AccountSignOut,
) : ViewModel() {
    private val remote = MutableStateFlow(RemoteAccountState())
    private val signingOut = MutableStateFlow(false)
    private val signedOut = MutableStateFlow(false)
    private val signOutFailed = MutableStateFlow(false)
    private var loadJob: Job? = null
    private var signOutJob: Job? = null

    val uiState: StateFlow<AccountSettingsUiState> =
        combine(
            remote,
            signingOut,
            signedOut,
            signOutFailed,
        ) { site, isSigningOut, isSignedOut, failed ->
            AccountSettingsUiState(
                blockedCount = site.blockedCount,
                signingOut = isSigningOut,
                signedOut = isSignedOut,
                signOutFailed = failed,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = AccountSettingsUiState(),
        )

    init {
        refresh()
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                runCatchingExceptCancellation { account.blockedUsers() }
                    .onSuccess { blocked -> remote.update { it.copy(blockedCount = blocked.size) } }
            }
    }

    /**
     * Signs out, then reports it through [AccountSettingsUiState.signedOut].
     *
     * A flag rather than a completion callback, for the same reason as `HomeBoardsViewModel.save`: a
     * lambda captured across the suspend point would navigate a back stack that a configuration change
     * has already replaced, leaving the user on the account settings of an account nobody is in.
     */
    fun signOut() {
        if (signingOut.value || signedOut.value || signOutJob?.isActive == true) return
        signOutFailed.value = false
        signingOut.value = true
        signOutJob =
            viewModelScope.launch {
                // The one sign-out list, shared with 我的 — see [AccountSignOut] for what goes and in
                // which order.
                try {
                    runCatchingExceptCancellation { accountSignOut.signOut() }
                        .onSuccess { signedOut.value = true }
                        .onFailure { signOutFailed.value = true }
                } finally {
                    signingOut.value = false
                }
            }
    }

    fun dismissSignOutFailure() {
        signOutFailed.value = false
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    AccountSettingsViewModel(
                        account = container.accountSettingsRepository,
                        accountSignOut = container.accountSignOut,
                    )
                }
            }
    }
}

/** The only remote summary rendered by the destination hub. */
private data class RemoteAccountState(
    val blockedCount: Int? = null,
)

data class AccountSettingsUiState(
    val blockedCount: Int? = null,
    val signingOut: Boolean = false,
    /** Set once sign-out has committed; the screen pops itself on it. See `signOut`. */
    val signedOut: Boolean = false,
    val signOutFailed: Boolean = false,
)
