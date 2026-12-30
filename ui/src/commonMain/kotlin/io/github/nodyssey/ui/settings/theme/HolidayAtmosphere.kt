package io.github.nodyssey.ui.settings.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.common.rememberReducedMotionEnabled
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.controlShadow
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Seasonal wash, calm top-of-feed ambient breath, and a triggered festive particle shower for the
 * home header or gallery preview stage.
 *
 * Two motion layers stay strictly bounded to the header strip:
 * 1. While [ambientActive] is true (e.g. home feed resting at top), a slow 12-second ambient cycle
 *    gently breathes the corner glow and drifts three sparse holiday motifs; scrolling down pauses
 *    the coroutine immediately so reading stays quiet and battery-free.
 * 2. Entering a festival, pulling to refresh, long-pressing the holiday pill, or switching holidays
 *    in the gallery advances [replayKey] and plays a crisp 3.6-second shower of 12 bespoke motifs.
 *
 * Canvas timelines require linear 0..1 clocks rather than Material's finite spatial springs (same
 * discipline as `OnboardingFigures`); [reducedMotion] and [LocalEinkMode] freeze all motion at a
 * serene still wash.
 */
@Composable
internal fun HolidayAtmosphereBackdrop(
    holiday: Holiday,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = LocalPlazaDarkTheme.current,
    ambientActive: Boolean = true,
    replayKey: Int = 0,
    staticProgressOverride: Float? = null,
) {
    val eink = LocalEinkMode.current
    if (eink) return
    val reducedMotion = rememberReducedMotionEnabled()
    val atmosphere = remember(holiday, darkTheme) { holiday.atmosphere(darkTheme) }

    val burstProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(holiday, replayKey, reducedMotion, staticProgressOverride) {
        if (staticProgressOverride != null) {
            burstProgress.snapTo(staticProgressOverride.coerceIn(0f, 1f))
            return@LaunchedEffect
        }
        if (reducedMotion) {
            burstProgress.snapTo(1f)
            return@LaunchedEffect
        }
        burstProgress.snapTo(0f)
        burstProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = HEADER_SHOWER_MILLIS, easing = LinearEasing),
        )
    }

    val ambientPhase = remember { Animatable(0f) }
    val runAmbient = ambientActive && !reducedMotion && staticProgressOverride == null
    LaunchedEffect(runAmbient) {
        if (!runAmbient) {
            ambientPhase.snapTo(0f)
            return@LaunchedEffect
        }
        ambientPhase.snapTo(0f)
        ambientPhase.animateTo(
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = AMBIENT_CYCLE_MILLIS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        )
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Read animated values strictly in the draw phase so idle/burst frames skip recomposition.
        val showerT = burstProgress.value
        val cycleT = staticProgressOverride ?: ambientPhase.value
        val breath = if (runAmbient || staticProgressOverride != null) {
            0.5f + 0.5f * sin(cycleT * 2f * PI.toFloat())
        } else {
            0.5f
        }

        // 1. Soft top-down wash fading completely to transparent before the post list starts.
        val washAlpha = (if (darkTheme) 0.17f else 0.12f) * (0.92f + 0.14f * breath)
        val accentAlpha = (if (darkTheme) 0.14f else 0.10f) * (0.85f + 0.28f * breath)
        drawRect(
            brush = Brush.verticalGradient(
                0f to atmosphere.washStart.copy(alpha = washAlpha),
                0.62f to atmosphere.washStart.copy(alpha = washAlpha * 0.32f),
                1f to Color.Transparent,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    atmosphere.washAccent.copy(alpha = accentAlpha),
                    Color.Transparent,
                ),
                center = Offset(w * 0.86f, h * 0.14f),
                radius = w * (0.62f + 0.05f * breath),
            ),
        )

        // 2. Quiet corner geometric watermark with subtle breathing luminance.
        drawCornerWatermark(holiday, atmosphere, darkTheme, breath)

        // 3. Sparse slow-drifting ambient particles while resting at the top of the feed.
        if (runAmbient || staticProgressOverride != null) {
            drawAmbientDriftMotifs(holiday, atmosphere, cycleT, darkTheme)
        }

        // 4. Triggered 12-motif festive shower (entry, pull-to-refresh, long-press, holiday switch).
        if (showerT in 0.005f..0.995f) {
            drawHeaderShowerMotifs(holiday, atmosphere, showerT, darkTheme)
        }
    }
}

/**
 * Interactive holiday pill for the home header.
 *
 * Tap opens the annual holiday gallery; long-press triggers an immediate festive shower across the
 * header with a gentle spring pop and haptic cue. While resting at the top of the feed, the mini
 * seal performs a subtle periodic festival gesture (lantern/tree sway, heart beat, or soft glow).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HolidayHeaderPill(
    holiday: Holiday,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClickEasterEgg: () -> Unit = {},
    ambientActive: Boolean = true,
) {
    val label = stringResource(holiday.label)
    val scheme = MaterialTheme.colorScheme
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val reducedMotion = rememberReducedMotionEnabled() || LocalEinkMode.current
    val haptics = LocalHapticFeedback.current

    var arrived by remember(holiday) { mutableStateOf(reducedMotion) }
    var popPulse by remember { mutableStateOf(false) }
    LaunchedEffect(holiday, reducedMotion) {
        if (!reducedMotion) {
            arrived = false
            delay(120)
            arrived = true
        }
    }
    LaunchedEffect(popPulse) {
        if (popPulse) {
            try {
                delay(120)
            } finally {
                popPulse = false
            }
        }
    }
    val pillScale by animateFloatAsState(
        targetValue = when {
            !arrived -> 0.88f
            popPulse -> 1.07f
            else -> 1f
        },
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "holidayHeaderPillScale",
    )

    // Periodic calm micro-gesture on the mini medallion while resting at top of Home.
    // Sleeps cleanly during the 5s rest interval instead of spinning frames while visually still,
    // and reads `value` strictly in graphicsLayer to avoid recomposing the header pill.
    val gestureProgress = remember { Animatable(0f) }
    val runGesture = ambientActive && !reducedMotion
    LaunchedEffect(runGesture, holiday) {
        gestureProgress.snapTo(0f)
        if (!runGesture) return@LaunchedEffect
        while (true) {
            delay(EMBLEM_GESTURE_REST_MILLIS)
            gestureProgress.snapTo(0f)
            gestureProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = EMBLEM_GESTURE_ACTIVE_MILLIS, easing = LinearEasing),
            )
            gestureProgress.snapTo(0f)
        }
    }

    val container =
        if (darkTheme) {
            scheme.primaryContainer.copy(alpha = 0.70f)
        } else {
            scheme.primaryContainer.copy(alpha = 0.80f)
        }
    val borderColor = scheme.primary.copy(alpha = if (darkTheme) 0.28f else 0.18f)

    Box(
        modifier = modifier
            .sizeIn(minWidth = Sizes.minTouchTarget, minHeight = Sizes.minTouchTarget)
            .graphicsLayer {
                scaleX = pillScale
                scaleY = pillScale
            }
            .clip(CircleShape)
            .combinedClickable(
                onClickLabel = label,
                role = Role.Button,
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    popPulse = true
                    onLongClickEasterEgg()
                },
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.controlShadow(CircleShape, layers.shadows),
            shape = CircleShape,
            color = container,
            contentColor = scheme.onPrimaryContainer,
            border = BorderStroke(0.75.dp, borderColor),
        ) {
            if (compact) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 32.dp)
                        .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    HolidayEmblem(
                        holiday = holiday,
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                val (rot, sc) = holidayEmblemGesture(holiday, gestureProgress.value, runGesture)
                                rotationZ = rot
                                scaleX = sc
                                scaleY = sc
                            },
                        darkTheme = darkTheme,
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HolidayEmblem(
                        holiday = holiday,
                        modifier = Modifier
                            .size(26.dp)
                            .graphicsLayer {
                                val (rot, sc) = holidayEmblemGesture(holiday, gestureProgress.value, runGesture)
                                rotationZ = rot
                                scaleX = sc
                                scaleY = sc
                            },
                        darkTheme = darkTheme,
                    )
                }
            }
        }
    }
}

/**
 * Tappable hero medallion inside the holiday gallery sheet.
 *
 * Automatically plays a gentle arrival sparkle whenever [holiday] changes so browsing the timeline
 * reveals each festival's kinetic character; tapping replays a fuller radial ripple ring and 12-motif
 * burst around the seal with Material's expressive spring bounce.
 */
@Composable
internal fun InteractiveHolidayMedallion(
    holiday: Holiday,
    darkTheme: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    onTapBurst: () -> Unit = {},
    staticBurstOverride: Float? = null,
) {
    val reducedMotion = rememberReducedMotionEnabled() || LocalEinkMode.current
    val atmosphere = remember(holiday, darkTheme) { holiday.atmosphere(darkTheme) }
    var tapCount by remember(holiday) { mutableIntStateOf(0) }
    var pressed by remember(holiday) { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.87f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "holidayMedallionBounce",
    )
    val burstProgress = remember { Animatable(1f) }
    val strongBurst = tapCount > 0 || staticBurstOverride != null

    LaunchedEffect(holiday, tapCount, reducedMotion, staticBurstOverride) {
        if (staticBurstOverride != null) {
            burstProgress.snapTo(staticBurstOverride.coerceIn(0f, 1f))
            return@LaunchedEffect
        }
        if (reducedMotion) {
            pressed = false
            burstProgress.snapTo(1f)
            return@LaunchedEffect
        }
        if (tapCount > 0) {
            pressed = true
            try {
                delay(95)
            } finally {
                pressed = false
            }
        }
        burstProgress.snapTo(0f)
        burstProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (tapCount > 0) BURST_TAP_MILLIS else BURST_SWITCH_MILLIS,
                easing = LinearEasing,
            ),
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .drawBehind {
                val t = burstProgress.value
                if (t in 0.005f..0.995f && (!reducedMotion || staticBurstOverride != null)) {
                    drawMedallionBurst(holiday, atmosphere, t, strong = strongBurst)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val tapModifier =
            if (reducedMotion) {
                Modifier
            } else {
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = {
                        tapCount += 1
                        onTapBurst()
                    },
                )
            }
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .then(tapModifier),
            contentAlignment = Alignment.Center,
        ) {
            HolidayEmblem(
                holiday = holiday,
                modifier = Modifier.size(size),
                darkTheme = darkTheme,
            )
        }
    }
}

/**
 * Returns (rotationDegrees, scale) for a subtle gesture driven over a 0..1 active window.
 * Calling sites sleep between windows so zero frames run while at rest.
 */
private fun holidayEmblemGesture(
    holiday: Holiday,
    u: Float,
    active: Boolean,
): Pair<Float, Float> {
    if (!active || u <= 0f || u >= 1f) return 0f to 1f
    val envelope = sin(u * PI.toFloat())
    return when (holiday) {
        Holiday.SPRING_FESTIVAL, Holiday.CHRISTMAS, Holiday.HALLOWEEN, Holiday.DRAGON_BOAT -> {
            // Gentle pendulum sway like a hanging ornament
            val angle = sin(u * 2f * PI.toFloat()) * 7f * envelope
            angle to 1f
        }

        Holiday.VALENTINE -> {
            // Soft double heartbeat pulse
            val beat = sin(u * 2f * PI.toFloat()).coerceAtLeast(0f)
            0f to (1f + 0.09f * beat * envelope)
        }

        Holiday.NEW_YEAR, Holiday.LANTERN, Holiday.QIXI, Holiday.MID_AUTUMN, Holiday.NATIONAL_DAY -> {
            // Calm luminous breath
            0f to (1f + 0.06f * envelope)
        }
    }
}

private fun DrawScope.drawCornerWatermark(
    holiday: Holiday,
    atmosphere: HolidayAtmosphere,
    darkTheme: Boolean,
    breath: Float,
) {
    val alpha = (if (darkTheme) 0.11f else 0.08f) * (0.85f + 0.30f * breath)
    val primary = atmosphere.motifPrimary.copy(alpha = alpha)
    val secondary = atmosphere.motifSecondary.copy(alpha = alpha * 1.15f)
    val anchor = Offset(size.width * 0.93f, size.height * 0.18f)
    when (holiday) {
        Holiday.NEW_YEAR -> {
            drawCircle(secondary, radius = 34.dp.toPx(), center = anchor, style = Stroke(1.dp.toPx()))
            drawCircle(primary, radius = 20.dp.toPx(), center = anchor, style = Stroke(1.dp.toPx()))
            drawFourPointStar(anchor, (7.5f + 1.2f * breath).dp.toPx(), secondary)
        }

        Holiday.SPRING_FESTIVAL, Holiday.NATIONAL_DAY -> {
            drawCircle(secondary, radius = 32.dp.toPx(), center = anchor, style = Stroke(1.dp.toPx()))
            drawCircle(primary, radius = 19.dp.toPx(), center = anchor, style = Stroke(1.dp.toPx()))
            drawDiamond(Offset(size.width * 0.75f, size.height * 0.16f), 4.dp.toPx(), secondary)
        }

        Holiday.LANTERN -> {
            drawCircle(secondary, radius = (24f + 3f * breath).dp.toPx(), center = anchor)
            drawCircle(primary, radius = 12.dp.toPx(), center = Offset(size.width * 0.77f, size.height * 0.28f))
        }

        Holiday.VALENTINE -> {
            drawMiniHeart(anchor, (12f + 1.2f * breath).dp.toPx(), primary)
            drawMiniHeart(Offset(size.width * 0.78f, size.height * 0.18f), 5.5.dp.toPx(), secondary)
        }

        Holiday.DRAGON_BOAT -> {
            val waveY = size.height * 0.42f
            val path = Path().apply {
                moveTo(size.width * 0.54f, waveY)
                quadraticTo(size.width * 0.68f, waveY - (9f + 2f * breath).dp.toPx(), size.width * 0.82f, waveY)
                quadraticTo(size.width * 0.91f, waveY + 7.dp.toPx(), size.width, waveY - 3.dp.toPx())
            }
            drawPath(path, primary, style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
            drawCircle(secondary, radius = 3.dp.toPx(), center = Offset(size.width * 0.82f, size.height * 0.18f))
        }

        Holiday.QIXI -> {
            val arc = Path().apply {
                moveTo(size.width * 0.50f, size.height * 0.46f)
                quadraticTo(size.width * 0.75f, size.height * 0.08f, size.width * 0.98f, size.height * 0.32f)
            }
            drawPath(arc, primary, style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round))
            drawFourPointStar(Offset(size.width * 0.76f, size.height * 0.19f), (5.5f + 1f * breath).dp.toPx(), secondary)
            drawFourPointStar(Offset(size.width * 0.90f, size.height * 0.24f), (4.5f + 1f * (1f - breath)).dp.toPx(), primary)
        }

        Holiday.MID_AUTUMN -> {
            drawCircle(secondary, radius = (21f + 1.8f * breath).dp.toPx(), center = anchor)
            drawCircle(primary, radius = (33f + 2.5f * breath).dp.toPx(), center = anchor, style = Stroke(1.dp.toPx()))
        }

        Holiday.HALLOWEEN -> {
            drawCircle(secondary, radius = 18.dp.toPx(), center = anchor, style = Stroke(1.2.dp.toPx()))
            drawFourPointStar(Offset(size.width * 0.78f, size.height * 0.18f), (5f + 1.2f * breath).dp.toPx(), primary)
        }

        Holiday.CHRISTMAS -> {
            rotate(degrees = breath * 14f, pivot = anchor) {
                drawSnowflake(anchor, 15.dp.toPx(), primary, strokeWidth = 1.2.dp.toPx(), branched = true)
            }
            drawSnowflake(Offset(size.width * 0.83f, size.height * 0.13f), 7.dp.toPx(), secondary, strokeWidth = 1.dp.toPx())
        }
    }
}

private data class DriftSeed(
    val xFrac: Float,
    val yFrac: Float,
    val sizeDp: Float,
    val phase: Float,
    val swayDp: Float,
    val travelDp: Float,
    val secondary: Boolean,
    val spinDeg: Float = 0f,
)

private val AmbientSeeds = listOf(
    DriftSeed(0.18f, 0.24f, 4.4f, 0.00f, 7f, 30f, false, 24f),
    DriftSeed(0.56f, 0.20f, 3.8f, 0.34f, -6f, 26f, true, -20f),
    DriftSeed(0.84f, 0.28f, 4.8f, 0.67f, 6f, 32f, false, 30f),
)

private val ShowerSeeds = listOf(
    DriftSeed(0.08f, 0.14f, 5.4f, 0.00f, 7f, 38f, false, 35f),
    DriftSeed(0.16f, 0.34f, 4.0f, 0.10f, -6f, 30f, true, -25f),
    DriftSeed(0.25f, 0.12f, 6.2f, 0.04f, 8f, 42f, true, 40f),
    DriftSeed(0.35f, 0.28f, 4.6f, 0.16f, -7f, 34f, false, -30f),
    DriftSeed(0.45f, 0.10f, 6.6f, 0.06f, 6f, 44f, false, 28f),
    DriftSeed(0.55f, 0.30f, 4.2f, 0.18f, -8f, 32f, true, -35f),
    DriftSeed(0.64f, 0.14f, 5.8f, 0.02f, 7f, 40f, false, 32f),
    DriftSeed(0.73f, 0.26f, 4.8f, 0.14f, -6f, 36f, true, -22f),
    DriftSeed(0.81f, 0.12f, 6.4f, 0.08f, 8f, 44f, false, 38f),
    DriftSeed(0.88f, 0.32f, 4.4f, 0.20f, -5f, 30f, true, -28f),
    DriftSeed(0.94f, 0.18f, 5.2f, 0.12f, 5f, 36f, false, 26f),
    DriftSeed(0.40f, 0.36f, 3.8f, 0.22f, 6f, 28f, true, 20f),
)

private fun Holiday.driftsUpward(): Boolean =
    this in setOf(
        Holiday.SPRING_FESTIVAL,
        Holiday.LANTERN,
        Holiday.VALENTINE,
        Holiday.HALLOWEEN,
    )

private fun DrawScope.drawAmbientDriftMotifs(
    holiday: Holiday,
    atmosphere: HolidayAtmosphere,
    cycleT: Float,
    darkTheme: Boolean,
) {
    val upward = holiday.driftsUpward()
    val baseAlpha = if (darkTheme) 0.42f else 0.32f
    AmbientSeeds.forEach { seed ->
        val localT = (cycleT + seed.phase) % 1f
        val envelope = when {
            localT < 0.22f -> localT / 0.22f
            localT > 0.72f -> (1f - localT) / 0.28f
            else -> 1f
        }
        val sway = sin(localT * 2f * PI.toFloat()) * seed.swayDp.dp.toPx()
        val startY = if (upward) size.height * (0.45f + seed.yFrac * 0.7f) else size.height * seed.yFrac * 0.5f
        val dy = (if (upward) -1f else 1f) * localT * seed.travelDp.dp.toPx()
        val pos = Offset(size.width * seed.xFrac + sway, startY + dy)
        val color = (if (seed.secondary) atmosphere.motifSecondary else atmosphere.motifPrimary)
            .copy(alpha = baseAlpha * envelope)
        rotate(degrees = seed.spinDeg * localT, pivot = pos) {
            drawFestivalParticle(holiday, pos, seed.sizeDp.dp.toPx(), color, rich = true)
        }
    }
}

private fun DrawScope.drawHeaderShowerMotifs(
    holiday: Holiday,
    atmosphere: HolidayAtmosphere,
    t: Float,
    darkTheme: Boolean,
) {
    val upward = holiday.driftsUpward()
    val baseAlpha = if (darkTheme) 0.62f else 0.50f
    ShowerSeeds.forEach { seed ->
        val startOffset = seed.phase * 0.45f
        val localT = ((t - startOffset) / (1f - startOffset)).coerceIn(0f, 1f)
        if (localT <= 0f || localT >= 1f) return@forEach
        val envelope = when {
            localT < 0.16f -> localT / 0.16f
            localT > 0.68f -> (1f - localT) / 0.32f
            else -> 1f
        }
        val eased = localT * (2f - localT)
        val sway = sin((localT * 2.6f + seed.phase * 7f) * PI.toFloat()) * seed.swayDp.dp.toPx()
        val startY = if (upward) size.height * (0.42f + seed.yFrac * 0.9f) else size.height * seed.yFrac * 0.6f
        val dy = (if (upward) -1f else 1f) * eased * seed.travelDp.dp.toPx()
        val pos = Offset(
            x = size.width * seed.xFrac + sway,
            y = startY + dy,
        )
        val radius = seed.sizeDp.dp.toPx() * (0.78f + 0.22f * envelope)
        val color = (if (seed.secondary) atmosphere.motifSecondary else atmosphere.motifPrimary)
            .copy(alpha = baseAlpha * envelope)
        rotate(degrees = seed.spinDeg * localT, pivot = pos) {
            drawFestivalParticle(holiday, pos, radius, color, rich = true)
        }
    }
}

private fun DrawScope.drawMedallionBurst(
    holiday: Holiday,
    atmosphere: HolidayAtmosphere,
    t: Float,
    strong: Boolean,
) {
    val center = Offset(size.width / 2f, size.height / 2f)
    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
    val envelope = when {
        t < 0.12f -> t / 0.12f
        t > 0.58f -> (1f - t) / 0.42f
        else -> 1f
    }
    // 1. Expanding dual-tone halo ripple ring around the medallion
    val ringStart = size.minDimension * 0.48f
    val ringEnd = size.minDimension * (if (strong) 0.92f else 0.76f)
    val ringRadius = ringStart + (ringEnd - ringStart) * eased
    drawCircle(
        color = atmosphere.motifPrimary.copy(alpha = (if (strong) 0.44f else 0.28f) * (1f - t)),
        radius = ringRadius,
        center = center,
        style = Stroke(width = (if (strong) 2.dp else 1.4.dp).toPx() * (1f - 0.5f * t)),
    )
    if (strong && t > 0.10f) {
        val innerT = ((t - 0.10f) / 0.90f).coerceIn(0f, 1f)
        val innerEased = 1f - (1f - innerT) * (1f - innerT)
        drawCircle(
            color = atmosphere.motifSecondary.copy(alpha = 0.34f * (1f - innerT)),
            radius = ringStart + (ringEnd * 0.84f - ringStart) * innerEased,
            center = center,
            style = Stroke(width = 1.2.dp.toPx()),
        )
    }

    // 2. Radial burst of holiday-specific motifs with gentle gravity arc
    val count = if (strong) 12 else 8
    val innerR = size.minDimension * 0.52f
    val outerR = size.minDimension * (if (strong) 0.94f else 0.78f)
    val gravityPx = (if (holiday.driftsUpward()) -4.dp else 5.dp).toPx() * t * t
    for (i in 0 until count) {
        val angle = (i.toDouble() / count) * 2.0 * PI - PI / 2.0 + (if (i % 2 == 0) 0.08 else -0.07)
        val dist = innerR + (outerR - innerR) * eased * (if (i % 2 == 0) 1f else 0.80f)
        val pos = Offset(
            x = center.x + (cos(angle) * dist).toFloat(),
            y = center.y + (sin(angle) * dist).toFloat() + gravityPx,
        )
        val radius = (if (i % 2 == 0) 4.8.dp else 3.4.dp).toPx() * (0.70f + 0.30f * (1f - eased * 0.35f))
        val color = (if (i % 2 == 0) atmosphere.motifPrimary else atmosphere.motifSecondary)
            .copy(alpha = (if (strong) 0.84f else 0.64f) * envelope)
        rotate(degrees = (if (i % 2 == 0) 28f else -24f) * t, pivot = pos) {
            drawFestivalParticle(holiday, pos, radius, color, rich = strong)
        }
    }
}

private fun DrawScope.drawFestivalParticle(
    holiday: Holiday,
    center: Offset,
    radius: Float,
    color: Color,
    rich: Boolean = false,
) {
    when (holiday) {
        Holiday.CHRISTMAS -> drawSnowflake(
            center = center,
            radius = radius,
            color = color,
            strokeWidth = (radius * 0.22f).coerceAtLeast(1f),
            branched = rich && radius >= 4.dp.toPx(),
        )

        Holiday.NEW_YEAR, Holiday.QIXI, Holiday.NATIONAL_DAY -> drawFourPointStar(center, radius, color)

        Holiday.SPRING_FESTIVAL -> drawDiamond(center, radius, color)

        Holiday.VALENTINE -> drawMiniHeart(center, radius, color)

        Holiday.LANTERN, Holiday.HALLOWEEN -> {
            drawCircle(color.copy(alpha = color.alpha * 0.34f), radius = radius * 1.55f, center = center)
            drawCircle(color, radius = radius * 0.72f, center = center)
        }

        Holiday.DRAGON_BOAT, Holiday.MID_AUTUMN -> drawPetal(center, radius, color)
    }
}

private fun DrawScope.drawSnowflake(
    center: Offset,
    radius: Float,
    color: Color,
    strokeWidth: Float,
    branched: Boolean = false,
) {
    for (i in 0 until 3) {
        val a = i * PI / 3.0
        val ux = cos(a).toFloat()
        val uy = sin(a).toFloat()
        val dx = ux * radius
        val dy = uy * radius
        drawLine(
            color = color,
            start = Offset(center.x - dx, center.y - dy),
            end = Offset(center.x + dx, center.y + dy),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round,
        )
        if (branched) {
            val branchLen = radius * 0.34f
            for (dir in listOf(-1f, 1f)) {
                val bx = center.x + ux * radius * 0.56f * dir
                val by = center.y + uy * radius * 0.56f * dir
                for (side in listOf(-0.62, 0.62)) {
                    val ba = a + side
                    drawLine(
                        color = color,
                        start = Offset(bx, by),
                        end = Offset(bx + (cos(ba) * branchLen).toFloat() * dir, by + (sin(ba) * branchLen).toFloat() * dir),
                        strokeWidth = strokeWidth * 0.8f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawFourPointStar(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val inner = radius * 0.30f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawDiamond(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.72f, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius * 0.72f, center.y)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawMiniHeart(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(center.x, center.y + radius * 0.85f)
        cubicTo(
            center.x - radius * 1.2f,
            center.y + radius * 0.1f,
            center.x - radius * 1.0f,
            center.y - radius * 0.95f,
            center.x,
            center.y - radius * 0.25f,
        )
        cubicTo(
            center.x + radius * 1.0f,
            center.y - radius * 0.95f,
            center.x + radius * 1.2f,
            center.y + radius * 0.1f,
            center.x,
            center.y + radius * 0.85f,
        )
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawPetal(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(center.x - radius * 0.82f, center.y + radius * 0.35f)
        quadraticTo(center.x - radius * 0.2f, center.y - radius * 0.92f, center.x + radius * 0.86f, center.y - radius * 0.35f)
        quadraticTo(center.x + radius * 0.25f, center.y + radius * 0.86f, center.x - radius * 0.82f, center.y + radius * 0.35f)
        close()
    }
    drawPath(path, color)
}

private const val AMBIENT_CYCLE_MILLIS = 12_000
private const val HEADER_SHOWER_MILLIS = 3_600
private const val EMBLEM_GESTURE_REST_MILLIS = 5_000L
private const val EMBLEM_GESTURE_ACTIVE_MILLIS = 1_400
private const val BURST_SWITCH_MILLIS = 720
private const val BURST_TAP_MILLIS = 960
