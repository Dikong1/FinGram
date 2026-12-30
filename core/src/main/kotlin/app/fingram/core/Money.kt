package app.fingram.core

import java.math.BigDecimal

enum class Currency(val symbol: String, val symbolFirst: Boolean) {
    KZT("₸", false),
    USD("$", true),
    EUR("€", false),
    RUB("₽", false),
}

/** How numbers are written in one language. */
enum class NumberStyle(val decimal: Char, val thousand: String, val million: String, val billion: String) {
    ENGLISH('.', "K", "M", "B"),
    RUSSIAN(',', "\u00A0тыс", "\u00A0млн", "\u00A0млрд"),
}

object Money {
    private const val MAX_WHOLE_DIGITS = 12
    const val MAX_MINOR = 99_999_999_999_999L
    private const val NBSP = '\u00A0'
    private val pattern = Regex("""\d{1,$MAX_WHOLE_DIGITS}([.,]\d{0,2})?|[.,]\d{1,2}""")

    /** Reads a positive amount such as `1 250,50`. Returns null when it is not one. */
    fun parse(text: String): Long? {
        val compact = text.filterNot { it.isWhitespace() || it == NBSP }
        if (!pattern.matches(compact)) return null
        val number = compact.replace(',', '.').trimEnd('.').let { if (it.startsWith(".")) "0$it" else it }
        return BigDecimal(number).movePointRight(2).toLong().takeIf { it > 0 }
    }

    /** Text for an input field: no grouping and no symbol. */
    fun toInput(minor: Long): String {
        val cents = minor % 100
        return if (cents == 0L) "${minor / 100}" else "${minor / 100}.${cents.toString().padStart(2, '0')}"
    }

    /** A short, rounded form for chart scales: 950, 1.5K, 20K, 3M. */
    fun compact(minor: Long, style: NumberStyle = NumberStyle.ENGLISH): String {
        val whole = kotlin.math.abs(minor) / 100
        val (divisor, suffix) = when {
            whole >= 1_000_000_000 -> 1_000_000_000L to style.billion
            whole >= 1_000_000 -> 1_000_000L to style.million
            whole >= 1_000 -> 1_000L to style.thousand
            else -> 1L to ""
        }
        val tenths = (whole * 10 + divisor / 2) / divisor
        val number = if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}${style.decimal}${tenths % 10}"
        return (if (minor < 0) "−" else "") + number + suffix
    }

    /** For example +8.3%, −40% or >999%. */
    fun percent(value: Double, style: NumberStyle = NumberStyle.ENGLISH): String {
        val abs = kotlin.math.abs(value)
        val sign = if (value > 0) "+" else if (value < 0) "−" else ""
        if (abs >= 1000) return "$sign>999%"
        val tenths = kotlin.math.round(abs * 10).toLong()
        if (tenths == 0L && value != 0.0) return "$sign<0${style.decimal}1%"
        return if (tenths < 100 && tenths % 10 != 0L) "$sign${tenths / 10}${style.decimal}${tenths % 10}%"
        else "$sign${kotlin.math.round(abs).toLong()}%"
    }

    fun format(minor: Long, currency: Currency, style: NumberStyle = NumberStyle.ENGLISH): String {
        val abs = kotlin.math.abs(minor)
        val whole = (abs / 100).toString().reversed().chunked(3).joinToString(NBSP.toString()).reversed()
        val cents = (abs % 100).let { if (it == 0L) "" else style.decimal + it.toString().padStart(2, '0') }
        val number = whole + cents
        val sign = if (minor < 0) "−" else ""
        return sign + if (currency.symbolFirst) currency.symbol + number else "$number$NBSP${currency.symbol}"
    }
}
