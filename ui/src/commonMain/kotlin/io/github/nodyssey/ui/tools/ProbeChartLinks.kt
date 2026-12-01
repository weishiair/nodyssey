package io.github.nodyssey.ui.tools

internal data class ProbeChartPoint(val time: Long, val value: Double?)

internal data class ProbeChartLink(val from: ProbeChartPoint, val to: ProbeChartPoint, val acrossGap: Boolean)

internal fun probeChartLinks(points: List<ProbeChartPoint>, interval: Long?): List<ProbeChartLink> {
    val cadence = interval ?: run {
        val gaps = points.zipWithNext { first, next -> next.time - first.time }
            .filter { it > 0L }
            .sorted()
        val typical = gaps.takeIf { it.size >= 2 }?.let { it[(it.size - 1) / 2] } ?: 0L
        maxOf(60_000L, typical)
    }
    val maximumGap = cadence * 3
    return buildList {
        var previous: ProbeChartPoint? = null
        var missed = false
        for (point in points) {
            if (point.value == null) {
                missed = true
                continue
            }
            previous?.let { prior ->
                add(ProbeChartLink(prior, point, missed || point.time - prior.time > maximumGap))
            }
            previous = point
            missed = false
        }
    }
}
