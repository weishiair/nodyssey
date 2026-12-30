package io.github.nodyssey.ui.assets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.ui.common.GrowthProgressBar
import io.github.nodyssey.ui.common.NodeSeekIcons
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.comment_rewards_complete
import io.github.nodyssey.ui.resources.comment_rewards_pending
import io.github.nodyssey.ui.resources.comment_rewards_remaining
import io.github.nodyssey.ui.resources.comment_rewards_title
import io.github.nodyssey.ui.resources.comment_rewards_toast_complete
import io.github.nodyssey.ui.resources.comment_rewards_toast_remaining
import io.github.plaza.designsys.component.AdaptiveGlassButton
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.theme.FloatingCapsuleShape
import io.github.plaza.designsys.theme.GlassSurfaceStyle
import io.github.plaza.designsys.theme.LocalLiquidGlassBackdrop
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.glassChromeSurface
import org.jetbrains.compose.resources.stringResource

internal val LocalCommentRewards = staticCompositionLocalOf<CommentRewardsViewModel?> { null }

// Leave room for the last reply to scroll above the button, independent of the temporary card.
internal val CommentRewardsHeight = 48.dp

@Composable
internal fun commentRewardsState(): CommentRewardsState? {
    val rewards = LocalCommentRewards.current ?: return null
    LifecycleResumeEffect(rewards) {
        rewards.enter()
        onPauseOrDispose { rewards.leave() }
    }
    val state by rewards.state.collectAsStateWithLifecycle()
    return state
}

@Composable
internal fun CommentRewardsTopToast(current: CommentRewardsState?, modifier: Modifier = Modifier) {
    val motion = MaterialTheme.motionScheme
    val backdrop = LocalLiquidGlassBackdrop.current
    val slideIn = slideInVertically(motion.fastSpatialSpec()) { -it }
    val slideOut = slideOutVertically(motion.fastSpatialSpec()) { -it }
    // Fading clips the live glass shadow to the toast bounds.
    AnimatedVisibility(
        visible = current?.showTopToast == true,
        modifier = modifier,
        enter = if (backdrop != null) slideIn else slideIn + fadeIn(motion.fastEffectsSpec()),
        exit = if (backdrop != null) slideOut else slideOut + fadeOut(motion.fastEffectsSpec()),
    ) {
        val used = current?.quota?.used ?: return@AnimatedVisibility
        val total = current.quota.total ?: return@AnimatedVisibility
        val message = if (current.complete) {
            stringResource(Res.string.comment_rewards_toast_complete, used, total)
        } else {
            stringResource(Res.string.comment_rewards_toast_remaining, used, total, total - used)
        }
        // Material Surface consumes pointer input. Keep the list underneath scrollable.
        Row(
            modifier = Modifier
                .glassChromeSurface(
                    layers = LocalPlazaLayers.current,
                    darkTheme = LocalPlazaDarkTheme.current,
                    shape = FloatingCapsuleShape,
                    backdrop = backdrop,
                    style = GlassSurfaceStyle.Notice,
                )
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlazaIcon(NodeSeekIcons.ChickenLeg, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun CommentRewardsPill(current: CommentRewardsState, modifier: Modifier = Modifier) {
    val rewards = LocalCommentRewards.current ?: return
    val title = stringResource(Res.string.comment_rewards_title)
    val pending = stringResource(Res.string.comment_rewards_pending)
    val count = current.quota?.label()
    val caption = when {
        count == null -> pending
        current.stale -> "$count ↻"
        else -> count
    }
    val label = listOfNotNull(title, count, pending.takeIf { current.stale }).joinToString(" ")
    val motion = MaterialTheme.motionScheme
    Column(modifier) {
        AnimatedVisibility(
            visible = current.expanded,
            enter = fadeIn(motion.fastEffectsSpec()),
            exit = fadeOut(motion.fastEffectsSpec()),
        ) {
            RewardDetails(current, title, pending)
        }
        AdaptiveGlassButton(
            action = GlassAction(label, rewards::tap, title = "🍗 $caption"),
            modifier = Modifier.heightIn(min = CommentRewardsHeight),
            floating = true,
        ) {
            Surface(
                onClick = rewards::tap,
                modifier = Modifier
                    .heightIn(min = CommentRewardsHeight)
                    .glassChromeSurface(
                        layers = LocalPlazaLayers.current,
                        darkTheme = LocalPlazaDarkTheme.current,
                        shape = FloatingCapsuleShape,
                        backdrop = LocalLiquidGlassBackdrop.current,
                        style = GlassSurfaceStyle.Navigation,
                    )
                    .semantics { contentDescription = label },
                shape = FloatingCapsuleShape,
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    PlazaIcon(NodeSeekIcons.ChickenLeg, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(caption, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = TABULAR_FIGURES), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun RewardDetails(state: CommentRewardsState, title: String, pending: String) {
    val quota = state.quota
    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        modifier = Modifier
            .padding(bottom = Spacing.sm)
            .widthIn(max = 232.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (quota != null) GrowthProgressBar(quota.progress())
            val remaining = quota?.total?.let { total -> quota.used?.let { total - it } }
            val message = when {
                state.stale || remaining == null -> pending
                state.complete -> stringResource(Res.string.comment_rewards_complete)
                else -> stringResource(Res.string.comment_rewards_remaining, remaining)
            }
            Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}
