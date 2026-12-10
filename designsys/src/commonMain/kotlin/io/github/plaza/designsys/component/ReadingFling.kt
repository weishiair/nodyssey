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
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The fling for a list that is read through — 首页, a thread, an inbox — rather than one that is
 * operated, like 设置.
 *
 * Where [platformReadingFlingFriction] names a friction, the platform's own spline is kept and only
 * made to decelerate harder: the list leaves the finger at the finger's speed and comes to rest
 * sooner, which is what damping is. Scaling the release speed down instead would shorten the glide
 * as well, but as a visible brake the moment the finger lifts. Everywhere else this is
 * [ScrollableDefaults.flingBehavior] untouched, which on iOS is UIKit's deceleration.
 */
@Composable
fun rememberReadingFlingBehavior(): FlingBehavior {
    val friction = platformReadingFlingFriction ?: return ScrollableDefaults.flingBehavior()
    val density = LocalDensity.current.density
    return remember(density, friction) { ReadingFlingBehavior(readingFlingDecay(density, friction)) }
}

/**
 * How many times the platform's own fling friction a reading list decelerates with, or null to leave
 * the platform's fling as it is.
 */
internal expect val platformReadingFlingFriction: Float?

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
            AnimationState(initialValue = 0f, initialVelocity = initialVelocity).animateDecay(decay) {
                val delta = value - lastValue
                val consumed = scrollBy(delta)
                lastValue = value
                velocityLeft = velocity
                // The list ran out. Stop, and hand the speed that is left to the nested-scroll
                // parents: the header that folds back down, the refresh behind it.
                if (abs(delta - consumed) > 0.5f) cancelAnimation()
            }
            velocityLeft
        }
    }
}

private object UnscaledFling : MotionDurationScale {
    override val scaleFactor: Float = 1f
}
