package io.github.nodyssey

import androidx.activity.ComponentDialog
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.kyant.backdrop.backdrops.LayerBackdrop
import io.github.nodyssey.data.settings.PadLayoutMode
import io.github.nodyssey.ui.common.THREAD_ORIGIN_FEED
import io.github.nodyssey.ui.common.sharedThreadAvatar
import io.github.nodyssey.ui.common.sharedThreadSurface
import io.github.nodyssey.ui.common.sharedThreadTitle
import io.github.nodyssey.ui.navigation.TopLevelDestination
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.rememberLiquidGlassBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class NavigationDisplayTest {
    @get:Rule
    val compose = createComposeRule()

    private val stack = mutableStateListOf<NavKey>(PostListKey)
    private val predictive = mutableStateOf(false)
    private val list = LazyListState()
    private val input = BackInput()
    private var threadBackdrop: LayerBackdrop? = null
    private val previewing = mutableStateOf(false)
    private var feedBackdrop: LayerBackdrop? = null
    private var detailClicks = 0
    private lateinit var sharedScope: SharedTransitionScope

    @OptIn(ExperimentalMaterial3Api::class)
    private fun show(
        entryFade: Boolean = false,
        shared: Boolean = false,
        initiallyPredictive: Boolean = false,
        settleEntrance: Boolean = true,
        conversation: Boolean = false,
        glass: Boolean = false,
        initialPage: NavKey = PostDetailKey(1L, preview = if (shared) ThreadPreview("Thread", "Author", origin = THREAD_ORIGIN_FEED) else null),
        detailProvider: ((NavKey) -> NavEntry<NavKey>)? = null,
    ) {
        predictive.value = initiallyPredictive
        val dispatcher = NavigationEventDispatcher().apply { addInput(input) }
        val owner = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = dispatcher
        }
        val provider = stackScopedEntryProvider(
            destination = TopLevelDestination.HOME,
            backStack = stack,
            predictiveBack = { predictive.value },
            provider = provide@{ key ->
                if (key != PostListKey && detailProvider != null) return@provide detailProvider(key)
                NavEntry(
                    key = key,
                    metadata = if (shared && key is PostDetailKey) {
                        stationaryPageEntrance()
                    } else if (entryFade && key is PostDetailKey) {
                        NavDisplay.popTransitionSpec { fadeIn() togetherWith fadeOut() }
                    } else {
                        emptyMap()
                    },
                ) {
                    if (key is PostDetailKey && glass) {
                        val backdrop = rememberLiquidGlassBackdrop()
                        DisposableEffect(backdrop) {
                            threadBackdrop = backdrop
                            onDispose { threadBackdrop = null }
                        }
                    }
                    if (conversation && key is PostDetailKey && stack.topPage() === key) {
                        ModalBottomSheet(onDismissRequest = { error("Back dismissed the conversation") }) {
                            Text("Conversation")
                        }
                    }
                    if (key is ImageViewerKey) {
                        Box(Modifier.fillMaxSize().clickable { error("Viewer intercepted the tap") })
                        return@NavEntry
                    }
                    if (key == PostListKey) {
                        LazyColumn(Modifier.fillMaxSize(), state = list) {
                            items(100) { index ->
                                Box(Modifier.fillMaxWidth().height(48.dp)) {
                                    Text(
                                        "Post $index",
                                        modifier = if (shared && index == 0) Modifier.sharedThreadTitle(1L, THREAD_ORIGIN_FEED) else Modifier,
                                    )
                                    if (shared && index == 0) {
                                        Box(Modifier.size(20.dp).sharedThreadAvatar(1L, THREAD_ORIGIN_FEED))
                                    }
                                }
                            }
                        }
                    } else {
                        // An outgoing page still in AnimatedContent intercepts the next drag.
                        Box(
                            Modifier
                                .fillMaxSize()
                                .then(if (shared) Modifier.sharedThreadSurface(1L, THREAD_ORIGIN_FEED) else Modifier)
                                .clickable { detailClicks++ },
                        ) {
                            Text("Thread", modifier = if (shared) Modifier.sharedThreadTitle(1L, THREAD_ORIGIN_FEED) else Modifier)
                            if (shared) Box(Modifier.size(40.dp).sharedThreadAvatar(1L, THREAD_ORIGIN_FEED))
                        }
                    }
                }
            },
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalNavigationEventDispatcherOwner provides owner,
                LocalPlazaLayers provides LocalPlazaLayers.current.copy(frostedGlass = glass),
            ) {
                MaterialTheme {
                    feedBackdrop = rememberFeedBackdrop(stack, previewing.value)
                    SharedTransitionLayout(Modifier.fillMaxSize().testTag("screen")) {
                        sharedScope = this
                        val entries = rememberStackEntries(
                            backStack = stack,
                            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                            entryProvider = provider,
                        )
                        NodysseyNavDisplay(
                            entries = entries,
                            predictiveBack = predictive.value,
                            eink = false,
                            onBack = { stack.removeLastOrNull() },
                            sharedTransitionScope = this.takeIf { shared },
                            onBackPreviewChange = { previewing.value = it },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        if (!settleEntrance) compose.mainClock.autoAdvance = false
        compose.runOnIdle { stack.add(initialPage) }
        if (settleEntrance) {
            compose.waitForIdle()
        } else {
            advanceSceneFrames()
        }
        compose.mainClock.autoAdvance = false
    }

    @Test
    fun `repeated back taps on an exiting thread preserve the feed and a reopened thread`() {
        lateinit var back: () -> Unit
        val provider = entryProvider<NavKey> {
            postDetailEntry(stack, { true }) { _, onBack ->
                back = onBack
                Box(Modifier.fillMaxSize().clickable(onClick = onBack))
            }
        }
        show(initiallyPredictive = true, detailProvider = provider)
        val exiting = back
        compose.onNodeWithTag("screen").performTouchInput { click() }
        advanceSceneFrames()
        compose.runOnIdle {
            exiting()
            assertEquals(listOf(PostListKey), stack.toList())
            stack.add(PostDetailKey(1))
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            exiting()
            assertEquals(listOf(PostListKey, PostDetailKey(1)), stack.toList())
            back()
            assertEquals(listOf(PostListKey), stack.toList())
            stack.add(PostDetailKey(1))
        }
        compose.runOnIdle {
            back()
            assertEquals(listOf(PostListKey), stack.toList())
        }
    }

    @Test
    fun `state restoration keeps the thread visit while reopening creates a fresh one`() {
        val restoration = StateRestorationTester(compose)
        val provider = stackScopedEntryProvider(
            destination = TopLevelDestination.HOME,
            backStack = stack,
            provider = { key -> NavEntry(key) {} },
        )
        stack.add(PostDetailKey(1))
        lateinit var visit: String
        restoration.setContent {
            visit = rememberStackEntries(stack, emptyList(), provider).last().contentKey as String
        }
        val original = compose.runOnIdle { visit }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(original, visit)
            stack.removeAt(1)
            stack.add(PostDetailKey(1))
        }
        compose.runOnIdle { assertTrue(original != visit) }
    }

    @Test
    fun `a stale sign in callback cannot dismiss another visit to the same singleton`() {
        checkSignInReopen { it() }
    }

    @Test
    fun `a system pop retires the sign in callback before the next visit`() {
        checkSignInReopen { input.commit() }
    }

    private fun checkSignInReopen(close: (EntryBack) -> Unit) {
        val callbacks = mutableMapOf<Int, EntryBack>()
        var nextVisit = 0
        val provider = { key: NavKey ->
            val visit = nextVisit++
            NavEntry(key) {
                val back = stack.rememberEntryBack(key)
                SideEffect { callbacks[visit] = back }
                DisposableEffect(visit) { onDispose { callbacks.remove(visit) } }
                Box(Modifier.fillMaxSize().clickable(onClick = back))
            }
        }
        show(initiallyPredictive = true, initialPage = SignInKey, detailProvider = provider)
        val exiting = compose.runOnIdle { callbacks.keys.single() }
        val original = compose.runOnIdle { callbacks.getValue(exiting) }
        compose.runOnIdle { close(original) }
        advanceSceneFrames()
        compose.runOnIdle {
            assertEquals(listOf(PostListKey), stack.toList())
            stack.add(SignInKey)
        }
        advanceSceneFrames()
        compose.runOnIdle {
            val reopened = callbacks.keys.single { it != exiting }
            val latest = callbacks.getValue(exiting)
            latest()
            assertEquals(listOf(PostListKey, SignInKey), stack.toList())
            assertSame(original, latest)
            callbacks.getValue(reopened)()
            assertEquals(listOf(PostListKey), stack.toList())
        }
    }

    @Test
    fun `closing a picture keeps the original conversation window and pops only the viewer`() {
        show(conversation = true)
        compose.mainClock.autoAdvance = true
        val sheet = compose.runOnIdle { ShadowDialog.getLatestDialog() }
        val thread = stack.last()
        repeat(2) {
            compose.runOnIdle { stack.add(ImageViewerKey(listOf("image"), overConversation = true)) }
            val viewer = compose.runOnIdle { ShadowDialog.getLatestDialog() as ComponentDialog }
            compose.runOnIdle {
                assertTrue(viewer !== sheet && viewer.isShowing && sheet.isShowing)
                // A second back before the next frame must not pop the thread underneath.
                repeat(2) { viewer.onBackPressedDispatcher.onBackPressed() }
            }
            compose.runOnIdle {
                assertEquals(listOf(PostListKey, thread), stack.toList())
                assertTrue(sheet.isShowing && !viewer.isShowing)
            }
        }
    }

    @Test
    fun `back in the same frame as closing a conversation picture leaves the thread intact`() {
        show(conversation = true)
        compose.mainClock.autoAdvance = true
        val thread = stack.last()
        compose.runOnIdle { stack.add(ImageViewerKey(listOf("image"), overConversation = true)) }
        compose.runOnIdle {
            val viewer = ShadowDialog.getLatestDialog() as ComponentDialog
            stack.popIfTop(stack.last())
            viewer.onBackPressedDispatcher.onBackPressed()
            assertEquals(listOf(PostListKey, thread), stack.toList())
        }
    }

    @Test
    fun `reopening a picture during exit gives the new viewer its own back action`() {
        show(conversation = true)
        val thread = stack.last()
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { stack.add(ImageViewerKey(listOf("image"), overConversation = true)) }
        val first = compose.runOnIdle { ShadowDialog.getLatestDialog() as ComponentDialog }
        compose.mainClock.autoAdvance = false
        compose.runOnIdle { first.onBackPressedDispatcher.onBackPressed() }
        advanceSceneFrames()
        compose.runOnIdle {
            assertTrue(first.isShowing)
            assertEquals(thread, stack.last())
            stack.add(ImageViewerKey(listOf("image"), overConversation = true))
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            val reopened = ShadowDialog.getLatestDialog() as ComponentDialog
            assertTrue(reopened.isShowing)
            reopened.onBackPressedDispatcher.onBackPressed()
            assertEquals(listOf(PostListKey, thread), stack.toList())
        }
    }

    @Test
    fun `closing a regular picture without predictive back releases input to the thread`() {
        show()
        compose.mainClock.autoAdvance = true
        val viewer = ImageViewerKey(listOf("image"))
        compose.runOnIdle { stack.add(viewer) }
        compose.runOnIdle {
            stack.popIfTop(viewer)
            input.completeGesture()
        }
        compose.waitForIdle()
        compose.onNodeWithTag("screen").performTouchInput { click() }
        compose.runOnIdle {
            assertTrue(stack.last() is PostDetailKey)
            assertEquals(1, detailClicks)
        }
    }

    private fun assertImmediateScroll() {
        // Leave animation time frozen: waiting for idle with an advancing clock hides this bug.
        Snapshot.sendApplyNotifications()
        // NavDisplay commits the new scene and its lifecycle over several composition frames.
        // Four frames still leave the old slide/fade running, rather than waiting it away.
        advanceSceneFrames()
        compose.onNodeWithTag("screen").performTouchInput {
            swipe(Offset(width / 2f, height * 0.8f), Offset(width / 2f, height * 0.2f), durationMillis = 200)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle {
            assertTrue(
                "The first drag after returning must scroll the list without waiting for the old page's animation",
                list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0,
            )
        }
    }

    private fun advanceSceneFrames() {
        repeat(4) {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
        }
    }

    @Test
    fun `disabled predictive back lets the first drag scroll after gesture completion`() {
        show()
        compose.runOnIdle { input.completeGesture() }
        assertImmediateScroll()
    }

    @Test
    fun `entry fade cannot keep blocking input after a non gesture pop`() {
        show(entryFade = true)
        compose.runOnIdle { stack.removeLastOrNull() }
        assertImmediateScroll()
    }

    @Test
    fun `turning previews off also releases shared element input without rebuilding the entry`() {
        show(entryFade = true, shared = true, initiallyPredictive = true)
        compose.runOnIdle { predictive.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { input.completeGesture() }
        assertImmediateScroll()
    }

    @Test
    fun `shared elements do not delay the first drag after a pop with previews disabled`() {
        show(entryFade = true, shared = true)
        compose.runOnIdle { stack.removeLastOrNull() }
        assertImmediateScroll()
    }

    @Test
    fun `a quick back interrupts shared entrance without blocking the returned list`() {
        show(entryFade = true, shared = true, settleEntrance = false)
        compose.runOnIdle {
            // Exercise a running shared animation, rather than accidentally waiting the bug away.
            assertTrue(sharedScope.isTransitionActive)
            input.completeGesture()
            assertEquals(listOf(PostListKey), stack.toList())
        }
        assertImmediateScroll()
    }

    @Test
    fun `back preview and cancellation keep the same thread glass layer`() {
        show(shared = true, initiallyPredictive = true, glass = true)
        val threadLayer = compose.runOnIdle { checkNotNull(threadBackdrop).graphicsLayer }
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        advanceSceneFrames()
        val layer = compose.runOnIdle {
            assertSame(threadLayer, checkNotNull(threadBackdrop).graphicsLayer)
            val layer = checkNotNull(feedBackdrop).graphicsLayer
            input.cancel()
            layer
        }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            assertNull(feedBackdrop)
            assertTrue(layer.isReleased)
            assertSame(threadLayer, checkNotNull(threadBackdrop).graphicsLayer)
        }
    }

    @Test
    fun `leaving home releases the pager layer and previewing search does not reacquire it`() {
        val activeStack = mutableStateOf(listOf<NavKey>(PostListKey))
        compose.setContent {
            CompositionLocalProvider(LocalPlazaLayers provides LocalPlazaLayers.current.copy(frostedGlass = true)) {
                feedBackdrop = rememberFeedBackdrop(activeStack.value, previewing.value)
            }
        }
        val layer = compose.runOnIdle { checkNotNull(feedBackdrop).graphicsLayer }
        compose.runOnIdle { activeStack.value = listOf(NotificationsKey) }
        compose.runOnIdle {
            assertTrue(layer.isReleased)
            assertNull(feedBackdrop)
            activeStack.value = listOf(PostListKey, SearchKey(), PostDetailKey(1L))
            previewing.value = true
        }
        compose.runOnIdle { assertNull(feedBackdrop) }
    }

    @Test
    fun `committing a back preview keeps the same pager graphics layer`() {
        show(shared = true, initiallyPredictive = true, glass = true)
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        advanceSceneFrames()
        val layer = compose.runOnIdle { checkNotNull(feedBackdrop).graphicsLayer }
        compose.runOnIdle { input.commit() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            assertEquals(listOf(PostListKey), stack.toList())
            assertSame(layer, checkNotNull(feedBackdrop).graphicsLayer)
        }
    }

    @Test
    fun `cancelling shared predictive back keeps the thread and a second gesture pops once`() {
        show(entryFade = true, shared = true, initiallyPredictive = true)
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_RIGHT) }
        advanceSceneFrames()
        compose.runOnIdle { input.cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(2, stack.size)
            input.completeGesture()
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(PostListKey), stack.toList()) }
        compose.mainClock.autoAdvance = false
        assertImmediateScroll()
    }

    @Test
    fun `cancelling back during shared entrance leaves the thread interactive`() {
        show(shared = true, initiallyPredictive = true, settleEntrance = false)
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        advanceSceneFrames()
        compose.runOnIdle { input.cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("screen").performTouchInput {
            click(Offset(width * 0.9f, height * 0.7f))
        }
        compose.runOnIdle {
            assertEquals(2, stack.size)
            assertEquals("The restored thread must receive the first tap after cancellation", 1, detailClicks)
        }
    }

    @Test
    fun `a completed shared return releases input to the original list`() {
        show(shared = true, initiallyPredictive = true)
        compose.runOnIdle { input.completeGesture() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(listOf(PostListKey), stack.toList()) }
        compose.mainClock.autoAdvance = false
        assertImmediateScroll()
    }

    @Test
    fun `losing the source row during a cancelled return leaves the thread interactive`() {
        show(shared = true, initiallyPredictive = true)
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        advanceSceneFrames()
        compose.runOnIdle { list.requestScrollToItem(20) }
        advanceSceneFrames()
        compose.runOnIdle { input.cancel() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.onNodeWithTag("screen").performTouchInput {
            click(Offset(width * 0.9f, height * 0.7f))
        }
        compose.runOnIdle {
            assertEquals(2, stack.size)
            assertEquals("Cancelling after the row disappears must restore the thread's input", 1, detailClicks)
        }
    }

    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Test
    fun `hinged single-page mode avoids the hinge and suppresses back preview when predictive back is off`() {
        val hinge = Rect(left = 180f, top = 0f, right = 200f, bottom = 1000f)
        val directive = resolvePaneDirective(
            base = PaneScaffoldDirective.Default.copy(maxHorizontalPartitions = 2, excludedBounds = listOf(hinge)),
            isLandscape = true,
            layoutMode = PadLayoutMode.SINGLE,
        )
        val dispatcher = NavigationEventDispatcher().apply { addInput(input) }
        val owner = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = dispatcher
        }
        var threadBounds = Rect.Zero
        predictive.value = false
        val provider = stackScopedEntryProvider(
            destination = TopLevelDestination.HOME,
            backStack = stack,
            predictiveBack = { predictive.value },
            provider = { key ->
                NavEntry(key = key) {
                    if (key == PostListKey) {
                        Box(Modifier.fillMaxSize()) { Text("Home Feed") }
                    } else {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { threadBounds = it.boundsInWindow() },
                        ) {
                            Text("Thread ${(key as PostDetailKey).postId}")
                        }
                    }
                }
            },
        )
        compose.setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                MaterialTheme {
                    val strategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)
                    SinglePaneHingeAvoidance(
                        excludedBounds = directive.excludedBounds,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val entries = rememberStackEntries(
                            backStack = stack,
                            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                            entryProvider = provider,
                        )
                        NodysseyNavDisplay(
                            entries = entries,
                            predictiveBack = predictive.value,
                            eink = false,
                            sceneStrategies = listOf(strategy),
                            onBack = { stack.removeLastOrNull() },
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { stack.add(PostDetailKey(1L)) }
        compose.waitForIdle()

        // The single-pane thread stays strictly to the left of the physical hinge [180..200].
        assertTrue("Expected non-empty thread bounds, got $threadBounds", threadBounds.width > 0f)
        assertTrue("Thread bounds $threadBounds must stay clear of hinge $hinge", threadBounds.right <= hinge.left)
        val restingBounds = threadBounds

        // With predictive back disabled, swiping from the edge must not preview the previous screen or move the thread.
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        compose.waitForIdle()
        compose.onNodeWithText("Home Feed").assertDoesNotExist()
        compose.onNodeWithText("Thread 1").assertIsDisplayed()
        assertEquals(restingBounds, threadBounds)
        assertEquals(listOf<NavKey>(PostListKey, PostDetailKey(1L)), stack.toList())

        // Cancelling the swipe keeps the thread; completing pops cleanly back to the list.
        compose.runOnIdle { input.cancel() }
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(PostListKey, PostDetailKey(1L)), stack.toList())

        // Enabling predictive back reveals the previous screen mid-swipe while still staying clear of the hinge.
        compose.runOnIdle { predictive.value = true }
        compose.waitForIdle()
        compose.runOnIdle { input.startAndProgress(NavigationEvent.EDGE_LEFT) }
        compose.waitForIdle()
        compose.onNodeWithText("Home Feed").assertIsDisplayed()
        compose.runOnIdle { input.cancel() }
        compose.waitForIdle()

        // Nested detail pops one entry at a time on completion.
        compose.runOnIdle {
            predictive.value = false
            stack.add(PostDetailKey(2L))
        }
        compose.waitForIdle()
        compose.runOnIdle { input.completeGesture() }
        compose.waitForIdle()
        assertEquals(listOf<NavKey>(PostListKey, PostDetailKey(1L)), stack.toList())
    }

    private class BackInput : NavigationEventInput() {
        fun completeGesture() {
            startAndProgress(NavigationEvent.EDGE_LEFT)
            commit()
        }

        fun commit() = dispatchOnBackCompleted()

        fun startAndProgress(edge: Int) {
            dispatchOnBackStarted(NavigationEvent(progress = 0f, swipeEdge = edge))
            dispatchOnBackProgressed(NavigationEvent(progress = 0.6f, swipeEdge = edge))
        }

        fun cancel() = dispatchOnBackCancelled()
    }
}
