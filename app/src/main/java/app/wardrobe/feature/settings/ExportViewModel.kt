package app.wardrobe.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.wardrobe.data.ImportResult
import app.wardrobe.data.WardrobeExport
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ExportState {
    data object Idle : ExportState
    data class Working(val importing: Boolean) : ExportState
    data class Exported(val items: Int) : ExportState
    data object ExportFailed : ExportState
    data class ImportDone(val result: ImportResult) : ExportState
}

/** Exports and imports the wardrobe, one at a time, and keeps the result until the user has seen it. */
class ExportViewModel(private val wardrobe: WardrobeExport) : ViewModel() {

    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    /** Exports to the new file that [open] writes. [discard] deletes it if that fails, as half a file is no backup. */
    fun export(open: () -> OutputStream, discard: () -> Unit) = work(importing = false) {
        try {
            ExportState.Exported(wardrobe.export(withoutSecurityException(open)))
        } catch (_: IOException) {
            // Not every storage app lets a file be deleted.
            runCatching(discard)
            ExportState.ExportFailed
        }
    }

    /** Imports the file that [open] reads. */
    fun import(open: () -> InputStream) = work(importing = true) {
        ExportState.ImportDone(wardrobe.import(withoutSecurityException(open)))
    }

    fun dismiss() {
        if (_state.value !is ExportState.Working) _state.value = ExportState.Idle
    }

    private fun work(importing: Boolean, run: suspend () -> ExportState) {
        if (_state.value is ExportState.Working) return
        _state.value = ExportState.Working(importing)
        viewModelScope.launch { _state.value = run() }
    }
}

/** [open], with a storage app's refusal reported like any other file that can't be opened. */
private fun <T> withoutSecurityException(open: () -> T): () -> T = {
    try {
        open()
    } catch (e: SecurityException) {
        throw IOException(e)
    }
}
