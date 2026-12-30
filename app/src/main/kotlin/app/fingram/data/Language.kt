package app.fingram.data

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import app.fingram.R
import java.util.Locale

/** [SYSTEM] follows the phone. */
enum class AppLanguage(val code: String?) { SYSTEM(null), ENGLISH("en"), RUSSIAN("ru") }

private val translated = AppLanguage.entries.mapNotNull { it.code }

/**
 * The language to show, with the phone's region where possible, because that decides things like the
 * first day of the week. A phone in Kazakh with Russian as its second language gets Russian. This is
 * worked out here because Android would settle for Kazakh, which only the libraries have, and the
 * app's own text would then be in English.
 */
fun appLocale(choice: AppLanguage, phone: LocaleList): Locale {
    val locales = (0 until phone.size()).map { phone[it] }
    val code = choice.code ?: locales.map { it.language }.find { it in translated } ?: "en"
    return locales.find { it.language == code }
        ?: Locale.Builder().setLanguage(code).setRegion(locales.firstOrNull()?.country.orEmpty()).build()
}

/** Changes the language of a context and nothing else. */
fun Context.languageOverride(choice: AppLanguage) = Configuration().apply {
    fontScale = 0f // Zero keeps the phone's font size, while the default of 1 would replace it.
    setLocale(appLocale(choice, this@languageOverride.resources.configuration.locales))
}

internal fun builtInNames(resources: Resources): Map<String, String> = mapOf(
    "groceries" to R.string.category_groceries,
    "eating_out" to R.string.category_eating_out,
    "transport" to R.string.category_transport,
    "home" to R.string.category_home,
    "bills" to R.string.category_bills,
    "health" to R.string.category_health,
    "clothes" to R.string.category_clothes,
    "fun" to R.string.category_fun,
    "education" to R.string.category_education,
    "gifts" to R.string.category_gifts,
    "travel" to R.string.category_travel,
    "other_expense" to R.string.category_other_expense,
    "salary" to R.string.category_salary,
    "side_job" to R.string.category_side_job,
    "gift_income" to R.string.category_gift_income,
    "interest" to R.string.category_interest,
    "refund" to R.string.category_refund,
    "other_income" to R.string.category_other_income,
).mapValues { resources.getString(it.value) }
