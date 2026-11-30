package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.WebUrl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.IOException
import kotlin.uuid.Uuid

@Serializable
enum class ProbeKind {
    KOMARI,
    MONITOR,
    CFSM,
}

@Serializable
enum class ProbeError {
    ADDRESS,
    ACCESS,
    CHALLENGE,
    UNSUPPORTED,
    NETWORK,
    STORAGE,
}

class ProbeException(val error: ProbeError) : Exception()

@Serializable
data class ProbeNode(
    val id: String,
    val name: String,
    val region: String?,
    val group: String?,
    val online: Boolean?,
    val sampledAt: Long?,
    val cpuPercent: Double?,
    val memoryUsed: Long?,
    val memoryTotal: Long?,
    val diskUsed: Long?,
    val diskTotal: Long?,
    val downloadRate: Long?,
    val uploadRate: Long?,
    val latencies: List<ProbeLatency> = emptyList(),
    val weight: Int = 0,
    val os: String? = null,
    val cpuName: String? = null,
    val cpuCores: Int? = null,
    val virtualization: String? = null,
    val arch: String? = null,
    val swapUsed: Long? = null,
    val swapTotal: Long? = null,
    val netTotalIn: Long? = null,
    val netTotalOut: Long? = null,
    val load1: Double? = null,
    val load5: Double? = null,
    val load15: Double? = null,
    val uptimeSeconds: Long? = null,
    val processCount: Int? = null,
    val connectionCount: Int? = null,
    val trafficIn: Long? = null,
    val trafficOut: Long? = null,
    val tags: List<String> = emptyList(),
    val remark: String? = null,
    val plan: ProbePlan? = null,
) {
    val memoryPercent: Double?
        get() = usagePercent(memoryUsed, memoryTotal)

    val diskPercent: Double?
        get() = usagePercent(diskUsed, diskTotal)

    val swapPercent: Double?
        get() = usagePercent(swapUsed, swapTotal)

    val loadPercent: Double?
        get() {
            val current = load1 ?: return null
            val cores = cpuCores?.takeIf { it > 0 } ?: return null
            return current / cores * 100.0
        }

    val peakUsagePercent: Double?
        get() = listOfNotNull(cpuPercent, memoryPercent, diskPercent).maxOrNull()

    private fun usagePercent(used: Long?, total: Long?): Double? {
        if (used == null || total == null || total <= 0L) return null
        return (used.toDouble() / total * 100.0).coerceAtLeast(0.0)
    }
}

@Serializable
data class ProbeLatency(val target: String, val milliseconds: Int?, val lossPercent: Double?)

@Serializable
data class ProbeSnapshot(val nodes: List<ProbeNode>, val fetchedAt: Long)

@Serializable
data class ProbePanel(
    val id: String,
    val name: String,
    val address: String,
    val kind: ProbeKind,
    val snapshot: ProbeSnapshot,
    val refreshError: ProbeError? = null,
)

interface ProbeRepository {
    val panels: Flow<List<ProbePanel>>

    /** A panel is saved together with its first successful snapshot. */
    suspend fun save(id: String?, name: String, address: String, kind: ProbeKind)
    suspend fun remove(id: String)
    suspend fun refresh(panel: ProbePanel)
    suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode): List<ProbeLatency>
    suspend fun history(panel: ProbePanel, node: ProbeNode, range: ProbeHistoryRange, kind: ProbeHistoryKind): ProbeHistory
}

class DefaultProbeRepository(
    private val dataStore: DataStore<Preferences>,
    http: HttpTransport,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
) : ProbeRepository {
    private val client = ProbePanelClient(http)

    override val panels: Flow<List<ProbePanel>> = dataStore.data
        .map { it.readPanels() }
        .distinctUntilChanged()
        .flowOn(dispatchers.default)
        .catch {
            if (it is IOException || it is SerializationException) throw ProbeException(ProbeError.STORAGE)
            throw it
        }

    override suspend fun save(id: String?, name: String, address: String, kind: ProbeKind) {
        val input = address.trim()
        val url = WebUrl.parse(if ("://" in input) input else "https://$input")
        val host = url?.host?.lowercase() ?: throw ProbeException(ProbeError.ADDRESS)
        if (url.scheme != "https" || url.userInfo != null || url.rawQuery != null || url.fragment != null ||
            url.path.orEmpty() !in setOf("", "/") || url.port !in -1..65535 || url.port == 0
        ) {
            throw ProbeException(ProbeError.ADDRESS)
        }
        val origin = "https://$host" + (if (url.port != -1 && url.port != 443) ":${url.port}" else "")
        val snapshot = fetch(origin, kind)
        val panel = ProbePanel(id ?: Uuid.random().toString(), name.trim().ifBlank { host }, origin, kind, snapshot)
        updatePanels { current ->
            if (id == null) current + panel else current.map { if (it.id == id) panel else it }
        }
    }

    override suspend fun remove(id: String) {
        updatePanels { current -> current.filterNot { it.id == id } }
    }

    override suspend fun refresh(panel: ProbePanel) {
        val updated = try {
            panel.copy(snapshot = fetch(panel.address, panel.kind), refreshError = null)
        } catch (failure: ProbeException) {
            panel.copy(refreshError = failure.error)
        }
        // A response in flight belongs to the panel and snapshot it was requested for.
        updatePanels { current -> current.map { if (it == panel) updated else it } }
    }

    override suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode): List<ProbeLatency> = withContext(dispatchers.default) {
        client.monitorLatencies(panel.address, node.id.toLong())
    }

    override suspend fun history(panel: ProbePanel, node: ProbeNode, range: ProbeHistoryRange, kind: ProbeHistoryKind): ProbeHistory =
        withContext(dispatchers.default) {
            client.history(panel.address, panel.kind, node.id, range, kind, clock.nowMillis())
        }

    private suspend fun fetch(origin: String, kind: ProbeKind): ProbeSnapshot = withContext(dispatchers.default) {
        val now = clock.nowMillis()
        ProbeSnapshot(client.nodes(origin, kind, now), now)
    }

    private suspend fun updatePanels(update: (List<ProbePanel>) -> List<ProbePanel>) = withContext(dispatchers.default) {
        try {
            dataStore.edit { preferences ->
                val current = preferences.readPanels()
                val next = update(current)
                if (next != current) preferences[PANELS] = storageJson.encodeToString(next)
            }
        } catch (_: IOException) {
            throw ProbeException(ProbeError.STORAGE)
        } catch (_: SerializationException) {
            throw ProbeException(ProbeError.STORAGE)
        }
    }

    private fun Preferences.readPanels(): List<ProbePanel> =
        get(PANELS)?.let { storageJson.decodeFromString<List<ProbePanel>>(it) }.orEmpty()

    private companion object {
        val PANELS = stringPreferencesKey("panels")
        val storageJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }
    }
}
