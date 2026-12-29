package io.github.nodyssey

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import coil3.ColorImage
import io.github.plaza.designsys.image.AndroidAnimatedSvg
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

class AnimatedSvgPlaybackTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun largeSvgReachesTheFirstFrame() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 4000">
                <!--${"x".repeat(2_100_000)}-->
                <rect width="800" height="4000" fill="red"><animate attributeName="opacity" values="0;1" dur="1s"/></rect>
            </svg>
        """.trimIndent()
        assertPlayback(svg, true)
    }

    @Test
    fun brokenImageKeepsTheStaticFallbackAfterPageCompletion() {
        assertPlayback("<svg><broken", false)
    }

    private fun assertPlayback(svg: String, expected: Boolean) {
        val result = CompletableFuture<Boolean>()
        val player = AndroidAnimatedSvg(ColorImage(width = 800, height = 4000), svg.toByteArray())
        compose.setContent {
            player.Playback(Modifier.aspectRatio(0.2f), onReady = { result.complete(true) }, onFailed = { result.complete(false) })
        }
        assertEquals(expected, result.get(15, TimeUnit.SECONDS))
    }
}
