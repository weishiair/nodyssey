package io.github.nodyssey.data.settings

import io.github.nodyssey.data.testPreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyActionsSpreadSettingsTest {
    @Test
    fun `fresh installs default to right-aligned reply actions and persist toggling`() = runTest {
        val store = testPreferenceStore(backgroundScope)
        val settings = SettingsRepository(store)
        assertFalse(settings.settings.first().replyActionsSpread)

        settings.setReplyActionsSpread(true)
        assertTrue(SettingsRepository(store).settings.first().replyActionsSpread)

        settings.setReplyActionsSpread(false)
        assertFalse(SettingsRepository(store).settings.first().replyActionsSpread)
    }
}
