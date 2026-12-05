package io.github.nodyssey.ui.postlist

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.nodyssey.data.FeedPost
import io.github.nodyssey.data.settings.DisplayDensity
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.common.LocalDisplayDensity
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.UserNotes
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 紧凑密度's feed cards stand at one height, whatever they carry.
 *
 * A column of a dozen cards at two heights is what made the first compact feed read as uneven, so
 * this pins the invariant rather than a number: a one-word title and one that would wrap three
 * times, a bare row and one with every mark the meta line can hold, and the placeholder a paging
 * window shows before the row arrives — which would otherwise jump the list when it is replaced.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class CompactPostRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `every compact card is as tall as the next`() = assertOneHeight(fontScale = 1f)

    @Test
    fun `every compact card is as tall as the next at the largest reading size`() = assertOneHeight(fontScale = 1.5f)

    private fun assertOneHeight(fontScale: Float) {
        composeRule.setContent {
            PlazaTheme(fontScale = fontScale) {
                CompositionLocalProvider(
                    LocalDisplayDensity provides DisplayDensity.COMPACT,
                    LocalUserNotes provides UserNotes(mapOf(NOTED_UID to "老朋友")) { _, _ -> },
                ) {
                    Column {
                        PostRow(post(1, "短标题"), onClick = {}, modifier = Modifier.testTag("short"))
                        PostRow(post(2, LONG_TITLE), onClick = {}, modifier = Modifier.testTag("long"))
                        PostRow(
                            post(3, "【出】$LONG_TITLE", uid = NOTED_UID, busy = true),
                            onClick = {},
                            modifier = Modifier.testTag("busy"),
                        )
                        Column(Modifier.testTag("placeholder")) { FeedRowPlaceholder() }
                    }
                }
            }
        }

        val heights = TAGS.associateWith { composeRule.onNodeWithTag(it, useUnmergedTree = true).fetchSemanticsNode().size.height }
        TAGS.forEach { tag -> assertEquals("$tag at ×$fontScale: $heights", heights.getValue("short"), heights.getValue(tag)) }
    }

    private fun post(
        id: Long,
        title: String,
        uid: Long = id,
        busy: Boolean = false,
    ) = FeedPost(
        summary =
        PostSummary(
            postId = id,
            title = title,
            authorName = if (busy) "a_rather_long_member_name" else "tester",
            authorUid = uid,
            avatarUrl = null,
            categoryTitle = "日常",
            categorySlug = "daily",
            viewCount = 100,
            commentCount = if (busy) 1288 else 3,
            lastActiveText = "1分钟前",
            lastActiveTitle = null,
            isPinned = false,
            isLocked = busy,
            lockLevel = if (busy) 3 else null,
            isAwarded = busy,
        ),
        isRead = busy,
        newCommentCount = if (busy) 12 else 0,
        page = null,
    )

    private companion object {
        const val NOTED_UID = 99L
        val TAGS = listOf("short", "long", "busy", "placeholder")
        const val LONG_TITLE = "移动宽带回馈老用户，十一年合约一次性交三年费还送手机，到底值不值，大家帮我算一笔账看看"
    }
}
