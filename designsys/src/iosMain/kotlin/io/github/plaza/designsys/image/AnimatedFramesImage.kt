package io.github.plaza.designsys.image

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntSize
import coil3.Canvas
import coil3.Image
import coil3.asImage
import org.jetbrains.skia.Bitmap

data class AnimatedFrame(val bitmap: ImageBitmap, val skiaBitmap: Bitmap, val durationMs: Int)

class AnimatedFramesImage(
    val frames: List<AnimatedFrame>,
    override val width: Int,
    override val height: Int,
    override val sourceSize: IntSize = IntSize(width, height),
) : Image,
    SourceImageSize {
    private val timeline = FrameTimeline(frames.map { it.durationMs })
    private val poster = frames.first().skiaBitmap.asImage()
    override val shareable: Boolean = true
    override val size: Long = frames.sumOf { it.skiaBitmap.computeByteSize().toLong() }

    override fun draw(canvas: Canvas) = poster.draw(canvas)

    fun frameIndexAt(elapsedMs: Long): Int = timeline.frameIndexAt(elapsedMs)

    fun remainingMsInFrame(elapsedMs: Long): Long = timeline.remainingMsInFrame(elapsedMs)
}
