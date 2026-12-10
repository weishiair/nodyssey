package io.github.plaza.designsys.component

import androidx.compose.animation.core.DecayAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.getVelocityFromNanos
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * What a reading list's fling does with the reader's flick, against the platform's own.
 *
 * Damping is easy to get in a way that feels wrong: the flick can be shortened just as well by
 * handing the list less speed than the finger had, and then the list brakes visibly the instant the
 * finger lifts. And the friction reaches the spline through its density, which only stays a friction
 * as long as Compose's calculator multiplies the two — a bump that changed that would quietly put the
 * undamped glide back with nothing failing to compile.
 *
 * On the desktop JVM rather than in `commonTest`: the Android host tests stub `ViewConfiguration`,
 * which the spline reads its base friction from, and everything asserted here is relative to that
 * base, whichever platform supplies it.
 */
class ReadingFlingTest {
    private val density = 2.75f
    private val release = 5_000f

    @Test
    fun `a reading fling leaves at the finger's speed and comes to rest sooner`() {
        val stock = DecayAnimation(splineBasedDecay(Density(density)), Float.VectorConverter, 0f, release)
        val reading = DecayAnimation(readingFlingDecay(density, FRICTION), Float.VectorConverter, 0f, release)

        assertEquals(1f, reading.getVelocityFromNanos(0L) / stock.getVelocityFromNanos(0L), 0.01f)
        // Distance and time both go as friction^(-1/(D-1)), D being the spline's deceleration rate:
        // 0.65 of the stock at 1.8×.
        assertEquals(0.65f, reading.targetValue / stock.targetValue, 0.02f)
        assertEquals(0.65f, reading.durationNanos.toFloat() / stock.durationNanos, 0.02f)
    }

    /**
     * The speed a list cannot use is what its nested-scroll parents run on: 个人空间's header folds
     * back down on it once the list is at its top, and the app bar settles with it. A fling that ate
     * its remainder would leave both stranded wherever the list happened to stop.
     */
    @Test
    fun `a fling that runs out of list hands up the speed it has left`() = runTest {
        val list = BoundedScroll(room = 300f)

        val left =
            withContext(SteppedFrameClock()) {
                with(ReadingFlingBehavior(readingFlingDecay(density, FRICTION))) { list.performFling(release) }
            }

        assertEquals(300f, list.scrolled, 0.5f)
        assertTrue(left > 0f && left < release, "left $left")
    }

    /**
     * The same hand-off when the list leaves composition mid-fling: the frame clock it was waiting on
     * goes with it and throws, while the gesture that started the fling is still running. The default
     * fling reports what speed it had then; one that let the exception through left every parent's
     * own settle unrun.
     */
    @Test
    fun `a fling whose list goes away midway still reports the speed it had`() = runTest {
        // Caught by hand: a CancellationException escaping into `runTest` reads as the test being
        // cancelled rather than failed, and the assertion below would never run.
        val outcome =
            runCatching {
                withContext(VanishingFrameClock(frames = 3)) {
                    with(ReadingFlingBehavior(readingFlingDecay(density, FRICTION))) {
                        BoundedScroll(room = Float.MAX_VALUE).performFling(release)
                    }
                }
            }
        val left = outcome.getOrElse { fail("the fling let ${it::class.simpleName} through") }

        assertTrue(left > 0f && left < release, "left $left")
    }

    /** Hands out [frames] frames, then fails the way a disposed composition's clock does. */
    private class VanishingFrameClock(private val frames: Int) : MonotonicFrameClock {
        private var handedOut = 0

        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            if (++handedOut > frames) throw CancellationException("composition disposed")
            return onFrame(handedOut * 16_666_667L)
        }
    }

    private class BoundedScroll(private val room: Float) : ScrollScope {
        var scrolled = 0f

        override fun scrollBy(pixels: Float): Float {
            val taken = pixels.coerceAtMost(room - scrolled)
            scrolled += taken
            return taken
        }
    }

    private companion object {
        const val FRICTION = ReadingFlingFriction.MODERATE
    }
}
