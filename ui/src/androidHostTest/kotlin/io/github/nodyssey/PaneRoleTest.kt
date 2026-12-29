package io.github.nodyssey

import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.data.settings.PadLayoutMode
import io.github.nodyssey.ui.login.WebViewGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a two-pane window is showing, read off the back stack.
 *
 * The cases that matter are the ones where the answer is not the tab: a thread reached from a screen
 * that is not a list is still full-screen, and a list reached from a thread still counts.
 *
 * These also stand in for the scene metadata, which no test can read back: the entries carry none of
 * their own and `paneMetadataOf` derives all of it from [paneRoleOf].
 */
class PaneRoleTest {
    @Test
    fun `opening another mail replaces the tablet detail and closing inbox removes its detail`() {
        val stack = mutableListOf<NavKey>(ProfileKey, CommunityToolsKey, MailInboxKey, MailDetailKey(7, 21))
        stack.openFromList(MailInboxKey, MailDetailKey(9, 22), expanded = true)
        assertEquals(listOf<NavKey>(ProfileKey, CommunityToolsKey, MailInboxKey, MailDetailKey(9, 22)), stack)
        assertTrue(stack.showsListPane())
        stack.closeList(MailInboxKey)
        assertEquals(listOf<NavKey>(ProfileKey, CommunityToolsKey), stack)
    }

    @Test
    fun `a thread under the feed shares the window with it`() {
        assertTrue(listOf<NavKey>(PostListKey, PostDetailKey(1)).showsListPane())
    }

    @Test
    fun `a thread opened from a user's space shares the window with it`() {
        val stack =
            listOf<NavKey>(ProfileKey, UserSpaceKey(uid = 7), PostDetailKey(1))
        assertTrue(stack.showsListPane())
    }

    @Test
    fun `a user's space opened from a thread is itself the list`() {
        val stack =
            listOf<NavKey>(PostListKey, PostDetailKey(1), UserSpaceKey(uid = 7))
        assertTrue(stack.showsListPane())
    }

    /**
     * 追踪的帖子 carries no pane metadata, so the scene strategy stops there and hands the whole window
     * to the thread. Answering otherwise would take away the only way back out of it.
     */
    @Test
    fun `a thread opened from tracked threads is full-screen`() {
        val stack = listOf<NavKey>(ProfileKey, TrackedThreadsKey, PostDetailKey(1))
        assertFalse(stack.showsListPane())
    }

    @Test
    fun `a full-screen destination on top of a pair ends the run`() {
        val stack =
            listOf<NavKey>(
                PostListKey,
                PostDetailKey(1),
                WebKey("https://example.test", "NodeSeek", WebViewGoal.MANAGE),
            )
        assertFalse(stack.showsListPane())
    }

    @Test
    fun `the thread beside the feed has nothing to go back to`() {
        val thread = PostDetailKey(1)
        assertTrue(listOf(PostListKey, thread).hidesDetailBackButton(thread))
    }

    @Test
    fun `the first iPad detail can close a split opened from a tab root`() {
        val thread = PostDetailKey(1)
        val message = MessageThreadKey(2, "reader")

        assertFalse(listOf(PostListKey, thread).hidesDetailBackButton(thread, isIosPad = true))
        assertFalse(listOf(NotificationsKey, message).hidesDetailBackButton(message, isIosPad = true))
        assertTrue(listOf(PostListKey, SearchKey(), thread).hidesDetailBackButton(thread, isIosPad = true))
    }

    /** It covers the first thread in the same half of the window, so it keeps its arrow. */
    @Test
    fun `a thread opened from that thread can go back to it`() {
        val first = PostDetailKey(1)
        val second = PostDetailKey(2)
        val stack = listOf(PostListKey, first, second)
        assertTrue(stack.hidesDetailBackButton(first))
        assertFalse(stack.hidesDetailBackButton(second))
    }

    @Test
    fun `a thread from tracked threads is not beside a list`() {
        val thread = PostDetailKey(1)
        assertFalse(listOf(ProfileKey, TrackedThreadsKey, thread).hidesDetailBackButton(thread))
    }

    @Test
    fun `a row tapped beside an open thread replaces it`() {
        val stack = mutableListOf<NavKey>(PostListKey, PostDetailKey(1), PostDetailKey(2))
        stack.openFromList(PostListKey, PostDetailKey(3), expanded = true)
        assertEquals(listOf<NavKey>(PostListKey, PostDetailKey(3)), stack)
    }

    @Test
    fun `the row already open is left alone`() {
        val open = PostDetailKey(1)
        val stack = mutableListOf<NavKey>(PostListKey, open)
        stack.openFromList(PostListKey, PostDetailKey(1), expanded = true)
        assertTrue(stack.last() === open)
    }

    @Test
    fun `on a narrow window a row is an ordinary push`() {
        val stack = mutableListOf<NavKey>(PostListKey, PostDetailKey(1))
        stack.openFromList(PostListKey, PostDetailKey(2), expanded = false)
        assertEquals(listOf<NavKey>(PostListKey, PostDetailKey(1), PostDetailKey(2)), stack)
    }

    /** The arrow on the search list used to close the thread beside it instead of the list. */
    @Test
    fun `a list's own back closes the list and what is open beside it`() {
        val list = SearchKey()
        val stack = mutableListOf<NavKey>(PostListKey, list, PostDetailKey(1), PostDetailKey(2))
        stack.closeList(list)
        assertEquals(listOf<NavKey>(PostListKey), stack)
    }

    @Test
    fun `on a narrow window a list's back is the one pop it always was`() {
        val list = SearchKey()
        val stack = mutableListOf<NavKey>(PostListKey, list)
        stack.closeList(list)
        assertEquals(listOf<NavKey>(PostListKey), stack)
    }

    @Test
    fun `a repeated list close cannot pop the page behind it or a new destination`() {
        val search = SearchKey()
        val stack = mutableListOf<NavKey>(PostListKey, search, PostDetailKey(1))
        stack.closeList(search)
        stack.closeList(search)
        assertEquals(listOf(PostListKey), stack)

        stack.add(search)
        stack.add(SignInKey)
        stack.closeList(search)
        assertEquals(listOf(PostListKey, search, SignInKey), stack)
    }

    @Test
    fun `entry back never removes a tab root`() {
        for (root in listOf(PostListKey, NotificationsKey, ProfileKey)) {
            val stack = mutableListOf<NavKey>(root)
            stack.popIfTop(root)
            stack.closeList(root)
            assertEquals(listOf(root), stack)
        }
    }

    @Test
    fun `my own lists of threads sit beside what they open`() {
        listOf(MyTopicsKey, MyCommentsKey, BookmarksKey, ReadHistoryKey).forEach { list ->
            val thread = PostDetailKey(1)
            assertTrue(listOf(ProfileKey, list, thread).hidesDetailBackButton(thread))
        }
    }

    @Test
    fun `an updated preview does not reset the thread already being read`() {
        val open = PostDetailKey(7, preview = ThreadPreview("old title", "author"))
        val stack = mutableListOf<NavKey>(PostListKey, open)
        stack.openFromList(PostListKey, PostDetailKey(7, preview = ThreadPreview("new title", "author")), expanded = true)
        assertTrue(stack.last() === open)
    }

    @Test
    fun `a different floor in the same thread still opens the requested comment`() {
        val list = MyCommentsKey
        val stack = mutableListOf<NavKey>(ProfileKey, list, PostDetailKey(7, floor = "3"))
        stack.openFromList(list, PostDetailKey(7, floor = "9"), expanded = true)
        assertEquals(listOf<NavKey>(ProfileKey, list, PostDetailKey(7, floor = "9")), stack)
    }

    @Test
    fun `closing a nested list preserves the thread underneath it`() {
        val list = UserSpaceKey(uid = 7)
        val thread = PostDetailKey(1)
        val stack = mutableListOf<NavKey>(PostListKey, thread, list, PostDetailKey(2))
        stack.closeList(list)
        assertEquals(listOf<NavKey>(PostListKey, thread), stack)
    }

    @Test
    fun `portrait wide tablets stay single-pane regardless of pad layout mode`() {
        val wide = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2)

        assertEquals(1, resolvePaneDirective(wide, isLandscape = false, PadLayoutMode.SPLIT).maxHorizontalPartitions)
        assertEquals(1, resolvePaneDirective(wide, isLandscape = false, PadLayoutMode.SINGLE).maxHorizontalPartitions)
        assertEquals(2, resolvePaneDirective(wide, isLandscape = true, PadLayoutMode.SPLIT).maxHorizontalPartitions)
        assertEquals(1, resolvePaneDirective(wide, isLandscape = true, PadLayoutMode.SINGLE).maxHorizontalPartitions)
    }

    @Test
    fun `single-page mode preserves hinge exclusion bounds and avoids the physical gap`() {
        val hinge = listOf(Rect(left = 540f, top = 0f, right = 560f, bottom = 1000f))
        val hingedWide = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2, excludedBounds = hinge)

        assertEquals(2, resolvePaneDirective(hingedWide, isLandscape = false, PadLayoutMode.SPLIT).maxHorizontalPartitions)
        val hingedSingle = resolvePaneDirective(hingedWide, isLandscape = true, PadLayoutMode.SINGLE)
        assertEquals(1, hingedSingle.maxHorizontalPartitions)
        assertEquals(hinge, hingedSingle.excludedBounds)

        // Centered vertical hinge splits 1100px into [0..540) and [560..1100); single pane takes [0..540).
        assertEquals(
            IntRect(0, 0, 540, 1000),
            singlePanePartitionBounds(1100, 1000, listOf(IntRect(540, 0, 560, 1000))),
        )
        // Hinge flush with the leading edge shifts the single pane to the trailing screen.
        assertEquals(
            IntRect(20, 0, 560, 1000),
            singlePanePartitionBounds(560, 1000, listOf(IntRect(0, 0, 20, 1000))),
        )
        // A hinge outside the container leaves the container untouched.
        assertEquals(
            IntRect(0, 0, 540, 1000),
            singlePanePartitionBounds(540, 1000, listOf(IntRect(540, 0, 560, 1000))),
        )
    }

    @Test
    fun `a conversation name update does not reset the selected conversation`() {
        val open = MessageThreadKey(7, "old name")
        val stack = mutableListOf<NavKey>(NotificationsKey, open)
        stack.openFromList(NotificationsKey, MessageThreadKey(7, "new name"), expanded = true)
        assertTrue(stack.last() === open)
    }
}
