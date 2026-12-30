package io.github.nodyssey.data.settings

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CommentRewardsPersistenceTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `upgraded settings show rewards and a saved opt out survives reopening the file`() = runTest {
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

        open { setHideUserSignatures(true) }
        open {
            assertTrue(settings.first().showCommentRewards)
            assertFalse(settings.first().keepCommentRewardsAfterLimit)
            setKeepCommentRewardsAfterLimit(true)
            setShowCommentRewards(false)
        }
        open {
            assertFalse(settings.first().showCommentRewards)
            assertTrue(settings.first().keepCommentRewardsAfterLimit)
            assertTrue(settings.first().hideUserSignatures)
            setShowCommentRewards(true)
        }
        open {
            assertTrue(settings.first().showCommentRewards)
            assertTrue(settings.first().keepCommentRewardsAfterLimit)
        }
    }
}
