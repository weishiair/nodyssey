package io.github.nodyssey.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import io.github.nodyssey.data.settings.ReadMarkStyle
import io.github.plaza.designsys.theme.LocalEinkMode
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.PlazaSeedHct
import io.github.plaza.designsys.theme.toPlazaSeedHct
import kotlin.math.min

/**
 * 已读标记, as the lists that draw it need it: which halves of the list are tinted, and with what.
 *
 * [color] is null while the reader has not chosen one, and the scheme's own `primary` is used
 * instead — so a fresh install has a mark that belongs to the theme rather than a colour of its own.
 *
 * Read through [LocalReadMarkPaint], which `NodysseyRoot` fills from the settings SSOT: three list
 * surfaces draw a card (首页与版块, 搜索结果, 推荐阅读) and none of them should be deciding this for
 * itself, or the answer would drift between screens the way the read dim drifted from its spec.
 */
data class ReadMarkPaint(
    val style: ReadMarkStyle = ReadMarkStyle.BLOCK,
    val color: Color? = null,
)

/** Ambient 已读标记. The default is what a screen standing on its own — a preview, a render — gets. */
val LocalReadMarkPaint = staticCompositionLocalOf { ReadMarkPaint() }

/**
 * What a marked card is filled with, in HCT rather than as a tint laid over the card.
 *
 * The reader picks a hue; the tone is ours. That is what keeps the mark a block *difference* in both
 * themes instead of a brightness change: alpha over a white card darkens it, and the same alpha over
 * a near-black one lightens it — so 已读 would recede by day and advance by night. Pinned to a tone
 * on the page's own side, the card stays as light or as dark as its neighbours and differs only in
 * colour.
 *
 * Chroma is capped too. A reader who picks a neon hue is choosing a colour, not a lamp, and past
 * about 16 the fill stops reading as paper and starts reading as a highlighter.
 */
private const val MARK_TINT_CHROMA = 16f

private const val MARK_TINT_TONE_LIGHT = 88f

private const val MARK_TINT_TONE_DARK = 26f

/**
 * Darker tint step for 纸墨 dark mode, whose ground is near-black (#0A0A0A) rather than charcoal:
 * tone 26 (#3E3E3E) jumps too brightly next to #0A0A0A, whereas tone 16 (~#272727) stays legible
 * and grounded under crisp 1dp borders.
 */
private const val MARK_TINT_TONE_INK_DARK = 16f

/** Whether [isRead] rows are the half this style paints. */
private fun ReadMarkPaint.tints(isRead: Boolean): Boolean =
    when (style) {
        ReadMarkStyle.BLOCK -> isRead
        ReadMarkStyle.UNREAD_BLOCK -> !isRead
        ReadMarkStyle.DIM, ReadMarkStyle.OFF -> false
    }

/**
 * The fill for a card, given its read state: the theme's card colour, or the mark's.
 *
 * Pass the answer to `LayerCard(containerColor = …)`. 墨水屏模式 uses `surfaceContainer` (`#E8E8E8`),
 * the one dither-free light grey in `EInkColorScheme`, so block read marks stay readable without
 * introducing colour or extra grey levels.
 */
@Composable
fun readMarkCardColor(isRead: Boolean): Color {
    val paint = LocalReadMarkPaint.current
    val layers = LocalPlazaLayers.current
    if (!paint.tints(isRead)) return layers.card
    if (LocalEinkMode.current) return MaterialTheme.colorScheme.surfaceContainer
    val source = (paint.color ?: MaterialTheme.colorScheme.primary).toPlazaSeedHct()
    val tone =
        when {
            !LocalPlazaDarkTheme.current -> MARK_TINT_TONE_LIGHT
            layers.cardBorder != null -> MARK_TINT_TONE_INK_DARK
            else -> MARK_TINT_TONE_DARK
        }
    return PlazaSeedHct(hue = source.hue, chroma = min(source.chroma, MARK_TINT_CHROMA), tone = tone).toColor()
}

/**
 * Whether the title should recede instead of, or as well as, the block being painted.
 *
 * Never alongside a tint — the block is the signal, and quieting the title on top of it would make
 * the marked half the harder one to read. [ReadMarkStyle.DIM] is the case this exists for: no
 * colour, so the title carries the state on its own, which is what the redesign asked for and what
 * the feed shipped without (the weight below was fixed at SemiBold for both halves).
 */
@Composable
fun readMarkDimsTitle(isRead: Boolean): Boolean =
    when (LocalReadMarkPaint.current.style) {
        ReadMarkStyle.DIM -> isRead

        // The unread half is the one painted, so the read half keeps this as its mark.
        ReadMarkStyle.UNREAD_BLOCK -> isRead

        ReadMarkStyle.BLOCK, ReadMarkStyle.OFF -> false
    }

/**
 * A title's ink: the state is drawn, so the title keeps its contrast; in [ReadMarkStyle.DIM] the
 * read half drops to secondary ink — and on 墨水屏模式 to `outlineVariant` (#5A5A5A, 6.9:1 on paper),
 * since `onSurfaceVariant` (#3D3D3D, 10.9:1) reads nearly identical to black ink in a scrolling list.
 */
@Composable
fun readMarkTitleColor(isRead: Boolean): Color =
    if (readMarkDimsTitle(isRead)) {
        if (LocalEinkMode.current) {
            MaterialTheme.colorScheme.outlineVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    } else {
        MaterialTheme.colorScheme.onSurface
    }

/**
 * A title's weight. 未读粗、已读淡 — the half of the original spec that never reached the feed, where
 * `SemiBold` was written once and applied to both states.
 *
 * Only while the title is the one carrying the state; a painted card keeps its bold title. On
 * 墨水屏模式, dimmed titles drop to [FontWeight.Normal] so the contrast against [FontWeight.SemiBold]
 * survives on monochrome panels.
 */
@Composable
fun readMarkTitleWeight(isRead: Boolean): FontWeight =
    when {
        !readMarkDimsTitle(isRead) -> FontWeight.SemiBold
        LocalEinkMode.current -> FontWeight.Normal
        else -> FontWeight.Medium
    }
