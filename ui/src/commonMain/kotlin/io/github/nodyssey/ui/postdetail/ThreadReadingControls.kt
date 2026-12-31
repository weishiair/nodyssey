package io.github.nodyssey.ui.postdetail

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nodyssey.ui.common.BottomBarBand
import io.github.nodyssey.ui.common.FloatingBottomBarVisibility
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.bottomBarInset
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.page_jump_go
import io.github.nodyssey.ui.resources.page_jump_latest
import io.github.nodyssey.ui.resources.page_jump_resume_title
import io.github.nodyssey.ui.resources.post_floor_entry
import io.github.nodyssey.ui.resources.post_floor_jump
import io.github.nodyssey.ui.resources.post_floor_position
import io.github.nodyssey.ui.resources.post_floor_range
import io.github.nodyssey.ui.resources.post_open_original
import io.github.nodyssey.ui.resources.post_reading_original
import io.github.nodyssey.ui.resources.post_reading_original_position
import io.github.nodyssey.ui.resources.post_reply_action
import io.github.nodyssey.ui.resources.post_return_to_floor
import io.github.nodyssey.ui.resources.post_return_to_op
import io.github.plaza.designsys.component.AdaptiveGlassButton
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.liquidGlassInteractive
import io.github.plaza.designsys.theme.FloatingCapsuleShape
import io.github.plaza.designsys.theme.GlassSurfaceStyle
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.backdropGlass
import io.github.plaza.designsys.theme.cardBorder
import io.github.plaza.designsys.theme.cardBorderStroke
import io.github.plaza.designsys.theme.glassChromeSurface
import io.github.plaza.designsys.theme.nativeControls
import io.github.plaza.designsys.theme.readableWidth
import org.jetbrains.compose.resources.stringResource

/** Keep the original reading row; glass enters as a whole, like the bottom navigation. */
@Composable
internal fun ThreadReadingControls(
    currentFloor: Int,
    lastFloor: Int?,
    onJump: () -> Unit,
    onReply: () -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    bottomInset: Dp = 0.dp,
    returnOrigin: ReturnOrigin? = null,
    onReturnToOrigin: (() -> Unit)? = null,
) {
    val inset = bottomBarInset(bottomInset)
    if (nativeControls || LocalPlazaLayers.current.frostedGlass) {
        val visibility = remember { MutableTransitionState(false) }
        visibility.targetState = visible
        FloatingBottomBarVisibility(visibleState = visibility, modifier = modifier) {
            // Include the safe area in the sliding content so the row starts below the screen,
            // not partly visible in the home-indicator area before its entrance.
            ThreadReadingControlsRow(
                currentFloor = currentFloor,
                lastFloor = lastFloor,
                onJump = onJump,
                onReply = onReply,
                returnOrigin = returnOrigin,
                onReturnToOrigin = onReturnToOrigin,
                modifier = Modifier.padding(bottom = inset),
            )
        }
    } else if (visible) {
        ThreadReadingControlsRow(
            currentFloor = currentFloor,
            lastFloor = lastFloor,
            onJump = onJump,
            onReply = onReply,
            returnOrigin = returnOrigin,
            onReturnToOrigin = onReturnToOrigin,
            modifier = modifier.padding(bottom = inset),
        )
    }
}

@Composable
private fun ThreadReadingControlsRow(
    currentFloor: Int,
    lastFloor: Int?,
    onJump: () -> Unit,
    onReply: () -> Unit,
    returnOrigin: ReturnOrigin?,
    onReturnToOrigin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val einkMode = LocalEinkMode.current
    val backdrop = LocalLiquidGlassBackdrop.current
    val scheme = MaterialTheme.colorScheme
    val positionLabel = if (currentFloor == 0) {
        stringResource(Res.string.post_reading_original_position)
    } else {
        stringResource(Res.string.post_floor_position, currentFloor)
    }
    val hasReturn = returnOrigin != null && onReturnToOrigin != null
    BottomBarBand(modifier.readableWidth().padding(horizontal = 12.dp)) {
        Row(
            modifier =
            Modifier
                .fillMaxWidth()
                .padding(
                    start = if (hasReturn) 0.dp else 60.dp,
                    end = 60.dp,
                )
                .align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasReturn) {
                val returnNumber = returnOrigin.floorNumber
                val returnText =
                    if (returnNumber != null && returnNumber > 0) {
                        stringResource(Res.string.post_return_to_floor, returnNumber)
                    } else {
                        stringResource(Res.string.post_return_to_op)
                    }
                AdaptiveGlassButton(
                    action = GlassAction(returnText, onReturnToOrigin, title = returnText, symbol = "arrow.uturn.backward", prominent = true),
                    modifier = Modifier.heightIn(min = 48.dp),
                    floating = true,
                ) {
                    Surface(
                        onClick = onReturnToOrigin,
                        modifier =
                        Modifier
                            .heightIn(min = 48.dp)
                            .then(
                                if (layers.backdropGlass) {
                                    Modifier
                                        .liquidGlassInteractive(FloatingCapsuleShape)
                                        .glassChromeSurface(
                                            layers = layers,
                                            darkTheme = darkTheme,
                                            shape = FloatingCapsuleShape,
                                            elevated = true,
                                            backdrop = backdrop,
                                            hueTint = scheme.primary,
                                            surfaceTint = scheme.primary.copy(alpha = if (darkTheme) 0.72f else 0.84f),
                                        )
                                } else {
                                    Modifier
                                },
                            ),
                        shape = FloatingCapsuleShape,
                        color = if (layers.backdropGlass) Color.Transparent else scheme.primary,
                        contentColor = scheme.onPrimary,
                        border = if (einkMode) BorderStroke(1.5.dp, scheme.onSurface) else null,
                        shadowElevation = if (einkMode || !layers.shadows || layers.backdropGlass) 0.dp else 2.dp,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            PlazaIcon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = returnText,
                                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            val positionText = if (currentFloor == 0) stringResource(Res.string.post_reading_original) else "$currentFloor / ${lastFloor ?: "…"}"
            val minCapsuleWidth = if (hasReturn) 84.dp else 104.dp
            AdaptiveGlassButton(
                action = GlassAction(positionLabel, onJump, title = positionText),
                modifier = Modifier.widthIn(min = minCapsuleWidth).heightIn(min = 48.dp),
                floating = true,
            ) {
                Surface(
                    onClick = onJump,
                    modifier = Modifier
                        .widthIn(min = minCapsuleWidth)
                        .heightIn(min = 48.dp)
                        .then(
                            if (layers.backdropGlass) {
                                Modifier
                                    .liquidGlassInteractive(FloatingCapsuleShape)
                                    .glassChromeSurface(
                                        layers = layers,
                                        darkTheme = darkTheme,
                                        shape = FloatingCapsuleShape,
                                        elevated = true,
                                        backdrop = backdrop,
                                        style = GlassSurfaceStyle.Navigation,
                                    )
                            } else {
                                Modifier
                            },
                        )
                        .semantics { contentDescription = positionLabel },
                    shape = FloatingCapsuleShape,
                    color = if (layers.backdropGlass) Color.Transparent else layers.raised,
                    border = if (layers.backdropGlass) null else layers.cardBorderStroke,
                    shadowElevation = if (einkMode || !layers.shadows || layers.backdropGlass) 0.dp else 2.dp,
                ) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (currentFloor == 0) stringResource(Res.string.post_reading_original) else "$currentFloor / ${lastFloor ?: "…"}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        // A circle, like the back button: a floating square button has no long edge for a capsule.
        val fabShape = CircleShape
        AdaptiveGlassButton(
            action = GlassAction(
                label = stringResource(Res.string.post_reply_action),
                onClick = onReply,
                symbol = "arrowshape.turn.up.left",
                prominent = true,
            ),
            modifier = Modifier.align(Alignment.CenterEnd).size(48.dp),
        ) {
            FloatingActionButton(
                onClick = onReply,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(48.dp)
                    .then(
                        if (layers.backdropGlass) {
                            val scheme = MaterialTheme.colorScheme
                            Modifier
                                .liquidGlassInteractive(fabShape)
                                .glassChromeSurface(
                                    layers = layers,
                                    darkTheme = darkTheme,
                                    shape = fabShape,
                                    elevated = true,
                                    backdrop = backdrop,
                                    hueTint = scheme.primary,
                                    surfaceTint = lerp(
                                        scheme.primaryContainer,
                                        scheme.primary,
                                        if (darkTheme) 0.16f else 0.10f,
                                    ).copy(alpha = if (darkTheme) 0.46f else 0.48f),
                                )
                        } else {
                            Modifier.cardBorder(layers, fabShape)
                        },
                    ),
                shape = fabShape,
                containerColor =
                if (layers.backdropGlass) {
                    Color.Transparent
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation =
                if (layers.backdropGlass) {
                    FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
                } else {
                    FloatingActionButtonDefaults.elevation(defaultElevation = if (einkMode || !layers.shadows) 0.dp else 2.dp)
                },
            ) {
                PlazaIcon(PlazaIcons.Reply, stringResource(Res.string.post_reply_action), Modifier.size(24.dp))
            }
        }
    }
}

/** The thread exposes floors; its transport's page selector stays out of the reading controls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThreadFloorJumpSheet(
    currentFloor: Int,
    maxFloor: Int,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit,
    onOriginal: () -> Unit,
    onLatest: () -> Unit,
    onResume: (() -> Unit)?,
) {
    var input by rememberSaveable { mutableStateOf(currentFloor.toString()) }
    val target = input.toIntOrNull()?.takeIf { it in 0..maxFloor }
    val invalid = input.isNotEmpty() && target == null
    val title = stringResource(Res.string.post_floor_jump)
    PlazaSheet(
        onDismiss = onDismiss,
        fitNativeSheetContent = true,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                // Fitted iOS sheets already wrap content in a scroll container and shift above
                // the keyboard via UIKit; Compose modal sheets pad for both and scroll if tight.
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
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                .semantics { paneTitle = title },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.filter(Char::isDigit).take(10) },
                    modifier = Modifier.weight(1f),
                    label = { Text(stringResource(Res.string.post_floor_entry)) },
                    singleLine = true,
                    isError = invalid,
                    supportingText = if (invalid) ({ Text(stringResource(Res.string.post_floor_range, maxFloor)) }) else null,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { target?.let(onGo) }),
                )
                FilledTonalButton(onClick = { target?.let(onGo) }, enabled = target != null) {
                    Text(stringResource(Res.string.page_jump_go))
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = onOriginal) {
                    Text(stringResource(Res.string.post_open_original))
                }
                TextButton(onClick = onLatest) {
                    Text(stringResource(Res.string.page_jump_latest))
                }
                if (onResume != null) {
                    TextButton(onClick = onResume) {
                        Text(stringResource(Res.string.page_jump_resume_title))
                    }
                }
            }
        }
    }
}
