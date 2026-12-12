package io.github.plaza.designsys.theme

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.component.LayerCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-xxhdpi")
class CardShadowTallContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `light mode card shadow renders a very tall lazy item without crashing`() {
        composeRule.setContent {
            PlazaTheme(darkTheme = false) {
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        LayerCard(modifier = Modifier.fillMaxWidth()) {
                            Text("Opening post")
                            // 40,000dp × 360dp at xxhdpi ≈ 130MB as an Alpha8 bitmap, past RecordingCanvas's 100MB cap.
                            repeat(20) { Box(Modifier.fillMaxWidth().height(2_000.dp)) }
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("Opening post").assertIsDisplayed()
    }
}
