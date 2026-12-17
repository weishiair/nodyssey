package io.github.plaza.designsys.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Shape
import io.github.plaza.designsys.theme.ControlShape
import io.github.plaza.designsys.theme.LocalPlazaLayers

/**
 * The one styling every form field takes: Material's `OutlinedTextField` / `OutlinedSecureTextField`
 * with this [shape] and these [colors]. Filled rather than hollow, because an unfilled outlined field
 * reads as a hole in whatever it sits on rather than as a place to type.
 */
object PlazaFieldDefaults {
    val shape: Shape = ControlShape

    /**
     * A field that takes typing wears the control tone — [PlazaLayers.raised], the card's white by day
     * and a step above the cards by night — with an outline, on the page and inside a card alike. One
     * that does not is sunk into the inset tone behind a lighter outline: a disabled field, and a
     * [readOnly] one that shows a value set elsewhere or opens a picker. What can be typed into and
     * what cannot are told apart before anyone taps.
     */
    @Composable
    fun colors(readOnly: Boolean = false): TextFieldColors {
        val layers = LocalPlazaLayers.current
        val scheme = MaterialTheme.colorScheme
        val fill = if (readOnly) layers.inset else layers.raised
        return OutlinedTextFieldDefaults.colors(
            focusedContainerColor = fill,
            unfocusedContainerColor = fill,
            disabledContainerColor = layers.inset,
            errorContainerColor = fill,
            focusedBorderColor = if (readOnly) scheme.outlineVariant else scheme.primary,
            unfocusedBorderColor = if (readOnly) scheme.outlineVariant else scheme.outline,
            disabledBorderColor = scheme.outlineVariant,
        )
    }
}
