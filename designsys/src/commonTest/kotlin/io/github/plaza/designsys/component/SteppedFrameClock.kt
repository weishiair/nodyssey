package io.github.plaza.designsys.component

import androidx.compose.runtime.MonotonicFrameClock

/**
 * A frame clock that hands out one frame per ask, so a spring or a decay in a test runs to its end.
 *
 * `TestMonotonicFrameClock` would be the obvious thing and it is a JVM artifact: Compose publishes it
 * for android and desktop only, and this file compiles for `iosArm64` as well. Nothing here needs
 * what that one adds — coordinating frames with the virtual clock matters when a test asserts
 * *mid*-animation, and these assert where the animation stopped. Springs and decays both settle in a
 * finite duration, so the loop ends on its own.
 */
internal class SteppedFrameClock : MonotonicFrameClock {
    private var nanos = 0L

    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
        nanos += FRAME_NANOS
        return onFrame(nanos)
    }

    private companion object {
        /** 60fps, which is what the springs are tuned against. */
        const val FRAME_NANOS = 16_666_667L
    }
}
