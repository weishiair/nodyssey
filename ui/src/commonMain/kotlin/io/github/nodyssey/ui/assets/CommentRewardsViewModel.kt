package io.github.nodyssey.ui.assets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.data.DailyQuota
import io.github.nodyssey.data.NODESEEK_ZONE
import io.github.nodyssey.data.session.SessionState
import io.github.nodyssey.data.settings.CommentRewardsDisplayMode
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.di.AppContainer
import io.github.plaza.core.AppClock
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal data class CommentRewardsState(
    val quota: DailyQuota?,
    val mode: CommentRewardsDisplayMode,
    val stale: Boolean = false,
    val expanded: Boolean = false,
    val keepAfterLimit: Boolean = false,
) {
    val showFloatingPill: Boolean
        get() = mode == CommentRewardsDisplayMode.PILL && (expanded || keepAfterLimit || !complete)

    val showTopToast: Boolean
        get() = mode == CommentRewardsDisplayMode.AFTER_REPLY && expanded && quota != null && !stale

    val complete: Boolean
        get() {
            val used = quota?.used ?: return false
            return used >= (quota.total ?: return false)
        }
}

/** One owner per signed-in navigation stack, including the separate controllers in the iOS shell. */
internal class CommentRewardsViewModel(
    private val session: StateFlow<SessionState>,
    private val clock: AppClock,
    settings: Flow<UserSettings>,
    private val readQuota: suspend () -> DailyQuota,
) : ViewModel() {
    private data class Owner(val account: Int, val day: LocalDate)

    private val _state = MutableStateFlow<CommentRewardsState?>(null)
    val state = _state.asStateFlow()

    // Wait for the stored preference before the first read, even on a signed-in cold start.
    private var mode = CommentRewardsDisplayMode.OFF
    private var keepAfterLimit = false
    private var owner: Owner? = null
    private var readers = 0
    private var needsRefresh = true
    private var request: Job? = null
    private var expandOnResult = false
    private var collapse: Job? = null
    private var midnight: Job? = null

    init {
        viewModelScope.launch {
            settings.map { it.commentRewardsDisplayMode to it.keepCommentRewardsAfterLimit }
                .distinctUntilChanged()
                .collect { (displayMode, keep) ->
                    val modeChanged = mode != displayMode
                    mode = displayMode
                    keepAfterLimit = keep
                    if (!modeChanged) _state.value = _state.value?.copy(keepAfterLimit = keep)
                    sync(modeChanged = modeChanged)
                }
        }
        viewModelScope.launch {
            session.map { if (it.isSignedIn) it.accountFingerprint else null }
                .distinctUntilChanged()
                .collect { sync() }
        }
    }

    fun enter() {
        readers++
        sync()
    }

    fun leave() {
        readers--
        if (readers == 0) {
            midnight?.cancel()
            midnight = null
        }
    }

    fun foreground() {
        needsRefresh = true
        sync()
    }

    fun published() = sync(published = true)

    fun tap() = sync(manual = true)

    private fun currentOwner(): Owner? {
        val account = session.value
        if (mode == CommentRewardsDisplayMode.OFF || !account.isSignedIn) return null
        val today = Instant.fromEpochMilliseconds(clock.nowMillis()).toLocalDateTime(NODESEEK_ZONE).date
        return Owner(account.accountFingerprint, today)
    }

    private fun sync(published: Boolean = false, manual: Boolean = false, modeChanged: Boolean = false) {
        val current = currentOwner()
        if (owner != current || modeChanged) {
            val cached = _state.value?.takeIf { owner == current }
            owner = current
            request?.cancel()
            collapse?.cancel()
            midnight?.cancel()
            midnight = null
            _state.value = cached?.copy(mode = mode, expanded = false, keepAfterLimit = keepAfterLimit)
            needsRefresh = true
        }
        if (current == null) return
        if (mode == CommentRewardsDisplayMode.AFTER_REPLY && !published) return
        if (mode == CommentRewardsDisplayMode.PILL && readers > 0 && midnight == null) {
            val tomorrow = (current.day + DatePeriod(days = 1)).atStartOfDayIn(NODESEEK_ZONE)
            midnight = viewModelScope.launch {
                delay((tomorrow.toEpochMilliseconds() - clock.nowMillis()).coerceAtLeast(1L))
                midnight = null
                sync()
            }
        }
        // A retained full pill still responds to taps, without polling or replaying the reward on replies.
        if (_state.value?.complete == true && !(manual && keepAfterLimit)) return
        if (!published && !manual && (readers == 0 || !needsRefresh)) return
        needsRefresh = false
        // Only a new publication invalidates an in-flight read: it may have started before the write.
        if (published) request?.cancel()
        if (request?.isActive == true) {
            if (manual) expandOnResult = true
            return
        }
        expandOnResult = published || manual
        request = viewModelScope.launch {
            val quota = runCatchingExceptCancellation { readQuota() }.getOrNull()?.takeIf { it.isKnown }
            if (!isActive || currentOwner() != current) return@launch
            if (mode == CommentRewardsDisplayMode.AFTER_REPLY && quota == null) return@launch
            val previous = _state.value
            val next = CommentRewardsState(quota ?: previous?.quota, mode, stale = quota == null, keepAfterLimit = keepAfterLimit)
            val showDetails = expandOnResult || (next.complete && previous?.quota != null)
            collapse?.cancel()
            _state.value = next.copy(expanded = showDetails)
            if (showDetails) {
                collapse = viewModelScope.launch {
                    delay(3_000)
                    _state.value = _state.value?.copy(expanded = false)
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer {
                CommentRewardsViewModel(
                    session = container.sessionRepository.state,
                    clock = container.clock,
                    settings = container.settingsRepository.settings,
                ) {
                    container.assetsRepository.commentQuota()
                }
            }
        }
    }
}
