package io.github.nodyssey.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.local.PostEntity
import io.github.nodyssey.data.local.ReadMarkEntity
import io.github.nodyssey.data.local.UserNoteEntity
import io.github.plaza.core.AppClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UserNoteStoreTest {
    private lateinit var database: NodeSeekDatabase
    private var now = 1_000L
    private val clock = AppClock { now }
    private lateinit var store: UserNoteStore

    @Before
    fun setUp() {
        database =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NodeSeekDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        store = UserNoteStore(database.userNoteDao(), clock)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `deleting a group keeps member notes and moves them to ungrouped`() =
        runTest {
            val saved = store.createGroup("拼车", UserNoteGroupTone.PRIMARY) as UserNoteGroupWriteResult.Saved
            store.saveNote(uid = 41892, note = "东京软银车主", userName = "v2car_host", groupId = saved.group.id)

            store.deleteGroup(saved.group.id)

            assertEquals(emptyList<UserNoteGroup>(), store.groups.first())
            val entry = store.entries.first().single()
            assertEquals("东京软银车主", entry.note)
            assertEquals("v2car_host", entry.userName)
            assertNull(entry.groupId)
        }

    @Test
    fun `group creation rejects blank names and case-insensitive duplicates`() =
        runTest {
            assertEquals(UserNoteGroupWriteResult.BlankName, store.createGroup("   ", UserNoteGroupTone.NEUTRAL))
            val first = store.createGroup("Trade", UserNoteGroupTone.SUCCESS)
            assertTrue(first is UserNoteGroupWriteResult.Saved)
            assertEquals(UserNoteGroupWriteResult.DuplicateName, store.createGroup("  trade ", UserNoteGroupTone.ERROR))
        }

    @Test
    fun `saving a note without a username preserves any previously cached username`() =
        runTest {
            store.saveNote(uid = 8831, note = "靠谱卖家", userName = "cloud_trader", groupId = null)
            now = 2_000L
            store.saveNote(uid = 8831, note = "出过两台 DMIT", userName = null, groupId = null)

            val entry = store.entries.first().single()
            assertEquals("cloud_trader", entry.userName)
            assertEquals("出过两台 DMIT", entry.note)
        }

    @Test
    fun `backfill recovers cached usernames from local tables before calling remote lookup`() =
        runTest {
            database.userNoteDao().upsertAll(
                listOf(
                    UserNoteEntity(uid = 10, note = "from posts", updatedAtMillis = 100L),
                    UserNoteEntity(uid = 20, note = "from read marks", updatedAtMillis = 200L),
                    UserNoteEntity(uid = 30, note = "from remote", updatedAtMillis = 300L),
                ),
            )
            database.feedDao().upsertPosts(
                listOf(
                    PostEntity(
                        postId = 1,
                        title = "t",
                        authorName = "post_author",
                        authorUid = 10,
                        avatarUrl = null,
                        categoryTitle = null,
                        categorySlug = null,
                        viewCount = null,
                        commentCount = null,
                        lastActiveText = null,
                        lastActiveTitle = null,
                        isPinned = false,
                        isLocked = false,
                        lockLevel = null,
                        cachedAtMillis = 100L,
                    ),
                ),
            )
            database.readMarkDao().upsert(
                ReadMarkEntity(
                    postId = 2,
                    lastReadAtMillis = 100L,
                    lastSeenCommentCount = 1,
                    title = "t2",
                    authorName = "history_author",
                    authorUid = 20,
                    categoryTitle = null,
                    commentCount = 1,
                ),
            )

            val remoteLookups = mutableListOf<Long>()
            store.backfillMissingUserNames { uid ->
                remoteLookups += uid
                "remote_$uid"
            }

            assertEquals(listOf(30L), remoteLookups)
            val byUid = store.entries.first().associateBy(UserNoteEntry::uid)
            assertEquals("post_author", byUid.getValue(10L).userName)
            assertEquals("history_author", byUid.getValue(20L).userName)
            assertEquals("remote_30", byUid.getValue(30L).userName)
        }

    @Test
    fun `export and import backup round-trips and merges without duplicating groups`() =
        runTest {
            val car = (store.createGroup("拼车", UserNoteGroupTone.PRIMARY) as UserNoteGroupWriteResult.Saved).group
            val avoid = (store.createGroup("避雷", UserNoteGroupTone.ERROR) as UserNoteGroupWriteResult.Saved).group
            store.saveNote(uid = 100, note = "日本软银车主", userName = "car_host", groupId = car.id)
            store.saveNote(uid = 200, note = "鸽子", userName = "dove", groupId = avoid.id)
            store.saveNote(uid = 300, note = "未分组熟人", userName = "plain", groupId = null)

            val json = store.exportBackup("nodeseek")

            // Import into a fresh store that already has one matching group and one unrelated note.
            val targetDb =
                Room
                    .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NodeSeekDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val target = UserNoteStore(targetDb.userNoteDao(), clock)
                target.createGroup("拼车", UserNoteGroupTone.SUCCESS)
                target.saveNote(uid = 999, note = "原有备注", userName = "existing", groupId = null)

                val result = target.importBackup(json, expectedSiteSlug = "nodeseek")
                assertEquals(
                    UserNoteBackupImportOutcome.Imported(UserNoteImportResult(importedNotes = 3, importedGroups = 1)),
                    result,
                )

                val groups = target.groups.first()
                assertEquals(listOf("拼车", "避雷"), groups.map(UserNoteGroup::name))
                val groupsById = groups.associateBy(UserNoteGroup::id)
                val entriesByUid = target.entries.first().associateBy(UserNoteEntry::uid)
                assertEquals(4, entriesByUid.size)
                assertEquals("原有备注", entriesByUid.getValue(999L).note)
                assertEquals("拼车", groupsById[entriesByUid.getValue(100L).groupId]?.name)
                assertEquals("避雷", groupsById[entriesByUid.getValue(200L).groupId]?.name)
                assertNull(entriesByUid.getValue(300L).groupId)
                assertEquals(UserNoteGroupTone.ERROR, groups.first { it.name == "避雷" }.tone)

                // Invalid JSON and backups missing a site tag are rejected cleanly without touching stored data.
                assertEquals(
                    UserNoteBackupImportOutcome.InvalidBackup,
                    target.importBackup("""{"not_a_backup":true}""", expectedSiteSlug = "nodeseek"),
                )
                assertEquals(
                    UserNoteBackupImportOutcome.InvalidBackup,
                    target.importBackup(
                        """{"nodyssey_user_notes":1,"notes":[{"uid":100,"note":"missing site"}]}""",
                        expectedSiteSlug = "nodeseek",
                    ),
                )
                assertEquals(4, target.entries.first().size)
            } finally {
                targetDb.close()
            }
        }

    @Test
    fun `cross-site backup is rejected without overwriting existing notes or groups`() =
        runTest {
            val car = (store.createGroup("拼车", UserNoteGroupTone.PRIMARY) as UserNoteGroupWriteResult.Saved).group
            store.saveNote(uid = 100, note = "NodeSeek 车主", userName = "ns_host", groupId = car.id)
            val nodeSeekBackup = store.exportBackup("nodeseek")

            val deepFloodDb =
                Room
                    .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NodeSeekDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val deepFlood = UserNoteStore(deepFloodDb.userNoteDao(), clock)
                val dfGroup = (deepFlood.createGroup("DeepFlood 好友", UserNoteGroupTone.SUCCESS) as UserNoteGroupWriteResult.Saved).group
                deepFlood.saveNote(uid = 100, note = "DeepFlood 原备注", userName = "df_user", groupId = dfGroup.id)

                val outcome = deepFlood.importBackup(nodeSeekBackup, expectedSiteSlug = "deepflood")
                assertEquals(UserNoteBackupImportOutcome.SiteMismatch("nodeseek"), outcome)

                assertEquals(listOf("DeepFlood 好友"), deepFlood.groups.first().map(UserNoteGroup::name))
                val existing = deepFlood.entries.first().single()
                assertEquals(100L, existing.uid)
                assertEquals("DeepFlood 原备注", existing.note)
                assertEquals("df_user", existing.userName)
                assertEquals(dfGroup.id, existing.groupId)
            } finally {
                deepFloodDb.close()
            }
        }

    @Test
    fun `concurrent group creations with the same name succeed only once`() =
        runTest {
            val names = listOf("Trade", " trade ", "TRADE", "trade", "  Trade", "TrAdE ")
            val outcomes =
                names.map { candidate ->
                    async(Dispatchers.Default) {
                        store.createGroup(candidate, UserNoteGroupTone.PRIMARY)
                    }
                }.awaitAll()

            assertEquals(1, outcomes.count { it is UserNoteGroupWriteResult.Saved })
            assertEquals(names.size - 1, outcomes.count { it == UserNoteGroupWriteResult.DuplicateName })
            assertEquals(1, store.groups.first().size)
        }

    @Test
    fun `backup import failure midway rolls back newly created groups and partial notes`() =
        runTest {
            val car = (store.createGroup("拼车", UserNoteGroupTone.PRIMARY) as UserNoteGroupWriteResult.Saved).group
            val avoid = (store.createGroup("避雷", UserNoteGroupTone.ERROR) as UserNoteGroupWriteResult.Saved).group
            store.saveNote(uid = 100, note = "日本软银车主", userName = "car_host", groupId = car.id)
            store.saveNote(uid = 200, note = "鸽子", userName = "dove", groupId = avoid.id)
            val backupJson = store.exportBackup("nodeseek")

            val targetDb =
                Room
                    .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), NodeSeekDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            try {
                val target = UserNoteStore(targetDb.userNoteDao(), clock)
                val existingGroup =
                    (target.createGroup("原有分组", UserNoteGroupTone.SUCCESS) as UserNoteGroupWriteResult.Saved).group
                target.saveNote(uid = 999, note = "原有备注", userName = "existing", groupId = existingGroup.id)

                // Fail while writing the second note — after both new groups and the first note have been inserted.
                targetDb.openHelper.writableDatabase.execSQL(
                    """
                    CREATE TRIGGER fail_note_import_midway
                    BEFORE INSERT ON user_notes
                    WHEN NEW.uid = 200
                    BEGIN
                        SELECT RAISE(ABORT, 'injected note write failure');
                    END
                    """.trimIndent(),
                )

                val error =
                    runCatching { target.importBackup(backupJson, expectedSiteSlug = "nodeseek") }.exceptionOrNull()
                assertTrue(
                    "Expected injected SQLite failure during note write, got: $error",
                    error?.message?.contains("injected note write failure") == true,
                )

                // Removing @Transaction on importBackupAtomically would leave "拼车" and "避雷" orphaned here.
                assertEquals(listOf("原有分组"), target.groups.first().map(UserNoteGroup::name))
                val remaining = target.entries.first().single()
                assertEquals(999L, remaining.uid)
                assertEquals("原有备注", remaining.note)
                assertEquals(existingGroup.id, remaining.groupId)

                // Store remains healthy and unlocked after the rolled-back import.
                targetDb.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_note_import_midway")
                val retried = target.importBackup(backupJson, expectedSiteSlug = "nodeseek")
                assertEquals(
                    UserNoteBackupImportOutcome.Imported(UserNoteImportResult(importedNotes = 2, importedGroups = 2)),
                    retried,
                )
            } finally {
                targetDb.close()
            }
        }
}
