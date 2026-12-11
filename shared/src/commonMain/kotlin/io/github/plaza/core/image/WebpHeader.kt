package io.github.plaza.core.image

import okio.Buffer
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8

private val riff = "RIFF".encodeUtf8()
private val webpExtended = "WEBPVP8X".encodeUtf8()
private const val VP8X_FLAGS_OFFSET = 20L
private const val ANIMATION_FLAG = 0x02

/**
 * Reads the [WebP animation flag](https://developers.google.com/speed/webp/docs/riff_container#extended_file_format)
 * without consuming the source.
 */
fun BufferedSource.isAnimatedWebp(): Boolean =
    rangeEquals(0, riff) && rangeEquals(8, webpExtended) &&
        request(VP8X_FLAGS_OFFSET + 1) && buffer[VP8X_FLAGS_OFFSET].toInt() and ANIMATION_FLAG != 0

fun ByteArray.isAnimatedWebp(): Boolean =
    Buffer().write(this, 0, minOf(size, (VP8X_FLAGS_OFFSET + 1).toInt())).isAnimatedWebp()
