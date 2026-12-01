package io.github.nodyssey.data.imagehost

import io.github.nodyssey.core.NodeImageSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.html.Selectors
import io.github.plaza.core.net.HttpBody
import io.github.plaza.core.net.HttpRequest
import io.github.plaza.core.net.HttpResponse
import io.github.plaza.core.net.HttpTransport
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.WebUrl
import io.github.plaza.core.net.isChallengeAnswer
import io.github.plaza.core.net.isSiteSecurityCheckAnswer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * One short-lived, isolated HTTP session for exchanging a NodeSeek cAuth grant with NodeImage.
 *
 * NodeImage's `/api/auth/verify` issues a session cookie that `/api/user/status` and
 * `/api/user/api-key` read right after. Keeping that cookie in a per-attempt ephemeral jar — never
 * in the forum's shared cookie store and never following redirects — preserves the boundary
 * between NodeSeek cookies and third-party image host credentials.
 */
interface NodeImageAuthSession {
    val http: HttpTransport

    fun close() = Unit
}

/**
 * One-tap NodeImage API key synchronization using NodeSeek's official cAuth grant.
 *
 * Flow:
 * 1. `GET https://www.nodeseek.com/api/cAuth?target=NodeImage` over the forum's no-redirect
 *    transport to obtain the signed grant `{data, wtf, sign, links}`.
 * 2. Open a fresh ephemeral [NodeImageAuthSession] scoped strictly to `api.nodeimage.com`.
 * 3. `POST /api/auth/verify` with `{data, wtf, sign}` to establish the temporary NodeImage session.
 * 4. `GET /api/user/status` to verify `isAuthenticated == true` and, when [expectedUid] is known,
 *    that the authorized NodeImage account matches the signed-in forum account.
 * 5. `GET /api/user/api-key` to read the user's NodeImage API key and validate its format.
 */
internal class NodeImageAuthorization(
    private val forum: HttpTransport,
    private val createSession: suspend () -> NodeImageAuthSession,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun fetchApiKey(
        expectedUid: Long? = null,
        checkCurrent: () -> Unit = {},
    ): String {
        checkCurrent()
        val verifyPayload = requestForumGrant(checkCurrent)
        checkCurrent()
        val session = createSession()
        return try {
            val verifyUrl = NodeImageSite.absoluteApiUrl(NodeImageSite.AUTH_VERIFY_PATH)
            val verifyResponse = executeNodeImage(
                session.http,
                HttpRequest(
                    url = verifyUrl,
                    method = "POST",
                    headers = nodeImageHeaders(),
                    body = HttpBody.Text(verifyPayload, "application/json; charset=utf-8"),
                ),
            )
            checkNodeImageSuccess(verifyResponse)
            checkCurrent()

            val statusUrl = NodeImageSite.absoluteApiUrl(NodeImageSite.USER_STATUS_PATH)
            val statusBody = executeNodeImage(
                session.http,
                HttpRequest(
                    url = statusUrl,
                    method = "GET",
                    headers = nodeImageHeaders(),
                ),
            )
            verifyAuthenticatedAccount(statusBody, expectedUid)
            checkCurrent()

            val keyUrl = NodeImageSite.absoluteApiUrl(NodeImageSite.USER_API_KEY_PATH)
            val keyBody = executeNodeImage(
                session.http,
                HttpRequest(
                    url = keyUrl,
                    method = "GET",
                    headers = nodeImageHeaders(),
                ),
            )
            val apiKey = extractApiKey(keyBody)
            checkCurrent()
            apiKey
        } finally {
            session.close()
        }
    }

    private suspend fun requestForumGrant(checkCurrent: () -> Unit): String {
        val response = forum.execute(
            HttpRequest(
                url = NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE,
                headers = mapOf(
                    "Accept" to "application/json",
                    "Referer" to NodeImageSite.NODESEEK_CONNECT_URL,
                ),
            ),
        )
        checkCurrent()
        val markers = NodeSeekSite.CONFIG.markers
        val cfMitigated = response.header("cf-mitigated")
        if (response.code == 468 || isSiteSecurityCheckAnswer(response.code, response.body, cfMitigated, markers)) {
            // Pass the refused API URL rather than `/connect?target=NodeImage`: the connect route
            // expects a popup `window.opener` and cannot finish standalone web auth, while an API
            // URL lets `SiteError.SecurityCheck.webViewUrl` fall back to the forum's readable home
            // page so the reader can clear the security check and retry one-tap sync.
            throw SiteException(SiteError.SecurityCheck(NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE))
        }
        if (isChallengeAnswer(response.code, response.body, cfMitigated, markers)) {
            throw SiteException(SiteError.Cloudflare(NodeImageSite.NODESEEK_CONNECT_URL))
        }
        if (response.code == 401 ||
            response.code in 300..399 ||
            response.url != NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE
        ) {
            throw SiteException(SiteError.LoginRequired)
        }
        if (response.code == 429) {
            throw SiteException(SiteError.RateLimited)
        }
        if (!response.isSuccessful) {
            throw ImageHostException(ImageHostError.Http(response.code))
        }
        val grant = decodeGrant(response.body)
        if (!grant.success) {
            throw SiteException(SiteError.LoginRequired)
        }
        val targetsNodeImage = grant.links.any { link ->
            val parsed = WebUrl.parse(link) ?: return@any false
            parsed.scheme.equals("https", ignoreCase = true) &&
                parsed.userInfo == null &&
                parsed.host?.equals(NodeImageSite.SITE_HOST, ignoreCase = true) == true &&
                (parsed.port == -1 || parsed.port == 443)
        }
        val signText = (grant.sign as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()
        if (!targetsNodeImage || grant.data == JsonNull || grant.wtf == JsonNull || signText.isNullOrEmpty()) {
            throw ImageHostException(ImageHostError.AuthorizationRejected)
        }
        // Preserve the signed JSON values verbatim (data may be an object or string).
        return JsonObject(
            mapOf(
                "data" to grant.data,
                "wtf" to grant.wtf,
                "sign" to grant.sign,
            ),
        ).toString()
    }

    private suspend fun executeNodeImage(
        http: HttpTransport,
        request: HttpRequest,
    ): String {
        val response: HttpResponse = try {
            http.execute(request)
        } catch (error: SiteException) {
            throw ImageHostException(ImageHostError.Network, cause = error)
        }
        val body = response.body
        val isChallenge =
            response.header("cf-mitigated")?.equals("challenge", ignoreCase = true) == true ||
                Selectors.CLOUDFLARE_MARKERS.any(body::contains)
        if (isChallenge) throw ImageHostException(ImageHostError.Cloudflare)

        // Never follow or accept a redirect that could take the signed payload or cookie off-host.
        if (response.code in 300..399 || response.url != request.url) {
            throw ImageHostException(ImageHostError.AuthorizationRejected)
        }

        val detail = body.errorDetail()
        return when {
            response.isSuccessful -> body

            response.code == 401 || response.code == 403 ->
                throw ImageHostException(ImageHostError.AuthorizationRejected, detail)

            else -> throw ImageHostException(ImageHostError.Http(response.code), detail)
        }
    }

    private fun checkNodeImageSuccess(body: String) {
        val root = body.asJsonObject()
        if (root["success"]?.jsonPrimitive?.booleanOrNull == false) {
            throw ImageHostException(ImageHostError.AuthorizationRejected, root.stringAt("message", "error"))
        }
    }

    private fun verifyAuthenticatedAccount(body: String, expectedUid: Long?) {
        val root = body.asJsonObject()
        val authenticated = root["isAuthenticated"]?.jsonPrimitive?.booleanOrNull == true
        if (!authenticated) {
            throw ImageHostException(ImageHostError.AuthorizationRejected)
        }
        val userIdElement = root["userId"]
        val userId = userIdElement?.let {
            runCatching { it.jsonPrimitive.longOrNull ?: it.jsonPrimitive.contentOrNull?.toLongOrNull() }.getOrNull()
        } ?: throw ImageHostException(ImageHostError.AuthorizationRejected)
        if (expectedUid != null && userId != expectedUid) {
            throw ImageHostException(ImageHostError.AccountMismatch)
        }
    }

    private fun extractApiKey(body: String): String {
        val root = body.asJsonObject()
        if (root["success"]?.jsonPrimitive?.booleanOrNull == false) {
            throw ImageHostException(ImageHostError.AuthorizationRejected, root.stringAt("message", "error"))
        }
        val key = root.stringAt("api_key", "apiKey")?.trim()
            ?: throw ImageHostException(ImageHostError.Unparsable, detail = body.take(DETAIL_CHARS))
        if (!NodeImageSite.isPlausibleApiKey(key)) {
            throw ImageHostException(ImageHostError.Unparsable, detail = body.take(DETAIL_CHARS))
        }
        return key
    }

    private fun decodeGrant(body: String): GrantEnvelope = try {
        json.decodeFromString<GrantEnvelope>(body)
    } catch (_: SerializationException) {
        throw ImageHostException(ImageHostError.Unparsable, detail = body.take(DETAIL_CHARS))
    } catch (_: IllegalArgumentException) {
        throw ImageHostException(ImageHostError.Unparsable, detail = body.take(DETAIL_CHARS))
    }

    private fun nodeImageHeaders(): Map<String, String> = mapOf(
        "Accept" to "application/json",
        "Origin" to NodeImageSite.SITE_URL,
    )
}

@Serializable
private data class GrantEnvelope(
    val success: Boolean = false,
    val data: JsonElement = JsonNull,
    val wtf: JsonElement = JsonNull,
    val sign: JsonElement = JsonNull,
    val links: List<String> = emptyList(),
)
