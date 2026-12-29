package io.github.plaza.designsys.image

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter

internal actual val platformDefersBlockImages = true
internal actual val platformUsesVectorSvg = true

@Composable
actual fun AnimatedAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier,
    alignment: Alignment,
    contentScale: ContentScale,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)?,
    onError: ((AsyncImagePainter.State.Error) -> Unit)?,
) {
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        modifier = modifier,
        alignment = alignment,
        contentScale = contentScale,
        onSuccess = onSuccess,
        onError = onError,
    )
}

@Composable
internal actual fun rememberAnimatedPainter(painter: AsyncImagePainter): Painter = painter
