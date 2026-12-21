package io.github.nodyssey

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import io.github.nodyssey.ui.sticker.CollectStickerNotices
import io.github.nodyssey.ui.sticker.LocalStickerNavigation
import io.github.nodyssey.ui.sticker.StickerAddTab
import io.github.nodyssey.ui.sticker.StickerNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StickerNavigationTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a covered manager cannot take the subscription result before sources resumes`() {
        val navigation = NavBackStack<NavKey>(StickerManageKey, StickerSourcesKey).stickerNavigation()
        val manager = PageOwner()
        val sources = PageOwner()
        val received = mutableListOf<StickerNotice>()
        compose.setContent {
            CompositionLocalProvider(LocalStickerNavigation provides navigation) {
                CompositionLocalProvider(LocalLifecycleOwner provides manager) {
                    CollectStickerNotices { error("Covered manager took the result") }
                }
                CompositionLocalProvider(LocalLifecycleOwner provides sources) {
                    CollectStickerNotices { received.add(it) }
                }
            }
        }

        val result = StickerNotice("subscribed")
        compose.runOnIdle { navigation.notices.post(result) }
        compose.runOnIdle {
            assertEquals(result, navigation.notices.notice.value)
            sources.lifecycle.currentState = Lifecycle.State.RESUMED
        }
        compose.runOnIdle {
            assertEquals(listOf(result), received)
            assertNull(navigation.notices.notice.value)
        }
    }

    @Test
    fun `reopening a subscription clears only the originating tab's pending add`() {
        val home = NavBackStack<NavKey>(PostListKey)
        val profile = NavBackStack<NavKey>(ProfileKey, StickerManageKey, StickerSourcesKey)
        val editor = home.stickerNavigation()
        val sources = profile.stickerNavigation()
        val pending = StickerNotice("added")
        editor.notices.post(pending)
        sources.notices.post(StickerNotice("subscribed"))

        sources.openAdd(StickerAddTab.GITHUB, "owner/repo")

        assertEquals(StickerAddKey(StickerAddTab.GITHUB, "owner/repo"), profile.removeLast())
        assertEquals(StickerSourcesKey, profile.last())
        assertNull(sources.notices.notice.value)
        assertTrue(editor.notices.take(pending))
        assertEquals(PostListKey, home.single())
    }

    private class PageOwner : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
    }
}
