package app.fingram.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.fingram.R
import app.fingram.core.Period
import app.fingram.core.PeriodUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter

fun fullDate(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMM yyyy"))

@Composable
fun periodTitle(period: Period, today: LocalDate): String = when (period.unit) {
    PeriodUnit.DAY -> when (period.anchor) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> period.anchor.format(
            DateTimeFormatter.ofPattern(if (period.anchor.year == today.year) "EEE, d MMMM" else "EEE, d MMM yyyy"),
        )
    }
    PeriodUnit.MONTH -> period.anchor.format(DateTimeFormatter.ofPattern("LLLL yyyy"))
        .replaceFirstChar { it.titlecase() }
    PeriodUnit.YEAR -> period.anchor.year.toString()
}
