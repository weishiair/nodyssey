package io.github.plaza.designsys.image

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.richtext.imageClicks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnimatedFramePainterTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a tap started on the placeholder still opens the image when the animation arrives`() {
        val frame = ImageBitmap(1, 1)
        var painter by mutableStateOf<Painter>(BitmapPainter(frame))
        val opened = mutableListOf<String>()
        composeRule.setContent {
            FrameAwareImage(painter, null, Modifier.size(64.dp).testTag("image").imageClicks("sticker") { opened += it })
        }

        composeRule.onNodeWithTag("image").performTouchInput { down(center) }
        composeRule.runOnIdle { painter = AnimatedFramePainter(IntSize(1, 1)) { frame } }
        composeRule.onNodeWithTag("image").performTouchInput { up() }
        composeRule.runOnIdle { assertEquals(listOf("sticker"), opened) }
    }

    @Test
    fun `a shared animation stops only after its last partially visible copy leaves the window`() {
        val frame = ImageBitmap(1, 1)
        val original = AnimatedFramePainter(IntSize(1, 1)) { frame }
        val replacement = AnimatedFramePainter(IntSize(1, 1)) { frame }
        var showFirst by mutableStateOf(true)
        var second by mutableStateOf(original)
        var offset by mutableStateOf((-32).dp)
        composeRule.setContent {
            Box(Modifier.fillMaxSize()) {
                if (showFirst) FrameAwareImage(original, null, Modifier.size(64.dp))
                Box(Modifier.offset { IntOffset(offset.roundToPx(), 0) }) {
                    FrameAwareImage(second, null, Modifier.size(64.dp))
                }
            }
        }
        composeRule.runOnIdle {
            assertTrue(original.visible.value)
            showFirst = false
        }
        composeRule.runOnIdle {
            assertTrue(original.visible.value)
            offset = (-256).dp
        }
        composeRule.runOnIdle {
            assertFalse(original.visible.value)
            offset = 0.dp
        }
        composeRule.runOnIdle {
            assertTrue(original.visible.value)
            second = replacement
        }
        composeRule.runOnIdle {
            assertFalse(original.visible.value)
            assertTrue(replacement.visible.value)
        }
    }
}
