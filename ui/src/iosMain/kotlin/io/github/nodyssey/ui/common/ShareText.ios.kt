@file:OptIn(ExperimentalForeignApi::class)

package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.launch
import platform.UIKit.UIActivityViewController
import platform.UIKit.popoverPresentationController

/**
 * `UIActivityViewController`, which is what 分享 means on iOS.
 *
 * [chooserTitle] is dropped: the share sheet is titled by the system and labelling it is not
 * something the API offers. It stays in the signature because Android's chooser does take one.
 *
 * Waits via [awaitIdleTopmostViewController] so invoking share while a native sheet is dismissing
 * presents the activity sheet on the settled controller instead of being dismissed with the sheet.
 */
@Composable
actual fun rememberShareText(): (text: String, chooserTitle: String?) -> Unit {
    val scope = rememberCoroutineScope()
    return remember(scope) {
        { text, _ ->
            scope.launch {
                val host = awaitIdleTopmostViewController() ?: return@launch
                val sheet =
                    UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
                // The iPad presentation is a popover and needs an anchor; the window itself is the
                // only one available from here, which puts the arrow at its centre.
                sheet.popoverPresentationController?.sourceView = host.view
                host.presentViewController(sheet, animated = true, completion = null)
            }
        }
    }
}
