package io.github.plaza.designsys.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.DropShadowPainter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.isRenderEffectSupported
import com.kyant.backdrop.isRuntimeShaderSupported
import com.kyant.backdrop.shadow.Shadow as BackdropShadow

/**
 * The three depths every screen is drawn at: the page, the cards on it, and what floats over both.
 *
 * This is the whole of the 轻盈层叠 direction. Rather than rows split by dividers on one flat surface,
 * the page recedes to a grey (`surfaceContainer`), content sits on the brightest surface there is
 * with a shadow barely strong enough to register, and floating controls — the FAB, a menu — sit one
 * step higher. Front-to-back order does the grouping.
 *
 * Material has no single role for "the page" or "a card on it", and which role plays each part is
 * not the same in every mode, which is why this is its own object rather than a set of call-site
 * choices:
 *
 * - **Light**: page `surfaceContainer`, card `surfaceContainerLowest` (white), soft shadows.
 * - **Pure white**: white by day, neutral charcoal by night. Dark insets are slightly lighter than
 *   their cards so quotes remain visible in both the flat and the card reading layouts.
 * - **Dark**: the ladder inverts — lower tones are darker — so the page takes `surface` and a card
 *   is *lighter* than it (`surfaceContainer`). No shadows: a shadow on a near-black page is
 *   invisible and only costs a blur.
 * - **墨水屏 / 纸墨**: everything sits on one flat paper ground (white by day; near-black at night
 *   for 纸墨). A card is told apart by a crisp 1dp outline rather than a shadow or tonal lift.
 *
 * [PlazaTheme] also writes [page] into `ColorScheme.background`, so every `Scaffold` — whose default
 * container is `background` — takes the page colour without forty call sites saying so.
 */
@Immutable
data class PlazaLayers(
    /** Behind everything: the `Scaffold`, the gaps between cards, a top bar that sits flush. */
    val page: Color,
    /** A card, a group of settings rows, a post — anything that is *content*. */
    val card: Color,
    /**
     * A control that sits on the page rather than in a card — the search pill, an unselected board
     * chip. It is the card colour in light and one step lighter in dark, where a control the same
     * tone as the cards around it would sink into them.
     */
    val raised: Color,
    /** Recessed *inside* a card: a code block, a stats tile, a quoted post. */
    val inset: Color,
    /** The inset hairline between rows of one card. */
    val divider: Color,
    /** Whether [cardShadow] and [floatShadow] draw anything. */
    val shadows: Boolean,
    /** An outline for cards, where shadows are off and tone does not separate them (墨水屏 & 纸墨). */
    val cardBorder: Color?,
    /**
     * Crisp 0.5dp hairline for pure-white light surfaces where the page and cards share the same
     * white tone. Separate from [cardBorder], which marks 墨水屏 and 纸墨's 1dp solid outline.
     */
    val surfaceHairline: Color? = null,
    /**
     * 毛玻璃 — whether navigation bars and floating chrome controls wear a translucent liquid-glass
     * gradient and a directional specular rim highlight. Reading cards and floors remain solid.
     */
    val frostedGlass: Boolean = false,
    /** Active theme accent blended at low alpha into frosted glass surfaces and rims. */
    val glassTint: Color = Color.Unspecified,
)

/** Hairline width for pure-white light surface contours; half of 墨水屏 and 纸墨's 1dp outline. */
internal val SurfaceHairlineWidth: Dp = 0.5.dp

/**
 * [PlazaLayers.cardBorder] as the 1dp stroke a `Surface`, a chip or a `Card` takes — null wherever
 * there is no outline to draw, which is everywhere outside 墨水屏 and 纸墨.
 */
val PlazaLayers.cardBorderStroke: BorderStroke?
    get() = cardBorder?.let { BorderStroke(1.dp, it) }

/**
 * Edge stroke for a card or header control: 墨水屏/纸墨's 1dp [cardBorderStroke], or pure-white
 * light's 0.5dp [PlazaLayers.surfaceHairline]; null where tonal contrast separates surfaces on its own.
 */
val PlazaLayers.cardOutlineStroke: BorderStroke?
    get() = cardBorderStroke ?: surfaceHairline?.let { BorderStroke(SurfaceHairlineWidth, it) }

/** [PlazaLayers.cardBorder] around a node that takes no border of its own; nothing where there is none. */
fun Modifier.cardBorder(
    layers: PlazaLayers,
    shape: Shape,
): Modifier = layers.cardBorder?.let { border(1.dp, it, shape) } ?: this

/** [cardOutlineStroke] as a [Modifier] for controls that take no `BorderStroke` parameter of their own. */
fun Modifier.cardOutline(
    layers: PlazaLayers,
    shape: Shape,
): Modifier =
    when {
        layers.cardBorder != null -> border(1.dp, layers.cardBorder, shape)
        layers.surfaceHairline != null -> border(SurfaceHairlineWidth, layers.surfaceHairline, shape)
        else -> this
    }

/**
 * Derives the layers from whichever scheme won — seed, character palette, system, 纸墨 or 墨水屏 — so a
 * reader's colour choice reaches the page and cards the same way it reaches everything else.
 */
fun plazaLayers(
    scheme: ColorScheme,
    darkTheme: Boolean,
    einkMode: Boolean,
    pureWhite: Boolean = false,
    inkPaper: Boolean = false,
    frostedGlass: Boolean = false,
): PlazaLayers {
    val activeGlass = frostedGlass && !einkMode
    return when {
        einkMode ->
            PlazaLayers(
                page = scheme.surface,
                card = scheme.surface,
                raised = scheme.surface,
                inset = scheme.surfaceContainer,
                divider = scheme.outlineVariant,
                shadows = false,
                cardBorder = scheme.outline,
                frostedGlass = false,
            )

        inkPaper ->
            PlazaLayers(
                page = scheme.surface,
                card = scheme.surface,
                raised = scheme.surface,
                inset = scheme.surfaceContainer,
                divider = scheme.outlineVariant,
                shadows = false,
                cardBorder = scheme.outline,
                frostedGlass = activeGlass,
                glassTint = scheme.primary,
            )

        pureWhite && darkTheme ->
            PlazaLayers(
                page = scheme.surface,
                card = scheme.surfaceContainer,
                raised = scheme.surfaceContainerHighest,
                inset = scheme.surfaceContainerHigh,
                divider = scheme.outlineVariant,
                shadows = false,
                cardBorder = null,
                frostedGlass = activeGlass,
                glassTint = scheme.primary,
            )

        darkTheme ->
            PlazaLayers(
                page = scheme.surface,
                card = scheme.surfaceContainer,
                raised = scheme.surfaceContainerHigh,
                // Two steps under the card rather than one: `surfaceContainerLow` sat so close to the
                // card's `surfaceContainer` that a code block or a stats tile vanished into it.
                inset = scheme.surfaceContainerLowest,
                divider = scheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
                shadows = false,
                cardBorder = null,
                frostedGlass = activeGlass,
                glassTint = scheme.primary,
            )

        pureWhite ->
            PlazaLayers(
                page = scheme.surface,
                card = scheme.surfaceContainerLowest,
                raised = scheme.surfaceContainerLowest,
                inset = scheme.surfaceContainer,
                divider = scheme.outlineVariant,
                shadows = true,
                cardBorder = null,
                surfaceHairline = PureWhiteSurfaceHairline,
                frostedGlass = activeGlass,
                glassTint = scheme.primary,
            )

        else ->
            PlazaLayers(
                page = scheme.surfaceContainer,
                card = scheme.surfaceContainerLowest,
                raised = scheme.surfaceContainerLowest,
                inset = scheme.surfaceContainer,
                divider = scheme.outlineVariant.copy(alpha = DIVIDER_ALPHA),
                shadows = true,
                cardBorder = null,
                frostedGlass = activeGlass,
                glassTint = scheme.primary,
            )
    }
}

private const val DIVIDER_ALPHA = 0.6f

/**
 * Defaults to the light layers of a stock scheme, so a composable previewed or tested outside
 * [PlazaTheme] still draws something sensible instead of `Color.Unspecified`.
 */
val LocalPlazaLayers = staticCompositionLocalOf { plazaLayers(lightColorScheme(), darkTheme = false, einkMode = false) }

/**
 * The ink every shadow in the app is drawn with: the neutral hue of the page at a very low alpha,
 * rather than black. Black at the same strength reads as dirt on a tinted page.
 */
private val ShadowInk = Color(0xFF172830)

private val PureWhiteSurfaceHairline = ShadowInk.copy(alpha = 0.08f)

private val CardContactShadow = Shadow(radius = 2.dp, color = ShadowInk, offset = DpOffset(0.dp, 1.dp), alpha = 0.045f)
private val CardAmbientShadow = Shadow(radius = 16.dp, color = ShadowInk, offset = DpOffset(0.dp, 5.dp), alpha = 0.055f)

private val ControlContactShadow = Shadow(radius = 1.5.dp, color = ShadowInk, offset = DpOffset(0.dp, 0.5.dp), alpha = 0.035f)
private val ControlAmbientShadow = Shadow(radius = 8.dp, color = ShadowInk, offset = DpOffset(0.dp, 2.dp), alpha = 0.04f)

private val TallCardFallbackStrokeWidth = 0.75.dp
private val TallCardFallbackStrokeColor = ShadowInk.copy(alpha = 0.08f)

/**
 * Maximum padded mask dimension and area for offscreen [DropShadowPainter] rasterization.
 *
 * A 40,000dp opening post at xxhdpi rasterizes past Android RecordingCanvas's 100MB bitmap limit.
 * Bounding both dimension (safe under 8192px mobile GPU texture limits) and area (~8M px² ≈ 8MB
 * Alpha8) keeps every normal card, grouped slice and header control on the soft two-layer painter
 * while skipping offscreen rasterization for huge nodes.
 */
private const val MAX_DROP_SHADOW_DIMENSION_PX = 8_192f
private const val MAX_DROP_SHADOW_AREA_PX = 8_000_000f

internal fun canUseDropShadow(
    widthPx: Float,
    heightPx: Float,
    maxBlurRadiusPx: Float,
): Boolean {
    if (widthPx <= 0f || heightPx <= 0f) return false
    val padding = maxBlurRadiusPx.coerceAtLeast(0f) * 2f
    val paddedWidth = widthPx + padding
    val paddedHeight = heightPx + padding
    return paddedWidth <= MAX_DROP_SHADOW_DIMENSION_PX &&
        paddedHeight <= MAX_DROP_SHADOW_DIMENSION_PX &&
        paddedWidth * paddedHeight <= MAX_DROP_SHADOW_AREA_PX
}

/**
 * A card's shadow — two soft layers (tight contact + wide downward ambient) via Compose's
 * [DropShadowPainter], automatically falling back to a zero-bitmap hairline contour on ultra-tall
 * cards whose rasterized shadow mask would exceed Android's bitmap limit.
 */
fun Modifier.cardShadow(
    shape: Shape,
    enabled: Boolean,
): Modifier =
    if (!enabled) {
        this
    } else {
        this then LayeredDropShadowElement(shape = shape, contact = CardContactShadow, ambient = CardAmbientShadow)
    }

/**
 * Tighter, lighter two-layer shadow for compact controls sitting on the page (search pill, sort
 * button, segmented tab thumb) so they read as crisp objects without casting a wide halo into
 * nearby header chrome.
 */
fun Modifier.controlShadow(
    shape: Shape,
    enabled: Boolean,
): Modifier =
    if (!enabled) {
        this
    } else {
        this then LayeredDropShadowElement(shape = shape, contact = ControlContactShadow, ambient = ControlAmbientShadow)
    }

private class LayeredDropShadowElement(
    private val shape: Shape,
    private val contact: Shadow,
    private val ambient: Shadow,
) : ModifierNodeElement<LayeredDropShadowNode>() {
    override fun create(): LayeredDropShadowNode = LayeredDropShadowNode(shape, contact, ambient)

    override fun update(node: LayeredDropShadowNode) {
        node.update(shape, contact, ambient)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layeredDropShadow"
        properties["shape"] = shape
        properties["contact"] = contact
        properties["ambient"] = ambient
    }

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is LayeredDropShadowElement && shape == other.shape && contact == other.contact && ambient == other.ambient)

    override fun hashCode(): Int {
        var result = shape.hashCode()
        result = 31 * result + contact.hashCode()
        result = 31 * result + ambient.hashCode()
        return result
    }
}

private class LayeredDropShadowNode(
    private var shape: Shape,
    private var contact: Shadow,
    private var ambient: Shadow,
) : Modifier.Node(),
    DrawModifierNode {
    private var contactPainter: DropShadowPainter? = null
    private var ambientPainter: DropShadowPainter? = null

    fun update(
        shape: Shape,
        contact: Shadow,
        ambient: Shadow,
    ) {
        if (this.shape != shape || this.contact != contact || this.ambient != ambient) {
            this.shape = shape
            this.contact = contact
            this.ambient = ambient
            contactPainter = null
            ambientPainter = null
            invalidateDraw()
        }
    }

    override fun onDetach() {
        contactPainter = null
        ambientPainter = null
    }

    override fun ContentDrawScope.draw() {
        val maxRadiusPx =
            maxOf(
                contact.radius.toPx() + contact.spread.toPx(),
                ambient.radius.toPx() + ambient.spread.toPx(),
            )
        if (canUseDropShadow(size.width, size.height, maxRadiusPx)) {
            val shadowContext = requireGraphicsContext().shadowContext
            val ambientDraw =
                ambientPainter ?: shadowContext.createDropShadowPainter(shape, ambient).also { ambientPainter = it }
            val contactDraw =
                contactPainter ?: shadowContext.createDropShadowPainter(shape, contact).also { contactPainter = it }
            with(ambientDraw) { draw(size) }
            with(contactDraw) { draw(size) }
        } else {
            val outline = shape.createOutline(size, layoutDirection, this)
            drawOutline(
                outline = outline,
                color = TallCardFallbackStrokeColor,
                style = Stroke(width = TallCardFallbackStrokeWidth.toPx()),
            )
        }
        drawContent()
    }
}

/** One step above [cardShadow]: a FAB, a floating toolbar, a popup menu. */
fun Modifier.floatShadow(
    shape: Shape,
    enabled: Boolean,
): Modifier =
    if (!enabled) {
        this
    } else {
        this
            .dropShadow(shape, Shadow(radius = 4.dp, color = ShadowInk, offset = DpOffset(0.dp, 2.dp), alpha = 0.12f))
            .dropShadow(shape, Shadow(radius = 24.dp, color = ShadowInk, offset = DpOffset(0.dp, 10.dp), alpha = 0.16f))
    }

/** Hairline width for frosted glass specular rims — crisp on high-DPI panels without looking boxy. */
val GlassRimWidth = 0.75.dp

/**
 * Static glass uses the same tint as live glass, over the theme's raised surface. It stays opaque
 * without blur, so text and pictures behind a control cannot compete with its label.
 */
fun PlazaLayers.glassChromeBrush(
    darkTheme: Boolean,
    surfaceTint: Color = glassSurfaceTint(darkTheme, GlassSurfaceStyle.Control),
): Brush {
    val body = surfaceTint.compositeOver(raised.copy(alpha = 1f))
    return Brush.linearGradient(
        listOf(lerp(body, Color.White, if (darkTheme) 0.035f else 0.06f), body),
    )
}

/**
 * Translucent vertical gradient for top app bars and headers when [PlazaLayers.frostedGlass] is on.
 */
fun PlazaLayers.glassHeaderBrush(
    darkTheme: Boolean,
    baseColor: Color = page,
): Brush {
    val accent = if (glassTint != Color.Unspecified) glassTint else raised
    return if (darkTheme) {
        val top = lerp(lerp(baseColor, raised, 0.35f), accent, 0.06f)
        val bottom = lerp(baseColor, card, 0.20f)
        Brush.verticalGradient(
            listOf(
                top.copy(alpha = 0.84f),
                bottom.copy(alpha = 0.72f),
            ),
        )
    } else {
        val top = lerp(baseColor, Color.White, 0.50f)
        val bottom = lerp(baseColor, Color.White, 0.30f)
        Brush.verticalGradient(
            listOf(
                top.copy(alpha = 0.85f),
                bottom.copy(alpha = 0.74f),
            ),
        )
    }
}

/**
 * Horizontal specular hairline for the bottom edge of a frosted glass top bar.
 */
fun PlazaLayers.glassHeaderDividerBrush(darkTheme: Boolean): Brush {
    val accent = if (glassTint != Color.Unspecified) glassTint else Color.White
    return Brush.horizontalGradient(
        if (darkTheme) {
            listOf(
                Color.White.copy(alpha = 0.05f),
                lerp(Color.White, accent, 0.25f).copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.72f),
                Color.White.copy(alpha = 0.20f),
            )
        },
    )
}

/**
 * A subtle, opaque sheen for editing panels. Only floating chrome samples the page underneath;
 * text entry keeps a stable background even over pictures or a moving list.
 */
fun PlazaLayers.glassSheetBrush(darkTheme: Boolean): Brush {
    val accent = if (glassTint != Color.Unspecified) glassTint else raised
    return if (darkTheme) {
        val top = lerp(lerp(raised, Color.White, 0.08f), accent, 0.10f)
        Brush.verticalGradient(
            listOf(
                top,
                card,
            ),
        )
    } else {
        val top = lerp(card, Color.White, 0.60f)
        Brush.verticalGradient(
            listOf(
                top,
                card,
            ),
        )
    }
}

/**
 * Three-stop diagonal specular rim highlight for liquid-glass chrome: bright at the top-left catch
 * edge, softly tinted across the body, and a secondary reflection at the bottom-right corner.
 */
fun PlazaLayers.glassRimBrush(darkTheme: Boolean, strength: Float = 1f): Brush {
    val accent = if (glassTint != Color.Unspecified) glassTint else Color.White
    return Brush.linearGradient(
        if (darkTheme) {
            listOf(
                Color.White.copy(alpha = 0.30f * strength),
                accent.copy(alpha = 0.10f * strength),
                Color.White.copy(alpha = 0.16f * strength),
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.86f * strength),
                accent.copy(alpha = 0.20f * strength),
                Color.White.copy(alpha = 0.50f * strength),
            )
        },
    )
}

/**
 * [GlassRimWidth] stroke for a control that wears a specular rim under [PlazaLayers.frostedGlass],
 * or falls back to [cardBorderStroke] (the 墨水屏 outline, null elsewhere).
 */
fun PlazaLayers.glassRimBorderStroke(darkTheme: Boolean): BorderStroke? =
    if (backdropGlass) BorderStroke(GlassRimWidth, glassRimBrush(darkTheme)) else cardBorderStroke

/**
 * [glassRimBorderStroke] as a [Modifier] for controls that take no `BorderStroke` parameter of
 * their own.
 */
fun Modifier.glassRimBorder(
    layers: PlazaLayers,
    darkTheme: Boolean,
    shape: Shape,
): Modifier =
    if (layers.backdropGlass) {
        border(GlassRimWidth, layers.glassRimBrush(darkTheme), shape)
    } else {
        cardBorder(layers, shape)
    }

/**
 * Ambient [Backdrop] supplied by the enclosing screen or navigation shell so floating chrome
 * (bottom navigation capsule, thread top-bar pills, floating action buttons, and page jump rails)
 * can sample, blur, and refract the scrolling content directly behind them.
 */
val LocalLiquidGlassBackdrop = compositionLocalOf<Backdrop?> { null }

/**
 * Suspends live [LayerBackdrop] capture and real-time blur/lens shaders while navigation scenes or
 * shared elements are animating. Consumers fall back to the visually matched static glass material
 * during the flight and resume live refraction once settled, avoiding stacked full-screen offscreen
 * render targets across incoming and outgoing screens on every transition frame.
 */
val LocalSuspendLiquidGlass = compositionLocalOf { false }

/**
 * Capture only while a consumer needs it, no navigation transition is suspending live glass, and
 * the platform can blur it. Backdrop's capability API keeps Android version checks out of common
 * code; Android before 12 uses the static material.
 */
@Composable
fun rememberLiquidGlassBackdrop(
    backgroundColor: Color = LocalPlazaLayers.current.page,
    enabled: Boolean = true,
): LayerBackdrop? {
    if (
        !LocalPlazaLayers.current.backdropGlass ||
        !enabled ||
        LocalSuspendLiquidGlass.current ||
        !isRenderEffectSupported()
    ) {
        return null
    }
    return rememberLayerBackdrop {
        drawRect(backgroundColor)
        drawContent()
    }
}

/**
 * Attaches [backdrop] as a capture source when non-null (i.e. when [PlazaLayers.backdropGlass] is
 * active); a no-op otherwise.
 */
fun Modifier.liquidGlassBackdropSource(backdrop: LayerBackdrop?): Modifier =
    // Backdrop 2.0.1 draws its children both to the screen and to the capture. Reuse the same
    // display list for both draws, especially when the pager sits inside the navigation capture.
    if (backdrop != null) layerBackdrop(backdrop).graphicsLayer() else this

/**
 * Full-width frosted matte header backdrop for top app bars (covering the status bar and toolbar
 * strip) when [PlazaLayers.backdropGlass] is active. Blurs the scrolling content underneath with a
 * soft Gaussian blur and overlays [glassHeaderBrush] without lens distortion or outer box shadows.
 */
fun Modifier.glassFrostedBar(
    layers: PlazaLayers,
    darkTheme: Boolean,
    backdrop: Backdrop?,
    baseColor: Color = layers.page,
): Modifier {
    if (!layers.backdropGlass) return this
    val headerBrush = layers.glassHeaderBrush(darkTheme, baseColor)
    return if (backdrop != null && isRenderEffectSupported()) {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { RectangleShape },
            effects = {
                vibrancy()
                blur(16.dp.toPx())
            },
            highlight = null,
            shadow = null,
            onDrawSurface = {
                drawRect(headerBrush)
            },
        )
    } else {
        this.background(baseColor).background(headerBrush)
    }
}

/**
 * Subtle hairline border for controls placed on top of opaque or frosted light/dark sheets (such as
 * modal sheets and editor strips) where a pure-white specular rim would vanish on pure white.
 */
fun PlazaLayers.glassSheetRimBrush(darkTheme: Boolean): Brush =
    if (darkTheme) {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.06f),
            ),
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.88f),
                ShadowInk.copy(alpha = 0.11f),
            ),
        )
    }

/** [GlassRimWidth] stroke version of [glassSheetRimBrush] for sheet controls under [PlazaLayers.backdropGlass]. */
fun PlazaLayers.glassSheetRimBorderStroke(darkTheme: Boolean): BorderStroke? =
    if (backdropGlass) BorderStroke(GlassRimWidth, glassSheetRimBrush(darkTheme)) else cardBorderStroke

/**
 * Soft top-edge translucent glass fade for floating detail top bars: stays completely clear while
 * [scrimAlpha] is zero so floating glass pills hover directly over content, and smoothly blurs and
 * tints the top strip once a scrolled title appears.
 */
fun Modifier.glassFloatingTopBarScrim(
    layers: PlazaLayers,
    darkTheme: Boolean,
    backdrop: Backdrop?,
    baseColor: Color,
    scrimAlpha: Float,
): Modifier {
    if (!layers.backdropGlass) return this
    val edgeTint = if (darkTheme) lerp(baseColor, Color.Black, 0.20f) else lerp(baseColor, Color.White, 0.35f)
    val clamped = scrimAlpha.coerceIn(0f, 1f)
    if (clamped <= 0.01f) {
        // At rest (no collapsed title), keep the toolbar clear and only protect status-bar legibility.
        val statusFade = Brush.verticalGradient(
            0f to edgeTint.copy(alpha = if (darkTheme) 0.56f else 0.52f),
            0.48f to edgeTint.copy(alpha = if (darkTheme) 0.18f else 0.14f),
            1f to Color.Transparent,
        )
        return this.background(statusFade)
    }
    val scrolledFade = Brush.verticalGradient(
        0f to edgeTint.copy(alpha = (if (darkTheme) 0.78f else 0.76f) * clamped),
        0.74f to edgeTint.copy(alpha = (if (darkTheme) 0.54f else 0.48f) * clamped),
        1f to Color.Transparent,
    )
    return if (backdrop != null && isRenderEffectSupported()) {
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { RectangleShape },
            effects = {
                vibrancy()
                blur((12.dp * clamped).coerceAtLeast(1.dp).toPx())
            },
            highlight = null,
            shadow = null,
            onDrawSurface = {
                drawRect(scrolledFade)
            },
        )
    } else {
        this.background(scrolledFade)
    }
}

/** Navigation carries the lens effect; small controls are quieter and notices favour readable text. */
enum class GlassSurfaceStyle {
    Navigation,
    Control,
    Notice,
}

/** Surface tint shared by the floating liquid-glass navigation bar and controls. */
fun PlazaLayers.glassNavigationContainerColor(darkTheme: Boolean): Color =
    glassSurfaceTint(darkTheme, GlassSurfaceStyle.Navigation)

/**
 * Specular rim highlight shared by [glassChromeSurface] and `LiquidGlassBottomTabs`.
 * Dark themes use a steeper angular falloff and lower alpha so curved corners keep a faint
 * glass glint without turning the whole perimeter into a harsh white wireframe over charcoal cards.
 */
fun glassSurfaceHighlight(
    darkTheme: Boolean,
    style: GlassSurfaceStyle,
    alphaScale: Float = 1f,
): Highlight =
    when (style) {
        GlassSurfaceStyle.Notice ->
            Highlight(
                width = 0.5.dp,
                blurRadius = 0.25.dp,
                alpha = (if (darkTheme) 0.16f else 0.24f) * alphaScale,
            )

        GlassSurfaceStyle.Navigation,
        GlassSurfaceStyle.Control,
        ->
            if (darkTheme) {
                val baseAlpha = if (style == GlassSurfaceStyle.Navigation) 0.38f else 0.32f
                Highlight(
                    width = 0.5.dp,
                    blurRadius = 0.35.dp,
                    alpha = baseAlpha * alphaScale,
                    style = HighlightStyle.Default(
                        color = Color.White.copy(alpha = 0.42f),
                        angle = 45f,
                        falloff = 2.4f,
                    ),
                )
            } else {
                Highlight(
                    width = 0.5.dp,
                    blurRadius = 0.25.dp,
                    alpha = 0.85f * alphaScale,
                    style = HighlightStyle.Default(
                        color = Color.White.copy(alpha = 0.50f),
                        angle = 45f,
                        falloff = 1.4f,
                    ),
                )
            }
    }

private fun PlazaLayers.glassSurfaceTint(darkTheme: Boolean, style: GlassSurfaceStyle): Color {
    val alpha = when (style) {
        GlassSurfaceStyle.Navigation -> if (darkTheme) 0.44f else 0.40f
        GlassSurfaceStyle.Control -> if (darkTheme) 0.44f else 0.38f
        GlassSurfaceStyle.Notice -> if (darkTheme) 0.88f else 0.90f
    }
    val color = when {
        style == GlassSurfaceStyle.Notice -> raised
        darkTheme -> lerp(Color(0xFF121212), raised, 0.35f)
        else -> lerp(Color(0xFFFAFAFA), raised, 0.35f)
    }
    return color.copy(alpha = alpha)
}

/**
 * The same tint and elevation contract in live and static glass. Blur is available on Android 12;
 * lens effects need Android 13. Unsupported platforms and absent sources use an opaque material.
 * [surfaceTint] overrides the style's fill; [hueTint] optionally shifts refracted background hues
 * into the theme accent (Kyant `LiquidButton` recipe) for prominent action pills; [elevated]
 * controls the punched-out shadow in live glass and the outer drop shadow in static fallback.
 */
fun Modifier.glassChromeSurface(
    layers: PlazaLayers,
    darkTheme: Boolean,
    shape: Shape,
    elevated: Boolean = true,
    backdrop: Backdrop? = null,
    surfaceTint: Color = Color.Unspecified,
    hueTint: Color = Color.Unspecified,
    style: GlassSurfaceStyle = GlassSurfaceStyle.Control,
): Modifier {
    if (!layers.backdropGlass) {
        return this
            .floatShadow(shape, enabled = elevated && layers.shadows)
            .clip(shape)
            .background(layers.raised, shape)
            .cardBorder(layers, shape)
    }
    val resolvedTint =
        if (surfaceTint != Color.Unspecified) {
            surfaceTint
        } else {
            layers.glassSurfaceTint(darkTheme, style)
        }
    return if (backdrop != null && isRenderEffectSupported()) {
        val backdropShadow =
            if (!elevated) {
                null
            } else if (style == GlassSurfaceStyle.Navigation) {
                BackdropShadow(
                    radius = 24.dp,
                    offset = DpOffset(0.dp, 4.dp),
                    color = Color.Black.copy(alpha = if (darkTheme) 0.28f else 0.11f),
                )
            } else {
                BackdropShadow(
                    radius = 18.dp,
                    offset = DpOffset(0.dp, 3.dp),
                    color = Color.Black.copy(alpha = if (darkTheme) 0.24f else 0.10f),
                )
            }
        this.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(
                    when (style) {
                        GlassSurfaceStyle.Navigation -> 8.dp
                        GlassSurfaceStyle.Control -> 4.dp
                        GlassSurfaceStyle.Notice -> 20.dp
                    }.toPx(),
                )
                if (isRuntimeShaderSupported() && style != GlassSurfaceStyle.Notice) {
                    val navigation = style == GlassSurfaceStyle.Navigation
                    lens(
                        refractionHeight = (if (navigation) 24.dp else 12.dp).toPx(),
                        refractionAmount = 24.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = false,
                    )
                }
            },
            highlight = { glassSurfaceHighlight(darkTheme, style) },
            shadow = backdropShadow?.let { s -> { s } },
            onDrawSurface = {
                if (hueTint != Color.Unspecified) {
                    drawRect(hueTint, blendMode = BlendMode.Hue)
                }
                drawRect(resolvedTint)
            },
        )
    } else {
        val fallbackShadow =
            if (elevated) {
                dropShadow(
                    shape,
                    Shadow(
                        radius = if (style == GlassSurfaceStyle.Navigation) 18.dp else 12.dp,
                        color = ShadowInk,
                        offset = DpOffset(0.dp, 3.dp),
                        alpha = if (darkTheme) 0.24f else 0.10f,
                    ),
                )
            } else {
                this
            }
        fallbackShadow
            .clip(shape)
            .background(layers.glassChromeBrush(darkTheme, resolvedTint), shape)
            .border(GlassRimWidth, layers.glassRimBrush(darkTheme, if (darkTheme) 0.72f else 0.65f), shape)
    }
}
