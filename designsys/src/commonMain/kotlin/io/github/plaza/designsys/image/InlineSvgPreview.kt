package io.github.plaza.designsys.image

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntSize
import coil3.Extras
import coil3.Image
import coil3.request.ImageRequest

internal expect val platformUsesVectorSvg: Boolean

/** An inline still with a play badge. The full-screen request owns the source bytes. */
class AnimatedSvgPreview(val still: Image) : Image by still

/** Coil draws the still. Only the current full-screen page mounts the player. */
interface AnimatedSvgImage : Image {
    @Composable
    fun Playback(
        modifier: Modifier,
        onReady: () -> Unit,
        onFailed: () -> Unit,
        paused: Boolean = false,
    )
}

val InlineSvgPreview = Extras.Key<IntSize?>(default = null)

/** The vector decoder reports isSampled=false even for previews, so each raster size needs its own key. */
fun ImageRequest.Builder.inlineSvgPreview(
    width: Int,
    height: Int,
    maxHeight: Int = height,
): ImageRequest.Builder = apply {
    val pixels = IntSize(width.coerceAtLeast(1), height.coerceAtLeast(1))
    if (!platformUsesVectorSvg) {
        size(pixels.width, pixels.height)
        return@apply
    }
    val visible = IntSize(pixels.width, minOf(pixels.height, maxHeight.coerceAtLeast(1)))
    size(visible.width, visible.height)
    extras.set(InlineSvgPreview, visible)
    memoryCacheKeyExtra("inlineSvg", "${visible.width}x${visible.height}")
}
