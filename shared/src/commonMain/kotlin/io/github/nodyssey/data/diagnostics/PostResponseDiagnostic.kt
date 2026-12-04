package io.github.nodyssey.data.diagnostics

import kotlinx.serialization.Serializable

/** Fixed response features only: never a response body, arbitrary header or cookie value. */
@Serializable
data class PostResponseDiagnostic(
    val recordedAtMillis: Long,
    val requestedUrl: String,
    val finalUrl: String,
    val statusCode: Int,
    val server: String,
    val cfRay: String?,
    val cfMitigated: Boolean,
    val contentType: String,
    val sampledBytes: Int,
    val bodyFeatures: List<String>,
    val sentCookieNames: List<String>,
    val receivedCookieNames: List<String>,
    val remoteAddress: String?,
    val protocol: String?,
    val tlsVersion: String?,
    val routeEchBytes: Int?,
    /** `Server-Timing`'s `cfOrigin` duration; 0 means the edge answered on its own. Null on older records. */
    val cfOriginMillis: Int? = null,
    val connectionEngine: String? = null,
    /** Cookies eligible at request time when the transport does not expose its actual request header. */
    val availableCookieNames: List<String>? = null,
    /** How far 安全检查时用内置网页代为加载 got after this answer — a `RecoveryStep` name. */
    val recovery: String? = null,
    /**
     * What an unlabelled edge security check said: its `<title>` and a short text summary with
     * scripts, styles and token-like runs removed — never the page's HTML. Only for a 403 the edge
     * answered without the origin (`cfOrigin;dur=0`); see [io.github.plaza.core.net.isUnlabelledSecurityCheck].
     */
    val pageSample: String? = null,
    /** The id of the read that left this record, so a later note finds it — see [io.github.plaza.core.net.REQUEST_ID_HEADER]. */
    val requestKey: String? = null,
)
