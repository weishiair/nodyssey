package io.github.nodyssey.ui.common

import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

@Composable
internal actual fun ConfigureModalSheetWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.findDialogWindow() ?: return@DisposableEffect onDispose {}
        val apply = Runnable { applyModalSheetImeConfig(window) }
        // Material 3's ModalBottomSheetDialog runs its own outer SideEffect (updateParameters)
        // after the sheet content's first composition and on every parent recomposition, resetting
        // softInputMode back to SOFT_INPUT_ADJUST_NOTHING on API 30+. Post after the current frame
        // and guard pre-draw so subsequent updateParameters passes cannot undo the resize mode.
        apply.run()
        view.post(apply)
        val decorView = window.decorView
        val preDrawListener =
            ViewTreeObserver.OnPreDrawListener {
                applyModalSheetImeConfig(window)
                true
            }
        decorView.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        onDispose {
            view.removeCallbacks(apply)
            val observer = decorView.viewTreeObserver
            if (observer.isAlive) {
                observer.removeOnPreDrawListener(preDrawListener)
            }
        }
    }
}

private fun View.findDialogWindow(): Window? =
    generateSequence(parent) { it.parent }
        .filterIsInstance<DialogWindowProvider>()
        .firstOrNull()
        ?.window

private fun applyModalSheetImeConfig(window: Window) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && window.attributes.fitInsetsTypes != 0) {
        window.attributes =
            window.attributes.apply {
                fitInsetsTypes = 0
            }
    }
    val currentMode = window.attributes.softInputMode
    val adjustMask = WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST

    @Suppress("DEPRECATION")
    val desiredAdjust = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    if ((currentMode and adjustMask) != desiredAdjust) {
        window.setSoftInputMode((currentMode and adjustMask.inv()) or desiredAdjust)
    }
}
