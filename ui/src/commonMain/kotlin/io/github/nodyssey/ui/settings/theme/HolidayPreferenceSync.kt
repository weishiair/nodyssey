package io.github.nodyssey.ui.settings.theme

import io.github.nodyssey.data.account.AccountSettingsRepository
import io.github.nodyssey.data.session.AccountsState
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.HolidayWriteResult
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.ui.account.AccountMessage
import io.github.nodyssey.ui.account.toAccountMessage
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

internal sealed interface HolidaySyncResult {
    data object Synced : HolidaySyncResult

    data object Superseded : HolidaySyncResult

    data class Failed(val message: AccountMessage) : HolidaySyncResult
}

/**
 * Shared write path for all three 启用节日主题 switches (账号偏好, 主题图鉴, 首页节日胶囊).
 *
 * Updates the local mirror immediately (invalidating any older in-flight remote fetch), then
 * pushes the latest desired value through [SettingsRepository.updateHolidayTheme] so rapid
 * consecutive toggles are serialized and older failures never overwrite a newer outcome.
 */
internal suspend fun saveHolidayThemePreference(
    enabled: Boolean,
    signedIn: Boolean,
    settings: SettingsRepository,
    account: AccountSettingsRepository?,
    accountFingerprint: Int? = null,
): HolidaySyncResult {
    val pushRemote: (suspend (Boolean) -> Unit)? =
        if (signedIn && account != null) {
            { target -> account.setHolidayTheme(target) }
        } else {
            null
        }
    return when (
        val result = settings.updateHolidayTheme(
            enabled = enabled,
            accountFingerprint = accountFingerprint.takeIf { signedIn },
            pushRemote = pushRemote,
        )
    ) {
        HolidayWriteResult.Applied -> HolidaySyncResult.Synced
        HolidayWriteResult.Superseded -> HolidaySyncResult.Superseded
        is HolidayWriteResult.Failed -> HolidaySyncResult.Failed(result.cause.toAccountMessage())
    }
}

private data class HolidayAccountSyncTrigger(
    val signedIn: Boolean,
    val accountFingerprint: Int,
    val accountsReady: Boolean,
    val revision: Long,
    val navigationKey: String,
    val activeUid: Long?,
)

/**
 * Waits until [accountsState] finishes any account transition (and [AccountRequestGate.resume] has
 * run) before pulling the signed-in account's remote holiday preference.
 *
 * Observing [accountsState] alongside [sessionState] avoids firing a doomed request while
 * `AccountRepository.transition` has paused normal requests, and guarantees a fresh sync once the
 * transition publishes its post-resume state.
 */
internal suspend fun collectHolidayAccountSync(
    sessionState: Flow<SessionState>,
    accountsState: Flow<AccountsState?>,
    settings: SettingsRepository,
    fetchRemoteHolidayTheme: suspend () -> Boolean,
) {
    combine(sessionState, accountsState) { session, accounts ->
        HolidayAccountSyncTrigger(
            signedIn = session.isSignedIn,
            accountFingerprint = session.accountFingerprint,
            accountsReady = accounts?.let { it.ready && !it.busy && it.switchingUid == null } ?: true,
            revision = accounts?.revision ?: 0L,
            navigationKey = accounts?.navigationKey ?: "legacy",
            activeUid = accounts?.activeUid,
        )
    }
        .distinctUntilChanged()
        .collectLatest { trigger ->
            if (!trigger.accountsReady) return@collectLatest
            if (!trigger.signedIn) {
                settings.clearHolidayAccountSync()
                return@collectLatest
            }
            runCatchingExceptCancellation {
                settings.syncHolidayThemeForAccount(trigger.accountFingerprint) {
                    fetchRemoteHolidayTheme()
                }
            }
        }
}
