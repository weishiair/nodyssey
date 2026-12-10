package io.github.plaza.designsys.component

/**
 * Compose flings along AOSP's spline at `ViewConfiguration.getScrollFriction()` — the stock physics
 * and nothing else. Whatever damping ColorOS, HyperOS or OriginOS give `OverScroller` never reaches a
 * Compose list, so beside the system's own lists ours glide on with no resistance at all.
 *
 * 1.8× the friction ends a fling after about 65% of the stock distance and time: a mid-speed flick of
 * 5,000 px/s on a 2.75× screen travels 356dp over 0.56s rather than 549dp over 0.86s.
 */
internal actual val platformReadingFlingFriction: Float? = 1.8f
