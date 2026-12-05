package io.github.nodyssey.data.settings

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.data.testPreferenceStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayDensitySettingsTest {
    @Test
    fun `fresh installs default to standard and unknown stored values fall back to standard`() = runTest {
        val store = testPreferenceStore(backgroundScope)
        val settings = SettingsRepository(store)
        assertEquals(DisplayDensity.STANDARD, settings.settings.first().displayDensity)

        settings.setDisplayDensity(DisplayDensity.COMPACT)
        assertEquals(DisplayDensity.COMPACT, SettingsRepository(store).settings.first().displayDensity)

        store.edit { it[stringPreferencesKey("display_density")] = "UNKNOWN" }
        assertEquals(DisplayDensity.STANDARD, SettingsRepository(store).settings.first().displayDensity)
    }
}
