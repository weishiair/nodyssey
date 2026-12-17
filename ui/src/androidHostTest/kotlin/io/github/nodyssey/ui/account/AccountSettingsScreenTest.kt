package io.github.nodyssey.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class AccountSettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `account rows open their own destination and sign out requires confirmation`() {
        val invoked = mutableListOf<String>()
        composeRule.setContent {
            PlazaTheme {
                AccountSettingsScreen(
                    state = AccountSettingsUiState(blockedCount = null),
                    onBack = { invoked.add("back") },
                    onOpenProfileFields = { invoked.add("profile") },
                    onOpenSecurity = { invoked.add("security") },
                    onOpenContact = { invoked.add("contact") },
                    onOpenBlockList = { invoked.add("blocked-users") },
                    onOpenPreferences = { invoked.add("preferences") },
                    onSignOut = { invoked.add("sign-out") },
                )
            }
        }

        composeRule.onNodeWithText("个人信息").performScrollTo().performClick()
        composeRule.onNodeWithText("安全").performScrollTo().performClick()
        composeRule.onNodeWithText("联系方式").performScrollTo().performClick()
        composeRule.onNodeWithText("屏蔽用户").performScrollTo().performClick()
        composeRule.onNodeWithText("偏好与首页版块").performScrollTo().performClick()
        composeRule.onNodeWithText("退出登录").performScrollTo().performClick()

        // Tapping the row opens the confirmation dialog instead of signing out immediately.
        composeRule.onNode(isDialog()).assertExists()
        assertEquals(listOf("profile", "security", "contact", "blocked-users", "preferences"), invoked)

        composeRule.onNode(hasText("取消") and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf("profile", "security", "contact", "blocked-users", "preferences"), invoked)

        composeRule.onNodeWithText("退出登录").performScrollTo().performClick()
        composeRule.onNode(hasText("退出登录") and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()

        assertEquals(listOf("profile", "security", "contact", "blocked-users", "preferences", "sign-out"), invoked)
    }

    @Test
    fun `sign out cannot reopen confirmation while signing out or already signed out`() {
        var state by mutableStateOf(AccountSettingsUiState(signingOut = true))
        var signOutCount = 0
        composeRule.setContent {
            PlazaTheme {
                AccountSettingsScreen(
                    state = state,
                    onBack = {},
                    onOpenProfileFields = {},
                    onOpenSecurity = {},
                    onOpenContact = {},
                    onOpenBlockList = {},
                    onOpenPreferences = {},
                    onSignOut = { signOutCount++ },
                )
            }
        }

        composeRule.onNodeWithText("退出登录").performScrollTo().performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(0, signOutCount)

        composeRule.runOnIdle { state = AccountSettingsUiState(signedOut = true) }
        composeRule.onNodeWithText("退出登录").performScrollTo().performClick()
        composeRule.onNode(isDialog()).assertDoesNotExist()
        assertEquals(0, signOutCount)
    }

    @Test
    fun `failed sign out offers retry and notifies dismissal`() {
        var state by mutableStateOf(AccountSettingsUiState(signOutFailed = true))
        var retryCount = 0
        var dismissedCount = 0
        composeRule.setContent {
            PlazaTheme {
                AccountSettingsScreen(
                    state = state,
                    onBack = {},
                    onOpenProfileFields = {},
                    onOpenSecurity = {},
                    onOpenContact = {},
                    onOpenBlockList = {},
                    onOpenPreferences = {},
                    onSignOut = { retryCount++ },
                    onSignOutFailureShown = {
                        dismissedCount++
                        state = state.copy(signOutFailed = false)
                    },
                )
            }
        }

        composeRule.onNodeWithText("重试").performClick()

        composeRule.runOnIdle {
            assertEquals(1, dismissedCount)
            assertEquals(1, retryCount)
        }
    }
}
