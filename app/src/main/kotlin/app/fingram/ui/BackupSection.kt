package app.fingram.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fingram.R
import app.fingram.core.CsvLabels
import app.fingram.core.ImportPlan
import java.time.LocalDate

@Composable
fun BackupSection(viewModel: MainViewModel) {
    val plan by viewModel.importPlan.collectAsStateWithLifecycle()
    val csvLabels = CsvLabels(
        header = listOf(R.string.date, R.string.type, R.string.category, R.string.amount, R.string.currency, R.string.note_column)
            .map { stringResource(it) },
        expense = stringResource(R.string.expense),
        income = stringResource(R.string.income),
        refund = stringResource(R.string.refund),
    )
    val saveBackup = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportBackup)
    }
    val saveCsv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportCsv(it, csvLabels) }
    }
    // File apps label JSON in different ways, so any file can be picked and its content is checked.
    val openBackup = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let(viewModel::readBackup) }

    Column {
        Text(
            stringResource(R.string.backup),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 0.dp),
        )
        Action(R.string.export_backup, R.string.export_backup_hint) {
            saveBackup.launch("fingram-backup-${LocalDate.now()}.json")
        }
        Action(R.string.import_backup, R.string.import_backup_hint) { openBackup.launch(arrayOf("*/*")) }
        Action(R.string.export_csv, R.string.export_csv_hint) { saveCsv.launch("fingram-${LocalDate.now()}.csv") }
    }

    plan?.let { ImportDialog(it, onConfirm = viewModel::confirmImport, onDismiss = viewModel::cancelImport) }
}

@Composable
private fun Action(title: Int, hint: Int, onClick: () -> Unit) = ListItem(
    headlineContent = { Text(stringResource(title)) },
    supportingContent = { Text(stringResource(hint)) },
    modifier = Modifier.clickable(onClick = onClick),
)

@Composable
private fun ImportDialog(plan: ImportPlan, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.import_title)) },
    text = {
        val lines = buildList {
            add(pluralStringResource(R.plurals.import_new, plan.entries.size, plan.entries.size))
            if (plan.alreadyHere > 0) add(stringResource(R.string.import_already_here, plan.alreadyHere))
            if (plan.skipped > 0) add(stringResource(R.string.import_skipped, plan.skipped))
            add(stringResource(R.string.import_safe))
        }
        Text(lines.joinToString("\n\n"))
    },
    confirmButton = { TextButton(onConfirm) { Text(stringResource(R.string.import_action)) } },
    dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
)
