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

/** The trace read may only ever be on the address it asked for — a redirect or a script elsewhere is not a trace. */
fun isTraceNavigation(requested: String, target: String): Boolean = target.substringBefore('#') == requested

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
            nativeSide.family == webViewSide.family && nativeSide.address.contentEquals(webViewSide.address)
        } else {
            null
        }
    return EgressComparison(nativeSide.side, webViewSide.side, sameAddress)
}

/** The internal parse result, which carries the address bytes just far enough to compare — never out of this file. */
private sealed interface ParseOutcome {
    val side: EgressSide
}

private class ParsedTrace(
    val family: IpFamily,
    val address: ByteArray,
    override val side: EgressSide.Answered,
) : ParseOutcome

private class ParseFailed(override val side: EgressSide.Failed) : ParseOutcome

private fun parseSide(read: EgressRead): ParseOutcome =
    when (read) {
        is EgressRead.Failed -> ParseFailed(EgressSide.Failed(read.failure, read.statusCode))
        is EgressRead.Body -> parseTrace(read.text)
    }

/**
 * The parsed address, bytes rather than text: `2001:db8:0:0:0:0:0:1` and `2001:db8::1` are the same
 * door and must compare as one, which only a canonical form can promise. An IPv4-mapped answer is
 * normalised to the v4 it names, because the edge sees one address either way.
 *
 * The edge's trace endpoint is under somebody else's control, and `sameAddress` is only as honest
 * as the values compared: a garbage `ip=` line compared equal to itself would print 相同 for two
 * stacks that never answered at all.
 */
private fun parseAddress(raw: String): Pair<IpFamily, ByteArray>? {
    parseIpv4(raw)?.let { return IpFamily.V4 to it }
    parseIpv6(raw)?.let { bytes ->
        // ::ffff:a.b.c.d is the v4 it embeds wearing v6 syntax — compare it as the v4.
        val mapped = bytes.copyOfRange(0, 10).all { it == 0.toByte() } &&
            bytes[10] == 0xff.toByte() && bytes[11] == 0xff.toByte()
        return if (mapped) IpFamily.V4 to bytes.copyOfRange(12, 16) else IpFamily.V6 to bytes
    }
    return null
}

/** Exactly four decimal octets of 0..255 — ASCII digits only, leading zeros tolerated. */
private fun parseIpv4(raw: String): ByteArray? {
    val octets = raw.split('.')
    if (octets.size != 4) return null
    val bytes = octets.map { octet ->
        if (octet.length !in 1..3 || !octet.all { it in '0'..'9' }) return null
        val value = octet.toInt()
        if (value > 255) return null
        value.toByte()
    }
    return bytes.toByteArray()
}

/**
 * A full or compressed v6 as sixteen bytes, optionally ending in an embedded v4 (which fills the
 * last four). No zone identifiers, no brackets, and no empty group anywhere outside the one `::`:
 * each of those is how a malformed value would otherwise read as an address it is not.
 */
private fun parseIpv6(raw: String): ByteArray? {
    if (!raw.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) return null
    val first = raw.indexOf("::")
    val compressed = first >= 0
    // A second `::` — overlapping or not — is malformed; this also refuses `:::`.
    if (compressed && raw.indexOf("::", first + 1) >= 0) return null
    val headPart = if (compressed) raw.substring(0, first) else raw
    val tailPart = if (compressed) raw.substring(first + 2) else ""

    fun groupBytes(part: String, mayEmbedV4: Boolean): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val pieces = part.split(":")
        if (pieces.any { it.isEmpty() }) return null
        val groups = mutableListOf<Int>()
        pieces.forEachIndexed { index, piece ->
            if (piece.contains('.')) {
                // An embedded v4 may only ever be the whole address's final piece.
                if (!mayEmbedV4 || index != pieces.lastIndex) return null
                val v4 = parseIpv4(piece) ?: return null
                v4.forEachIndexed { i, byte ->
                    if (i % 2 == 0) groups.add(byte.toInt() and 0xff shl 8) else groups[groups.lastIndex] = groups.last() or (byte.toInt() and 0xff)
                }
            } else {
                if (piece.length !in 1..4 || !piece.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                groups.add(piece.toInt(16))
            }
        }
        return groups
    }

    // The v4 embeds at the address's end: the tail of a compressed form, or the one uncompressed part.
    val head = groupBytes(headPart, mayEmbedV4 = !compressed) ?: return null
    val tail = groupBytes(tailPart, mayEmbedV4 = compressed) ?: return null
    val total = head.size + tail.size
    if (compressed) {
        if (total > 7) return null
    } else {
        if (total != 8) return null
    }
    val bytes = ByteArray(16)
    head.forEachIndexed { index, group ->
        bytes[index * 2] = (group shr 8).toByte()
        bytes[index * 2 + 1] = group.toByte()
    }
    tail.forEachIndexed { index, group ->
        val at = 8 - tail.size + index
        bytes[at * 2] = (group shr 8).toByte()
        bytes[at * 2 + 1] = group.toByte()
    }
    return bytes
}

private fun parseTrace(body: String): ParseOutcome {
    val fields =
        body.lineSequence()
            .map { it.trim() }
            .filter { it.contains('=') }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
    val rawIp = fields["ip"] ?: return ParseFailed(EgressSide.Failed(EgressFailure.UNREADABLE))
    val (family, address) = parseAddress(rawIp) ?: return ParseFailed(EgressSide.Failed(EgressFailure.UNREADABLE))
    return ParsedTrace(
        family,
        address,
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
