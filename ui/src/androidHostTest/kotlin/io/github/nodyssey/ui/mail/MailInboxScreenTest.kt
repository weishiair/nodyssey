package io.github.nodyssey.ui.mail

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.nodyssey.data.mail.MailAuthMode
import io.github.nodyssey.data.mail.MailMessage
import io.github.nodyssey.data.mail.Mailbox
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class MailInboxScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `an unread filter automatically continues past a fully read first page`() {
        val unread = MailMessage(id = 21, mailboxId = 7, subject = "Unread on page two")
        compose.setContent {
            var state by remember {
                mutableStateOf(
                    MailInboxUiState(
                        initializing = false,
                        connected = true,
                        authMode = MailAuthMode.API_KEY,
                        mailboxes = listOf(Mailbox(7, "reader@example.org")),
                        messages = (1L..20L).map { MailMessage(it, 7, isRead = true) },
                        nextOffset = 20,
                        unreadOnly = true,
                    ),
                )
            }
            PlazaTheme {
                MailInboxScreen(
                    state = state,
                    apiKey = rememberTextFieldState(),
                    onBack = {},
                    onConnect = {},
                    onDisconnect = {},
                    onConfirmDisconnect = {},
                    onDismissDisconnect = {},
                    onRefresh = {},
                    onSelectMailbox = {},
                    onLoadMore = { state = state.copy(messages = state.messages + unread, nextOffset = null) },
                    onOpenMail = {},
                    onOpenWebsite = {},
                )
            }
        }

        compose.onNodeWithText(unread.subject.orEmpty()).assertIsDisplayed()
    }

    @Test
    fun `tapping locked compose button in web session opens api key upgrade sheet`() {
        var composed = false
        compose.setContent {
            PlazaTheme {
                MailInboxScreen(
                    state = MailInboxUiState(
                        initializing = false,
                        connected = true,
                        authMode = MailAuthMode.WEB_SESSION,
                        mailboxes = listOf(Mailbox(7, "reader@example.org")),
                        messages = listOf(MailMessage(id = 1, mailboxId = 7, subject = "Verification code")),
                    ),
                    apiKey = rememberTextFieldState(),
                    onBack = {},
                    onConnect = {},
                    onDisconnect = {},
                    onConfirmDisconnect = {},
                    onDismissDisconnect = {},
                    onRefresh = {},
                    onSelectMailbox = {},
                    onLoadMore = {},
                    onOpenMail = {},
                    onOpenWebsite = {},
                    onCompose = { composed = true },
                )
            }
        }

        compose.onNodeWithText("写邮件（需 Key）", useUnmergedTree = true).performClick()

        assertFalse(composed)
        compose.onNodeWithText("改用 API Key").assertIsDisplayed()
        compose.onNodeWithText("mail:send").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `connection screen expands api key guide and opens developer page`() {
        var openedUrl = ""
        compose.setContent {
            PlazaTheme(oneHandMode = false) {
                MailInboxScreen(
                    state = MailInboxUiState(initializing = false, connected = false),
                    apiKey = rememberTextFieldState(),
                    onBack = {},
                    onConnect = {},
                    onDisconnect = {},
                    onConfirmDisconnect = {},
                    onDismissDisconnect = {},
                    onRefresh = {},
                    onSelectMailbox = {},
                    onLoadMore = {},
                    onOpenMail = {},
                    onOpenWebsite = { openedUrl = it },
                )
            }
        }

        compose.onNodeWithText("支持发件", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("使用 API Key 连接").performClick()
        compose.onNodeWithText("3 步获取并连接 API Key").assertIsDisplayed()
        compose.onNodeWithText("mail:send").assertIsDisplayed()
        compose.onNodeWithText("前往官网创建密钥").performClick()

        assertEquals(MAIL_DEVELOPER_URL, openedUrl)
    }
}
