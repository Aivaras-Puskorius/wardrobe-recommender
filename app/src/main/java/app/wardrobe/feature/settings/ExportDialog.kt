package app.wardrobe.feature.settings

import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wardrobe.R
import app.wardrobe.data.ImportResult
import java.io.IOException
import java.time.LocalDate

/** What the Export and Import rows of Settings do. */
class ExportActions(val export: () -> Unit, val import: () -> Unit)

/** Exports and imports through the system's file dialogs, and shows how it went in a dialog of its own. */
@Composable
fun exportActions(viewModel: ExportViewModel): ExportActions {
    // The application's, so the view model doesn't hold on to the activity.
    val resolver = LocalContext.current.applicationContext.contentResolver
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ZIP)) { uri ->
        if (uri != null) {
            viewModel.export(
                open = { resolver.openOutputStream(uri) ?: throw IOException("Can't write $uri") },
                discard = { DocumentsContract.deleteDocument(resolver, uri) },
            )
        }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import { resolver.openInputStream(uri) ?: throw IOException("Can't read $uri") }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExportDialog(state, onDismiss = viewModel::dismiss)
    return ExportActions(
        export = { saveFile.launch("clankdrobe-${LocalDate.now()}.zip") },
        import = { openFile.launch(IMPORT_TYPES) },
    )
}

/** Progress while an export or import runs, which can't be dismissed, then the result. */
@Composable
fun ExportDialog(state: ExportState, onDismiss: () -> Unit) {
    when (state) {
        ExportState.Idle -> Unit
        is ExportState.Working -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(stringResource(if (state.importing) R.string.import_working else R.string.export_working)) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.export_keep_open))
                }
            },
        )
        is ExportState.Exported -> ResultDialog(
            title = stringResource(R.string.export_done),
            text = pluralStringResource(R.plurals.export_done_body, state.items, state.items),
            onDismiss = onDismiss,
        )
        ExportState.ExportFailed -> ResultDialog(
            title = stringResource(R.string.export_failed),
            text = stringResource(R.string.export_failed_body),
            onDismiss = onDismiss,
        )
        is ExportState.ImportDone -> ResultDialog(
            title = stringResource(if (state.result is ImportResult.Imported) R.string.import_done else R.string.import_failed),
            text = state.result.text(),
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ResultDialog(title: String, text: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) } },
        title = { Text(title) },
        text = { Text(text) },
    )
}

@Composable
private fun ImportResult.text(): String = when (this) {
    is ImportResult.Imported -> {
        val addedText = if (added > 0) pluralStringResource(R.plurals.import_added, added, added) else stringResource(R.string.import_nothing_new)
        if (alreadyHere > 0) "$addedText ${pluralStringResource(R.plurals.import_already_here, alreadyHere, alreadyHere)}" else addedText
    }
    ImportResult.NotAnExport -> stringResource(R.string.import_not_an_export)
    ImportResult.FromNewerApp -> stringResource(R.string.import_from_newer_app)
    ImportResult.Damaged -> stringResource(R.string.import_damaged)
}

private const val ZIP = "application/zip"

/** Storage apps don't agree on what a ZIP file is called. */
private val IMPORT_TYPES = arrayOf(ZIP, "application/x-zip-compressed", "application/octet-stream")
