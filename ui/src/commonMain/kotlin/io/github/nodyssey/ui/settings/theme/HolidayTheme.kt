package io.github.nodyssey.ui.settings.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.ui.account.AccountMessage
import io.github.plaza.core.AppClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal val LocalActiveHoliday = compositionLocalOf<Holiday?> { null }
internal val LocalHolidayDate = compositionLocalOf { AppClock.System.localDate() }

/**
 * Actions for toggling or pausing the holiday theme from ambient entry points (such as the home
 * header badge), without threading extra callbacks through unrelated routes.
 */
@Immutable
internal data class HolidayActions(
    val holidayThemeEnabled: Boolean = false,
    val einkMode: Boolean = false,
    val isSignedIn: Boolean = false,
    val skippedHolidays: Set<String> = emptySet(),
    val syncError: AccountMessage? = null,
    val onToggleHolidayTheme: (Boolean) -> Unit = {},
    val onRetryHolidaySync: () -> Unit = {},
    val onDismissSyncError: () -> Unit = {},
    val onHolidayPaused: (Boolean) -> Unit = {},
)

internal val LocalHolidayActions = compositionLocalOf { HolidayActions() }

internal fun AppClock.localDate(): LocalDate =
    Instant.fromEpochMilliseconds(nowMillis()).toLocalDateTime(TimeZone.currentSystemDefault()).date

internal val HolidayPeriod.occurrence: String get() = "${start.year}:${holiday.name}"

internal fun UserSettings.activeHoliday(date: LocalDate): Holiday? {
    if (!holidayTheme || einkMode) return null
    return holidayOn(date)?.takeUnless { it.occurrence in skippedHolidays }?.holiday
}

// Re-entering the foreground re-reads both the clock and the zone, even after a suspended midnight.
internal fun holidayDates(clock: AppClock) = flow {
    while (true) {
        val zone = TimeZone.currentSystemDefault()
        val now = clock.nowMillis()
        val date = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date
        emit(date)
        val midnight = date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(zone)
        delay(midnight.toEpochMilliseconds() - now)
    }
}

@Composable
internal fun rememberHolidayDate(clock: AppClock): LocalDate {
    val dates = remember(clock) { holidayDates(clock) }
    val today by dates.collectAsStateWithLifecycle(
        initialValue = remember(clock) { clock.localDate() },
        minActiveState = Lifecycle.State.RESUMED,
    )
    return today
}
