package app.fingram.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.fingram.R
import app.fingram.core.Currency
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    draft: EntryDraft,
    onChange: (EntryDraft) -> Unit,
    state: UiState,
    currency: Currency,
    onRefund: (entry: Entry, left: Long) -> Unit,
    onAddCategory: (name: String, emoji: String, type: EntryType) -> Unit,
    onSave: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onClose: () -> Unit,
) {
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var addingCategory by rememberSaveable { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }
    // A new refund starts with the full amount filled in, so there is nothing to type yet.
    if (draft.original == null && draft.parent == null) LaunchedEffect(Unit) { amountFocus.requestFocus() }

    val parent = draft.parent
    // The most that a refund can be. A refund that is being edited doesn't count against itself.
    val most = parent?.let {
        it.amountMinor - (state.refunded[it.id] ?: 0) + (draft.original?.amountMinor ?: 0)
    }
    // An entry can't become smaller than what has been refunded from it.
    val refunded = draft.original?.let { state.refunded[it.id] } ?: 0
    val amount = Money.parse(draft.amount)
    val amountError = when {
        draft.amount.isBlank() -> null
        amount == null -> stringResource(R.string.amount_error)
        most != null && amount > most -> stringResource(R.string.refund_too_big, Money.format(most, currency))
        amount < refunded -> stringResource(R.string.amount_below_refunded, Money.format(refunded, currency))
        else -> null
    }
    val finished = draft.toEntry().takeIf { state.loaded && amountError == null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(
                            when {
                                parent != null && draft.original != null -> R.string.edit_refund
                                parent != null -> R.string.refund
                                draft.original != null -> R.string.edit_entry
                                draft.type == EntryType.INCOME -> R.string.new_income
                                else -> R.string.new_expense
                            },
                        ),
                    )
                },
                navigationIcon = {
                    IconButton(onClose) { Icon(Icons.Default.Close, stringResource(R.string.cancel)) }
                },
                actions = {
                    draft.original?.let { entry ->
                        IconButton({ onDelete(entry) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete)) }
                    }
                },
            )
        },
        bottomBar = {
            Button(
                onClick = { finished?.let(onSave) },
                enabled = finished != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(16.dp, 8.dp)
                    .heightIn(min = 52.dp),
            ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.titleMedium) }
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (parent != null && most != null) {
                val category = state.categoriesById[parent.categoryId]
                Text(
                    stringResource(
                        R.string.refund_of,
                        listOfNotNull(
                            category?.let { "${it.emoji} ${it.name}" },
                            parent.note.takeIf { it.isNotEmpty() },
                            Money.format(parent.amountMinor, currency),
                            fullDate(parent.date),
                        ).joinToString(" · "),
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = amount == most,
                        onClick = { onChange(draft.copy(amount = Money.toInput(most))) },
                        label = { Text(stringResource(R.string.refund_all, Money.format(most, currency))) },
                    )
                    FilterChip(
                        selected = amount != most,
                        onClick = {
                            if (amount == most) onChange(draft.copy(amount = ""))
                            amountFocus.requestFocus()
                        },
                        label = { Text(stringResource(R.string.refund_part)) },
                    )
                }
            } else if (refunded == 0L) {
                TypeSwitch(draft.type, onSelect = { type ->
                    if (type != draft.type) onChange(draft.copy(type = type, categoryId = null))
                })
            }

            OutlinedTextField(
                value = draft.amount,
                onValueChange = { onChange(draft.copy(amount = it.take(20))) },
                label = { Text(stringResource(R.string.amount)) },
                suffix = { Text(currency.symbol, style = MaterialTheme.typography.headlineMedium) },
                textStyle = MaterialTheme.typography.headlineMedium,
                singleLine = true,
                isError = amountError != null,
                supportingText = amountError?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().focusRequester(amountFocus).testTag("amount"),
            )

            draft.original?.takeIf { parent == null }?.let { entry ->
                RefundRow(entry, refunded, currency, unchanged = draft.isUnchanged) {
                    onRefund(entry, entry.amountMinor - refunded)
                }
            }

            // A refund always has the category of its entry.
            if (parent == null) Section(stringResource(R.string.category)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.categories
                        .filter { it.type == draft.type && (!it.archived || it.id == draft.categoryId) }
                        .forEach { category ->
                            FilterChip(
                                selected = category.id == draft.categoryId,
                                onClick = { onChange(draft.copy(categoryId = category.id)) },
                                label = { Text("${category.emoji} ${category.name}") },
                            )
                        }
                    AssistChip(
                        onClick = { addingCategory = true },
                        label = { Text(stringResource(R.string.new_category)) },
                        leadingIcon = { Icon(Icons.Default.Add, null) },
                    )
                }
            }

            Section(stringResource(R.string.date)) {
                val today = LocalDate.now()
                val yesterday = today.minusDays(1)
                val other = draft.date != today && draft.date != yesterday
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = draft.date == today,
                        onClick = { onChange(draft.copy(date = today)) },
                        label = { Text(stringResource(R.string.today)) },
                    )
                    FilterChip(
                        selected = draft.date == yesterday,
                        onClick = { onChange(draft.copy(date = yesterday)) },
                        label = { Text(stringResource(R.string.yesterday)) },
                    )
                    FilterChip(
                        selected = other,
                        onClick = { pickingDate = true },
                        label = { Text(if (other) fullDate(draft.date) else stringResource(R.string.pick_date)) },
                    )
                }
            }

            OutlinedTextField(
                value = draft.note,
                onValueChange = { onChange(draft.copy(note = it.take(200))) },
                label = { Text(stringResource(R.string.note)) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).testTag("note"),
            )
        }
    }

    if (addingCategory) {
        CategoryDialog(
            category = null,
            onSave = { name, emoji ->
                onAddCategory(name, emoji, draft.type)
                addingCategory = false
            },
            onDismiss = { addingCategory = false },
        )
    }

    if (pickingDate) {
        // The picker works in UTC midnights, whatever the phone's time zone is.
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let {
                        onChange(draft.copy(date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()))
                    }
                    pickingDate = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = {
                TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.cancel)) }
            },
        ) { DatePicker(picker) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RefundRow(entry: Entry, refunded: Long, currency: Currency, unchanged: Boolean, onRefund: () -> Unit) {
    val left = entry.amountMinor - refunded
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        if (left > 0) {
            OutlinedButton(onRefund, enabled = unchanged) { Text(stringResource(R.string.refund)) }
        }
        val text = when {
            !unchanged && left > 0 -> stringResource(R.string.refund_save_first)
            refunded > 0 -> stringResource(
                R.string.refunded_of, Money.format(refunded, currency), Money.format(entry.amountMinor, currency),
            )
            else -> return@FlowRow
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}
