package io.github.nodyssey.ui.tools

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.nodyssey.data.probe.ProbeAuthMode
import io.github.nodyssey.data.probe.ProbeError
import io.github.nodyssey.data.probe.ProbeKind
import io.github.nodyssey.data.probe.ProbePanel
import io.github.nodyssey.data.probe.ProbeSnapshot
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.probe_auth_relogin
import io.github.nodyssey.ui.resources.probe_auth_replace_key
import io.github.nodyssey.ui.resources.probe_error_access
import io.github.nodyssey.ui.resources.probe_no_nodes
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
class ProbeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `restored Lite session panel with empty snapshot shows re-auth banner and opens editor`() {
        val restored = ProbePanel(
            id = "lite-session",
            name = "Restored Session",
            address = "https://lite.example",
            kind = ProbeKind.LITE,
            snapshot = ProbeSnapshot(emptyList(), 0L),
            refreshError = ProbeError.ACCESS,
            authMode = ProbeAuthMode.SESSION,
        )
        var openedPanel: ProbePanel? = null

        compose.setContent {
            PlazaTheme {
                ProbeScreen(
                    state = ProbeUiState(panels = listOf(restored)),
                    onBack = {},
                    onRefresh = {},
                    onOpenEditor = { openedPanel = it },
                    onDismissEditor = {},
                    onSavePanel = { _, _, _, _ -> },
                    onRemovePanel = {},
                    onLoadCardLatencies = { _, _ -> },
                    onOpenNode = { _, _ -> },
                )
            }
        }

        val accessText = runBlocking { getString(Res.string.probe_error_access) }
        val reloginLabel = runBlocking { getString(Res.string.probe_auth_relogin) }
        val noNodesText = runBlocking { getString(Res.string.probe_no_nodes) }

        compose.onNodeWithText(accessText).assertIsDisplayed()
        compose.onNodeWithText(reloginLabel).assertIsDisplayed().performClick()
        assertEquals(restored, openedPanel)
        compose.onNodeWithText(noNodesText).assertDoesNotExist()
    }

    @Test
    fun `restored Lite API key panel with empty snapshot shows replace-key action`() {
        val restored = ProbePanel(
            id = "lite-key",
            name = "Restored Key",
            address = "https://key.example",
            kind = ProbeKind.LITE,
            snapshot = ProbeSnapshot(emptyList(), 0L),
            refreshError = ProbeError.ACCESS,
            authMode = ProbeAuthMode.API_KEY,
        )
        var openedPanel: ProbePanel? = null

        compose.setContent {
            PlazaTheme {
                ProbeScreen(
                    state = ProbeUiState(panels = listOf(restored)),
                    onBack = {},
                    onRefresh = {},
                    onOpenEditor = { openedPanel = it },
                    onDismissEditor = {},
                    onSavePanel = { _, _, _, _ -> },
                    onRemovePanel = {},
                    onLoadCardLatencies = { _, _ -> },
                    onOpenNode = { _, _ -> },
                )
            }
        }

        val replaceKeyLabel = runBlocking { getString(Res.string.probe_auth_replace_key) }
        compose.onNodeWithText(replaceKeyLabel).assertIsDisplayed().performClick()
        assertEquals(restored, openedPanel)
    }
}
