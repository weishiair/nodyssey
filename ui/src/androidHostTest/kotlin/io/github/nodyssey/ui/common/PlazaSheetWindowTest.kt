package io.github.nodyssey.ui.common

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.nodyssey.ui.postdetail.ThreadFloorJumpSheet
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class PlazaSheetWindowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `floor jump modal sheet keeps resize softInputMode across parent recompositions`() {
        var maxFloor by mutableIntStateOf(31)
        composeRule.setContent {
            PlazaTheme {
                ThreadFloorJumpSheet(
                    currentFloor = 12,
                    maxFloor = maxFloor,
                    onDismiss = {},
                    onGo = {},
                    onOriginal = {},
                    onLatest = {},
                    onResume = null,
                )
            }
        }

        composeRule.onNodeWithText("跳到楼层").assertIsDisplayed()
        composeRule.onNodeWithText("前往").assertIsDisplayed()
        assertLatestDialogResizesForIme()

        // Recompose the parent so ModalBottomSheetDialog's SideEffect runs updateParameters again.
        composeRule.runOnIdle { maxFloor = 45 }
        composeRule.waitForIdle()
        assertLatestDialogResizesForIme()
    }

    private fun assertLatestDialogResizesForIme() {
        composeRule.runOnIdle {
            val dialog = ShadowDialog.getLatestDialog()
            assertNotNull("Expected an active ModalBottomSheet dialog", dialog)
            val window = requireNotNull(dialog.window)

            @Suppress("DEPRECATION")
            val expectedAdjust = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            val actualAdjust = window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
            assertEquals(expectedAdjust, actualAdjust)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                assertEquals(0, window.attributes.fitInsetsTypes)
            }
        }
    }
}
