package io.github.nodyssey.platform

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import androidx.core.net.toUri
import io.github.nodyssey.data.composer.ImagePreparer
import io.github.nodyssey.data.composer.originalUpload
import io.github.nodyssey.data.composer.withExtension
import io.github.nodyssey.data.imagehost.ImageHostError
import io.github.nodyssey.data.imagehost.ImageHostException
import io.github.nodyssey.data.imagehost.ImageHostUpload
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.image.isAnimatedWebp
import kotlinx.coroutines.withContext
import okio.buffer
import okio.source
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Decodes a `content://` URI at a bounded size and re-encodes it as WebP.
 *
 * The two-pass `inJustDecodeBounds` read is what keeps a settings-screen-sized heap from meeting a
 * 50-megapixel photo: the second pass subsamples during decode, so the full-resolution bitmap never
 * exists. WebP rather than JPEG because it is the smallest format all six hosts accept, and because
 * nodeimage.com re-encodes to it regardless (its own uploader renames every file to `.webp`) — a
 * JPEG would simply be encoded twice for nothing.
 *
 * GIFs and animated WebP pass through untouched: a Bitmap would keep only the first frame.
 */
class DefaultImagePreparer(
    context: Context,
    private val dispatchers: AppDispatchers,
) : ImagePreparer {
    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override suspend fun prepare(source: String, displayName: String): ImageHostUpload =
        withContext(dispatchers.io) {
            val uri = runCatching { source.toUri() }.getOrNull()
                ?: throw ImageHostException(ImageHostError.Unparsable, detail = displayName)
            val mimeType = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()

            if (mimeType == MIME_GIF) {
                val bytes = readAll(uri, displayName)
                return@withContext ImageHostUpload(bytes, displayName.withExtension("gif"), MIME_GIF)
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val animatedWebp = runCatching {
                resolver.openInputStream(uri)?.source()?.buffer()?.use { input ->
                    if (input.isAnimatedWebp()) {
                        return@use ImageHostUpload(input.readByteArray(), displayName.withExtension("webp"), MIME_WEBP)
                    }
                    BitmapFactory.decodeStream(input.inputStream(), null, bounds)
                    null
                }
            }.getOrNull()
            if (animatedWebp != null) return@withContext animatedWebp

            val bitmap = decodeBounded(uri, bounds)
                ?: return@withContext readAll(uri, displayName).let { bytes ->
                    // Undecodable but readable: hand the original over and let the host judge it.
                    ImageHostUpload(bytes, displayName, mimeType.ifBlank { MIME_OCTET })
                }

            ImageHostUpload(
                bytes = bitmap.encodeWebp(),
                fileName = displayName.withExtension("webp"),
                mimeType = MIME_WEBP,
            )
        }

    override suspend fun original(source: String, displayName: String): ImageHostUpload =
        withContext(dispatchers.io) {
            val uri = runCatching { source.toUri() }.getOrNull()
                ?: throw ImageHostException(ImageHostError.Unparsable, detail = displayName)
            originalUpload(readAll(uri, displayName), displayName)
        } ?: prepare(source, displayName)

    private fun readAll(uri: Uri, displayName: String): ByteArray =
        runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }
            .getOrNull()
            ?: throw ImageHostException(ImageHostError.Unparsable, detail = displayName)

    private fun decodeBounded(uri: Uri, bounds: BitmapFactory.Options): Bitmap? = runCatching {
        val longestEdge = max(bounds.outWidth, bounds.outHeight)
        if (longestEdge <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = generateSequence(1) { it * 2 }.first { longestEdge / it <= MAX_EDGE_PX }
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        decoded?.scaledToBound()
    }.getOrNull()

    private fun Bitmap.scaledToBound(): Bitmap {
        val longestEdge = max(width, height)
        if (longestEdge <= MAX_EDGE_PX) return this
        val ratio = MAX_EDGE_PX.toFloat() / longestEdge
        return scale(
            width = (width * ratio).toInt().coerceAtLeast(1),
            height = (height * ratio).toInt().coerceAtLeast(1),
        )
    }

    private fun Bitmap.encodeWebp(): ByteArray =
        ByteArrayOutputStream().use { stream ->
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.WEBP
            }
            compress(format, WEBP_QUALITY, stream)
            stream.toByteArray()
        }

    private companion object {
        /**
         * Forum images are read on a phone and, at most, on a laptop. 2048 covers a full-width image
         * on a retina display; beyond that the extra bytes buy nothing anyone will see.
         */
        const val MAX_EDGE_PX = 2048
        const val WEBP_QUALITY = 86
        const val MIME_WEBP = "image/webp"
        const val MIME_GIF = "image/gif"
        const val MIME_OCTET = "application/octet-stream"
    }
}
