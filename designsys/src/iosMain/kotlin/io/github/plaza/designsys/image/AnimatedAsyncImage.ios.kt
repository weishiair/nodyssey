package io.github.plaza.designsys.image

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.size.SizeResolver
import io.github.plaza.designsys.theme.LocalEinkMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillResignActiveNotification
import kotlin.math.roundToInt
import kotlin.time.TimeSource

private object AnimationClock {
    val epoch = TimeSource.Monotonic.markNow()
    val active = MutableStateFlow(UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive)

    init {
        val center = NSNotificationCenter.defaultCenter
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, null) { active.value = true }
        center.addObserverForName(UIApplicationWillResignActiveNotification, null, null) { active.value = false }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, null) { active.value = false }
    }
}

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
    val context = LocalPlatformContext.current
    val constraints = rememberConstraintsSizeResolver()
    val explicit = (model as? ImageRequest)?.defined?.sizeResolver
    val request = remember(model, context, constraints, contentScale) {
        val builder = (model as? ImageRequest)?.newBuilder() ?: ImageRequest.Builder(context).data(model)
        if (explicit == null) {
            builder.size(if (contentScale == ContentScale.None) SizeResolver.ORIGINAL else constraints)
        }
        builder.build()
    }
    val painter = rememberAsyncImagePainter(
        model = request,
        contentScale = contentScale,
        onSuccess = onSuccess,
        onError = onError,
    )
    Image(
        painter = rememberAnimatedPainter(painter),
        contentDescription = contentDescription,
        modifier = if (request.sizeResolver === constraints) modifier.then(constraints) else modifier,
        alignment = alignment,
        contentScale = contentScale,
    )
}

@Composable
internal actual fun rememberAnimatedPainter(painter: AsyncImagePainter): Painter {
    val state by painter.state.collectAsState()
    val animated = (state as? AsyncImagePainter.State.Success)?.result?.image as? AnimatedFramesImage
    if (animated != null && animated.frames.size > 1 && !LocalEinkMode.current) {
        return rememberFramePainter(animated)
    }
    return painter
}

@Composable
private fun rememberFramePainter(animated: AnimatedFramesImage): Painter {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val frameIndex = remember(animated) { mutableIntStateOf(0) }
    LaunchedEffect(animated, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            AnimationClock.active.collectLatest { active ->
                if (active) {
                    while (true) {
                        val elapsed = AnimationClock.epoch.elapsedNow().inWholeMilliseconds
                        frameIndex.intValue = animated.frameIndexAt(elapsed)
                        delay(animated.remainingMsInFrame(elapsed))
                    }
                }
            }
        }
    }
    return remember(animated) {
        object : Painter() {
            override val intrinsicSize = Size(animated.sourceSize.width.toFloat(), animated.sourceSize.height.toFloat())

            override fun DrawScope.onDraw() {
                val destination = IntSize(size.width.roundToInt(), size.height.roundToInt())
                if (destination.width <= 0 || destination.height <= 0) return
                drawImage(
                    image = animated.frames[frameIndex.intValue].bitmap,
                    dstSize = destination,
                )
            }
        }
    }
}
