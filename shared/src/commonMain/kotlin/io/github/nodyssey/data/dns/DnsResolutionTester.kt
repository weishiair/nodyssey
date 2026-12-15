package io.github.nodyssey.data.dns

import kotlinx.coroutines.flow.StateFlow

/** Tests a new forum connection through the saved DNS and TLS stack, not a separate resolver. */
interface DnsResolutionTester {
    suspend fun resolve(): Result<DnsResolution>
}

/** SYSTEM is a direct choice, not evidence of a failed DoH lookup. */
enum class DnsSource { DOH, SYSTEM_FALLBACK, SYSTEM, UNKNOWN }

enum class SmartRouteRegion { JAPAN, US_WEST }

/** Only a TLS verdict or the target site's own trace can establish ACCEPTED or NOT_USED. */
enum class EchStatus { ACCEPTED, NOT_USED, REJECTED, NOT_ESTABLISHED, UNKNOWN }

enum class ConnectionFailure { DNS, ECH_CONFIG, TCP, TLS, CERTIFICATE, HTTP, TIMEOUT, OTHER }

/**
 * One probe, including partial results when a later stage failed. A cached route is not a fresh
 * DoH round trip. A missing measurement (null) differs from an observed absence (false).
 */
data class DnsResolution(
    val host: String,
    val addresses: List<String>,
    val elapsedMillis: Long,
    val source: DnsSource,
    val ech: EchStatus,
    val provider: DohProvider? = null,
    val route: SmartRouteRegion? = null,
    val cached: Boolean = false,
    val echConfig: Boolean? = null,
    val failure: ConnectionFailure? = null,
    val httpCode: Int? = null,
    val dnsMillis: Long? = null,
)

data class RecentConnectionCheck(
    val config: DohConfig,
    val networkGeneration: Long,
    val testedAtMillis: Long,
    val resolution: DnsResolution,
)

/**
 * 加密 DNS as the dependency graph carries it: the setting, the test, and what this platform can
 * actually act on.
 *
 * One member on `AppContainer` rather than three, because the three are one feature and a platform
 * either has it or does not. Both platforms have it — Android hands its clients a resolver, Apple
 * configures the process's default privacy context — but they do not have all of it, which is what
 * [capabilities] is for.
 */
class DohSupport(
    val settings: DohSettings,
    val tester: DnsResolutionTester,
    val capabilities: DohCapabilities,
    val networkGeneration: StateFlow<Long>,
    /** Runtime suspension, separate from the saved preference so disconnecting restores it. */
    val pausedForProxy: StateFlow<Boolean>,
    /** 代为加载 and 网页兼容模式, where the platform's web view can answer the forum's reads; null hides them. */
    val webAssist: WebAssistSettings? = null,
) {
    /** In memory only, so reopening settings can show the last check without sending a request. */
    var recentCheck: RecentConnectionCheck? = null
}

/**
 * The parts of 加密 DNS that are not the same on both platforms.
 *
 * Not a list of what is implemented — a list of what the platform's resolver *can be asked*. Android
 * runs the resolver itself, inside the app's own HTTP clients, so both answers are yes there. Apple
 * hands the question to the system: `nw_privacy_context_require_encrypted_name_resolution` takes a
 * server and a boolean, and neither the record types it queries nor a retreat to cleartext is part
 * of that conversation.
 *
 * The screen reads these to decide which rows exist, rather than drawing a control that would store
 * a value nothing reads.
 */
data class DohCapabilities(
    /**
     * Whether the resolver can be told to skip AAAA queries — true where the app *is* the resolver.
     */
    val canChooseRecordTypes: Boolean,
    /**
     * Whether a failed encrypted lookup may retreat to the platform resolver.
     *
     * False on Apple, and not for lack of trying: the resolver config passed to
     * `nw_privacy_context_require_encrypted_name_resolution` is documented to take effect *only*
     * while `require_encrypted_name_resolution` is true, and while that is true "all cleartext name
     * resolution will be blocked". There is no third state to offer.
     */
    val canFallBackToSystem: Boolean,
    /**
     * Whether a lookup can move on to the next server when one fails — true where the app runs the
     * resolver and can simply ask again.
     *
     * False on Apple for the same header's reason: the privacy context takes *a* resolver config, one
     * URL and its addresses, and there is no list to hand it. The screen there picks one server
     * rather than ordering several, and [DohConfig.chain] is read for its first entry only.
     */
    val triesServersInOrder: Boolean,
)
