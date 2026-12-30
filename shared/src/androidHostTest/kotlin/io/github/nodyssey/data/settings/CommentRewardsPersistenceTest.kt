package io.github.nodyssey.data.settings

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.data.testPreferenceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CommentRewardsPersistenceTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `the old switch survives upgrades until a valid mode is saved`() = runTest {
        val store = testPreferenceStore(backgroundScope)
        val repository = SettingsRepository(store)
        val legacy = booleanPreferencesKey("show_comment_rewards")
        val mode = stringPreferencesKey("comment_rewards_display_mode")

        store.edit { it[legacy] = true }
        assertEquals(CommentRewardsDisplayMode.PILL, repository.settings.first().commentRewardsDisplayMode)
        store.edit { it[legacy] = false }
        assertEquals(CommentRewardsDisplayMode.OFF, repository.settings.first().commentRewardsDisplayMode)
        store.edit { it[mode] = "UNKNOWN" }
        assertEquals(CommentRewardsDisplayMode.OFF, repository.settings.first().commentRewardsDisplayMode)
        repository.setCommentRewardsDisplayMode(CommentRewardsDisplayMode.PILL)
        assertEquals("PILL", store.data.first()[mode])
        assertEquals(CommentRewardsDisplayMode.PILL, SettingsRepository(store).settings.first().commentRewardsDisplayMode)
        store.edit {
            it.remove(legacy)
            it[mode] = "UNKNOWN"
        }
        assertEquals(CommentRewardsDisplayMode.AFTER_REPLY, repository.settings.first().commentRewardsDisplayMode)
    }

    @Test
    fun `changing mode keeps the limit preference across restarts`() = runTest {
        val file = folder.root.resolve("user.preferences_pb").toOkioPath()
        suspend fun open(block: suspend SettingsRepository.() -> Unit) {
            val job = Job()
            val store = PreferenceDataStoreFactory.create(
                storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file },
                scope = CoroutineScope(coroutineContext + job),
            )
            try {
                SettingsRepository(store).block()
            } finally {
                job.cancelAndJoin()
            }
        }

        open {
            assertEquals(CommentRewardsDisplayMode.AFTER_REPLY, settings.first().commentRewardsDisplayMode)
            setCommentRewardsDisplayMode(CommentRewardsDisplayMode.PILL)
        }
        open {
            assertEquals(CommentRewardsDisplayMode.PILL, settings.first().commentRewardsDisplayMode)
            assertFalse(settings.first().keepCommentRewardsAfterLimit)
            setKeepCommentRewardsAfterLimit(true)
            setHideUserSignatures(true)
            setCommentRewardsDisplayMode(CommentRewardsDisplayMode.AFTER_REPLY)
        }
        open {
            assertEquals(CommentRewardsDisplayMode.AFTER_REPLY, settings.first().commentRewardsDisplayMode)
            assertTrue(settings.first().keepCommentRewardsAfterLimit)
            assertTrue(settings.first().hideUserSignatures)
            setCommentRewardsDisplayMode(CommentRewardsDisplayMode.OFF)
        }
        open {
            assertEquals(CommentRewardsDisplayMode.OFF, settings.first().commentRewardsDisplayMode)
            assertTrue(settings.first().keepCommentRewardsAfterLimit)
        }
    }
}
