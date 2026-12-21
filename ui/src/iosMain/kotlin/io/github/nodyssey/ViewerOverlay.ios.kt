package io.github.nodyssey

import androidx.compose.ui.window.DialogProperties

// A Compose dialog in the root controller cannot cover a sheet presented by UIKit.
internal actual val viewerDialogProperties: DialogProperties? = null
