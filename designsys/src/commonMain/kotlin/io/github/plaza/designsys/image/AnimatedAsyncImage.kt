package io.github.plaza.designsys.image

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.unit.IntSize
import coil3.compose.AsyncImagePainter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt
import coil3.Image as CoilImage

internal expect val platformDefersBlockImages: Boolean

@Composable
expect fun AnimatedAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
)

@Composable
internal expect fun rememberAnimatedPainter(painter: AsyncImagePainter): Painter

@Composable
internal fun FrameAwareImage(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier,
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
) {
    // Visibility belongs to the placement. Swapping painters must not detach the caller's gestures.
    val visibilityModifier = (painter as? AnimatedFramePainter)?.let { frames ->
        var shown by remember { mutableStateOf(false) }
        if (shown) frames.VisibleCopyEffect()
        Modifier.onVisibilityChanged(minFractionVisible = 0f) { shown = it }
    } ?: Modifier
    Image(
        painter = painter,
        contentDescription = contentDescription,
        modifier = modifier.then(visibilityModifier),
        alignment = alignment,
        contentScale = contentScale,
    )
}

internal class AnimatedFramePainter(sourceSize: IntSize, private val currentFrame: () -> ImageBitmap) : Painter() {
    override val intrinsicSize = Size(sourceSize.width.toFloat(), sourceSize.height.toFloat())

    // Repeated stickers share one painter, but each inline placement enters and exits independently.
    private var visibleCopies = 0
    private val visibility = MutableStateFlow(false)
    val visible = visibility.asStateFlow()

    @Composable
    fun VisibleCopyEffect() {
        DisposableEffect(this) {
            visibleCopies++
            visibility.value = true
            onDispose {
                visibleCopies--
                visibility.value = visibleCopies > 0
            }
        }
    }

    override fun DrawScope.onDraw() {
        val destination = IntSize(size.width.roundToInt(), size.height.roundToInt())
        if (destination.width <= 0 || destination.height <= 0) return
        drawImage(image = currentFrame(), dstSize = destination)
    }
}

/** Original dimensions for layout when the decoder retains a smaller raster. */
internal interface SourceImageSize {
    val sourceSize: IntSize
}

internal val CoilImage.naturalSize: IntSize
    get() = (this as? SourceImageSize)?.sourceSize ?: IntSize(width, height)
