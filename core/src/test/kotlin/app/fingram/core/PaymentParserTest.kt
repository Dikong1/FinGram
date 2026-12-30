package app.fingram.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** The samples marked "real" are from the public github.com/zenmoney/sms-formats collection. */
class PaymentParserTest {
    private val kaspi = "kz.kaspi.mobile"
    private val freedom = "kz.bankffin.app"

    /** Samples are written as "text ║ title", like in that collection. */
    private fun read(app: String, sample: String, currency: Currency = Currency.KZT) =
        PaymentParser.parse(app, sample.substringAfter("║", "").trim(), sample.substringBefore("║").trim(), currency)

    private fun check(app: String, sample: String, expected: String) {
        val actual = when (val r = read(app, sample)) {
            ParsedNotice.Ignored -> "ignored"
            is ParsedNotice.Money -> listOfNotNull(
                if (r.type == EntryType.INCOME) "income" else "expense",
                "refund".takeIf { r.refund },
                r.amountMinor?.let(Money::toInput) ?: "?",
                "[${r.merchant}]",
                "unsure".takeIf { !r.sure },
                "provisional".takeIf { r.provisional },
            ).joinToString(" ")
        }
        assertEquals(sample, expected, actual)
    }

    @Test fun `kaspi purchases - real`() {
        check(kaspi, "Покупка: 19 500 ₸ ASTYKZHAN-KOSTANAY LTD Доступно: 110 995,66 ₸ ║ Kaspi Gold", "expense 19500 [ASTYKZHAN-KOSTANAY LTD]")
        check(kaspi, "Покупка: 9621т A-STORE HYPERMARKET KA Доступно: 9710,87т", "expense 9621 [A-STORE HYPERMARKET KA]")
        check(kaspi, "Сатып алу: 1 080 ₸ UBER Қалғаны: 124 754,82 ₸ ║", "expense 1080 [UBER]")
        check(kaspi, "Покупка: 12,96 HK$ (764,92 ₸) PinDuoDuo Доступно: 71 594,29 ₸ ║ Kaspi Gold", "expense 764.92 [PinDuoDuo]")
        check(kaspi, "Банк продавца обрабатывает вашу покупку Покупка: 200 ₸ ONESHOT Доступно: 61 543,45 ₸ ║ Kaspi Gold", "expense 200 [ONESHOT] provisional")
        check(kaspi, "Оплата: 1 995 ₸ За годовое обслуживание Доступно: 8 385 ₸ ║ Kaspi Gold", "expense 1995 [За годовое обслуживание]")
        check(kaspi, "Покупка: 3500т\nДоступно: 6318.18т\nДетали: TOO 2Day Telecom на www.kaspi.kz", "expense 3500 [TOO 2Day Telecom на www.kaspi.kz]")
    }

    @Test fun `kaspi money in and refunds - real`() {
        check(kaspi, "Пополнение: 40 000 ₸ Гүлнұр А. ║ Kaspi Gold", "income 40000 [Гүлнұр А]")
        check(kaspi, "Толықтыру: 105 000 ₸ Тұрар Б. ║ Kaspi Gold", "income 105000 [Тұрар Б]")
        check(kaspi, "Отмена покупка: 19 500 ₸ ASTYKZHAN-KOSTANAY LTD Доступно: 110 995,66 ₸", "expense refund 19500 [ASTYKZHAN-KOSTANAY LTD]")
        check(kaspi, "Возврат суммы: 353 ₸ Магазин на Kaspi.kz Доступно: 11 632,77 ₸ ║ Kaspi Gold", "expense refund 353 [Магазин на Kaspi.kz]")
        check(kaspi, "Kaspi Депозит D-003 Проценты за январь: +262,70 ₸ На Депозите: 74 301,13 ₸ ║ Kaspi Депозит", "income 262.70 []")
    }

    @Test fun `kaspi things that need a decision - real`() {
        check(kaspi, "Пополнение: 60 000т С карты другого банка Доступно: 73 864т", "income 60000 [С карты другого банка] unsure")
        check(kaspi, "Снятие: 5 000 ₸ В Kaspi Банкомате ║ Kaspi Gold", "expense 5000 [В Kaspi Банкомате] unsure")
        check(kaspi, "Задолженность частично погашена 4 888 ₸ Доступно: 205 000 ₸ ║ Kaspi Red", "expense 4888 [] unsure")
    }

    @Test fun `kaspi messages that are not payments - real`() {
        listOf(
            "Пополнение: 40 000т С Kaspi Депозита  Доступно: 49 602,92т",
            "Kaspi Депозит D-010 Пополнение: 187,85 ₸ С Kaspi Gold На Депозите: 417 180 ₸",
            "Акция: 3% Начислено: 78,72 Б Доступно: 236,62 Б ║ Kaspi Бонус",
            "Код:1234 Вы переводите 20 000KZT. НИКОМУ НЕ ГОВОРИТЕ КОД!",
            "<#>Вы переводите 3 000₸ на Kaspi.kz.  Код:1016 CvKgcikChiJ",
            "Срок действия вашей карты Kaspi Gold истекает 31 мая. ║ Kaspi Gold",
            "Ваша заявка одобрена. Заказ будет доставлен в Kaspi Postomat 5 мая ║ Магазин на Kaspi.kz",
            "Квитанция оплачена ║ Платежи",
        ).forEach { check(kaspi, it, "ignored") }
    }

    @Test fun `freedom - real`() {
        check(freedom, "-15 000 ₸✉️ Бай бол! Доступно 76 552,45 ₸ Списано с Freedom **5275 ║ Перевод Еламан Б.", "expense 15000 [Еламан Б]")
        check(freedom, "Платеж 100.00 KZT, по карте 5269********8264 в терминале BANKFFIN,ASTANA KZ 29.04.23 17:24:28 остаток по карте 32 140.85 KZT ║ BANKFFIN", "expense 100 [BANKFFIN,ASTANA KZ]")
        check(freedom, "Списание 4 500.00 KZT, KZ675*747KZT, 20.02.23 16:08:11, остаток 29 114.40 KZT ║ BANKFFIN", "expense 4500 []")
        check(freedom, "+911 548 ₸✉️ МАТЕРИАЛЬНАЯ ПОМОЩЬ Доступно 5 541 986,43 ₸ Пополнено Deposit **2512 ║ Пополнение от Эмин Е.", "income 911548 [Эмин Е]")
        check(freedom, "+11 ₸ WILDBERRIES,ALMATYKZ Доступно 16 597,93 ₸ Пополнено Freedom **4208 ║ Возврат WILDBERRIES,ALMATYKZ", "expense refund 11 [WILDBERRIES,ALMATYKZ]")
        check(freedom, "-10 000 ₸ Доступно 1 273 976,37 ₸ Deposit Card **3646 ║ Снятие в банкомате", "expense 10000 [] unsure")
        check(freedom, "-4 000 ₸ Доступно 539,86 ₸ Списано с Deposit **0647 ║ Перевод на карту другого банка", "expense 4000 [] unsure")
        check(freedom, "+15 000 ₸ Доступно 24 554,01 ₸ Пополнено Freedom **5275 ║ Пополнение с карты другого банка", "income 15000 [] unsure")
        check(freedom, "-12 467 ₸ Вы внесли платеж по кредиту ║ Оплата принята", "expense 12467 [Вы внесли платеж по кредиту] unsure")
        check(freedom, "+21 Dh BOLT,DubaiAE Доступно 17 766,64 ₸ Пополнено SuperCard **2524 ║ Возврат BOLT,DubaiAE", "expense refund ? [BOLT,DubaiAE] unsure")
        listOf(
            "+100 ₸ Доступно 1 991,53 ₸ Пополнено Deposit **0647 ║ Перевод между своими счетами",
            "+55,84 ₸ FRPAY*ARBUZ.KZ ║ Кешбэк за покупку",
            "YANDEX.EDA —63,29 ₸ ║ Отмена кешбэка",
            "Код 828144. НИКОМУ НЕ СООБЩАЙТЕ КОД! Оплата в FFPAY*4SLOVO.KZ на сумму 68580.75 KZT. ║ Freedom",
            "Перейдите по кнопке ниже, чтобы скачать выписку по карте Super Card **7628 ║ Выписка готова",
        ).forEach { check(freedom, it, "ignored") }
    }

    @Test fun `google wallet`() {
        val app = PaymentParser.GOOGLE_WALLET
        check(app, "KZT 1,350.00 with Visa ••1234 ║ MAGNUM", "expense 1350 [MAGNUM]")
        check(app, "1 350,00 ₸ с картой Visa ••1234 ║ MAGNUM 131", "expense 1350 [MAGNUM 131]")
        check(app, "HUF 958.00 with VISA Classic ••8061 ║ TESCO 44081 O:NKISZOLG", "expense ? [TESCO 44081 O:NKISZOLG] unsure")
        check(app, "Your boarding pass is ready ║ Flight KC 101", "ignored")
        check(app, "KZT 1,350.00 with Visa ••1234 was declined ║ MAGNUM", "ignored")
        assertEquals(1250L, (read(app, "EUR 12.50 with Visa 0392 ║ Carrefour", Currency.EUR) as ParsedNotice.Money).amountMinor)
    }

    @Test fun `made up adverts, declines and unknown wording`() {
        check(kaspi, "Скидка до 50 000 ₸ на смартфоны ║ Kaspi.kz", "ignored")
        check(kaspi, "Недостаточно средств. Покупка: 5 000 ₸ MAGNUM ║ Kaspi Gold", "ignored")
        check(kaspi, "С вас удержано 700 ₸ ║ Kaspi Gold", "expense 700 [] unsure")
        check(freedom, "Привет! ║ Freedom", "ignored")
    }
}
