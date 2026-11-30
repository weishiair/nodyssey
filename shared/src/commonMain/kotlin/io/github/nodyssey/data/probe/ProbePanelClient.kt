package io.github.nodyssey.data.probe

import io.github.nodyssey.core.urlEncode
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/** Adapts each panel's public wire format to the same node model. */
internal class ProbePanelClient(private val http: HttpTransport) {
    suspend fun nodes(origin: String, kind: ProbeKind): List<ProbeNode> = panelRequest {
        when (kind) {
            ProbeKind.KOMARI -> komariNodes(origin)
            ProbeKind.MONITOR -> read<MonitorNodes>(HttpRequest("$origin/api/nodes")).nodes.map(MonitorNode::toNode)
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
                lossPercent = response.loss?.let { it[key] ?: 0.0 }?.takeIf { it in 0.0..100.0 },
            )
        }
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
                        HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=${range.hours}&points=180&series=metrics"),
                    )
                    ProbeHistory(
                        endAt = endAt,
                        resources = response.metrics.map(MonitorResourceRecord::toResourceRecord).sortedBy { it.timestamp },
                        resourceIntervalMillis = response.step?.takeIf { it > 0 }?.times(1_000),
                    )
                }
            }

            ProbeHistoryKind.LATENCY -> when (panel) {
                ProbeKind.KOMARI -> ProbeHistory(endAt, latency = komariLatencyHistory(origin, nodeId, range))

                ProbeKind.MONITOR -> {
                    val response = read<MonitorLatency>(
                        HttpRequest("$origin/api/nodes/$nodeId/metrics?hours=${range.hours}&points=180&series=ping"),
                    )
                    val latency = response.ping.groupBy { it.taskId }.map { (id, points) ->
                        ProbeLatencyHistory(
                            targetId = id,
                            name = response.probes[id.toString()].orEmpty().ifBlank { id.toString() },
                            records = points.map {
                                ProbeLatencyRecord(Instant.fromEpochSeconds(it.timestamp).toEpochMilliseconds(), it.latency?.takeIf { value -> value >= 0 })
                            }.sortedBy { it.timestamp },
                            intervalMillis = response.step?.takeIf { it > 0 }?.times(1_000),
                        )
                    }
                    ProbeHistory(endAt, latency = latency)
                }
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
        return nodes.map { node ->
            val report = reports[node.id]
            ProbeNode(
                id = node.id,
                name = node.name,
                region = node.region,
                group = node.group,
                online = report?.online,
                sampledAt = report?.time?.let(Instant::parseOrNull)?.toEpochMilliseconds(),
                cpuPercent = report?.cpu?.takeIf { it in 0.0..100.0 },
                memoryUsed = report?.memoryUsed,
                memoryTotal = report?.memoryTotal?.takeIf { it > 0 } ?: node.memoryTotal,
                diskUsed = report?.diskUsed,
                diskTotal = report?.diskTotal?.takeIf { it > 0 } ?: node.diskTotal,
                downloadRate = report?.downloadRate,
                uploadRate = report?.uploadRate,
                latencies = report?.ping.orEmpty().map { (id, measurement) ->
                    ProbeLatency(
                        target = measurement.name.ifBlank { id },
                        milliseconds = measurement.latest?.takeIf { it >= 0 },
                        lossPercent = measurement.loss?.takeIf { it in 0.0..100.0 },
                    )
                },
            )
        }
    }

    private fun komariFailure(error: RpcError?): ProbeException = ProbeException(
        when (error?.code) {
            -32041 -> ProbeError.ACCESS
            -32603 -> ProbeError.NETWORK
            else -> ProbeError.UNSUPPORTED
        },
    )

    private suspend inline fun <reified T> read(request: HttpRequest): T {
        val response = http.execute(request.copy(headers = request.headers + ("Cache-Control" to "no-cache, no-store")))
        when (response.code) {
            401, 403 -> throw ProbeException(ProbeError.ACCESS)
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
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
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
        @SerialName("disk") val diskUsed: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        @SerialName("net_in") val downloadRate: Long? = null,
        @SerialName("net_out") val uploadRate: Long? = null,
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
                cpu?.takeIf { it in 0.0..100.0 },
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
            cpu?.takeIf { it in 0.0..100.0 },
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
        val online: Boolean,
        @SerialName("last_seen") val lastSeen: Long = 0,
        @SerialName("mem_total") val memoryTotal: Long? = null,
        @SerialName("disk_total") val diskTotal: Long? = null,
        val metrics: MonitorMetrics? = null,
    ) {
        fun toNode() = ProbeNode(
            id = id.toString(),
            name = name,
            region = country,
            group = group,
            online = online,
            sampledAt = lastSeen.takeIf { it > 0 }?.let { Instant.fromEpochSeconds(it).toEpochMilliseconds() },
            cpuPercent = metrics?.cpu?.takeIf { it in 0.0..100.0 },
            memoryUsed = metrics?.memoryUsed,
            memoryTotal = memoryTotal,
            diskUsed = metrics?.diskUsed,
            diskTotal = diskTotal,
            downloadRate = metrics?.downloadRate,
            uploadRate = metrics?.uploadRate,
        )
    }

    @Serializable
    private data class MonitorMetrics(
        val cpu: Double? = null,
        @SerialName("mem_used") val memoryUsed: Long? = null,
        @SerialName("disk_used") val diskUsed: Long? = null,
        @SerialName("net_rx") val downloadRate: Long? = null,
        @SerialName("net_tx") val uploadRate: Long? = null,
    )

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
