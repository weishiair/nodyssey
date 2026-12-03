package io.github.plaza.designsys.image

/** Exclusive frame ends, measured from a shared monotonic epoch. */
internal class FrameTimeline(durationsMs: List<Int>) {
    private val ends = durationsMs.runningFold(0L) { total, duration ->
        require(duration > 0)
        total + duration
    }.drop(1)
    private val period = ends.last()

    fun frameIndexAt(elapsedMs: Long): Int {
        val index = ends.binarySearch(elapsedMs % period + 1)
        return if (index >= 0) index else -index - 1
    }

    fun remainingMsInFrame(elapsedMs: Long): Long = ends[frameIndexAt(elapsedMs)] - elapsedMs % period
}
