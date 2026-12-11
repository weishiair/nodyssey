package io.github.plaza.designsys.component

/**
 * Compose flings along AOSP's spline at `ViewConfiguration.getScrollFriction()` — the stock physics
 * and nothing else. Whatever damping ColorOS, HyperOS or OriginOS give `OverScroller` never reaches a
 * Compose list, so beside the system's own lists ours glide on with no resistance at all.
 */
internal actual val platformDampsReadingFling: Boolean = true
