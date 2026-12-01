package io.github.nodyssey.ui.tools

import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeSnapshot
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

        // Sparse 2-point and 3-point short-period 10s Komari series still trust upstream 10s cadence and break 70s/80s gaps.
        val sparseThree = listOf(
            ProbeLatencyRecord(0L, 20),
            ProbeLatencyRecord(10_000L, 21),
            ProbeLatencyRecord(80_000L, 24),
        )
        val threeInterval = seriesLinkIntervalMillis(sparseThree, reportedIntervalMillis = 10_000L)
        assertEquals(10_000L, threeInterval)
        assertEquals(
            listOf(false, true),
            probeChartLinks(sparseThree.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, threeInterval).map { it.acrossGap },
        )
        val sparseTwo = listOf(ProbeLatencyRecord(0L, 20), ProbeLatencyRecord(80_000L, 24))
        val twoInterval = seriesLinkIntervalMillis(sparseTwo, reportedIntervalMillis = 10_000L)
        assertEquals(10_000L, twoInterval)
        assertEquals(
            listOf(true),
            probeChartLinks(sparseTwo.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, twoInterval).map { it.acrossGap },
        )

        // probeChartLinks must honor explicit interval=10s directly without re-widening on [0, 70, 150]s.
        val allGapWindow = listOf(
            ProbeLatencyRecord(0L, 20),
            ProbeLatencyRecord(70_000L, 22),
            ProbeLatencyRecord(150_000L, 25),
        )
        val allGapInterval = seriesLinkIntervalMillis(allGapWindow, reportedIntervalMillis = 10_000L)
        assertEquals(10_000L, allGapInterval)
        assertEquals(
            listOf(true, true),
            probeChartLinks(allGapWindow.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, allGapInterval).map { it.acrossGap },
        )

        // Production clipLatencySeriesForWindow clips pre-window samples BEFORE computing cadence.
        val withPreWindow = listOf(
            ProbeLatencyRecord(-180_000L, 18),
            ProbeLatencyRecord(-120_000L, 19),
            ProbeLatencyRecord(-60_000L, 19),
            ProbeLatencyRecord(0L, 20),
            ProbeLatencyRecord(10_000L, 21),
            ProbeLatencyRecord(80_000L, 24),
        )
        val (clippedRecords, clippedInterval) = clipLatencySeriesForWindow(
            records = withPreWindow,
            start = 0L,
            end = 80_000L,
            reportedIntervalMillis = 10_000L,
        )
        assertEquals(10_000L, clippedInterval)
        assertEquals(
            listOf(false, true),
            probeChartLinks(clippedRecords.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, clippedInterval).map { it.acrossGap },
        )

        // Regular 60s downsampled samples on a 10s-reported target widen cadence to 60s so both main chart and sparkline connect.
        val downsampled60s = (0 until 5).map { i -> ProbeLatencyRecord(i * 60_000L, 40 + i) }
        val sparklineInterval = seriesLinkIntervalMillis(downsampled60s, reportedIntervalMillis = 10_000L)
        assertEquals(60_000L, sparklineInterval)
        assertEquals(
            listOf(false, false, false, false),
            probeChartLinks(downsampled60s.map { ProbeChartPoint(it.timestamp, it.milliseconds?.toDouble()) }, sparklineInterval).map { it.acrossGap },
        )
    }

    @Test
    fun `applySnapshotLatencyNames updates and resets cached CFSM history labels from accepted snapshot`() {
        val node = ProbeNode(
            id = "n1",
            name = "Node 1",
            region = "HK",
            group = null,
            online = true,
            sampledAt = 10_000L,
            cpuPercent = 10.0,
            memoryUsed = 100L,
            memoryTotal = 1000L,
            diskUsed = 100L,
            diskTotal = 1000L,
            downloadRate = 10L,
            uploadRate = 10L,
        )
        val renamedPanel = ProbePanel(
            id = "cf1",
            name = "CF",
            address = "https://cf.example",
            kind = ProbeKind.CFSM,
            snapshot = ProbeSnapshot(
                nodes = listOf(node),
                fetchedAt = 10_000L,
                latencyTargetNames = mapOf(1L to "新电信"),
            ),
        )
        val resetPanel = renamedPanel.copy(
            snapshot = renamedPanel.snapshot.copy(latencyTargetNames = mapOf(1L to "CT")),
        )
        val cached = listOf(ProbeLatencyHistory(1L, "旧电信", listOf(ProbeLatencyRecord(9_000L, 40)), intervalMillis = null))
        assertEquals(listOf("新电信"), applySnapshotLatencyNames(renamedPanel, node, cached).map { it.name })
        assertEquals(listOf("CT"), applySnapshotLatencyNames(resetPanel, node, cached).map { it.name })
    }

    @Test
    fun `deriveLatenciesFromHistory omits loss when absent, disambiguates case-insensitive duplicates, and e-ink has 8 unique markers`() {
        val withServerLoss = ProbeLatencyHistory(
            targetId = 12L,
            name = "Tokyo",
            records = listOf(ProbeLatencyRecord(60_000L, 37), ProbeLatencyRecord(120_000L, null)),
            intervalMillis = 60_000L,
            lossPercent = 35.5,
        )
        val withoutServerLoss = ProbeLatencyHistory(
            targetId = 1L,
            name = "CT",
            records = listOf(ProbeLatencyRecord(60_000L, 42)),
            intervalMillis = null,
            lossPercent = null,
        )
        val derived = deriveLatenciesFromHistory(listOf(withServerLoss, withoutServerLoss))
        assertNull(derived[0].milliseconds)
        assertEquals(35.5, derived[0].lossPercent)
        assertEquals(42, derived[1].milliseconds)
        assertNull(derived[1].lossPercent)

        val dupes = duplicateTargetNameKeys(listOf("Tokyo", "tokyo", "Singapore"))
        assertEquals("Tokyo #1", disambiguatedTargetName("Tokyo", 1L, dupes))
        assertEquals("tokyo #2", disambiguatedTargetName("tokyo", 2L, dupes))
        assertEquals("Singapore", disambiguatedTargetName("Singapore", 3L, dupes))

        val styles = (0 until 8).map(::probeEinkSeriesStyle)
        assertEquals(8, styles.map { it.marker }.toSet().size)
        assertEquals(8, styles.toSet().size)
    }
}
