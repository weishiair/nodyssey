package io.github.nodyssey.data.probe

import io.github.nodyssey.core.urlEncode
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Instant

private const val CFSM_TURNSTILE_VERIFIED_TTL_MILLIS = 3_600_000L
private val CFSM_SITE_KEY_FORMAT = Regex("[A-Za-z0-9_-]+")
private val CFSM_TURNSTILE_HEADER_FORMAT = Regex("[!-~]+")

/** Adapts each panel's public wire format to the same node model. */
internal class ProbePanelClient(private val http: HttpTransport) {
    private data class VerifiedTurnstileCredential(val value: String, val expiresAtMillis: Long)

    private val turnstileMutex = Mutex()
    private val turnstileCredentials = mutableMapOf<String, VerifiedTurnstileCredential>()

    internal data class FetchedSnapshot(
        val nodes: List<ProbeNode>,
        val latencyTargetNames: Map<Long, String> = emptyMap(),
    )

    suspend fun loadCfsmTurnstileChallenge(origin: String): ProbeTurnstileChallenge = panelRequest {
        val config = read<CfsmConfigResponse>(HttpRequest("$origin/api/config"), cfsm = true)
        val siteKey = config.turnstileSiteKey?.trim()?.takeIf(CFSM_SITE_KEY_FORMAT::matches)
        if (config.turnstileEnabled != true || siteKey == null) {
            throw ProbeException(ProbeError.UNSUPPORTED)
        }
        ProbeTurnstileChallenge(origin = origin, siteKey = siteKey)
    }

    suspend fun submitCfsmTurnstileToken(origin: String, token: String, nowMillis: Long): Unit = panelRequest {
        if (!CFSM_TURNSTILE_HEADER_FORMAT.matches(token)) {
            throw ProbeException(ProbeError.TURNSTILE_REQUIRED)
        }
        val config = read<CfsmConfigResponse>(
            HttpRequest(
                url = "$origin/api/config",
                headers = mapOf("X-Turnstile-Token" to token),
            ),
            cfsm = true,
        )
        val verified = config.turnstileVerified?.takeIf(CFSM_TURNSTILE_HEADER_FORMAT::matches)
            ?: throw ProbeException(ProbeError.TURNSTILE_REQUIRED)
        turnstileMutex.withLock {
            turnstileCredentials[origin] = VerifiedTurnstileCredential(
                value = verified,
                expiresAtMillis = nowMillis + CFSM_TURNSTILE_VERIFIED_TTL_MILLIS,
            )
        }
    }

    suspend fun snapshot(
        origin: String,
        kind: ProbeKind,
        nowMillis: Long,
        auth: ProbeCredential? = null,
        verifyAuth: Boolean = false,
    ): FetchedSnapshot = panelRequest {
        when (kind) {
            ProbeKind.KOMARI -> FetchedSnapshot(komariNodes(origin))
            ProbeKind.LITE -> FetchedSnapshot(liteNodes(origin, auth, verifyAuth))
            ProbeKind.MONITOR -> FetchedSnapshot(monitorNodes(origin))
            ProbeKind.CFSM -> cfsmSnapshot(origin, nowMillis)
        }
    }

    suspend fun loginLite(
        origin: String,
        username: String,
        password: String,
        twoFactorCode: String,
    ): String = panelRequest {
        val body = buildJsonObject {
            put("username", username)
            put("password", password)
            if (twoFactorCode.isNotEmpty()) put("2fa_code", twoFactorCode)
        }
        val response = http.execute(
            HttpRequest(
                url = "$origin/api/login",
                method = "POST",
                headers = mapOf("Cache-Control" to "no-cache, no-store"),
                body = HttpBody.Text(body.toString()),
            ),
        )
        if (response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true) {
            throw ProbeException(ProbeError.CHALLENGE)
        }
        val errorMessage = runCatching { json.decodeFromString<LiteApiError>(response.body).message }.getOrNull()
            ?: response.body
        when (response.code) {
            401 -> {
                if (errorMessage.contains("2fa", ignoreCase = true)) {
                    throw ProbeException(ProbeError.TWO_FACTOR_REQUIRED)
                }
                throw ProbeException(ProbeError.CREDENTIALS)
            }

            403 -> {
                if (response.body.contains("turnstile", ignoreCase = true)) {
                    throw ProbeException(ProbeError.CHALLENGE)
                }
                if (errorMessage.contains("password login is disabled", ignoreCase = true)) {
                    throw ProbeException(ProbeError.PASSWORD_LOGIN_DISABLED)
                }
                throw ProbeException(ProbeError.ACCESS)
            }

            408, 429, in 500..599 -> throw ProbeException(ProbeError.NETWORK)
        }
        if (!response.isSuccessful) throw ProbeException(ProbeError.UNSUPPORTED)
        extractCookieValue(response.header("set-cookie"), "session_token")
            ?: throw ProbeException(ProbeError.UNSUPPORTED)
    }

    suspend fun verifyLiteApiKey(origin: String, apiKey: String) = panelRequest {
        verifyLiteAuth(
            origin = origin,
            auth = ProbeCredential(mode = ProbeAuthMode.API_KEY, secret = apiKey, origin = origin),
            authFailureError = ProbeError.CREDENTIALS,
        )
    }

    private suspend fun verifyLiteAuth(
        origin: String,
        auth: ProbeCredential,
        authFailureError: ProbeError,
    ) {
        val response = http.execute(
            HttpRequest(
                url = "$origin/api/rpc2",
                method = "POST",
                headers = mapOf("Cache-Control" to "no-cache, no-store") + authHeaders(auth),
                body = HttpBody.Text("""{"jsonrpc":"2.0","method":"common:getMe","id":1}"""),
            ),
        )
        if (response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true) {
            throw ProbeException(ProbeError.CHALLENGE)
        }
        when (response.code) {
            401 -> throw ProbeException(authFailureError)

            403 -> {
                if (response.body.contains("turnstile", ignoreCase = true)) {
                    throw ProbeException(ProbeError.CHALLENGE)
                }
                throw ProbeException(authFailureError)
            }

            408, 429, in 500..599 -> throw ProbeException(ProbeError.NETWORK)
        }
        if (!response.isSuccessful) throw ProbeException(ProbeError.UNSUPPORTED)
        val parsed = json.decodeFromString<LiteMeResponse>(response.body)
        val result = parsed.result ?: when (parsed.error?.code) {
            -32040, -32041 -> throw ProbeException(authFailureError)
            -32603 -> throw ProbeException(ProbeError.NETWORK)
            else -> throw ProbeException(ProbeError.UNSUPPORTED)
        }
        if (!result.loggedIn || result.isAgentPrincipal()) throw ProbeException(authFailureError)
    }

    suspend fun touchLiteSession(origin: String, sessionToken: String): String? = withTimeoutOrNull(10_000) {
        try {
            val response = http.execute(
                HttpRequest(
                    url = "$origin/api/session/touch",
                    method = "POST",
                    headers = mapOf(
                        "Cache-Control" to "no-cache, no-store",
                        "Cookie" to "session_token=$sessionToken",
                    ),
                    body = HttpBody.Empty,
                ),
            )
            if (!response.isSuccessful) return@withTimeoutOrNull null
            extractCookieValue(response.header("set-cookie"), "session_token") ?: sessionToken
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun monitorLatencies(origin: String, nodeId: Long): List<ProbeLatency> = panelRequest {
        val response = read<MonitorLatency>(HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=1&series=ping"))
        response.ping.groupBy { it.taskId }.map { (taskId, points) ->
            val latest = points.maxBy { it.timestamp }
            val key = taskId.toString()
            ProbeLatency(
                target = response.probes[key].orEmpty().ifBlank { key },
                milliseconds = latest.latency?.takeIf { it >= 0 },
                lossPercent = response.loss?.let { it[key] ?: 0.0 }?.finitePercent(),
                targetId = taskId,
            )
        }.sortedWith(compareBy<ProbeLatency> { it.targetId ?: Long.MAX_VALUE }.thenBy { it.target })
    }

    suspend fun history(
        origin: String,
        panel: ProbeKind,
        nodeId: String,
        range: ProbeHistoryRange,
        kind: ProbeHistoryKind,
        endAt: Long,
        knownTargetNames: Map<Long, String> = emptyMap(),
        auth: ProbeCredential? = null,
    ): ProbeHistory = panelRequest {
        if (panel == ProbeKind.CFSM) {
            // CFSM's /api/history/all returns both resource and latency columns in a single payload;
            // decode rows as JsonObject so explicit JSON `null` timeouts stay distinct from omitted keys.
            val response = read<List<JsonObject>>(
                HttpRequest(
                    url = "$origin/api/history/all?id=${nodeId.urlEncode()}&hours=${range.hours}",
                    headers = turnstileVerifiedHeaders(origin, endAt),
                ),
                cfsm = true,
            )
            return@panelRequest ProbeHistory(
                endAt = endAt,
                resources = response.mapNotNull(::cfsmResourceRecord).sortedBy { it.timestamp },
                latency = cfsmLatencyHistory(response, knownTargetNames),
            )
        }
        val headers = authHeaders(auth)
        try {
            when (kind) {
                ProbeHistoryKind.RESOURCES -> when (panel) {
                    ProbeKind.KOMARI, ProbeKind.LITE -> {
                        val response = read<KomariLoadResponse>(
                            HttpRequest(
                                url = "$origin/api/records/load?uuid=${nodeId.urlEncode()}&hours=${range.hours}",
                                headers = headers,
                            ),
                        )
                        ProbeHistory(
                            endAt = endAt,
                            resources = response.data.records.orEmpty().mapNotNull(KomariLoadRecord::toResourceRecord).sortedBy { it.timestamp },
                        )
                    }

                    ProbeKind.MONITOR -> {
                        val response = read<MonitorHistoryResponse>(
                            HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=${range.hours}&points=$MONITOR_HISTORY_POINTS&series=metrics"),
                        )
                        val intervalMillis = response.step?.takeIf { it > 0L }?.times(1_000L)
                            ?: monitorDefaultBucketMillis(range)
                        ProbeHistory(
                            endAt = endAt,
                            resources = response.metrics.map(MonitorResourceRecord::toResourceRecord).sortedBy { it.timestamp },
                            resourceIntervalMillis = intervalMillis,
                        )
                    }

                    ProbeKind.CFSM -> error("Handled above")
                }

                ProbeHistoryKind.LATENCY -> when (panel) {
                    ProbeKind.KOMARI, ProbeKind.LITE -> ProbeHistory(
                        endAt,
                        latency = komariLatencyHistory(origin, nodeId, range, headers),
                    )

                    ProbeKind.MONITOR -> {
                        val response = read<MonitorLatency>(
                            HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=${range.hours}&points=$MONITOR_HISTORY_POINTS&series=ping"),
                        )
                        val intervalMillis = response.step?.takeIf { it > 0L }?.times(1_000L)
                            ?: monitorDefaultBucketMillis(range)
                        val latency = response.ping.groupBy { it.taskId }.map { (id, points) ->
                            val key = id.toString()
                            ProbeLatencyHistory(
                                targetId = id,
                                name = response.probes[key].orEmpty().ifBlank { key },
                                records = points.map {
                                    ProbeLatencyRecord(Instant.fromEpochSeconds(it.timestamp).toEpochMilliseconds(), it.latency?.takeIf { value -> value >= 0 })
                                }.sortedBy { it.timestamp },
                                intervalMillis = intervalMillis,
                                lossPercent = response.loss?.let { it[key] ?: 0.0 }?.finitePercent(),
                            )
                        }.sortedBy { it.targetId }
                        ProbeHistory(endAt, latency = latency)
                    }

                    ProbeKind.CFSM -> error("Handled above")
                }
            }
        } catch (failure: ProbeException) {
            // On public Lite sites with hidden nodes, an expired session or revoked API key makes
            // `/api/records/load` and `common:getRecords` return HTTP 400 / RPC -32602 (InvalidParams)
            // rather than 401 so hidden node UUIDs are not disclosed. Probe `common:getMe` to separate
            // expired credentials (ACCESS) from an actually incompatible endpoint (UNSUPPORTED).
            if (panel == ProbeKind.LITE && auth != null && failure.error == ProbeError.UNSUPPORTED) {
                try {
                    verifyLiteAuth(origin, auth, ProbeError.ACCESS)
                } catch (authCheckFailure: ProbeException) {
                    if (authCheckFailure.error == ProbeError.ACCESS || authCheckFailure.error == ProbeError.CHALLENGE) {
                        throw authCheckFailure
                    }
                } catch (_: SerializationException) {
                    // Keep the original UNSUPPORTED classification when `common:getMe` cannot be decoded.
                } catch (_: SiteException) {
                    // Keep the original UNSUPPORTED classification on transient probe errors.
                }
            }
            throw failure
        }
    }

    private suspend fun komariLatencyHistory(
        origin: String,
        nodeId: String,
        range: ProbeHistoryRange,
        headers: Map<String, String> = emptyMap(),
    ): List<ProbeLatencyHistory> {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", 1)
            put("method", "common:getRecords")
            put(
                "params",
                buildJsonObject {
                    put("uuid", nodeId)
                    put("type", "ping")
                    put("hours", range.hours)
                    put("maxCount", 1_440)
                },
            )
        }
        val response = read<KomariPingResponse>(
            HttpRequest(
                url = "$origin/api/rpc2",
                method = "POST",
                headers = headers,
                body = HttpBody.Text(body.toString()),
            ),
        )
        val result = response.result ?: throw komariFailure(response.error)
        val taskList = result.tasks.orEmpty()
        val tasks = taskList.associateBy { it.id }
        // Preserve upstream task weight ordering returned in `tasks`; unknown IDs follow sorted ascending.
        val taskOrder = taskList.mapIndexed { index, task -> task.id to index }.toMap()
        return result.records.groupBy { it.taskId }.map { (id, points) ->
            val task = tasks[id]
            ProbeLatencyHistory(
                targetId = id,
                name = task?.name.orEmpty().ifBlank { id.toString() },
                records = points.mapNotNull { point ->
                    Instant.parseOrNull(point.time)?.let {
                        ProbeLatencyRecord(it.toEpochMilliseconds(), point.value.toLatencyMillis())
                    }
                }.sortedBy { it.timestamp },
                intervalMillis = task?.interval?.takeIf { it > 0 }?.times(1_000),
                lossPercent = task?.loss?.finitePercent(),
            )
        }.sortedWith(compareBy<ProbeLatencyHistory> { taskOrder[it.targetId] ?: Int.MAX_VALUE }.thenBy { it.targetId })
    }

    private fun cfsmResourceRecord(row: JsonObject): ProbeResourceRecord? {
        val epochMillis = row["timestamp"]?.asLongValue()?.let(::normalizeEpochMillis) ?: return null
        return ProbeResourceRecord(
            timestamp = epochMillis,
            cpuPercent = row["cpu"]?.asDoubleValue()?.finitePercent(),
            memoryBytes = row["ram_used"]?.asDoubleValue()?.mbToBytes(),
            diskBytes = row["disk_used"]?.asDoubleValue()?.mbToBytes(),
            downloadBytesPerSecond = row["net_in_speed"]?.asLongValue()?.takeIf { it >= 0L },
            uploadBytesPerSecond = row["net_out_speed"]?.asLongValue()?.takeIf { it >= 0L },
        )
    }

    private fun cfsmLatencyHistory(
        rows: List<JsonObject>,
        customNames: Map<Long, String>,
    ): List<ProbeLatencyHistory> {
        val sortedRows = rows.mapNotNull { row ->
            row["timestamp"]?.asLongValue()?.let(::normalizeEpochMillis)?.let { ts -> ts to row }
        }.sortedBy { it.first }
        if (sortedRows.isEmpty()) return emptyList()
        return CFSM_CARRIERS.mapNotNull { carrier ->
            // Upstream CFSM uses explicit JSON `null` for configured timeouts, and omits the key or
            // emits `false` when a carrier is unconfigured or disabled.
            val hasConfiguredSignal = sortedRows.any { (_, row) ->
                val pingElem = row[carrier.pingField]
                pingElem is JsonNull ||
                    pingElem.asLatencyMillis() != null ||
                    row[carrier.lossField].asLossPercent() != null
            }
            if (!hasConfiguredSignal) return@mapNotNull null
            val records = sortedRows.mapNotNull { (ts, row) ->
                val pingElem = row[carrier.pingField]
                if (pingElem.isExplicitFalse()) return@mapNotNull null
                val ms = pingElem.asLatencyMillis()
                val loss = row[carrier.lossField].asLossPercent()
                if (ms == null && loss == null && pingElem !is JsonNull) return@mapNotNull null
                ProbeLatencyRecord(ts, ms)
            }
            if (records.isEmpty()) return@mapNotNull null
            ProbeLatencyHistory(
                targetId = carrier.id,
                name = customNames[carrier.id]?.trim()?.takeIf { it.isNotEmpty() } ?: carrier.label,
                records = records,
                intervalMillis = null,
            )
        }
    }

    private suspend fun <T : Any> panelRequest(fetch: suspend () -> T): T = withTimeoutOrNull(15_000) {
        try {
            fetch()
        } catch (_: SerializationException) {
            throw ProbeException(ProbeError.UNSUPPORTED)
        } catch (_: SiteException) {
            throw ProbeException(ProbeError.NETWORK)
        }
    } ?: throw ProbeException(ProbeError.NETWORK)

    private suspend fun komariNodes(origin: String): List<ProbeNode> {
        val nodes = read<KomariNodes>(HttpRequest("$origin/api/nodes")).data
        if (nodes.isEmpty()) return emptyList()
        val status = read<KomariLatest>(
            HttpRequest(
                url = "$origin/api/rpc2",
                method = "POST",
                body = HttpBody.Text("""{"jsonrpc":"2.0","method":"common:getNodesLatestStatus","id":1}"""),
            ),
        )
        val reports = status.result ?: throw komariFailure(status.error)
        return nodes
            .filterNot { it.hidden == true }
            .mapIndexed { index, node ->
                index to buildKomariNode(
                    nodeId = node.id,
                    node = node,
                    report = reports[node.id],
                    route = null,
                )
            }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }
    }

    private suspend fun liteNodes(
        origin: String,
        auth: ProbeCredential?,
        verifyAuth: Boolean,
    ): List<ProbeNode> {
        if (auth != null && verifyAuth) {
            verifyLiteAuth(origin, auth, ProbeError.ACCESS)
        }
        val headers = authHeaders(auth)
        val nodesResp = read<LiteThemeNodesResponse>(
            HttpRequest(
                url = "$origin/api/rpc2",
                method = "POST",
                headers = headers,
                body = HttpBody.Text("""{"jsonrpc":"2.0","method":"common:getNodes","id":1}"""),
            ),
        )
        val nodesById = nodesResp.result ?: throw komariFailure(nodesResp.error)
        if (nodesById.isEmpty()) return emptyList()
        val status = read<KomariLatest>(
            HttpRequest(
                url = "$origin/api/rpc2",
                method = "POST",
                headers = headers,
                body = HttpBody.Text("""{"jsonrpc":"2.0","method":"common:getNodesLatestStatus","id":1}"""),
            ),
        )
        val reports = status.result ?: throw komariFailure(status.error)
        val routesByClient = fetchLiteReturnRoutes(origin, headers)
        return nodesById.entries
            .asSequence()
            .filter { (_, node) -> auth != null || node.hidden != true }
            .map { (mapKey, node) ->
                val nodeId = node.id?.trim()?.takeIf { it.isNotEmpty() } ?: mapKey
                buildKomariNode(
                    nodeId = nodeId,
                    node = node.toKomariNode(nodeId),
                    report = reports[nodeId],
                    route = routesByClient[nodeId],
                )
            }
            .sortedWith(compareBy<ProbeNode> { it.weight }.thenBy { it.name.lowercase() }.thenBy { it.id })
            .toList()
    }

    private suspend fun fetchLiteReturnRoutes(
        origin: String,
        headers: Map<String, String>,
    ): Map<String, LitePublicReturnRoute> {
        val response = try {
            read<LitePublicReturnRoutesResponse>(
                HttpRequest(
                    url = "$origin/api/rpc2",
                    method = "POST",
                    headers = headers,
                    body = HttpBody.Text("""{"jsonrpc":"2.0","method":"public:getPublicReturnRoutes","id":1}"""),
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ProbeException) {
            if (failure.error == ProbeError.ACCESS || failure.error == ProbeError.CHALLENGE) throw failure
            return emptyMap()
        } catch (_: SerializationException) {
            return emptyMap()
        } catch (_: SiteException) {
            return emptyMap()
        }
        val items = response.result ?: return when (response.error?.code) {
            -32040, -32041 -> throw ProbeException(ProbeError.ACCESS)
            else -> emptyMap()
        }
        return buildMap {
            items.forEach { item ->
                val clientId = item.client.trim()
                if (clientId.isNotEmpty()) put(clientId, item)
            }
        }
    }

    private fun buildKomariNode(
        nodeId: String,
        node: KomariNode,
        report: KomariReport?,
        route: LitePublicReturnRoute?,
    ): ProbeNode {
        // Komari and Lite's `connections` already represent the total (TCP + UDP); only fall back to `connections_udp` when absent.
        val totalConnections = report?.connections?.takeIf { it >= 0 }
            ?: report?.connectionsUdp?.takeIf { it >= 0 }
        val effectiveTrafficLimit = node.effectiveTrafficLimit?.takeIf { it > 0L }
            ?: node.trafficLimit?.takeIf { it > 0L }
        val effectiveTrafficType = node.effectiveTrafficType?.trim()?.takeIf { it.isNotEmpty() }
            ?: node.trafficLimitType
        val plan = buildPlan(
            expiresAtMillis = parseDateMillis(node.expiredAt),
            price = node.price?.finiteOrNull(),
            currency = node.currency,
            billingCycle = node.billingCycle?.asScalarString(),
            trafficLimitBytes = effectiveTrafficLimit,
            trafficMode = effectiveTrafficType,
            trafficResetDay = node.trafficResetDay?.takeIf { it in 1..31 },
        )
        val taskRouteLines = buildMap<Long, String> {
            route?.tasks.orEmpty().forEach { task ->
                val line = task.line.trim()
                if (task.pingTaskId > 0L && line.isNotEmpty() && task.pingTaskId !in this) {
                    put(task.pingTaskId, line)
                }
            }
        }
        val returnRouteLines = route?.lines.orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val suspectedBlocked = route?.suspectedBlocked == true
        return ProbeNode(
            id = nodeId,
            name = node.name,
            region = node.region?.trim()?.takeIf { it.isNotEmpty() },
            group = node.group?.trim()?.takeIf { it.isNotEmpty() },
            online = report?.online,
            sampledAt = report?.time?.let(Instant::parseOrNull)?.toEpochMilliseconds(),
            cpuPercent = report?.cpu?.finitePercent(),
            memoryUsed = report?.memoryUsed?.takeIf { it >= 0L },
            memoryTotal = report?.memoryTotal?.takeIf { it > 0L } ?: node.memoryTotal?.takeIf { it > 0L },
            diskUsed = report?.diskUsed?.takeIf { it >= 0L },
            diskTotal = report?.diskTotal?.takeIf { it > 0L } ?: node.diskTotal?.takeIf { it > 0L },
            downloadRate = report?.downloadRate?.takeIf { it >= 0L },
            uploadRate = report?.uploadRate?.takeIf { it >= 0L },
            latencies = report?.ping.orEmpty().entries.map { (id, measurement) ->
                val numericId = id.toLongOrNull()
                Triple(
                    numericId,
                    id,
                    ProbeLatency(
                        target = measurement.name.ifBlank { id },
                        milliseconds = measurement.latest?.toLatencyMillis(),
                        lossPercent = measurement.loss?.finitePercent(),
                        targetId = numericId,
                        routeLine = numericId?.let(taskRouteLines::get),
                    ),
                )
            }.sortedWith(compareBy<Triple<Long?, String, ProbeLatency>> { it.first ?: Long.MAX_VALUE }.thenBy { it.second })
                .map { it.third },
            weight = node.weight ?: 0,
            os = node.os?.trim()?.takeIf { it.isNotEmpty() },
            cpuName = node.cpuName?.trim()?.takeIf { it.isNotEmpty() },
            cpuCores = node.cpuCores?.takeIf { it > 0 },
            virtualization = node.virtualization?.trim()?.takeIf { it.isNotEmpty() },
            arch = node.arch?.trim()?.takeIf { it.isNotEmpty() },
            swapUsed = report?.swapUsed?.takeIf { it >= 0L },
            swapTotal = report?.swapTotal?.takeIf { it > 0L } ?: node.swapTotal?.takeIf { it > 0L },
            netTotalIn = report?.netTotalDown?.takeIf { it >= 0L },
            netTotalOut = report?.netTotalUp?.takeIf { it >= 0L },
            load1 = report?.load1?.finiteNonNegative(),
            load5 = report?.load5?.finiteNonNegative(),
            load15 = report?.load15?.finiteNonNegative(),
            uptimeSeconds = report?.uptime?.takeIf { it > 0L },
            processCount = report?.processCount?.takeIf { it >= 0 },
            connectionCount = totalConnections,
            trafficIn = report?.netTotalDown?.takeIf { it >= 0L },
            trafficOut = report?.netTotalUp?.takeIf { it >= 0L },
            tags = ProbePlan.parseTags(node.tags),
            remark = node.publicRemark?.trim()?.takeIf { it.isNotEmpty() },
            plan = plan,
            bandwidth = node.bandwidth?.trim()?.takeIf { it.isNotEmpty() },
            returnRouteLines = returnRouteLines,
            suspectedBlocked = suspectedBlocked,
            suspectedBlockedHighConfidence = suspectedBlocked && route.highConfidence,
        )
    }

    private fun authHeaders(auth: ProbeCredential?): Map<String, String> = when (auth?.mode) {
        ProbeAuthMode.SESSION -> mapOf("Cookie" to "session_token=${auth.secret}")
        ProbeAuthMode.API_KEY -> mapOf("Authorization" to "Bearer ${auth.secret}")
        ProbeAuthMode.PUBLIC, null -> emptyMap()
    }

    private suspend fun monitorNodes(origin: String): List<ProbeNode> =
        read<MonitorNodes>(HttpRequest("$origin/api/nodes")).nodes
            .mapIndexed { index, node -> index to node.toNode() }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }

    private suspend fun cfsmSnapshot(origin: String, nowMillis: Long): FetchedSnapshot {
        val response = read<CfsmServersResponse>(
            HttpRequest("$origin/api/servers", headers = turnstileVerifiedHeaders(origin, nowMillis)),
            cfsm = true,
        )
        val visibility = response.sysConfig
        val visibleServers = response.servers
            .map { raw -> raw to json.decodeFromJsonElement<CfsmServer>(raw) }
            .filterNot { (_, server) -> server.isHidden?.asScalarString() == "1" || server.isHidden?.asBooleanValue() == true }
        // Always populate every carrier ID with either the configured custom name or its default
        // label so clearing a custom name in sysConfig immediately resets cached history labels.
        val resolvedNames = CFSM_CARRIERS.associate { carrier ->
            carrier.id to (carrier.customName(visibility)?.trim()?.takeIf { it.isNotEmpty() } ?: carrier.label)
        }
        val nodes = visibleServers
            .mapIndexed { index, (raw, server) -> index to server.toNode(raw, nowMillis, visibility) }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }
        return FetchedSnapshot(nodes, resolvedNames)
    }

    private fun komariFailure(error: RpcError?): ProbeException = ProbeException(
        when (error?.code) {
            -32040, -32041 -> ProbeError.ACCESS
            -32603 -> ProbeError.NETWORK
            else -> ProbeError.UNSUPPORTED
        },
    )

    private suspend inline fun <reified T> read(request: HttpRequest, cfsm: Boolean = false): T {
        val response = http.execute(request.copy(headers = request.headers + ("Cache-Control" to "no-cache, no-store")))
        if (response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true ||
            (cfsm && response.isCloudflareChallengePage())
        ) {
            throw ProbeException(ProbeError.CHALLENGE)
        }
        when (response.code) {
            401 -> throw ProbeException(ProbeError.ACCESS)

            403 -> {
                val error = when {
                    cfsm && response.isTurnstileVerificationFailure() -> ProbeError.TURNSTILE_REQUIRED
                    response.body.contains("turnstile", ignoreCase = true) -> ProbeError.CHALLENGE
                    else -> ProbeError.ACCESS
                }
                throw ProbeException(error)
            }

            408, 429, in 500..599 -> throw ProbeException(ProbeError.NETWORK)
        }
        if (!response.isSuccessful) throw ProbeException(ProbeError.UNSUPPORTED)
        return json.decodeFromString(response.body)
    }

    private suspend fun turnstileVerifiedHeaders(origin: String, nowMillis: Long): Map<String, String> =
        turnstileMutex.withLock {
            val credential = turnstileCredentials[origin] ?: return@withLock emptyMap()
            if (credential.expiresAtMillis <= nowMillis) {
                turnstileCredentials.remove(origin)
                emptyMap()
            } else {
                mapOf("X-Turnstile-Verified" to credential.value)
            }
        }

    private fun HttpResponse.isTurnstileVerificationFailure(): Boolean {
        val payload = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return false
        val error = (payload["error"] as? JsonPrimitive)?.contentOrNull ?: return false
        return error.contains("turnstile", ignoreCase = true)
    }

    private fun HttpResponse.isCloudflareChallengePage(): Boolean {
        val html = header("content-type")?.contains("text/html", ignoreCase = true) == true ||
            body.trimStart().startsWith('<')
        return html && (
            body.contains("cf-chl-", ignoreCase = true) ||
                body.contains("cdn-cgi/challenge-platform", ignoreCase = true) ||
                (body.contains("turnstile", ignoreCase = true) && body.contains("cloudflare", ignoreCase = true))
            )
    }

    @Serializable
    private data class KomariNodes(val data: List<KomariNode>)

    @Serializable
    private data class KomariNode(
        @SerialName("uuid") val id: String,
        val name: String,
        val region: String? = null,
        val group: String? = null,
        val os: String? = null,
        @SerialName("cpu_name") val cpuName: String? = null,
        @SerialName("cpu_cores") val cpuCores: Int? = null,
        val virtualization: String? = null,
        val arch: String? = null,
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("swap_total") val swapTotal: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        val weight: Int? = null,
        val hidden: Boolean? = null,
        val tags: String? = null,
        @SerialName("public_remark") val publicRemark: String? = null,
        val bandwidth: String? = null,
        @SerialName("expired_at") val expiredAt: String? = null,
        val price: Double? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("traffic_limit") val trafficLimit: Long? = null,
        @SerialName("traffic_limit_type") val trafficLimitType: String? = null,
        @SerialName("effective_traffic_limit") val effectiveTrafficLimit: Long? = null,
        @SerialName("effective_traffic_type") val effectiveTrafficType: String? = null,
        @SerialName("traffic_reset_day") val trafficResetDay: Int? = null,
    )

    @Serializable
    private data class LiteThemeNodesResponse(
        val result: Map<String, LiteThemeNode>? = null,
        val error: RpcError? = null,
    )

    @Serializable
    private data class LiteThemeNode(
        @SerialName("uuid") val id: String? = null,
        val name: String,
        val region: String? = null,
        val group: String? = null,
        val os: String? = null,
        @SerialName("cpu_name") val cpuName: String? = null,
        @SerialName("cpu_cores") val cpuCores: Int? = null,
        val virtualization: String? = null,
        val arch: String? = null,
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("swap_total") val swapTotal: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        val weight: Int? = null,
        val hidden: Boolean? = null,
        val tags: String? = null,
        @SerialName("public_remark") val publicRemark: String? = null,
        val bandwidth: String? = null,
        @SerialName("expired_at") val expiredAt: String? = null,
        val price: Double? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("traffic_limit") val trafficLimit: Long? = null,
        @SerialName("traffic_limit_type") val trafficLimitType: String? = null,
        @SerialName("effective_traffic_limit") val effectiveTrafficLimit: Long? = null,
        @SerialName("effective_traffic_type") val effectiveTrafficType: String? = null,
        @SerialName("traffic_reset_day") val trafficResetDay: Int? = null,
    ) {
        fun toKomariNode(resolvedId: String) = KomariNode(
            id = resolvedId,
            name = name,
            region = region,
            group = group,
            os = os,
            cpuName = cpuName,
            cpuCores = cpuCores,
            virtualization = virtualization,
            arch = arch,
            memoryTotal = memoryTotal,
            swapTotal = swapTotal,
            diskTotal = diskTotal,
            weight = weight,
            hidden = hidden,
            tags = tags,
            publicRemark = publicRemark,
            bandwidth = bandwidth,
            expiredAt = expiredAt,
            price = price,
            currency = currency,
            billingCycle = billingCycle,
            trafficLimit = trafficLimit,
            trafficLimitType = trafficLimitType,
            effectiveTrafficLimit = effectiveTrafficLimit,
            effectiveTrafficType = effectiveTrafficType,
            trafficResetDay = trafficResetDay,
        )
    }

    @Serializable
    private data class LitePublicReturnRoutesResponse(
        val result: List<LitePublicReturnRoute>? = null,
        val error: RpcError? = null,
    )

    @Serializable
    private data class LitePublicReturnRoute(
        val client: String = "",
        val lines: List<String>? = null,
        val tasks: List<LitePublicReturnRouteTask>? = null,
        @SerialName("suspected_blocked") val suspectedBlocked: Boolean = false,
        @SerialName("high_confidence") val highConfidence: Boolean = false,
    )

    @Serializable
    private data class LitePublicReturnRouteTask(
        @SerialName("ping_task_id") val pingTaskId: Long = 0L,
        val line: String = "",
    )

    @Serializable
    private data class LiteApiError(
        val message: String? = null,
    )

    @Serializable
    private data class LiteMeResponse(
        val result: LiteMeResult? = null,
        val error: RpcError? = null,
    )

    @Serializable
    private data class LiteMeResult(
        @SerialName("logged_in") val loggedIn: Boolean = false,
        val username: String? = null,
        @SerialName("sso_id") val ssoId: String? = null,
        @SerialName("sso_type") val ssoType: String? = null,
    ) {
        // Lite's `common:getMe` accepts per-node agent bearer tokens as `PrincipalAgent` with
        // `logged_in: true` and `sso_type = sso_id = username = "client"`, which lacks admin access.
        fun isAgentPrincipal(): Boolean =
            ssoType.equals("client", ignoreCase = true) ||
                (ssoId.equals("client", ignoreCase = true) && username.equals("client", ignoreCase = true))
    }

    @Serializable
    private data class KomariLatest(
        val result: Map<String, KomariReport>? = null,
        val error: RpcError? = null,
    )

    @Serializable
    private data class RpcError(val code: Int)

    @Serializable
    private data class KomariReport(
        val online: Boolean? = null,
        val time: String? = null,
        val cpu: Double? = null,
        @SerialName("ram") val memoryUsed: Long? = null,
        @SerialName("ram_total") val memoryTotal: Long? = null,
        @SerialName("swap") val swapUsed: Long? = null,
        @SerialName("swap_total") val swapTotal: Long? = null,
        @SerialName("disk") val diskUsed: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        @SerialName("net_in") val downloadRate: Long? = null,
        @SerialName("net_out") val uploadRate: Long? = null,
        @SerialName("net_total_down") val netTotalDown: Long? = null,
        @SerialName("net_total_up") val netTotalUp: Long? = null,
        @SerialName("load") val load1: Double? = null,
        val load5: Double? = null,
        val load15: Double? = null,
        val uptime: Long? = null,
        @SerialName("process") val processCount: Int? = null,
        val connections: Int? = null,
        @SerialName("connections_udp") val connectionsUdp: Int? = null,
        val ping: Map<String, KomariPing>? = null,
    )

    @Serializable
    private data class KomariPing(
        val name: String = "",
        val latest: Double? = null,
        val loss: Double? = null,
    )

    @Serializable
    private data class KomariLoadResponse(val data: KomariLoadData)

    @Serializable
    private data class KomariLoadData(val records: List<KomariLoadRecord>?)

    @Serializable
    private data class KomariLoadRecord(
        val time: String,
        val cpu: Double? = null,
        val ram: Long? = null,
        val disk: Long? = null,
        @SerialName("net_in") val downloadRate: Long? = null,
        @SerialName("net_out") val uploadRate: Long? = null,
    ) {
        fun toResourceRecord(): ProbeResourceRecord? {
            val timestamp = Instant.parseOrNull(time)?.toEpochMilliseconds() ?: return null
            return ProbeResourceRecord(
                timestamp,
                cpu?.finitePercent(),
                ram?.takeIf { it >= 0 },
                disk?.takeIf { it >= 0 },
                downloadRate?.takeIf { it >= 0 },
                uploadRate?.takeIf { it >= 0 },
            )
        }
    }

    @Serializable
    private data class KomariPingResponse(val result: KomariPingData? = null, val error: RpcError? = null)

    @Serializable
    private data class KomariPingData(val records: List<KomariPingRecord>, val tasks: List<KomariPingTask>? = null)

    @Serializable
    private data class KomariPingRecord(@SerialName("task_id") val taskId: Long, val time: String, val value: Double)

    @Serializable
    private data class KomariPingTask(
        val id: Long,
        val name: String,
        val interval: Long? = null,
        val loss: Double? = null,
    )

    @Serializable
    private data class MonitorHistoryResponse(val metrics: List<MonitorResourceRecord>, val step: Long? = null)

    @Serializable
    private data class MonitorResourceRecord(
        @SerialName("ts") val timestamp: Long,
        val cpu: Double? = null,
        @SerialName("mem_used") val memoryUsed: Long? = null,
        @SerialName("disk_used") val diskUsed: Long? = null,
        @SerialName("net_rx") val downloadRate: Long? = null,
        @SerialName("net_tx") val uploadRate: Long? = null,
    ) {
        fun toResourceRecord() = ProbeResourceRecord(
            Instant.fromEpochSeconds(timestamp).toEpochMilliseconds(),
            cpu?.finitePercent(),
            memoryUsed?.takeIf { it >= 0 },
            diskUsed?.takeIf { it >= 0 },
            downloadRate?.takeIf { it >= 0 },
            uploadRate?.takeIf { it >= 0 },
        )
    }

    @Serializable
    private data class MonitorLatency(
        val ping: List<MonitorPing>,
        val probes: Map<String, String> = emptyMap(),
        val loss: Map<String, Double>? = null,
        val step: Long? = null,
    )

    @Serializable
    private data class MonitorPing(
        @SerialName("task_id") val taskId: Long,
        @SerialName("ts") val timestamp: Long,
        val latency: Int? = null,
    )

    @Serializable
    private data class MonitorNodes(val nodes: List<MonitorNode>)

    @Serializable
    private data class MonitorNode(
        val id: Long,
        val name: String,
        val country: String? = null,
        val group: String? = null,
        val sort: Int? = null,
        val online: Boolean,
        @SerialName("last_seen") val lastSeen: Long = 0,
        val os: String? = null,
        @SerialName("cpu_name") val cpuName: String? = null,
        @SerialName("cpu_cores") val cpuCores: Int? = null,
        val virt: String? = null,
        val arch: String? = null,
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("swap_total") val swapTotal: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        @SerialName("total_rx") val totalRx: Long? = null,
        @SerialName("total_tx") val totalTx: Long? = null,
        @SerialName("public_remark") val publicRemark: String? = null,
        @SerialName("expires_at") val expiresAt: JsonElement? = null,
        val price: Double? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("traffic_limit") val trafficLimit: Long? = null,
        @SerialName("traffic_mode") val trafficMode: String? = null,
        @SerialName("traffic_reset_day") val trafficResetDay: Int? = null,
        @SerialName("month_rx") val monthRx: Long? = null,
        @SerialName("month_tx") val monthTx: Long? = null,
        val metrics: MonitorMetrics? = null,
    ) {
        fun toNode(): ProbeNode {
            val totalConnections = when {
                metrics?.tcp != null || metrics?.udp != null -> (metrics.tcp ?: 0) + (metrics.udp ?: 0)
                else -> null
            }
            val plan = buildPlan(
                expiresAtMillis = parseDateMillis(expiresAt?.asScalarString()),
                price = price?.finiteOrNull(),
                currency = currency,
                billingCycle = billingCycle?.asScalarString(),
                trafficLimitBytes = trafficLimit?.takeIf { it > 0L },
                trafficMode = trafficMode,
                trafficResetDay = trafficResetDay?.takeIf { it in 1..31 },
            )
            return ProbeNode(
                id = id.toString(),
                name = name,
                region = country?.trim()?.takeIf { it.isNotEmpty() },
                group = group?.trim()?.takeIf { it.isNotEmpty() },
                online = online,
                sampledAt = lastSeen.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it).toEpochMilliseconds() },
                cpuPercent = metrics?.cpu?.finitePercent(),
                memoryUsed = metrics?.memoryUsed?.takeIf { it >= 0L },
                memoryTotal = metrics?.memoryTotal?.takeIf { it > 0L } ?: memoryTotal?.takeIf { it > 0L },
                diskUsed = metrics?.diskUsed?.takeIf { it >= 0L },
                diskTotal = metrics?.diskTotal?.takeIf { it > 0L } ?: diskTotal?.takeIf { it > 0L },
                downloadRate = metrics?.downloadRate?.takeIf { it >= 0L },
                uploadRate = metrics?.uploadRate?.takeIf { it >= 0L },
                weight = sort ?: 0,
                os = os?.trim()?.takeIf { it.isNotEmpty() },
                cpuName = cpuName?.trim()?.takeIf { it.isNotEmpty() },
                cpuCores = cpuCores?.takeIf { it > 0 },
                virtualization = virt?.trim()?.takeIf { it.isNotEmpty() },
                arch = arch?.trim()?.takeIf { it.isNotEmpty() },
                swapUsed = metrics?.swapUsed?.takeIf { it >= 0L },
                swapTotal = metrics?.swapTotal?.takeIf { it > 0L } ?: swapTotal?.takeIf { it > 0L },
                netTotalIn = metrics?.totalRx?.takeIf { it >= 0L } ?: totalRx?.takeIf { it >= 0L },
                netTotalOut = metrics?.totalTx?.takeIf { it >= 0L } ?: totalTx?.takeIf { it >= 0L },
                load1 = metrics?.load?.getOrNull(0)?.finiteNonNegative(),
                load5 = metrics?.load?.getOrNull(1)?.finiteNonNegative(),
                load15 = metrics?.load?.getOrNull(2)?.finiteNonNegative(),
                uptimeSeconds = metrics?.uptime?.takeIf { it > 0L },
                processCount = metrics?.procs?.takeIf { it >= 0 },
                connectionCount = totalConnections?.takeIf { it >= 0 },
                trafficIn = monthRx?.takeIf { it >= 0L },
                trafficOut = monthTx?.takeIf { it >= 0L },
                remark = publicRemark?.trim()?.takeIf { it.isNotEmpty() },
                plan = plan,
            )
        }
    }

    @Serializable
    private data class MonitorMetrics(
        val cpu: Double? = null,
        @SerialName("mem_used") val memoryUsed: Long? = null,
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("swap_used") val swapUsed: Long? = null,
        @SerialName("swap_total") val swapTotal: Long? = null,
        @SerialName("disk_used") val diskUsed: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        @SerialName("net_rx") val downloadRate: Long? = null,
        @SerialName("net_tx") val uploadRate: Long? = null,
        @SerialName("total_rx") val totalRx: Long? = null,
        @SerialName("total_tx") val totalTx: Long? = null,
        val load: List<Double>? = null,
        val uptime: Long? = null,
        val procs: Int? = null,
        val tcp: Int? = null,
        val udp: Int? = null,
    )

    @Serializable
    private data class CfsmConfigResponse(
        @SerialName("turnstile_enabled") val turnstileEnabled: Boolean? = null,
        @SerialName("turnstile_site_key") val turnstileSiteKey: String? = null,
        @SerialName("turnstile_verified") val turnstileVerified: String? = null,
    )

    @Serializable
    private data class CfsmServersResponse(
        val servers: List<JsonObject>,
        val sysConfig: CfsmSysConfig? = null,
    )

    @Serializable
    private data class CfsmSysConfig(
        @SerialName("show_price") val showPrice: JsonElement? = null,
        @SerialName("show_expire") val showExpire: JsonElement? = null,
        @SerialName("show_tf") val showTraffic: JsonElement? = null,
        @SerialName("show_three_net_details") val showThreeNetDetails: JsonElement? = null,
        @SerialName("custom_ct_name") val customCtName: String? = null,
        @SerialName("custom_cu_name") val customCuName: String? = null,
        @SerialName("custom_cm_name") val customCmName: String? = null,
        @SerialName("custom_bd_name") val customBdName: String? = null,
        @SerialName("node_1_name") val node1Name: String? = null,
        @SerialName("node_2_name") val node2Name: String? = null,
        @SerialName("node_3_name") val node3Name: String? = null,
        @SerialName("node_4_name") val node4Name: String? = null,
    )

    @Serializable
    private data class CfsmServer(
        val id: String,
        val name: String,
        val region: String? = null,
        @SerialName("server_group") val serverGroup: String? = null,
        val os: String? = null,
        val arch: String? = null,
        @SerialName("cpu_info") val cpuInfo: String? = null,
        @SerialName("cpu_cores") val cpuCores: JsonElement? = null,
        @SerialName("sort_order") val sortOrder: JsonElement? = null,
        @SerialName("is_hidden") val isHidden: JsonElement? = null,
        // Decode numeric telemetry via JsonElement so a single malformed or overflowed literal (e.g. 1e309)
        // degrades that metric to null instead of failing the entire panel refresh.
        val cpu: JsonElement? = null,
        @SerialName("load_avg") val loadAvg: String? = null,
        @SerialName("ram_total") val ramTotalMb: JsonElement? = null,
        @SerialName("ram_used") val ramUsedMb: JsonElement? = null,
        @SerialName("swap_total") val swapTotalMb: JsonElement? = null,
        @SerialName("swap_used") val swapUsedMb: JsonElement? = null,
        @SerialName("disk_total") val diskTotalMb: JsonElement? = null,
        @SerialName("disk_used") val diskUsedMb: JsonElement? = null,
        @SerialName("net_in_speed") val netInSpeed: JsonElement? = null,
        @SerialName("net_out_speed") val netOutSpeed: JsonElement? = null,
        @SerialName("net_rx") val netRx: JsonElement? = null,
        @SerialName("net_tx") val netTx: JsonElement? = null,
        val processes: JsonElement? = null,
        @SerialName("boot_time") val bootTime: JsonElement? = null,
        @SerialName("last_updated") val lastUpdated: JsonElement? = null,
        val price: JsonElement? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("expire_date") val expireDate: String? = null,
        @SerialName("traffic_limit") val trafficLimitGb: JsonElement? = null,
        @SerialName("traffic_calc_type") val trafficCalcType: String? = null,
        @SerialName("reset_day") val resetDay: JsonElement? = null,
        @SerialName("net_rx_monthly") val netRxMonthly: JsonElement? = null,
        @SerialName("net_tx_monthly") val netTxMonthly: JsonElement? = null,
        val ping: List<JsonObject>? = null,
        val loss: List<JsonObject>? = null,
        val tags: String? = null,
    ) {
        fun toNode(raw: JsonObject, nowMillis: Long, visibility: CfsmSysConfig?): ProbeNode {
            val sampled = lastUpdated?.asLongValue()?.let(::normalizeEpochMillis)
            // Upstream CFSM counts missing or stale timestamps as offline; also reject timestamps far in the future.
            val online = sampled != null && (nowMillis - sampled) in -MAX_FUTURE_SKEW_MILLIS..CFSM_FRESHNESS_MILLIS
            val bootMillis = bootTime?.asLongValue()?.let(::normalizeEpochMillis)
            val uptimeSeconds = bootMillis?.let { ((nowMillis - it) / 1_000L).takeIf { seconds -> seconds > 0L } }
            val loadTokens = loadAvg
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.split(Regex("""\s+"""))
                .orEmpty()
            val rawTcp = raw["tcp_conn"]?.takeUnless { it is JsonNull }
            val rawUdp = raw["udp_conn"]?.takeUnless { it is JsonNull }
            val tcp = rawTcp?.asExactNonNegativeInt()
            val udp = rawUdp?.asExactNonNegativeInt()
            val totalConnections = when {
                (rawTcp != null && tcp == null) || (rawUdp != null && udp == null) -> null

                tcp != null || udp != null -> {
                    val sum = (tcp?.toLong() ?: 0L) + (udp?.toLong() ?: 0L)
                    sum.takeIf { it in 0L..Int.MAX_VALUE.toLong() }?.toInt()
                }

                else -> null
            }
            val showPrice = visibility?.showPrice?.asBooleanFlag() != false
            val showExpire = visibility?.showExpire?.asBooleanFlag() != false
            val showTraffic = visibility?.showTraffic?.asBooleanFlag() != false
            val showThreeNet = visibility?.showThreeNetDetails?.asBooleanFlag() != false
            val limitBytes = if (showTraffic) {
                trafficLimitGb?.asDoubleValue()
                    ?.takeIf { it > 0.0 }
                    ?.scaleToNonNegativeBytes(BYTES_PER_GIB)
            } else {
                null
            }
            val plan = buildPlan(
                expiresAtMillis = if (showExpire) parseDateMillis(expireDate) else null,
                price = if (showPrice) price?.asDoubleValue()?.finiteOrNull() else null,
                currency = if (showPrice) currency else null,
                billingCycle = if (showPrice) billingCycle?.asScalarString() else null,
                trafficLimitBytes = limitBytes,
                trafficMode = if (showTraffic) trafficCalcType else null,
                trafficResetDay = if (showTraffic) resetDay?.asIntValue()?.takeIf { it in 1..31 } else null,
            )
            val latencies = if (showThreeNet) extractLatencies(raw, visibility) else emptyList()
            return ProbeNode(
                id = id,
                name = name,
                region = region?.trim()?.takeIf { it.isNotEmpty() },
                group = serverGroup?.trim()?.takeIf { it.isNotEmpty() },
                online = online,
                sampledAt = sampled,
                cpuPercent = cpu?.asDoubleValue()?.finitePercent(),
                memoryUsed = ramUsedMb?.asDoubleValue()?.mbToBytes(),
                memoryTotal = ramTotalMb?.asDoubleValue()?.mbToBytes()?.takeIf { it > 0L },
                diskUsed = diskUsedMb?.asDoubleValue()?.mbToBytes(),
                diskTotal = diskTotalMb?.asDoubleValue()?.mbToBytes()?.takeIf { it > 0L },
                downloadRate = netInSpeed?.asLongValue()?.takeIf { it >= 0L },
                uploadRate = netOutSpeed?.asLongValue()?.takeIf { it >= 0L },
                latencies = latencies,
                weight = sortOrder?.asIntValue() ?: 0,
                os = os?.trim()?.takeIf { it.isNotEmpty() },
                cpuName = cpuInfo?.trim()?.takeIf { it.isNotEmpty() },
                cpuCores = cpuCores?.asIntValue()?.takeIf { it > 0 },
                arch = arch?.trim()?.takeIf { it.isNotEmpty() },
                swapUsed = swapUsedMb?.asDoubleValue()?.mbToBytes(),
                swapTotal = swapTotalMb?.asDoubleValue()?.mbToBytes()?.takeIf { it > 0L },
                netTotalIn = netRx?.asLongValue()?.takeIf { it >= 0L },
                netTotalOut = netTx?.asLongValue()?.takeIf { it >= 0L },
                load1 = loadTokens.getOrNull(0)?.toDoubleOrNull()?.finiteNonNegative(),
                load5 = loadTokens.getOrNull(1)?.toDoubleOrNull()?.finiteNonNegative(),
                load15 = loadTokens.getOrNull(2)?.toDoubleOrNull()?.finiteNonNegative(),
                uptimeSeconds = uptimeSeconds,
                processCount = processes?.asIntValue()?.takeIf { it >= 0 },
                connectionCount = totalConnections?.takeIf { it >= 0 },
                trafficIn = if (showTraffic) netRxMonthly?.asLongValue()?.takeIf { it >= 0L } else null,
                trafficOut = if (showTraffic) netTxMonthly?.asLongValue()?.takeIf { it >= 0L } else null,
                tags = ProbePlan.parseTags(tags),
                plan = plan,
            )
        }

        private fun extractLatencies(raw: JsonObject, visibility: CfsmSysConfig?): List<ProbeLatency> {
            val inlinePing = ping.orEmpty()
            val inlineLoss = loss.orEmpty()
            return CFSM_CARRIERS.mapNotNull { carrier ->
                val pingElem = raw[carrier.pingField]
                val lossElem = raw[carrier.lossField]
                if (pingElem.isExplicitFalse()) return@mapNotNull null
                val hasLivePing = pingElem != null
                val hasLiveLoss = lossElem != null && !lossElem.isExplicitFalse() && lossElem !is JsonNull
                val hasInlinePingKey = inlinePing.any { carrier.sampleKey in it }
                val hasAllEmptyInlinePing = inlinePing.isNotEmpty() && inlinePing.all { it.keys.all { k -> k == "ts" } }
                val pingEntries = if (hasInlinePingKey || ((hasLivePing || hasLiveLoss) && hasAllEmptyInlinePing)) {
                    inlinePing.mapNotNull { sample ->
                        val ts = sample["ts"]?.asLongValue()?.let(::normalizeEpochMillis) ?: return@mapNotNull null
                        val valueElem = sample[carrier.sampleKey]
                        if (valueElem.isExplicitFalse()) return@mapNotNull null
                        val isEmptyBucket = sample.keys.all { it == "ts" }
                        if (valueElem == null && !isEmptyBucket) return@mapNotNull null
                        Triple(ts, valueElem.asLatencyMillis(), isEmptyBucket)
                    }.sortedBy { it.first }
                } else {
                    emptyList()
                }
                val samples = pingEntries.map { (ts, ms, _) -> ProbeLatencyRecord(ts, ms) }
                val hasInlineLossKey = inlineLoss.any { carrier.sampleKey in it }
                val lossSamples = if (hasInlineLossKey) {
                    inlineLoss.mapNotNull { sample ->
                        val ts = sample["ts"]?.asLongValue()?.let(::normalizeEpochMillis) ?: return@mapNotNull null
                        val valueElem = sample[carrier.sampleKey]
                        if (valueElem.isExplicitFalse()) return@mapNotNull null
                        val isEmptyBucket = sample.keys.all { it == "ts" }
                        if (valueElem == null && !isEmptyBucket) return@mapNotNull null
                        Triple(ts, valueElem.asLossPercent(), isEmptyBucket)
                    }.sortedBy { it.first }
                } else {
                    emptyList()
                }
                val hasInlinePingSignal = samples.any { it.milliseconds != null }
                val hasInlineLossSignal = lossSamples.any { it.second != null }
                if (!hasLivePing && !hasLiveLoss && !hasInlinePingSignal && !hasInlineLossSignal) return@mapNotNull null
                // Never overwrite an explicit real-time timeout (`ping_*: null`) with an older window reading;
                // when the real-time field is omitted, fall back to the latest non-placeholder window bucket.
                val ms = if (pingElem != null) {
                    pingElem.asLatencyMillis()
                } else {
                    pingEntries.lastOrNull { (_, _, isEmptyBucket) -> !isEmptyBucket }?.second
                }
                val lossPercent = if (lossElem != null) {
                    lossElem.asLossPercent()
                } else {
                    lossSamples.lastOrNull { (_, _, isEmptyBucket) -> !isEmptyBucket }?.second
                }
                val targetName = carrier.customName(visibility)?.trim()?.takeIf { it.isNotEmpty() } ?: carrier.label
                ProbeLatency(
                    target = targetName,
                    milliseconds = ms,
                    lossPercent = lossPercent,
                    targetId = carrier.id,
                    recentSamples = samples,
                )
            }
        }
    }

    private data class CfsmCarrierSpec(
        val id: Long,
        val label: String,
        val sampleKey: String,
        val customName: (CfsmSysConfig?) -> String?,
    ) {
        val pingField: String = "ping_$sampleKey"
        val lossField: String = "loss_$sampleKey"
    }

    private companion object {
        const val BYTES_PER_MIB = 1_048_576.0
        const val BYTES_PER_GIB = 1_073_741_824.0
        const val CFSM_FRESHNESS_MILLIS = 300_000L
        const val MAX_FUTURE_SKEW_MILLIS = 60_000L
        const val MONITOR_HISTORY_POINTS = 180
        const val EPOCH_SECONDS_FLOOR = 1_000_000_000L
        const val EPOCH_MILLIS_FLOOR = 100_000_000_000L

        val CFSM_CARRIERS = listOf(
            CfsmCarrierSpec(1L, "CT", "ct") { it?.customCtName },
            CfsmCarrierSpec(2L, "CU", "cu") { it?.customCuName },
            CfsmCarrierSpec(3L, "CM", "cm") { it?.customCmName },
            CfsmCarrierSpec(4L, "BGP", "bd") { it?.customBdName },
            CfsmCarrierSpec(5L, "Node 1", "node_1") { it?.node1Name },
            CfsmCarrierSpec(6L, "Node 2", "node_2") { it?.node2Name },
            CfsmCarrierSpec(7L, "Node 3", "node_3") { it?.node3Name },
            CfsmCarrierSpec(8L, "Node 4", "node_4") { it?.node4Name },
        )

        val json = Json { ignoreUnknownKeys = true }

        // Upstream Monitor rounds bucket width up to whole minutes (minimum 1 minute = 60s for 1h).
        fun monitorDefaultBucketMillis(range: ProbeHistoryRange): Long {
            val minutes = ((range.hours * 60L + MONITOR_HISTORY_POINTS - 1L) / MONITOR_HISTORY_POINTS).coerceAtLeast(1L)
            return minutes * 60_000L
        }

        fun normalizeEpochMillis(raw: Long): Long? = when {
            raw >= EPOCH_MILLIS_FLOOR -> raw
            raw >= EPOCH_SECONDS_FLOOR -> raw * 1_000L
            else -> null
        }

        fun Double.finiteOrNull(): Double? = takeIf { it.isFinite() }

        fun Double.finiteNonNegative(): Double? = takeIf { it.isFinite() && it >= 0.0 }

        fun Double.finitePercent(): Double? = takeIf { it.isFinite() && it in 0.0..100.0 }

        fun Double.toLatencyMillis(): Int? =
            finiteNonNegative()?.takeIf { it <= Int.MAX_VALUE.toDouble() }?.roundToInt()

        fun extractCookieValue(setCookieHeader: String?, name: String): String? {
            if (setCookieHeader.isNullOrBlank()) return null
            val pattern = Regex("""(?:^|[,;\s])${Regex.escape(name)}=([^;\s,]+)""")
            var matched: String? = null
            for (result in pattern.findAll(setCookieHeader)) {
                val candidate = result.groupValues[1].trim()
                if (candidate.isNotEmpty() && candidate.none { it == '\r' || it == '\n' }) {
                    matched = candidate
                }
            }
            return matched
        }

        // Long.MAX_VALUE.toDouble() rounds up to 2^63, so strict `<` rejects any value that would
        // saturate to Long.MAX_VALUE (as well as overflowed products like 1e300 * 1 GiB -> Infinity).
        fun Double.scaleToNonNegativeBytes(multiplier: Double): Long? {
            if (!isFinite() || this < 0.0) return null
            val scaled = this * multiplier
            if (!scaled.isFinite() || scaled < 0.0 || scaled >= Long.MAX_VALUE.toDouble()) return null
            return scaled.roundToLong()
        }

        fun Double.mbToBytes(): Long? = scaleToNonNegativeBytes(BYTES_PER_MIB)

        fun JsonElement.asScalarString(): String? = (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        fun JsonElement.asDoubleValue(): Double? = (this as? JsonPrimitive)?.let {
            if (it is JsonNull || it.booleanOrNull != null) null else it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull()
        }

        fun JsonElement.asLongValue(): Long? = (this as? JsonPrimitive)?.let { primitive ->
            if (primitive is JsonNull || primitive.booleanOrNull != null) return null
            val raw = primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            raw.toLongOrNull()?.let { return it }
            // Keep integer literals exact so values like 9223372036854775808 (2^63) never pass via Double.
            if (raw.none { it == '.' || it == 'e' || it == 'E' }) return null
            val value = raw.toDoubleOrNull() ?: return null
            if (!value.isFinite() || value < Long.MIN_VALUE.toDouble() || value >= Long.MAX_VALUE.toDouble()) return null
            value.roundToLong()
        }

        fun JsonElement.asIntValue(): Int? = (this as? JsonPrimitive)?.let {
            if (it is JsonNull || it.booleanOrNull != null) {
                null
            } else {
                it.intOrNull ?: it.contentOrNull?.trim()?.toIntOrNull()
            }
        }

        // Exact non-negative integer check that rejects fractional literals like `-0.4` or `2147483647.4`.
        fun JsonElement.asExactNonNegativeInt(): Int? = (this as? JsonPrimitive)?.let { primitive ->
            if (primitive is JsonNull || primitive.booleanOrNull != null) return null
            val raw = primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            raw.toIntOrNull()?.takeIf { it >= 0 }
        }

        fun JsonElement.asBooleanValue(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

        fun JsonElement.asBooleanFlag(): Boolean? = (this as? JsonPrimitive)?.let { primitive ->
            primitive.booleanOrNull ?: when (primitive.contentOrNull?.trim()?.lowercase()) {
                "true", "1" -> true
                "false", "0" -> false
                else -> null
            }
        }

        fun JsonElement?.isExplicitFalse(): Boolean = (this as? JsonPrimitive)?.booleanOrNull == false

        fun JsonElement?.asLatencyMillis(): Int? {
            if (this == null || this is JsonNull || isExplicitFalse()) return null
            return asDoubleValue()?.finiteNonNegative()?.takeIf { it <= Int.MAX_VALUE.toDouble() }?.roundToInt()
        }

        fun JsonElement?.asLossPercent(): Double? {
            if (this == null || this is JsonNull || isExplicitFalse()) return null
            return asDoubleValue()?.finitePercent()
        }

        fun parseDateMillis(raw: String?): Long? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (text.startsWith("0001-01-01")) return null
            TimeFormat.parseTimestamp(text)?.let { return it }
            return runCatching {
                LocalDate.parse(text).atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
            }.getOrNull()
        }

        fun buildPlan(
            expiresAtMillis: Long?,
            price: Double?,
            currency: String?,
            billingCycle: String?,
            trafficLimitBytes: Long?,
            trafficMode: String?,
            trafficResetDay: Int?,
        ): ProbePlan? {
            val normalizedPrice = price?.finiteOrNull()?.takeIf { it > 0.0 || it == -1.0 }
            val plan = ProbePlan(
                expiresAtMillis = expiresAtMillis,
                price = normalizedPrice,
                currency = currency?.trim()?.takeIf { it.isNotEmpty() },
                cycle = ProbeBillingCycle.parse(billingCycle),
                trafficLimitBytes = trafficLimitBytes?.takeIf { it > 0L },
                trafficMode = ProbeTrafficMode.parse(trafficMode),
                trafficResetDay = trafficResetDay?.takeIf { it in 1..31 },
            )
            return plan.takeUnless { it.isEmpty }
        }
    }
}
