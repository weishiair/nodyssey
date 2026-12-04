package io.github.nodyssey.ui.common

import kotlinx.coroutines.delay
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.transitionCoordinator

/**
 * The controller a modal should be presented from: the topmost one on the foreground scene's key
 * window.
 *
 * Found rather than injected. Compose Multiplatform's iOS entry point is itself a `UIViewController`,
 * so a composable could in principle be handed one — but every seam that needs this is an `expect`
 * whose Android side takes nothing, and threading a controller down through `commonMain` to reach
 * four call sites is a worse trade than one walk up the presentation chain.
 *
 * The walk past `presentedViewController` matters: presenting from the root while a sheet is already
 * up puts the new one behind it, and iOS logs a warning rather than showing anything.
 */
internal fun topmostViewController(): UIViewController? {
    val scene = UIApplication.sharedApplication.connectedScenes.firstOrNull { it is UIWindowScene }
    val window =
        (scene as? UIWindowScene)?.windows?.firstOrNull { window ->
            (window as? UIWindow)?.isKeyWindow() == true
        } as? UIWindow
    var controller = window?.rootViewController ?: return null
    while (true) {
        controller = controller.presentedViewController ?: return controller
    }
}

/**
 * Waits for any in-flight modal presentation or dismissal on the topmost controller to settle.
 *
 * Presenting another modal (such as `UIActivityViewController`) while a native sheet is animating
 * away is either ignored by UIKit or dismissed alongside the closing sheet.
 */
internal suspend fun awaitIdleTopmostViewController(): UIViewController? {
    var controller = topmostViewController() ?: return null
    repeat(MAX_TRANSITION_WAIT_FRAMES) {
        if (
            !controller.isBeingPresented() &&
            !controller.isBeingDismissed() &&
            controller.transitionCoordinator == null
        ) {
            return controller
        }
        delay(TRANSITION_POLL_MS)
        controller = topmostViewController() ?: return null
    }
    return controller
}

private const val TRANSITION_POLL_MS = 16L
private const val MAX_TRANSITION_WAIT_FRAMES = 125
