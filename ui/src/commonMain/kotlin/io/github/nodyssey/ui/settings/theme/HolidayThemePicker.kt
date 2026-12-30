package io.github.nodyssey.ui.settings.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.ui.account.AccountMessage
import io.github.nodyssey.ui.account.accountMessageText
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.rememberReducedMotionEnabled
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.holiday_active
import io.github.nodyssey.ui.resources.holiday_active_short
import io.github.nodyssey.ui.resources.holiday_christmas
import io.github.nodyssey.ui.resources.holiday_dragon_boat
import io.github.nodyssey.ui.resources.holiday_greeting_christmas
import io.github.nodyssey.ui.resources.holiday_greeting_dragon_boat
import io.github.nodyssey.ui.resources.holiday_greeting_halloween
import io.github.nodyssey.ui.resources.holiday_greeting_lantern
import io.github.nodyssey.ui.resources.holiday_greeting_mid_autumn
import io.github.nodyssey.ui.resources.holiday_greeting_national_day
import io.github.nodyssey.ui.resources.holiday_greeting_new_year
import io.github.nodyssey.ui.resources.holiday_greeting_qixi
import io.github.nodyssey.ui.resources.holiday_greeting_spring_festival
import io.github.nodyssey.ui.resources.holiday_greeting_valentine
import io.github.nodyssey.ui.resources.holiday_halloween
import io.github.nodyssey.ui.resources.holiday_lantern
import io.github.nodyssey.ui.resources.holiday_live_badge
import io.github.nodyssey.ui.resources.holiday_manage
import io.github.nodyssey.ui.resources.holiday_mid_autumn
import io.github.nodyssey.ui.resources.holiday_national_day
import io.github.nodyssey.ui.resources.holiday_new_year
import io.github.nodyssey.ui.resources.holiday_next
import io.github.nodyssey.ui.resources.holiday_next_badge
import io.github.nodyssey.ui.resources.holiday_off
import io.github.nodyssey.ui.resources.holiday_palette_christmas
import io.github.nodyssey.ui.resources.holiday_palette_dragon_boat
import io.github.nodyssey.ui.resources.holiday_palette_halloween
import io.github.nodyssey.ui.resources.holiday_palette_lantern
import io.github.nodyssey.ui.resources.holiday_palette_mid_autumn
import io.github.nodyssey.ui.resources.holiday_palette_national_day
import io.github.nodyssey.ui.resources.holiday_palette_new_year
import io.github.nodyssey.ui.resources.holiday_palette_qixi
import io.github.nodyssey.ui.resources.holiday_palette_spring_festival
import io.github.nodyssey.ui.resources.holiday_palette_valentine
import io.github.nodyssey.ui.resources.holiday_paused
import io.github.nodyssey.ui.resources.holiday_qixi
import io.github.nodyssey.ui.resources.holiday_resume
import io.github.nodyssey.ui.resources.holiday_skip
import io.github.nodyssey.ui.resources.holiday_spring_festival
import io.github.nodyssey.ui.resources.holiday_sync_failed
import io.github.nodyssey.ui.resources.holiday_tap_emblem_hint
import io.github.nodyssey.ui.resources.holiday_themes
import io.github.nodyssey.ui.resources.holiday_toggle_hint
import io.github.nodyssey.ui.resources.holiday_toggle_hint_guest
import io.github.nodyssey.ui.resources.holiday_toggle_title
import io.github.nodyssey.ui.resources.holiday_valentine
import io.github.nodyssey.ui.resources.settings_theme_dark
import io.github.nodyssey.ui.resources.settings_theme_eink_hint
import io.github.nodyssey.ui.resources.settings_theme_light
import io.github.nodyssey.ui.resources.site_time_date
import io.github.nodyssey.ui.settings.SettingsGroup
import io.github.plaza.designsys.component.GroupedListItemSwitch
import io.github.plaza.designsys.component.GroupedRow
import io.github.plaza.designsys.component.LayerCardShape
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.TonalTagShape
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaTheme
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.cardOutlineStroke
import io.github.plaza.designsys.theme.cardShadow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val Holiday.label: StringResource
    get() = when (this) {
        Holiday.NEW_YEAR -> Res.string.holiday_new_year
        Holiday.SPRING_FESTIVAL -> Res.string.holiday_spring_festival
        Holiday.LANTERN -> Res.string.holiday_lantern
        Holiday.VALENTINE -> Res.string.holiday_valentine
        Holiday.DRAGON_BOAT -> Res.string.holiday_dragon_boat
        Holiday.QIXI -> Res.string.holiday_qixi
        Holiday.MID_AUTUMN -> Res.string.holiday_mid_autumn
        Holiday.NATIONAL_DAY -> Res.string.holiday_national_day
        Holiday.HALLOWEEN -> Res.string.holiday_halloween
        Holiday.CHRISTMAS -> Res.string.holiday_christmas
    }

internal val Holiday.paletteSummary: StringResource
    get() = when (this) {
        Holiday.NEW_YEAR -> Res.string.holiday_palette_new_year
        Holiday.SPRING_FESTIVAL -> Res.string.holiday_palette_spring_festival
        Holiday.LANTERN -> Res.string.holiday_palette_lantern
        Holiday.VALENTINE -> Res.string.holiday_palette_valentine
        Holiday.DRAGON_BOAT -> Res.string.holiday_palette_dragon_boat
        Holiday.QIXI -> Res.string.holiday_palette_qixi
        Holiday.MID_AUTUMN -> Res.string.holiday_palette_mid_autumn
        Holiday.NATIONAL_DAY -> Res.string.holiday_palette_national_day
        Holiday.HALLOWEEN -> Res.string.holiday_palette_halloween
        Holiday.CHRISTMAS -> Res.string.holiday_palette_christmas
    }

internal val Holiday.greeting: StringResource
    get() = when (this) {
        Holiday.NEW_YEAR -> Res.string.holiday_greeting_new_year
        Holiday.SPRING_FESTIVAL -> Res.string.holiday_greeting_spring_festival
        Holiday.LANTERN -> Res.string.holiday_greeting_lantern
        Holiday.VALENTINE -> Res.string.holiday_greeting_valentine
        Holiday.DRAGON_BOAT -> Res.string.holiday_greeting_dragon_boat
        Holiday.QIXI -> Res.string.holiday_greeting_qixi
        Holiday.MID_AUTUMN -> Res.string.holiday_greeting_mid_autumn
        Holiday.NATIONAL_DAY -> Res.string.holiday_greeting_national_day
        Holiday.HALLOWEEN -> Res.string.holiday_greeting_halloween
        Holiday.CHRISTMAS -> Res.string.holiday_greeting_christmas
    }

@Composable
private fun LocalDate.shortDate() = stringResource(Res.string.site_time_date, month.number, day)

internal fun upcomingHolidayPeriods(today: LocalDate): List<HolidayPeriod> =
    Holiday.entries.mapNotNull { holiday ->
        holiday.periodIn(today.year)?.takeIf { it.endInclusive >= today }
            ?: holiday.periodIn(today.year + 1)
    }.sortedBy { it.start }

@Composable
private fun holidayStatusText(
    holidayThemeEnabled: Boolean,
    einkMode: Boolean,
    current: HolidayPeriod?,
    featured: HolidayPeriod,
    paused: Boolean,
): String = when {
    einkMode -> stringResource(Res.string.settings_theme_eink_hint)
    !holidayThemeEnabled -> stringResource(Res.string.holiday_off)
    current == null -> stringResource(Res.string.holiday_next, featured.start.shortDate(), stringResource(featured.holiday.label))
    paused -> stringResource(Res.string.holiday_paused, stringResource(current.holiday.label))
    else -> stringResource(Res.string.holiday_active, stringResource(current.holiday.label), current.endInclusive.shortDate())
}

/**
 * Entry row / banner on 主题.
 *
 * When a holiday is in season (and not on e-ink), renders an atmospheric featured card at the top
 * of the page with quick pause/resume and tap-to-open gallery. Outside holiday dates, sits calmly
 * as a single grouped row below 配色来源 so normal theming keeps primary focus.
 */
@Composable
internal fun HolidayThemeEntry(
    settings: UserSettings,
    featuredBanner: Boolean,
    onOpenGallery: () -> Unit,
    onHolidayPaused: (Boolean) -> Unit,
) {
    val today = LocalHolidayDate.current
    val current = remember(today) { holidayOn(today) }
    val periods = remember(today) { upcomingHolidayPeriods(today) }
    val featured = current ?: periods.first()
    val paused = current != null && current.occurrence in settings.skippedHolidays
    val title = stringResource(Res.string.holiday_themes)
    val status = holidayStatusText(settings.holidayTheme, settings.einkMode, current, featured, paused)

    if (featuredBanner && current != null && !settings.einkMode) {
        val bannerSubtitle = when {
            !settings.holidayTheme -> stringResource(Res.string.holiday_off)
            paused -> stringResource(Res.string.holiday_paused, stringResource(current.holiday.label))
            else -> stringResource(Res.string.holiday_active_short, current.endInclusive.shortDate())
        }
        HolidayActiveBannerCard(
            holiday = current.holiday,
            status = bannerSubtitle,
            active = settings.holidayTheme && !paused,
            paused = paused,
            holidayEnabled = settings.holidayTheme,
            onClick = onOpenGallery,
            onHolidayPaused = onHolidayPaused,
        )
    } else {
        SettingsGroup {
            GroupedRow(
                title = title,
                subtitle = status,
                first = true,
                last = true,
                leading = { HolidayEmblem(featured.holiday, Modifier.size(34.dp)) },
                onClick = onOpenGallery,
            )
        }
    }
}

@Composable
private fun HolidayActiveBannerCard(
    holiday: Holiday,
    status: String,
    active: Boolean,
    paused: Boolean,
    holidayEnabled: Boolean,
    onClick: () -> Unit,
    onHolidayPaused: (Boolean) -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .cardShadow(LayerCardShape, layers.shadows)
            .clip(LayerCardShape)
            .clickable(role = Role.Button, onClick = onClick),
        shape = LayerCardShape,
        color = layers.card,
        border = layers.cardOutlineStroke ?: BorderStroke(0.75.dp, scheme.outlineVariant),
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (active) {
                HolidayAtmosphereBackdrop(
                    holiday = holiday,
                    darkTheme = darkTheme,
                    modifier = Modifier.matchParentSize(),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                HolidayEmblem(
                    holiday = holiday,
                    modifier = Modifier.size(44.dp),
                    darkTheme = darkTheme,
                    desaturated = !active,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Text(
                            text = stringResource(holiday.label),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) scheme.primary else scheme.onSurface,
                        )
                        if (active) {
                            Text(
                                text = stringResource(Res.string.holiday_live_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onPrimaryContainer,
                                modifier = Modifier
                                    .clip(TonalTagShape)
                                    .background(scheme.primaryContainer)
                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (holidayEnabled) {
                    TextButton(onClick = { onHolidayPaused(!paused) }) {
                        Text(stringResource(if (paused) Res.string.holiday_resume else Res.string.holiday_skip))
                    }
                }
            }
        }
    }
}

/**
 * Full annual holiday theme gallery sheet, shared by 主题 settings and the home header pill.
 *
 * Uses a self-contained preview stage (with explicit frame, atmospheric wash, tappable burst seal,
 * three-dot colour story, and corner light/dark toggle) above a horizontally scrollable medallion
 * timeline whose selection ring uses each holiday's own primary hue rather than the active theme's.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HolidayGallerySheet(
    holidayThemeEnabled: Boolean,
    einkMode: Boolean,
    skippedHolidays: Set<String>,
    onDismiss: () -> Unit,
    onToggleHolidayTheme: (Boolean) -> Unit,
    onHolidayPaused: (Boolean) -> Unit,
    isSignedIn: Boolean = false,
    syncError: AccountMessage? = null,
    onRetryHolidaySync: () -> Unit = {},
    onOpenPreferences: (() -> Unit)? = null,
    initialHoliday: Holiday? = null,
) {
    val today = LocalHolidayDate.current
    val current = remember(today) { holidayOn(today) }
    val periods = remember(today) { upcomingHolidayPeriods(today) }
    val featured = initialHoliday ?: current?.holiday ?: periods.first().holiday
    val paused = current != null && current.occurrence in skippedHolidays
    val title = stringResource(Res.string.holiday_themes)
    val status = holidayStatusText(holidayThemeEnabled, einkMode, current, current ?: periods.first(), paused)
    val sheetDarkTheme = LocalPlazaDarkTheme.current

    PlazaSheet(
        onDismiss = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        title = title,
        subtitle = status,
        action = {
            if (holidayThemeEnabled && !einkMode && current != null) {
                TextButton(onClick = { onHolidayPaused(!paused) }) {
                    Text(stringResource(if (paused) Res.string.holiday_resume else Res.string.holiday_skip))
                }
            }
        },
        preferLargeNativeSheet = true,
    ) {
        var selected by remember(featured) { mutableStateOf(featured) }
        var previewDark by remember(sheetDarkTheme) { mutableStateOf(sheetDarkTheme) }
        val selectedPeriod = periods.firstOrNull { it.holiday == selected }
        val isSelectedLive = current != null && current.holiday == selected && holidayThemeEnabled && !paused && !einkMode

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            HolidayPreviewStage(
                holiday = selected,
                period = selectedPeriod,
                isLive = isSelectedLive,
                darkTheme = previewDark,
                onToggleDark = { previewDark = !previewDark },
                modifier = Modifier.padding(horizontal = Spacing.lg),
            )

            HolidayMedallionTimeline(
                periods = periods,
                selected = selected,
                liveHoliday = current?.holiday?.takeIf { holidayThemeEnabled && !paused && !einkMode },
                nextHoliday = if (current == null) periods.firstOrNull()?.holiday else null,
                sheetDarkTheme = sheetDarkTheme,
                onSelect = { selected = it },
            )

            SettingsGroup(modifier = Modifier.padding(horizontal = Spacing.lg)) {
                GroupedRow(
                    title = stringResource(Res.string.holiday_toggle_title),
                    subtitle = stringResource(if (isSignedIn) Res.string.holiday_toggle_hint else Res.string.holiday_toggle_hint_guest),
                    checked = holidayThemeEnabled && !einkMode,
                    enabled = !einkMode,
                    onCheckedChange = onToggleHolidayTheme,
                    first = true,
                    last = onOpenPreferences == null,
                    trailing = {
                        GroupedListItemSwitch(
                            checked = holidayThemeEnabled && !einkMode,
                            enabled = !einkMode,
                        )
                    },
                )
                if (onOpenPreferences != null) {
                    GroupedRow(
                        title = stringResource(Res.string.holiday_manage),
                        first = false,
                        last = true,
                        onClick = onOpenPreferences,
                    )
                }
            }

            if (syncError != null) {
                HolidaySyncErrorBanner(
                    message = syncError,
                    onRetry = onRetryHolidaySync,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            }
        }
    }
}

@Composable
private fun HolidayPreviewStage(
    holiday: Holiday,
    period: HolidayPeriod?,
    isLive: Boolean,
    darkTheme: Boolean,
    onToggleDark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var replayKey by remember(holiday) { mutableIntStateOf(0) }
    val (swatchPrimary, swatchAccent, swatchContainer) = remember(holiday, darkTheme) {
        holiday.swatches(darkTheme)
    }

    PlazaTheme(darkTheme = darkTheme, schemeOverride = holiday.colorScheme(darkTheme)) {
        val scheme = MaterialTheme.colorScheme
        val layers = LocalPlazaLayers.current
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .cardShadow(StageShape, layers.shadows),
            shape = StageShape,
            color = scheme.background,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Box(Modifier.fillMaxWidth()) {
                HolidayAtmosphereBackdrop(
                    holiday = holiday,
                    darkTheme = darkTheme,
                    replayKey = replayKey,
                    modifier = Modifier.matchParentSize(),
                )
                Column(
                    modifier = Modifier.padding(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        InteractiveHolidayMedallion(
                            holiday = holiday,
                            darkTheme = darkTheme,
                            size = 56.dp,
                            onTapBurst = { replayKey += 1 },
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                Text(
                                    text = stringResource(holiday.label),
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = scheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isLive) {
                                    Text(
                                        text = stringResource(Res.string.holiday_live_badge),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = scheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .clip(TonalTagShape)
                                            .background(scheme.primaryContainer)
                                            .padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(holiday.greeting),
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            period?.let {
                                val start = it.start.shortDate()
                                val range = if (it.start == it.endInclusive) start else "$start – ${it.endInclusive.shortDate()}"
                                Text(
                                    text = "${it.start.year} · $range",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        StageModePill(darkTheme = darkTheme, onClick = onToggleDark)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                SwatchPip(swatchPrimary, scheme.outlineVariant)
                                SwatchPip(swatchAccent, scheme.outlineVariant)
                                SwatchPip(swatchContainer, scheme.outlineVariant)
                            }
                            Text(
                                text = stringResource(holiday.paletteSummary),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val hideMotionHint = rememberReducedMotionEnabled() || LocalEinkMode.current
                        if (!hideMotionHint) {
                            Text(
                                text = stringResource(Res.string.holiday_tap_emblem_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    ThemePreviewCard()
                }
            }
        }
    }
}

@Composable
private fun SwatchPip(color: Color, border: Color) {
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(color)
            .border(0.75.dp, border, CircleShape),
    )
}

/** Compact sun/moon toggle tucked in the preview stage corner so it adopts the previewed theme. */
@Composable
private fun StageModePill(
    darkTheme: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val label = stringResource(if (darkTheme) Res.string.settings_theme_dark else Res.string.settings_theme_light)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = layers.card.copy(alpha = 0.90f),
        contentColor = scheme.onSurface,
        border = BorderStroke(0.75.dp, scheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val iconColor = scheme.primary
            Canvas(Modifier.size(13.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                if (darkTheme) {
                    drawCircle(iconColor, radius = size.minDimension * 0.42f, center = c)
                    drawCircle(
                        color = layers.card,
                        radius = size.minDimension * 0.34f,
                        center = Offset(c.x + size.minDimension * 0.22f, c.y - size.minDimension * 0.14f),
                    )
                } else {
                    drawCircle(iconColor, radius = size.minDimension * 0.24f, center = c)
                    val inner = size.minDimension * 0.35f
                    val outer = size.minDimension * 0.48f
                    for (i in 0 until 8) {
                        val a = i * PI / 4.0
                        drawLine(
                            color = iconColor,
                            start = Offset(c.x + (cos(a) * inner).toFloat(), c.y + (sin(a) * inner).toFloat()),
                            end = Offset(c.x + (cos(a) * outer).toFloat(), c.y + (sin(a) * outer).toFloat()),
                            strokeWidth = 1.25.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HolidayMedallionTimeline(
    periods: List<HolidayPeriod>,
    selected: Holiday,
    liveHoliday: Holiday?,
    nextHoliday: Holiday?,
    sheetDarkTheme: Boolean,
    onSelect: (Holiday) -> Unit,
) {
    val sheetPlate = LocalPlazaLayers.current.page
    val scheme = MaterialTheme.colorScheme

    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        itemsIndexed(periods, key = { _, period -> period.holiday.name }) { _, period ->
            val holiday = period.holiday
            val isSelected = holiday == selected
            val ownScheme = remember(holiday, sheetDarkTheme) { holiday.colorScheme(sheetDarkTheme) }
            val ringColor = ownScheme.primary
            val badgeOnRing = ownScheme.onPrimary

            Column(
                modifier = Modifier
                    .width(74.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(holiday) },
                    )
                    .padding(vertical = 6.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(MedallionSize + SelectionRingInset * 2)
                        .drawBehind {
                            if (!isSelected) return@drawBehind
                            val outer = size.minDimension / 2f
                            drawCircle(ringColor, radius = outer)
                            drawCircle(sheetPlate, radius = outer - SelectionRingWidth.toPx())
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    HolidayEmblem(
                        holiday = holiday,
                        modifier = Modifier.size(MedallionSize),
                        darkTheme = sheetDarkTheme,
                        desaturated = !isSelected,
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(y = (-1).dp)
                                .size(17.dp)
                                .clip(CircleShape)
                                .background(ringColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            PlazaIcon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = badgeOnRing,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(holiday.label),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) scheme.onSurface else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val caption = when (holiday) {
                    liveHoliday -> stringResource(Res.string.holiday_live_badge)
                    nextHoliday -> stringResource(Res.string.holiday_next_badge)
                    else -> period.start.shortDate()
                }
                val captionColor = when (holiday) {
                    liveHoliday -> ownScheme.primary
                    nextHoliday -> scheme.primary
                    else -> scheme.onSurfaceVariant
                }
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (holiday == liveHoliday || holiday == nextHoliday) FontWeight.SemiBold else FontWeight.Normal,
                    color = captionColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HolidaySyncErrorBanner(
    message: AccountMessage,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = scheme.errorContainer,
        contentColor = scheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = stringResource(Res.string.holiday_sync_failed, accountMessageText(message)),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).padding(vertical = Spacing.xs),
            )
            TextButton(onClick = onRetry) {
                Text(
                    text = stringResource(Res.string.action_retry),
                    color = scheme.onErrorContainer,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private val StageShape = RoundedCornerShape(22.dp)
private val MedallionSize = 48.dp
private val SelectionRingWidth = 2.dp
private val SelectionRingInset = 4.dp
