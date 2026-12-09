package io.github.nodyssey.ui.tools

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.nodyssey.data.probe.ProbeBillingCycle
import io.github.nodyssey.data.probe.ProbeError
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
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.probe_history_latency
import io.github.nodyssey.ui.resources.probe_history_range_short
import io.github.nodyssey.ui.resources.probe_history_title
import io.github.nodyssey.ui.resources.probe_verify_turnstile
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class ProbeNodeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `tapping a carrier row in the bottom latency card focuses it and scrolls back up to the history chart`() {
        val now = 1_796_050_000_000L
        val node = ProbeNode(
            id = "jp-01",
            name = "AcckCloud JP",
            region = "JP",
            group = "Self",
            online = true,
            sampledAt = now,
            cpuPercent = 14.5,
            memoryUsed = 500_000_000L,
            memoryTotal = 1_000_000_000L,
            diskUsed = 5_000_000_000L,
            diskTotal = 20_000_000_000L,
            downloadRate = 12_000L,
            uploadRate = 8_000L,
            latencies = listOf(
                ProbeLatency("Unicom", 63, 0.0, targetId = 1L),
                ProbeLatency("Mobile", 86, 0.0, targetId = 2L),
                ProbeLatency("Telecom", 73, 6.67, targetId = 3L),
            ),
            os = "Debian GNU/Linux 12 (bookworm)",
            cpuName = "Intel(R) Xeon(R) Gold 6138 CPU @ 2.00GHz",
            cpuCores = 2,
            virtualization = "KVM",
            arch = "amd64",
            swapUsed = 356_000_000L,
            swapTotal = 1_024_000_000L,
            netTotalIn = 22_000_000_000L,
            netTotalOut = 27_400_000_000L,
            load1 = 0.25,
            load5 = 0.20,
            load15 = 0.18,
            uptimeSeconds = 28 * 86_400L + 12 * 3_600L,
            processCount = 75,
            connectionCount = 167,
            plan = ProbePlan(
                expiresAtMillis = now + 365 * 86_400_000L,
                price = 99.0,
                currency = "¥",
                cycle = ProbeBillingCycle.Months(12),
                trafficLimitBytes = 1_000_000_000_000L,
            ),
        )
        val panel = ProbePanel(
            id = "p1",
            name = "Self",
            address = "https://probe.example",
            kind = ProbeKind.KOMARI,
            snapshot = ProbeSnapshot(listOf(node), now),
        )
        val resKey = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.RESOURCES)
        val latKey = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.ONE_HOUR, ProbeHistoryKind.LATENCY)
        val latencySeries = listOf(
            ProbeLatencyHistory(1L, "Unicom", listOf(ProbeLatencyRecord(now - 60_000L, 61), ProbeLatencyRecord(now, 63)), 60_000L),
            ProbeLatencyHistory(2L, "Mobile", listOf(ProbeLatencyRecord(now - 60_000L, 84), ProbeLatencyRecord(now, 86)), 60_000L),
            ProbeLatencyHistory(3L, "Telecom", listOf(ProbeLatencyRecord(now - 60_000L, 71), ProbeLatencyRecord(now, 73)), 60_000L),
        )
        val state = ProbeUiState(
            panels = listOf(panel),
            history = mapOf(
                resKey to ProbeHistoryUiState(
                    revision = 0,
                    data = ProbeHistory(
                        endAt = now,
                        resources = listOf(ProbeResourceRecord(now - 60_000L, 12.0, 480_000_000L, 5_000_000_000L, 10_000L, 6_000L)),
                    ),
                ),
                latKey to ProbeHistoryUiState(
                    revision = 0,
                    data = ProbeHistory(endAt = now, latency = latencySeries),
                ),
            ),
        )

        compose.setContent {
            PlazaTheme {
                ProbeNodeScreen(
                    state = state,
                    panelId = panel.id,
                    nodeId = node.id,
                    historyRevision = 0,
                    onBack = {},
                    onRefresh = {},
                    onLoadHistory = { _, _, _, _, _ -> },
                    initialChartMetric = ProbeChartMetric.CPU,
                )
            }
        }
        compose.waitForIdle()

        val historyTitle = runBlocking { getString(Res.string.probe_history_title) }
        val latencyTab = runBlocking { getString(Res.string.probe_history_latency) }

        // Scroll down to the bottom latency card so the history card moves above the viewport.
        compose.onNode(hasText("Unicom") and hasClickAction()).performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText(historyTitle).assertIsNotDisplayed()

        // Tapping the route row switches the chart to Latency + Unicom AND scrolls back up to the chart.
        compose.onNode(hasText("Unicom") and hasClickAction()).performClick()
        compose.waitForIdle()

        compose.onNodeWithText(historyTitle).assertIsDisplayed()
        compose.onAllNodes(hasText(latencyTab) and isSelectable()).onFirst().assertIsSelected()
        compose.onAllNodes(hasText("Unicom") and isSelectable()).onFirst().assertIsSelected()
    }

    @Test
    fun `verifying a denied chart retries the selected range even after a background refresh`() {
        val node = ProbeNode(
            id = "node",
            name = "Node",
            region = null,
            group = null,
            online = true,
            sampledAt = null,
            cpuPercent = null,
            memoryUsed = null,
            memoryTotal = null,
            diskUsed = null,
            diskTotal = null,
            downloadRate = null,
            uploadRate = null,
        )
        val panel = ProbePanel(
            id = "panel",
            name = "CFSM",
            address = "https://cf.example",
            kind = ProbeKind.CFSM,
            snapshot = ProbeSnapshot(listOf(node), 1_796_050_000_000L),
        )
        val key = ProbeHistoryKey(panel.address, panel.kind, node.id, ProbeHistoryRange.SIX_HOURS, ProbeHistoryKind.RESOURCES)
        val revision = mutableIntStateOf(0)
        val forcedRequests = mutableListOf<Pair<ProbeHistoryKey, Int>>()
        var verification: (() -> Unit)? = null
        var verificationAddress: String? = null

        compose.setContent {
            PlazaTheme {
                ProbeNodeScreen(
                    state = ProbeUiState(
                        panels = listOf(panel),
                        history = mapOf(key to ProbeHistoryUiState(revision.intValue, error = ProbeError.TURNSTILE_REQUIRED)),
                    ),
                    panelId = panel.id,
                    nodeId = node.id,
                    historyRevision = revision.intValue,
                    onBack = {},
                    onRefresh = {},
                    onLoadHistory = { _, _, requestedKey, requestedRevision, force ->
                        if (force) forcedRequests += requestedKey to requestedRevision
                    },
                    onOpenTurnstile = { address, verified ->
                        verificationAddress = address
                        verification = verified
                    },
                )
            }
        }

        val rangeLabel = runBlocking { getString(Res.string.probe_history_range_short, 6) }
        val verifyLabel = runBlocking { getString(Res.string.probe_verify_turnstile) }
        compose.onNode(hasText(rangeLabel) and isSelectable()).performScrollTo().performClick()
        compose.onNodeWithText(verifyLabel).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(panel.address, verificationAddress)
            assertEquals(emptyList<Pair<ProbeHistoryKey, Int>>(), forcedRequests)
            revision.intValue = 1
        }
        compose.runOnIdle { requireNotNull(verification).invoke() }
        compose.runOnIdle { assertEquals(listOf(key to 1), forcedRequests) }
    }
}
