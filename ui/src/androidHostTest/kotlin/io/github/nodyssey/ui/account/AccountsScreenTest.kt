package io.github.nodyssey.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.nodyssey.data.session.AccountFailure
import io.github.nodyssey.data.session.AccountsState
import io.github.nodyssey.data.session.SavedAccount
import io.github.plaza.designsys.theme.PlazaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class AccountsScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `a switch can be retried if it is dropped or fails`() {
        var state by mutableStateOf(
            AccountsState(activeUid = 1, accounts = listOf(SavedAccount(1, "First", ""), SavedAccount(2, "Second", ""))),
        )
        val switches = mutableListOf<Long>()
        val removed = mutableListOf<Long>()
        rule.setContent {
            PlazaTheme {
                AccountsScreen(state, false, {}, {}, { switches.add(it) }, { removed.add(it) }, {}, {})
            }
        }
        val clickable = hasClickAction()
        rule.onNode(hasText("First") and clickable).assertDoesNotExist()
        rule.onNode(hasText("First") and hasAnyAncestor(clickable), useUnmergedTree = true).assertDoesNotExist()
        val target = rule.onNodeWithText("Second")
        target.performClick()
        rule.onNode(isDialog()).assertDoesNotExist()
        val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
        rule.onNode(progress, useUnmergedTree = true).assertDoesNotExist()
        target.performClick()
        rule.runOnIdle {
            assertEquals(listOf(2L, 2L), switches)
            assertTrue(removed.isEmpty())
            state = state.copy(switchingUid = 2)
        }
        rule.onNode(progress, useUnmergedTree = true).assertExists()
        target.performClick()
        rule.runOnIdle {
            assertEquals(listOf(2L, 2L), switches)
            state = state.copy(busy = true)
        }
        rule.runOnIdle { state = state.copy(busy = false, switchingUid = null, failure = AccountFailure.NETWORK) }
        rule.onNode(progress, useUnmergedTree = true).assertDoesNotExist()
        target.performClick()
        rule.runOnIdle {
            assertEquals(listOf(2L, 2L, 2L), switches)
            assertTrue(removed.isEmpty())
        }
    }

    @Test
    fun `removing the current account requires confirmation, cancel keeps it, and confirm submits once`() {
        val state =
            AccountsState(
                activeUid = 1,
                accounts = listOf(SavedAccount(1, "First", ""), SavedAccount(2, "Second", "")),
            )
        val removed = mutableListOf<Long>()
        val switches = mutableListOf<Long>()
        rule.setContent {
            PlazaTheme {
                AccountsScreen(state, false, {}, {}, { switches.add(it) }, { removed.add(it) }, {}, {})
            }
        }

        rule.onAllNodesWithContentDescription("移除账号")[0].performClick()
        rule.onNode(isDialog()).assertExists()
        rule.onNode(hasText("移除当前账号？") and hasAnyAncestor(isDialog())).assertExists()
        assertTrue(removed.isEmpty())

        rule.onNode(hasText("取消") and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(removed.isEmpty())

        rule.onAllNodesWithContentDescription("移除账号")[0].performClick()
        rule.onNode(hasText("移除账号") and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()

        assertEquals(listOf(1L), removed)
        assertTrue(switches.isEmpty())
    }

    @Test
    fun `removing a non-current account uses the non-current branch and cancel leaves it untouched`() {
        val state =
            AccountsState(
                activeUid = 1,
                accounts = listOf(SavedAccount(1, "First", ""), SavedAccount(2, "Second", "")),
            )
        val removed = mutableListOf<Long>()
        val switches = mutableListOf<Long>()
        rule.setContent {
            PlazaTheme {
                AccountsScreen(state, true, {}, {}, { switches.add(it) }, { removed.add(it) }, {}, {})
            }
        }

        rule.onAllNodesWithContentDescription("移除账号")[1].performClick()
        rule.onNode(isDialog()).assertExists()
        rule.onNode(hasText("移除当前账号？") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        assertTrue(removed.isEmpty())

        rule.onNode(hasText("取消") and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(removed.isEmpty())

        rule.onAllNodesWithContentDescription("移除账号")[1].performClick()
        rule.onNode(hasText("移除账号") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()

        assertEquals(listOf(2L), removed)
        assertTrue(switches.isEmpty())
    }

    @Test
    fun `switching accounts with offline downloads asks confirmation without triggering removal`() {
        val state =
            AccountsState(
                activeUid = 1,
                accounts = listOf(SavedAccount(1, "First", ""), SavedAccount(2, "Second", "")),
            )
        val switches = mutableListOf<Long>()
        val removed = mutableListOf<Long>()
        rule.setContent {
            PlazaTheme {
                AccountsScreen(state, true, {}, {}, { switches.add(it) }, { removed.add(it) }, {}, {})
            }
        }

        rule.onNodeWithText("Second").performClick()
        rule.onNode(isDialog()).assertExists()
        assertTrue(switches.isEmpty())
        assertTrue(removed.isEmpty())

        rule.onNode(hasText("取消") and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()
        assertTrue(switches.isEmpty())
        assertTrue(removed.isEmpty())

        rule.onNodeWithText("Second").performClick()
        rule.onNode(hasText("切换") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()
        rule.onNode(isDialog()).assertDoesNotExist()

        assertEquals(listOf(2L), switches)
        assertTrue(removed.isEmpty())
    }
}
