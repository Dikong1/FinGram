package app.fingram.core

import java.time.LocalDate

enum class EntrySort { NEWEST, OLDEST, LARGEST, SMALLEST }

data class EntryFilter(
    val type: EntryType? = null,
    /** Empty means every category. */
    val categoryIds: Set<String> = emptySet(),
    val query: String = "",
) {
    val isActive: Boolean get() = type != null || categoryIds.isNotEmpty() || query.isNotBlank()
}

data class Totals(val income: Long = 0, val expense: Long = 0) {
    val balance: Long get() = income - expense
}

data class CategoryTotal(val categoryId: String, val type: EntryType, val amount: Long, val share: Float)

/** Entries under one heading. [period] is null when the list is sorted by amount. */
data class EntryGroup(val period: Period?, val totals: Totals, val entries: List<Entry>)

data class History(
    val totals: Totals,
    val byCategory: List<CategoryTotal>,
    val groups: List<EntryGroup>,
) {
    val isEmpty: Boolean get() = groups.isEmpty()
}

fun buildHistory(
    entries: List<Entry>,
    categories: Map<String, Category>,
    period: Period,
    filter: EntryFilter,
    sort: EntrySort,
): History {
    val shown = entries
        .filter { it.date in period && filter.matches(it, categories[it.categoryId]) }
        .sortedWith(sort.comparator)
    return History(shown.totals(), shown.byCategory(), shown.grouped(period.unit, sort))
}

fun List<Entry>.totals(): Totals = Totals(
    income = filter { it.type == EntryType.INCOME }.sumOf { it.netMinor },
    expense = filter { it.type == EntryType.EXPENSE }.sumOf { it.netMinor },
)

private fun EntryFilter.matches(entry: Entry, category: Category?): Boolean {
    val text = query.trim()
    return (type == null || entry.type == type) &&
        (categoryIds.isEmpty() || entry.categoryId in categoryIds) &&
        (text.isEmpty() || entry.note.contains(text, ignoreCase = true) ||
            category?.name.orEmpty().contains(text, ignoreCase = true))
}

private val newestFirst = compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt }

private val EntrySort.comparator: Comparator<Entry>
    get() = when (this) {
        EntrySort.NEWEST -> newestFirst
        EntrySort.OLDEST -> newestFirst.reversed()
        EntrySort.LARGEST -> compareByDescending<Entry> { it.amountMinor }.then(newestFirst)
        EntrySort.SMALLEST -> compareBy<Entry> { it.amountMinor }.then(newestFirst)
    }

/**
 * Shares are within a type, so expense shares add up to 1 and so do income shares. A category whose
 * refunds outweigh its entries has no share.
 */
private fun List<Entry>.byCategory(): List<CategoryTotal> {
    val amounts = groupBy { it.type to it.categoryId }.mapValues { (_, items) -> items.sumOf { it.netMinor } }
    return amounts
        .map { (key, amount) ->
            val (type, categoryId) = key
            val whole = amounts.filter { it.key.first == type && it.value > 0 }.values.sum()
            CategoryTotal(categoryId, type, amount, if (amount > 0) amount.toFloat() / whole else 0f)
        }
        .sortedWith(compareBy<CategoryTotal> { it.type }.thenByDescending { it.amount })
}

/** A year is split by month and a month by day. Sorting by amount gives one flat list. */
private fun List<Entry>.grouped(unit: PeriodUnit, sort: EntrySort): List<EntryGroup> {
    if (isEmpty()) return emptyList()
    if (sort == EntrySort.LARGEST || sort == EntrySort.SMALLEST) {
        return listOf(EntryGroup(null, totals(), this))
    }
    val groupUnit = if (unit == PeriodUnit.YEAR) PeriodUnit.MONTH else PeriodUnit.DAY
    return groupBy { Period(groupUnit, it.date).start }
        .map { (start: LocalDate, items) -> EntryGroup(Period(groupUnit, start), items.totals(), items) }
}
