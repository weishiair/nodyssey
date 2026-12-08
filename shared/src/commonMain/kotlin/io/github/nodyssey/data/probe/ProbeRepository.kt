package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.WebUrl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.IOException
import kotlin.coroutines.coroutineContext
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
    TURNSTILE_REQUIRED,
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
data class ProbeLatency(
    val target: String,
    val milliseconds: Int?,
    val lossPercent: Double?,
    val targetId: Long? = null,
    val recentSamples: List<ProbeLatencyRecord> = emptyList(),
)

@Serializable
data class ProbeSnapshot(
    val nodes: List<ProbeNode>,
    val fetchedAt: Long,
    val latencyTargetNames: Map<Long, String> = emptyMap(),
)

/** Public CFSM metadata required to render its real, origin-bound Turnstile widget. */
data class ProbeTurnstileChallenge(val origin: String, val siteKey: String)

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

    /** Fetch the CFSM panel's public Turnstile site key from the panel's own origin. */
    suspend fun loadTurnstileChallenge(address: String, kind: ProbeKind): ProbeTurnstileChallenge =
        throw ProbeException(ProbeError.UNSUPPORTED)

    /** Exchange a real one-time widget token for a short-lived server-issued credential. */
    suspend fun submitTurnstileToken(address: String, kind: ProbeKind, token: String) {
        throw ProbeException(ProbeError.UNSUPPORTED)
    }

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
    private data class NormalizedPanelAddress(val host: String, val origin: String)

    private data class RefreshKey(val id: String, val address: String, val kind: ProbeKind, val epoch: Long)

    private sealed interface RefreshCompletion {
        data object Done : RefreshCompletion

        data class Failed(val error: ProbeError) : RefreshCompletion

        data object Cancelled : RefreshCompletion
    }

    private val client = ProbePanelClient(http)

    override suspend fun loadTurnstileChallenge(address: String, kind: ProbeKind): ProbeTurnstileChallenge {
        if (kind != ProbeKind.CFSM) throw ProbeException(ProbeError.UNSUPPORTED)
        val origin = normalizePanelAddress(address).origin
        return withContext(dispatchers.io) { client.loadCfsmTurnstileChallenge(origin) }
    }

    override suspend fun submitTurnstileToken(address: String, kind: ProbeKind, token: String) {
        if (kind != ProbeKind.CFSM) throw ProbeException(ProbeError.UNSUPPORTED)
        val origin = normalizePanelAddress(address).origin
        withContext(dispatchers.io) { client.submitCfsmTurnstileToken(origin, token, clock.nowMillis()) }
    }

    // Lock order is strictly writeMutex -> stateMutex (or stateMutex alone) to guarantee deadlock freedom.
    private val writeMutex = Mutex()
    private val stateMutex = Mutex()
    private val inFlight = mutableMapOf<RefreshKey, CompletableDeferred<RefreshCompletion>>()
    private val configEpochs = mutableMapOf<String, Long>()
    private val lastSuccessSeq = mutableMapOf<String, Long>()
    private var seqCounter = 0L

    override val panels: Flow<List<ProbePanel>> = dataStore.data
        .map { it.readPanels() }
        .distinctUntilChanged()
        .flowOn(dispatchers.io)
        .catch {
            if (it is IOException || it is SerializationException) throw ProbeException(ProbeError.STORAGE)
            throw it
        }

    private fun normalizePanelAddress(address: String): NormalizedPanelAddress {
        val input = address.trim()
        val url = WebUrl.parse(if ("://" in input) input else "https://$input")
            ?: throw ProbeException(ProbeError.ADDRESS)
        val host = url.host?.lowercase() ?: throw ProbeException(ProbeError.ADDRESS)
        if (url.scheme != "https" || url.userInfo != null || url.rawQuery != null || url.fragment != null ||
            url.path.orEmpty() !in setOf("", "/") || url.port !in -1..65535 || url.port == 0 ||
            !isValidHost(host)
        ) {
            throw ProbeException(ProbeError.ADDRESS)
        }
        val origin = "https://$host" + (if (url.port != -1 && url.port != 443) ":${url.port}" else "")
        return NormalizedPanelAddress(host, origin)
    }

    override suspend fun save(id: String?, name: String, address: String, kind: ProbeKind) {
        val normalizedAddress = normalizePanelAddress(address)
        val host = normalizedAddress.host
        val origin = normalizedAddress.origin
        val snapshot = fetch(origin, kind)
        val panel = ProbePanel(id ?: Uuid.random().toString(), name.trim().ifBlank { host }, origin, kind, snapshot)
        writeMutex.withLock {
            withContext(NonCancellable) {
                updatePanels { current ->
                    if (id == null) current + panel else current.map { if (it.id == id) panel else it }
                }
                stateMutex.withLock {
                    configEpochs[panel.id] = (configEpochs[panel.id] ?: 0L) + 1L
                    lastSuccessSeq[panel.id] = ++seqCounter
                }
            }
        }
        coroutineContext.ensureActive()
    }

    override suspend fun remove(id: String) {
        writeMutex.withLock {
            withContext(NonCancellable) {
                updatePanels { current -> current.filterNot { it.id == id } }
                stateMutex.withLock {
                    configEpochs[id] = (configEpochs[id] ?: 0L) + 1L
                    lastSuccessSeq.remove(id)
                }
            }
        }
        coroutineContext.ensureActive()
    }

    override suspend fun refresh(panel: ProbePanel) {
        while (true) {
            // Fast-path coalesce under stateMutex so a concurrent refresh arriving while the first
            // refresh is holding writeMutex to commit still joins the in-flight request instead of
            // queuing behind writeMutex and issuing a duplicate HTTP call.
            val fastJoin = stateMutex.withLock {
                val epoch = configEpochs[panel.id] ?: 0L
                inFlight[RefreshKey(panel.id, panel.address, panel.kind, epoch)]
            }
            if (fastJoin != null) {
                when (val completion = fastJoin.await()) {
                    RefreshCompletion.Done -> return
                    is RefreshCompletion.Failed -> throw ProbeException(completion.error)
                    RefreshCompletion.Cancelled -> continue
                }
            }
            val key: RefreshKey
            val existing: CompletableDeferred<RefreshCompletion>?
            val owned: CompletableDeferred<RefreshCompletion>?
            val startedEpoch: Long
            val seq: Long
            // Briefly serialize registration with writeMutex so a refresh never observes a transient
            // pre-commit epoch during save/remove, then release writeMutex before performing HTTP.
            writeMutex.withLock {
                stateMutex.withLock {
                    val epoch = configEpochs[panel.id] ?: 0L
                    key = RefreshKey(panel.id, panel.address, panel.kind, epoch)
                    val running = inFlight[key]
                    if (running != null) {
                        existing = running
                        owned = null
                        startedEpoch = epoch
                        seq = 0L
                    } else {
                        existing = null
                        owned = CompletableDeferred()
                        inFlight[key] = owned
                        startedEpoch = epoch
                        seq = ++seqCounter
                    }
                }
            }
            if (existing != null) {
                when (val completion = existing.await()) {
                    RefreshCompletion.Done -> return
                    is RefreshCompletion.Failed -> throw ProbeException(completion.error)
                    RefreshCompletion.Cancelled -> continue
                }
            }
            val signal = requireNotNull(owned)
            var completion: RefreshCompletion = RefreshCompletion.Cancelled
            try {
                val outcome = try {
                    Result.success(fetch(panel.address, panel.kind))
                } catch (failure: ProbeException) {
                    Result.failure(failure)
                }
                writeMutex.withLock {
                    withContext(NonCancellable) {
                        val shouldSkip = stateMutex.withLock {
                            val epochChanged = (configEpochs[panel.id] ?: 0L) > startedEpoch
                            val supersededFailure = outcome.isFailure && (lastSuccessSeq[panel.id] ?: 0L) > seq
                            epochChanged || supersededFailure
                        }
                        if (!shouldSkip) {
                            updatePanels { current ->
                                current.map { stored ->
                                    if (stored.id != panel.id || stored.address != panel.address || stored.kind != panel.kind) {
                                        stored
                                    } else {
                                        outcome.fold(
                                            onSuccess = { snapshot ->
                                                stored.copy(snapshot = snapshot, refreshError = null)
                                            },
                                            onFailure = { failure ->
                                                val error = (failure as ProbeException).error
                                                stored.copy(refreshError = error)
                                            },
                                        )
                                    }
                                }
                            }
                            if (outcome.isSuccess) {
                                stateMutex.withLock {
                                    if ((configEpochs[panel.id] ?: 0L) <= startedEpoch) {
                                        lastSuccessSeq[panel.id] = maxOf(lastSuccessSeq[panel.id] ?: 0L, seq)
                                    }
                                }
                            }
                        }
                        // Commit and completion publication share the same non-cancellable section so a
                        // cancellation right after DataStore write never tells waiters the refresh cancelled.
                        completion = RefreshCompletion.Done
                    }
                }
                coroutineContext.ensureActive()
                return
            } catch (failure: ProbeException) {
                completion = RefreshCompletion.Failed(failure.error)
                throw failure
            } finally {
                try {
                    withContext(NonCancellable) {
                        stateMutex.withLock {
                            if (inFlight[key] === signal) inFlight.remove(key)
                        }
                    }
                } finally {
                    signal.complete(completion)
                }
            }
        }
    }

    override suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode): List<ProbeLatency> = withContext(dispatchers.io) {
        client.monitorLatencies(panel.address, node.id.toLong())
    }

    override suspend fun history(panel: ProbePanel, node: ProbeNode, range: ProbeHistoryRange, kind: ProbeHistoryKind): ProbeHistory =
        withContext(dispatchers.io) {
            val knownTargetNames = panel.snapshot.latencyTargetNames +
                node.latencies.mapNotNull { latency ->
                    latency.targetId?.let { id -> id to latency.target }
                }.toMap()
            client.history(panel.address, panel.kind, node.id, range, kind, clock.nowMillis(), knownTargetNames)
        }

    private suspend fun fetch(origin: String, kind: ProbeKind): ProbeSnapshot = withContext(dispatchers.io) {
        val now = clock.nowMillis()
        val fetched = client.snapshot(origin, kind, now)
        ProbeSnapshot(fetched.nodes, now, fetched.latencyTargetNames)
    }

    private suspend fun updatePanels(update: (List<ProbePanel>) -> List<ProbePanel>) = withContext(dispatchers.io) {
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

        fun isValidHost(host: String): Boolean {
            if (!host.startsWith("[")) return true
            if (!host.endsWith("]")) return false
            val literal = host.substring(1, host.length - 1)
            return isValidIpv6Literal(literal)
        }

        fun isValidIpv6Literal(literal: String): Boolean {
            if (literal.isEmpty() || literal.contains(":::")) return false
            val doubleColonParts = literal.split("::")
            if (doubleColonParts.size > 2) return false
            val hasCompression = doubleColonParts.size == 2
            val head = if (doubleColonParts[0].isEmpty()) emptyList() else doubleColonParts[0].split(':')
            val tail = if (hasCompression && doubleColonParts[1].isNotEmpty()) doubleColonParts[1].split(':') else emptyList()
            val allGroups = head + tail
            if (allGroups.isEmpty()) return hasCompression

            val canContainIpv4 = !hasCompression || tail.isNotEmpty()
            var totalGroups = 0
            allGroups.forEachIndexed { index, group ->
                val isLast = index == allGroups.lastIndex
                if (group.contains('.')) {
                    if (!canContainIpv4 || !isLast || !isValidIpv4(group)) return false
                    totalGroups += 2
                } else {
                    if (group.length !in 1..4 || !group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                        return false
                    }
                    totalGroups += 1
                }
            }
            return if (hasCompression) totalGroups < 8 else totalGroups == 8
        }

        fun isValidIpv4(text: String): Boolean {
            val parts = text.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                part.isNotEmpty() &&
                    part.length <= 3 &&
                    part.all { it in '0'..'9' } &&
                    (part.length == 1 || !part.startsWith('0')) &&
                    part.toInt() in 0..255
            }
        }
    }
}
