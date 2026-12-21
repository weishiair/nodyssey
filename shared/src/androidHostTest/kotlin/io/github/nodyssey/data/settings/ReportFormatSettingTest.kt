package io.github.nodyssey.data.settings

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ReportFormatSettingTest {
    private val directory = Files.createTempDirectory("nodyssey-settings").toFile().apply { deleteOnExit() }

    @Test
    fun `a value this build does not know falls back to the default`() = runTest {
        val store = preferences(backgroundScope)
        store.edit { it[KEY_REPORT_FORMAT] = "TERMINAL" }
        assertEquals(ReportFormat.SOURCE, SettingsRepository(store).settings.first().reportFormat)
    }

    @Test
    fun `terminal colours survive reopening independently of the app theme and report format`() = runTest {
        val firstJob = Job()
        val repository = SettingsRepository(preferences(CoroutineScope(coroutineContext + firstJob)))
        repository.setThemeMode(ThemeMode.LIGHT)
        repository.setReportFormat(ReportFormat.ADAPTED)
        repository.setReportTheme(ReportTheme.DARK)
        firstJob.cancelAndJoin()

        val settings = SettingsRepository(preferences(backgroundScope)).settings.first()
        assertEquals(ReportTheme.DARK, settings.reportTheme)
        assertEquals(ThemeMode.LIGHT, settings.themeMode)
        assertEquals(ReportFormat.ADAPTED, settings.reportFormat)
    }

    @Test
    fun `an unknown terminal palette follows the app theme`() = runTest {
        val store = preferences(backgroundScope)
        store.edit { it[KEY_REPORT_THEME] = "UNKNOWN" }
        assertEquals(ReportTheme.FOLLOW_APP, SettingsRepository(store).settings.first().reportTheme)
    }

    private fun preferences(scope: CoroutineScope) = PreferenceDataStoreFactory.create(
        storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { File(directory, "settings.preferences_pb").toOkioPath() },
        scope = scope,
    )

    private companion object {
        val KEY_REPORT_FORMAT = stringPreferencesKey("report_format")
        val KEY_REPORT_THEME = stringPreferencesKey("report_theme")
    }
}
