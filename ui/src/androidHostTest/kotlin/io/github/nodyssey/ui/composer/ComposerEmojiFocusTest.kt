package io.github.nodyssey.ui.composer

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import io.github.plaza.designsys.editor.EmojiPanelHandoff
import io.github.plaza.designsys.editor.MarkdownEditorState
import io.github.plaza.designsys.editor.rememberEmojiPanelHandoff
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Focusing an editor field after using the emoji panel closes the panel so the field keeps room for
 * the keyboard rather than squeezing between the panel and the IME.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class ComposerEmojiFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val editor = MarkdownEditorState()
    private val keyboardInset = mutableStateOf(360.dp)
    private lateinit var handoff: EmojiPanelHandoff

    private fun advanceFrames(count: Int) {
        repeat(count) {
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeByFrame()
        }
    }

    private fun focusWithKeyboardReturning() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { handoff = rememberEmojiPanelHandoff(editor, keyboardInset.value) }
        advanceFrames(1)
        handoff.onEmojiTap {}
        keyboardInset.value = 40.dp
        advanceFrames(1)
        keyboardInset.value = 0.dp
        advanceFrames(1)
        handoff.onFieldFocused()
        advanceFrames(2)
    }

    @Test
    fun `returning keyboard keeps the panel until it covers it`() {
        focusWithKeyboardReturning()
        keyboardInset.value = 200.dp
        advanceFrames(3)
        assertTrue(editor.emojiOpen)
        assertFalse(handoff.emojiSelected)
        keyboardInset.value = 358.dp
        advanceFrames(3)
        assertTrue(editor.emojiOpen)
        keyboardInset.value = 359.dp
        advanceFrames(3)
        assertFalse(editor.emojiOpen)
    }

    @Test
    fun `an emoji tap cancels the keyboard wait and a new focus gets its own timeout`() {
        focusWithKeyboardReturning()
        handoff.onEmojiTap {}
        advanceFrames(30)
        assertTrue(handoff.emojiSelected)
        handoff.onFieldFocused()
        advanceFrames(30)
        assertFalse(editor.emojiOpen)
    }

    @Test
    fun `focusing post body closes the open emoji panel`() {
        composeRule.setContent {
            PlazaTheme {
                PostComposerScreen(
                    state = PostComposerUiState(
                        boardSlug = "tech",
                        boardTitle = "技术",
                        draftDecisionMade = true,
                        isSignedIn = true,
                    ),
                    titleState = rememberTextFieldState(),
                    bodyState = rememberTextFieldState(),
                    snackbarHostState = SnackbarHostState(),
                    onClose = {},
                    onBoardSelect = {},
                    onPermissionSelect = {},
                    onViewModeChange = {},
                    onPickImages = {},
                    onRemoveAttachment = {},
                    onRetryAttachment = {},
                    onPublish = {},
                    onVerify = {},
                    onContinueDraft = {},
                    onDiscardDraft = {},
                    onToolbarChange = {},
                    onToolbarReset = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("表情").performTouchInput { click() }
        composeRule.onNodeWithText("Fluent").performClick()
        composeRule.onNodeWithContentDescription("😀").assertExists()

        val body = composeRule.onNode(hasSetTextAction() and hasText("写下正文", substring = true))
        body.performTouchInput { click() }

        body.assertIsFocused()
        composeRule.onAllNodesWithContentDescription("😀").fetchSemanticsNodes().let { nodes ->
            check(nodes.isEmpty()) { "Expected emoji panel to close once body gained focus" }
        }
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land")
    fun `focusing reply field closes the open emoji panel`() {
        composeRule.setContent {
            PlazaTheme {
                ReplyComposerHost(
                    state = ReplyComposerUiState(visible = true),
                    covered = false,
                    onDismiss = {},
                    bodyState = rememberTextFieldState(),
                    onRemoveReplyTarget = {},
                    onPreviewChange = {},
                    onPickImages = {},
                    onRemoveAttachment = {},
                    onRetryAttachment = {},
                    onRetryFailedUploads = {},
                    onPublish = {},
                    onClearError = {},
                    onSignIn = {},
                    onVerify = {},
                    onToolbarChange = {},
                    onToolbarReset = {},
                    onCreateVote = { _, _, _, _, _ -> },
                    onDismissVoteCreation = {},
                    payeeUid = { null },
                    onInsertReceiveCode = { _, _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithContentDescription("表情").performTouchInput { click() }
        composeRule.onNodeWithText("Fluent").performClick()
        composeRule.onNodeWithContentDescription("😀").assertExists()

        val field = composeRule.onNode(hasSetTextAction())
        field.performTouchInput { click() }

        field.assertIsFocused()
        composeRule.onAllNodesWithContentDescription("😀").fetchSemanticsNodes().let { nodes ->
            check(nodes.isEmpty()) { "Expected reply emoji panel to close once field gained focus" }
        }
    }
}
