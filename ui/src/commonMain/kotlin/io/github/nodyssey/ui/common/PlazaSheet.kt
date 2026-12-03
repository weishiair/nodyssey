package io.github.nodyssey.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import io.github.plaza.designsys.component.AdaptiveModalSheet
import io.github.plaza.designsys.component.PlazaSheetDefaults
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing

/**
 * The app's bottom sheet: Material's [ModalBottomSheet] on the page colour, with one header.
 *
 * The page colour so that what a sheet holds — cards, tiles, grouped rows — reads as cards on a page,
 * the same layering as the screen under the scrim. The corners and the drag handle are
 * [PlazaSheetDefaults]'. The header is [title] in titleLarge SemiBold,
 * marked as a heading so a screen reader can land on it, over an optional [subtitle], with [action]
 * (a text button, typically) at its trailing edge. A sheet that prints no heading passes no [title]
 * and names itself some other way — the page jump sheet uses a pane title.
 *
 * Only the header is laid out here. [content] brings its own padding and scrolling, since what a
 * sheet holds differs too much between sheets for one inset to fit all of them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlazaSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
    /** The sheet's panel colour — page for ordinary sheets, card where the sheet is one lifted card. */
    containerColor: Color? = null,
    /** The Compose fallback's outer shape; the native sheet keeps UIKit's own corners. */
    shape: Shape = PlazaSheetDefaults.shape,
    title: String? = null,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    dragHandle: @Composable (() -> Unit)? = { PlazaSheetDefaults.DragHandle() },
    fitNativeSheetContent: Boolean = false,
    dismissible: Boolean = true,
    preferLargeNativeSheet: Boolean = false,
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    content: @Composable ColumnScope.() -> Unit,
) {
    val layers = LocalPlazaLayers.current
    val sheetLocals = nativeSheetLocals()
    val panelColor = containerColor ?: layers.page
    AdaptiveModalSheet(
        onDismiss = onDismiss,
        fallback = {
            ModalBottomSheet(
                onDismissRequest = { if (dismissible) onDismiss() },
                modifier = modifier,
                sheetState = sheetState,
                sheetGesturesEnabled = dismissible,
                shape = shape,
                containerColor = panelColor,
                dragHandle = dragHandle,
                contentWindowInsets = contentWindowInsets,
                properties = ModalBottomSheetProperties(
                    shouldDismissOnBackPress = dismissible,
                    shouldDismissOnClickOutside = dismissible,
                ),
            ) {
                ConfigureModalSheetWindow()
                SheetBody(title, subtitle, action, content)
            }
        },
        containerColor = panelColor,
        fitContent = fitNativeSheetContent,
        largeOnly = preferLargeNativeSheet,
        dismissible = dismissible,
    ) {
        CompositionLocalProvider(*sheetLocals) {
            val focusManager = LocalFocusManager.current
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (dismissesKeyboardOnBlankTap) Modifier.clearFocusOnBlankTap(focusManager) else Modifier),
            ) {
                SheetBody(title, subtitle, action, content)
            }
        }
    }
}

@Composable
private fun ColumnScope.SheetBody(
    title: String?,
    subtitle: String?,
    action: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (title != null) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = Spacing.xl, end = if (action != null) Spacing.md else Spacing.xl, bottom = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.semantics { heading() },
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            action?.invoke()
        }
    }
    content()
}
