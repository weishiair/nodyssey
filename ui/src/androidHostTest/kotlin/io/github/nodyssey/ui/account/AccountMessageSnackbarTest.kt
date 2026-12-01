package io.github.nodyssey.ui.account

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.nodyssey.core.NodeImageSite
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.ui.common.snackbarDuration
import io.github.plaza.core.net.SiteError
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The snackbar every account sub-page says its news through.
 *
 * These pages used to say the right sentence and offer nothing to press, which for a wall is the
 * whole failure: 需要确认一下你不是机器人 as a flat statement leaves the reader with a setting that
 * will not save and no idea that a web view would fix it. What is asserted here is that the button
 * follows the error rather than being decided per page.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class AccountMessageSnackbarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var verifiedUrl: String? = null
    private var verified = false
    private var browserUrl: String? = null
    private var externalBrowserUrl: String? = null
    private var signedIn = false
    private var retried = false

    private fun setMessage(
        message: AccountMessage?,
        onRetry: (() -> Unit)? = null,
        onOpenBrowser: ((String) -> Unit)? = null,
        onOpenExternalBrowser: ((String) -> Unit)? = null,
        embeddedWebViewSupportsSecurityCheck: Boolean = true,
    ) {
        composeRule.setContent {
            PlazaTheme {
                val hostState = remember { SnackbarHostState() }
                // A bare host rather than a Scaffold: the snackbar only needs somewhere to draw, and
                // a Scaffold here would be an inset contract nothing in this test honours.
                Box {
                    SnackbarHost(hostState)
                    AccountMessageSnackbar(
                        message = message,
                        snackbarHostState = hostState,
                        onShown = {},
                        onSignIn = { signedIn = true },
                        onVerify = {
                            verifiedUrl = it
                            verified = true
                        },
                        onRetry = onRetry,
                        onOpenBrowser = onOpenBrowser,
                        onOpenExternalBrowser = onOpenExternalBrowser,
                        embeddedWebViewSupportsSecurityCheck = embeddedWebViewSupportsSecurityCheck,
                    )
                }
            }
        }
    }

    @Test
    fun `a Cloudflare wall offers the verify button`() {
        setMessage(AccountMessage.Failure(SiteError.Cloudflare("https://www.nodeseek.com/page-2")))

        composeRule.onNodeWithText("需要确认一下你不是机器人").assertIsDisplayed()
        composeRule.onNodeWithText("去验证").performClick()

        assertTrue(verified)
    }

    @Test
    fun `being signed out offers signing in rather than verifying`() {
        setMessage(AccountMessage.Failure(SiteError.LoginRequired))

        composeRule.onNodeWithText("去验证").assertDoesNotExist()
        composeRule.onNodeWithText("登录").performClick()

        assertTrue(signedIn)
    }

    /** The rule is per error, not "always offer something": a retry needs a caller that can retry. */
    @Test
    fun `a network failure offers a retry only when the page supplied one`() {
        setMessage(AccountMessage.Failure(SiteError.Network), onRetry = { retried = true })

        composeRule.onNodeWithText("重试").performClick()

        assertTrue(retried)
    }

    @Test
    fun `a site security check opens the readable forum page via onOpenBrowser instead of onVerify or retry`() {
        setMessage(
            AccountMessage.Failure(SiteError.SecurityCheck(NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE)),
            onRetry = { retried = true },
            onOpenBrowser = { browserUrl = it },
        )

        composeRule.onNodeWithText("论坛正在进行安全检查").assertIsDisplayed()
        composeRule.onNodeWithText("重试").assertDoesNotExist()
        composeRule.onNodeWithText("在网页中打开").performClick()

        assertEquals(NodeSeekSite.BASE_URL, browserUrl)
        assertFalse(verified)
        assertFalse(retried)
    }

    @Test
    fun `a site security check on iOS uses external browser recovery instead of embedded web view`() {
        setMessage(
            AccountMessage.Failure(SiteError.SecurityCheck(NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE)),
            onRetry = { retried = true },
            onOpenBrowser = { browserUrl = it },
            onOpenExternalBrowser = { externalBrowserUrl = NodeImageSite.SITE_URL },
            embeddedWebViewSupportsSecurityCheck = false,
        )

        composeRule.onNodeWithText("论坛正在进行安全检查").assertIsDisplayed()
        composeRule.onNodeWithText("在网页中打开").assertDoesNotExist()
        composeRule.onNodeWithText("重试").assertDoesNotExist()
        composeRule.onNodeWithText("用浏览器打开").performClick()

        assertEquals(NodeImageSite.SITE_URL, externalBrowserUrl)
        assertEquals(null, browserUrl)
        assertFalse(verified)
        assertFalse(retried)
    }

    @Test
    fun `a site security check without recovery callbacks shows no action button and uses short duration`() {
        val error = SiteError.SecurityCheck(NodeImageSite.NODESEEK_AUTHORIZATION_CHALLENGE)
        assertEquals(SnackbarDuration.Short, snackbarDuration(error, hasAction = false))
        assertEquals(SnackbarDuration.Indefinite, snackbarDuration(error, hasAction = true))

        setMessage(AccountMessage.Failure(error))

        composeRule.onNodeWithText("论坛正在进行安全检查").assertIsDisplayed()
        composeRule.onNodeWithText("在网页中打开").assertDoesNotExist()
        composeRule.onNodeWithText("去验证").assertDoesNotExist()
        composeRule.onNodeWithText("重试").assertDoesNotExist()
    }
}
