package io.github.plaza.designsys.image

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import coil3.Image
import coil3.compose.AsyncImagePainter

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

/** Original dimensions for layout when the decoder retains a smaller raster. */
internal interface SourceImageSize {
    val sourceSize: IntSize
}

internal val Image.naturalSize: IntSize
    get() = (this as? SourceImageSize)?.sourceSize ?: IntSize(width, height)
