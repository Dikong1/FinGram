package app.fingram.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import app.fingram.R
import app.fingram.core.Currency
import app.fingram.core.Money
import app.fingram.core.NumberStyle
import app.fingram.core.Period
import app.fingram.core.PeriodUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAccessor

/** In the language of the app, which can differ from the phone's. */
@Composable
fun TemporalAccessor.text(pattern: String): String =
    DateTimeFormatter.ofPattern(pattern, LocalConfiguration.current.locales[0]).format(this)

val numberStyle: NumberStyle
    @Composable get() =
        if (LocalConfiguration.current.locales[0].language == "ru") NumberStyle.RUSSIAN else NumberStyle.ENGLISH

@Composable
fun money(minor: Long, currency: Currency): String = Money.format(minor, currency, numberStyle)

@Composable
fun fullDate(date: LocalDate): String = date.text("d MMM yyyy")

@Composable
fun periodTitle(period: Period, today: LocalDate): String = when (period.unit) {
    PeriodUnit.DAY -> when (period.anchor) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> period.anchor.text(if (period.anchor.year == today.year) "EEE, d MMMM" else "EEE, d MMM yyyy")
            .replaceFirstChar { it.titlecase() }
    }
    PeriodUnit.MONTH -> period.anchor.text("LLLL yyyy").replaceFirstChar { it.titlecase() }
    PeriodUnit.YEAR -> period.anchor.year.toString()
}
