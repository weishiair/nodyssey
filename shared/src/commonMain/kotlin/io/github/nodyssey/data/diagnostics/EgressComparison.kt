package io.github.nodyssey.data.diagnostics

/**
 * 出口对比 — what the native stack and the in-app web view each look like from the edge, read off
 * the forum's own `/cdn-cgi/trace`.
 *
 * It exists for one question: the site's security check passes in the web view and refuses every
 * native request, and the difference has to be one of the things the edge can see. This is the
 * short list of those things — which address family the traffic leaves on, which colo answered,
 * which HTTP and TLS versions were negotiated — measured the same way on both stacks so a report
 * can put them side by side. The two reads run sequentially rather than together, the way the
 * probes do: the comparison is meaningless if each one measured the other's contention.
 *
 * The address itself is never stored and never drawn. `sameAddress` answers the only question it
 * was needed for — did the two stacks leave through the same door — and the raw strings are dropped
 * inside [compareEgress]. Everything that survives onto the screen is a fixed-shape token off the
 * validation patterns below.
 */

enum class IpFamily { V4, V6 }

/**
 * @property ipFamily which address family the egress IP was, never the address itself.
 * @property colo the three-letter edge airport code that answered.
 * @property country the `loc` the edge reported for the egress.
 * @property httpVersion e.g. `http/2`.
 * @property tlsVersion e.g. `TLSv1.3`.
 */
data class EgressTrace(
    val ipFamily: IpFamily?,
    val colo: String?,
    val country: String?,
    val httpVersion: String?,
    val tlsVersion: String?,
)

enum class EgressFailure {
    /** The read did not answer inside its deadline. */
    TIMEOUT,

    /** The edge answered with a non-2xx status — which is what the security check itself produces. */
    HTTP,

    /** Transport failure — no connection, TLS, reset. */
    NETWORK,

    /** A 2xx whose body did not parse as a trace — no valid `ip=` line. */
    UNREADABLE,

    /** This platform has no way to perform this half of the read at all. */
    UNAVAILABLE,
}

/** What one side of the pair came back with, before parsing. */
sealed interface EgressRead {
    data class Body(val text: String) : EgressRead

    data class Failed(val failure: EgressFailure, val statusCode: Int? = null) : EgressRead
}

/** One side of the comparison, parsed. */
sealed interface EgressSide {
    data class Answered(val trace: EgressTrace) : EgressSide

    data class Failed(val failure: EgressFailure, val statusCode: Int? = null) : EgressSide
}

data class EgressComparison(
    val native: EgressSide,
    val webView: EgressSide,
    /** Whether both sides left through the same address. Null unless both parsed — a failure is not a difference. */
    val sameAddress: Boolean?,
)

/** The path every Cloudflare zone answers with a plain-text trace of the request that reached it. */
const val CLOUDFLARE_TRACE_PATH = "/cdn-cgi/trace"

/**
 * Compares the two raw reads.
 *
 * Parsing is validation, not extraction: a value that does not match its fixed shape is dropped
 * rather than carried, because the screen pastes what it is given into a public thread. A body
 * with no valid `ip=` is not a trace at all — it is whatever page answered instead, most often the
 * security check itself — and comes back [EgressFailure.UNREADABLE].
 */
fun compareEgress(native: EgressRead, webView: EgressRead): EgressComparison {
    val nativeSide = parseSide(native)
    val webViewSide = parseSide(webView)
    val sameAddress =
        if (nativeSide is ParsedTrace && webViewSide is ParsedTrace) {
            nativeSide.ip == webViewSide.ip
        } else {
            null
        }
    return EgressComparison(nativeSide.side, webViewSide.side, sameAddress)
}

/** The internal parse result, which carries the raw IP just far enough to compare — never out of this file. */
private sealed interface ParseOutcome {
    val side: EgressSide
}

private class ParsedTrace(val ip: String, override val side: EgressSide.Answered) : ParseOutcome

private class ParseFailed(override val side: EgressSide.Failed) : ParseOutcome

private fun parseSide(read: EgressRead): ParseOutcome =
    when (read) {
        is EgressRead.Failed -> ParseFailed(EgressSide.Failed(read.failure, read.statusCode))
        is EgressRead.Body -> parseTrace(read.text)
    }

/**
 * Whether [raw] is a real IP address, and which family — validation only, no platform API.
 *
 * The edge's trace endpoint is under somebody else's control, and `sameAddress` is only as honest
 * as the values compared: a garbage `ip=` line compared equal to itself would print 相同 for two
 * stacks that never answered at all.
 */
private fun ipFamilyOf(raw: String): IpFamily? =
    when {
        isIpv4(raw) -> IpFamily.V4
        isIpv6(raw) -> IpFamily.V6
        else -> null
    }

/** Exactly four decimal octets of 0..255 — leading zeros are tolerated, out-of-range octets are not. */
private fun isIpv4(raw: String): Boolean {
    val octets = raw.split('.')
    if (octets.size != 4) return false
    return octets.all { octet ->
        octet.length in 1..3 && octet.all(Char::isDigit) && octet.toInt() <= 255
    }
}

/**
 * A full or compressed v6, optionally ending in an embedded v4 (which counts as two groups).
 *
 * No zone identifiers and no brackets: neither is part of the address the edge reports, and both
 * are how a malformed value would otherwise smuggle extra characters past the group check.
 */
private fun isIpv6(raw: String): Boolean {
    if (raw.contains('%') || raw.contains('[') || raw.contains(']')) return false
    // `:::` reads as overlapping compressions; without this it would slip past the count below.
    if (raw.contains(":::")) return false
    val compressed = raw.contains("::")
    if (raw.length - raw.replace("::", "").length > 2) return false
    // Apart from the compression itself, a single leading or trailing colon is malformed.
    if (!compressed && (raw.startsWith(":") || raw.endsWith(":"))) return false
    if (compressed) {
        if (raw.substringBefore("::").startsWith(":")) return false
        if (raw.substringAfter("::").endsWith(":")) return false
    }
    val groups = raw.split(":").filter { it.isNotEmpty() }
    // `::` alone is the unspecified address.
    if (groups.isEmpty()) return compressed
    if (groups.dropLast(1).any { !isHexGroup(it) }) return false
    val last = groups.last()
    val explicit = if (last.contains('.')) {
        // An embedded v4 in the final group, which counts as two v6 groups.
        if (!isIpv4(last)) return false
        groups.size - 1 + 2
    } else {
        if (!isHexGroup(last)) return false
        groups.size
    }
    return if (compressed) explicit <= 7 else explicit == 8
}

private fun isHexGroup(group: String): Boolean =
    group.length in 1..4 && group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

private fun parseTrace(body: String): ParseOutcome {
    val fields =
        body.lineSequence()
            .map { it.trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
    val rawIp = fields["ip"] ?: return ParseFailed(EgressSide.Failed(EgressFailure.UNREADABLE))
    val family = ipFamilyOf(rawIp) ?: return ParseFailed(EgressSide.Failed(EgressFailure.UNREADABLE))
    return ParsedTrace(
        // Lowercased so the comparison is case-insensitive — the same v6 address written
        // `2001:DB8::1` and `2001:db8::1` is the same door. No `::` expansion: the trace endpoint's
        // own output is canonical already.
        rawIp.lowercase(),
        EgressSide.Answered(
            EgressTrace(
                ipFamily = family,
                colo = fields["colo"]?.takeIf { COLO.matches(it) },
                country = fields["loc"]?.takeIf { LOC.matches(it) },
                httpVersion = fields["http"]?.takeIf { HTTP_VERSION.matches(it) },
                tlsVersion = fields["tls"]?.takeIf { TLS_VERSION.matches(it) },
            ),
        ),
    )
}

private val COLO = Regex("[A-Z]{3}")
private val LOC = Regex("[A-Z]{2}")
private val HTTP_VERSION = Regex("http/[0-9.]+")
private val TLS_VERSION = Regex("TLSv1\\.[0-3]")
