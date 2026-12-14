package io.github.nodyssey.data.probe

/** Threshold levels shared by metric bars, rings, load indicators, and plan warnings. */
enum class ProbeUsageLevel {
    NORMAL,
    WARNING,
    CRITICAL,
    ;

    companion object {
        const val WARNING_THRESHOLD = 70.0
        const val CRITICAL_THRESHOLD = 90.0

        fun fromPercent(percent: Double?): ProbeUsageLevel = when {
            percent == null -> NORMAL
            percent >= CRITICAL_THRESHOLD -> CRITICAL
            percent >= WARNING_THRESHOLD -> WARNING
            else -> NORMAL
        }
    }
}

enum class ProbeListFilter {
    ALL,
    ONLINE,
    OFFLINE,
    ALERT,
}

enum class ProbeListSort {
    PROBLEMS_FIRST,
    EXPIRY,
    CPU,
    MEMORY,
    NETWORK,
    NAME,
    PANEL_ORDER,
}

data class ProbeNodeEntry(
    val panel: ProbePanel,
    val node: ProbeNode,
    val panelIndex: Int,
) {
    val key: String get() = "${panel.id}:${node.id}"

    val isStale: Boolean get() = panel.refreshError != null

    val isOnline: Boolean get() = node.online == true

    val isOffline: Boolean get() = node.online == false

    val isDimmed: Boolean get() = isStale || !isOnline

    val alertPercent: Double?
        get() = if (!isDimmed) node.peakUsagePercent else null

    val isAlerting: Boolean
        get() = (alertPercent ?: 0.0) >= ProbeUsageLevel.WARNING_THRESHOLD
}

enum class ProbeSpotlightMetric {
    CPU,
    MEMORY,
    DISK,
}

sealed interface ProbeSpotlight {
    val entry: ProbeNodeEntry

    data class Offline(override val entry: ProbeNodeEntry) : ProbeSpotlight

    data class Busiest(
        override val entry: ProbeNodeEntry,
        val metric: ProbeSpotlightMetric,
        val percent: Double,
    ) : ProbeSpotlight
}

enum class ProbeHeroHealth {
    ERROR,
    EMPTY,
    OFFLINE,
    ALERT,
    UNKNOWN,
    ALL_ONLINE,
}

data class ProbeHeroSummary(
    val total: Int,
    val online: Int,
    val offline: Int,
    val unknown: Int,
    val alerts: Int,
    val averageCpu: Double?,
    val averageMemory: Double?,
    val averageDisk: Double?,
    val totalDownloadRate: Long?,
    val totalUploadRate: Long?,
    val spotlight: ProbeSpotlight?,
) {
    fun health(hasRefreshError: Boolean): ProbeHeroHealth = when {
        hasRefreshError -> ProbeHeroHealth.ERROR
        total == 0 -> ProbeHeroHealth.EMPTY
        offline > 0 -> ProbeHeroHealth.OFFLINE
        alerts > 0 -> ProbeHeroHealth.ALERT
        unknown > 0 -> ProbeHeroHealth.UNKNOWN
        else -> ProbeHeroHealth.ALL_ONLINE
    }
}

data class ProbeListSection(
    val id: String,
    val panelId: String?,
    val groupName: String?,
    val panelName: String?,
    val entries: List<ProbeNodeEntry>,
) {
    val onlineCount: Int get() = entries.count { it.isOnline }
    val offlineCount: Int get() = entries.count { it.isOffline }
    val alertCount: Int get() = entries.count { it.isAlerting }
}

object ProbeListEngine {
    /** Automatically prefer compact rows above this threshold unless the user toggles explicitly. */
    const val COMPACT_THRESHOLD = 16

    fun entriesOf(panels: List<ProbePanel>): List<ProbeNodeEntry> =
        panels.flatMap { panel ->
            panel.snapshot.nodes.mapIndexed { index, node -> ProbeNodeEntry(panel, node, index) }
        }

    fun summarize(entries: List<ProbeNodeEntry>): ProbeHeroSummary {
        var online = 0
        var offline = 0
        var unknown = 0
        var alerts = 0
        val cpus = mutableListOf<Double>()
        val memories = mutableListOf<Double>()
        val disks = mutableListOf<Double>()
        var downloadSum = 0L
        var uploadSum = 0L
        var hasDownload = false
        var hasUpload = false

        for (entry in entries) {
            when (entry.node.online) {
                true -> {
                    online++
                    if (!entry.isStale) {
                        entry.node.cpuPercent?.let { cpus += it }
                        entry.node.memoryPercent?.let { memories += it }
                        entry.node.diskPercent?.let { disks += it }
                        entry.node.downloadRate?.let {
                            downloadSum += it
                            hasDownload = true
                        }
                        entry.node.uploadRate?.let {
                            uploadSum += it
                            hasUpload = true
                        }
                    }
                }

                false -> offline++

                null -> unknown++
            }
            if (entry.isAlerting) alerts++
        }

        val spotlight = pickSpotlight(entries)
        return ProbeHeroSummary(
            total = entries.size,
            online = online,
            offline = offline,
            unknown = unknown,
            alerts = alerts,
            averageCpu = cpus.takeIf { it.isNotEmpty() }?.average(),
            averageMemory = memories.takeIf { it.isNotEmpty() }?.average(),
            averageDisk = disks.takeIf { it.isNotEmpty() }?.average(),
            totalDownloadRate = downloadSum.takeIf { hasDownload },
            totalUploadRate = uploadSum.takeIf { hasUpload },
            spotlight = spotlight,
        )
    }

    fun arrange(
        entries: List<ProbeNodeEntry>,
        filter: ProbeListFilter,
        sort: ProbeListSort,
        query: String,
    ): List<ProbeListSection> {
        val keyword = query.trim().lowercase()
        val matched = entries.filter { entry ->
            val matchesFilter = when (filter) {
                ProbeListFilter.ALL -> true
                ProbeListFilter.ONLINE -> entry.isOnline
                ProbeListFilter.OFFLINE -> entry.isOffline
                ProbeListFilter.ALERT -> entry.isAlerting
            }
            if (!matchesFilter) return@filter false
            if (keyword.isEmpty()) return@filter true
            entry.searchableTexts().any { it.lowercase().contains(keyword) }
        }
        val sorted = matched.sortedWith(comparator(sort))
        if (filter != ProbeListFilter.ALL || keyword.isNotEmpty()) {
            return if (sorted.isEmpty()) {
                emptyList()
            } else {
                listOf(ProbeListSection(id = "filtered", panelId = null, groupName = null, panelName = null, entries = sorted))
            }
        }
        val multiplePanels = entries.map { it.panel.id }.distinct().size > 1
        val buckets = linkedMapOf<String, MutableList<ProbeNodeEntry>>()
        val metadata = mutableMapOf<String, Triple<String, String?, String?>>()
        for (entry in sorted) {
            val group = entry.node.group?.trim()?.takeIf { it.isNotEmpty() }
            val sectionId = "${entry.panel.id}/${group.orEmpty()}"
            buckets.getOrPut(sectionId) {
                metadata[sectionId] = Triple(
                    entry.panel.id,
                    group,
                    if (multiplePanels || group == null) entry.panel.name else null,
                )
                mutableListOf()
            }.add(entry)
        }
        return buckets.entries.map { (id, items) ->
            val (panelId, groupName, panelName) = metadata.getValue(id)
            ProbeListSection(
                id = id,
                panelId = panelId,
                groupName = groupName,
                panelName = panelName,
                entries = items,
            )
        }
    }

    private fun pickSpotlight(entries: List<ProbeNodeEntry>): ProbeSpotlight? {
        val offlineCandidate = entries
            .filter { it.isOffline }
            .minWithOrNull(compareBy<ProbeNodeEntry> { it.node.sampledAt ?: Long.MAX_VALUE }.thenBy { it.panelIndex })
        if (offlineCandidate != null) return ProbeSpotlight.Offline(offlineCandidate)

        var best: ProbeSpotlight.Busiest? = null
        for (entry in entries) {
            if (entry.isDimmed) continue
            val candidate = peakMetric(entry) ?: continue
            if (best == null || candidate.percent > best.percent) {
                best = candidate
            }
        }
        return best
    }

    private fun peakMetric(entry: ProbeNodeEntry): ProbeSpotlight.Busiest? {
        val candidates = listOfNotNull(
            entry.node.cpuPercent?.let { ProbeSpotlightMetric.CPU to it },
            entry.node.memoryPercent?.let { ProbeSpotlightMetric.MEMORY to it },
            entry.node.diskPercent?.let { ProbeSpotlightMetric.DISK to it },
        )
        val top = candidates.maxByOrNull { it.second } ?: return null
        return ProbeSpotlight.Busiest(entry, top.first, top.second)
    }

    private fun ProbeNodeEntry.searchableTexts(): List<String> = buildList {
        add(node.name)
        add(panel.name)
        node.region?.let {
            add(it)
            ProbeRegion.display(it)?.let(::add)
        }
        node.group?.let(::add)
        node.os?.let(::add)
        node.bandwidth?.let(::add)
        node.remark?.let(::add)
        addAll(node.tags)
        addAll(node.returnRouteLines)
    }

    private fun comparator(sort: ProbeListSort): Comparator<ProbeNodeEntry> = Comparator { left, right ->
        val primary = when (sort) {
            ProbeListSort.PROBLEMS_FIRST -> {
                val rankDiff = problemRank(left).compareTo(problemRank(right))
                if (rankDiff != 0) {
                    rankDiff
                } else if (problemRank(left) == 1) {
                    (right.alertPercent ?: -1.0).compareTo(left.alertPercent ?: -1.0)
                } else {
                    0
                }
            }

            ProbeListSort.EXPIRY -> {
                val leftExpiry = left.node.plan?.expiresAtMillis
                val rightExpiry = right.node.plan?.expiresAtMillis
                when {
                    leftExpiry == null && rightExpiry == null -> 0
                    leftExpiry == null -> 1
                    rightExpiry == null -> -1
                    else -> leftExpiry.compareTo(rightExpiry)
                }
            }

            ProbeListSort.CPU -> metricValue(right) { it.cpuPercent }.compareTo(metricValue(left) { it.cpuPercent })

            ProbeListSort.MEMORY -> metricValue(right) { it.memoryPercent }.compareTo(metricValue(left) { it.memoryPercent })

            ProbeListSort.NETWORK -> totalRate(right).compareTo(totalRate(left))

            ProbeListSort.NAME -> left.node.name.lowercase().compareTo(right.node.name.lowercase())

            ProbeListSort.PANEL_ORDER -> 0
        }
        if (primary != 0) return@Comparator primary
        val panelCompare = left.panel.name.lowercase().compareTo(right.panel.name.lowercase())
        if (panelCompare != 0) return@Comparator panelCompare
        left.panelIndex.compareTo(right.panelIndex)
    }

    private fun problemRank(entry: ProbeNodeEntry): Int = when (entry.node.online) {
        false -> 0
        true -> if (entry.isAlerting) 1 else 3
        null -> 2
    }

    private fun metricValue(entry: ProbeNodeEntry, selector: (ProbeNode) -> Double?): Double =
        if (entry.isDimmed) -1.0 else selector(entry.node) ?: -1.0

    private fun totalRate(entry: ProbeNodeEntry): Long {
        if (entry.isDimmed) return -1L
        val down = entry.node.downloadRate
        val up = entry.node.uploadRate
        if (down == null && up == null) return -1L
        return (down ?: 0L) + (up ?: 0L)
    }
}
