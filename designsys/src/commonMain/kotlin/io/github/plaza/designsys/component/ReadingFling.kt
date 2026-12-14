package io.github.plaza.designsys.component

import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** The fling for a list that is read through — 首页, a thread, an inbox — rather than operated. */
@Composable
fun rememberReadingFlingBehavior(): FlingBehavior =
    LocalReadingFlingBehavior.current ?: ScrollableDefaults.flingBehavior()

/**
 * Apply [friction] to reading lists without replacing Compose's default fling, which skips the
 * entire nested fling sequence for a mouse wheel. On Android its spline uses density multiplied
 * by scroll friction, and [ScrollableDefaults.flingBehavior] has no friction parameter. Provide
 * scaled density only while creating the fling; layout, fonts and gestures use the real density.
 */
@Composable
fun ProvideReadingFling(friction: Float, content: @Composable () -> Unit) {
    if (!platformDampsReadingFling) {
        content()
        return
    }

    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density * friction, density.fontScale)) {
        val flingBehavior = if (friction == ReadingFlingFriction.STANDARD) null else ScrollableDefaults.flingBehavior()
        CompositionLocalProvider(
            LocalDensity provides density,
            LocalReadingFlingBehavior provides flingBehavior,
            content = content,
        )
    }
}

/**
 * 滚动阻尼's levels, as multiples of the platform's fling friction. The same flick travels about
 * 65% of the standard distance at [MODERATE] and 52% at [STRONG].
 */
object ReadingFlingFriction {
    const val STANDARD = 1f
    const val MODERATE = 1.8f
    const val STRONG = 2.4f
}

private val LocalReadingFlingBehavior = staticCompositionLocalOf<FlingBehavior?> { null }

/** Whether 滚动阻尼 is available; iOS and desktop keep their platform's default fling. */
val readingFlingDampingConfigurable: Boolean
    get() = platformDampsReadingFling

internal expect val platformDampsReadingFling: Boolean
