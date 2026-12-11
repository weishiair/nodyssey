package io.github.plaza.designsys.component

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The fling for a list that is read through — 首页, a thread, an inbox — rather than one that is
 * operated, like 设置.
 *
 * Where the platform damps reading lists ([readingFlingDampingConfigurable]), the platform's own
 * spline is kept and only made to decelerate harder, by [LocalReadingFlingFriction]: the list leaves
 * the finger at the finger's speed and comes to rest sooner, which is what damping is. Scaling the
 * release speed down instead would shorten the glide as well, but as a visible brake the moment the
 * finger lifts. Everywhere else — and at [ReadingFlingFriction.STANDARD] — this is
 * [ScrollableDefaults.flingBehavior] untouched, which on iOS is UIKit's deceleration.
 *
 * The level and the wheel-or-finger question both come from [ProvideReadingFling] above.
 */
@Composable
fun rememberReadingFlingBehavior(): FlingBehavior {
    val friction = LocalReadingFlingFriction.current
    val default = ScrollableDefaults.flingBehavior()
    if (!platformDampsReadingFling || friction <= ReadingFlingFriction.STANDARD) return default
    val density = LocalDensity.current.density
    val damped = remember(density, friction) { ReadingFlingBehavior(readingFlingDecay(density, friction)) }
    return if (LocalReadingScrollInput.current?.fromWheel == true) default else damped
}

/**
 * Puts 滚动阻尼 into force for [content] at [friction], one of [ReadingFlingFriction]'s levels, and
 * watches where its scrolls come from so that a mouse wheel is left without a fling.
 *
 * Compose ends a wheel's scroll with no fling under its own default and with one under every other
 * [FlingBehavior] — a pager has to snap — and tells them apart by an internal interface,
 * `ScrollableDefaultFlingBehavior`, that a fling outside foundation cannot implement. Nor can a
 * fling that declines to move stand in for it: by the time one is asked, foundation has offered the
 * speed to the nested-scroll parents, and it tells them the fling is over afterwards — which is
 * when 首页's top bar snaps to an end. So while the latest scroll is a wheel's, a reading list is
 * handed the default itself, and the wheel is skipped as it is at [ReadingFlingFriction.STANDARD].
 *
 * A wheel's scroll is a [PointerEventType.Scroll], which is how foundation recognises one too, and
 * every fling the reader throws by hand ends a drag, which only starts once a pointer has gone down
 * and moved past touch slop. A press alone is not one: a tap on the top bar while the wheel's
 * scroll is still running would otherwise hand that scroll the damped fling just before it ends.
 * Watching for both here, on the Initial pass and consuming nothing, says which of the two came
 * last. Changing hands recomposes whatever asked for the fling, once per switch from wheel to
 * finger or back, which lands a frame or more before either can end. Only this window's pointer
 * events pass through here, so a reading list put in a dialog would go by whatever this window saw
 * last. Drop all of it once foundation makes that interface public.
 */
@Composable
fun ProvideReadingFling(
    friction: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val input = remember { ReadingScrollInput() }
    CompositionLocalProvider(
        LocalReadingFlingFriction provides friction,
        LocalReadingScrollInput provides input,
    ) {
        Box(
            modifier = if (!platformDampsReadingFling) {
                modifier
            } else {
                modifier.pointerInput(input) {
                    val downAt = mutableMapOf<PointerId, Offset>()
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type == PointerEventType.Scroll) input.fromWheel = true
                            for (change in event.changes) {
                                when {
                                    change.changedToDownIgnoreConsumed() -> downAt[change.id] = change.position

                                    !change.pressed -> downAt.remove(change.id)

                                    else -> {
                                        val from = downAt[change.id] ?: continue
                                        if ((change.position - from).getDistance() > viewConfiguration.touchSlop) {
                                            input.fromWheel = false
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
        ) {
            content()
        }
    }
}

/**
 * 滚动阻尼's levels, as multiples of the platform's own fling friction.
 *
 * Distance and time both go as friction^-0.74, so [MODERATE] ends a fling after about 65% of the
 * stock glide and [STRONG] after about 52%: a mid-speed flick of 5,000 px/s on a 2.75× screen travels
 * 549dp over 0.86s at [STANDARD], 356dp over 0.56s at [MODERATE] and 288dp over 0.45s at [STRONG].
 */
object ReadingFlingFriction {
    const val STANDARD = 1f
    const val MODERATE = 1.8f
    const val STRONG = 2.4f
}

/** The reader's 滚动阻尼, provided by [ProvideReadingFling] from the app's settings. */
internal val LocalReadingFlingFriction = staticCompositionLocalOf { ReadingFlingFriction.MODERATE }

/** Whether the reader's latest scroll came from a mouse wheel; kept by [ProvideReadingFling]. */
internal class ReadingScrollInput {
    var fromWheel by mutableStateOf(false)
}

internal val LocalReadingScrollInput = staticCompositionLocalOf<ReadingScrollInput?> { null }

/** Whether 滚动阻尼 means anything here — false where the platform's own fling is the one to keep. */
val readingFlingDampingConfigurable: Boolean
    get() = platformDampsReadingFling

internal expect val platformDampsReadingFling: Boolean

/**
 * The platform's fling spline at [friction] times the platform's friction.
 *
 * `splineBasedDecay` has no friction parameter — it reads `ViewConfiguration.getScrollFriction()`
 * once — but its calculator only ever uses that friction multiplied by the screen density, so a
 * density scaled by [friction] *is* that friction, with the spline's shape and its starting speed
 * left alone. `ReadingFlingTest` is what notices if a Compose bump makes the density mean anything
 * else; take the parameter instead the day `splineBasedDecay` grows one.
 */
internal fun readingFlingDecay(density: Float, friction: Float): DecayAnimationSpec<Float> =
    splineBasedDecay(Density(density * friction))

/**
 * [ScrollableDefaults.flingBehavior]'s own loop, around a different decay.
 *
 * Hand-rolled because foundation 1.13 has no public fling that accepts a decay:
 * `ScrollableDefaults.flingBehavior()` takes no parameters and `DefaultFlingBehavior` is internal.
 * Delete this class, keeping [readingFlingDecay], once either changes.
 */
internal class ReadingFlingBehavior(private val decay: DecayAnimationSpec<Float>) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) <= 1f) return initialVelocity
        // A fling carries on the reader's own motion, so — like the default's — it ignores the
        // animator duration scale that slows or removes the app's animations.
        return withContext(UnscaledFling) {
            var velocityLeft = initialVelocity
            var lastValue = 0f
            val animation = AnimationState(initialValue = 0f, initialVelocity = initialVelocity)
            try {
                animation.animateDecay(decay) {
                    val delta = value - lastValue
                    val consumed = scrollBy(delta)
                    lastValue = value
                    velocityLeft = velocity
                    // The list ran out. Stop, and hand the speed that is left to the nested-scroll
                    // parents: the header that folds back down, the refresh behind it.
                    if (abs(delta - consumed) > 0.5f) cancelAnimation()
                }
            } catch (_: CancellationException) {
                // What the default fling does too: a list taken away mid-fling still reports the speed
                // it had, so its parents run their own settle. The job stays cancelled regardless, and
                // the next suspension point of whoever started the fling sees that.
                velocityLeft = animation.velocity
            }
            velocityLeft
        }
    }
}

private object UnscaledFling : MotionDurationScale {
    override val scaleFactor: Float = 1f
}
