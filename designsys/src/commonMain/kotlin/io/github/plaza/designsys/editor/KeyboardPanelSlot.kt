package io.github.plaza.designsys.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@Stable
class EmojiPanelHandoff internal constructor(internal val editor: MarkdownEditorState) {
    internal var keyboardInset by mutableStateOf(0.dp)
        private set
    internal var lastKeyboardHeight by mutableStateOf(0.dp)
        private set
    internal var coverThreshold by mutableStateOf<Dp?>(null)
        private set
    val emojiSelected: Boolean get() = editor.emojiOpen && coverThreshold == null
    val hasMeasuredKeyboardHeight: Boolean get() = lastKeyboardHeight > 0.dp

    internal fun updateKeyboardInset(inset: Dp) {
        // A retreating keyboard reports progressively smaller insets, including on a manual dismissal.
        if (!editor.emojiOpen && inset > keyboardInset) lastKeyboardHeight = inset
        keyboardInset = inset
    }

    fun onFieldFocused() {
        val threshold = (lastKeyboardHeight - 1.dp).coerceAtLeast(1.dp)
        if (!editor.emojiOpen || lastKeyboardHeight <= 0.dp || keyboardInset >= threshold) {
            closePanels()
        } else {
            coverThreshold = threshold
        }
    }

    fun onEmojiTap(hideKeyboard: () -> Unit) {
        if (!editor.emojiOpen && keyboardInset > 0.dp) lastKeyboardHeight = keyboardInset
        if (coverThreshold == null) editor.toggleEmoji()
        coverThreshold = null
        if (editor.emojiOpen) hideKeyboard()
    }

    fun closePanels() {
        coverThreshold = null
        editor.closePanels()
    }
}

@Composable
fun rememberEmojiPanelHandoff(editor: MarkdownEditorState, keyboardInset: Dp): EmojiPanelHandoff {
    val handoff = remember(editor) { EmojiPanelHandoff(editor) }
    SideEffect { handoff.updateKeyboardInset(keyboardInset) }
    val threshold = handoff.coverThreshold
    LaunchedEffect(handoff, threshold) {
        if (threshold != null) {
            withTimeoutOrNull(400L) {
                snapshotFlow { handoff.keyboardInset }.first { it >= threshold }
            }
            if (handoff.coverThreshold == threshold) handoff.closePanels()
        }
    }
    return handoff
}

@Composable
fun KeyboardPanelSlot(
    handoff: EmojiPanelHandoff,
    baseBottomInset: Dp,
    panel: @Composable () -> Unit,
) {
    if (handoff.editor.emojiOpen) {
        val lockedHeight = handoff.lastKeyboardHeight.takeIf { handoff.hasMeasuredKeyboardHeight }
        Box(
            Modifier.fillMaxWidth()
                .then(if (lockedHeight != null) Modifier.height(lockedHeight) else Modifier)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.TopCenter,
            propagateMinConstraints = lockedHeight != null,
        ) { panel() }
    } else {
        // A centred dialog may already have moved its entire card above the IME.
        Spacer(Modifier.heightIn(min = baseBottomInset).windowInsetsBottomHeight(WindowInsets(bottom = handoff.keyboardInset)))
    }
}
