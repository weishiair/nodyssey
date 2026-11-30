package io.github.nodyssey.ui.tools

import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `low CPU peaks scale into readable bands instead of flatlining at 100 percent`() {
        assertEquals(5.0, chartCeiling(1.2, ProbeChartMetric.CPU), 0.0)
        assertEquals(10.0, chartCeiling(8.4, ProbeChartMetric.CPU), 0.0)
        assertEquals(25.0, chartCeiling(19.0, ProbeChartMetric.CPU), 0.0)
        assertEquals(50.0, chartCeiling(41.0, ProbeChartMetric.CPU), 0.0)
        assertEquals(100.0, chartCeiling(73.0, ProbeChartMetric.CPU), 0.0)
        assertEquals(200.0, chartCeiling(135.0, ProbeChartMetric.LATENCY), 0.0)
    }

    @Test
    fun `adjacent eight-minute Monitor 24h buckets remain solid when interval matches bucket width`() {
        val first = ProbeChartPoint(0L, 14.0)
        val second = ProbeChartPoint(480_000L, 16.5)
        assertEquals(
            listOf(ProbeChartLink(first, second, acrossGap = false)),
            probeChartLinks(listOf(first, second), interval = 480_000L),
        )
    }

    @Test
    fun `duplicate latency target names resolve cleanly by targetId`() {
        val series = listOf(
            ProbeLatencyHistory(targetId = 1L, name = "Tokyo", records = emptyList(), intervalMillis = 60_000L),
            ProbeLatencyHistory(targetId = 2L, name = "Tokyo", records = emptyList(), intervalMillis = 60_000L),
        )
        assertEquals(2L, resolveLatencySeries(series, selectedTargetId = 2L, selectedTargetName = "Tokyo")?.targetId)
        assertEquals(1L, resolveLatencySeries(series, selectedTargetId = null, selectedTargetName = "tokyo")?.targetId)
        assertEquals(1L, resolveLatencySeries(series, selectedTargetId = 99L, selectedTargetName = "Tokyo")?.targetId)
    }

    @Test
    fun `nearestLatencySampleAt matches closest sample within tolerance and rejects distant points`() {
        val records = listOf(
            ProbeLatencyRecord(60_000L, 158),
            ProbeLatencyRecord(120_000L, 169),
            ProbeLatencyRecord(300_000L, 210),
        )
        assertEquals(169, nearestLatencySampleAt(records, targetTime = 135_000L, toleranceMillis = 60_000L)?.milliseconds)
        assertNull(nearestLatencySampleAt(records, targetTime = 210_000L, toleranceMillis = 60_000L))
    }
}
