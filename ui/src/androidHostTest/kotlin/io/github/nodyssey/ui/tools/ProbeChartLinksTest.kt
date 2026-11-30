package io.github.nodyssey.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeChartLinksTest {
    @Test
    fun `isolated successes stay connected across failures and only measured intervals are solid`() {
        val first = ProbeChartPoint(0, 18.0)
        val second = ProbeChartPoint(10_000, 22.0)
        val third = ProbeChartPoint(30_000, 26.0)
        val fourth = ProbeChartPoint(40_000, 0.0)
        val last = ProbeChartPoint(160_000, 30.0)
        val points = listOf(first, second, ProbeChartPoint(20_000, null), third, fourth, last)

        assertEquals(
            listOf(
                ProbeChartLink(first, second, acrossGap = false),
                ProbeChartLink(second, third, acrossGap = true),
                ProbeChartLink(third, fourth, acrossGap = false),
                ProbeChartLink(fourth, last, acrossGap = true),
            ),
            probeChartLinks(points, interval = 10_000),
        )
    }

    @Test
    fun `one answer and surrounding timeouts do not invent a segment`() {
        val points = listOf(ProbeChartPoint(0, null), ProbeChartPoint(10_000, 25.0), ProbeChartPoint(20_000, null))
        assertTrue(probeChartLinks(points, interval = 10_000).isEmpty())
    }
}
