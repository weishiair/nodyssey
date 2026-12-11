package io.github.nodyssey.platform

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import io.github.plaza.core.AppDispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DefaultImagePreparerTest {
    @get:Rule
    val files = TemporaryFolder()

    private val preparer = DefaultImagePreparer(ApplicationProvider.getApplicationContext(), AppDispatchers())

    @Test
    fun `upload keeps both WebP frames even if the picker names it JPEG`() = runTest {
        // Two 8×8 frames, red then blue, encoded as lossless WebP.
        val animation = Base64.getDecoder().decode(
            "UklGRoQAAABXRUJQVlA4WAoAAAACAAAABwAABwAAQU5JTQYAAAAAAAAAAABBTk1GKAAAAAAAAAAAAAcAAAcAAGQAAAJWUDhMDwAA" +
                "AC8HwAEABxD9j/4HIqL/AQBBTk1GKAAAAAAAAAAAAAcAAAcAAGQAAABWUDhMDwAAAC8HwAEABxDR//4HIqL/AQA=",
        )
        val file = files.newFile("picked.jpg").apply { writeBytes(animation) }

        val upload = preparer.prepare(file.toUri().toString(), file.name)

        assertEquals("picked.webp", upload.fileName)
        assertEquals("image/webp", upload.mimeType)
        assertArrayEquals(animation, upload.bytes)
    }

    @Test
    fun `upload still downsizes an ordinary WebP photo`() = runTest {
        val file = files.newFile("photo.webp")
        file.outputStream().use { output ->
            check(createBitmap(2400, 24).compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, output))
        }

        val upload = preparer.prepare(file.toUri().toString(), file.name)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(upload.bytes, 0, upload.bytes.size, bounds)

        assertEquals(1200, bounds.outWidth)
    }
}
