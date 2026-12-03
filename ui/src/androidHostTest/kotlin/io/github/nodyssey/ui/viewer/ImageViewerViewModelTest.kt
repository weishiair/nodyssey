package io.github.nodyssey.ui.viewer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun `a second successful save still has a result while the first notice is showing`() =
        runTest(dispatcher) {
            val viewModel = ImageViewerViewModel(
                saver = object : ImageGallerySaver {
                    override suspend fun save(url: String) = SaveOutcome.SAVED
                },
            )
            val url = "https://example.test/photo.jpg"
            viewModel.save(url)
            runCurrent()
            val first = checkNotNull(viewModel.saveResult.value)

            viewModel.save(url)
            runCurrent()
            val second = checkNotNull(viewModel.saveResult.value)
            assertEquals(SaveOutcome.SAVED, second.outcome)
            assertNotSame(first, second)

            viewModel.consumeSaveResult(first)
            assertSame(second, viewModel.saveResult.value)
            viewModel.consumeSaveResult(second)
            assertNull(viewModel.saveResult.value)
        }
}
