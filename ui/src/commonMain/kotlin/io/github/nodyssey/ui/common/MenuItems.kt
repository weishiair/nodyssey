package io.github.nodyssey.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import io.github.nodyssey.model.FeedSort
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.sort_by_post_time
import io.github.nodyssey.ui.resources.sort_by_reply_time
import io.github.plaza.designsys.component.SelectableMenuItem
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The order the site's own sort menu lists them in, and the order every sort picker here uses. */
internal val FeedSortOrder = listOf(FeedSort.LAST_REPLY, FeedSort.POST_TIME)

internal fun FeedSort.labelRes(): StringResource =
    if (this == FeedSort.POST_TIME) Res.string.sort_by_post_time else Res.string.sort_by_reply_time

/** One order in a feed's sort menu — the home feed's and the search results' are the same menu. */
@Composable
internal fun SortMenuItem(
    sort: FeedSort,
    current: FeedSort,
    onSelect: (FeedSort) -> Unit,
) {
    val isCurrent = sort == current
    SelectableMenuItem(
        selected = isCurrent,
        index = FeedSortOrder.indexOf(sort),
        count = FeedSortOrder.size,
        onClick = { onSelect(sort) },
        text = { Text(stringResource(sort.labelRes()), fontWeight = if (isCurrent) FontWeight.SemiBold else null) },
    )
}
