package io.github.nodyssey.ui.viewer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
    fun `consecutive saves emit separate one-shot events without replaying to later collectors`() =
        runTest(dispatcher) {
            val viewModel = ImageViewerViewModel(
                saver = object : ImageGallerySaver {
                    override suspend fun save(url: String) = SaveOutcome.SAVED
                },
            )
            val firstCollector = mutableListOf<SaveOutcome>()
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.saveEvents.toList(firstCollector)
            }

            val url = "https://example.test/photo.jpg"
            viewModel.save(url)
            runCurrent()
            viewModel.save(url)
            runCurrent()
            assertEquals(listOf(SaveOutcome.SAVED, SaveOutcome.SAVED), firstCollector)
            job.cancel()

            // Re-attaching after rotation must not replay notices that were already consumed.
            val secondCollector = mutableListOf<SaveOutcome>()
            val secondJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.saveEvents.toList(secondCollector)
            }
            runCurrent()
            assertTrue(secondCollector.isEmpty())
            secondJob.cancel()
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

            val outcomes = mutableListOf<SaveOutcome>()
            val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.saveEvents.toList(outcomes)
            }
            runCurrent()
            assertEquals(listOf(SaveOutcome.SAVED, SaveOutcome.FAILED), outcomes)
            collectJob.cancel()
        }
}
