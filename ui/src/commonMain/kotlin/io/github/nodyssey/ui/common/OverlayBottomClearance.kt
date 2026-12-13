package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.component.PlazaFabHeight
import io.github.plaza.designsys.theme.Spacing

/** Space above the bottom safe area occupied by a `Scaffold` FAB (`16.dp + 56.dp`). */
internal val FabOverlayBottomClearance: Dp = Spacing.lg + PlazaFabHeight

/**
 * Tracks bottom-anchored chrome (reading controls, floating action buttons, page rails) on the
 * currently composed screen(s) so shell-level overlays such as the clipboard post prompt sit clear
 * of them instead of overlapping them.
 *
 * Values are measured above `WindowInsets.safeDrawing`'s bottom edge — the same baseline shared by
 * each page's `Scaffold` snackbar host and the shell snackbar overlay.
 */
internal class OverlayBottomClearanceState {
    private val clearances = mutableStateMapOf<Any, Dp>()

    val clearance: Dp
        get() = clearances.values.maxOrNull()?.coerceAtLeast(0.dp) ?: 0.dp

    fun update(token: Any, clearance: Dp) {
        val normalized = clearance.coerceAtLeast(0.dp)
        if (normalized > 0.dp) {
            if (clearances[token] != normalized) clearances[token] = normalized
        } else if (token in clearances) {
            clearances.remove(token)
        }
    }

    fun remove(token: Any) {
        clearances.remove(token)
    }
}

internal val LocalOverlayBottomClearance = staticCompositionLocalOf<OverlayBottomClearanceState?> { null }

/**
 * Declares [clearance] above `WindowInsets.safeDrawing`'s bottom edge for bottom-anchored controls
 * owned by this composable, clearing automatically when the composable leaves the tree.
 */
@Composable
internal fun ReportOverlayBottomClearance(clearance: Dp) {
    val state = LocalOverlayBottomClearance.current ?: return
    val token = remember { Any() }
    DisposableEffect(state, token) {
        onDispose { state.remove(token) }
    }
    SideEffect {
        state.update(token, clearance)
    }
}
