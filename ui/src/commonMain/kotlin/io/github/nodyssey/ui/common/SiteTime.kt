package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.history_section_yesterday
import io.github.nodyssey.ui.resources.site_time_date
import io.github.nodyssey.ui.resources.site_time_days
import io.github.nodyssey.ui.resources.site_time_full_date
import io.github.nodyssey.ui.resources.site_time_hours
import io.github.nodyssey.ui.resources.site_time_just_now
import io.github.nodyssey.ui.resources.site_time_minutes
import io.github.nodyssey.ui.resources.site_time_months
import io.github.nodyssey.ui.resources.site_time_weeks
import io.github.nodyssey.ui.resources.site_time_years
import io.github.plaza.core.TimeFormat
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun siteTimeLabel(text: String): String = TimeFormat.siteAge(text)?.let { ageLabel(it) } ?: text

@Composable
internal fun relativeTimeLabel(millis: Long, nowMillis: Long): String? =
    when (val stamp = TimeFormat.relative(millis, nowMillis)) {
        null -> null

        is TimeFormat.CalendarStamp -> {
            val year = stamp.year
            if (year == null) {
                stringResource(Res.string.site_time_date, stamp.month, stamp.day)
            } else {
                stringResource(Res.string.site_time_full_date, year, stamp.month, stamp.day)
            }
        }

        is TimeFormat.Age -> {
            if (stamp.unit == TimeFormat.AgeUnit.DAY && stamp.amount == 1) {
                stringResource(Res.string.history_section_yesterday)
            } else {
                ageLabel(stamp)
            }
        }
    }

@Composable
private fun ageLabel(age: TimeFormat.Age): String =
    when (age.unit) {
        TimeFormat.AgeUnit.SECOND -> stringResource(Res.string.site_time_just_now)
        TimeFormat.AgeUnit.MINUTE -> stringResource(Res.string.site_time_minutes, age.amount)
        TimeFormat.AgeUnit.HOUR -> stringResource(Res.string.site_time_hours, age.amount)
        TimeFormat.AgeUnit.DAY -> stringResource(Res.string.site_time_days, age.amount)
        TimeFormat.AgeUnit.WEEK -> stringResource(Res.string.site_time_weeks, age.amount)
        TimeFormat.AgeUnit.MONTH -> stringResource(Res.string.site_time_months, age.amount)
        TimeFormat.AgeUnit.YEAR -> stringResource(Res.string.site_time_years, age.amount)
    }
