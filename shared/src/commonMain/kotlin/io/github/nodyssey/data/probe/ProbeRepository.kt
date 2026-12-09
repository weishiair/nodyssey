package io.github.nodyssey.data.probe

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.updateAndGet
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
    LITE,
    MONITOR,
    CFSM,
}

@Serializable
enum class ProbeError {
    ADDRESS,
    ACCESS,
    CREDENTIALS,
    TWO_FACTOR_REQUIRED,
    PASSWORD_LOGIN_DISABLED,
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
    val bandwidth: String? = null,
    val returnRouteLines: List<String> = emptyList(),
    val suspectedBlocked: Boolean = false,
    val suspectedBlockedHighConfidence: Boolean = false,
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
    val routeLine: String? = null,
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
    val authMode: ProbeAuthMode = ProbeAuthMode.PUBLIC,
)

data class ProbeListPreferences(
    val sort: ProbeListSort = ProbeListSort.PROBLEMS_FIRST,
    val compactOverride: Boolean? = null,
)

interface ProbeRepository {
    val panels: Flow<List<ProbePanel>>
    val listPreferences: Flow<ProbeListPreferences>

    /** Fetch the CFSM panel's public Turnstile site key from the panel's own origin. */
    suspend fun loadTurnstileChallenge(address: String, kind: ProbeKind): ProbeTurnstileChallenge =
        throw ProbeException(ProbeError.UNSUPPORTED)

    /** Exchange a real one-time widget token for a short-lived server-issued credential. */
    suspend fun submitTurnstileToken(address: String, kind: ProbeKind, token: String): Unit = throw ProbeException(ProbeError.UNSUPPORTED)

    /** A panel is saved together with its first successful snapshot. */
    suspend fun save(
        id: String?,
        name: String,
        address: String,
        kind: ProbeKind,
        auth: ProbeAuthInput = ProbeAuthInput.KeepExisting,
    )

    suspend fun remove(id: String)
    suspend fun refresh(panel: ProbePanel)
    suspend fun monitorLatencies(panel: ProbePanel, node: ProbeNode): List<ProbeLatency>
    suspend fun history(panel: ProbePanel, node: ProbeNode, range: ProbeHistoryRange, kind: ProbeHistoryKind): ProbeHistory
    suspend fun setListSort(sort: ProbeListSort)
    suspend fun setCompactOverride(compact: Boolean)
}

class DefaultProbeRepository(
    private val dataStore: DataStore<Preferences>,
    http: HttpTransport,
    private val clock: AppClock,
    private val dispatchers: AppDispatchers,
    private val credentials: ProbeCredentialStore = InMemoryProbeCredentialStore(),
) : ProbeRepository {
    private data class NormalizedPanelAddress(val host: String, val origin: String)

    private data class RefreshKey(
        val id: String,
        val address: String,
        val kind: ProbeKind,
        val authMode: ProbeAuthMode,
        val epoch: Long,
    )

    private sealed interface RefreshCompletion {
        data object Done : RefreshCompletion

        data class Failed(val error: ProbeError) : RefreshCompletion

        data object Cancelled : RefreshCompletion
    }

    private data class StoredPanelsState(
        val panels: List<ProbePanel>,
        val authRevisions: Map<String, Long>,
    )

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
    private val prefsWriteMutex = Mutex()
    private val sortWriteSeq = MutableStateFlow(0L)
    private val compactWriteSeq = MutableStateFlow(0L)
    private val inFlight = mutableMapOf<RefreshKey, CompletableDeferred<RefreshCompletion>>()
    private val configEpochs = mutableMapOf<String, Long>()
    private val lastSuccessSeq = mutableMapOf<String, Long>()
    private var seqCounter = 0L

    override val panels: Flow<List<ProbePanel>> = combine(
        dataStore.data.map { it.readState() },
        credentials.snapshots,
    ) { state, authSnapshots ->
        state.panels.map { panel ->
            if (panel.authMode == ProbeAuthMode.PUBLIC) {
                panel
            } else {
                val revision = state.authRevisions[panel.id]
                val matched = revision?.let { authSnapshots[ProbeAuthSlot(panel.id, it)] }
                    ?.takeIf {
                        it.origin == panel.address &&
                            it.kind == panel.kind &&
                            it.authMode == panel.authMode
                    }
                    ?.snapshot
                panel.copy(snapshot = matched ?: EMPTY_SNAPSHOT)
            }
        }
    }
        .distinctUntilChanged()
        .flowOn(dispatchers.io)
        .catch {
            if (it is IOException || it is SerializationException) throw ProbeException(ProbeError.STORAGE)
            throw it
        }

    override val listPreferences: Flow<ProbeListPreferences> = dataStore.data
        .map { preferences ->
            ProbeListPreferences(
                sort = preferences[LIST_SORT]
                    ?.let { raw -> ProbeListSort.entries.firstOrNull { it.name == raw } }
                    ?: ProbeListSort.PROBLEMS_FIRST,
                compactOverride = preferences[COMPACT_OVERRIDE],
            )
        }
        .distinctUntilChanged()
        .flowOn(dispatchers.io)
        .catch {
            if (it is IOException) throw ProbeException(ProbeError.STORAGE)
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

    override suspend fun save(
        id: String?,
        name: String,
        address: String,
        kind: ProbeKind,
        auth: ProbeAuthInput,
    ) {
        val (host, origin) = normalizePanelAddress(address)
        val initialState = if (id != null) readStateSnapshot() else null
        val existingPanel = initialState?.panels?.firstOrNull { it.id == id }
        val existingRevision = if (id != null) initialState?.authRevisions?.get(id) else null
        val resolvedCredential = resolveCredentialForSave(
            id = id,
            existingPanel = existingPanel,
            existingRevision = existingRevision,
            origin = origin,
            kind = kind,
            auth = auth,
        )
        val authMode = resolvedCredential?.mode ?: ProbeAuthMode.PUBLIC
        val verifyAuth = resolvedCredential != null && auth is ProbeAuthInput.KeepExisting
        val snapshot = fetch(origin, kind, resolvedCredential, verifyAuth = verifyAuth)
        val panelId = id ?: Uuid.random().toString()
        val panel = ProbePanel(
            id = panelId,
            name = name.trim().ifBlank { host },
            address = origin,
            kind = kind,
            snapshot = snapshot,
            authMode = authMode,
        )
        val storedPanel = panel.forBackupSafeStorage()
        writeMutex.withLock {
            withContext(NonCancellable) {
                val latestState = readStateSnapshot()
                val stagedRevision = if (resolvedCredential != null) {
                    (latestState.authRevisions[panel.id] ?: 0L) + 1L
                } else {
                    null
                }
                if (resolvedCredential != null && stagedRevision != null) {
                    withContext(dispatchers.io) {
                        credentials.save(
                            panelId = panel.id,
                            revision = stagedRevision,
                            credential = resolvedCredential,
                            snapshot = StoredProbeSnapshot(
                                origin = origin,
                                kind = kind,
                                authMode = authMode,
                                snapshot = snapshot,
                            ),
                        )
                    }
                }
                var persisted = false
                try {
                    updateState { current ->
                        val nextPanels = if (id == null) {
                            persisted = true
                            current.panels + storedPanel
                        } else {
                            current.panels.map { existing ->
                                if (existing.id == id) {
                                    persisted = true
                                    storedPanel
                                } else {
                                    existing
                                }
                            }
                        }
                        val nextRevisions = when {
                            !persisted -> current.authRevisions
                            stagedRevision != null -> current.authRevisions + (panel.id to stagedRevision)
                            else -> current.authRevisions - panel.id
                        }
                        StoredPanelsState(nextPanels, nextRevisions)
                    }
                } catch (failure: Throwable) {
                    if (stagedRevision != null) {
                        runCatching {
                            withContext(dispatchers.io) { credentials.removeSlot(panel.id, stagedRevision) }
                        }
                    }
                    throw failure
                }
                if (stagedRevision != null && persisted) {
                    runCatching {
                        withContext(dispatchers.io) { credentials.pruneOtherSlots(panel.id, keepRevision = stagedRevision) }
                    }
                } else if (resolvedCredential == null || !persisted) {
                    runCatching {
                        withContext(dispatchers.io) { credentials.removeAll(panel.id) }
                    }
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
                updateState { current ->
                    StoredPanelsState(
                        panels = current.panels.filterNot { it.id == id },
                        authRevisions = current.authRevisions - id,
                    )
                }
                runCatching {
                    withContext(dispatchers.io) { credentials.removeAll(id) }
                }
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
                inFlight[RefreshKey(panel.id, panel.address, panel.kind, panel.authMode, epoch)]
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
                    key = RefreshKey(panel.id, panel.address, panel.kind, panel.authMode, epoch)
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
                var auth: ProbeCredential? = null
                var activeRevision: Long? = null
                val outcome = try {
                    if (panel.kind == ProbeKind.LITE && panel.authMode != ProbeAuthMode.PUBLIC) {
                        val state = readStateSnapshot()
                        val matchesCommitted = state.panels.any { stored ->
                            stored.id == panel.id &&
                                stored.address == panel.address &&
                                stored.kind == panel.kind &&
                                stored.authMode == panel.authMode
                        }
                        activeRevision = if (matchesCommitted) state.authRevisions[panel.id] else null
                    }
                    auth = requireAuthForPanel(panel, activeRevision)
                    Result.success(fetch(panel.address, panel.kind, auth, verifyAuth = auth != null))
                } catch (failure: ProbeException) {
                    Result.failure(failure)
                }
                val touchedCredential = if (
                    outcome.isSuccess &&
                    panel.kind == ProbeKind.LITE &&
                    auth?.mode == ProbeAuthMode.SESSION &&
                    clock.nowMillis() - auth.lastTouchedAt >= SESSION_TOUCH_INTERVAL_MILLIS
                ) {
                    val refreshedToken = runCatching {
                        withContext(dispatchers.io) {
                            client.touchLiteSession(panel.address, auth.secret)
                        }
                    }.getOrNull()
                    if (!refreshedToken.isNullOrBlank()) {
                        auth.copy(secret = refreshedToken, lastTouchedAt = clock.nowMillis())
                    } else {
                        null
                    }
                } else {
                    null
                }
                writeMutex.withLock {
                    withContext(NonCancellable) {
                        val shouldSkip = stateMutex.withLock {
                            val epochChanged = (configEpochs[panel.id] ?: 0L) > startedEpoch
                            val supersededFailure = outcome.isFailure && (lastSuccessSeq[panel.id] ?: 0L) > seq
                            epochChanged || supersededFailure
                        }
                        if (!shouldSkip) {
                            val isAuthPanel = panel.authMode != ProbeAuthMode.PUBLIC
                            if (outcome.isSuccess) {
                                val freshSnapshot = outcome.getOrThrow()
                                val committedState = readStateSnapshot()
                                val panelStillMatches = committedState.panels.any { stored ->
                                    stored.id == panel.id &&
                                        stored.address == panel.address &&
                                        stored.kind == panel.kind &&
                                        stored.authMode == panel.authMode
                                } && (!isAuthPanel || committedState.authRevisions[panel.id] == activeRevision)
                                if (panelStillMatches) {
                                    if (isAuthPanel && activeRevision != null) {
                                        withContext(dispatchers.io) {
                                            credentials.saveSnapshot(
                                                panelId = panel.id,
                                                revision = activeRevision,
                                                snapshot = StoredProbeSnapshot(
                                                    origin = panel.address,
                                                    kind = panel.kind,
                                                    authMode = panel.authMode,
                                                    snapshot = freshSnapshot,
                                                ),
                                                credential = touchedCredential,
                                            )
                                        }
                                    }
                                    updateState { current ->
                                        val nextPanels = current.panels.map { stored ->
                                            if (
                                                stored.id != panel.id ||
                                                stored.address != panel.address ||
                                                stored.kind != panel.kind ||
                                                stored.authMode != panel.authMode
                                            ) {
                                                stored
                                            } else if (isAuthPanel) {
                                                stored.copy(snapshot = EMPTY_SNAPSHOT, refreshError = null)
                                            } else {
                                                stored.copy(snapshot = freshSnapshot, refreshError = null)
                                            }
                                        }
                                        current.copy(panels = nextPanels)
                                    }
                                }
                                stateMutex.withLock {
                                    if ((configEpochs[panel.id] ?: 0L) <= startedEpoch) {
                                        lastSuccessSeq[panel.id] = maxOf(lastSuccessSeq[panel.id] ?: 0L, seq)
                                    }
                                }
                            } else {
                                val error = (outcome.exceptionOrNull() as ProbeException).error
                                updateState { current ->
                                    val nextPanels = current.panels.map { stored ->
                                        if (
                                            stored.id != panel.id ||
                                            stored.address != panel.address ||
                                            stored.kind != panel.kind ||
                                            stored.authMode != panel.authMode
                                        ) {
                                            stored
                                        } else if (isAuthPanel) {
                                            stored.copy(snapshot = EMPTY_SNAPSHOT, refreshError = error)
                                        } else {
                                            stored.copy(refreshError = error)
                                        }
                                    }
                                    current.copy(panels = nextPanels)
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
            val auth = if (panel.kind == ProbeKind.LITE && panel.authMode != ProbeAuthMode.PUBLIC) {
                val state = readStateSnapshot()
                val matchesCommitted = state.panels.any { stored ->
                    stored.id == panel.id &&
                        stored.address == panel.address &&
                        stored.kind == panel.kind &&
                        stored.authMode == panel.authMode
                }
                val revision = if (matchesCommitted) state.authRevisions[panel.id] else null
                requireAuthForPanel(panel, revision)
            } else {
                null
            }
            val knownTargetNames = panel.snapshot.latencyTargetNames +
                node.latencies.mapNotNull { latency ->
                    latency.targetId?.let { id -> id to latency.target }
                }.toMap()
            client.history(panel.address, panel.kind, node.id, range, kind, clock.nowMillis(), knownTargetNames, auth)
        }

    override suspend fun setListSort(sort: ProbeListSort) {
        editPreference(sortWriteSeq) { it[LIST_SORT] = sort.name }
    }

    override suspend fun setCompactOverride(compact: Boolean) {
        editPreference(compactWriteSeq) { it[COMPACT_OVERRIDE] = compact }
    }

    private suspend fun editPreference(
        sequence: MutableStateFlow<Long>,
        update: (MutablePreferences) -> Unit,
    ) {
        val token = sequence.updateAndGet { it + 1L }
        withContext(NonCancellable + dispatchers.io) {
            prefsWriteMutex.withLock {
                if (token != sequence.value) return@withLock
                try {
                    dataStore.edit { preferences ->
                        if (token == sequence.value) update(preferences)
                    }
                } catch (_: IOException) {
                    throw ProbeException(ProbeError.STORAGE)
                }
            }
        }
        coroutineContext.ensureActive()
    }

    private suspend fun fetch(
        origin: String,
        kind: ProbeKind,
        auth: ProbeCredential? = null,
        verifyAuth: Boolean = false,
    ): ProbeSnapshot = withContext(dispatchers.io) {
        val now = clock.nowMillis()
        val fetched = client.snapshot(origin, kind, now, auth, verifyAuth)
        ProbeSnapshot(fetched.nodes, now, fetched.latencyTargetNames)
    }

    private suspend fun resolveCredentialForSave(
        id: String?,
        existingPanel: ProbePanel?,
        existingRevision: Long?,
        origin: String,
        kind: ProbeKind,
        auth: ProbeAuthInput,
    ): ProbeCredential? {
        if (kind != ProbeKind.LITE) return null
        return when (auth) {
            ProbeAuthInput.Public -> null

            ProbeAuthInput.KeepExisting -> {
                val canReuse = id != null &&
                    existingPanel != null &&
                    existingPanel.kind == ProbeKind.LITE &&
                    existingPanel.address == origin &&
                    existingPanel.authMode != ProbeAuthMode.PUBLIC
                if (!canReuse) {
                    null
                } else {
                    val revision = existingRevision ?: throw ProbeException(ProbeError.ACCESS)
                    withContext(dispatchers.io) { credentials.read(id, revision) }
                        ?.takeIf {
                            it.mode == existingPanel.authMode &&
                                it.origin == origin &&
                                it.secret.isNotBlank()
                        }
                        ?: throw ProbeException(ProbeError.ACCESS)
                }
            }

            is ProbeAuthInput.ApiKey -> {
                val token = auth.token.trim()
                if (token.isEmpty() || token.any { it == '\r' || it == '\n' }) {
                    throw ProbeException(ProbeError.CREDENTIALS)
                }
                withContext(dispatchers.io) {
                    client.verifyLiteApiKey(origin, token)
                }
                ProbeCredential(
                    mode = ProbeAuthMode.API_KEY,
                    secret = token,
                    origin = origin,
                    lastTouchedAt = clock.nowMillis(),
                )
            }

            is ProbeAuthInput.Password -> {
                val username = auth.username.trim()
                val twoFa = auth.twoFactorCode.trim()
                if (username.isEmpty() || auth.password.isEmpty()) {
                    throw ProbeException(ProbeError.CREDENTIALS)
                }
                val sessionToken = withContext(dispatchers.io) {
                    client.loginLite(origin, username, auth.password, twoFa)
                }
                ProbeCredential(
                    mode = ProbeAuthMode.SESSION,
                    secret = sessionToken,
                    origin = origin,
                    lastTouchedAt = clock.nowMillis(),
                )
            }
        }
    }

    private suspend fun requireAuthForPanel(panel: ProbePanel, revision: Long?): ProbeCredential? {
        if (panel.kind != ProbeKind.LITE || panel.authMode == ProbeAuthMode.PUBLIC) return null
        val activeRevision = revision ?: throw ProbeException(ProbeError.ACCESS)
        val stored = withContext(dispatchers.io) { credentials.read(panel.id, activeRevision) }
        return stored?.takeIf {
            it.mode == panel.authMode && it.origin == panel.address && it.secret.isNotBlank()
        } ?: throw ProbeException(ProbeError.ACCESS)
    }

    private suspend fun readStateSnapshot(): StoredPanelsState = withContext(dispatchers.io) {
        try {
            dataStore.data.first().readState()
        } catch (_: IOException) {
            throw ProbeException(ProbeError.STORAGE)
        } catch (_: SerializationException) {
            throw ProbeException(ProbeError.STORAGE)
        }
    }

    private suspend fun updateState(update: (StoredPanelsState) -> StoredPanelsState) = withContext(dispatchers.io) {
        try {
            dataStore.edit { preferences ->
                val current = preferences.readState()
                val updated = update(current)
                val normalizedPanels = updated.panels.map { it.forBackupSafeStorage() }
                val authenticatedIds = normalizedPanels
                    .filter { it.authMode != ProbeAuthMode.PUBLIC }
                    .mapTo(hashSetOf()) { it.id }
                val normalizedRevisions = updated.authRevisions.filterKeys { it in authenticatedIds }
                if (normalizedPanels != current.panels) {
                    preferences[PANELS] = storageJson.encodeToString(normalizedPanels)
                }
                if (normalizedRevisions != current.authRevisions) {
                    if (normalizedRevisions.isEmpty()) {
                        preferences.remove(AUTH_REVISIONS)
                    } else {
                        preferences[AUTH_REVISIONS] = storageJson.encodeToString(normalizedRevisions)
                    }
                }
            }
        } catch (_: IOException) {
            throw ProbeException(ProbeError.STORAGE)
        } catch (_: SerializationException) {
            throw ProbeException(ProbeError.STORAGE)
        }
    }

    private fun ProbePanel.forBackupSafeStorage(): ProbePanel =
        if (authMode == ProbeAuthMode.PUBLIC) this else copy(snapshot = EMPTY_SNAPSHOT)

    private fun Preferences.readState(): StoredPanelsState {
        val panels = get(PANELS)?.let { storageJson.decodeFromString<List<ProbePanel>>(it) }.orEmpty()
        val revisions = get(AUTH_REVISIONS)?.let { storageJson.decodeFromString<Map<String, Long>>(it) }.orEmpty()
        return StoredPanelsState(panels, revisions)
    }

    private companion object {
        val PANELS = stringPreferencesKey("panels")
        val AUTH_REVISIONS = stringPreferencesKey("auth-revisions")
        val LIST_SORT = stringPreferencesKey("list-sort")
        val COMPACT_OVERRIDE = booleanPreferencesKey("compact-override")
        val EMPTY_SNAPSHOT = ProbeSnapshot(emptyList(), 0L)
        const val SESSION_TOUCH_INTERVAL_MILLIS = 15L * 60L * 1_000L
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
