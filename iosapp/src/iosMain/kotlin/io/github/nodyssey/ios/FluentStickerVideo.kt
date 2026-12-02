@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package io.github.nodyssey.ios

import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.unit.IntSize
import io.github.plaza.designsys.image.AnimatedFrame
import io.github.plaza.designsys.image.AnimatedFramesImage
import kotlinx.cinterop.rawValue
import kotlinx.cinterop.readValue
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.impl.use
import platform.AVFoundation.AVAssetReader
import platform.AVFoundation.AVAssetReaderStatusCompleted
import platform.AVFoundation.AVAssetReaderTrackOutput
import platform.AVFoundation.AVAssetTrack
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.naturalSize
import platform.AVFoundation.timeRange
import platform.AVFoundation.tracksWithMediaType
import platform.CoreFoundation.CFGetTypeID
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringCompare
import platform.CoreFoundation.CFStringGetTypeID
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFCompareEqualTo
import platform.CoreMedia.CMSampleBufferGetDuration
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferGetPresentationTimeStamp
import platform.CoreMedia.CMTimeGetSeconds
import platform.CoreVideo.CVBufferGetAttachment
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetPixelFormatType
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVImageBufferAlphaChannelModeKey
import platform.CoreVideo.kCVImageBufferAlphaChannelMode_StraightAlpha
import platform.CoreVideo.kCVPixelBufferHeightKey
import platform.CoreVideo.kCVPixelBufferLock_ReadOnly
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelBufferWidthKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val MAX_EDGE = 192
private const val MAX_FRAME_BYTES = 12 * 1024 * 1024
private const val MAX_DECODED_EDGE = 2048
private const val MAX_FRAMES = 90
private const val MIN_INTERVAL_MS = 33L

internal suspend fun decodeFluentSticker(bytes: ByteArray): AnimatedFramesImage? {
    if (bytes.isEmpty()) return null
    val file = NSTemporaryDirectory().toPath() / (NSUUID().UUIDString() + ".mov")
    try {
        FileSystem.SYSTEM.write(file) { write(bytes) }
        val asset = AVURLAsset(NSURL.fileURLWithPath(file.toString()), options = null)
        val track = asset.tracksWithMediaType(AVMediaTypeVideo).firstOrNull() as? AVAssetTrack ?: return null
        val sourceSize = track.naturalSize.useContents {
            if (width <= 0 || height <= 0) return null
            IntSize(width.roundToInt(), height.roundToInt())
        }
        val scale = minOf(1.0, MAX_EDGE.toDouble() / maxOf(sourceSize.width, sourceSize.height))
        val target = ImageInfo(
            (sourceSize.width * scale).roundToInt().coerceAtLeast(1),
            (sourceSize.height * scale).roundToInt().coerceAtLeast(1),
            ColorType.BGRA_8888,
            ColorAlphaType.PREMUL,
        )
        val settings = mapOf<Any?, Any>(
            pixelFormatKey to kCVPixelFormatType_32BGRA.toInt(),
            widthKey to target.width,
            heightKey to target.height,
        )
        val reader = AVAssetReader.assetReaderWithAsset(asset, error = null) ?: return null
        val output = AVAssetReaderTrackOutput(track, settings)
        output.alwaysCopiesSampleData = false
        if (!reader.canAddOutput(output)) return null
        reader.addOutput(output)
        if (!reader.startReading()) return null
        try {
            val durationMs = CMTimeGetSeconds(track.timeRange.useContents { duration.readValue() }) * 1000
            val limit = minOf(MAX_FRAMES, MAX_FRAME_BYTES / (target.width * target.height * 4))
            val interval = if (durationMs.isFinite()) maxOf(MIN_INTERVAL_MS, (durationMs / limit).roundToLong()) else MIN_INTERVAL_MS
            return readFrames(reader, output, interval, limit, target, sourceSize)
        } finally {
            reader.cancelReading()
        }
    } finally {
        FileSystem.SYSTEM.delete(file)
    }
}

private suspend fun readFrames(
    reader: AVAssetReader,
    output: AVAssetReaderTrackOutput,
    interval: Long,
    limit: Int,
    target: ImageInfo,
    sourceSize: IntSize,
): AnimatedFramesImage? {
    val frames = mutableListOf<AnimatedFrame>()
    var firstStart = 0L
    var lastStart = 0L
    var end = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val sample = output.copyNextSampleBuffer() ?: break
        try {
            val time = CMTimeGetSeconds(CMSampleBufferGetPresentationTimeStamp(sample)) * 1000
            if (!time.isFinite()) return null
            val start = time.roundToLong()
            val duration = CMTimeGetSeconds(CMSampleBufferGetDuration(sample)) * 1000
            end = start + if (duration.isFinite() && duration > 0) duration.roundToLong() else MIN_INTERVAL_MS
            if (frames.isEmpty()) {
                firstStart = start
            } else {
                // Anchor the sampling schedule to the movie. Measuring every budget interval
                // from the last kept frame can halve a 30 fps movie for a small budget excess.
                val nextStart = firstStart + frames.size * interval
                if (frames.size == limit || start < nextStart || start - lastStart < MIN_INTERVAL_MS) continue
            }
            val buffer = CMSampleBufferGetImageBuffer(sample) ?: return null
            val bitmap = copyBitmap(buffer, target) ?: return null
            if (frames.isNotEmpty()) {
                frames[frames.lastIndex] = frames.last().copy(durationMs = (start - lastStart).toInt())
            }
            frames += AnimatedFrame(bitmap.asComposeImageBitmap(), bitmap, 1)
            lastStart = start
        } finally {
            CFRelease(sample)
        }
    }
    if (reader.status != AVAssetReaderStatusCompleted || frames.isEmpty()) return null
    val last = frames.last()
    frames[frames.lastIndex] = last.copy(durationMs = (end - lastStart).coerceIn(1, Int.MAX_VALUE.toLong()).toInt())
    return AnimatedFramesImage(frames, target.width, target.height, sourceSize)
}

private fun copyBitmap(buffer: CVPixelBufferRef, target: ImageInfo): Bitmap? {
    val width = CVPixelBufferGetWidth(buffer).toInt()
    val height = CVPixelBufferGetHeight(buffer).toInt()
    if (width !in 1..MAX_DECODED_EDGE || height !in 1..MAX_DECODED_EDGE || CVPixelBufferGetPixelFormatType(buffer) != kCVPixelFormatType_32BGRA) return null
    if (CVPixelBufferLockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly) != 0) return null
    try {
        val stride = CVPixelBufferGetBytesPerRow(buffer).toInt()
        val base = CVPixelBufferGetBaseAddress(buffer) ?: return null
        val alphaMode = CVBufferGetAttachment(buffer, kCVImageBufferAlphaChannelModeKey, null)
        val straightAlpha = alphaMode != null && CFGetTypeID(alphaMode) == CFStringGetTypeID() &&
            CFStringCompare(alphaMode.reinterpret(), kCVImageBufferAlphaChannelMode_StraightAlpha, 0u) == kCFCompareEqualTo
        val alpha = if (straightAlpha) ColorAlphaType.UNPREMUL else ColorAlphaType.PREMUL
        // The hardware decoder may ignore the requested size. Borrow its pixels only while
        // locked; Skia handles stride, alpha conversion and resizing into an owned frame.
        return Pixmap().use { pixels ->
            pixels.reset(ImageInfo(width, height, ColorType.BGRA_8888, alpha), base.rawValue, stride)
            pixels.copyFrame(target)
        }
    } finally {
        CVPixelBufferUnlockBaseAddress(buffer, kCVPixelBufferLock_ReadOnly)
    }
}

private fun dictionaryKey(key: CFStringRef?): Any = requireNotNull(CFBridgingRelease(CFRetain(key)))

private val pixelFormatKey = dictionaryKey(kCVPixelBufferPixelFormatTypeKey)
private val widthKey = dictionaryKey(kCVPixelBufferWidthKey)
private val heightKey = dictionaryKey(kCVPixelBufferHeightKey)
