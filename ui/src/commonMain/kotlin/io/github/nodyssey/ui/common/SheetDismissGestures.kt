package io.github.nodyssey.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.component.PlatformHaptics
import io.github.plaza.designsys.component.rememberPlatformHaptics
import kotlin.math.abs

/**
 * Single-handed dismiss gestures for an iOS native large sheet hosting a Compose list, where UIKit's
 * `UISheetPresentationController` cannot coordinate nested scrolling with Compose's `LazyColumn`:
 *
 * 1. Full-content swipe toward the trailing edge (matching iOS's full-screen back habit).
 * 2. Trailing-edge inward swipe starting within [edgeZoneWidth] (28dp by default) for right-handed
 *    one-hand reach.
 * 3. Pull-down when the hosted list was already stationary at the top at pointer-down and has not
 *    scrolled during this gesture.
 *
 * Opt-in per sheet: never alters UIKit's presentation/dismissal animation, never translates
 * `sheet.view`, and routes every accepted gesture through [onDismiss] at most once per gesture.
 */
@Composable
internal fun Modifier.sheetDismissGestures(
    enabled: Boolean,
    isAtTop: () -> Boolean,
    onDismiss: () -> Unit,
    haptics: PlatformHaptics = rememberPlatformHaptics(),
    edgeZoneWidth: Dp = SHEET_DISMISS_EDGE_ZONE,
): Modifier {
    if (!enabled) return this
    val witness = remember { SheetScrollWitness() }
    val latestIsAtTop by rememberUpdatedState(isAtTop)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val latestHaptics by rememberUpdatedState(haptics)
    val layoutDirection by rememberUpdatedState(LocalLayoutDirection.current)
    return this
        .nestedScroll(witness)
        .pointerInput(witness, edgeZoneWidth) {
            detectSheetDismissGesture(
                witness = witness,
                isAtTop = { latestIsAtTop() },
                isRtl = { layoutDirection == LayoutDirection.Rtl },
                edgeZoneWidthPx = edgeZoneWidth.toPx(),
                onThresholdReached = { latestHaptics.toggle() },
                onDismiss = { latestOnDismiss() },
            )
        }
}

private enum class SheetDismissDirection {
    SWIPE_TRAILING,
    EDGE_SWIPE_LEADING,
    PULL_DOWN,
}

private suspend fun PointerInputScope.detectSheetDismissGesture(
    witness: SheetScrollWitness,
    isAtTop: () -> Boolean,
    isRtl: () -> Boolean,
    edgeZoneWidthPx: Float,
    onThresholdReached: () -> Unit,
    onDismiss: () -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false)
    witness.reset()
    val startedAtTop = isAtTop()
    val sign = if (isRtl()) -1f else 1f
    val inTrailingEdgeZone =
        if (isRtl()) {
            down.position.x <= edgeZoneWidthPx
        } else {
            down.position.x >= size.width - edgeZoneWidthPx
        }
    val velocity = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }

    // Deciding phase on Main pass: children (vertical list, horizontal code blocks/tables,
    // long-press selection, drag handles) inspect each move first.
    var travelled = Offset.Zero
    var lockedPosition = Offset.Zero
    var locked: SheetDismissDirection? = null
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        if (!change.pressed || event.changes.count { it.pressed } > 1) return@awaitEachGesture
        travelled += change.positionChangeIgnoreConsumed()
        velocity.addPosition(change.uptimeMillis, change.position)
        if (witness.scrolled) return@awaitEachGesture
        if (change.uptimeMillis - down.uptimeMillis > viewConfiguration.longPressTimeoutMillis) {
            return@awaitEachGesture
        }

        // Match Compose scrollers' per-axis touchSlop so diagonal starts cannot claim the drag
        // before horizontalScroll / LazyColumn have crossed touchSlop on their own axis.
        val axisTravel = maxOf(abs(travelled.x), abs(travelled.y))
        if (axisTravel < viewConfiguration.touchSlop) continue

        val candidate =
            resolveDismissDirection(
                travelled = travelled,
                sign = sign,
                inTrailingEdgeZone = inTrailingEdgeZone,
                startedAtTop = startedAtTop,
            ) ?: return@awaitEachGesture

        // Yield to any child that already consumed this move unless it reported matching scroll
        // leftover at its boundary (e.g., horizontal scroller at start/end, LazyColumn at top).
        if (change.isConsumed) {
            val matchingLeftover =
                when (candidate) {
                    SheetDismissDirection.SWIPE_TRAILING -> witness.horizontalLeftoverSign * sign > 0f
                    SheetDismissDirection.EDGE_SWIPE_LEADING -> witness.horizontalLeftoverSign * sign < 0f
                    SheetDismissDirection.PULL_DOWN -> witness.verticalDownLeftover
                }
            if (!matchingLeftover) {
                if (axisTravel > viewConfiguration.touchSlop * NON_SCROLL_CONSUMED_ABORT_FACTOR) {
                    return@awaitEachGesture
                }
                continue
            }
        }

        change.consume()
        lockedPosition = change.position
        locked = candidate
        break
    }

    val direction = locked
    val start = down.position
    val widthDp = size.width / density
    val armedDistanceDp =
        when (direction) {
            SheetDismissDirection.SWIPE_TRAILING,
            SheetDismissDirection.EDGE_SWIPE_LEADING,
            -> (widthDp * HORIZONTAL_ARMED_WIDTH_FRACTION).coerceIn(MIN_HORIZONTAL_ARMED_DP, MAX_HORIZONTAL_ARMED_DP)

            SheetDismissDirection.PULL_DOWN -> PULL_DOWN_ARMED_DP
        }
    val minFlickDistanceDp =
        when (direction) {
            SheetDismissDirection.SWIPE_TRAILING,
            SheetDismissDirection.EDGE_SWIPE_LEADING,
            -> HORIZONTAL_MIN_FLICK_DP

            SheetDismissDirection.PULL_DOWN -> PULL_DOWN_MIN_FLICK_DP
        }
    val minFlickSpeedDpPerSec =
        when (direction) {
            SheetDismissDirection.SWIPE_TRAILING,
            SheetDismissDirection.EDGE_SWIPE_LEADING,
            -> HORIZONTAL_MIN_FLICK_SPEED_DP_PER_SEC

            SheetDismissDirection.PULL_DOWN -> PULL_DOWN_MIN_FLICK_SPEED_DP_PER_SEC
        }

    fun projectedDistanceDp(position: Offset): Float {
        val delta = position - start
        val rawPx =
            when (direction) {
                SheetDismissDirection.SWIPE_TRAILING -> delta.x * sign
                SheetDismissDirection.EDGE_SWIPE_LEADING -> -delta.x * sign
                SheetDismissDirection.PULL_DOWN -> delta.y
            }
        return rawPx / density
    }

    var peakDistanceDp = projectedDistanceDp(lockedPosition).coerceAtLeast(0f)
    var hapticFired = false
    if (peakDistanceDp >= armedDistanceDp) {
        hapticFired = true
        onThresholdReached()
    }

    // Claimed phase on Initial pass: take ownership so child presses or boundary overscroll release.
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        if (event.changes.count { it.pressed } > 1) {
            event.changes.forEach { it.consume() }
            return@awaitEachGesture
        }
        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
        // Distinguish a normal finger lift from a system cancellation (pressed == false && isConsumed == true)
        // before consuming the event for downstream children.
        val releasedNormally = change.changedToUp()
        event.changes.forEach { it.consume() }
        velocity.addPosition(change.uptimeMillis, change.position)

        val distanceDp = projectedDistanceDp(change.position)
        if (distanceDp > peakDistanceDp) peakDistanceDp = distanceDp

        if (!hapticFired && distanceDp >= armedDistanceDp) {
            hapticFired = true
            onThresholdReached()
        }

        if (!change.pressed) {
            if (!releasedNormally) return@awaitEachGesture
            val rawVelocity = velocity.calculateVelocity()
            val speedPxPerSec =
                when (direction) {
                    SheetDismissDirection.SWIPE_TRAILING -> rawVelocity.x * sign
                    SheetDismissDirection.EDGE_SWIPE_LEADING -> -rawVelocity.x * sign
                    SheetDismissDirection.PULL_DOWN -> rawVelocity.y
                }
            val speedDpPerSec = speedPxPerSec / density
            if (
                shouldDismissSheet(
                    distanceDp = distanceDp,
                    peakDistanceDp = peakDistanceDp,
                    speedDpPerSec = speedDpPerSec,
                    armedDistanceDp = armedDistanceDp,
                    minFlickDistanceDp = minFlickDistanceDp,
                    minFlickSpeedDpPerSec = minFlickSpeedDpPerSec,
                )
            ) {
                onDismiss()
            }
            return@awaitEachGesture
        }
    }
}

private fun resolveDismissDirection(
    travelled: Offset,
    sign: Float,
    inTrailingEdgeZone: Boolean,
    startedAtTop: Boolean,
): SheetDismissDirection? {
    val towardsTrailing = travelled.x * sign
    val absX = abs(travelled.x)
    val absY = abs(travelled.y)
    return when {
        towardsTrailing > 0f && absY <= towardsTrailing * HORIZONTAL_AXIS_RATIO -> {
            SheetDismissDirection.SWIPE_TRAILING
        }

        inTrailingEdgeZone && towardsTrailing < 0f && absY <= (-towardsTrailing) * HORIZONTAL_AXIS_RATIO -> {
            SheetDismissDirection.EDGE_SWIPE_LEADING
        }

        startedAtTop && travelled.y > 0f && absX <= travelled.y * VERTICAL_AXIS_RATIO -> {
            SheetDismissDirection.PULL_DOWN
        }

        else -> null
    }
}

/**
 * Release decision for a non-interactive (no live sheet translation) dismiss gesture.
 *
 * Unlike [shouldComplete] on navigation back, a fast flick must still travel at least
 * [minFlickDistanceDp] so short rapid touches cannot dismiss the sheet by accident. Pulling back
 * by [reversalCancelDp] from [peakDistanceDp] or flicking backward cancels the dismiss.
 */
internal fun shouldDismissSheet(
    distanceDp: Float,
    peakDistanceDp: Float,
    speedDpPerSec: Float,
    armedDistanceDp: Float,
    minFlickDistanceDp: Float,
    minFlickSpeedDpPerSec: Float,
    reversalCancelDp: Float = SHEET_DISMISS_REVERSAL_CANCEL_DP,
    cancelSpeedDpPerSec: Float = SHEET_DISMISS_CANCEL_SPEED_DP_PER_SEC,
): Boolean {
    if (peakDistanceDp - distanceDp >= reversalCancelDp) return false
    if (speedDpPerSec <= cancelSpeedDpPerSec) return false
    if (distanceDp >= armedDistanceDp) return true
    return distanceDp >= minFlickDistanceDp && speedDpPerSec >= minFlickSpeedDpPerSec
}

/**
 * Tracks whether any child scroller under the finger actually scrolled during the current user
 * drag, or reported unconsumed boundary leftover along horizontal / downward axes.
 */
internal class SheetScrollWitness : NestedScrollConnection {
    var scrolled = false
        private set
    var horizontalLeftoverSign = 0f
        private set
    var verticalDownLeftover = false
        private set

    fun reset() {
        scrolled = false
        horizontalLeftoverSign = 0f
        verticalDownLeftover = false
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (consumed.x != 0f || consumed.y != 0f) scrolled = true
        if (available.x != 0f) horizontalLeftoverSign = available.x
        if (available.y > 0f) verticalDownLeftover = true
        return Offset.Zero
    }
}

internal val SHEET_DISMISS_EDGE_ZONE = 28.dp

private const val HORIZONTAL_AXIS_RATIO = 0.8f
private const val VERTICAL_AXIS_RATIO = 0.7f
private const val HORIZONTAL_ARMED_WIDTH_FRACTION = 0.25f
private const val MIN_HORIZONTAL_ARMED_DP = 80f
private const val MAX_HORIZONTAL_ARMED_DP = 96f
private const val HORIZONTAL_MIN_FLICK_DP = 52f
private const val HORIZONTAL_MIN_FLICK_SPEED_DP_PER_SEC = 320f
private const val PULL_DOWN_ARMED_DP = 96f
private const val PULL_DOWN_MIN_FLICK_DP = 60f
private const val PULL_DOWN_MIN_FLICK_SPEED_DP_PER_SEC = 360f
private const val SHEET_DISMISS_REVERSAL_CANCEL_DP = 24f
private const val SHEET_DISMISS_CANCEL_SPEED_DP_PER_SEC = -30f
private const val NON_SCROLL_CONSUMED_ABORT_FACTOR = 3f
