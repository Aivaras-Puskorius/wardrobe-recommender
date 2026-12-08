package app.wardrobe.feature.settings

import app.wardrobe.data.ImportResult
import app.wardrobe.data.InMemoryRatingRepository
import app.wardrobe.data.InMemoryWardrobeRepository
import app.wardrobe.data.PhotoStore
import app.wardrobe.data.SampleData
import app.wardrobe.data.WardrobeExport
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ExportViewModelTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(wardrobe: InMemoryWardrobeRepository = InMemoryWardrobeRepository(SampleData.items)) =
        ExportViewModel(WardrobeExport(wardrobe, InMemoryRatingRepository(), PhotoStore(folder.root), dispatcher))

    private fun mustNotDiscard(): Unit = error("The file is whole")

    @Test
    fun exportsAndImports() = runTest(dispatcher) {
        val file = ByteArrayOutputStream()
        val viewModel = viewModel()
        viewModel.export({ file }, ::mustNotDiscard)
        assertEquals(ExportState.Working(importing = false), viewModel.state.value)
        advanceUntilIdle()
        assertEquals(ExportState.Exported(17), viewModel.state.value)
        viewModel.dismiss()
        assertEquals(ExportState.Idle, viewModel.state.value)

        val other = viewModel(InMemoryWardrobeRepository(SampleData.items.take(2)))
        other.import { ByteArrayInputStream(file.toByteArray()) }
        assertEquals(ExportState.Working(importing = true), other.state.value)
        advanceUntilIdle()
        assertEquals(ExportState.ImportDone(ImportResult.Imported(added = 15, alreadyHere = 2)), other.state.value)
    }

    /** Half a file would look like a backup, so it is deleted. */
    @Test
    fun aFailedExportDiscardsItsFile() = runTest(dispatcher) {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("No space left")
        }
        var discarded = false
        val viewModel = viewModel()
        viewModel.export({ full }) { discarded = true }
        advanceUntilIdle()
        assertEquals(ExportState.ExportFailed, viewModel.state.value)
        assertTrue(discarded)
    }

    /** Deleting the half file is a courtesy. Some storage apps refuse. */
    @Test
    fun aFileThatCannotBeDiscardedIsLeft() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.export({ throw SecurityException("No access") }) { throw UnsupportedOperationException() }
        advanceUntilIdle()
        assertEquals(ExportState.ExportFailed, viewModel.state.value)
    }

    @Test
    fun aFileThatCannotBeOpenedIsDamaged() = runTest(dispatcher) {
        listOf(IOException("Gone"), SecurityException("No access")).forEach { failure ->
            val viewModel = viewModel()
            viewModel.import { throw failure }
            advanceUntilIdle()
            assertEquals(ExportState.ImportDone(ImportResult.Damaged), viewModel.state.value)
        }
    }

    /** The dialog covers the screen while it works, and dismissing it can't hide work in progress. */
    @Test
    fun workInProgressIsNeitherDismissedNorStartedTwice() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.export({ ByteArrayOutputStream() }, ::mustNotDiscard)
        viewModel.dismiss()
        viewModel.import { error("Not while exporting") }
        assertEquals(ExportState.Working(importing = false), viewModel.state.value)
        advanceUntilIdle()
        assertEquals(ExportState.Exported(17), viewModel.state.value)
    }
}
