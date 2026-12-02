package io.github.nodyssey.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.post_badge_awarded
import io.github.nodyssey.ui.resources.post_new_reply_count
import io.github.nodyssey.ui.resources.post_new_reply_delta
import io.github.nodyssey.ui.resources.post_reply_count
import io.github.plaza.designsys.component.MetaStat
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.textScaledSize
import io.github.plaza.designsys.component.tonalTagTextStyle
import io.github.plaza.designsys.theme.LocalPlazaFontScale
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import org.jetbrains.compose.resources.stringResource

/**
 * Ambient 界面密度 shared by feed lists (首页, 推荐阅读) and thread floors (帖子详情).
 *
 * Defaults to [DisplayDensity.STANDARD] so standalone previews and tests keep the airy layout
 * unless they explicitly opt into [DisplayDensity.COMPACT].
 */
val LocalDisplayDensity = staticCompositionLocalOf { DisplayDensity.STANDARD }

/**
 * A post card's title — the feed's, a space's and 我的主题帖's at 15/22, as the Lean round's 2a sets
 * it. Scaled from `titleMedium` rather than fixed, so the reading-size preference — which is carried
 * in the type scale — reaches it.
 */
@Composable
internal fun postCardTitleStyle(
    sizeSp: Float = 15f,
    lineHeightSp: Float = 22f,
    trimFirstLineTop: Boolean = false,
): TextStyle {
    val base = MaterialTheme.typography.titleMedium
    val scale = sizeSp / TITLE_MEDIUM_SP
    val scaled =
        base.copy(
            fontSize = base.fontSize * scale,
            lineHeight = base.fontSize * scale * (lineHeightSp / sizeSp),
        )
    return if (trimFirstLineTop) {
        scaled.copy(
            lineHeightStyle =
            LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Proportional,
                trim = LineHeightStyle.Trim.FirstLineTop,
            ),
        )
    } else {
        scaled
    }
}

/** `titleMedium`'s own size, which [postCardTitleStyle] scales from. */
private const val TITLE_MEDIUM_SP = 15f

/** Half-width optical hang fraction for CJK opening punctuation in compact grouped rows. */
private const val LEADING_PUNCTUATION_HANG_EM = 0.42f

/**
 * Full-width CJK opening brackets and quotes whose glyph box begins with ~0.45em of empty space.
 * Pulling only the first line out by [LEADING_PUNCTUATION_HANG_EM] lines the visible stroke up with
 * plain-text rows, the row's own wrapped second line, and the avatar below.
 */
internal fun Char.isLeadingFullWidthPunctuation(): Boolean =
    this == '【' ||
        this == '（' ||
        this == '「' ||
        this == '『' ||
        this == '《' ||
        this == '〈' ||
        this == '〔' ||
        this == '“'

/**
 * Computes the optical hang amount for [text] under [style], or [TextUnit.Unspecified] when the
 * title does not open with a full-width leading punctuation glyph.
 */
internal fun leadingPunctuationHang(
    text: String,
    style: TextStyle,
): TextUnit =
    if (text.firstOrNull()?.isLeadingFullWidthPunctuation() == true && style.fontSize.isSp) {
        style.fontSize * LEADING_PUNCTUATION_HANG_EM
    } else {
        TextUnit.Unspecified
    }

/**
 * Applies [TextIndent] on wrapped continuation lines to pair with [Modifier.hangFirstLineStart].
 */
internal fun TextStyle.withLeadingPunctuationHang(hang: TextUnit): TextStyle =
    if (hang.isSp) copy(textIndent = TextIndent(restLine = hang)) else this

/**
 * Shifts a text block start-ward by [hang] while widening its measurement budget by the same amount,
 * so the first line's visible stroke aligns with `0dp`, wrapped continuation lines stay at `0dp`
 * via [withLeadingPunctuationHang], and the trailing wrap boundary stays flush with the card edge.
 */
internal fun Modifier.hangFirstLineStart(hang: TextUnit): Modifier =
    if (!hang.isSp) {
        this
    } else {
        layout { measurable, constraints ->
            val hangPx = hang.roundToPx()
            val adjustedMax =
                if (constraints.hasBoundedWidth) {
                    constraints.maxWidth + hangPx
                } else {
                    constraints.maxWidth
                }
            val placeable =
                measurable.measure(
                    constraints.copy(
                        minWidth = 0,
                        maxWidth = adjustedMax,
                    ),
                )
            val width = (placeable.width - hangPx).coerceIn(constraints.minWidth, constraints.maxWidth)
            layout(width, placeable.height) {
                placeable.placeRelative(x = -hangPx, y = 0)
            }
        }
    }

/** 3400 → 3.4k: the view count is a magnitude, and the card's foot has room for four characters. */
internal fun compactCount(value: Int): String =
    when {
        value < 1_000 -> value.toString()

        value < 10_000 -> {
            val tenths = value / 100
            if (tenths % 10 == 0) "${tenths / 10}k" else "${tenths / 10}.${tenths % 10}k"
        }

        else -> "${value / 1_000}k"
    }

/**
 * The marks a post card carries on its meta line: the lock with its level, then 加精 unless the list
 * says otherwise. Emitted into the caller's row rather than wrapped, so they keep its spacing.
 */
@Composable
internal fun PostBadges(
    summary: PostSummary,
    showAward: Boolean = true,
) {
    if (summary.isLocked) {
        LockBadge(level = summary.lockLevel, description = lockBadgeDescription(summary.lockLevel))
    }
    if (showAward && summary.isAwarded) {
        PlazaIcon(
            NodeSeekIcons.Award,
            contentDescription = stringResource(Res.string.post_badge_awarded),
            // The warm role rather than primary: 加精 is a mark the site puts on a thread, not an
            // action this app offers, and the site draws it orange.
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(textScaledSize(TITLE_BADGE_SIZE)),
        )
    }
}

/**
 * A post card's reply figure, emitted into the caller's row like [PostBadges]: the reply count, and
 * after it a small filled +N once the reader has opened the thread and more came in (Lean 2a). The
 * feed and the search results draw it the same way.
 */
@Composable
internal fun PostReplyStat(post: FeedPost) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        post.summary.commentCount?.let {
            MetaStat(
                icon = PlazaIcons.ModeComment,
                value = it.toString(),
                contentDescription = stringResource(Res.string.post_reply_count, it),
            )
        }
        if (post.newCommentCount > 0) NewReplyBadge(post.newCommentCount)
    }
}

@Composable
private fun NewReplyBadge(count: Int) {
    val spoken = stringResource(Res.string.post_new_reply_count, count)
    Text(
        text = stringResource(Res.string.post_new_reply_delta, count),
        style = tonalTagTextStyle().copy(
            fontSize = NEW_REPLY_BADGE_SIZE * LocalPlazaFontScale.current,
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = TABULAR_FIGURES,
        ),
        color = MaterialTheme.colorScheme.onPrimary,
        modifier =
        Modifier
            .semantics { contentDescription = spoken }
            .clip(MaterialTheme.shapes.extraSmall)
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 5.dp),
    )
}

/** The +N's type, a step under a board tag's so the pill sits inside the counts' line. */
private val NEW_REPLY_BADGE_SIZE = 10.sp
