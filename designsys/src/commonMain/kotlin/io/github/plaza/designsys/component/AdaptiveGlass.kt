package io.github.plaza.designsys.component

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** The native control's content and current action; the fallback keeps its existing Compose API. */
data class GlassAction(
    val label: String,
    val onClick: () -> Unit,
    val symbol: String? = null,
    val title: String? = null,
    val subtitle: String? = null,
    val enabled: Boolean = true,
    val prominent: Boolean = false,
    val loading: Boolean = false,
    val menu: List<GlassMenuAction> = emptyList(),
    /** A note above the menu's entries, for what the fallback menu says under or over its list. */
    val menuTitle: String? = null,
    /** Small native content for a dense header; the host still owns the touch-target size. */
    val compact: Boolean = false,
    /** A red reminder dot on the native button, for what the fallback draws as an update dot. */
    val badge: Boolean = false,
)

data class GlassMenuAction(
    val label: String,
    val onClick: () -> Unit,
    val symbol: String? = null,
    /** The entry's glyph in the Compose fallback ([GlassDropdownMenu]); the native menu draws [symbol]. */
    val icon: ImageVector? = null,
    /** A second, smaller line under the label in the native menu; the fallback trails an action with it as its current value. */
    val subtitle: String? = null,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    /** Drawn in the system's destructive red, for what the fallback menu colours as an error. */
    val destructive: Boolean = false,
)

/**
 * Native Liquid Glass on supported iOS, the original component everywhere else.
 *
 * Set [floating] when a non-prominent button hovers over scrolling content rather than resting on
 * a solid bar or page surface: before iOS 26, bare system-gray buttons use translucent `systemFill`
 * without blur, so floating controls need a system material backdrop to stay legible.
 */
@Composable
expect fun AdaptiveGlassButton(
    action: GlassAction,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    fallback: @Composable () -> Unit,
)

/** One glass group, with native buttons inside it rather than glass stacked on glass. */
@Composable
expect fun AdaptiveGlassToolbar(
    actions: List<GlassAction>,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    fallback: @Composable () -> Unit,
)

/** UIKit owns the navigation bar's glass, safe button grouping and native menu presentation. */
@Composable
expect fun AdaptiveGlassTopBar(
    title: String,
    titleAction: GlassAction?,
    back: GlassAction?,
    actions: List<GlassAction>,
    modifier: Modifier = Modifier,
    /** A second line under the title, the system's own navigation subtitle. */
    subtitle: String? = null,
    /**
     * Apply system blur while the caller's scrolling content lies behind this bar. Pass false at the
     * scroll edge, where UIKit's own bars are clear, so the bar matches the page around it.
     */
    blurBackground: Boolean = false,
    /**
     * The page colour under the bar. A bar over scrolled content is filled with it rather than the
     * system material, so it matches the page and any pane beside it.
     */
    scrollEdgeColor: Color = Color.Unspecified,
    /**
     * Insets the bar's buttons and title inside [modifier]'s area, which the background then fills.
     * Pass the status bar so one blur covers it and the bar together rather than meeting at a seam.
     */
    barInsets: WindowInsets? = null,
    fallback: @Composable () -> Unit,
)

/** Material's SnackbarHost retains the queue and lifetime; UIKit draws the supported iOS notice. */
@Composable
expect fun AdaptiveGlassNotice(
    message: String,
    action: GlassAction?,
    dismissAction: GlassAction?,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit,
)
