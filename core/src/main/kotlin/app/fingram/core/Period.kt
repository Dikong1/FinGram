package app.fingram.core

import java.time.LocalDate

enum class PeriodUnit { DAY, MONTH, YEAR }

/** The day, month or year that contains [anchor]. */
data class Period(val unit: PeriodUnit, val anchor: LocalDate) {
    val start: LocalDate
        get() = when (unit) {
            PeriodUnit.DAY -> anchor
            PeriodUnit.MONTH -> anchor.withDayOfMonth(1)
            PeriodUnit.YEAR -> anchor.withDayOfYear(1)
        }

    val endInclusive: LocalDate
        get() = when (unit) {
            PeriodUnit.DAY -> anchor
            PeriodUnit.MONTH -> anchor.withDayOfMonth(anchor.lengthOfMonth())
            PeriodUnit.YEAR -> anchor.withDayOfYear(anchor.lengthOfYear())
        }

    operator fun contains(date: LocalDate): Boolean = date in start..endInclusive

    fun shift(by: Long): Period = copy(
        anchor = when (unit) {
            PeriodUnit.DAY -> anchor.plusDays(by)
            PeriodUnit.MONTH -> start.plusMonths(by)
            PeriodUnit.YEAR -> start.plusYears(by)
        },
    )
}
