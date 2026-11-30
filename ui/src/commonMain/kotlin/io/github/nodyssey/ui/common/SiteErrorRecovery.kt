package io.github.nodyssey.ui.common

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_open_in_browser
import io.github.nodyssey.ui.resources.action_open_in_external_browser
import io.github.nodyssey.ui.resources.action_retry
import io.github.nodyssey.ui.resources.action_sign_in
import io.github.nodyssey.ui.resources.action_verify
import io.github.nodyssey.ui.settings.embeddedWebViewPassesSiteSecurityCheck
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.component.StatusAction
import org.jetbrains.compose.resources.stringResource

/*
 * The recovery half of a failure, for everywhere a full-screen [SiteErrorState] will not fit.
 *
 * [SiteErrorState] already knows that a Cloudflare wall is cleared by opening the web view and a
 * signed-out account by signing in. Every snackbar and inline strip re-derived that on its own, and
 * three of them settled on a hardcoded 重试 — which for a challenge is a button that cannot work:
 * retrying without clearing the wall earns the same wall, and the only control that would clear it
 * was on the screen the reader did not get. A cached feed therefore had no way out of the loop at
 * all, because the full-screen state only takes over when there is nothing cached to lose.
 *
 * So the rule lives here once, in the same shape [SiteErrorState] uses, and the short surfaces ask
 * for it instead of guessing.
 */

/**
 * Where to send a web view for this failure.
 *
 * A challenge names the address it refused, and that address is the only one worth opening: NodeSeek
 * exempts its home page from the challenge, so the reconstructed "page the reader was on" was
 * routinely a page with nothing to solve — see [SiteError.Cloudflare]. A security check names the
 * same, unless what was refused is a JSON endpoint, which no browser renders as a page. Everything
 * else has no such address, so the caller's own page stands.
 */
fun SiteError.webViewUrl(fallback: String): String =
    when (this) {
        is SiteError.Cloudflare -> url

        // An API answer carries the endpoint it was refused on, which is not a page a person can
        // read — see [NodeSeekSite.isApiUrl].
        is SiteError.SecurityCheck -> url.takeUnless(NodeSeekSite::isApiUrl) ?: fallback

        else -> fallback
    }

/** Where the external browser goes for a security check: the refused page if a person can read it, else the screen's own page, else the site. */
fun SiteError.SecurityCheck.externalBrowserUrl(readablePageUrl: String?): String =
    webViewUrl(readablePageUrl ?: NodeSeekSite.BASE_URL)

/**
 * Which button this failure deserves, or none when the reader cannot do anything about it.
 *
 * Null in four cases, and each is a button that would lie: a level wall no press can raise, a 私有
 * thread no press opens at all, a request that was never sent, and any failure whose recovery the
 * caller did not supply — a screen with no way to reach the web view passes no [onVerify], and gets
 * no 去验证.
 */
@Composable
fun siteErrorRecovery(
    error: SiteError,
    /** Handed the address Cloudflare refused — see [SiteError.Cloudflare]. */
    onVerify: ((String) -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    /** Opens a readable forum page in a regular WebView (`WebViewGoal.MANAGE`) for [SiteError.SecurityCheck]. */
    onOpenBrowser: ((String) -> Unit)? = null,
    onOpenExternalBrowser: ((String) -> Unit)? = null,
    embeddedWebViewSupportsSecurityCheck: Boolean = embeddedWebViewPassesSiteSecurityCheck,
): StatusAction? {
    val verify = stringResource(Res.string.action_verify)
    val signIn = stringResource(Res.string.action_sign_in)
    val retry = stringResource(Res.string.action_retry)
    val openInBrowser = stringResource(Res.string.action_open_in_browser)
    val openInExternalBrowser = stringResource(Res.string.action_open_in_external_browser)
    return when (error) {
        is SiteError.Cloudflare -> onVerify?.let { open -> StatusAction(verify) { open(error.url) } }

        SiteError.LoginRequired -> onSignIn?.let { StatusAction(signIn, it) }

        // 重试 first, and 登录 only when there is nothing to retry with. A session we are holding is
        // the reason this is not the branch above: pressing 登录 on a sign-in that already worked
        // repeats it, which is the loop this error exists to break.
        SiteError.SessionUnrecognised ->
            onRetry?.let { StatusAction(retry, it) } ?: onSignIn?.let { StatusAction(signIn, it) }

        // Both ends of 阅读权限, "nothing was requested" and a term the site would not even search
        // all fail the same test: there is no press that changes the answer. See the matching
        // branches in [SiteErrorState].
        is SiteError.LevelRequired,
        SiteError.PrivatePost,
        SiteError.NotWired,
        SiteError.QueryTooShort,
        -> null

        // The site's own security check does not issue `cf_clearance`, so it must not open
        // `WebViewGoal.CHALLENGE` (`onVerify`) — use a regular `WebViewGoal.MANAGE` page on Android
        // (`onOpenBrowser`) or the external browser on iOS (`onOpenExternalBrowser`).
        is SiteError.SecurityCheck ->
            if (embeddedWebViewSupportsSecurityCheck) {
                onOpenBrowser?.let { open -> StatusAction(openInBrowser) { open(error.webViewUrl(NodeSeekSite.BASE_URL)) } }
            } else {
                onOpenExternalBrowser?.let { open ->
                    StatusAction(openInExternalBrowser) { open(error.externalBrowserUrl(NodeSeekSite.BASE_URL)) }
                }
            } ?: onRetry?.let { StatusAction(retry, it) }

        SiteError.Network,
        SiteError.Unparsable,
        SiteError.RateLimited,
        is SiteError.Http,
        SiteError.Unknown,
        -> onRetry?.let { StatusAction(retry, it) }
    }
}

/**
 * Says a failure once, with the button that clears it.
 *
 * For the screens that hold their failure in state and clear it on [onShown]. A feed whose failure
 * comes from Paging has no such state and keys on the message instead; it calls [siteErrorRecovery]
 * directly rather than going through here.
 *
 * [detail] is the site's own sentence when it sent one — 鸡腿不足, 对方已屏蔽你 — which always beats
 * our wording. A challenge never carries one: it is Cloudflare talking, not the forum.
 */
@Composable
fun SiteErrorSnackbar(
    error: SiteError?,
    snackbarHostState: SnackbarHostState,
    onShown: () -> Unit,
    detail: String? = null,
    onVerify: ((String) -> Unit)? = null,
    onSignIn: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
    onOpenBrowser: ((String) -> Unit)? = null,
    onOpenExternalBrowser: ((String) -> Unit)? = null,
) {
    val fallback = error?.shortMessage()
    val action = error?.let {
        siteErrorRecovery(
            error = it,
            onVerify = onVerify,
            onSignIn = onSignIn,
            onRetry = onRetry,
            onOpenBrowser = onOpenBrowser,
            onOpenExternalBrowser = onOpenExternalBrowser,
        )
    }
    LaunchedEffect(error, detail) {
        if (error == null) return@LaunchedEffect
        val result =
            snackbarHostState.showSnackbar(
                message = detail?.takeIf { it.isNotBlank() } ?: fallback.orEmpty(),
                actionLabel = action?.label,
                duration = snackbarDuration(error, hasAction = action != null),
            )
        onShown()
        if (result == SnackbarResult.ActionPerformed) action?.onClick?.invoke()
    }
}

/**
 * How long a failure stays on screen.
 *
 * The walls that need a human wait for one only when the snackbar actually offers a button to act
 * on: an indefinite snackbar with no action button cannot be acted on and stays stuck on screen.
 * Everything else is a passing failure and says so briefly.
 */
internal fun snackbarDuration(
    error: SiteError,
    hasAction: Boolean,
): SnackbarDuration =
    if (!hasAction) {
        SnackbarDuration.Short
    } else {
        when (error) {
            is SiteError.Cloudflare, is SiteError.SecurityCheck, SiteError.LoginRequired, SiteError.SessionUnrecognised ->
                SnackbarDuration.Indefinite

            else -> SnackbarDuration.Short
        }
    }
