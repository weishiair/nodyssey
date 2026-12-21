package io.github.nodyssey

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.scene.OverlayScene

internal data object ViewerKey : NavMetadataKey<ViewerPresentation>

internal class ViewerPresentation(val properties: DialogProperties?, val close: () -> Unit)

internal const val VIEWER_SCALE = 0.88f

internal expect val viewerDialogProperties: DialogProperties?

internal val ImageViewerKey.dialogProperties: DialogProperties?
    get() = viewerDialogProperties.takeIf { overConversation }

// DialogSceneStrategy removes the window immediately on pop. OverlayScene.onRemove lets the
// viewer fade away over the same ModalBottomSheet instead of opening that sheet a second time.
internal data class ViewerOverlay<T : Any>(
    private val viewer: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    private val properties: DialogProperties,
    private val close: () -> Unit,
    private val eink: Boolean,
    private val enter: FiniteAnimationSpec<Float>,
    private val exit: FiniteAnimationSpec<Float>,
) : OverlayScene<T> {
    override val key = viewer.contentKey
    override val entries = listOf(viewer)
    override val overlaidEntries = previousEntries
    private val progress = Animatable(if (eink) 1f else 0f)
    private var closing = false

    override val content: @Composable () -> Unit = {
        val lifecycleOwner = rememberLifecycleOwner()
        Dialog(onDismissRequest = close, properties = properties) {
            LaunchedEffect(Unit) {
                if (!eink && !closing) progress.animateTo(1f, enter)
            }
            CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) {
                Box(
                    Modifier.graphicsLayer {
                        alpha = progress.value
                        scaleX = VIEWER_SCALE + (1f - VIEWER_SCALE) * progress.value
                        scaleY = scaleX
                    },
                ) {
                    viewer.Content()
                }
            }
        }
    }

    override suspend fun onRemove() {
        closing = true
        if (!eink) progress.animateTo(0f, exit)
    }
}
