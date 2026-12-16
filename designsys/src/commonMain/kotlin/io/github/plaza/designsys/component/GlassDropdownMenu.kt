package io.github.plaza.designsys.component

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight

/**
 * The Compose form of a [GlassMenuAction] list: what Android and the desktop open where iOS presents
 * the same list as a native `UIMenu`, so a menu is described once and drawn by the same rules on
 * every screen.
 *
 * An entry's [GlassMenuAction.icon] leads it and a [GlassMenuAction.destructive] entry is drawn in the
 * error colour. A [GlassMenuAction.subtitle] is a current value (保留条数 · 300 条) and trails an action's
 * label, where Android menus show one; in a single choice it is a second line under the label. A list
 * with a [GlassMenuAction.selected] entry and no icons is a single choice — a sort order, a board —
 * and every entry is a [SelectableMenuItem], so the current one sits on the tonal pill with a tick.
 * In a list of actions, which carry icons, a selected entry is an action that is on (追踪新回复)
 * and only takes the tick.
 */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    actions: List<GlassMenuAction>,
    modifier: Modifier = Modifier,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, modifier = modifier) {
        GlassMenuItems(actions, onDismissRequest)
    }
}

/**
 * [GlassDropdownMenu]'s entries without its container, for a menu that draws its own card. Choosing
 * an entry closes the menu through [onDismissRequest] and then runs the entry's action.
 */
@Composable
fun ColumnScope.GlassMenuItems(
    actions: List<GlassMenuAction>,
    onDismissRequest: () -> Unit,
) {
    val choice = actions.any { it.selected } && actions.none { it.icon != null }
    actions.forEachIndexed { index, action ->
        val onClick = {
            onDismissRequest()
            action.onClick()
        }
        val text: @Composable () -> Unit = {
            Text(
                text = action.label,
                color = if (action.destructive && action.enabled) MaterialTheme.colorScheme.error else Color.Unspecified,
                fontWeight = if (action.selected) FontWeight.SemiBold else null,
            )
        }
        val leadingIcon: (@Composable () -> Unit)? = action.icon?.let { icon ->
            {
                PlazaIcon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (action.destructive && action.enabled) MaterialTheme.colorScheme.error else LocalContentColor.current,
                )
            }
        }
        val supportingText: (@Composable () -> Unit)? = action.subtitle?.let { subtitle ->
            {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (action.enabled) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                )
            }
        }
        if (choice) {
            SelectableMenuItem(
                selected = action.selected,
                index = index,
                count = actions.size,
                onClick = onClick,
                text = text,
                leadingIcon = leadingIcon,
                supportingText = supportingText,
                enabled = action.enabled,
            )
        } else {
            DropdownMenuItem(
                onClick = onClick,
                text = text,
                shape = MenuDefaults.itemShape(index, actions.size).shape,
                modifier = if (action.selected) Modifier.semantics { selected = true } else Modifier,
                leadingIcon = leadingIcon,
                trailingContent =
                when {
                    action.selected -> ({ PlazaIcon(Icons.Default.Check, contentDescription = null) })

                    action.subtitle != null -> (
                        {
                            Text(
                                text = action.subtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (action.enabled) MaterialTheme.colorScheme.onSurfaceVariant else LocalContentColor.current,
                            )
                        }
                        )

                    else -> null
                },
                enabled = action.enabled,
            )
        }
    }
}

/**
 * One entry of a menu that has a current answer — a sort order, a site, a palette style, a language.
 *
 * Material's [SelectableDropdownMenuItem]: the current entry sits on a tonal pill with a tick, takes
 * the menu's first/middle/last corners from [index] and [count], and is announced as selected — the
 * tick is decoration, the `selected` state is what a screen reader says.
 */
@Composable
fun SelectableMenuItem(
    selected: Boolean,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    SelectableDropdownMenuItem(
        selected = selected,
        onClick = onClick,
        text = text,
        shapes = MenuDefaults.itemShape(index, count),
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingContent = { if (selected) PlazaIcon(Icons.Default.Check, contentDescription = null) },
        supportingText = supportingText,
        colors =
        MenuDefaults.selectableItemColors(
            containerColor = Color.Transparent,
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}
