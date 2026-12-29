package io.github.plaza.designsys.image

import coil3.Extras
import coil3.request.ImageRequest

val InlineSvgPreview = Extras.Key(default = false)

/** Keep the raster preview separate from the vector used for measurement and full-screen zoom. */
fun ImageRequest.Builder.inlineSvgPreview(
    width: Int,
    height: Int,
): ImageRequest.Builder = apply {
    size(width, height)
    extras.set(InlineSvgPreview, true)
    memoryCacheKeyExtra("inlineSvg", "${width}x$height")
    preferDiskCache(true)
}
