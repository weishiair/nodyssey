package io.github.nodyssey.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nodyssey.ui.common.rememberReducedMotionEnabled
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.new_year_2027_card_apply_theme
import io.github.nodyssey.ui.resources.new_year_2027_card_body
import io.github.nodyssey.ui.resources.new_year_2027_card_close
import io.github.nodyssey.ui.resources.new_year_2027_card_kicker
import io.github.nodyssey.ui.resources.new_year_2027_card_reward_hint
import io.github.nodyssey.ui.resources.new_year_2027_card_reward_title
import io.github.nodyssey.ui.resources.new_year_2027_card_share
import io.github.nodyssey.ui.resources.new_year_2027_card_theme_applied
import io.github.nodyssey.ui.resources.new_year_2027_card_title
import io.github.nodyssey.ui.resources.profile_new_year_2027_body
import io.github.nodyssey.ui.resources.profile_new_year_2027_dismiss
import io.github.nodyssey.ui.resources.profile_new_year_2027_explore
import io.github.nodyssey.ui.resources.profile_new_year_2027_title_guest
import io.github.nodyssey.ui.resources.profile_new_year_2027_title_signed
import io.github.nodyssey.ui.resources.settings_new_year_2027_applied
import io.github.nodyssey.ui.resources.settings_new_year_2027_badge
import io.github.nodyssey.ui.resources.settings_new_year_2027_hint
import io.github.nodyssey.ui.resources.settings_preset_starlight_2027
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.groupedRowTitleStyle
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.Spacing
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val NEW_YEAR_2027_TAP_TARGET = 5
internal const val NEW_YEAR_2027_TAP_RESET_MILLIS = 3_000L

private val NewYear2027SeasonStart = LocalDate(2027, 1, 1)
private val NewYear2027SeasonEnd = LocalDate(2027, 1, 7)
private val NewYear2027GuestEnd = LocalDate(2027, 1, 3)

private val StarlightMidnight = Color(0xFF17223B)
private val StarlightDeepBlue = Color(0xFF253A63)
private val StarlightGold = Color(0xFFF2C66D)
private val StarlightWarmGold = Color(0xFF9F6412)
private val StarlightIvory = Color(0xFFFFF8E8)
private val StarlightSky = Color(0xFF9EBEF5)
private val StarlightCoral = Color(0xFFF3A183)

private const val FIREWORKS_DURATION_MILLIS = 2_400

/** True during the first week of 2027, when signed-in check-in can trigger the seasonal greeting. */
internal fun isNewYear2027Season(date: LocalDate): Boolean =
    date in NewYear2027SeasonStart..NewYear2027SeasonEnd

/** True during the three-day New Year holiday window for signed-out readers visiting Profile. */
internal fun isNewYear2027GuestSeason(date: LocalDate): Boolean =
    date in NewYear2027SeasonStart..NewYear2027GuestEnd

/**
 * Circular midnight-and-gold medallion for the Starlight 2027 memorial palette.
 *
 * Shared across the About voyage card, the Theme settings memorial row, and the Profile seasonal
 * greeting so all three touches speak the same visual language. Drops back to crisp monochrome on
 * e-ink panels.
 */
@Composable
internal fun Starlight2027Emblem(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    darkTheme: Boolean = LocalPlazaDarkTheme.current,
    selected: Boolean = false,
) {
    val eink = LocalEinkMode.current
    val ringColor = MaterialTheme.colorScheme.primary
    val ringGround = MaterialTheme.colorScheme.surfaceContainerLow
    Canvas(modifier = modifier.size(size)) {
        val radius = this.size.minDimension / 2f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val innerRadius = if (selected) radius - 3.dp.toPx() else radius
        if (selected) {
            drawCircle(color = ringColor, radius = radius, center = center)
            drawCircle(color = ringGround, radius = radius - 1.75.dp.toPx(), center = center)
        }
        if (eink) {
            drawCircle(color = Color.White, radius = innerRadius, center = center)
            drawCircle(
                color = Color.Black,
                radius = innerRadius - 0.75.dp.toPx(),
                center = center,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            drawFourPointStar(center = center, outer = innerRadius * 0.56f, color = Color.Black)
            return@Canvas
        }
        val plateBrush = Brush.linearGradient(
            colors = if (darkTheme) {
                listOf(StarlightDeepBlue, StarlightMidnight)
            } else {
                listOf(StarlightMidnight, StarlightDeepBlue)
            },
            start = Offset(0f, 0f),
            end = Offset(this.size.width, this.size.height),
        )
        drawCircle(brush = plateBrush, radius = innerRadius, center = center)
        drawCircle(
            color = StarlightGold.copy(alpha = 0.75f),
            radius = innerRadius - 0.75.dp.toPx(),
            center = center,
            style = Stroke(width = 1.25.dp.toPx()),
        )
        drawFourPointStar(
            center = Offset(center.x - innerRadius * 0.05f, center.y + innerRadius * 0.02f),
            outer = innerRadius * 0.52f,
            color = StarlightGold,
        )
        drawFourPointStar(
            center = Offset(center.x + innerRadius * 0.36f, center.y - innerRadius * 0.34f),
            outer = innerRadius * 0.20f,
            color = StarlightIvory,
        )
        drawCircle(
            color = StarlightSky.copy(alpha = 0.85f),
            radius = innerRadius * 0.07f,
            center = Offset(center.x - innerRadius * 0.38f, center.y - innerRadius * 0.32f),
        )
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    outer: Float,
    color: Color,
) {
    val inner = outer * 0.30f
    val path = Path().apply {
        moveTo(center.x, center.y - outer)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + outer, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + outer)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - outer, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}

/**
 * Non-interactive fireworks and stardust shower played once per [burstKey] increment.
 *
 * Skips animation completely when e-ink mode or OS reduced motion is active, and reads progress
 * solely inside the draw phase so animating frames never trigger recomposition.
 */
@Composable
internal fun NewYear2027FireworksOverlay(
    burstKey: Int,
    modifier: Modifier = Modifier,
    onFinished: () -> Unit = {},
) {
    if (burstKey <= 0) return
    val eink = LocalEinkMode.current
    val reducedMotion = rememberReducedMotionEnabled()
    val currentOnFinished by rememberUpdatedState(onFinished)
    val latestBurstKey by rememberUpdatedState(burstKey)

    if (eink || reducedMotion) {
        LaunchedEffect(burstKey) { currentOnFinished() }
        return
    }

    val progress = remember { Animatable(1f) }
    LaunchedEffect(burstKey) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = FIREWORKS_DURATION_MILLIS, easing = LinearEasing),
        )
        currentOnFinished()
    }
    // Keyed on Unit so replacing an in-flight burst with a newer burstKey does not run onDispose
    // and accidentally cancel the fresh burst; leaving composition still consumes the event.
    DisposableEffect(Unit) {
        onDispose {
            if (latestBurstKey > 0) currentOnFinished()
        }
    }

    val bursts = remember {
        listOf(
            FireworkBurst(xFraction = 0.24f, yFraction = 0.22f, start = 0.00f, span = 0.62f, rays = 14, color = StarlightGold),
            FireworkBurst(xFraction = 0.76f, yFraction = 0.19f, start = 0.12f, span = 0.62f, rays = 12, color = StarlightSky),
            FireworkBurst(xFraction = 0.50f, yFraction = 0.14f, start = 0.26f, span = 0.64f, rays = 16, color = StarlightCoral),
        )
    }
    val flakes = remember {
        listOf(
            ConfettiFlake(0.10f, 0.04f, 0.20f, 5.5f, StarlightGold),
            ConfettiFlake(0.19f, 0.00f, 0.28f, 4.5f, StarlightSky),
            ConfettiFlake(0.31f, 0.08f, 0.24f, 5.0f, StarlightIvory),
            ConfettiFlake(0.42f, 0.02f, 0.30f, 4.0f, StarlightCoral),
            ConfettiFlake(0.55f, 0.06f, 0.26f, 5.5f, StarlightGold),
            ConfettiFlake(0.66f, 0.01f, 0.22f, 4.5f, StarlightSky),
            ConfettiFlake(0.78f, 0.07f, 0.28f, 5.0f, StarlightGold),
            ConfettiFlake(0.89f, 0.03f, 0.24f, 4.5f, StarlightCoral),
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = progress.value
        if (t >= 1f || size.width <= 0f || size.height <= 0f) return@Canvas
        val minDim = size.minDimension

        bursts.forEach { burst ->
            val local = ((t - burst.start) / burst.span).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) return@forEach
            val easeOut = 1f - (1f - local) * (1f - local)
            val alpha = ((1f - local) * 1.15f).coerceIn(0f, 0.92f)
            val origin = Offset(size.width * burst.xFraction, size.height * burst.yFraction)
            val maxRadius = minDim * 0.21f
            val outerR = maxRadius * easeOut
            val innerR = maxRadius * (easeOut * 0.56f)
            val gravity = minDim * 0.05f * local * local
            for (i in 0 until burst.rays) {
                val angle = (2.0 * PI * i / burst.rays).toFloat() + burst.start * 3f
                val dx = cos(angle)
                val dy = sin(angle)
                val p0 = Offset(origin.x + dx * innerR, origin.y + dy * innerR + gravity * 0.6f)
                val p1 = Offset(origin.x + dx * outerR, origin.y + dy * outerR + gravity)
                drawLine(
                    color = burst.color.copy(alpha = alpha),
                    start = p0,
                    end = p1,
                    strokeWidth = (2.4f * (1f - local * 0.5f)).dp.toPx(),
                    cap = StrokeCap.Round,
                )
                if (i % 2 == 0) {
                    drawCircle(
                        color = StarlightIvory.copy(alpha = alpha * 0.9f),
                        radius = (2.2f * (1f - local * 0.4f)).dp.toPx(),
                        center = p1,
                    )
                }
            }
        }

        flakes.forEachIndexed { idx, flake ->
            val local = ((t - flake.delay) / (1f - flake.delay)).coerceIn(0f, 1f)
            if (local <= 0f || local >= 1f) return@forEachIndexed
            val fade = when {
                local < 0.15f -> local / 0.15f
                local > 0.72f -> (1f - local) / 0.28f
                else -> 1f
            }.coerceIn(0f, 1f)
            val sway = sin(local * 5.2f + idx) * 16.dp.toPx()
            val x = size.width * flake.xFraction + sway
            val y = size.height * (0.04f + flake.fallSpan * local)
            drawFourPointStar(
                center = Offset(x, y),
                outer = flake.sizeDp.dp.toPx(),
                color = flake.color.copy(alpha = fade * 0.85f),
            )
        }
    }
}

private data class FireworkBurst(
    val xFraction: Float,
    val yFraction: Float,
    val start: Float,
    val span: Float,
    val rays: Int,
    val color: Color,
)

private data class ConfettiFlake(
    val xFraction: Float,
    val delay: Float,
    val fallSpan: Float,
    val sizeDp: Float,
    val color: Color,
)

/**
 * Boarding-pass styled keepsake modal presented when the reader unlocks or replays the 2027
 * easter egg on 关于软件.
 */
@Composable
internal fun NewYear2027VoyageDialog(
    versionName: String,
    isThemeActive: Boolean,
    onApplyTheme: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val eink = LocalEinkMode.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = true),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = if (eink) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
            tonalElevation = if (eink) 0.dp else 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                VoyagePassHeader(versionName = versionName, eink = eink)
                Column(
                    modifier = Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.lg),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Text(
                        text = stringResource(Res.string.new_year_2027_card_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.new_year_2027_card_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (eink) 1f else 0.7f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            Starlight2027Emblem(size = 42.dp, selected = isThemeActive)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.new_year_2027_card_reward_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(Res.string.new_year_2027_card_reward_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Button(
                        onClick = onApplyTheme,
                        enabled = !isThemeActive,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                    ) {
                        if (isThemeActive) {
                            PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(Spacing.sm))
                        }
                        Text(
                            stringResource(
                                if (isThemeActive) {
                                    Res.string.new_year_2027_card_theme_applied
                                } else {
                                    Res.string.new_year_2027_card_apply_theme
                                },
                            ),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onShare) {
                            PlazaIcon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(Res.string.new_year_2027_card_share))
                        }
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(Res.string.new_year_2027_card_close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoyagePassHeader(
    versionName: String,
    eink: Boolean,
) {
    val headerModifier = if (eink) {
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    } else {
        Modifier
            .fillMaxWidth()
            .background(
                Brush.linearGradient(
                    colors = listOf(StarlightMidnight, StarlightDeepBlue),
                ),
            )
    }
    Box(modifier = headerModifier.height(104.dp).clipToBounds()) {
        if (!eink) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val glowCenter = Offset(size.width * 0.90f, size.height * 0.88f)
                val glowRadius = 56.dp.toPx()
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(StarlightSky.copy(alpha = 0.28f), Color.Transparent),
                        center = glowCenter,
                        radius = glowRadius,
                    ),
                    radius = glowRadius,
                    center = glowCenter,
                )
                drawFourPointStar(
                    center = Offset(size.width * 0.86f, size.height * 0.68f),
                    outer = 13.dp.toPx(),
                    color = StarlightGold.copy(alpha = 0.92f),
                )
                drawFourPointStar(
                    center = Offset(size.width * 0.74f, size.height * 0.72f),
                    outer = 6.dp.toPx(),
                    color = StarlightIvory.copy(alpha = 0.72f),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Spacing.xl, vertical = Spacing.lg),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.new_year_2027_card_kicker),
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.sp,
                    color = if (eink) MaterialTheme.colorScheme.onSurfaceVariant else StarlightGold,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    shape = CircleShape,
                    color = if (eink) {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    } else {
                        StarlightIvory.copy(alpha = 0.14f)
                    },
                ) {
                    Text(
                        text = "v$versionName",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (eink) MaterialTheme.colorScheme.onSurface else StarlightIvory,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = "2026  →  2027",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (eink) MaterialTheme.colorScheme.onSurface else StarlightIvory,
            )
        }
    }
}

/**
 * Standalone Theme settings row for the unlocked Starlight 2027 palette.
 *
 * Kept outside the 3×4 [io.github.nodyssey.ui.settings.theme.ThemePresets] grid so unlocking the
 * easter egg never breaks that grid's symmetry.
 */
@Composable
internal fun NewYear2027ThemeCard(
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LayerCard(
        modifier = modifier.fillMaxWidth(),
        selected = selected,
        onClick = onSelect,
        contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Starlight2027Emblem(size = 42.dp, selected = selected)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Text(
                        text = stringResource(Res.string.settings_preset_starlight_2027),
                        style = groupedRowTitleStyle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TonalTag(
                        text = stringResource(Res.string.settings_new_year_2027_badge),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                Text(
                    text = stringResource(Res.string.settings_new_year_2027_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (selected) {
                TonalTag(
                    text = stringResource(Res.string.settings_new_year_2027_applied),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

/**
 * Gentle one-time seasonal banner shown on 我的 during the 2027 New Year window, hinting at the
 * hidden keepsake on 关于软件.
 */
@Composable
internal fun NewYear2027ProfileBanner(
    signedIn: Boolean,
    onExploreAbout: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LayerCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Starlight2027Emblem(size = 40.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(
                        if (signedIn) {
                            Res.string.profile_new_year_2027_title_signed
                        } else {
                            Res.string.profile_new_year_2027_title_guest
                        },
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(Res.string.profile_new_year_2027_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.profile_new_year_2027_dismiss))
            }
            Spacer(Modifier.width(Spacing.xs))
            FilledTonalButton(onClick = onExploreAbout) {
                Text(stringResource(Res.string.profile_new_year_2027_explore))
            }
        }
    }
}

internal fun starlightBadgeColors(eink: Boolean): Pair<Color, Color> =
    if (eink) {
        Color.White to Color.Black
    } else {
        StarlightMidnight to StarlightGold
    }
