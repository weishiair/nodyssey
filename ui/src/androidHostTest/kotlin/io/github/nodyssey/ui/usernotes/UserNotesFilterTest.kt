package io.github.nodyssey.ui.usernotes

import io.github.nodyssey.data.UserNoteEntry
import io.github.nodyssey.data.UserNoteGroup
import io.github.nodyssey.data.UserNoteGroupTone
import org.junit.Assert.assertEquals
import org.junit.Test

class UserNotesFilterTest {
    private val carGroup = UserNoteGroup(id = 1L, name = "拼车合租", tone = UserNoteGroupTone.PRIMARY, sortOrder = 0, createdAtMillis = 1L)
    private val avoidGroup = UserNoteGroup(id = 2L, name = "避雷观察", tone = UserNoteGroupTone.ERROR, sortOrder = 1, createdAtMillis = 2L)
    private val groups = listOf(carGroup, avoidGroup)
    private val groupsById = groups.associateBy(UserNoteGroup::id)

    private val entries =
        listOf(
            UserNoteEntry(uid = 41892, note = "东京软银车主", userName = "v2car_host", groupId = 1L, updatedAtMillis = 30L),
            UserNoteEntry(uid = 63019, note = "出鸡鸽子慎重", userName = "dove_king", groupId = 2L, updatedAtMillis = 20L),
            UserNoteEntry(uid = 12088, note = "帮查过路由", userName = "oldbird", groupId = null, updatedAtMillis = 10L),
            UserNoteEntry(uid = 77777, note = "旧分组残余", userName = "orphan", groupId = 999L, updatedAtMillis = 5L),
        )

    @Test
    fun `search matches note text, username, group name and uid case-insensitively`() {
        assertEquals(listOf(41892L), filterUserNotes(entries, groupsById, "软银", UserNoteFilter.All).map(UserNoteEntry::uid))
        assertEquals(listOf(41892L), filterUserNotes(entries, groupsById, "V2CAR", UserNoteFilter.All).map(UserNoteEntry::uid))
        assertEquals(listOf(63019L), filterUserNotes(entries, groupsById, "避雷", UserNoteFilter.All).map(UserNoteEntry::uid))
        assertEquals(listOf(12088L), filterUserNotes(entries, groupsById, "12088", UserNoteFilter.All).map(UserNoteEntry::uid))
    }

    @Test
    fun `ungrouped filter captures both null groupId and stale missing group ids`() {
        val ungrouped = filterUserNotes(entries, groupsById, "", UserNoteFilter.Ungrouped)
        assertEquals(listOf(12088L, 77777L), ungrouped.map(UserNoteEntry::uid))
    }

    @Test
    fun `grouped sections hide empty groups during search and keep them when browsing`() {
        val browsing = buildUserNoteSections(entries.filter { it.uid == 41892L }, groups, query = "")
        assertEquals(listOf("group-1", "group-2"), browsing.map(UserNoteGroupSection::key))

        val searching = buildUserNoteSections(entries, groups, query = "软银")
        assertEquals(listOf("group-1"), searching.map(UserNoteGroupSection::key))
        assertEquals(listOf(41892L), searching.single().entries.map(UserNoteEntry::uid))
    }
}
