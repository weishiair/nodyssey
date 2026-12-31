package io.github.nodyssey.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.settings_read_mark_color
import io.github.nodyssey.ui.resources.settings_read_mark_color_more
import io.github.nodyssey.ui.resources.settings_read_mark_color_theme
import io.github.nodyssey.ui.settings.theme.SeedColorSheet
import io.github.nodyssey.ui.settings.theme.toHexString
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.settings.SettingsChoicePresentation
import io.github.plaza.designsys.settings.SettingsItem
import io.github.plaza.designsys.settings.SettingsOption
import io.github.plaza.designsys.theme.PlazaPaletteStyle
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun readMarkColorItem(
    color: Int?,
    onPick: (Int?) -> Unit,
    onPickCustom: () -> Unit,
    enabled: Boolean = true,
    disabledHint: String? = null,
): SettingsItem {
    val customColor = color?.takeUnless { it in MarkColors }
    val colors = listOf<Int?>(null) + MarkColors + listOfNotNull(customColor)
    val options = colors.map { argb ->
        if (argb == null) {
            SettingsOption(stringResource(Res.string.settings_read_mark_color_theme), swatch = MaterialTheme.colorScheme.primary)
        } else {
            val swatch = Color(argb)
            SettingsOption(swatch.toHexString(), swatch = swatch)
        }
    } + SettingsOption(stringResource(Res.string.settings_read_mark_color_more))
    val choice = SettingsItem.Choice(
        key = "read-mark-color",
        title = stringResource(Res.string.settings_read_mark_color),
        options = options,
        selectedIndex = colors.indexOf(color),
        presentation = SettingsChoicePresentation.Menu,
        description = disabledHint.takeIf { !enabled },
        enabled = enabled,
        onSelect = { index ->
            if (!enabled) return@Choice
            if (index == colors.size || (customColor != null && colors[index] == customColor)) {
                onPickCustom()
            } else {
                onPick(colors[index])
            }
        },
    )
    return SettingsItem.Custom(choice) {
        ReadMarkColorRow(
            color = color,
            onPick = onPick,
            onPickCustom = onPickCustom,
            enabled = enabled,
            disabledHint = disabledHint,
        )
    }
}

/**
 * 标记颜色 — the swatches that decide what colour 已读标记 paints with.
 *
 * [color] null is 跟随主题 and always comes first, because it is the answer every reader starts
 * with: a mark that belongs to their theme rather than a colour they had to choose. The ten beside
 * it are mid-tone on purpose — the card takes the hue and a tone of our own (see `readMarkCardColor`),
 * so what these decide is the hue, and two swatches that differ only in brightness would produce the
 * same mark.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadMarkColorRow(
    color: Int?,
    onPick: (Int?) -> Unit,
    onPickCustom: () -> Unit,
    enabled: Boolean = true,
    disabledHint: String? = null,
) {
    SettingsBlock(
        title = stringResource(Res.string.settings_read_mark_color),
        value = if (enabled && color == null) stringResource(Res.string.settings_read_mark_color_theme) else null,
        enabled = enabled,
    ) {
        // Keep the explanation at full contrast rather than multiplying it by DISABLED_ALPHA,
        // which would wash it out to ~2:1 on e-ink paper; only the title and swatches dim.
        if (!enabled && !disabledHint.isNullOrBlank()) {
            Text(
                text = disabledHint,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 10.dp),
            )
        }
        // Wrapped rather than scrolled sideways: 跟随主题, ten presets and 自定义 is eleven dots, and a
        // row that hides the last of them behind a swipe hides the only way to pick an arbitrary colour.
        FlowRow(
            modifier = Modifier.fillMaxWidth().alpha(if (enabled) 1f else DISABLED_ALPHA),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 跟随主题 — the theme's primary, which is what an unpicked mark paints with.
            Swatch(
                color = MaterialTheme.colorScheme.primary,
                selected = color == null,
                enabled = enabled,
                onClick = { onPick(null) },
                modifier = Modifier.testTag(READ_MARK_COLOR_SWATCH_TAG),
            )
            MarkColors.forEach { argb ->
                Swatch(
                    color = Color(argb),
                    selected = color == argb,
                    enabled = enabled,
                    onClick = { onPick(argb) },
                    modifier = Modifier.testTag(READ_MARK_COLOR_SWATCH_TAG),
                )
            }
            // A colour that came out of the picker rather than off this row keeps its place on it,
            // so the answer is never a row of dots none of which is ticked.
            if (color != null && color !in MarkColors) {
                Swatch(
                    color = Color(color),
                    selected = true,
                    enabled = enabled,
                    onClick = onPickCustom,
                    modifier = Modifier.testTag(READ_MARK_COLOR_SWATCH_TAG),
                )
            }
            // 自定义… — the same picker 主题 uses, minus the theme half of it: this is a colour, not
            // a palette to keep.
            Box(contentAlignment = Alignment.Center) {
                Swatch(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    selected = false,
                    enabled = enabled,
                    glyph = { Glyph(Icons.Default.Add, MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = onPickCustom,
                    modifier = Modifier.testTag(READ_MARK_COLOR_CUSTOM_TAG),
                )
            }
        }
    }
}

@Composable
internal fun ReadMarkColorPicker(color: Int?, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    SeedColorSheet(
        initial = color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary,
        // Only the preview strip needs a palette style. Use the app's default style.
        paletteStyle = PlazaPaletteStyle.SOFT,
        onDismiss = onDismiss,
        titleOverride = stringResource(Res.string.settings_read_mark_color),
        hideThemeSave = true,
        onApply = { picked, _ -> onPick(picked.toArgb()) },
    )
}

/**
 * The ten a reader can pick without a picker.
 *
 * Chosen to stay apart in hue rather than in brightness: the mark keeps every swatch's hue and
 * throws its tone away, so two dots of one hue would be one choice drawn twice.
 */
private val MarkColors =
    listOf(
        0xFF3B6FF5.toInt(),
        0xFF1F9AAE.toInt(),
        0xFF2E9E6B.toInt(),
        0xFF7FA32A.toInt(),
        0xFFE0A02B.toInt(),
        0xFFE0703C.toInt(),
        0xFFD8453C.toInt(),
        0xFFD2508A.toInt(),
        0xFF8A5BD6.toInt(),
        0xFF6B7280.toInt(),
    )

/** 30dp: big enough to hit, small enough that eleven of them fit beside a scroll. */
private val SwatchSize = 30.dp

internal const val READ_MARK_COLOR_SWATCH_TAG = "read_mark_color_swatch"
internal const val READ_MARK_COLOR_CUSTOM_TAG = "read_mark_color_custom"

@Composable
private fun Swatch(
    color: Color,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier =
        modifier
            .size(SwatchSize)
            .clip(CircleShape)
            .background(color)
            // The ring is the scheme's ink rather than a fixed grey: on the dark swatches of a dark
            // theme a light ring is the only one that shows, and it is the same swap the tick makes.
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            selected -> Glyph(Icons.Default.Check, tickColor(color))
            glyph != null -> glyph()
        }
    }
}

@Composable
private fun Glyph(icon: ImageVector, tint: Color) {
    PlazaIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
}

/** Against the swatch, not against the page: the scheme's ink would vanish on half of these. */
private fun tickColor(swatch: Color): Color = if (swatch.luminance() > 0.5f) Color.Black else Color.White
