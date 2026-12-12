package io.github.nodyssey.data.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.github.nodyssey.data.testPreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageNetworkPreferenceTest {
    @Test
    fun `first image request uses the saved restriction and the next sees changes between requests`() = runTest {
        val store = testPreferenceStore(backgroundScope)
        store.edit { it[booleanPreferencesKey("images_on_wifi_only")] = true }
        val repository = SettingsRepository(store)
        val policy = repository.imagesOnWifiOnly
        assertTrue(policy.first())

        repository.setNotificationsWifiOnly(true)
        repository.setImagesOnWifiOnly(false)

        assertFalse(policy.first())
    }
}
