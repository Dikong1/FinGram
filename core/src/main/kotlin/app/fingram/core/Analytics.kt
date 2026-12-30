package app.fingram.core

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.pow

/** How an amount moved from one stretch of time to another. */
data class Change(val current: Long, val previous: Long) {
    val delta: Long get() = current - previous

    /** Null when there was nothing to compare with, because no percentage makes sense then. */
    val percent: Double? get() = if (previous > 0) delta * 100.0 / previous else null
}

/** One bar of the chart, and how it compares with the one before it. */
data class Bucket(val period: Period, val change: Change) {
    val amount: Long get() = change.current
}

data class CategoryChange(val categoryId: String, val type: EntryType, val change: Change)

/**
 * The dates to compare for a period. While a period is not over, only the same part of the previous
 * one counts: on 10 December, 1 to 10 December is compared with 1 to 10 November.
 */
data class Comparison(val current: ClosedRange<LocalDate>, val previous: ClosedRange<LocalDate>, val unfinished: Boolean)

fun compare(period: Period, today: LocalDate): Comparison {
    val before = period.shift(-1)
    val whole = Comparison(period.start..period.endInclusive, before.start..before.endInclusive, false)
    if (today !in period) return whole
    return when (period.unit) {
        // Entries have no time of day, so a part of yesterday can't be told apart.
        PeriodUnit.DAY -> whole.copy(unfinished = true)
        PeriodUnit.MONTH -> if (today == period.endInclusive) whole else Comparison(
            period.start..today,
            before.start..before.start.withDayOfMonth(minOf(today.dayOfMonth, before.start.lengthOfMonth())),
            true,
        )
        PeriodUnit.YEAR -> if (today == period.endInclusive) whole else Comparison(
            period.start..today, before.start..today.minusYears(1), true,
        )
    }
}

/** How many bars fit on a phone. */
val PeriodUnit.chartLength: Int
    get() = when (this) {
        PeriodUnit.DAY -> 14
        PeriodUnit.MONTH -> 12
        PeriodUnit.YEAR -> 6
    }

/** The periods in the chart: up to now when [selected] is recent enough, or else up to [selected]. */
fun chartPeriods(selected: Period, today: LocalDate): List<Period> {
    val length = selected.unit.chartLength
    val now = Period(selected.unit, today)
    val untilNow = List(length) { now.shift(it - length + 1L) }
    return if (untilNow.any { it.start == selected.start }) untilNow
    else List(length) { selected.shift(it - length + 1L) }
}

/** The amounts of one [type], and of one category when [categoryId] is given, for each period. */
fun buckets(
    entries: List<Entry>, type: EntryType, categoryId: String?, periods: List<Period>, today: LocalDate,
): List<Bucket> {
    val byDay = entries
        .filter { it.type == type && (categoryId == null || it.categoryId == categoryId) }
        .groupBy { it.date }
        .mapValues { (_, items) -> items.sumOf { it.netMinor } }
    fun sum(range: ClosedRange<LocalDate>) = byDay.entries.sumOf { (date, amount) -> if (date in range) amount else 0L }
    return periods.map {
        val comparison = compare(it, today)
        Bucket(it, Change(sum(comparison.current), sum(comparison.previous)))
    }
}

/** What changed in each category, biggest change first. */
fun categoryChanges(entries: List<Entry>, period: Period, today: LocalDate): List<CategoryChange> {
    val (current, previous) = compare(period, today)
    return entries.groupBy { it.type to it.categoryId }
        .map { (key, items) ->
            CategoryChange(
                key.second, key.first,
                Change(
                    items.sumOf { if (it.date in current) it.netMinor else 0 },
                    items.sumOf { if (it.date in previous) it.netMinor else 0 },
                ),
            )
        }
        .filter { it.change.delta != 0L }
        .sortedByDescending { abs(it.change.delta) }
}

/** The top of a chart's scale: a round number, whose half is round too, that is at least [value]. */
fun niceCeiling(value: Long): Long {
    if (value <= 2_000) return 2_000
    val tenth = 10.0.pow(value.toString().length - 2).toLong()
    return listOf(10, 12, 16, 20, 30, 40, 50, 60, 80, 100).first { it * tenth >= value } * tenth
}
