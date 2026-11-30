package io.github.nodyssey.ui.common

import androidx.compose.runtime.Composable

/**
 * Platform adjustments applied inside Material's `ModalBottomSheet` window.
 *
 * On Android, Material 3 1.5's `ModalBottomSheetDialogWrapper` forces `SOFT_INPUT_ADJUST_NOTHING`
 * on API 30+ without clearing `fitInsetsTypes`, which leaves short input sheets covered by the IME
 * on devices where a dialog window suppresses IME insets under `ADJUST_NOTHING`. Switching the
 * sheet's dialog window to `SOFT_INPUT_ADJUST_RESIZE` with `fitInsetsTypes = 0` matches
 * `MainActivity` and Compose UI's own `DialogWrapper`, so either IME insets or dialog resizing
 * lifts the sheet above the keyboard without double padding. Remove once upstream Material 3
 * reliably lifts modal sheets over the IME across API 30+ Android devices.
 */
@Composable
internal expect fun ConfigureModalSheetWindow()
