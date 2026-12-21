package io.github.nodyssey

import androidx.compose.ui.window.DialogProperties

internal actual val viewerDialogProperties: DialogProperties? = DialogProperties(
    dismissOnClickOutside = false,
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
    scrimAlpha = 0f,
)
