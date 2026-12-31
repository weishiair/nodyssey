package io.github.nodyssey.ui.viewer

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import coil3.ColorImage
import coil3.EventListener
import coil3.Image
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.decode.DataSource
import coil3.getExtra
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.github.panpf.zoomimage.CoilZoomState
import io.github.nodyssey.data.inMemoryDatabase
import io.github.nodyssey.data.testSettingsRepository
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.viewer_zoom_hint
import io.github.nodyssey.ui.sticker.FakeStickerHttp
import io.github.nodyssey.ui.sticker.ImageActionRequest
import io.github.nodyssey.ui.sticker.ImageActionsSheet
import io.github.nodyssey.ui.sticker.ImageActionsState
import io.github.nodyssey.ui.sticker.LocalStickerLibrary
import io.github.nodyssey.ui.sticker.testStickerLibrary
import io.github.plaza.designsys.image.AnimatedSvgImage
import io.github.plaza.designsys.image.ImageNetworkPolicyInterceptor
import io.github.plaza.designsys.image.PreferDiskCache
import io.github.plaza.designsys.image.StoredImageInterceptor
import io.github.plaza.designsys.theme.PlazaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.jetbrains.compose.resources.getString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(DelicateCoilApi::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageViewerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var zoomState: CoilZoomState
    private var dismissed = false

    @After
    fun resetImageLoader() {
        SingletonImageLoader.reset()
    }

    @Test
    fun `viewer reuses the inline preview and prefers disk only until retry`() {
        val url = "https://example.test/photo.png"
        val requests = mutableListOf<ImageRequest>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>())
                .components {
                    add(
                        Interceptor { chain ->
                            requests += chain.request
                            ErrorResult(null, chain.request, IOException("offline"))
                        },
                    )
                }
                .build(),
        )
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(urls = listOf(url), initialIndex = 0, onClose = {})
            }
        }
        waitForImageState("initial request") { requests.isNotEmpty() }
        assertEquals(MemoryCache.Key(url), requests.single().placeholderMemoryCacheKey)
        assertTrue(requests.single().getExtra(PreferDiskCache))

        composeRule.onNodeWithText("重试").performClick()
        waitForImageState("retried request") { requests.size >= 2 }
        assertFalse(requests.last().getExtra(PreferDiskCache))
    }

    @Test
    fun `a long screenshot loads original detail and can scroll without closing`() {
        setContent(imageHeight = 8_000)
        waitForImageState("original image for subsampling") {
            zoomState.subsampling.ready
        }

        composeRule.runOnIdle {
            assertEquals(8_000, zoomState.subsampling.imageInfo?.height)
            assertTrue(zoomState.zoomable.contentSize.height < 8_000)
            assertEquals(0, zoomState.zoomable.sourceVisibleRect.top)
        }
        composeRule.onRoot().performTouchInput { swipeUp(durationMillis = 500) }
        composeRule.runOnIdle {
            assertFalse(dismissed)
            assertTrue(zoomState.zoomable.sourceVisibleRect.top > 0)
        }
        composeRule.onRoot().performTouchInput {
            pinch(
                start0 = center - Offset(width * 0.12f, 0f),
                end0 = center - Offset(width * 0.43f, 0f),
                start1 = center + Offset(width * 0.12f, 0f),
                end1 = center + Offset(width * 0.43f, 0f),
            )
        }
        waitForImageState("a tile decoded at original resolution") {
            zoomState.subsampling.foregroundTiles.any { it.sampleSize == 1 && it.tileImage != null }
        }
    }

    @Test
    fun `long SVG previews preserve detail within the pixel budget and bound extreme ratios`() {
        val report = svgPagingSize(800, 4000)
        assertEquals(800, report.width)
        assertEquals(4000, report.height)
        val longer = svgPagingSize(800, 8000)
        assertTrue(longer.width > 500)
        assertTrue(longer.width * longer.height <= 3_200_000)
        val thin = svgPagingSize(1, Int.MAX_VALUE)
        assertEquals(1, thin.width)
        assertTrue(thin.height in 1..8192)
    }

    @Test
    fun `dragging past halfway and back pauses and resumes the same SVG player`() {
        val urls = listOf("https://example.test/a.svg", "https://example.test/b.svg")
        val started = mutableListOf<String>()
        val released = mutableListOf<String>()
        val pausedByUrl = mutableMapOf<String, Boolean>()
        val saved = mutableListOf<String>()
        val images = urls.associateWith { url ->
            object : AnimatedSvgImage, Image by ColorImage(width = 640, height = 360) {
                @Composable
                override fun Playback(modifier: Modifier, onReady: () -> Unit, onFailed: () -> Unit, paused: Boolean) {
                    SideEffect { pausedByUrl[url] = paused }
                    DisposableEffect(Unit) {
                        started += url
                        onReady()
                        onDispose { released += url }
                    }
                }
            }
        }
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>())
                .components {
                    add(
                        Interceptor { chain ->
                            SuccessResult(images.getValue(chain.request.data.toString()), chain.request, DataSource.MEMORY)
                        },
                    )
                }
                .build(),
        )
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(urls = urls, initialIndex = 0, onClose = {}, onSave = { saved += it })
            }
        }
        waitForImageState("first player started") { started.isNotEmpty() }
        composeRule.onRoot().performTouchInput {
            down(Offset(width * 0.9f, center.y))
            moveBy(Offset(-width * 0.1f, 0f), delayMillis = 50)
            moveBy(Offset(-width * 0.65f, 0f), delayMillis = 200)
        }
        composeRule.onNodeWithContentDescription("保存").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(urls[1], saved.single())
        assertEquals(true, pausedByUrl[urls[0]])
        assertEquals(listOf(urls[0]), started)
        assertTrue(released.isEmpty())
        composeRule.onRoot().performTouchInput {
            moveBy(Offset(width * 0.75f, 0f), delayMillis = 200)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(false, pausedByUrl[urls[0]])
        assertEquals(listOf(urls[0]), started)
        assertTrue(released.isEmpty())
        composeRule.onRoot().performTouchInput {
            swipe(Offset(width * 0.9f, center.y), Offset(width * 0.1f, center.y))
        }
        waitForImageState("next player started") { started.contains(urls[1]) }
        composeRule.waitForIdle()
        assertEquals(urls, started)
        assertEquals(listOf(urls[0]), released)
        assertEquals(false, pausedByUrl[urls[1]])
    }

    @Test
    fun `a zoomed image pans from the right screen edge before paging forward`() {
        assertZoomedPaging(towardNext = true)
    }

    @Test
    fun `a zoomed image pans from the left screen edge before paging back`() {
        assertZoomedPaging(towardNext = false)
    }

    private fun assertZoomedPaging(towardNext: Boolean) {
        val urls = List(3) { "https://example.test/$it.jpg" }
        val saved = mutableListOf<String>()
        val loaded = CompletableDeferred<Unit>()
        installTestImageLoader(
            imageHeight = 640,
            listener = object : EventListener() {
                override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                    if (result.memoryCacheKey == MemoryCache.Key(urls[1])) loaded.complete(Unit)
                }
            },
        )
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(urls = urls, initialIndex = 1, onClose = {}, onSave = { saved += it })
            }
        }
        waitForImageState("middle image delivered") { loaded.isCompleted }
        composeRule.waitForIdle()
        composeRule.onRoot().performTouchInput {
            pinch(
                start0 = center - Offset(width * 0.2f, 0f),
                end0 = center - Offset(width * 0.4f, 0f),
                start1 = center + Offset(width * 0.2f, 0f),
                end1 = center + Offset(width * 0.4f, 0f),
            )
        }
        val zoomHint = runBlocking { getString(Res.string.viewer_zoom_hint) }
        waitForImageState("pinch zoom applied") {
            composeRule.onAllNodesWithText(zoomHint).fetchSemanticsNodes().isNotEmpty()
        }

        fun swipeAndCheck(left: Boolean, expectedPage: Int, fromScreenEdge: Boolean = false) {
            composeRule.onRoot().performTouchInput {
                val inset = if (fromScreenEdge) 2f else width * 0.1f
                val startX = if (left) width - inset else inset
                swipe(Offset(startX, center.y), Offset(width - startX, center.y))
            }
            composeRule.onNodeWithContentDescription("保存").performClick()
            assertEquals(urls[expectedPage], saved.single())
            saved.clear()
        }

        swipeAndCheck(left = towardNext, expectedPage = 1, fromScreenEdge = true)
        swipeAndCheck(left = !towardNext, expectedPage = 1)
        swipeAndCheck(left = towardNext, expectedPage = 1)
        swipeAndCheck(left = towardNext, expectedPage = if (towardNext) 2 else 0)
    }

    @Test
    fun `a vertical swipe still closes a whole image`() {
        setContent(imageHeight = 640)
        waitForImageState("whole image decoded") { zoomState.zoomable.contentSize.height > 0 }

        composeRule.onRoot().performTouchInput { swipeDown(durationMillis = 500) }
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun `long pressing the image opens the action sheet and saves the current url`() {
        val url = "https://example.test/photo.jpg"
        val saved = mutableListOf<String>()
        installTestImageLoader(imageHeight = 640)
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    onSave = { saved += it },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onRoot().performTouchInput { longClick(center) }
        composeRule.waitUntil("action sheet save row", timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            runCatching { composeRule.onNodeWithText("保存到相册").assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithText("保存到相册").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(url), saved)
        composeRule.onNodeWithText("保存到相册").assertDoesNotExist()
    }

    @Test
    fun `save notice shows transiently without replacing the bottom hint and auto-dismisses`() {
        val url = "https://example.test/photo.jpg"
        val queue = SaveEventQueue()
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    saveEvents = queue.events,
                    onSaveEventShown = queue::consumeThrough,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        queue.emit(SaveOutcome.SAVED)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已保存到相册").assertIsDisplayed()
        composeRule.onNodeWithText("双击放大 · 长按更多 · 下拉关闭").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(SAVED_NOTICE_DURATION_MS + 500)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已保存到相册").assertDoesNotExist()
        composeRule.onNodeWithText("双击放大 · 长按更多 · 下拉关闭").assertIsDisplayed()
    }

    @Test
    fun `a newer save outcome replaces the currently shown notice immediately`() {
        val url = "https://example.test/photo.jpg"
        val queue = SaveEventQueue()
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    saveEvents = queue.events,
                    onSaveEventShown = queue::consumeThrough,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        queue.emit(SaveOutcome.SAVED)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已保存到相册").assertIsDisplayed()

        queue.emit(SaveOutcome.FAILED)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("已保存到相册").assertDoesNotExist()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()
    }

    @Test
    fun `top bar save button is disabled while the current image is saving`() {
        val url = "https://example.test/photo.jpg"
        var saveClicks = 0
        installTestImageLoader(imageHeight = 640)
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    savingUrls = setOf(url),
                    onSave = { saveClicks++ },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("保存").assertIsNotEnabled()
        assertEquals(0, saveClicks)
    }

    @Test
    fun `action sheet defers sharing until the sheet leaves composition`() {
        val url = "https://example.test/photo.jpg"
        installTestImageLoader(imageHeight = 640)
        var sheetInComposition = false
        var sheetActiveWhenShared: Boolean? = null
        val shared = mutableListOf<String>()

        composeRule.setContent {
            PlazaTheme {
                val actions = remember {
                    ImageActionsState().apply {
                        open(ImageActionRequest(url = url, author = null, floor = null))
                    }
                }
                if (actions.request != null) {
                    DisposableEffect(Unit) {
                        sheetInComposition = true
                        onDispose { sheetInComposition = false }
                    }
                }
                ImageActionsSheet(
                    state = actions,
                    snackbarHostState = remember { SnackbarHostState() },
                    onShare = {
                        sheetActiveWhenShared = sheetInComposition
                        shared += it
                    },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("分享").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(url), shared)
        assertEquals(false, sheetActiveWhenShared)
    }

    @Test
    fun `action sheet preview respects the wifi-only deferral policy`() {
        val url = "https://example.test/deferred.jpg"
        val context = ApplicationProvider.getApplicationContext<Context>()
        val networkReads = mutableListOf<Boolean>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context)
                .diskCache(null)
                .components {
                    add(
                        ImageNetworkPolicyInterceptor(
                            imagesOnWifiOnly = flowOf(true),
                            hasUnmeteredNetwork = { false },
                        ),
                    )
                    add(
                        Interceptor { chain ->
                            networkReads += chain.request.networkCachePolicy.readEnabled
                            ErrorResult(null, chain.request, IOException("blocked in test"))
                        },
                    )
                }
                .build(),
        )

        composeRule.setContent {
            PlazaTheme {
                val actions = remember {
                    ImageActionsState().apply {
                        open(ImageActionRequest(url = url, author = null, floor = null))
                    }
                }
                ImageActionsSheet(
                    state = actions,
                    snackbarHostState = remember { SnackbarHostState() },
                )
            }
        }
        composeRule.waitUntil("preview request intercepted", timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            networkReads.isNotEmpty()
        }

        assertTrue(networkReads.all { !it })
    }

    @Test
    fun `save completion queues behind an active sticker undo snackbar without dismissing undo`() {
        val url = "https://example.test/sticker.png"
        val dispatcher = UnconfinedTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val database = inMemoryDatabase(dispatcher)
        val library = testStickerLibrary(database, testSettingsRepository(scope), FakeStickerHttp(), scope)
        val queue = SaveEventQueue()
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                PlazaTheme {
                    CompositionLocalProvider(LocalStickerLibrary provides library) {
                        ImageViewerScreen(
                            urls = listOf(url),
                            initialIndex = 0,
                            onClose = {},
                            saveEvents = queue.events,
                            onSaveEventShown = queue::consumeThrough,
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()

            composeRule.onNodeWithContentDescription("更多").performClick()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()

            composeRule.onNodeWithText("添加到我的表情").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("撤销").assertIsDisplayed()

            queue.emit(SaveOutcome.SAVED)
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()

            composeRule.onNodeWithText("撤销").assertIsDisplayed()
            composeRule.onNodeWithText("已保存到相册").assertDoesNotExist()

            composeRule.onNodeWithText("撤销").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()

            assertTrue(runBlocking { library.mine.first().isEmpty() })
            composeRule.onNodeWithText("已保存到相册").assertIsDisplayed()
        } finally {
            scope.cancel()
            database.close()
        }
    }

    @Test
    fun `top bar more button and image long-click semantics both open the action sheet`() {
        val url = "https://example.test/photo.jpg"
        installTestImageLoader(imageHeight = 640)
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存到相册").assertIsDisplayed()
        composeRule.onNodeWithText("保存到相册").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存到相册").assertDoesNotExist()

        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))
            .performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存到相册").assertIsDisplayed()
    }

    @Test
    fun `save failure arriving while the action sheet is open appears after the sheet closes`() {
        val url = "https://example.test/photo.jpg"
        val queue = SaveEventQueue()
        installTestImageLoader(imageHeight = 640)
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    onOpenBrowser = {},
                    saveEvents = queue.events,
                    onSaveEventShown = queue::consumeThrough,
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存到相册").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        queue.emit(SaveOutcome.FAILED)
        composeRule.mainClock.advanceTimeBy(ERROR_NOTICE_DURATION_MS + 1_000L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()

        composeRule.onNodeWithText("在浏览器打开").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(ERROR_NOTICE_DURATION_MS + 500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()
    }

    @Test
    fun `an already visible save failure notice does not expire while covered by the action sheet`() {
        val url = "https://example.test/photo.jpg"
        val queue = SaveEventQueue()
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PlazaTheme {
                ImageViewerScreen(
                    urls = listOf(url),
                    initialIndex = 0,
                    onClose = {},
                    onOpenBrowser = {},
                    saveEvents = queue.events,
                    onSaveEventShown = queue::consumeThrough,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        queue.emit(SaveOutcome.FAILED)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.mainClock.advanceTimeBy(ERROR_NOTICE_DURATION_MS + 1_000L)
        composeRule.waitForIdle()

        composeRule.onNodeWithText("在浏览器打开").performClick()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()

        composeRule.mainClock.advanceTimeBy(ERROR_NOTICE_DURATION_MS + 500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()
    }

    @Test
    fun `unshown save outcome waiting behind the action sheet survives viewer recreation without replaying once shown`() {
        val url = "https://example.test/photo.jpg"
        val saveGate = CompletableDeferred<SaveOutcome>()
        val viewModel = ImageViewerViewModel(
            saver = object : ImageGallerySaver {
                override suspend fun save(url: String): SaveOutcome = saveGate.await()
            },
        )
        var recreationKey by mutableIntStateOf(0)
        installTestImageLoader(imageHeight = 640)
        composeRule.setContent {
            PlazaTheme {
                val savingUrls by viewModel.savingUrls.collectAsState()
                val saveEvents by viewModel.saveEvents.collectAsState()
                key(recreationKey) {
                    ImageViewerScreen(
                        urls = listOf(url),
                        initialIndex = 0,
                        onClose = {},
                        savingUrls = savingUrls,
                        saveEvents = saveEvents,
                        onSaveEventShown = viewModel::consumeSaveEvent,
                        onSave = viewModel::save,
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Start a save, open the action sheet, and let the write fail while covered.
        viewModel.save(url)
        composeRule.onNodeWithContentDescription("更多").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存到相册").assertIsDisplayed()

        saveGate.complete(SaveOutcome.FAILED)
        composeRule.waitUntil("save failure recorded in ViewModel", timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            viewModel.saveEvents.value.size == 1
        }
        composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()

        // Recreate the viewer while the outcome is still unshown: it must appear in the new viewer.
        composeRule.mainClock.autoAdvance = false
        recreationKey++
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()
        assertTrue(viewModel.saveEvents.value.isEmpty())

        // Once presented, another recreation must not replay the already-shown notice.
        recreationKey++
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()
    }

    @Test
    fun `unshown save outcome waiting behind sticker undo survives viewer recreation without replaying once shown`() {
        val url = "https://example.test/sticker.png"
        val dispatcher = UnconfinedTestDispatcher()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val database = inMemoryDatabase(dispatcher)
        val library = testStickerLibrary(database, testSettingsRepository(scope), FakeStickerHttp(), scope)
        val saveGate = CompletableDeferred<SaveOutcome>()
        val viewModel = ImageViewerViewModel(
            saver = object : ImageGallerySaver {
                override suspend fun save(url: String): SaveOutcome = saveGate.await()
            },
        )
        var recreationKey by mutableIntStateOf(0)
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                PlazaTheme {
                    CompositionLocalProvider(LocalStickerLibrary provides library) {
                        val savingUrls by viewModel.savingUrls.collectAsState()
                        val saveEvents by viewModel.saveEvents.collectAsState()
                        key(recreationKey) {
                            ImageViewerScreen(
                                urls = listOf(url),
                                initialIndex = 0,
                                onClose = {},
                                savingUrls = savingUrls,
                                saveEvents = saveEvents,
                                onSaveEventShown = viewModel::consumeSaveEvent,
                                onSave = viewModel::save,
                            )
                        }
                    }
                }
            }
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()

            // Trigger a sticker add so its undo snackbar occupies the host, then let a save fail.
            viewModel.save(url)
            composeRule.onNodeWithContentDescription("更多").performClick()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("添加到我的表情").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("撤销").assertIsDisplayed()

            saveGate.complete(SaveOutcome.FAILED)
            composeRule.waitUntil("save failure recorded in ViewModel", timeoutMillis = 5_000) {
                ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
                viewModel.saveEvents.value.size == 1
            }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("撤销").assertIsDisplayed()
            composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()
            assertEquals(1, viewModel.saveEvents.value.size)

            // Recreate while waiting behind undo: the new viewer must still show the failure.
            recreationKey++
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()
            assertTrue(viewModel.saveEvents.value.isEmpty())

            // Once presented, another recreation must not replay it.
            recreationKey++
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()
            composeRule.onNodeWithText("保存失败，稍后再试").assertDoesNotExist()
        } finally {
            scope.cancel()
            database.close()
        }
    }

    @Test
    fun `older concurrent save success waits behind a newer failure and still displays afterwards`() {
        val olderUrl = "https://example.test/older.jpg"
        val newerUrl = "https://example.test/newer.jpg"
        val gates = mutableMapOf(
            olderUrl to CompletableDeferred<SaveOutcome>(),
            newerUrl to CompletableDeferred<SaveOutcome>(),
        )
        val viewModel = ImageViewerViewModel(
            saver = object : ImageGallerySaver {
                override suspend fun save(url: String): SaveOutcome = gates.getValue(url).await()
            },
        )
        installTestImageLoader(imageHeight = 640)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            PlazaTheme {
                val savingUrls by viewModel.savingUrls.collectAsState()
                val saveEvents by viewModel.saveEvents.collectAsState()
                ImageViewerScreen(
                    urls = listOf(olderUrl, newerUrl),
                    initialIndex = 0,
                    onClose = {},
                    savingUrls = savingUrls,
                    saveEvents = saveEvents,
                    onSaveEventShown = viewModel::consumeSaveEvent,
                    onSave = viewModel::save,
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()

        viewModel.save(olderUrl)
        viewModel.save(newerUrl)
        gates.getValue(newerUrl).complete(SaveOutcome.FAILED)
        composeRule.waitUntil("newer failure consumed onto screen", timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            composeRule.mainClock.advanceTimeBy(200)
            runCatching { composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed() }.isSuccess
        }

        // Older write succeeds while the newer failure is still on screen: it must wait, not overwrite.
        gates.getValue(olderUrl).complete(SaveOutcome.SAVED)
        composeRule.waitUntil("older success queued", timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            viewModel.saveEvents.value.size == 1
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("保存失败，稍后再试").assertIsDisplayed()
        composeRule.onNodeWithText("已保存到相册").assertDoesNotExist()

        // Once the failure notice finishes its duration, the older picture's success appears next.
        composeRule.mainClock.advanceTimeBy(ERROR_NOTICE_DURATION_MS + 500L)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已保存到相册").assertIsDisplayed()
        assertTrue(viewModel.saveEvents.value.isEmpty())

        composeRule.mainClock.advanceTimeBy(SAVED_NOTICE_DURATION_MS + 500L)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("已保存到相册").assertDoesNotExist()
    }

    private class SaveEventQueue {
        private var nextId = 0L
        var events by mutableStateOf<List<ImageSaveEvent>>(emptyList())
            private set

        fun emit(outcome: SaveOutcome) {
            val id = ++nextId
            events = events + ImageSaveEvent(id = id, outcome = outcome, requestSequence = id)
        }

        fun consumeThrough(id: Long) {
            events = events.filterNot { it.id == id }
        }
    }

    private fun waitForImageState(description: String, condition: () -> Boolean) {
        composeRule.waitUntil(description, timeoutMillis = 10_000) {
            // Coil and ZoomImage post results and delayed work to the Android main looper.
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            condition()
        }
    }

    private fun installTestImageLoader(imageHeight: Int, listener: EventListener = EventListener.NONE) {
        val bytes = ByteArrayOutputStream().use { output ->
            val bitmap = Bitmap.createBitmap(640, imageHeight, Bitmap.Config.ARGB_8888)
            try {
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output))
            } finally {
                bitmap.recycle()
            }
            output.toByteArray()
        }
        val context = ApplicationProvider.getApplicationContext<Context>()
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(context)
                .eventListener(listener)
                .components { add(StoredImageInterceptor { bytes }) }
                .build(),
        )
    }

    private fun setContent(imageHeight: Int) {
        installTestImageLoader(imageHeight)
        composeRule.setContent {
            PlazaTheme {
                Box(Modifier.fillMaxSize()) {
                    zoomState = rememberViewerZoomState()
                    ZoomableImage(
                        url = "https://example.test/screenshot.jpg",
                        isCurrentPage = true,
                        zoomState = zoomState,
                        onDismiss = { dismissed = true },
                        onCanDismissByDragChanged = {},
                    )
                }
            }
        }
    }
}
