package io.github.plaza.designsys.component

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.MotionDurationScale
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
 */
@Composable
fun rememberReadingFlingBehavior(): FlingBehavior {
    val friction = LocalReadingFlingFriction.current
    if (!platformDampsReadingFling || friction <= ReadingFlingFriction.STANDARD) return ScrollableDefaults.flingBehavior()
    val density = LocalDensity.current.density
    return remember(density, friction) { ReadingFlingBehavior(readingFlingDecay(density, friction)) }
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

/** The reader's 滚动阻尼, provided by the app from its settings. */
val LocalReadingFlingFriction = staticCompositionLocalOf { ReadingFlingFriction.MODERATE }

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
