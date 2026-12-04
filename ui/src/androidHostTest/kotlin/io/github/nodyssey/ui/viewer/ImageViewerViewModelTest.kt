package io.github.nodyssey.ui.viewer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewerViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `consecutive saves produce distinct events and consume only the requested id`() =
        runTest(dispatcher) {
            val viewModel = ImageViewerViewModel(
                saver = object : ImageGallerySaver {
                    override suspend fun save(url: String) = SaveOutcome.SAVED
                },
            )
            val url = "https://example.test/photo.jpg"
            viewModel.save(url)
            runCurrent()
            viewModel.save(url)
            runCurrent()

            val events = viewModel.saveEvents.value
            assertEquals(listOf(SaveOutcome.SAVED, SaveOutcome.SAVED), events.map { it.outcome })
            assertNotEquals(events[0].id, events[1].id)

            viewModel.consumeSaveEvent(events[0].id)
            assertEquals(listOf(events[1]), viewModel.saveEvents.value)

            viewModel.consumeSaveEvent(events[1].id)
            assertTrue(viewModel.saveEvents.value.isEmpty())
        }

    @Test
    fun `duplicate save calls for an in-flight url are ignored while another url can still save`() =
        runTest(dispatcher) {
            val gates = mutableMapOf<String, CompletableDeferred<SaveOutcome>>()
            val started = mutableListOf<String>()
            val viewModel = ImageViewerViewModel(
                saver = object : ImageGallerySaver {
                    override suspend fun save(url: String): SaveOutcome {
                        started += url
                        return gates.getValue(url).await()
                    }
                },
            )
            val firstUrl = "https://example.test/a.jpg"
            val secondUrl = "https://example.test/b.jpg"
            gates[firstUrl] = CompletableDeferred()
            gates[secondUrl] = CompletableDeferred()

            viewModel.save(firstUrl)
            viewModel.save(firstUrl)
            viewModel.save(secondUrl)
            runCurrent()

            assertEquals(listOf(firstUrl, secondUrl), started)
            assertEquals(setOf(firstUrl, secondUrl), viewModel.savingUrls.value)

            gates.getValue(firstUrl).complete(SaveOutcome.SAVED)
            runCurrent()
            assertEquals(setOf(secondUrl), viewModel.savingUrls.value)

            gates.getValue(secondUrl).complete(SaveOutcome.FAILED)
            runCurrent()
            assertTrue(viewModel.savingUrls.value.isEmpty())

            assertEquals(
                listOf(SaveOutcome.SAVED, SaveOutcome.FAILED),
                viewModel.saveEvents.value.map { it.outcome },
            )
        }

    @Test
    fun `out-of-order concurrent saves preserve both outcomes with monotonic completion ids and start order`() =
        runTest(dispatcher) {
            val gates = mutableMapOf<String, CompletableDeferred<SaveOutcome>>()
            val viewModel = ImageViewerViewModel(
                saver = object : ImageGallerySaver {
                    override suspend fun save(url: String): SaveOutcome = gates.getValue(url).await()
                },
            )
            val olderUrl = "https://example.test/older.jpg"
            val newerUrl = "https://example.test/newer.jpg"
            gates[olderUrl] = CompletableDeferred()
            gates[newerUrl] = CompletableDeferred()

            viewModel.save(olderUrl)
            viewModel.save(newerUrl)
            runCurrent()

            // The newer request fails first, then the older request finishes successfully.
            gates.getValue(newerUrl).complete(SaveOutcome.FAILED)
            runCurrent()
            gates.getValue(olderUrl).complete(SaveOutcome.SAVED)
            runCurrent()

            val events = viewModel.saveEvents.value
            assertEquals(listOf(SaveOutcome.FAILED, SaveOutcome.SAVED), events.map { it.outcome })
            assertTrue(events[0].id < events[1].id)
            assertTrue(events[1].requestSequence < events[0].requestSequence)
        }
}
