package io.github.nodyssey.data.settings

import io.github.nodyssey.data.testPreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedElementTransitionSettingsTest {
    @Test
    fun `shared element transitions default to enabled and can be turned off`() = runTest {
        val store = testPreferenceStore(backgroundScope)
        val settings = SettingsRepository(store)
        assertTrue(settings.settings.first().sharedElementTransition)

        settings.setSharedElementTransition(false)

        val reopened = SettingsRepository(store)
        assertFalse(reopened.settings.first().sharedElementTransition)
    }
}
