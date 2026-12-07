package io.github.nodyssey.data.probe

import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Instant

/**
 * Billing interval normalized across probe providers: Komari stores day counts,
 * CF-Server-Monitor stores named periods (`month`, `year`), and Monitor accepts
 * both names and `<n>m` shorthands.
 */
@Serializable
sealed interface ProbeBillingCycle {
    @Serializable
    @SerialName("once")
    data object Once : ProbeBillingCycle

    @Serializable
    @SerialName("months")
    data class Months(val count: Int) : ProbeBillingCycle

    @Serializable
    @SerialName("days")
    data class Days(val count: Int) : ProbeBillingCycle

    companion object {
        private val NAMED_MONTHS = mapOf(
            "month" to 1,
            "monthly" to 1,
            "quarter" to 3,
            "quarterly" to 3,
            "half_year" to 6,
            "semiannual" to 6,
            "semi_annual" to 6,
            "year" to 12,
            "yearly" to 12,
            "annual" to 12,
            "annually" to 12,
            "two_years" to 24,
            "biennial" to 24,
            "three_years" to 36,
            "triennial" to 36,
            "four_years" to 48,
            "five_years" to 60,
            "quinquennial" to 60,
        )

        private val DAY_RANGES = listOf(
            (27..32) to 1,
            (87..95) to 3,
            (175..185) to 6,
            (360..370) to 12,
            (720..750) to 24,
            (1080..1150) to 36,
            (1800..1850) to 60,
        )

        fun parse(raw: String?): ProbeBillingCycle? {
            val text = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
            text.toDoubleOrNull()?.let { numeric ->
                val days = numeric.toInt()
                if (days == -1) return Once
                if (days <= 0) return null
                val months = DAY_RANGES.firstOrNull { days in it.first }?.second
                return if (months != null) Months(months) else Days(days)
            }
            if (text in setOf("once", "one_time", "onetime", "lifetime")) return Once
            NAMED_MONTHS[text]?.let { return Months(it) }
            if (text.endsWith("m")) {
                val months = text.dropLast(1).toIntOrNull()
                if (months != null && months > 0) return Months(months)
            }
            return null
        }
    }
}

/** Traffic accounting rule for a server's monthly or cumulative quota. */
@Serializable
enum class ProbeTrafficMode {
    SUM,
    MAX,
    MIN,
    UP,
    DOWN,
    ;

    fun used(inbound: Long?, outbound: Long?): Long? = when (this) {
        UP -> outbound
        DOWN -> inbound
        SUM -> if (inbound != null && outbound != null) inbound + outbound else null
        MAX -> if (inbound != null && outbound != null) maxOf(inbound, outbound) else null
        MIN -> if (inbound != null && outbound != null) minOf(inbound, outbound) else null
    }

    companion object {
        fun parse(raw: String?): ProbeTrafficMode? = when (raw?.trim()?.lowercase()) {
            "sum", "total", "both" -> SUM
            "max" -> MAX
            "min" -> MIN
            "up", "ul", "tx", "out", "upload" -> UP
            "down", "dl", "rx", "in", "download" -> DOWN
            else -> null
        }
    }
}

/** Optional billing, expiry, and traffic quota metadata exposed by public probe panels. */
@Serializable
data class ProbePlan(
    val expiresAtMillis: Long? = null,
    /** Greater than zero is a price; `-1.0` means free; zero or null means unset. */
    val price: Double? = null,
    val currency: String? = null,
    val cycle: ProbeBillingCycle? = null,
    val trafficLimitBytes: Long? = null,
    val trafficMode: ProbeTrafficMode? = null,
    val trafficResetDay: Int? = null,
) {
    val isFree: Boolean
        get() = price == -1.0

    val priceAmount: Double?
        get() = price?.takeIf { it > 0.0 }

    val isEmpty: Boolean
        get() = expiresAtMillis == null && priceAmount == null && !isFree && trafficLimitBytes == null

    fun isLongTerm(nowMillis: Long): Boolean {
        val expires = expiresAtMillis ?: return false
        return expires - nowMillis > LONG_TERM_MILLIS
    }

    /** Calendar day delta from today: `0` expires today, negative means already expired. */
    fun daysLeft(nowMillis: Long, zone: TimeZone = TimeZone.currentSystemDefault()): Int? {
        val expires = expiresAtMillis ?: return null
        val today = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(zone).date
        val target = Instant.fromEpochMilliseconds(expires).toLocalDateTime(zone).date
        return today.daysUntil(target)
    }

    fun expiryDateIso(zone: TimeZone = TimeZone.currentSystemDefault()): String? {
        val expires = expiresAtMillis ?: return null
        val date = Instant.fromEpochMilliseconds(expires).toLocalDateTime(zone).date
        val month = date.month.number.toString().padStart(2, '0')
        val day = date.day.toString().padStart(2, '0')
        return "${date.year}-$month-$day"
    }

    fun trafficUsed(inbound: Long?, outbound: Long?): Long? {
        val limit = trafficLimitBytes ?: return null
        if (limit <= 0L) return null
        return (trafficMode ?: ProbeTrafficMode.SUM).used(inbound, outbound)?.takeIf { it >= 0L }
    }

    companion object {
        private const val LONG_TERM_MILLIS = 50L * 365L * 86_400_000L

        private val CURRENCY_SYMBOLS = mapOf(
            "CNY" to "¥",
            "RMB" to "¥",
            "USD" to "$",
            "EUR" to "€",
            "GBP" to "£",
            "JPY" to "JP¥",
            "HKD" to "HK$",
            "TWD" to "NT$",
            "CAD" to "C$",
            "AUD" to "A$",
            "SGD" to "S$",
            "KRW" to "₩",
            "RUB" to "₽",
            "INR" to "₹",
        )

        private val TAG_DELIMITERS = charArrayOf(';', ',', '，', '；', '、', '|')

        fun parseTags(raw: String?): List<String> =
            raw?.split(*TAG_DELIMITERS)
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.distinct()
                .orEmpty()

        fun currencySymbol(currency: String?): String {
            val trimmed = currency?.trim().orEmpty()
            if (trimmed.isEmpty()) return ""
            val upper = trimmed.uppercase()
            CURRENCY_SYMBOLS[upper]?.let { return it }
            if (trimmed == "￥") return "¥"
            return if (trimmed.length == 3 && trimmed.all { it.isLetter() }) "$upper " else trimmed
        }

        fun formatAmount(value: Double): String {
            val scaled = (abs(value) * 100.0).roundToLong()
            val whole = scaled / 100L
            val fraction = (scaled % 100L).toInt()
            val sign = if (value < 0) "-" else ""
            return when {
                fraction == 0 -> "$sign$whole"
                fraction % 10 == 0 -> "$sign$whole.${fraction / 10}"
                else -> "$sign$whole.${fraction.toString().padStart(2, '0')}"
            }
        }
    }
}

/** Converts 2-letter ISO region codes (`SG`, `HK`, `US`) into regional indicator flags while leaving existing flags untouched. */
object ProbeRegion {
    fun display(region: String?): String? {
        val trimmed = region?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (trimmed.length == 2 && trimmed[0].isAsciiLetter() && trimmed[1].isAsciiLetter()) {
            val first = REGIONAL_INDICATOR_A + (trimmed[0].uppercaseChar() - 'A')
            val second = REGIONAL_INDICATOR_A + (trimmed[1].uppercaseChar() - 'A')
            return buildString {
                appendCodePoint(first)
                appendCodePoint(second)
            }
        }
        return trimmed
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'A'..'Z' || this in 'a'..'z'

    private fun StringBuilder.appendCodePoint(codePoint: Int) {
        val offset = codePoint - 0x10000
        append(((offset ushr 10) + 0xD800).toChar())
        append(((offset and 0x3FF) + 0xDC00).toChar())
    }

    private const val REGIONAL_INDICATOR_A = 0x1F1E6
}
