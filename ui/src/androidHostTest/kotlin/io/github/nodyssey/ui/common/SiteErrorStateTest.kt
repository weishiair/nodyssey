package io.github.nodyssey.ui.common

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h1100dp")
class SiteErrorStateTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the security check state offers the web page on android and tapping it opens the browser`() {
        var opened = 0
        composeRule.setContent {
            PlazaTheme {
                SiteErrorState(
                    error = SiteError.SecurityCheck("https://www.nodeseek.com/post-1088216-1"),
                    onRetry = {},
                    onOpenBrowser = { opened++ },
                    onVerify = {},
                )
            }
        }

        composeRule.onNodeWithText("论坛正在进行安全检查").assertExists()
        composeRule.onNodeWithText("在网页中打开").performClick()

        assertEquals(1, opened)
    }
}
