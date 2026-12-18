package io.github.nodyssey.ui.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.core.NodeSeekSite.COMMENTS_PER_PAGE
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.page_jump_by_floor
import io.github.nodyssey.ui.resources.page_jump_by_page
import io.github.nodyssey.ui.resources.page_jump_floor_input
import io.github.nodyssey.ui.resources.page_jump_go
import io.github.nodyssey.ui.resources.page_jump_input
import io.github.nodyssey.ui.resources.page_jump_next
import io.github.nodyssey.ui.resources.page_jump_of_total
import io.github.nodyssey.ui.resources.page_jump_page_of
import io.github.nodyssey.ui.resources.page_jump_previous
import io.github.nodyssey.ui.resources.page_jump_switch_unit
import io.github.nodyssey.ui.resources.page_jump_title
import io.github.nodyssey.ui.resources.page_jump_to
import io.github.nodyssey.ui.resources.page_jump_unit_floor
import io.github.nodyssey.ui.resources.page_jump_unit_page
import io.github.plaza.designsys.component.AdaptiveGlassButton
import io.github.plaza.designsys.component.AdaptiveGlassToolbar
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.TonalTile
import io.github.plaza.designsys.component.liquidGlassInteractive
import io.github.plaza.designsys.theme.ControlShape
import io.github.plaza.designsys.theme.FloatingCapsuleShape
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Sizes
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.cardBorderStroke
import io.github.plaza.designsys.theme.glassChromeSurface
import io.github.plaza.designsys.theme.nativeControls
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/*
 * The page control for the screens that read a paged site list as one continuous scroll.
 *
 * It exists because "append the next page while scrolling" alone is not enough on a list a hundred
 * pages deep: continuing to read is cheap, but *arriving* somewhere is not, and flinging is a poor
 * way to travel. The pairing — auto-append for reading, an explicit jump for travelling — was built
 * for the comment thread first; 管理记录 has the same shape (a numbered list far too long to scroll)
 * and now shares the control rather than growing a second dialect of it.
 *
 * Deliberately not a whole toolbar: the thread's rail sits above a 回复 FAB and the log's above
 * nothing at all, so each screen stacks [PageJumpRail] over whatever it has. What is shared is the
 * part that must not drift — the wording, the shortcuts, and what the numbers mean.
 */

/**
 * Optional action shown in place of the page number while [PageJumpRail] is collapsed.
 *
 * Used by the home feed so scrolling down turns the compact rail pill into a one-tap refresh
 * button without adding a second floating control; scrolling back up expands the full rail again.
 */
@Immutable
data class CollapsedRailAction(
    val label: StringResource,
    val icon: ImageVector,
    val nativeSymbol: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val loading: Boolean = false,
    val emphasized: Boolean = false,
)

/**
 * 翻页栏: the page you are on, with a step either side of it, stacked under the reader's thumb.
 *
 * A column of small keys rather than a `HorizontalFloatingToolbar`, which is what this was. The
 * toolbar owns the FAB that rides in it and swells that FAB to a round 80dp on collapse, so the one
 * control on the screen that must not move was in a different place every time the reader stopped
 * scrolling — and a full-width bar for three small controls read as furniture besides. Stacked, the
 * FAB is the screen's own and never resizes, and the keys sit on the side the thumb is already on.
 *
 * [expanded] false retracts 上一页 and 下一页 into the page key, which keeps its size throughout: the
 * page number is what a reader glances at mid-scroll, and it is also the tap that opens
 * [PageJumpSheet], so it is the one key that is never in the way.
 *
 * [page] is the page the reader is *looking at*, which on an appending list is not the last page
 * fetched — the caller derives it from whatever is at the top of the viewport.
 * The home feed overrides the upper key to return to the top, including within page one.
 */
@Composable
fun PageJumpRail(
    expanded: Boolean,
    page: Int,
    totalPages: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPageClick: () -> Unit,
    modifier: Modifier = Modifier,
    previousEnabled: Boolean = page > 1,
    previousLabel: StringResource = Res.string.page_jump_previous,
    previousIcon: ImageVector = Icons.Default.KeyboardArrowUp,
    previousNativeSymbol: String = "chevron.up",
    collapsedAction: CollapsedRailAction? = null,
) = PageJumpRail(
    expanded = expanded,
    page = page,
    totalPages = totalPages,
    onPrevious = onPrevious,
    onNext = onNext,
    onPageClick = onPageClick,
    modifier = modifier,
    previousEnabled = previousEnabled,
    previousLabel = previousLabel,
    previousIcon = previousIcon,
    previousNativeSymbol = previousNativeSymbol,
    vertical = true,
    collapsedAction = collapsedAction,
)

@Composable
internal fun PageJumpRail(
    expanded: Boolean,
    page: Int,
    totalPages: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPageClick: () -> Unit,
    modifier: Modifier = Modifier,
    previousEnabled: Boolean = page > 1,
    previousLabel: StringResource = Res.string.page_jump_previous,
    previousIcon: ImageVector = Icons.Default.KeyboardArrowUp,
    previousNativeSymbol: String = "chevron.up",
    vertical: Boolean,
    collapsedAction: CollapsedRailAction? = null,
) {
    if (nativeControls || LocalPlazaLayers.current.frostedGlass || !vertical) {
        FloatingPageJumpRail(
            expanded = expanded,
            page = page,
            totalPages = totalPages,
            onPrevious = onPrevious,
            onNext = onNext,
            onPageClick = onPageClick,
            modifier = modifier,
            previousEnabled = previousEnabled,
            previousLabel = previousLabel,
            previousIcon = previousIcon,
            previousNativeSymbol = previousNativeSymbol,
            vertical = vertical,
            collapsedAction = collapsedAction,
        )
        return
    }
    val motionScheme = MaterialTheme.motionScheme
    val showCollapsedAction = !expanded && collapsedAction != null
    val keyDescription =
        if (showCollapsedAction) {
            stringResource(collapsedAction.label)
        } else {
            stringResource(Res.string.page_jump_page_of, page, totalPages)
        }
    // No arrangement spacing: each key paints 40dp inside a 48dp touch slot, and the 4dp of slack
    // that leaves on every side is exactly the 8dp gap the design draws between two keys. Asking for
    // 8dp on top of it would space them 16dp apart, and shrinking the slot to close the gap would
    // put a 40dp target under a thumb.
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PageKey(
            onClick = if (showCollapsedAction) collapsedAction.onClick else onPageClick,
            enabled = if (showCollapsedAction) collapsedAction.enabled && !collapsedAction.loading else true,
            contentDescription = keyDescription,
        ) {
            AnimatedContent(
                targetState = showCollapsedAction,
                transitionSpec = {
                    fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                },
                label = "pageRailKeyContent",
            ) { showingAction ->
                if (showingAction && collapsedAction != null) {
                    CollapsedActionGlyph(collapsedAction)
                } else {
                    PageNumber(page, totalPages)
                }
            }
        }
        // Retracting upwards, into the page key rather than into the FAB below: the two keys belong
        // to the number they step, and the FAB is not theirs to grow out of.
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(motionScheme.fastSpatialSpec(), Alignment.Top) +
                fadeIn(motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(motionScheme.fastSpatialSpec(), Alignment.Top) +
                fadeOut(motionScheme.fastEffectsSpec()),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PageKey(
                    onClick = onPrevious,
                    enabled = previousEnabled,
                    contentDescription = stringResource(previousLabel),
                ) {
                    PlazaIcon(previousIcon, contentDescription = null)
                }
                PageKey(
                    onClick = onNext,
                    enabled = page < totalPages,
                    contentDescription = stringResource(Res.string.page_jump_next),
                ) {
                    PlazaIcon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                }
            }
        }
    }
}

@Composable
private fun FloatingPageJumpRail(
    expanded: Boolean,
    page: Int,
    totalPages: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPageClick: () -> Unit,
    modifier: Modifier,
    previousEnabled: Boolean,
    previousLabel: StringResource,
    previousIcon: ImageVector,
    previousNativeSymbol: String,
    vertical: Boolean,
    collapsedAction: CollapsedRailAction?,
) {
    val layers = LocalPlazaLayers.current
    val motionScheme = MaterialTheme.motionScheme
    val showCollapsedAction = !expanded && collapsedAction != null
    val pageDescription = stringResource(Res.string.page_jump_page_of, page, totalPages)
    val collapsedDescription = collapsedAction?.let { stringResource(it.label) }
    val previousDescription = stringResource(previousLabel)
    val nextDescription = stringResource(Res.string.page_jump_next)
    AdaptiveGlassToolbar(
        actions = buildList {
            if (showCollapsedAction && collapsedDescription != null) {
                add(
                    GlassAction(
                        label = collapsedDescription,
                        onClick = collapsedAction.onClick,
                        symbol = collapsedAction.nativeSymbol,
                        enabled = collapsedAction.enabled && !collapsedAction.loading,
                        prominent = collapsedAction.emphasized,
                        loading = collapsedAction.loading,
                    ),
                )
            } else {
                add(
                    GlassAction(
                        label = pageDescription,
                        title = page.toString(),
                        subtitle = stringResource(Res.string.page_jump_of_total, totalPages),
                        onClick = onPageClick,
                    ),
                )
                if (expanded) {
                    add(GlassAction(previousDescription, onPrevious, symbol = previousNativeSymbol, enabled = previousEnabled))
                    add(GlassAction(nextDescription, onNext, symbol = "chevron.down", enabled = page < totalPages))
                }
            }
        },
        modifier = modifier.then(
            if (vertical) {
                Modifier.width(56.dp).heightIn(min = 56.dp)
            } else {
                Modifier.heightIn(min = 56.dp).widthIn(min = 56.dp)
            },
        ),
        vertical = vertical,
    ) {
        val toolbarModifier = modifier
            .then(if (vertical) Modifier.width(56.dp) else Modifier.heightIn(min = 56.dp))
            .then(
                if (layers.frostedGlass) {
                    Modifier
                        .liquidGlassInteractive(FloatingCapsuleShape)
                        .glassChromeSurface(
                            layers = layers,
                            darkTheme = LocalPlazaDarkTheme.current,
                            shape = FloatingCapsuleShape,
                            backdrop = LocalLiquidGlassBackdrop.current,
                        )
                } else {
                    Modifier
                },
            )
        val colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = if (layers.frostedGlass) Color.Transparent else layers.raised,
            toolbarContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val shortcuts: @Composable () -> Unit = {
            IconButton(onClick = onPrevious, enabled = previousEnabled, modifier = Modifier.size(Sizes.minTouchTarget)) {
                PlazaIcon(previousIcon, contentDescription = stringResource(previousLabel))
            }
            IconButton(onClick = onNext, enabled = page < totalPages, modifier = Modifier.size(Sizes.minTouchTarget)) {
                PlazaIcon(Icons.Default.KeyboardArrowDown, contentDescription = stringResource(Res.string.page_jump_next))
            }
        }
        val keyDescription = if (showCollapsedAction) collapsedDescription.orEmpty() else pageDescription
        val pageKey: @Composable () -> Unit = {
            IconButton(
                onClick = if (showCollapsedAction) collapsedAction.onClick else onPageClick,
                enabled = if (showCollapsedAction) collapsedAction.enabled && !collapsedAction.loading else true,
                modifier = Modifier.size(Sizes.minTouchTarget)
                    .semantics { contentDescription = keyDescription },
            ) {
                Box(Modifier.clearAndSetSemantics {}) {
                    AnimatedContent(
                        targetState = showCollapsedAction,
                        transitionSpec = {
                            fadeIn(motionScheme.defaultEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                        },
                        label = "floatingRailKeyContent",
                    ) { showingAction ->
                        if (showingAction && collapsedAction != null) {
                            CollapsedActionGlyph(collapsedAction)
                        } else {
                            PageNumber(page, totalPages)
                        }
                    }
                }
            }
        }
        if (vertical) {
            VerticalFloatingToolbar(
                expanded = expanded,
                modifier = toolbarModifier,
                shape = FloatingCapsuleShape,
                colors = colors,
                contentPadding = PaddingValues(4.dp),
                expandedShadowElevation = 0.dp,
                collapsedShadowElevation = 0.dp,
                trailingContent = { shortcuts() },
            ) { pageKey() }
        } else {
            HorizontalFloatingToolbar(
                expanded = expanded,
                modifier = toolbarModifier,
                shape = FloatingCapsuleShape,
                colors = colors,
                contentPadding = PaddingValues(4.dp),
                expandedShadowElevation = 0.dp,
                collapsedShadowElevation = 0.dp,
                trailingContent = { shortcuts() },
            ) { pageKey() }
        }
    }
}

/**
 * Standalone pill matching [PageJumpRail]'s collapsed shape, used when the home feed hides the
 * pagination rail so scrolling down still surfaces the same compact refresh control above the FAB.
 */
@Composable
internal fun CollapsedRailActionButton(
    action: CollapsedRailAction,
    modifier: Modifier = Modifier,
) {
    val layers = LocalPlazaLayers.current
    val description = stringResource(action.label)
    val enabled = action.enabled && !action.loading
    if (nativeControls || layers.frostedGlass) {
        AdaptiveGlassButton(
            action = GlassAction(
                label = description,
                onClick = action.onClick,
                symbol = action.nativeSymbol,
                enabled = enabled,
                prominent = action.emphasized,
                loading = action.loading,
            ),
            modifier = modifier.size(56.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .then(
                        if (layers.frostedGlass) {
                            Modifier
                                .liquidGlassInteractive(FloatingCapsuleShape)
                                .glassChromeSurface(
                                    layers = layers,
                                    darkTheme = LocalPlazaDarkTheme.current,
                                    shape = FloatingCapsuleShape,
                                    backdrop = LocalLiquidGlassBackdrop.current,
                                )
                        } else {
                            Modifier
                                .clip(FloatingCapsuleShape)
                                .background(layers.raised)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(
                    onClick = action.onClick,
                    enabled = enabled,
                    modifier = Modifier
                        .size(Sizes.minTouchTarget)
                        .semantics { contentDescription = description },
                ) {
                    Box(Modifier.clearAndSetSemantics {}) {
                        CollapsedActionGlyph(action)
                    }
                }
            }
        }
        return
    }
    PageKey(
        onClick = action.onClick,
        enabled = enabled,
        contentDescription = description,
    ) {
        CollapsedActionGlyph(action)
    }
}

@Composable
private fun CollapsedActionGlyph(action: CollapsedRailAction) {
    val tint =
        if (action.emphasized && !LocalEinkMode.current) {
            MaterialTheme.colorScheme.primary
        } else {
            LocalContentColor.current
        }
    if (action.loading) {
        PlazaSpinner(
            size = 18.dp,
            strokeWidth = 2.dp,
            color = tint,
        )
    } else {
        PlazaIcon(
            imageVector = action.icon,
            contentDescription = null,
            tint = tint,
        )
    }
}

@Composable
private fun PageNumber(page: Int, totalPages: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = page.toString(),
            style = PageNumberStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = stringResource(Res.string.page_jump_of_total, totalPages),
            style = PageTotalStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** What a key paints. The rest of its [Sizes.minTouchTarget] slot is the gap to the next one. */
private val PageKeySize = 40.dp

/** Enough to lift a key off a list that scrolls under it, and no more — the FAB below owns the corner. */
private val PageKeyElevation = 2.dp

private const val DISABLED_KEY_ALPHA = 0.38f

private val PageNumberStyle =
    TextStyle(
        fontSize = 13.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = TABULAR_FIGURES,
    )

private val PageTotalStyle =
    TextStyle(
        fontSize = 9.sp,
        lineHeight = 11.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = TABULAR_FIGURES,
    )

/**
 * One key of the rail: 40dp of paint, centred in a touch target that clears Material's minimum.
 *
 * [contentDescription] replaces whatever is inside rather than joining it, so the page key is read
 * as "第 2 / 12 页" and not as the two numbers it is drawn from.
 */
@Composable
private fun PageKey(
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val eink = LocalEinkMode.current
    val layers = LocalPlazaLayers.current
    Box(modifier = Modifier.size(Sizes.minTouchTarget), contentAlignment = Alignment.Center) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            shape = ControlShape,
            // The raised layer, not the page's grey: the rail floats over cards and over the gaps
            // between them, and a key the colour of the gaps disappeared into them there.
            color = layers.raised,
            // Material's Surface otherwise leaves a disabled key looking exactly like a live one.
            contentColor =
            if (enabled) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                // Half-transparent ink is a grey the panel has to invent; `outlineVariant` is
                // one it already has, and it is the grey every other muted thing here uses.
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_KEY_ALPHA)
                    .takeIf { !eink } ?: MaterialTheme.colorScheme.outlineVariant
            },
            // A key is a pale square on a pale ground, and the shadow is what makes it a key.
            // On paper the shadow cannot be drawn, so the outline takes the job over.
            shadowElevation = if (eink) 0.dp else PageKeyElevation,
            border = if (eink) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
            modifier = Modifier.size(PageKeySize),
        ) {
            Box(
                modifier = Modifier
                    .size(PageKeySize)
                    .clearAndSetSemantics { this.contentDescription = contentDescription },
                contentAlignment = Alignment.Center,
            ) {
                content()
            }
        }
    }
}

/**
 * Where the reader can travel to, as one tile of the sheet's top row.
 *
 * The three lists that share this sheet mean different things by their own destinations — the thread's
 * newest is the foot of its last page, the feed's is page 1 — so each caller says what it means rather
 * than passing a flag the sheet would have to interpret.
 *
 * [detail] is the tile's second line: where the destination actually is (第 3 页 · #41). Optional, so a
 * caller that can only name the destination still gets a tile — the name then stands alone.
 */
@Immutable
data class JumpDestination(
    val label: String,
    val icon: ImageVector,
    val onGo: () -> Unit,
    val detail: String? = null,
)

/**
 * The jump sheet (9d): the destinations a number cannot name, every page as a key, and a field for
 * the far jump.
 *
 * Keys first and the field last, because travelling one or two pages is most of what this is opened
 * for: a key *is* the jump, with no confirmation, and typing "3" and confirming it is three taps for
 * something that was already on screen. The field is always there rather than behind a chip, but it
 * does not take focus — a keyboard rising over the keys every time the sheet opened would hide the
 * control this is mostly opened for.
 *
 * [note] is the caller's own sentence because only the caller knows what it has loaded — the thread
 * counts 楼, the feed states the site's page size — and a shared component inventing a noun for both
 * would be wrong in one of them. It sits under the field as the sheet's footnote.
 *
 * [resume] and [newest] are tiles only while they lead somewhere else: 最新 on page 1 of the feed, or
 * a resume offer pointing at the page under the reader's thumb, are taps that do nothing and read as
 * a broken control rather than as a satisfied one. The caller decides what they mean and whether they
 * are worth showing.
 *
 * [totalPages] of 1 or less takes the keys away rather than drawing a single one: a list whose page
 * count never arrived should say so through [note] instead of showing a page count it made up.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageJumpSheet(
    page: Int,
    totalPages: Int,
    note: String,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit,
    resume: JumpDestination? = null,
    newest: JumpDestination? = null,
    /**
     * [NumberEntry.Floor] lets the field be switched from pages to floors, which only a list that can
     * land on a floor — the thread, through [onGoToFloor] — can honour. The field opens on pages
     * either way: that is the unit the keys above it are in.
     */
    numberEntry: NumberEntry = NumberEntry.Page,
    onGoToFloor: ((Int) -> Unit)? = null,
    progressSlider: Boolean = false,
) {
    val lastPage = totalPages.coerceAtLeast(1)
    val current = page.coerceIn(1, lastPage)
    val title = stringResource(Res.string.page_jump_title)
    PlazaSheet(
        onDismiss = onDismiss,
        fitNativeSheetContent = true,
        sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .then(
                    if (nativeControls) {
                        Modifier
                    } else {
                        Modifier
                            .navigationBarsPadding()
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                    },
                )
                .padding(start = SheetPadding, end = SheetPadding, bottom = Spacing.xl)
                // The sheet no longer prints a heading — the design spends that line on the tiles —
                // so its name reaches a screen reader as the pane title instead.
                .semantics { paneTitle = title },
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            if (resume != null || newest != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    resume?.let { JumpTile(it, Modifier.weight(1f)) }
                    newest?.let { JumpTile(it, Modifier.weight(1f)) }
                }
            }

            if (lastPage > 1) {
                if (progressSlider) {
                    val slider = remember(current, lastPage) {
                        SliderState(value = current.toFloat(), trackRange = 1f..lastPage.toFloat())
                    }
                    Text(
                        stringResource(Res.string.page_jump_page_of, slider.value.toInt(), lastPage),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                    Slider(
                        state = slider,
                        onValueChange = { slider.value = kotlin.math.round(it) },
                        onValueChangeFinished = { onGo(slider.value.toInt()) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    )
                } else {
                    PageKeys(current = current, lastPage = lastPage, onGo = onGo)
                }
            }

            PageNumberField(
                page = current,
                lastPage = lastPage,
                floorsOffered = numberEntry == NumberEntry.Floor && onGoToFloor != null,
                onGo = onGo,
                onGoToFloor = onGoToFloor,
            )

            Text(
                note,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** What the sheet's number field can take, which is not the same set on every list. */
enum class NumberEntry(
    val label: StringResource,
) {
    Page(Res.string.page_jump_by_page),
    Floor(Res.string.page_jump_by_floor),
}

/**
 * Every page, as keys five to a row's width, with the one the reader is on filled.
 *
 * Lazy because a board can run to several hundred pages, and scrolled so the current key is the third
 * of the five in view — the two commonest jumps from here are one step either way, and a key flush
 * against the left edge looks like the end of the list.
 */
@Composable
private fun PageKeys(
    current: Int,
    lastPage: Int,
    onGo: (Int) -> Unit,
) {
    val state = rememberLazyListState()
    val layers = LocalPlazaLayers.current
    LaunchedEffect(current, lastPage) {
        state.scrollToItem((current - 3).coerceAtLeast(0))
    }
    // Measured rather than fixed: five keys fill the row exactly at any width, which is what makes
    // them read as a grid on a short thread and as a strip that continues on a long one.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val keyWidth = (maxWidth - Spacing.sm * (KEYS_IN_VIEW - 1)) / KEYS_IN_VIEW
        LazyRow(
            state = state,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(count = lastPage, key = { it }) { index ->
                val number = index + 1
                val selected = number == current
                // On paper the raised key is the page's own white; the outline is what makes it a key
                // there. The selected one is filled with `primary`, solid black on a panel, and needs
                // no help.
                TonalTile(
                    onClick = { onGo(number) },
                    containerColor = if (selected) MaterialTheme.colorScheme.primary else layers.raised,
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    selected = selected,
                    shape = ControlShape,
                    border = layers.cardBorderStroke?.takeIf { !selected },
                    contentPadding = PaddingValues(0.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.width(keyWidth).height(SheetKeyHeight),
                ) {
                    Text(
                        text = number.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * The far jump, typed: 「跳到第 [4] / 5 页 ⇅ →」 as one outlined pill.
 *
 * Committed by the keyboard's own 前往 key as well as by the arrow: the keyboard is over the sheet the
 * whole time this has focus, and the arrow is where the eye already is.
 *
 * [floorsOffered] adds the ⇅ chip that switches the number between a page and a floor. A floor is
 * handed to [onGoToFloor] as typed; a page is clamped to the list's own range first.
 */
@Composable
private fun PageNumberField(
    page: Int,
    lastPage: Int,
    floorsOffered: Boolean,
    onGo: (Int) -> Unit,
    onGoToFloor: ((Int) -> Unit)?,
) {
    var unit by rememberSaveable { mutableStateOf(NumberEntry.Page) }
    var input by rememberSaveable { mutableStateOf("") }
    val floor = unit == NumberEntry.Floor && floorsOffered
    val number = input.toIntOrNull()
    val go = {
        when {
            number == null -> Unit
            floor -> onGoToFloor?.invoke(number.coerceAtLeast(0)) ?: Unit
            else -> onGo(number.coerceIn(1, lastPage))
        }
    }
    val layers = LocalPlazaLayers.current
    val fieldLabel =
        if (floor) {
            stringResource(Res.string.page_jump_floor_input, lastPage * COMMENTS_PER_PAGE)
        } else {
            stringResource(Res.string.page_jump_input, lastPage)
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(FieldHeight)
            .clip(CircleShape)
            .background(layers.raised)
            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            .padding(start = 20.dp, end = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(Res.string.page_jump_to),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // A bare field inside a drawn pill rather than an OutlinedTextField: the design's field is
        // the whole row — prefix, number, suffix, unit chip and go button inside one outline — and
        // Material's field has one outline per field, around the input alone.
        BasicTextField(
            value = input,
            onValueChange = { typed -> input = typed.filter { it.isDigit() }.take(MAX_DIGITS) },
            singleLine = true,
            textStyle = FieldNumberStyle.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { go() }),
            // As wide as what is typed, so the total can follow the number the way 9d draws it; a
            // single-line field otherwise takes every pixel it is offered.
            modifier = Modifier
                .width(IntrinsicSize.Min)
                .widthIn(min = 12.dp)
                .semantics { contentDescription = fieldLabel },
            decorationBox = { field ->
                Box {
                    // The page the reader is on, greyed, until they type: says what the field
                    // takes without a label the row has no room for.
                    if (input.isEmpty()) {
                        Text(
                            if (floor) "#" else page.toString(),
                            style = FieldNumberStyle,
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    field()
                }
            },
        )
        Text(
            stringResource(
                Res.string.page_jump_of_total,
                if (floor) lastPage * COMMENTS_PER_PAGE else lastPage,
            ),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (floorsOffered) {
            UnitChip(
                floor = floor,
                onClick = {
                    unit = if (floor) NumberEntry.Page else NumberEntry.Floor
                    input = ""
                },
            )
        }
        FilledIconButton(
            onClick = go,
            enabled = number != null,
            modifier = Modifier.size(GoButtonSize),
        ) {
            PlazaIcon(
                Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = stringResource(Res.string.page_jump_go),
            )
        }
    }
}

/** 页 ⇅ / 楼 ⇅ — the unit the typed number is in, and the tap that swaps it. */
@Composable
private fun UnitChip(
    floor: Boolean,
    onClick: () -> Unit,
) {
    val switchLabel = stringResource(Res.string.page_jump_switch_unit)
    val unitLabel = stringResource(if (floor) Res.string.page_jump_unit_floor else Res.string.page_jump_unit_page)
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier
            .height(GoButtonSize)
            .semantics {
                // Surface's click overload sets no role, so it is stated here.
                role = Role.Button
                contentDescription = switchLabel
                stateDescription = unitLabel
            },
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(unitLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            PlazaIcon(PlazaIcons.SwapVert, contentDescription = null, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * One destination tile: 上次阅读 / 第 3 页 · #41.
 *
 * Not a Material chip: the design's tile is two lines and a 24dp icon, sharing a row with its sibling
 * half and half.
 */
@Composable
private fun JumpTile(
    destination: JumpDestination,
    modifier: Modifier = Modifier,
) {
    TonalTile(
        onClick = destination.onGo,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
        modifier = modifier.heightIn(min = JumpTileMinHeight),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlazaIcon(destination.icon, contentDescription = null)
            Column {
                Text(
                    destination.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                destination.detail?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private const val KEYS_IN_VIEW = 5
private const val MAX_DIGITS = 6
private val SheetPadding = 16.dp
private val SheetKeyHeight = 48.dp
private val FieldHeight = 60.dp
private val GoButtonSize = 44.dp
private val JumpTileMinHeight = 56.dp

private val FieldNumberStyle =
    TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = TABULAR_FIGURES,
    )
