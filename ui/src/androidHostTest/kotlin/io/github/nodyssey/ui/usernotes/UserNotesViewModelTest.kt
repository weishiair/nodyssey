package io.github.nodyssey.ui.usernotes

import io.github.nodyssey.core.Site
import io.github.nodyssey.data.MutableClock
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.data.UserProfile
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.testSettingsRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class UserNotesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var database: NodeSeekDatabase

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        database = inMemoryDatabase(dispatcher)
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `changing or clearing add-user query clears previous results and drops in-flight responses`() =
        runTest(dispatcher) {
            val aliceGate = CompletableDeferred<List<UserSearchResult>>()
            val bobGate = CompletableDeferred<List<UserSearchResult>>()
            val search =
                GatedSearchRepository(
                    mapOf(
                        "alice" to aliceGate,
                        "bob" to bobGate,
                    ),
                )
            val store = UserNoteStore(database.userNoteDao(), MutableClock())
            val viewModel =
                UserNotesViewModel(
                    store = store,
                    settings = testSettingsRepository(backgroundScope),
                    search = search,
                    profiles = StubProfileRepository,
                    site = Site.NODESEEK,
                )
            advanceUntilIdle()

            // Completed search for A shows A's results.
            viewModel.updateAddQuery("alice")
            viewModel.searchUsers()
            runCurrent()
            assertTrue(viewModel.uiState.value.isSearchingUsers)

            aliceGate.complete(listOf(sampleUser(uid = 10, name = "alice")))
            advanceUntilIdle()
            assertEquals(listOf(10L), viewModel.uiState.value.searchResults.map(UserSearchResult::uid))
            assertTrue(viewModel.uiState.value.hasSearchedUsers)

            // Changing query from A to B immediately clears A's results so stale entries cannot be tapped.
            viewModel.updateAddQuery("bob")
            assertEquals(emptyList<UserSearchResult>(), viewModel.uiState.value.searchResults)
            assertFalse(viewModel.uiState.value.hasSearchedUsers)
            assertNull(viewModel.uiState.value.searchError)

            // Starting a search for B and then clearing the input drops B's delayed response.
            viewModel.searchUsers()
            runCurrent()
            assertTrue(viewModel.uiState.value.isSearchingUsers)

            viewModel.updateAddQuery("")
            assertFalse(viewModel.uiState.value.isSearchingUsers)
            assertEquals(emptyList<UserSearchResult>(), viewModel.uiState.value.searchResults)

            bobGate.complete(listOf(sampleUser(uid = 20, name = "bob")))
            advanceUntilIdle()
            assertEquals(emptyList<UserSearchResult>(), viewModel.uiState.value.searchResults)
            assertFalse(viewModel.uiState.value.hasSearchedUsers)
            assertFalse(viewModel.uiState.value.isSearchingUsers)
        }

    @Test
    fun `importing a backup from another site surfaces SiteMismatch without mutating local notes`() =
        runTest(dispatcher) {
            val store = UserNoteStore(database.userNoteDao(), MutableClock())
            store.saveNote(uid = 100, note = "DeepFlood 好友", userName = "df_user", groupId = null)
            val nodeSeekBackup =
                """{"nodyssey_user_notes":1,"site":"nodeseek","exportedAtMillis":1000,"groups":[],"notes":[{"uid":100,"userName":"ns_user","note":"NodeSeek 车主"}]}"""

            val viewModel =
                UserNotesViewModel(
                    store = store,
                    settings = testSettingsRepository(backgroundScope),
                    search = GatedSearchRepository(emptyMap()),
                    profiles = StubProfileRepository,
                    site = Site.DEEPFLOOD,
                )
            advanceUntilIdle()

            viewModel.importBackupJson(nodeSeekBackup)
            advanceUntilIdle()

            assertEquals(
                UserNoteImportOutcome.SiteMismatch(Site.NODESEEK.displayName),
                viewModel.uiState.value.importOutcome,
            )
            assertEquals("DeepFlood 好友", store.entries.first().single().note)
        }

    private fun sampleUser(
        uid: Long,
        name: String,
    ) = UserSearchResult(
        uid = uid,
        name = name,
        avatarUrl = null,
        level = 3,
        bio = null,
        joinedText = null,
        topicCount = null,
        commentCount = null,
    )
}

private class GatedSearchRepository(
    private val gates: Map<String, CompletableDeferred<List<UserSearchResult>>>,
) : SearchRepository {
    override suspend fun searchUsers(query: String): List<UserSearchResult> =
        gates[query]?.await() ?: emptyList()

    override suspend fun resolveMemberUid(name: String): Long? = null
}

private object StubProfileRepository : ProfileRepository {
    override val selfUid = MutableStateFlow<Long?>(1L)

    override suspend fun profile(refresh: Boolean): UserProfile =
        UserProfile(uid = 1L, name = "viewer", avatarUrl = "", rank = 3)

    override suspend fun profile(uid: Long): UserProfile =
        UserProfile(uid = uid, name = "user_$uid", avatarUrl = "", rank = 1)
}
