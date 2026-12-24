package io.github.plaza.designsys.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

/**
 * Material's [DropdownMenu] tuned for `PlazaTheme`'s expressive motion scheme.
 *
 * Stock Material 3 1.5.0 `DropdownMenu` animates menu alpha with `MotionScheme.fastEffectsSpec`
 * (critically damped, settling in ~108 ms under `MotionScheme.expressive()`) and menu scale with
 * `MotionScheme.fastSpatialSpec` (underdamped spring with damping 0.6 / stiffness 800, settling
 * in ~250–300 ms), while keeping its focusable `Popup` mounted for as long as
 * `expandedState.currentState || expandedState.targetState` holds. Under rapid taps that mismatch
 * shows up in two ways:
 *
 * 1. After dismissal, alpha reaches 0 in ~108 ms while scale is still ringing invisibly for another
 *    ~150–200 ms, leaving a transparent `Popup` attached that swallows taps on the anchor button.
 * 2. Dismissing mid-enter (before `expandedState.currentState` reaches `true`) turns
 *    `currentState || targetState` into `false || false` and tears the `Popup` down without an exit
 *    transition, only for `Transition` to flip `currentState` to `true` and remount it a frame
 *    later, producing a visible flicker on rapid open/close taps.
 *
 * Wrapping the menu container in [MenuMotionScheme] aligns scale with `fastEffectsSpec` so scale
 * settles strictly before alpha (while preserving `SnapSpec` under 墨水屏模式 and reduced motion, and
 * restoring the outer scheme for [content]). Holding the menu open through the brief enter spring
 * prevents the mid-enter teardown/remount flicker, while dropping `PopupProperties.focusable` as
 * soon as [expanded] turns `false` releases outside-touch interception immediately so a rapid
 * follow-up tap on the anchor can reopen the menu without waiting for the close transition.
 * Remove this wrapper once upstream Material 3 unmounts dismissed menus on alpha settle and handles
 * mid-enter dismissal gracefully.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlazaDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset(0.dp, 0.dp),
    scrollState: ScrollState = rememberScrollState(),
    properties: PopupProperties = MenuDefaults.DefaultMenuProperties,
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val parentMotionScheme = MaterialTheme.motionScheme
    val menuMotionScheme = remember(parentMotionScheme) { MenuMotionScheme(parentMotionScheme) }
    val enterSpec = remember(menuMotionScheme) { menuMotionScheme.fastEffectsSpec<Float>() }
    var holdOpen by remember { mutableStateOf(false) }

    // Only enter this branch while the menu is open or finishing its enter settle; closed menus
    // in dense lists (emoji cells, message bubbles) pay zero coroutine or snapshot-observer cost.
    if ((expanded || holdOpen) && enterSpec !is SnapSpec<*>) {
        LaunchedEffect(enterSpec) {
            holdOpen = true
            try {
                // Mirror DropdownMenuContent's alpha spring (0f -> 1f with fastEffectsSpec)
                // plus one frame so MutableTransitionState.currentState has published true
                // before an early dismiss can flip targetState back to false.
                Animatable(0f).animateTo(1f, enterSpec)
                withFrameNanos {}
            } finally {
                holdOpen = false
            }
        }
    }

    // Release focus and outside-touch interception as soon as the caller asks to close so a rapid
    // follow-up tap on the anchor passes through while the menu finishes its enter-hold/exit fade.
    val effectiveProperties =
        if (expanded) {
            properties
        } else {
            remember(properties) {
                PopupProperties(
                    focusable = false,
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    clippingEnabled = properties.clippingEnabled,
                    usePlatformDefaultWidth = properties.usePlatformDefaultWidth,
                )
            }
        }

    MaterialTheme(motionScheme = menuMotionScheme) {
        DropdownMenu(
            expanded = expanded || holdOpen,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            offset = offset,
            scrollState = scrollState,
            properties = effectiveProperties,
            shape = shape,
            containerColor = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = shadowElevation,
            border = border,
        ) {
            MaterialTheme(motionScheme = parentMotionScheme) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private class MenuMotionScheme(
    private val delegate: MotionScheme,
) : MotionScheme by delegate {
    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = delegate.fastEffectsSpec()
}
