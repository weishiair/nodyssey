package io.github.nodyssey.render

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.nodyssey.data.probe.ProbeBillingCycle
import io.github.nodyssey.data.probe.ProbeHistory
import io.github.nodyssey.data.probe.ProbeHistoryKind
import io.github.nodyssey.data.probe.ProbeHistoryRange
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbeLatency
import io.github.nodyssey.data.probe.ProbeLatencyHistory
import io.github.nodyssey.data.probe.ProbeLatencyRecord
import io.github.nodyssey.data.probe.ProbeNode
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbePlan
import io.github.nodyssey.data.probe.ProbeResourceRecord
import io.github.nodyssey.data.probe.ProbeSnapshot
import io.github.nodyssey.data.probe.ProbeTrafficMode
import io.github.nodyssey.ui.tools.ProbeCardLatencyKey
import io.github.nodyssey.ui.tools.ProbeChartMetric
import io.github.nodyssey.ui.tools.ProbeEditorState
import io.github.nodyssey.ui.tools.ProbeHistoryKey
import io.github.nodyssey.ui.tools.ProbeHistoryUiState
import io.github.nodyssey.ui.tools.ProbeNodeScreen
import io.github.nodyssey.ui.tools.ProbeScreen
import io.github.nodyssey.ui.tools.ProbeUiState
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class ProbeScreenRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun onlyWhenRendering() = assumeRendering()

    private fun render(
        name: String,
        darkTheme: Boolean,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent { PlazaTheme(darkTheme = darkTheme) { content() } }
        composeRule.onRoot().captureRender(name)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun renderScreen(
        name: String,
        darkTheme: Boolean,
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent { PlazaTheme(darkTheme = darkTheme) { content() } }
        composeRule.waitForIdle()
        captureScreenRoboImage(filePath = "build/outputs/renders/$name.png")
    }

    @Test
    fun `empty state in light`() = render("probe-empty-light", darkTheme = false) {
        ProbeScreen(
            state = ProbeUiState(panels = emptyList()),
            onBack = {},
            onRefresh = {},
            onOpenNode = { _, _ -> },
            onOpenEditor = {},
            onDismissEditor = {},
            onSavePanel = { _, _, _, _ -> },
            onRemovePanel = {},
        )
    }

    @Config(qualifiers = "w360dp-h1480dp")
    @Test
    fun `overview cards in light`() = render("probe-overview-light", darkTheme = false) {
        Overview()
    }

    @Config(qualifiers = "w360dp-h1480dp")
    @Test
    fun `overview cards in dark`() = render("probe-overview-dark", darkTheme = true) {
        Overview()
    }

    @Config(qualifiers = "w360dp-h1050dp")
    @Test
    fun `compact mode in light`() = render("probe-compact-light", darkTheme = false) {
        Overview(compact = true)
    }

    @Config(qualifiers = "w360dp-h1950dp")
    @Test
    fun `node detail in light`() = render("probe-detail-light", darkTheme = false) {
        Detail()
    }

    @Config(qualifiers = "w360dp-h1950dp")
    @Test
    fun `node detail in dark`() = render("probe-detail-dark", darkTheme = true) {
        Detail()
    }

    @Config(qualifiers = "w360dp-h1950dp")
    @Test
    fun `node detail multi-carrier latency in light`() = render("probe-detail-latency-light", darkTheme = false) {
        Detail(metric = ProbeChartMetric.LATENCY)
    }

    @Test
    fun `editor sheet in light`() = renderScreen("probe-editor-light", darkTheme = false) {
        ProbeScreen(
            state = ProbeUiState(
                panels = PANELS,
                editor = ProbeEditorState(panel = null),
            ),
            onBack = {},
            onRefresh = {},
            onOpenNode = { _, _ -> },
            onOpenEditor = {},
            onDismissEditor = {},
            onSavePanel = { _, _, _, _ -> },
            onRemovePanel = {},
        )
    }

    @Composable
    private fun Overview(compact: Boolean? = false) {
        ProbeScreen(
            state = ProbeUiState(
                panels = PANELS,
                cardLatencyHistory = mapOf(
                    ProbeCardLatencyKey("komari-1", "https://status.example.com", ProbeKind.KOMARI, "hk-01") to HK_LATENCY_SERIES,
                    ProbeCardLatencyKey("komari-1", "https://status.example.com", ProbeKind.KOMARI, "jp-02") to JP_LATENCY_SERIES,
                ),
            ),
            onBack = {},
            onRefresh = {},
            onOpenNode = { _, _ -> },
            onOpenEditor = {},
            onDismissEditor = {},
            onSavePanel = { _, _, _, _ -> },
            onRemovePanel = {},
            initialCompactOverride = compact,
        )
    }

    @Composable
    private fun Detail(metric: ProbeChartMetric = ProbeChartMetric.CPU) {
        val panel = PANELS.first()
        val node = panel.snapshot.nodes.first()
        val resourceKey = ProbeHistoryKey(
            address = panel.address,
            provider = panel.kind,
            nodeId = node.id,
            range = ProbeHistoryRange.ONE_HOUR,
            kind = ProbeHistoryKind.RESOURCES,
        )
        val latencyKey = ProbeHistoryKey(
            address = panel.address,
            provider = panel.kind,
            nodeId = node.id,
            range = ProbeHistoryRange.ONE_HOUR,
            kind = ProbeHistoryKind.LATENCY,
        )
        val records = listOf(12.0, 14.5, 18.2, 26.8, 22.1, 16.4, 19.5, 31.2, 24.0, 15.8).mapIndexed { index, cpu ->
            ProbeResourceRecord(
                timestamp = NOW - (9 - index) * 360_000L,
                cpuPercent = cpu,
                memoryBytes = 1_250_000_000L + index * 25_000_000L,
                diskBytes = 11_400_000_000L,
                downloadBytesPerSecond = 320_000L + index * 45_000L,
                uploadBytesPerSecond = 210_000L + index * 20_000L,
            )
        }
        val state = ProbeUiState(
            panels = PANELS,
            history = mapOf(
                resourceKey to ProbeHistoryUiState(
                    revision = 0,
                    loading = false,
                    data = ProbeHistory(endAt = NOW, resources = records, resourceIntervalMillis = 360_000L),
                ),
                latencyKey to ProbeHistoryUiState(
                    revision = 0,
                    loading = false,
                    data = ProbeHistory(endAt = NOW, latency = HK_LATENCY_SERIES),
                ),
            ),
        )
        ProbeNodeScreen(
            state = state,
            panelId = panel.id,
            nodeId = node.id,
            historyRevision = 0,
            onBack = {},
            onRefresh = {},
            onLoadHistory = { _, _, _, _, _ -> },
            initialChartMetric = metric,
        )
    }

    private companion object {
        const val NOW = 1_796_050_000_000L
        const val DAY_MS = 86_400_000L

        val HK_LATENCY_SERIES = listOf(
            ProbeLatencyHistory(
                targetId = 1L,
                name = "四川联通",
                records = listOf(166, 172, 165, 178, 170, 164, 181, 174, 168, 169).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
            ProbeLatencyHistory(
                targetId = 2L,
                name = "四川移动",
                records = listOf(164, 168, 175, 169, 166, 171, 165, 170, 167, 168).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
            ProbeLatencyHistory(
                targetId = 3L,
                name = "四川电信",
                records = listOf(56, 58, 61, 57, 55, 62, 59, 57, 58, 58).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
        )

        val JP_LATENCY_SERIES = listOf(
            ProbeLatencyHistory(
                targetId = 1L,
                name = "四川联通",
                records = listOf(228, 245, 236, 258, 242, 231, 265, 248, 238, 240).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
            ProbeLatencyHistory(
                targetId = 2L,
                name = "四川移动",
                records = listOf(212, 224, 219, 235, 221, 216, 239, 228, 220, 224).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
            ProbeLatencyHistory(
                targetId = 3L,
                name = "四川电信",
                records = listOf(180, 188, 184, 192, 185, 181, 195, 187, 184, 186).mapIndexed { i, ms ->
                    ProbeLatencyRecord(NOW - (9 - i) * 360_000L, ms)
                },
                intervalMillis = 360_000L,
            ),
        )

        val NODE_HK = ProbeNode(
            id = "hk-01",
            name = "HK-GIA-01",
            region = "HK",
            group = "Asia",
            online = true,
            sampledAt = NOW - 15_000L,
            cpuPercent = 15.8,
            memoryUsed = 1_480_000_000L,
            memoryTotal = 4_294_967_296L,
            diskUsed = 11_400_000_000L,
            diskTotal = 42_949_672_960L,
            downloadRate = 684_000L,
            uploadRate = 392_000L,
            latencies = listOf(
                ProbeLatency("四川联通", 169, 0.0, targetId = 1L),
                ProbeLatency("四川移动", 168, 0.0, targetId = 2L),
                ProbeLatency("四川电信", 58, 0.0, targetId = 3L),
            ),
            os = "Ubuntu 22.04 LTS",
            cpuName = "Intel Xeon Gold 6230",
            cpuCores = 4,
            virtualization = "kvm",
            arch = "amd64",
            swapUsed = 128_000_000L,
            swapTotal = 2_147_483_648L,
            netTotalIn = 374_923_352_830L,
            netTotalOut = 354_386_458_978L,
            load1 = 0.42,
            load5 = 0.35,
            load15 = 0.28,
            uptimeSeconds = 5_680_262L,
            processCount = 132,
            connectionCount = 359,
            trafficIn = 180_000_000_000L,
            trafficOut = 140_000_000_000L,
            tags = listOf("CN2 GIA", "Relay"),
            remark = "Main Asia node with CN2 GIA route.",
            plan = ProbePlan(
                expiresAtMillis = NOW + 152 * DAY_MS,
                price = 99.0,
                currency = "CNY",
                cycle = ProbeBillingCycle.Months(12),
                trafficLimitBytes = 1_073_741_824_000L,
                trafficMode = ProbeTrafficMode.SUM,
                trafficResetDay = 1,
            ),
        )

        val NODE_JP = ProbeNode(
            id = "jp-02",
            name = "JP-TYO-02",
            region = "JP",
            group = "Asia",
            online = true,
            sampledAt = NOW - 12_000L,
            cpuPercent = 84.6,
            memoryUsed = 3_420_000_000L,
            memoryTotal = 4_294_967_296L,
            diskUsed = 28_600_000_000L,
            diskTotal = 32_212_254_720L,
            downloadRate = 12_800_000L,
            uploadRate = 9_400_000L,
            latencies = listOf(
                ProbeLatency("四川联通", 240, 8.3, targetId = 1L),
                ProbeLatency("四川移动", 224, 8.3, targetId = 2L),
                ProbeLatency("四川电信", 186, 5.0, targetId = 3L),
            ),
            os = "Debian 12",
            cpuCores = 2,
            virtualization = "kvm",
            uptimeSeconds = 10_280_000L,
            trafficIn = 520_000_000_000L,
            trafficOut = 480_000_000_000L,
            tags = listOf("VPS"),
            plan = ProbePlan(
                expiresAtMillis = NOW + 3 * DAY_MS,
                price = 5.0,
                currency = "USD",
                cycle = ProbeBillingCycle.Months(1),
                trafficLimitBytes = 858_993_459_200L,
                trafficMode = ProbeTrafficMode.SUM,
            ),
        )

        val NODE_US = ProbeNode(
            id = "us-01",
            name = "US-LAX-01",
            region = "US",
            group = "America",
            online = false,
            sampledAt = NOW - 7_200_000L,
            cpuPercent = 3.2,
            memoryUsed = 512_000_000L,
            memoryTotal = 2_147_483_648L,
            diskUsed = 6_400_000_000L,
            diskTotal = 21_474_836_480L,
            downloadRate = 0L,
            uploadRate = 0L,
            os = "Alpine 3.20",
            cpuCores = 1,
        )

        val PANELS = listOf(
            ProbePanel(
                id = "komari-1",
                name = "Asia Cluster",
                address = "https://status.example.com",
                kind = ProbeKind.KOMARI,
                snapshot = ProbeSnapshot(listOf(NODE_HK, NODE_JP, NODE_US), NOW),
            ),
            ProbePanel(
                id = "cf-1",
                name = "Edge Monitor",
                address = "https://cf.example.com",
                kind = ProbeKind.CFSM,
                snapshot = ProbeSnapshot(
                    listOf(
                        ProbeNode(
                            id = "sg-01",
                            name = "SG-01",
                            region = "SG",
                            group = "Edge",
                            online = true,
                            sampledAt = NOW - 20_000L,
                            cpuPercent = 6.4,
                            memoryUsed = 280_000_000L,
                            memoryTotal = 1_073_741_824L,
                            diskUsed = 4_200_000_000L,
                            diskTotal = 21_474_836_480L,
                            downloadRate = 128_000L,
                            uploadRate = 96_000L,
                            os = "Debian 12",
                            cpuCores = 1,
                            uptimeSeconds = 864_000L,
                        ),
                    ),
                    NOW,
                ),
            ),
        )
    }
}
