package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.nodyssey.data.security.SecretCipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
enum class ProbeAuthMode {
    PUBLIC,
    SESSION,
    API_KEY,
}

/** Transient authentication input submitted from the panel editor; never persisted. */
sealed interface ProbeAuthInput {
    /** Anonymous public access; clears any previously stored credential for the panel. */
    data object Public : ProbeAuthInput

    /** Keep the panel's existing stored credential when the origin and panel kind stay unchanged. */
    data object KeepExisting : ProbeAuthInput

    /** Sign in once to obtain a `session_token` cookie; raw passwords are never stored. */
    data class Password(
        val username: String,
        val password: String,
        val twoFactorCode: String = "",
    ) : ProbeAuthInput

    /** Authenticate with a Lite site API key (`Authorization: Bearer <token>`). */
    data class ApiKey(val token: String) : ProbeAuthInput
}

/**
 * Per-panel secret bound to a single [origin] so changing a panel's address can never forward a
 * stored cookie or API key to a different host.
 */
@Serializable
data class ProbeCredential(
    val mode: ProbeAuthMode,
    val secret: String,
    val origin: String,
    val lastTouchedAt: Long = 0L,
)

/**
 * Identifies one committed revision of a panel's credential and private snapshot so an in-flight
 * edit can stage its next revision without overwriting or exposing data under the old config.
 */
data class ProbeAuthSlot(
    val panelId: String,
    val revision: Long,
)

/**
 * Authenticated node snapshot bound to the exact panel configuration ([origin], [kind], [authMode])
 * that fetched it, stored in the non-backed-up credential store alongside [ProbeCredential].
 */
@Serializable
data class StoredProbeSnapshot(
    val origin: String,
    val kind: ProbeKind,
    val authMode: ProbeAuthMode,
    val snapshot: ProbeSnapshot,
)

interface ProbeCredentialStore {
    val snapshots: Flow<Map<ProbeAuthSlot, StoredProbeSnapshot>>

    suspend fun read(panelId: String, revision: Long): ProbeCredential?

    suspend fun save(
        panelId: String,
        revision: Long,
        credential: ProbeCredential,
        snapshot: StoredProbeSnapshot? = null,
    )

    suspend fun saveSnapshot(
        panelId: String,
        revision: Long,
        snapshot: StoredProbeSnapshot,
        credential: ProbeCredential? = null,
    )

    suspend fun removeSlot(panelId: String, revision: Long)

    suspend fun pruneOtherSlots(panelId: String, keepRevision: Long)

    suspend fun removeAll(panelId: String)
}

class DataStoreProbeCredentialStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: SecretCipher,
) : ProbeCredentialStore {
    override val snapshots: Flow<Map<ProbeAuthSlot, StoredProbeSnapshot>> = dataStore.data
        .map { preferences ->
            buildMap {
                preferences.asMap().forEach { (key, value) ->
                    val slot = parseSnapshotSlot(key.name) ?: return@forEach
                    val raw = value as? String ?: return@forEach
                    decodeSnapshot(raw)?.let { put(slot, it) }
                }
            }
        }
        .distinctUntilChanged()

    override suspend fun read(panelId: String, revision: Long): ProbeCredential? = try {
        val raw = dataStore.data.first()[credentialKey(panelId, revision)] ?: return null
        decodeCredential(raw)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    override suspend fun save(
        panelId: String,
        revision: Long,
        credential: ProbeCredential,
        snapshot: StoredProbeSnapshot?,
    ): Unit = storage {
        val encodedCredential = storageJson.encodeToString(credential)
        val encryptedCredential = encryptVerified(encodedCredential)
        val encodedSnapshot = snapshot?.let { storageJson.encodeToString(it) }
        val encryptedSnapshot = encodedSnapshot?.let(::encryptVerified)
        val credKey = credentialKey(panelId, revision)
        val snapKey = snapshotKey(panelId, revision)
        dataStore.edit { prefs ->
            prefs[credKey] = encryptedCredential
            if (encryptedSnapshot != null) {
                prefs[snapKey] = encryptedSnapshot
            }
        }
        val persisted = dataStore.data.first()
        if (persisted[credKey]?.let(cipher::decrypt) != encodedCredential) {
            throw ProbeException(ProbeError.STORAGE)
        }
        if (encodedSnapshot != null && persisted[snapKey]?.let(cipher::decrypt) != encodedSnapshot) {
            throw ProbeException(ProbeError.STORAGE)
        }
    }

    override suspend fun saveSnapshot(
        panelId: String,
        revision: Long,
        snapshot: StoredProbeSnapshot,
        credential: ProbeCredential?,
    ): Unit = storage {
        val encodedSnapshot = storageJson.encodeToString(snapshot)
        val encryptedSnapshot = encryptVerified(encodedSnapshot)
        val encodedCredential = credential?.let { storageJson.encodeToString(it) }
        val encryptedCredential = encodedCredential?.let(::encryptVerified)
        val credKey = credentialKey(panelId, revision)
        val snapKey = snapshotKey(panelId, revision)
        dataStore.edit { prefs ->
            prefs[snapKey] = encryptedSnapshot
            if (encryptedCredential != null) {
                prefs[credKey] = encryptedCredential
            }
        }
        val persisted = dataStore.data.first()
        if (persisted[snapKey]?.let(cipher::decrypt) != encodedSnapshot) {
            throw ProbeException(ProbeError.STORAGE)
        }
        if (encodedCredential != null && persisted[credKey]?.let(cipher::decrypt) != encodedCredential) {
            throw ProbeException(ProbeError.STORAGE)
        }
    }

    override suspend fun removeSlot(panelId: String, revision: Long): Unit = storage {
        dataStore.edit { prefs ->
            prefs.remove(credentialKey(panelId, revision))
            prefs.remove(snapshotKey(panelId, revision))
        }
    }

    override suspend fun pruneOtherSlots(panelId: String, keepRevision: Long): Unit = storage {
        val keepCredName = credentialKey(panelId, keepRevision).name
        val keepSnapName = snapshotKey(panelId, keepRevision).name
        dataStore.edit { prefs ->
            val staleKeys = prefs.asMap().keys.filter { key ->
                val name = key.name
                val belongsToPanel = belongsToPanel(name, panelId)
                belongsToPanel && name != keepCredName && name != keepSnapName
            }
            staleKeys.forEach { prefs.remove(it) }
        }
    }

    override suspend fun removeAll(panelId: String): Unit = storage {
        dataStore.edit { prefs ->
            val matchingKeys = prefs.asMap().keys.filter { belongsToPanel(it.name, panelId) }
            matchingKeys.forEach { prefs.remove(it) }
        }
    }

    private fun decodeCredential(raw: String): ProbeCredential? = try {
        val decrypted = cipher.decrypt(raw)
        if (decrypted.isBlank()) null else storageJson.decodeFromString<ProbeCredential>(decrypted)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SerializationException) {
        null
    } catch (_: Exception) {
        null
    }

    private fun decodeSnapshot(raw: String): StoredProbeSnapshot? = try {
        val decrypted = cipher.decrypt(raw)
        if (decrypted.isBlank()) null else storageJson.decodeFromString<StoredProbeSnapshot>(decrypted)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SerializationException) {
        null
    } catch (_: Exception) {
        null
    }

    private fun encryptVerified(encoded: String): String {
        val encrypted = cipher.encrypt(encoded) ?: throw ProbeException(ProbeError.STORAGE)
        if (encrypted.isBlank() || cipher.decrypt(encrypted) != encoded) {
            throw ProbeException(ProbeError.STORAGE)
        }
        return encrypted
    }

    private suspend fun <T> storage(block: suspend () -> T): T = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: ProbeException) {
        throw failure
    } catch (_: Exception) {
        throw ProbeException(ProbeError.STORAGE)
    }

    private companion object {
        const val KEY_PREFIX = "cred-"
        const val SNAPSHOT_KEY_PREFIX = "snap-"
        const val SLOT_SEPARATOR = ':'
        val storageJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun credentialKey(panelId: String, revision: Long) =
            stringPreferencesKey("$KEY_PREFIX$panelId$SLOT_SEPARATOR$revision")

        fun snapshotKey(panelId: String, revision: Long) =
            stringPreferencesKey("$SNAPSHOT_KEY_PREFIX$panelId$SLOT_SEPARATOR$revision")

        fun parseSnapshotSlot(keyName: String): ProbeAuthSlot? {
            if (!keyName.startsWith(SNAPSHOT_KEY_PREFIX)) return null
            val rest = keyName.removePrefix(SNAPSHOT_KEY_PREFIX)
            val separatorIndex = rest.lastIndexOf(SLOT_SEPARATOR)
            if (separatorIndex <= 0 || separatorIndex == rest.lastIndex) return null
            val panelId = rest.substring(0, separatorIndex)
            val revision = rest.substring(separatorIndex + 1).toLongOrNull() ?: return null
            return ProbeAuthSlot(panelId, revision)
        }

        fun belongsToPanel(keyName: String, panelId: String): Boolean {
            val credPrefix = "$KEY_PREFIX$panelId$SLOT_SEPARATOR"
            val snapPrefix = "$SNAPSHOT_KEY_PREFIX$panelId$SLOT_SEPARATOR"
            return keyName.startsWith(credPrefix) ||
                keyName.startsWith(snapPrefix) ||
                keyName == "$KEY_PREFIX$panelId" ||
                keyName == "$SNAPSHOT_KEY_PREFIX$panelId"
        }
    }
}

class InMemoryProbeCredentialStore : ProbeCredentialStore {
    private val mutex = Mutex()
    private val entries = mutableMapOf<ProbeAuthSlot, ProbeCredential>()
    private val storedSnapshots = MutableStateFlow<Map<ProbeAuthSlot, StoredProbeSnapshot>>(emptyMap())

    override val snapshots: Flow<Map<ProbeAuthSlot, StoredProbeSnapshot>> = storedSnapshots.asStateFlow()

    override suspend fun read(panelId: String, revision: Long): ProbeCredential? = mutex.withLock {
        entries[ProbeAuthSlot(panelId, revision)]
    }

    override suspend fun save(
        panelId: String,
        revision: Long,
        credential: ProbeCredential,
        snapshot: StoredProbeSnapshot?,
    ) {
        val slot = ProbeAuthSlot(panelId, revision)
        mutex.withLock {
            entries[slot] = credential
            if (snapshot != null) {
                storedSnapshots.value = storedSnapshots.value + (slot to snapshot)
            }
        }
    }

    override suspend fun saveSnapshot(
        panelId: String,
        revision: Long,
        snapshot: StoredProbeSnapshot,
        credential: ProbeCredential?,
    ) {
        val slot = ProbeAuthSlot(panelId, revision)
        mutex.withLock {
            storedSnapshots.value = storedSnapshots.value + (slot to snapshot)
            if (credential != null) {
                entries[slot] = credential
            }
        }
    }

    override suspend fun removeSlot(panelId: String, revision: Long) {
        val slot = ProbeAuthSlot(panelId, revision)
        mutex.withLock {
            entries.remove(slot)
            storedSnapshots.value = storedSnapshots.value - slot
        }
    }

    override suspend fun pruneOtherSlots(panelId: String, keepRevision: Long) {
        mutex.withLock {
            entries.keys.removeAll { it.panelId == panelId && it.revision != keepRevision }
            storedSnapshots.value = storedSnapshots.value.filterKeys {
                it.panelId != panelId || it.revision == keepRevision
            }
        }
    }

    override suspend fun removeAll(panelId: String) {
        mutex.withLock {
            entries.keys.removeAll { it.panelId == panelId }
            storedSnapshots.value = storedSnapshots.value.filterKeys { it.panelId != panelId }
        }
    }
}
