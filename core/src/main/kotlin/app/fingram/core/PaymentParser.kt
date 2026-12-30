package app.fingram.core

/** What a notification from a bank or wallet app says. */
sealed interface ParsedNotice {
    /** Not about money that moved: adverts, codes, declined payments, own transfers, cashback. */
    data object Ignored : ParsedNotice

    /**
     * Money that moved, or may have. When [sure] is false the wording was not recognised, or it is
     * something like a cash withdrawal that may not be an expense, and the user has to decide.
     */
    data class Money(
        val type: EntryType,
        /** Null when there is no amount in the app's currency. */
        val amountMinor: Long?,
        val merchant: String,
        val sure: Boolean,
        /** Money given back for a purchase. [type] is then the type of that purchase. */
        val refund: Boolean = false,
        /** The bank says that the same purchase will be reported again when it is final. */
        val provisional: Boolean = false,
    ) : ParsedNotice
}

/**
 * Reads payment notifications. The wording follows public samples of what Kaspi, Freedom Bank and
 * Google Wallet send, in Russian, Kazakh and English. Banks change it without notice, so anything
 * that mentions money in an unknown way is reported as not sure instead of being dropped or guessed.
 */
object PaymentParser {
    const val GOOGLE_WALLET = "com.google.android.apps.walletnfcrel"

    fun parse(packageName: String, title: String, text: String, currency: Currency): ParsedNotice {
        val head = title.clean()
        val body = text.clean()
        val all = "$head\n$body"
        if (oneTimeCode.containsMatchIn(all) || declined.containsMatchIn(all)) return ParsedNotice.Ignored
        return if (packageName == GOOGLE_WALLET) wallet(head, body, currency) else bank(head, body, currency)
    }

    /** Whether [text] says how much is left, which makes it different for every payment. */
    fun statesBalance(text: String): Boolean = balanceLeft.containsMatchIn(text)

    // "Carrefour" / "EUR 12.50 with Visa ••0392"
    private fun wallet(title: String, text: String, currency: Currency): ParsedNotice {
        val amounts = amountsIn(text)
        val first = amounts.firstOrNull() ?: return ParsedNotice.Ignored
        val minor = first.minorIn(currency)
        val refund = refundWord.containsMatchIn("$title\n$text")
        val sure = minor != null && first.range.first == 0 && title.isNotEmpty()
        return ParsedNotice.Money(EntryType.EXPENSE, minor, title.asMerchant(), sure, refund)
    }

    private fun bank(title: String, text: String, currency: Currency): ParsedNotice {
        val all = "$title\n$text"
        if (cashback.containsMatchIn(title) || cashback.find(text)?.range?.first == 0) return ParsedNotice.Ignored
        if (ownTransfer.containsMatchIn(all)) return ParsedNotice.Ignored

        // What is left on the card, and the fee, are amounts too, but not the one that was paid.
        val paidPart = text.substringBefore(balance)
        val amounts = amountsIn(paidPart).ifEmpty { amountsIn(title) }
        val first = amounts.firstOrNull() ?: return ParsedNotice.Ignored
        val minor = amounts.firstNotNullOfOrNull { it.minorIn(currency) }

        val statement = statement.find(paidPart)
        val refund = refundWord.containsMatchIn(title) || refundWord.containsMatchIn(paidPart)
        val incomeWord = income.containsMatchIn(all)
        val expenseWord = expense.containsMatchIn(all)
        val type = when {
            refund -> EntryType.EXPENSE
            first.sign == '-' -> EntryType.EXPENSE
            first.sign == '+' -> EntryType.INCOME
            incomeWord -> EntryType.INCOME
            else -> EntryType.EXPENSE
        }
        val recognised = statement != null || (first.sign != null && first.range.first <= 1)
        if (!recognised && !refund && !incomeWord && !expenseWord && advert.containsMatchIn(all)) {
            return ParsedNotice.Ignored
        }
        val deposit = "депозит" in all.lowercase() && !depositPayment.containsMatchIn(all)
        val sure = recognised && minor != null && !deposit && !undecided.containsMatchIn(all)
        return ParsedNotice.Money(
            type, minor, bankMerchant(title, text, paidPart, amounts), sure, refund,
            provisional = processing.containsMatchIn(all),
        )
    }

    private fun bankMerchant(title: String, text: String, paidPart: String, amounts: List<Amount>): String {
        // Freedom Bank: "-15 000 ₸ Доступно ..." / "Перевод Еламан Б."
        titleMerchant.find(title)?.let { return it.groupValues[1].asMerchant() }
        terminal.find(text)?.let { return it.groupValues[1].asMerchant() }
        // Kaspi: "Покупка: 1 080 ₸ UBER Доступно: ...", or the name after "Детали:"
        val afterAmount = paidPart.drop(amounts.lastOrNull { it.range.last < paidPart.length }?.let { it.range.last + 1 } ?: 0)
            .trim(' ', ')', '(', ',', '.', '\n').takeIf { amounts.isNotEmpty() && it.any(Char::isLetter) }
        val details = details.find(text)?.groupValues?.get(1)
        return (afterAmount ?: details ?: "").asMerchant()
    }

    private class Amount(val value: Long, val currency: String, val sign: Char?, val range: IntRange) {
        fun minorIn(wanted: Currency): Long? = value.takeIf { currency == wanted.name && it > 0 }
    }

    private fun amountsIn(text: String): List<Amount> = amount.findAll(text).mapNotNull { match ->
        val (before, numberAfter, number, after) = match.destructured
        val value = readNumber(numberAfter.ifEmpty { number }) ?: return@mapNotNull null
        val sign = text.take(match.range.first).trimEnd().lastOrNull()?.let {
            when (it) {
                '-', '−', '–', '—' -> '-'
                '+' -> '+'
                else -> null
            }
        }
        Amount(value, code(before.ifEmpty { after }), sign, match.range)
    }.toList()

    /** Reads `1 350,5`, `1,350.50` and `1.350`: a last group of one or two digits is the cents. */
    private fun readNumber(text: String): Long? {
        val cents = Regex("""[.,](\d{1,2})$""").find(text)
        val whole = text.take(cents?.range?.first ?: text.length).filter(Char::isDigit)
        if (whole.length !in 1..12) return null
        return whole.toLong() * 100 + (cents?.groupValues?.get(1)?.padEnd(2, '0')?.toLong() ?: 0)
    }

    private fun code(token: String): String = when (token.lowercase()) {
        "₸", "т", "тг", "тенге", "теңге", "kzt" -> "KZT"
        "$", "usd" -> "USD"
        "€", "eur" -> "EUR"
        "₽", "руб", "rub" -> "RUB"
        else -> token.uppercase()
    }

    private fun String.clean() = replace(Regex("[\\u00A0\\u202F\\u2009]"), " ").replace(Regex(" {2,}"), " ").trim()

    private fun String.asMerchant() =
        replace('\n', ' ').replace(Regex(" {2,}"), " ").trim(' ', ',', '.', ':', '║', '"').take(60)
            .let { if (it.any(Char::isLetterOrDigit) && !accountNumber.containsMatchIn(it)) it else "" }

    private fun String.substringBefore(pattern: Regex) = pattern.find(this)?.let { take(it.range.first) } ?: this

    private fun words(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private const val NUMBER = """\d{1,3}(?:[ .,]\d{3})+(?:[.,]\d{1,2})?(?!\d)|\d+(?:[.,]\d{1,2})?(?!\d)"""
    private const val CURRENCY = """₸|HK\$|\$|€|₽|£|(?:тенге|теңге|тг|руб|т)(?![а-яёa-z])|""" +
        """(?:KZT|USD|EUR|RUB|GBP|TRY|AED|Dh|CNY|HKD|UZS|KGS|GEL|THB|JPY|KRW|PLN|CZK|HUF|UAH|AZN|BYN|INR|IDR|MYR|VND|SGD|CHF|TJS|EGP)(?![A-Za-z])"""
    private val amount = words("""(?:(?<![A-Za-zА-Яа-я])($CURRENCY) ?($NUMBER))|(?<![\d*•])($NUMBER) ?($CURRENCY)""")

    private val oneTimeCode = words("""код\s*:?\s*\d{3,}|kod\s*:?\s*\d{3,}|не (?:говорите|сообщайте)|nikomu ne|one-time|verification code|\bOTP\b|растау коды""")
    private val declined = words("""отклон|недостаточно|превышен|отказано|не прош[её]л|не удалось|declined|insufficient|failed|prevyshen|қабылданбады|жеткіліксіз|жетпейді""")
    private val cashback = words("""кешб[эе]к|cashback|бонус|отмена кешб|акция""")
    private val ownTransfer = words("""между своими|своими счетами|own funds|(?<![а-яa-z])с kaspi (?:депозит|gold)|на кредитную карту|карты депозит|өз шоттар""")
    private val undecided = words("""снятие|snyatie|наличн|кредит|задолженн|погаш|другого банка|брокерск|внесено|оплата принята|kaspi red""")
    private val depositPayment = words("""процент|плат[её]ж|вознагражд""")
    private val advert = words("""скидк|рассрочк|розыгрыш|выигра|подар|одобрен|предложени|оформи|получите|успейте|до \d|sale|\boff\b|жеңілдік""")
    private val processing = words("""обрабатывает вашу покупку""")
    private val refundWord = words("""^отмена|отменен|возврат|\botmena|^refund|refunded|reversed|қайтару|қайтарыл""")
    private val income = words("""пополн|поступи|зачисл|получили|вознаграждени|процент|толықтыру|popolnen|received|зар[а-я]*плат|top-up""")
    private val expense = words("""покупк|оплат|плат[её]ж|списан|перевод|комисси|сатып алу|төлем|аудар|pokupka|platezh|spisanie|oplata|purchase|payment|paid""")
    private val balance = words("""доступно|остат|қалғаны|на депозите|комиссия:.*доступно|dostupno|ostatok|available|детали:""")
    private val balanceLeft = words("""(?:доступно|остаток[а-я ]*|қалғаны|на депозите|dostupno|ostatok|available[a-z ]*)\s*:?\s*\d""")
    private val statement = words("""(?:покупка|оплата|плат[её]ж|списание|перевод|комиссия|пополнение|толықтыру|сатып алу|төлем|аударым|снятие|проценты[^:]*|возврат[^:]*|pokupka|platezh|spisanie|popolnenie|на kaspi\.kz)\s*:?\s*[+-]?\s*(?=\d)""")
    private val titleMerchant = words("""^(?:покупка|оплата|перевод|возврат|пополнение от)\s+((?!принята|на карту|между|в банкомате|с карты|с брокер).+)""")
    private val terminal = words("""(?:в терминале|v terminale)\s+(.*?)(?:,? \d{2}[./-]\d{2}[./-]\d{2}|,? ostatok|,? остаток|$)""")
    private val accountNumber = words("""^KZ\d+\*""")
    private val details = words("""детали:\s*(.+)""")
}
