package app.fingram.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fingram.R
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.PeriodUnit
import java.time.LocalDate
import kotlinx.coroutines.launch

private enum class Screen { HISTORY, EDITOR, SETTINGS, AUTO, REVIEW, ANALYTICS }

@Composable
fun FinGramRoot(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val currency by viewModel.currency.collectAsStateWithLifecycle()

    var screen by rememberSaveable { mutableStateOf(Screen.HISTORY) }
    var draft by rememberSaveable(stateSaver = EntryDraft.Saver) { mutableStateOf(EntryDraft()) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val deletedText = stringResource(R.string.deleted)
    val undoText = stringResource(R.string.undo)

    val reviewItems by viewModel.reviewItems.collectAsStateWithLifecycle()
    val autoSettings by viewModel.autoSettings.collectAsStateWithLifecycle()
    val offerReview by viewModel.offerReview.collectAsStateWithLifecycle()

    LaunchedEffect(offerReview) {
        // Someone in the middle of something else is not interrupted. The banner is still there.
        if (offerReview && screen == Screen.HISTORY) screen = Screen.REVIEW
        viewModel.reviewOffered()
    }

    // The editor goes back to the review when that is where it was opened from.
    fun closeEditor() {
        screen = if (draft.pendingId != null) Screen.REVIEW else Screen.HISTORY
    }
    fun back() = when (screen) {
        Screen.EDITOR -> closeEditor()
        Screen.AUTO -> screen = Screen.SETTINGS
        else -> screen = Screen.HISTORY
    }
    BackHandler(enabled = screen != Screen.HISTORY) { back() }

    when (screen) {
        Screen.HISTORY -> HistoryScreen(
            state = state,
            options = options,
            today = today,
            currency = currency,
            snackbar = snackbar,
            viewModel = viewModel,
            toReview = reviewItems.orEmpty().size,
            onReview = { screen = Screen.REVIEW },
            onAdd = { type ->
                // When looking at a single day, new entries are most likely for that day.
                val date = if (options.period.unit == PeriodUnit.DAY) options.period.anchor else LocalDate.now()
                draft = EntryDraft(type = type, date = date)
                screen = Screen.EDITOR
            },
            onEdit = { entry ->
                val refundOf = entry.refundOf
                if (refundOf == null) {
                    draft = EntryDraft.of(entry)
                    screen = Screen.EDITOR
                } else {
                    viewModel.withEntry(refundOf) { parent ->
                        draft = EntryDraft.of(entry, parent)
                        screen = Screen.EDITOR
                    }
                }
            },
            onAnalytics = { screen = Screen.ANALYTICS },
            onSettings = { screen = Screen.SETTINGS },
        )

        Screen.EDITOR -> EditorScreen(
            draft = draft,
            onChange = { draft = it },
            state = state,
            currency = currency,
            onRefund = { entry, left -> draft = EntryDraft.refund(entry, left) },
            onAddCategory = { name, emoji, type ->
                viewModel.addCategory(name, emoji, type) { added ->
                    if (draft.type == added.type) draft = draft.copy(categoryId = added.id)
                }
            },
            onSave = {
                viewModel.save(it, draft.pendingId)
                closeEditor()
            },
            onDelete = { entry: Entry ->
                screen = Screen.HISTORY
                viewModel.delete(entry) { deleted ->
                    scope.launch {
                        val result = snackbar.showSnackbar(deletedText, undoText, duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) viewModel.restore(deleted)
                    }
                }
            },
            onClose = ::back,
        )

        Screen.REVIEW -> ReviewScreen(
            items = reviewItems.orEmpty(),
            state = state,
            currency = currency,
            viewModel = viewModel,
            onChange = {
                draft = EntryDraft.of(it)
                screen = Screen.EDITOR
            },
            onClose = ::back,
        )

        Screen.ANALYTICS -> {
            val entries by viewModel.allEntries.collectAsStateWithLifecycle()
            AnalyticsScreen(entries, state, today, currency, onClose = ::back)
        }

        Screen.AUTO -> AutoEntriesScreen(
            settings = autoSettings,
            categories = state.categories.filterNot { it.archived },
            onChange = viewModel::setAutoSettings,
            onClose = ::back,
        )

        Screen.SETTINGS -> SettingsScreen(
            categories = state.categories.filterNot { it.archived },
            currency = currency,
            viewModel = viewModel,
            onAutoEntries = { screen = Screen.AUTO },
            onClose = ::back,
        )
    }
}
