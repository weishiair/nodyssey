package io.github.nodyssey.ui.tools

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import io.github.nodyssey.ui.resources.probe_test_and_save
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

    @Test
    fun `a network failure on one panel does not hide verification for another panel`() {
        val offline = ProbePanel(
            id = "offline",
            name = "Offline",
            address = "https://offline.example",
            kind = ProbeKind.KOMARI,
            snapshot = ProbeSnapshot(emptyList(), 0L),
            refreshError = ProbeError.NETWORK,
        )
        val protected = offline.copy(
            id = "protected",
            name = "Protected",
            address = "https://cf.example",
            kind = ProbeKind.CFSM,
            refreshError = ProbeError.TURNSTILE_REQUIRED,
        )
        var addressToVerify: String? = null
        var verified: (() -> Unit)? = null
        var refreshedPanel: String? = null

        compose.setContent {
            PlazaTheme {
                ProbeScreen(
                    state = ProbeUiState(panels = listOf(offline, protected)),
                    onBack = {},
                    onRefresh = {},
                    onRefreshPanel = { refreshedPanel = it },
                    onOpenNode = { _, _ -> },
                    onOpenEditor = {},
                    onDismissEditor = {},
                    onSavePanel = { _, _, _, _ -> },
                    onRemovePanel = {},
                    onOpenTurnstile = { address, afterVerified ->
                        addressToVerify = address
                        verified = afterVerified
                    },
                )
            }
        }

        val verify = runBlocking { getString(Res.string.probe_verify_turnstile) }
        compose.onNodeWithText(verify).performClick()
        compose.runOnIdle {
            assertEquals(protected.address, addressToVerify)
            assertEquals(null, refreshedPanel)
            requireNotNull(verified).invoke()
            assertEquals(protected.id, refreshedPanel)
        }
    }

    @Test
    fun `saving after verification can ask for verification again without closing the form`() {
        val panel = ProbePanel(
            id = "protected",
            name = "Protected",
            address = "https://cf.example",
            kind = ProbeKind.CFSM,
            snapshot = ProbeSnapshot(emptyList(), 0L),
        )
        val editor = mutableStateOf(ProbeEditorState(panel = panel, error = ProbeError.TURNSTILE_REQUIRED))
        var verifyAttempts = 0
        var saveAttempts = 0

        compose.setContent {
            PlazaTheme {
                ProbeEditorSheet(
                    editor = editor.value,
                    onDismiss = {},
                    onSave = { _, _, _, _ ->
                        saveAttempts++
                        editor.value = editor.value.copy(error = ProbeError.TURNSTILE_REQUIRED)
                    },
                    onRemove = {},
                    onOpenTurnstile = { _, verified ->
                        verifyAttempts++
                        verified()
                    },
                )
            }
        }

        val verify = runBlocking { getString(Res.string.probe_verify_turnstile) }
        val save = runBlocking { getString(Res.string.probe_test_and_save) }
        compose.onNodeWithText(verify).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, saveAttempts) }

        compose.onNodeWithText(save).performScrollTo().performClick()
        compose.onNodeWithText(verify).performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, saveAttempts)
            assertEquals(2, verifyAttempts)
        }
    }
}
