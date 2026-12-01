package io.github.nodyssey.data.probe

import kotlinx.serialization.Serializable

enum class ProbeHistoryRange(val hours: Int) {
    ONE_HOUR(1),
    SIX_HOURS(6),
    ONE_DAY(24),
}

enum class ProbeHistoryKind {
    RESOURCES,
    LATENCY,
}

data class ProbeHistory(
    val endAt: Long,
    val resources: List<ProbeResourceRecord> = emptyList(),
    val latency: List<ProbeLatencyHistory> = emptyList(),
    val resourceIntervalMillis: Long? = null,
)

data class ProbeResourceRecord(
    val timestamp: Long,
    val cpuPercent: Double?,
    val memoryBytes: Long?,
    val diskBytes: Long?,
    val downloadBytesPerSecond: Long?,
    val uploadBytesPerSecond: Long?,
)

data class ProbeLatencyHistory(
    val targetId: Long,
    val name: String,
    val records: List<ProbeLatencyRecord>,
    val intervalMillis: Long?,
    val lossPercent: Double? = null,
)

@Serializable
data class ProbeLatencyRecord(val timestamp: Long, val milliseconds: Int?)
