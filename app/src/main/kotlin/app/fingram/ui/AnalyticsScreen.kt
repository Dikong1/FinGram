package app.fingram.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.fingram.R
import app.fingram.core.Bucket
import app.fingram.core.Category
import app.fingram.core.Change
import app.fingram.core.Currency
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.Money
import app.fingram.core.Period
import app.fingram.core.PeriodUnit
import app.fingram.core.buckets
import app.fingram.core.categoryChanges
import app.fingram.core.chartPeriods
import app.fingram.core.compare
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val TOP_CHANGES = 6

/** How income and expenses change over time, together or for one category. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalyticsScreen(
    entries: List<Entry>?,
    state: UiState,
    today: LocalDate,
    currency: Currency,
    onClose: () -> Unit,
) {
    var unit by rememberSaveable { mutableStateOf(PeriodUnit.MONTH) }
    var anchor by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var categoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val period = Period(unit, LocalDate.ofEpochDay(minOf(anchor, today.toEpochDay())))
    val category = state.categoriesById[categoryId]

    fun select(new: Period) {
        // Back at the current period, switching to "Day" should show today.
        anchor = (if (today in new) today else new.anchor).toEpochDay()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.analytics)) },
                navigationIcon = {
                    IconButton(onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .testTag("analytics")
                .padding(16.dp, 0.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Segmented(
                options = listOf(
                    PeriodUnit.DAY to stringResource(R.string.day),
                    PeriodUnit.MONTH to stringResource(R.string.month),
                    PeriodUnit.YEAR to stringResource(R.string.year),
                ),
                selected = unit,
                onSelect = { unit = it },
            )
            FilterChip(
                selected = category != null,
                onClick = { picking = true },
                label = { Text(category?.let { "${it.emoji} ${it.name}" } ?: stringResource(R.string.all_categories)) },
                trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
            )
            PeriodSelector(period, today, ::select)

            if (entries == null) return@Column
            val types = if (category != null) listOf(category.type) else EntryType.entries
            types.forEach { type ->
                val series = remember(entries, type, categoryId, period, today) {
                    buckets(entries, type, category?.id, chartPeriods(period, today), today)
                }
                val title = category?.let { "${it.emoji} ${it.name}" }
                    ?: stringResource(if (type == EntryType.INCOME) R.string.income else R.string.expenses)
                TrendCard(title, type, series, period, today, currency, ::select)
            }
            if (category == null) {
                val changes = remember(entries, period, today) { categoryChanges(entries, period, today) }
                if (changes.isNotEmpty()) {
                    Text(
                        stringResource(R.string.biggest_changes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                changes.take(TOP_CHANGES).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().clickable { categoryId = row.categoryId }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val rowCategory = state.categoriesById[row.categoryId]
                        Column(Modifier.weight(1f)) {
                            Text(
                                rowCategory?.let { "${it.emoji} ${it.name}" } ?: stringResource(R.string.unknown_category),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                "${stringResource(if (row.type == EntryType.INCOME) R.string.income else R.string.expense)} · " +
                                    Money.format(row.change.current, currency),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(row.change.text(currency), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }

    if (picking) {
        CategorySheet(
            state.categories.filter { c -> !c.archived || entries.orEmpty().any { it.categoryId == c.id } },
            categoryId,
            onPick = {
                categoryId = it
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun PeriodSelector(period: Period, today: LocalDate, onSelect: (Period) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onSelect(period.shift(-1)) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous))
        }
        Text(
            periodTitle(period, today),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).testTag("analytics-period"),
        )
        IconButton({ onSelect(period.shift(1)) }, enabled = today !in period) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next))
        }
    }
}

/** The amount and change in the selected period, above a chart of the periods around it. */
@Composable
private fun TrendCard(
    title: String,
    type: EntryType,
    series: List<Bucket>,
    selected: Period,
    today: LocalDate,
    currency: Currency,
    onSelect: (Period) -> Unit,
) {
    var showNumbers by rememberSaveable { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val index = series.indexOfFirst { it.period.start == selected.start }
    val change = series[index].change
    val comparison = compare(selected, today)

    Card(colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                Money.format(change.current, currency),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.testTag("amount-$type"),
            )
            Text(
                change.text(currency),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag("change-$type"),
            )
            Text(
                stringResource(R.string.compared_with, Money.format(change.previous, currency), rangeText(comparison.previous, today)),
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            if (comparison.unfinished) {
                Text(
                    stringResource(if (selected.unit == PeriodUnit.DAY) R.string.day_unfinished else R.string.period_unfinished),
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
            BarChart(
                bars = series.map { Bar(axisLabel(it.period), it.amount, compare(it.period, today).unfinished) },
                selected = index,
                color = chartColor(type),
                description = stringResource(R.string.chart_description, title),
                onSelect = { onSelect(series[it].period) },
                modifier = Modifier.padding(top = 8.dp).testTag("chart-$type"),
            )
            TextButton({ showNumbers = !showNumbers }) {
                Text(stringResource(if (showNumbers) R.string.hide_numbers else R.string.show_numbers))
            }
            if (showNumbers) {
                series.asReversed().forEach { bucket ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(bucket.period) }.padding(vertical = 6.dp)) {
                        Text(
                            periodTitle(bucket.period, today),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Money.format(bucket.amount, currency), style = MaterialTheme.typography.bodyMedium)
                            Text(bucket.change.text(currency), style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                }
            }
        }
    }
}

/** For example "▲ +12 000 ₸ (+8%)". The arrow is not coloured, because more is not always worse. */
@Composable
private fun Change.text(currency: Currency): String {
    if (delta == 0L) return stringResource(R.string.no_change)
    val amount = (if (delta > 0) "▲ +" else "▼ ") + Money.format(delta, currency)
    return amount + (percent?.let { " (${Money.percent(it)})" } ?: "")
}

@Composable
private fun rangeText(range: ClosedRange<LocalDate>, today: LocalDate): String {
    val (from, to) = range.start to range.endInclusive
    val whole = PeriodUnit.entries.map { Period(it, from) }.find { it.start == from && it.endInclusive == to }
    if (whole != null) return periodTitle(whole, today)
    val short = DateTimeFormatter.ofPattern("d MMM")
    return if (from.month == to.month) "${from.dayOfMonth}–${fullDate(to)}" else "${from.format(short)} – ${fullDate(to)}"
}

private fun axisLabel(period: Period): String = when (period.unit) {
    PeriodUnit.DAY -> period.anchor.dayOfMonth.toString()
    PeriodUnit.MONTH -> period.anchor.format(DateTimeFormatter.ofPattern("LLL")).trimEnd('.').take(3)
    PeriodUnit.YEAR -> period.anchor.year.toString()
}

/** Checked for contrast and colour blindness on the light, dark and black backgrounds. */
@Composable
private fun chartColor(type: EntryType): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when (type) {
        EntryType.INCOME -> if (dark) Color(0xFF2FA58A) else Color(0xFF008A66)
        EntryType.EXPENSE -> if (dark) Color(0xFFD9784A) else Color(0xFFA84518)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CategorySheet(categories: List<Category>, selected: String?, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp, 0.dp, 16.dp, 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(selected == null, { onPick(null) }, { Text(stringResource(R.string.all_categories)) })
            EntryType.entries.forEach { type ->
                Text(
                    stringResource(if (type == EntryType.EXPENSE) R.string.expenses else R.string.income),
                    style = MaterialTheme.typography.titleMedium,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.filter { it.type == type }.forEach {
                        FilterChip(it.id == selected, { onPick(it.id) }, { Text("${it.emoji} ${it.name}") })
                    }
                }
            }
        }
    }
}
