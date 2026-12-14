package io.github.nodyssey.ui.common

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import io.github.nodyssey.model.PostContent
import io.github.nodyssey.ui.postdetail.PostDetailScreen
import io.github.nodyssey.ui.postdetail.PostDetailUiState
import io.github.plaza.core.richtext.InlineNode
import io.github.plaza.core.richtext.RichNode
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Shell-level snackbar clearance: tracks the tallest visible screen chrome and releases it when
 * screens leave composition or hide their bottom controls.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class OverlayBottomClearanceTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `keeps the maximum clearance across visible screens and releases disposed entries`() {
        val clearanceState = OverlayBottomClearanceState()
        var showTallerPane by mutableStateOf(true)
        var showShorterPane by mutableStateOf(true)

        composeRule.setContent {
            CompositionLocalProvider(LocalOverlayBottomClearance provides clearanceState) {
                if (showShorterPane) ReportOverlayBottomClearance(48.dp)
                if (showTallerPane) ReportOverlayBottomClearance(76.dp)
            }
        }
        composeRule.waitForIdle()
        assertEquals(76.dp, clearanceState.clearance)

        showTallerPane = false
        composeRule.waitForIdle()
        assertEquals(48.dp, clearanceState.clearance)

        showShorterPane = false
        composeRule.waitForIdle()
        assertEquals(0.dp, clearanceState.clearance)
    }

    @Test
    fun `clamps non-positive values and drops clearance when cleared`() {
        val state = OverlayBottomClearanceState()
        val token = Any()

        state.update(token, (-12).dp)
        assertEquals(0.dp, state.clearance)

        state.update(token, 56.dp)
        assertEquals(56.dp, state.clearance)

        state.update(token, 0.dp)
        assertEquals(0.dp, state.clearance)
    }

    @Test
    fun `post detail reserves clearance only while reading controls are visible`() {
        val clearanceState = OverlayBottomClearanceState()
        val loadedState =
            PostDetailUiState(
                postId = 42L,
                title = "测试帖子",
                body =
                PostContent(
                    commentId = 0L,
                    floor = "#0",
                    authorName = "tester",
                    authorUid = 1L,
                    avatarUrl = null,
                    isOriginalPoster = true,
                    badges = emptyList(),
                    createdAtText = "刚刚",
                    createdAtTitle = null,
                    categoryTitle = null,
                    nodes = listOf(RichNode.Paragraph(listOf(InlineNode.Text("正文内容")))),
                ),
            )
        var uiState by mutableStateOf(PostDetailUiState(postId = 42L, isLoading = true))
        var replyOpen by mutableStateOf(false)

        composeRule.setContent {
            PlazaTheme {
                CompositionLocalProvider(LocalOverlayBottomClearance provides clearanceState) {
                    PostDetailScreen(
                        state = uiState,
                        postUrl = "https://www.nodeseek.com/post-42-1",
                        onBack = {},
                        onOpenBrowser = {},
                        onImageClick = {},
                        onRetry = {},
                        onLoadMore = {},
                        onVerify = {},
                        replyOpen = replyOpen,
                    )
                }
            }
        }

        composeRule.waitForIdle()
        assertEquals(0.dp, clearanceState.clearance)

        uiState = loadedState
        composeRule.waitForIdle()
        assertTrue("loaded thread should reserve clearance for reading controls", clearanceState.clearance > 0.dp)

        replyOpen = true
        composeRule.waitForIdle()
        assertEquals(0.dp, clearanceState.clearance)
    }
}
