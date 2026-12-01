package io.github.nodyssey.ui.tools

import io.github.nodyssey.data.probe.ProbeLatency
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
    fun `duplicate latency target names resolve cleanly by targetId and reject ambiguous ID-less selections`() {
        val series = listOf(
            ProbeLatencyHistory(targetId = 1L, name = "Tokyo", records = emptyList(), intervalMillis = 60_000L),
            ProbeLatencyHistory(targetId = 2L, name = "Tokyo", records = emptyList(), intervalMillis = 60_000L),
        )
        assertEquals(2L, resolveLatencySeries(series, selectedTargetId = 2L, selectedTargetName = "Tokyo")?.targetId)
        assertNull(resolveLatencySeries(series, selectedTargetId = null, selectedTargetName = "tokyo"))
        assertNull(resolveLatencySeries(series, selectedTargetId = 99L, selectedTargetName = "Tokyo"))
        assertEquals(1L, resolveLatencySeries(series, selectedTargetId = null, selectedTargetName = null)?.targetId)

        val uniqueSeries = listOf(
            ProbeLatencyHistory(targetId = 1L, name = "Tokyo", records = emptyList(), intervalMillis = 60_000L),
            ProbeLatencyHistory(targetId = 2L, name = "Singapore", records = emptyList(), intervalMillis = 60_000L),
        )
        assertEquals(1L, resolveLatencySeries(uniqueSeries, selectedTargetId = null, selectedTargetName = "tokyo")?.targetId)

        // matchLatencyHistory must strictly honor targetId and reject ambiguous duplicate names without ID.
        assertEquals(2L, matchLatencyHistory(ProbeLatency("Tokyo", 20, 0.0, targetId = 2L), series)?.targetId)
        assertNull(matchLatencyHistory(ProbeLatency("Tokyo", 20, 0.0, targetId = 99L), series))
        assertNull(matchLatencyHistory(ProbeLatency("Tokyo", 20, 0.0, targetId = null), series))
    }

    @Test
    fun `nearestLatencySampleAt rejects arbitrary future points, preserves timeouts, and separates link gap from scrub tolerance`() {
        val records = listOf(
            ProbeLatencyRecord(60_000L, 158),
            ProbeLatencyRecord(120_000L, null),
            ProbeLatencyRecord(300_000L, 210),
        )
        // Explicit timeout at 120s is preserved as a null-latency sample rather than skipped.
        val timeoutSample = nearestLatencySampleAt(records, targetTime = 120_000L, toleranceMillis = 60_000L)
        assertEquals(120_000L, timeoutSample?.timestamp)
        assertNull(timeoutSample?.milliseconds)

        // Future sample 50s ahead is outside the 10s jitter window and must not be pulled backward.
        assertEquals(60_000L, nearestLatencySampleAt(records, targetTime = 70_000L, toleranceMillis = 60_000L)?.timestamp)
        assertNull(nearestLatencySampleAt(records, targetTime = 240_000L, toleranceMillis = 60_000L))

        // Downsampled 3-minute spacing widens effective scrub tolerance automatically.
        val downsampled = (0..5).map { i -> ProbeLatencyRecord(i * 180_000L, 100 + i) }
        assertEquals(180_000L, effectiveSeriesIntervalMillis(downsampled, reportedIntervalMillis = 60_000L))

        // Short-period 10s Komari series keeps its 10s link interval so a 70s gap breaks cleanly.
        val shortPeriod = listOf(
            ProbeLatencyRecord(0L, 20),
            ProbeLatencyRecord(10_000L, 21),
            ProbeLatencyRecord(80_000L, 24),
            ProbeLatencyRecord(90_000L, 25),
        )
        val linkInterval = seriesLinkIntervalMillis(shortPeriod, reportedIntervalMillis = 10_000L)
        assertEquals(10_000L, linkInterval)
        val links = probeChartLinks(shortPeriod.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, linkInterval)
        assertEquals(listOf(false, true, false), links.map { it.acrossGap })
    }

    @Test
    fun `deriveLatenciesFromHistory prefers upstream window lossPercent and e-ink palette covers 8 distinct styles`() {
        val history = listOf(
            ProbeLatencyHistory(
                targetId = 12L,
                name = "Tokyo",
                records = listOf(ProbeLatencyRecord(60_000L, 37), ProbeLatencyRecord(120_000L, null)),
                intervalMillis = 60_000L,
                lossPercent = 35.5,
            ),
        )
        val derived = deriveLatenciesFromHistory(history).single()
        assertNull(derived.milliseconds)
        assertEquals(35.5, derived.lossPercent)

        val styles = (0 until 8).map(::probeEinkSeriesStyle).toSet()
        assertEquals(8, styles.size)
    }
}
