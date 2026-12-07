package io.github.nodyssey.data.dns

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import okio.IOException

/**
 * 安全检查时用内置网页代为加载, and 网页兼容模式 under it — both off until the reader turns them on.
 *
 * [recovery] lets `ChallengeRecoveringTransport` hand a read the site's check refused to an unseen
 * web view, where the site's own scripts and worker answer it; it is the reader's choice because it
 * is automation the site did not ask for, and the account is theirs. [webFirst] sends every read
 * that way first, and means nothing while [recovery] is off.
 */
interface WebAssistSettings {
    val recovery: Flow<Boolean>
    val webFirst: Flow<Boolean>

    suspend fun setRecovery(enabled: Boolean)

    suspend fun setWebFirst(enabled: Boolean)
}

class DataStoreWebAssistSettings(
    private val dataStore: DataStore<Preferences>,
) : WebAssistSettings {
    private val preferences = dataStore.data
        .catch { throwable -> if (throwable is IOException) emit(emptyPreferences()) else throw throwable }

    override val recovery: Flow<Boolean> = preferences.map { it[RECOVERY] == true }

    override val webFirst: Flow<Boolean> = preferences.map { it[WEB_FIRST] == true }

    override suspend fun setRecovery(enabled: Boolean) {
        dataStore.edit { it[RECOVERY] = enabled }
    }

    override suspend fun setWebFirst(enabled: Boolean) {
        dataStore.edit { it[WEB_FIRST] = enabled }
    }

    private companion object {
        val RECOVERY = booleanPreferencesKey("web_recovery")
        val WEB_FIRST = booleanPreferencesKey("web_compat")
    }
}
