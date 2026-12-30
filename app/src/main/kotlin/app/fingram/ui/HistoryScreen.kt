package app.fingram.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fingram.R
import app.fingram.core.Category
import app.fingram.core.CategoryTotal
import app.fingram.core.Currency
import app.fingram.core.Entry
import app.fingram.core.EntryFilter
import app.fingram.core.EntryGroup
import app.fingram.core.EntrySort
import app.fingram.core.EntryType
import app.fingram.core.Money
import app.fingram.core.Period
import app.fingram.core.PeriodUnit
import app.fingram.core.Totals
import java.time.LocalDate
import kotlin.math.roundToInt

private const val COLLAPSED_CATEGORIES = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    state: UiState,
    options: ViewOptions,
    today: LocalDate,
    currency: Currency,
    snackbar: SnackbarHostState,
    viewModel: MainViewModel,
    toReview: Int,
    onReview: () -> Unit,
    onAdd: (EntryType) -> Unit,
    onEdit: (Entry) -> Unit,
    onAnalytics: () -> Unit,
    onSettings: () -> Unit,
) {
    var searching by rememberSaveable { mutableStateOf(false) }
    var allCategories by rememberSaveable { mutableStateOf(false) }
    val history = state.history

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton({
                        searching = !searching
                        if (!searching) viewModel.setQuery("")
                    }) { Icon(Icons.Default.Search, stringResource(R.string.search)) }
                    IconButton(onAnalytics) {
                        Icon(painterResource(R.drawable.ic_chart), stringResource(R.string.analytics))
                    }
                    IconButton(onSettings) { Icon(Icons.Default.Settings, stringResource(R.string.settings)) }
                },
            )
        },
        floatingActionButton = {
            AddButton(onAdd)
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            if (toReview > 0) ReviewBanner(toReview, onReview)
            Segmented(
                options = listOf(
                    PeriodUnit.DAY to stringResource(R.string.day),
                    PeriodUnit.MONTH to stringResource(R.string.month),
                    PeriodUnit.YEAR to stringResource(R.string.year),
                ),
                selected = options.period.unit,
                onSelect = viewModel::setUnit,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            PeriodBar(options.period, today, viewModel::shiftPeriod) { viewModel.showDate(today) }
            if (searching) {
                OutlinedTextField(
                    value = options.filter.query,
                    onValueChange = viewModel::setQuery,
                    placeholder = { Text(stringResource(R.string.search)) },
                    singleLine = true,
                    trailingIcon = {
                        IconButton({
                            searching = false
                            viewModel.setQuery("")
                        }) { Icon(Icons.Default.Close, stringResource(R.string.clear)) }
                    },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("search"),
                )
            }
            FilterBar(options, state.categories, viewModel) {
                searching = false
                viewModel.clearFilters()
            }

            LazyColumn(
                Modifier.fillMaxSize().testTag("history"),
                // Leaves room to scroll the last entry above the Add button.
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + 88.dp),
            ) {
                item(key = "totals") { TotalsCard(history.totals, currency) }

                if (history.byCategory.isNotEmpty()) {
                    val shown = if (allCategories) history.byCategory else history.byCategory.take(COLLAPSED_CATEGORIES)
                    item(key = "by-category") {
                        Breakdown(
                            shown,
                            state.categoriesById,
                            currency,
                            expanded = allCategories,
                            canExpand = history.byCategory.size > COLLAPSED_CATEGORIES,
                            onToggle = { allCategories = !allCategories },
                        )
                    }
                }

                history.groups.forEach { group ->
                    group.period?.let { period ->
                        // A single day already has its name and totals at the top.
                        if (options.period.unit != PeriodUnit.DAY) {
                            item(key = "group-${period.start}") {
                                GroupHeader(period, group, today, currency) { viewModel.open(period) }
                            }
                        }
                    }
                    items(group.entries, key = { it.id }) { entry ->
                        EntryRow(
                            entry,
                            state.categoriesById[entry.categoryId],
                            currency,
                            refunded = state.refunded[entry.id] ?: 0,
                            showDate = group.period?.unit != PeriodUnit.DAY && options.period.unit != PeriodUnit.DAY,
                        ) { onEdit(entry) }
                    }
                }

                if (state.loaded && history.isEmpty) {
                    item(key = "empty") {
                        Text(
                            stringResource(
                                if (options.filter.isActive) R.string.empty_filtered else R.string.empty_period,
                            ),
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(40.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewBanner(count: Int, onClick: () -> Unit) = Surface(
    onClick,
    Modifier.fillMaxWidth().padding(16.dp, 0.dp, 16.dp, 12.dp),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.primaryContainer,
) {
    Row(Modifier.padding(16.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            pluralStringResource(R.plurals.review_banner, count, count),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

/** One button in two halves: income on the left, expense on the right. */
@Composable
private fun AddButton(onAdd: (EntryType) -> Unit) {
    Surface(shape = FloatingActionButtonDefaults.shape, shadowElevation = 6.dp) {
        Row {
            AddHalf(
                rememberVectorPainter(Icons.Default.Add),
                R.string.add_income,
                MaterialTheme.colorScheme.primaryContainer,
                MaterialTheme.colorScheme.onPrimaryContainer,
            ) { onAdd(EntryType.INCOME) }
            AddHalf(
                painterResource(R.drawable.ic_minus),
                R.string.add_expense,
                MaterialTheme.colorScheme.errorContainer,
                MaterialTheme.colorScheme.onErrorContainer,
            ) { onAdd(EntryType.EXPENSE) }
        }
    }
}

@Composable
private fun AddHalf(icon: Painter, label: Int, background: Color, foreground: Color, onClick: () -> Unit) {
    Box(
        Modifier.background(background).clickable(role = Role.Button, onClick = onClick).size(80.dp, 60.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, stringResource(label), Modifier.size(30.dp), tint = foreground)
    }
}

@Composable
private fun PeriodBar(period: Period, today: LocalDate, onShift: (Long) -> Unit, onToday: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onShift(-1) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                periodTitle(period, today),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                modifier = Modifier.testTag("period"),
            )
        }
        if (today !in period) {
            TextButton(onToday) { Text(stringResource(R.string.go_to_today)) }
        }
        IconButton({ onShift(1) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next))
        }
    }
}

@Composable
private fun FilterBar(
    options: ViewOptions,
    categories: List<Category>,
    viewModel: MainViewModel,
    onClear: () -> Unit,
) {
    val filter = options.filter
    var sortOpen by rememberSaveable { mutableStateOf(false) }
    var categoriesOpen by rememberSaveable { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FilterChip(
                selected = options.sort != EntrySort.NEWEST,
                onClick = { sortOpen = true },
                label = { Text(stringResource(options.sort.label)) },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
            )
            DropdownMenu(sortOpen, { sortOpen = false }) {
                EntrySort.entries.forEach { sort ->
                    DropdownMenuItem(
                        text = { Text(stringResource(sort.label)) },
                        onClick = {
                            viewModel.setSort(sort)
                            sortOpen = false
                        },
                    )
                }
            }
        }
        TypeChip(EntryType.EXPENSE, R.string.expenses, filter, viewModel)
        TypeChip(EntryType.INCOME, R.string.income, filter, viewModel)
        FilterChip(
            selected = filter.categoryIds.isNotEmpty(),
            onClick = { categoriesOpen = true },
            label = {
                Text(
                    if (filter.categoryIds.isEmpty()) {
                        stringResource(R.string.categories)
                    } else {
                        stringResource(R.string.categories_selected, filter.categoryIds.size)
                    },
                )
            },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
        )
        if (filter.isActive) TextButton(onClear) { Text(stringResource(R.string.clear_filters)) }
    }

    if (categoriesOpen) CategorySheet(filter, categories, viewModel) { categoriesOpen = false }
}

@Composable
private fun TypeChip(type: EntryType, label: Int, filter: EntryFilter, viewModel: MainViewModel) = FilterChip(
    selected = filter.type == type,
    onClick = { viewModel.setType(if (filter.type == type) null else type) },
    label = { Text(stringResource(label)) },
)

private val EntrySort.label: Int
    get() = when (this) {
        EntrySort.NEWEST -> R.string.sort_newest
        EntrySort.OLDEST -> R.string.sort_oldest
        EntrySort.LARGEST -> R.string.sort_largest
        EntrySort.SMALLEST -> R.string.sort_smallest
    }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategorySheet(
    filter: EntryFilter,
    categories: List<Category>,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EntryType.entries.filter { filter.type == null || filter.type == it }.forEach { type ->
                Text(
                    stringResource(if (type == EntryType.EXPENSE) R.string.expenses else R.string.income),
                    style = MaterialTheme.typography.titleMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.filter { it.type == type }.forEach { category ->
                        val selected = category.id in filter.categoryIds
                        FilterChip(
                            selected = selected,
                            onClick = {
                                viewModel.setCategories(
                                    if (selected) filter.categoryIds - category.id else filter.categoryIds + category.id,
                                )
                            },
                            label = { Text("${category.emoji} ${category.name}") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TotalsCard(totals: Totals, currency: Currency) {
    Card(Modifier.fillMaxWidth().padding(16.dp, 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(stringResource(R.string.balance), style = MaterialTheme.typography.labelLarge)
                Text(
                    Money.format(totals.balance, currency),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.testTag("balance"),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Amount(R.string.income, totals.income, currency, incomeColor, Modifier.weight(1f))
                Amount(R.string.expenses, totals.expense, currency, Color.Unspecified, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Amount(label: Int, value: Long, currency: Currency, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
        Text(Money.format(value, currency), style = MaterialTheme.typography.titleMedium, color = color)
    }
}

@Composable
private fun Breakdown(
    rows: List<CategoryTotal>,
    categories: Map<String, Category>,
    currency: Currency,
    expanded: Boolean,
    canExpand: Boolean,
    onToggle: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = canExpand, onClick = onToggle)
                .padding(16.dp, 8.dp),
        ) {
            Text(
                stringResource(R.string.by_category),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (canExpand) {
                Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null)
            }
        }
        rows.forEach { row ->
            val category = categories[row.categoryId]
            val income = row.type == EntryType.INCOME
            Column(Modifier.padding(16.dp, 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row {
                    Text(
                        category.title(),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "${if (income && row.amount > 0) "+" else ""}${Money.format(row.amount, currency)} · ${(row.share * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (income) incomeColor else Color.Unspecified,
                    )
                }
                LinearProgressIndicator(
                    progress = { row.share },
                    color = if (income) incomeColor else MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    drawStopIndicator = {},
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun GroupHeader(period: Period, group: EntryGroup, today: LocalDate, currency: Currency, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(16.dp, 12.dp, 16.dp, 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            periodTitle(period, today),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(
            Money.format(group.totals.balance, currency),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EntryRow(
    entry: Entry,
    category: Category?,
    currency: Currency,
    refunded: Long,
    showDate: Boolean,
    onClick: () -> Unit,
) {
    val moneyIn = entry.balanceMinor > 0
    val details = listOfNotNull(
        stringResource(R.string.refund).takeIf { entry.isRefund },
        fullDate(entry.date).takeIf { showDate },
        stringResource(R.string.refunded, Money.format(refunded, currency)).takeIf { refunded > 0 },
        entry.note.takeIf { it.isNotEmpty() },
    )
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp, 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            category?.emoji ?: "🏷️",
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(category?.name ?: stringResource(R.string.unknown_category), style = MaterialTheme.typography.bodyLarge)
            if (details.isNotEmpty()) {
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            (if (moneyIn) "+" else "") + Money.format(entry.balanceMinor, currency),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (moneyIn) incomeColor else Color.Unspecified,
        )
    }
}

@Composable
private fun Category?.title(): String =
    if (this == null) stringResource(R.string.unknown_category) else "$emoji $name"
