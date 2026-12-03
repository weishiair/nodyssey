package io.github.nodyssey.ios

import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Scale
import coil3.size.pxOrElse
import io.github.plaza.designsys.image.AnimatedFrame
import io.github.plaza.designsys.image.AnimatedFramesImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.ByteString.Companion.encodeUtf8
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use
import kotlin.math.sqrt

@OptIn(ExperimentalCoilApi::class)
internal class IosAnimatedImageDecoder private constructor(
    private val source: ImageSource,
    private val options: Options,
    private val gif: Boolean,
) : Decoder {
    override suspend fun decode(): DecodeResult? {
        // Keep the source readable for Coil's next decoder, including single-frame GIFs.
        val input = source.source().peek()
        if (input.request(MAX_BYTES + 1)) return null
        return Data.makeFromBytes(input.readByteArray()).use { data ->
            try {
                Codec.makeFromData(data).use { codec ->
                    if (codec.frameCount <= 1) return null
                    decodeFrames(codec)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: RuntimeException) {
                // Skiko validates the native readPixels status and throws on error.
                null
            }
        }
    }

    private suspend fun decodeFrames(codec: Codec): DecodeResult? {
        val count = codec.frameCount.coerceAtMost(240)
        val w = codec.width
        val h = codec.height
        // Skia may need a native-size canvas to composite GIF subrectangles, even for a thumbnail.
        if (w !in 1..8192 || h !in 1..8192 || w.toLong() * h > MAX_BYTES / 4) return null
        val requestedWidth = options.size.width.pxOrElse { 0 }
        val requestedHeight = options.size.height.pxOrElse { 0 }
        val requestScale = when {
            requestedWidth == 0 && requestedHeight == 0 -> 1.0
            requestedWidth == 0 -> requestedHeight.toDouble() / h
            requestedHeight == 0 -> requestedWidth.toDouble() / w
            options.scale == Scale.FILL -> maxOf(requestedWidth.toDouble() / w, requestedHeight.toDouble() / h)
            else -> minOf(requestedWidth.toDouble() / w, requestedHeight.toDouble() / h)
        }
        val scale = minOf(
            1.0,
            requestScale,
            options.maxBitmapSize.width.pxOrElse { w }.toDouble() / w,
            options.maxBitmapSize.height.pxOrElse { h }.toDouble() / h,
            sqrt(MAX_BYTES.toDouble() / (4.0 * w * h * count)),
        )
        val width = (w * scale).toInt().coerceAtLeast(1)
        val height = (h * scale).toInt().coerceAtLeast(1)
        val original = ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        val target = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)
        val frames = compositeFrames(codec, count, original, target) ?: return null
        return DecodeResult(AnimatedFramesImage(frames, width, height, IntSize(w, h)), width < w || height < h)
    }

    private suspend fun compositeFrames(codec: Codec, count: Int, original: ImageInfo, target: ImageInfo): List<AnimatedFrame>? {
        val infos = List(count, codec::getFrameInfo)
        val lastUse = IntArray(count) { -1 }
        infos.forEachIndexed { index, info ->
            if (info.requiredFrame in 0 until index - 1) lastUse[info.requiredFrame] = index
        }
        val snapshots = mutableMapOf<Int, Bitmap>()
        val frames = ArrayList<AnimatedFrame>(count)
        var complete = false
        try {
            Bitmap().use { canvas ->
                if (!canvas.allocPixels(original)) return null
                val canvasBytes = canvas.computeByteSize().toLong()
                infos.forEachIndexed { index, info ->
                    currentCoroutineContext().ensureActive()
                    val prior = info.requiredFrame
                    if (prior == -1) {
                        canvas.erase(0)
                    } else if (prior != index - 1) {
                        val saved = snapshots[prior] ?: return null
                        saved.peekPixels()!!.use { src ->
                            canvas.peekPixels()!!.use { dst -> if (!src.readPixels(dst)) return null }
                        }
                        if (lastUse[prior] == index) snapshots.remove(prior)?.close()
                    }
                    codec.readPixels(canvas, index, prior)
                    canvas.peekPixels()!!.use { pixels ->
                        if (lastUse[index] >= 0) {
                            // Bound native-size working memory independently of the scaled output.
                            if ((snapshots.size + 2) * canvasBytes > MAX_BYTES) return null
                            snapshots[index] = pixels.copyFrame(original) ?: return null
                        }
                        val bitmap = pixels.copyFrame(target) ?: return null
                        val duration = if (gif && info.duration < 20) 100 else info.duration.coerceAtLeast(1)
                        frames += AnimatedFrame(bitmap.asComposeImageBitmap(), bitmap, duration)
                    }
                }
            }
            complete = true
            return frames
        } finally {
            snapshots.values.forEach { it.close() }
            if (!complete) frames.forEach { it.skiaBitmap.close() }
        }
    }

    class Factory : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            val src = result.source.source()
            val gif = src.rangeEquals(0, GIF87) || src.rangeEquals(0, GIF89)
            if (!gif && !(
                    src.rangeEquals(0, RIFF) && src.rangeEquals(8, WEBP_EXTENDED) &&
                        src.request(21) && src.buffer[20].toInt() and 2 != 0
                    )
            ) {
                return null
            }
            return IosAnimatedImageDecoder(result.source, options, gif)
        }
    }

    private companion object {
        const val MAX_BYTES = 16L * 1024 * 1024
        val GIF87 = "GIF87a".encodeUtf8()
        val GIF89 = "GIF89a".encodeUtf8()
        val RIFF = "RIFF".encodeUtf8()
        val WEBP_EXTENDED = "WEBPVP8X".encodeUtf8()
    }
}

/** Copies borrowed pixels into independent, immutable storage before the source can change. */
internal fun Pixmap.copyFrame(target: ImageInfo): Bitmap? {
    val bitmap = Bitmap()
    var copied = false
    try {
        if (!bitmap.allocPixels(target)) return null
        val dst = bitmap.peekPixels() ?: return null
        if (!dst.use { scalePixels(it, SamplingMode.LINEAR) }) return null
        bitmap.setImmutable()
        copied = true
        return bitmap
    } finally {
        if (!copied) bitmap.close()
    }
}
