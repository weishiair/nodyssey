package io.github.plaza.designsys.image

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.intercept.Interceptor
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import coil3.size.Size
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ImageNetworkPolicyInterceptorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `disabling wifi-only avoids querying network state`() = runTest {
        val request = imageRequest()
        val interceptor = ImageNetworkPolicyInterceptor(flowOf(false)) { error("network state queried") }

        assertSame(request, interceptor.intercept(FakeChain(request)).request)
    }

    @Test
    fun `local files and explicit taps bypass the wifi preference`() = runTest {
        val interceptor = ImageNetworkPolicyInterceptor(flow { error("preference read") }) { error("network state queried") }
        val local = imageRequest().newBuilder().data("file:///offline/avatar.png").build()
        for (request in listOf(local, imageRequest(allowMetered = true))) {
            assertSame(request, interceptor.intercept(FakeChain(request)).request)
        }
    }

    /**
     * A skipped image must not look like a broken one.
     *
     * Without this, the viewer says "图片加载失败" for an image the app deliberately did not fetch,
     * and the user goes looking for a network fault that does not exist — which is exactly what
     * happened on 2026-07-28.
     */
    @Test
    fun `a skipped image is reported as skipped, not as a load failure`() = runTest {
        val chain = FakeChain(imageRequest())
        val interceptor = ImageNetworkPolicyInterceptor(
            imagesOnWifiOnly = flowOf(true),
            hasUnmeteredNetwork = { false },
        )

        val result = interceptor.intercept(chain)

        assertEquals(CachePolicy.DISABLED, chain.proceeded?.networkCachePolicy)
        assertEquals(CachePolicy.ENABLED, chain.proceeded?.memoryCachePolicy)
        assertEquals(CachePolicy.ENABLED, chain.proceeded?.diskCachePolicy)
        assertTrue(
            "expected ImagesDeferredException, was ${(result as? ErrorResult)?.throwable}",
            (result as ErrorResult).throwable is ImagesDeferredException,
        )
    }

    /** On Wi-Fi the interceptor is a pass-through, and a real error stays a real error. */
    @Test
    fun `a genuine failure keeps its own cause`() = runTest {
        val cause = IOException("connection reset")
        val chain = FakeChain(imageRequest(), failWith = cause)
        val interceptor = ImageNetworkPolicyInterceptor(
            imagesOnWifiOnly = flowOf(true),
            hasUnmeteredNetwork = { true },
        )

        val result = interceptor.intercept(chain)

        assertSame(chain.request, result.request)
        assertSame(cause, (result as ErrorResult).throwable)
    }

    private fun imageRequest(allowMetered: Boolean = false) =
        ImageRequest
            .Builder(context)
            .data("https://example.invalid/avatar/1.png")
            .allowMeteredImage(allowMetered)
            .build()

    /** Always errors, which is what a cache miss with the network disabled looks like to Coil. */
    private class FakeChain(
        override val request: ImageRequest,
        private val failWith: Throwable = IOException("cache miss"),
    ) : Interceptor.Chain {
        var proceeded: ImageRequest? = null

        override val size: Size get() = Size.ORIGINAL

        override fun withRequest(request: ImageRequest): Interceptor.Chain =
            FakeChain(request, failWith).also { proceeded = request }

        override fun withSize(size: Size): Interceptor.Chain = this

        override suspend fun proceed(): ImageResult =
            ErrorResult(image = null, request = request, throwable = failWith)
    }
}
