package io.github.nodyssey.data.probe

import io.github.nodyssey.core.urlEncode
import io.github.plaza.core.TimeFormat
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.math.roundToLong
import kotlin.time.Instant

/** Adapts each panel's public wire format to the same node model. */
internal class ProbePanelClient(private val http: HttpTransport) {
    suspend fun nodes(origin: String, kind: ProbeKind, nowMillis: Long): List<ProbeNode> = panelRequest {
        when (kind) {
            ProbeKind.KOMARI -> komariNodes(origin)
            ProbeKind.MONITOR -> monitorNodes(origin)
            ProbeKind.CFSM -> cfsmNodes(origin, nowMillis)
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
    ): ProbeHistory = panelRequest {
        when (kind) {
            ProbeHistoryKind.RESOURCES -> when (panel) {
                ProbeKind.KOMARI -> {
                    val response = read<KomariLoadResponse>(
                        HttpRequest("$origin/api/records/load?uuid=${nodeId.urlEncode()}&hours=${range.hours}"),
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

                ProbeKind.CFSM -> {
                    val response = read<List<CfsmHistoryRecord>>(
                        HttpRequest("$origin/api/history/all?id=${nodeId.urlEncode()}&hours=${range.hours}"),
                    )
                    ProbeHistory(
                        endAt = endAt,
                        resources = response.mapNotNull(CfsmHistoryRecord::toResourceRecord).sortedBy { it.timestamp },
                    )
                }
            }

            ProbeHistoryKind.LATENCY -> when (panel) {
                ProbeKind.KOMARI -> ProbeHistory(endAt, latency = komariLatencyHistory(origin, nodeId, range))

                ProbeKind.MONITOR -> {
                    val response = read<MonitorLatency>(
                        HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=${range.hours}&points=$MONITOR_HISTORY_POINTS&series=ping"),
                    )
                    val intervalMillis = response.step?.takeIf { it > 0L }?.times(1_000L)
                        ?: monitorDefaultBucketMillis(range)
                    val latency = response.ping.groupBy { it.taskId }.map { (id, points) ->
                        ProbeLatencyHistory(
                            targetId = id,
                            name = response.probes[id.toString()].orEmpty().ifBlank { id.toString() },
                            records = points.map {
                                ProbeLatencyRecord(Instant.fromEpochSeconds(it.timestamp).toEpochMilliseconds(), it.latency?.takeIf { value -> value >= 0 })
                            }.sortedBy { it.timestamp },
                            intervalMillis = intervalMillis,
                        )
                    }.sortedBy { it.targetId }
                    ProbeHistory(endAt, latency = latency)
                }

                ProbeKind.CFSM -> ProbeHistory(endAt)
            }
        }
    }

    private suspend fun komariLatencyHistory(origin: String, nodeId: String, range: ProbeHistoryRange): List<ProbeLatencyHistory> {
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
        val response = read<KomariPingResponse>(HttpRequest("$origin/api/rpc2", method = "POST", body = HttpBody.Text(body.toString())))
        val result = response.result ?: throw komariFailure(response.error)
        val tasks = result.tasks.orEmpty().associateBy { it.id }
        return result.records.groupBy { it.taskId }.map { (id, points) ->
            val task = tasks[id]
            ProbeLatencyHistory(
                targetId = id,
                name = task?.name.orEmpty().ifBlank { id.toString() },
                records = points.mapNotNull { point ->
                    Instant.parseOrNull(point.time)?.let {
                        ProbeLatencyRecord(it.toEpochMilliseconds(), point.value.takeIf { value -> value >= 0 })
                    }
                }.sortedBy { it.timestamp },
                intervalMillis = task?.interval?.takeIf { it > 0 }?.times(1_000),
            )
        }.sortedBy { it.targetId }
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
                val report = reports[node.id]
                // Komari's `connections` already represents the total (TCP + UDP); only fall back to `connections_udp` when absent.
                val totalConnections = report?.connections?.takeIf { it >= 0 }
                    ?: report?.connectionsUdp?.takeIf { it >= 0 }
                val plan = buildPlan(
                    expiresAtMillis = parseDateMillis(node.expiredAt),
                    price = node.price?.finiteOrNull(),
                    currency = node.currency,
                    billingCycle = node.billingCycle?.asScalarString(),
                    trafficLimitBytes = node.trafficLimit?.takeIf { it > 0L },
                    trafficMode = node.trafficLimitType,
                    trafficResetDay = null,
                )
                index to ProbeNode(
                    id = node.id,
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
                    latencies = report?.ping.orEmpty().map { (id, measurement) ->
                        ProbeLatency(
                            target = measurement.name.ifBlank { id },
                            milliseconds = measurement.latest?.takeIf { it >= 0 },
                            lossPercent = measurement.loss?.finitePercent(),
                            targetId = id.toLongOrNull(),
                        )
                    }.sortedWith(compareBy<ProbeLatency> { it.targetId ?: Long.MAX_VALUE }.thenBy { it.target }),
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
                )
            }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }
    }

    private suspend fun monitorNodes(origin: String): List<ProbeNode> =
        read<MonitorNodes>(HttpRequest("$origin/api/nodes")).nodes
            .mapIndexed { index, node -> index to node.toNode() }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }

    private suspend fun cfsmNodes(origin: String, nowMillis: Long): List<ProbeNode> {
        val response = read<CfsmServersResponse>(HttpRequest("$origin/api/servers"))
        val visibility = response.sysConfig
        return response.servers
            .filterNot { it.isHidden?.asScalarString() == "1" || it.isHidden?.asBooleanValue() == true }
            .mapIndexed { index, server -> index to server.toNode(nowMillis, visibility) }
            .sortedWith(compareBy<Pair<Int, ProbeNode>> { it.second.weight }.thenBy { it.first })
            .map { it.second }
    }

    private fun komariFailure(error: RpcError?): ProbeException = ProbeException(
        when (error?.code) {
            -32040, -32041 -> ProbeError.ACCESS
            -32603 -> ProbeError.NETWORK
            else -> ProbeError.UNSUPPORTED
        },
    )

    private suspend inline fun <reified T> read(request: HttpRequest): T {
        val response = http.execute(request.copy(headers = request.headers + ("Cache-Control" to "no-cache, no-store")))
        if (response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true) {
            throw ProbeException(ProbeError.CHALLENGE)
        }
        when (response.code) {
            401 -> throw ProbeException(ProbeError.ACCESS)

            403 -> {
                if (response.body.contains("turnstile", ignoreCase = true)) {
                    throw ProbeException(ProbeError.CHALLENGE)
                }
                throw ProbeException(ProbeError.ACCESS)
            }

            408, 429, in 500..599 -> throw ProbeException(ProbeError.NETWORK)
        }
        if (!response.isSuccessful) throw ProbeException(ProbeError.UNSUPPORTED)
        return json.decodeFromString(response.body)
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
        @SerialName("expired_at") val expiredAt: String? = null,
        val price: Double? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("traffic_limit") val trafficLimit: Long? = null,
        @SerialName("traffic_limit_type") val trafficLimitType: String? = null,
    )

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
        val latest: Int? = null,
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
    private data class KomariPingRecord(@SerialName("task_id") val taskId: Long, val time: String, val value: Int)

    @Serializable
    private data class KomariPingTask(val id: Long, val name: String, val interval: Long? = null)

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
    private data class CfsmServersResponse(
        val servers: List<CfsmServer>,
        val sysConfig: CfsmSysConfig? = null,
    )

    @Serializable
    private data class CfsmSysConfig(
        @SerialName("show_price") val showPrice: Boolean? = null,
        @SerialName("show_expire") val showExpire: Boolean? = null,
        @SerialName("show_tf") val showTraffic: Boolean? = null,
    )

    @Serializable
    private data class CfsmServer(
        val id: String,
        val name: String,
        val region: String? = null,
        @SerialName("server_group") val serverGroup: String? = null,
        val os: String? = null,
        val arch: String? = null,
        @SerialName("cpu_cores") val cpuCores: Int? = null,
        @SerialName("sort_order") val sortOrder: Int? = null,
        @SerialName("is_hidden") val isHidden: JsonElement? = null,
        val cpu: Double? = null,
        @SerialName("load_avg") val loadAvg: String? = null,
        @SerialName("ram_total") val ramTotalMb: Double? = null,
        @SerialName("ram_used") val ramUsedMb: Double? = null,
        @SerialName("swap_total") val swapTotalMb: Double? = null,
        @SerialName("swap_used") val swapUsedMb: Double? = null,
        @SerialName("disk_total") val diskTotalMb: Double? = null,
        @SerialName("disk_used") val diskUsedMb: Double? = null,
        @SerialName("net_in_speed") val netInSpeed: Long? = null,
        @SerialName("net_out_speed") val netOutSpeed: Long? = null,
        @SerialName("net_rx") val netRx: Long? = null,
        @SerialName("net_tx") val netTx: Long? = null,
        val processes: Int? = null,
        @SerialName("tcp_conn") val tcpConn: Int? = null,
        @SerialName("udp_conn") val udpConn: Int? = null,
        @SerialName("boot_time") val bootTime: JsonElement? = null,
        @SerialName("last_updated") val lastUpdated: Long? = null,
        val price: JsonElement? = null,
        val currency: String? = null,
        @SerialName("billing_cycle") val billingCycle: JsonElement? = null,
        @SerialName("expire_date") val expireDate: String? = null,
        @SerialName("traffic_limit") val trafficLimitGb: JsonElement? = null,
        @SerialName("traffic_calc_type") val trafficCalcType: String? = null,
        @SerialName("reset_day") val resetDay: Int? = null,
        @SerialName("net_rx_monthly") val netRxMonthly: Long? = null,
        @SerialName("net_tx_monthly") val netTxMonthly: Long? = null,
        val tags: String? = null,
    ) {
        fun toNode(nowMillis: Long, visibility: CfsmSysConfig?): ProbeNode {
            val sampled = lastUpdated?.let(::normalizeEpochMillis)
            // Upstream CFSM counts missing or stale timestamps as offline; also reject timestamps far in the future.
            val online = sampled != null && (nowMillis - sampled) in -MAX_FUTURE_SKEW_MILLIS..CFSM_FRESHNESS_MILLIS
            val bootMillis = bootTime?.asLongValue()?.let(::normalizeEpochMillis)
            val uptimeSeconds = bootMillis?.let { ((nowMillis - it) / 1_000L).takeIf { seconds -> seconds > 0L } }
            val loadTokens = loadAvg
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.split(Regex("""\s+"""))
                .orEmpty()
            val totalConnections = when {
                tcpConn != null || udpConn != null -> (tcpConn ?: 0) + (udpConn ?: 0)
                else -> null
            }
            val showPrice = visibility?.showPrice != false
            val showExpire = visibility?.showExpire != false
            val showTraffic = visibility?.showTraffic != false
            val limitBytes = if (showTraffic) {
                trafficLimitGb?.asDoubleValue()
                    ?.finiteNonNegative()
                    ?.takeIf { it > 0.0 }
                    ?.let { (it * BYTES_PER_GIB).roundToLong() }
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
                trafficResetDay = if (showTraffic) resetDay?.takeIf { it in 1..31 } else null,
            )
            return ProbeNode(
                id = id,
                name = name,
                region = region?.trim()?.takeIf { it.isNotEmpty() },
                group = serverGroup?.trim()?.takeIf { it.isNotEmpty() },
                online = online,
                sampledAt = sampled,
                cpuPercent = cpu?.finitePercent(),
                memoryUsed = ramUsedMb?.mbToBytes(),
                memoryTotal = ramTotalMb?.mbToBytes()?.takeIf { it > 0L },
                diskUsed = diskUsedMb?.mbToBytes(),
                diskTotal = diskTotalMb?.mbToBytes()?.takeIf { it > 0L },
                downloadRate = netInSpeed?.takeIf { it >= 0L },
                uploadRate = netOutSpeed?.takeIf { it >= 0L },
                weight = sortOrder ?: 0,
                os = os?.trim()?.takeIf { it.isNotEmpty() },
                cpuCores = cpuCores?.takeIf { it > 0 },
                arch = arch?.trim()?.takeIf { it.isNotEmpty() },
                swapUsed = swapUsedMb?.mbToBytes(),
                swapTotal = swapTotalMb?.mbToBytes()?.takeIf { it > 0L },
                netTotalIn = netRx?.takeIf { it >= 0L },
                netTotalOut = netTx?.takeIf { it >= 0L },
                load1 = loadTokens.getOrNull(0)?.toDoubleOrNull()?.finiteNonNegative(),
                load5 = loadTokens.getOrNull(1)?.toDoubleOrNull()?.finiteNonNegative(),
                load15 = loadTokens.getOrNull(2)?.toDoubleOrNull()?.finiteNonNegative(),
                uptimeSeconds = uptimeSeconds,
                processCount = processes?.takeIf { it >= 0 },
                connectionCount = totalConnections?.takeIf { it >= 0 },
                trafficIn = if (showTraffic) netRxMonthly?.takeIf { it >= 0L } else null,
                trafficOut = if (showTraffic) netTxMonthly?.takeIf { it >= 0L } else null,
                tags = ProbePlan.parseTags(tags),
                plan = plan,
            )
        }
    }

    @Serializable
    private data class CfsmHistoryRecord(
        val timestamp: Long,
        val cpu: Double? = null,
        @SerialName("ram_used") val ramUsedMb: Double? = null,
        @SerialName("disk_used") val diskUsedMb: Double? = null,
        @SerialName("net_in_speed") val netInSpeed: Long? = null,
        @SerialName("net_out_speed") val netOutSpeed: Long? = null,
    ) {
        fun toResourceRecord(): ProbeResourceRecord? {
            val epochMillis = normalizeEpochMillis(timestamp) ?: return null
            return ProbeResourceRecord(
                timestamp = epochMillis,
                cpuPercent = cpu?.finitePercent(),
                memoryBytes = ramUsedMb?.mbToBytes(),
                diskBytes = diskUsedMb?.mbToBytes(),
                downloadBytesPerSecond = netInSpeed?.takeIf { it >= 0L },
                uploadBytesPerSecond = netOutSpeed?.takeIf { it >= 0L },
            )
        }
    }

    private companion object {
        const val BYTES_PER_MIB = 1_048_576.0
        const val BYTES_PER_GIB = 1_073_741_824.0
        const val CFSM_FRESHNESS_MILLIS = 300_000L
        const val MAX_FUTURE_SKEW_MILLIS = 60_000L
        const val MONITOR_HISTORY_POINTS = 180
        const val EPOCH_SECONDS_FLOOR = 1_000_000_000L
        const val EPOCH_MILLIS_FLOOR = 100_000_000_000L

        val json = Json { ignoreUnknownKeys = true }

        fun monitorDefaultBucketMillis(range: ProbeHistoryRange): Long =
            (range.hours * 3_600_000L) / MONITOR_HISTORY_POINTS

        fun normalizeEpochMillis(raw: Long): Long? = when {
            raw >= EPOCH_MILLIS_FLOOR -> raw
            raw >= EPOCH_SECONDS_FLOOR -> raw * 1_000L
            else -> null
        }

        fun Double.finiteOrNull(): Double? = takeIf { it.isFinite() }

        fun Double.finiteNonNegative(): Double? = takeIf { it.isFinite() && it >= 0.0 }

        fun Double.finitePercent(): Double? = takeIf { it.isFinite() && it in 0.0..100.0 }

        fun Double.mbToBytes(): Long? = finiteNonNegative()?.let { (it * BYTES_PER_MIB).roundToLong() }

        fun JsonElement.asScalarString(): String? = (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

        fun JsonElement.asDoubleValue(): Double? = (this as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }

        fun JsonElement.asLongValue(): Long? = (this as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.trim()?.toLongOrNull() }

        fun JsonElement.asBooleanValue(): Boolean? = (this as? JsonPrimitive)?.booleanOrNull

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
