package app.fingram.ui

import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.fingram.R
import app.fingram.core.Category
import app.fingram.core.Currency
import app.fingram.core.EntryType
import app.fingram.core.ReviewItem
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/** Payments that were found in notifications, for the user to approve, change or dismiss. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    items: List<ReviewItem>,
    state: UiState,
    currency: Currency,
    viewModel: MainViewModel,
    onChange: (ReviewItem) -> Unit,
    onClose: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val dismissed = stringResource(R.string.dismissed)
    val undo = stringResource(R.string.undo)
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val clear = items.filter { it.isClear }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.review_title)) },
                navigationIcon = {
                    IconButton(onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
                actions = {
                    if (clear.size > 1) {
                        TextButton({ viewModel.approve(clear) }) {
                            Text(stringResource(R.string.approve_all, clear.size))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().testTag("review"),
            contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (items.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.review_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            items(items, key = { it.pending.id }) { item ->
                ReviewCard(
                    item,
                    state.categoriesById[item.refundOf?.categoryId ?: item.categoryId],
                    currency,
                    onCategory = { pickingFor = item.pending.id },
                    onApprove = { viewModel.approve(listOf(item)) },
                    onChange = { onChange(item) },
                    onDismiss = {
                        viewModel.dismiss(item.pending)
                        scope.launch {
                            val result = snackbar.showSnackbar(dismissed, undo, duration = SnackbarDuration.Long)
                            if (result == SnackbarResult.ActionPerformed) viewModel.restore(item.pending)
                        }
                    },
                )
            }
        }
    }

    items.find { it.pending.id == pickingFor }?.let { item ->
        CategoryPicker(
            state.categories.filter { !it.archived && it.type == item.pending.type },
            item.categoryId,
            onPick = {
                viewModel.setPendingCategory(item.pending, it)
                pickingFor = null
            },
            onDismiss = { pickingFor = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewCard(
    item: ReviewItem,
    category: Category?,
    currency: Currency,
    onCategory: () -> Unit,
    onApprove: () -> Unit,
    onChange: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pending = item.pending
    val moneyIn = (pending.type == EntryType.INCOME) != pending.refund
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val entry = item.toEntry()

    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp, 12.dp, 16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    pending.merchant.ifEmpty {
                        stringResource(if (moneyIn) R.string.income else R.string.expense)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    pending.amountMinor?.let {
                        if (moneyIn) "+${money(it, currency)}" else money(-it, currency)
                    } ?: stringResource(R.string.amount_unknown),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (moneyIn) incomeColor else Color.Unspecified,
                )
            }
            Text(
                listOfNotNull(
                    stringResource(R.string.refund).takeIf { pending.refund },
                    dateTime(pending.time),
                    pending.sources.map { appLabel(LocalContext.current, it) }.joinToString(" + "),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            val hint = when {
                pending.refund && item.refundOf != null ->
                    stringResource(R.string.refund_found, fullDate(item.refundOf!!.date))
                pending.refund -> stringResource(R.string.refund_not_found)
                pending.amountMinor == null -> stringResource(R.string.other_currency)
                item.alreadyEntered -> stringResource(R.string.already_entered)
                !pending.sure -> stringResource(R.string.not_sure)
                else -> null
            }
            if (hint != null) {
                Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            if (!pending.sure && pending.text.isNotEmpty()) {
                Text(pending.text, style = MaterialTheme.typography.bodySmall, color = muted)
                CopyButton(pending.text)
            }
            if (!pending.refund) {
                AssistChip(
                    onClick = onCategory,
                    label = {
                        Text(category?.let { "${it.emoji} ${it.name}" } ?: stringResource(R.string.category))
                    },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
                )
            }
            // Goes over two lines when the font is large.
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onDismiss) { Text(stringResource(R.string.dismiss), color = muted) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onChange) { Text(stringResource(R.string.change)) }
                    Button(onApprove, enabled = entry != null, modifier = Modifier.padding(start = 8.dp)) {
                        Text(stringResource(R.string.approve))
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyButton(text: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    TextButton(
        onClick = { scope.launch { clipboard.setClipEntry(ClipData.newPlainText("FinGram", text).toClipEntry()) } },
        contentPadding = PaddingValues(0.dp),
    ) { Text(stringResource(R.string.copy_text)) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CategoryPicker(categories: List<Category>, selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        FlowRow(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            categories.forEach {
                FilterChip(
                    selected = it.id == selected,
                    onClick = { onPick(it.id) },
                    label = { Text("${it.emoji} ${it.name}") },
                )
            }
        }
    }
}

@Composable
private fun dateTime(time: Long): String =
    Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).text("d MMM, HH:mm")
