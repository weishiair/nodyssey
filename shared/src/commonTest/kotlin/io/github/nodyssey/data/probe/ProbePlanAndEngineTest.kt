package io.github.nodyssey.data.probe

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ProbePlanAndEngineTest {
    @Test
    fun `billing cycle parses Komari day counts and both named and shorthand periods`() {
        assertEquals(ProbeBillingCycle.Once, ProbeBillingCycle.parse("-1"))
        assertEquals(ProbeBillingCycle.Once, ProbeBillingCycle.parse("lifetime"))
        assertEquals(ProbeBillingCycle.Months(1), ProbeBillingCycle.parse("30"))
        assertEquals(ProbeBillingCycle.Months(3), ProbeBillingCycle.parse("90"))
        assertEquals(ProbeBillingCycle.Months(12), ProbeBillingCycle.parse("365"))
        assertEquals(ProbeBillingCycle.Days(45), ProbeBillingCycle.parse("45"))
        assertEquals(ProbeBillingCycle.Months(12), ProbeBillingCycle.parse("year"))
        assertEquals(ProbeBillingCycle.Months(6), ProbeBillingCycle.parse("6m"))
        assertNull(ProbeBillingCycle.parse("0"))
        assertNull(ProbeBillingCycle.parse("unknown"))
    }

    @Test
    fun `traffic mode computes billed bytes and plan expiry distinguishes overdue from long term`() {
        assertEquals(300L, ProbeTrafficMode.SUM.used(100L, 200L))
        assertEquals(200L, ProbeTrafficMode.MAX.used(100L, 200L))
        assertEquals(100L, ProbeTrafficMode.MIN.used(100L, 200L))
        assertEquals(200L, ProbeTrafficMode.UP.used(100L, 200L))
        assertEquals(100L, ProbeTrafficMode.DOWN.used(100L, 200L))
        assertNull(ProbeTrafficMode.SUM.used(100L, null))
        assertEquals(ProbeTrafficMode.UP, ProbeTrafficMode.parse("ul"))
        assertEquals(ProbeTrafficMode.DOWN, ProbeTrafficMode.parse("dl"))

        val now = Instant.parse("2026-11-30T12:00:00Z").toEpochMilliseconds()
        val soon = ProbePlan(expiresAtMillis = Instant.parse("2026-12-05T00:00:00Z").toEpochMilliseconds())
        val expired = ProbePlan(expiresAtMillis = Instant.parse("2026-11-28T00:00:00Z").toEpochMilliseconds())
        val longTerm = ProbePlan(expiresAtMillis = Instant.parse("2099-01-01T00:00:00Z").toEpochMilliseconds())

        assertEquals(5, soon.daysLeft(now, TimeZone.UTC))
        assertFalse(soon.isLongTerm(now))
        assertEquals(-2, expired.daysLeft(now, TimeZone.UTC))
        assertTrue(longTerm.isLongTerm(now))
        assertEquals("¥", ProbePlan.currencySymbol("CNY"))
        assertEquals("99", ProbePlan.formatAmount(99.0))
        assertEquals("49.9", ProbePlan.formatAmount(49.90))
        assertEquals("12.35", ProbePlan.formatAmount(12.346))
    }

    @Test
    fun `region converts two-letter ISO codes into flags and keeps existing flags intact`() {
        assertEquals("\uD83C\uDDED\uD83C\uDDF0", ProbeRegion.display("hk"))
        assertEquals("\uD83C\uDDF8\uD83C\uDDEC", ProbeRegion.display("SG"))
        assertEquals("\uD83C\uDDEF\uD83C\uDDF5", ProbeRegion.display("\uD83C\uDDEF\uD83C\uDDF5"))
        assertEquals("Tokyo", ProbeRegion.display("Tokyo"))
        assertNull(ProbeRegion.display("  "))
    }

    @Test
    fun `hero summary excludes stale panels from live rates and prefers offline over busiest spotlight`() {
        val onlineBusy = sampleNode("a", "Busy", online = true, cpu = 88.0, memUsed = 900, memTotal = 1000, down = 1000, up = 500)
        val offlineOld = sampleNode("b", "DownOld", online = false, sampledAt = 1000L, cpu = 99.0, down = 9999, up = 9999)
        val offlineNew = sampleNode("c", "DownNew", online = false, sampledAt = 5000L)
        val staleNode = sampleNode("d", "Stale", online = true, cpu = 95.0, down = 5000, up = 5000)

        val livePanel = ProbePanel("p1", "Live", "https://live.example", ProbeKind.KOMARI, ProbeSnapshot(listOf(onlineBusy, offlineOld, offlineNew), 10_000L))
        val stalePanel = ProbePanel("p2", "Stale", "https://stale.example", ProbeKind.MONITOR, ProbeSnapshot(listOf(staleNode), 8_000L), refreshError = ProbeError.NETWORK)

        val summary = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(livePanel, stalePanel)))
        assertEquals(4, summary.total)
        assertEquals(2, summary.online)
        assertEquals(2, summary.offline)
        assertEquals(1, summary.alerts)
        assertEquals(88.0, summary.averageCpu)
        assertEquals(1000L, summary.totalDownloadRate)
        assertEquals(500L, summary.totalUploadRate)
        val spotlight = assertIs<ProbeSpotlight.Offline>(summary.spotlight)
        assertEquals("b", spotlight.entry.node.id)

        val healthyOnly = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(livePanel.copy(snapshot = ProbeSnapshot(listOf(onlineBusy), 10_000L)))))
        val busiest = assertIs<ProbeSpotlight.Busiest>(healthyOnly.spotlight)
        assertEquals(ProbeSpotlightMetric.MEMORY, busiest.metric)
        assertEquals(90.0, busiest.percent)
    }

    @Test
    fun `arrange sorts by issues or expiry and flattens filtered or searched results`() {
        val healthy = sampleNode("ok", "HK-01", group = "Asia", online = true, cpu = 10.0, expiresAt = 300_000L, tags = listOf("cn2"))
        val alerting = sampleNode("warn", "JP-01", group = "Asia", online = true, cpu = 82.0, expiresAt = 200_000L)
        val offline = sampleNode("down", "US-01", group = "US", online = false, cpu = 5.0, expiresAt = 100_000L)
        val panel = ProbePanel("p1", "Main", "https://main.example", ProbeKind.KOMARI, ProbeSnapshot(listOf(healthy, alerting, offline), 10_000L))
        val entries = ProbeListEngine.entriesOf(listOf(panel))

        val grouped = ProbeListEngine.arrange(entries, ProbeListFilter.ALL, ProbeListSort.PROBLEMS_FIRST, "")
        assertEquals(listOf("US", "Asia"), grouped.map { it.groupName })
        assertEquals(listOf("warn", "ok"), grouped[1].entries.map { it.node.id })

        val byExpiry = ProbeListEngine.arrange(entries, ProbeListFilter.ALL, ProbeListSort.EXPIRY, "")
        assertEquals(listOf("down", "warn", "ok"), byExpiry.flatMap { it.entries }.map { it.node.id })

        val byTag = ProbeListEngine.arrange(entries, ProbeListFilter.ALL, ProbeListSort.PROBLEMS_FIRST, "CN2")
        assertEquals(1, byTag.size)
        assertEquals(listOf("ok"), byTag.single().entries.map { it.node.id })

        val onlyAlerts = ProbeListEngine.arrange(entries, ProbeListFilter.ALERT, ProbeListSort.PROBLEMS_FIRST, "")
        assertEquals(listOf("warn"), onlyAlerts.single().entries.map { it.node.id })
    }

    @Test
    fun `hero health never reports all online when nodes are unknown or refresh failed`() {
        val online = sampleNode("ok", "Online", online = true, cpu = 20.0)
        val unknown = sampleNode("unk", "Unknown", online = null)
        val offline = sampleNode("off", "Offline", online = false)
        val alerting = sampleNode("warn", "Alerting", online = true, cpu = 85.0)

        val panel = { nodes: List<ProbeNode>, error: ProbeError? ->
            ProbePanel("p1", "Panel", "https://p.example", ProbeKind.KOMARI, ProbeSnapshot(nodes, 10_000L), refreshError = error)
        }

        val unknownOnly = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(unknown), null))))
        assertEquals(ProbeHeroHealth.UNKNOWN, unknownOnly.health(hasRefreshError = false))

        val mixedUnknown = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(online, unknown), null))))
        assertEquals(ProbeHeroHealth.UNKNOWN, mixedUnknown.health(hasRefreshError = false))

        val staleOnline = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(online), ProbeError.NETWORK))))
        assertEquals(ProbeHeroHealth.ERROR, staleOnline.health(hasRefreshError = true))

        val allHealthy = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(online), null))))
        assertEquals(ProbeHeroHealth.ALL_ONLINE, allHealthy.health(hasRefreshError = false))

        val hasOffline = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(online, offline), null))))
        assertEquals(ProbeHeroHealth.OFFLINE, hasOffline.health(hasRefreshError = false))

        val hasAlert = ProbeListEngine.summarize(ProbeListEngine.entriesOf(listOf(panel(listOf(online, alerting), null))))
        assertEquals(ProbeHeroHealth.ALERT, hasAlert.health(hasRefreshError = false))

        val empty = ProbeListEngine.summarize(emptyList())
        assertEquals(ProbeHeroHealth.EMPTY, empty.health(hasRefreshError = false))
    }

    @Test
    fun `search matches Lite bandwidth and return route lines`() {
        val gia = sampleNode("hk", "HK-01").copy(bandwidth = "1 Gbps", returnRouteLines = listOf("CN2 GIA", "CMIN2"))
        val plain = sampleNode("us", "US-01").copy(bandwidth = "500 Mbps", returnRouteLines = listOf("163"))
        val panel = ProbePanel("p1", "Lite", "https://lite.example", ProbeKind.LITE, ProbeSnapshot(listOf(gia, plain), 10_000L))
        val entries = ProbeListEngine.entriesOf(listOf(panel))

        val byRoute = ProbeListEngine.arrange(entries, ProbeListFilter.ALL, ProbeListSort.PROBLEMS_FIRST, "cmin2")
        assertEquals(listOf("hk"), byRoute.single().entries.map { it.node.id })

        val byBandwidth = ProbeListEngine.arrange(entries, ProbeListFilter.ALL, ProbeListSort.PROBLEMS_FIRST, "500 mbps")
        assertEquals(listOf("us"), byBandwidth.single().entries.map { it.node.id })
    }

    private fun sampleNode(
        id: String,
        name: String,
        group: String? = null,
        online: Boolean? = true,
        sampledAt: Long? = 9_000L,
        cpu: Double? = null,
        memUsed: Long? = null,
        memTotal: Long? = null,
        down: Long? = null,
        up: Long? = null,
        expiresAt: Long? = null,
        tags: List<String> = emptyList(),
    ) = ProbeNode(
        id = id,
        name = name,
        region = null,
        group = group,
        online = online,
        sampledAt = sampledAt,
        cpuPercent = cpu,
        memoryUsed = memUsed,
        memoryTotal = memTotal,
        diskUsed = null,
        diskTotal = null,
        downloadRate = down,
        uploadRate = up,
        tags = tags,
        plan = expiresAt?.let { ProbePlan(expiresAtMillis = it) },
    )
}
