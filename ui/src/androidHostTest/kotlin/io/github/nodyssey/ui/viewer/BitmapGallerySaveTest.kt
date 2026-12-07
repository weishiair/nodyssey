package io.github.nodyssey.ui.viewer

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.provider.MediaStore.Images.Media
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import io.github.plaza.core.AppDispatchers
import io.github.plaza.designsys.image.ImageNetworkPolicyInterceptor
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.IOException

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapGallerySaveTest {
    @get:Rule val compose = createComposeRule()

    private val resolver = shadowOf(ApplicationProvider.getApplicationContext<Context>().contentResolver)
    private val uri = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, 1)

    @After
    fun resetImageLoader() {
        SingletonImageLoader.reset()
    }

    private fun saveTo(output: ByteArrayOutputStream): SaveOutcome {
        resolver.setNextDatabaseIdForInserts(0)
        resolver.registerOutputStream(uri, output)
        lateinit var saver: ImageGallerySaver
        compose.setContent { saver = rememberImageGallerySaver(AppDispatchers()) }
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        return runBlocking { saver.save(bitmap.asImageBitmap(), "calculator.png") }
    }

    @Test
    fun `bitmap is published as a readable PNG in the requested gallery directory`() {
        val output = ByteArrayOutputStream()
        assertEquals(SaveOutcome.SAVED, saveTo(output))
        val inserted = resolver.insertStatements.single().contentValues
        assertEquals("calculator.png", inserted.getAsString(Media.DISPLAY_NAME))
        assertEquals("Pictures/NodeSeek", inserted.getAsString(Media.RELATIVE_PATH))
        assertEquals("image/png", inserted.getAsString(Media.MIME_TYPE))
        assertEquals(1, inserted.getAsInteger(Media.IS_PENDING))
        assertEquals(0, resolver.updateStatements.single().contentValues.getAsInteger(Media.IS_PENDING))
        val bytes = output.toByteArray()
        assertEquals("image/png", sniffImageMime(bytes)?.value)
        assertEquals(Color.RED, BitmapFactory.decodeByteArray(bytes, 0, bytes.size).getPixel(0, 0))
    }

    @Test
    fun `stream close failure removes pending image without publishing it`() {
        val output = object : ByteArrayOutputStream() {
            override fun close() = throw IOException("close failed")
        }
        assertEquals(SaveOutcome.FAILED, saveTo(output))
        assertTrue(resolver.updateStatements.isEmpty())
        assertEquals(listOf(uri), resolver.deletedUris)
    }

    @Test
    fun `manual url save bypasses the wifi-only deferral interceptor`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val networkBitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context)
                .diskCache(null)
                .components {
                    add(
                        ImageNetworkPolicyInterceptor(
                            imagesOnWifiOnly = flowOf(true),
                            hasUnmeteredNetwork = { false },
                        ),
                    )
                    add(
                        Interceptor { chain ->
                            if (!chain.request.networkCachePolicy.readEnabled) {
                                ErrorResult(null, chain.request, IOException("network disabled"))
                            } else {
                                SuccessResult(networkBitmap.asImage(), chain.request, DataSource.NETWORK)
                            }
                        },
                    )
                }
                .build(),
        )
        val output = ByteArrayOutputStream()
        resolver.setNextDatabaseIdForInserts(0)
        resolver.registerOutputStream(uri, output)
        lateinit var saver: ImageGallerySaver
        compose.setContent { saver = rememberImageGallerySaver(AppDispatchers()) }

        assertEquals(SaveOutcome.SAVED, runBlocking { saver.save("https://example.test/photo.jpg") })
        assertEquals(Color.BLUE, BitmapFactory.decodeByteArray(output.toByteArray(), 0, output.size()).getPixel(0, 0))
    }
}
