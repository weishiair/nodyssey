package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.site_time_days
import io.github.nodyssey.ui.resources.site_time_hours
import io.github.nodyssey.ui.resources.site_time_just_now
import io.github.nodyssey.ui.resources.site_time_minutes
import io.github.nodyssey.ui.resources.site_time_months
import io.github.nodyssey.ui.resources.site_time_weeks
import io.github.nodyssey.ui.resources.site_time_years
import io.github.plaza.core.TimeFormat
import org.jetbrains.compose.resources.stringResource

/**
 * The site's relative stamp in the reader's language — `3h 27min ago` → `3 小时前`, the same wording
 * [TimeFormat.relative] gives the stamps the app dates itself. Anything that is not such a stamp is
 * shown as the site wrote it.
 */
@Composable
internal fun siteTimeLabel(text: String): String {
    val age = TimeFormat.siteAge(text) ?: return text
    return when (age.unit) {
        TimeFormat.AgeUnit.SECOND -> stringResource(Res.string.site_time_just_now)
        TimeFormat.AgeUnit.MINUTE -> stringResource(Res.string.site_time_minutes, age.amount)
        TimeFormat.AgeUnit.HOUR -> stringResource(Res.string.site_time_hours, age.amount)
        TimeFormat.AgeUnit.DAY -> stringResource(Res.string.site_time_days, age.amount)
        TimeFormat.AgeUnit.WEEK -> stringResource(Res.string.site_time_weeks, age.amount)
        TimeFormat.AgeUnit.MONTH -> stringResource(Res.string.site_time_months, age.amount)
        TimeFormat.AgeUnit.YEAR -> stringResource(Res.string.site_time_years, age.amount)
    }
}
