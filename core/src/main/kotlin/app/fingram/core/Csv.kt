package app.fingram.core

data class CsvLabels(val header: List<String>, val expense: String, val income: String, val refund: String)

/**
 * A table for spreadsheet apps, oldest entry first. Money out is negative, so the amounts add up to
 * the balance. With [decimalComma], columns are split by semicolons, which is what spreadsheet apps
 * expect in countries that write 1,50.
 */
fun toCsv(
    entries: List<Entry>,
    categories: Map<String, Category>,
    currency: Currency,
    labels: CsvLabels,
    decimalComma: Boolean,
): String {
    val separator = if (decimalComma) ";" else ","
    val rows = entries.sortedWith(compareBy<Entry> { it.date }.thenBy { it.createdAt }).map { entry ->
        val type = if (entry.type == EntryType.INCOME) labels.income else labels.expense
        val amount = Money.toInput(kotlin.math.abs(entry.balanceMinor))
            .let { if (entry.balanceMinor < 0) "-$it" else it }
            .let { if (decimalComma) it.replace('.', ',') else it }
        listOf(
            entry.date.toString(),
            if (entry.isRefund) "$type (${labels.refund})" else type,
            categories[entry.categoryId]?.name.orEmpty(),
            amount,
            currency.name,
            entry.note,
        )
    }
    // The leading mark makes Excel read the file as UTF-8.
    return "\uFEFF" + (listOf(labels.header) + rows).joinToString("") { row ->
        row.joinToString(separator) { quote(it, separator) } + "\r\n"
    }
}

private fun quote(cell: String, separator: String): String =
    if (cell.any { it == '"' || it == '\n' || it == '\r' } || separator in cell) {
        "\"${cell.replace("\"", "\"\"")}\""
    } else {
        cell
    }
