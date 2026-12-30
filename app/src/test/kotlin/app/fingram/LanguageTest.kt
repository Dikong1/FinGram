package app.fingram

import android.net.Uri
import android.os.LocaleList
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import app.fingram.core.BackupFile
import app.fingram.core.CsvLabels
import app.fingram.core.EntryType
import app.fingram.core.Pending
import app.fingram.core.planImport
import app.fingram.data.AppLanguage
import app.fingram.data.SeedCategories
import app.fingram.data.appLocale
import app.fingram.ui.MainViewModel
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element

/** Every text exists in both languages, with the same values put into it. */
class TranslationTest {
    private fun texts(folder: String): Map<String, List<String>> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/$folder/strings.xml")).documentElement
        val nodes = root.childNodes
        return (0 until nodes.length).map { nodes.item(it) }.filterIsInstance<Element>()
            .filter { it.getAttribute("translatable") != "false" }
            .associate { element ->
                val items = element.getElementsByTagName("item")
                element.getAttribute("name") to
                    if (items.length == 0) listOf(element.textContent) else (0 until items.length).map { items.item(it).textContent }
            }
    }

    @Test fun everyTextIsTranslated() {
        val english = texts("values")
        val russian = texts("values-ru")
        assertEquals(english.keys, russian.keys)
        val value = Regex("""%\d\$[sd]""")
        for ((name, items) in russian) {
            val expected = value.findAll(english.getValue(name).last()).map { it.value }.toSet()
            for (text in items) {
                assertEquals(name, expected, value.findAll(text).map { it.value }.toSet())
                assertTrue("$name: $text", text.any { it in 'а'..'я' || it in 'А'..'Я' })
            }
        }
        assertEquals(SeedCategories.names, SeedCategories.names.mapValues { english.getValue("category_${it.key}").single() })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLocaleTest {
    private fun system(phone: String) = appLocale(AppLanguage.SYSTEM, LocaleList.forLanguageTags(phone)).toLanguageTag()

    @Test fun phoneLanguageAndChoice() {
        assertEquals("ru-RU", system("ru-RU,en-US"))
        assertEquals("en-GB", system("en-GB,ru-RU"))
        assertEquals("ru-KZ", system("kk-KZ,ru-KZ"))
        assertEquals("en-DE", system("de-DE"))
        assertEquals("ru-US", appLocale(AppLanguage.RUSSIAN, LocaleList.forLanguageTags("en-US")).toLanguageTag())
        assertEquals("en-KZ", appLocale(AppLanguage.ENGLISH, LocaleList.forLanguageTags("ru-KZ")).toLanguageTag())
    }
}

abstract class RussianTest(private val device: String = "ru") : AppTest() {
    /** Names that are the same in both languages, and words that the tests put in themselves. */
    private val names = Regex(
        "FinGram|Android|English|AMOLED|CSV|Excel|Google Wallet|Google|Kaspi.kz|Freedom Bank|KZT|USD|EUR|RUB|Allow restricted settings|" +
            "MAGNUM|Magnum|Netflix|com.google.android.apps.walletnfcrel|kz.kaspi.mobile|Coffee",
    )

    /** Fails when any text or label on the screen is still in English. */
    protected fun assertRussian(screen: String) {
        shot("$device-$screen")
        val texts = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        assertTrue(texts.any { text -> text.any { it in 'а'..'я' } })
        assertEquals(screen, emptyList<String>(), texts.filter { Regex("[A-Za-z]{2,}").containsMatchIn(it.replace(names, "")) })
    }

    protected fun walkThroughScreens() {
        waitText("Продукты")
        assertRussian("month")
        rule.onNodeWithText("Год").performClick()
        assertRussian("year")
        rule.onNodeWithText("День").performClick()
        rule.onNodeWithContentDescription("Предыдущий период").performClick()
        rule.onNodeWithContentDescription("Предыдущий период").performClick()
        assertRussian("day")
        rule.onNodeWithText("Месяц").performClick()

        rule.onNodeWithContentDescription("Добавить расход").performClick()
        assertRussian("new")
        rule.onNodeWithContentDescription("Отмена").performClick()
        rule.onNodeWithTag("history").performScrollToNode(hasText("Magnum", substring = true))
        rule.onNodeWithText("Magnum", substring = true).performClick()
        rule.onNodeWithText("Возврат").performClick()
        rule.onNodeWithTag("amount").performTextReplacement("99999")
        assertRussian("refund")
        rule.onNodeWithContentDescription("Отмена").performClick()

        rule.onNodeWithContentDescription("Аналитика").performClick()
        waitText("Для сравнения")
        assertRussian("analytics")
        rule.onNodeWithText("Самые большие изменения по категориям").performScrollTo()
        assertRussian("analytics-changes")
        rule.onNodeWithContentDescription("Назад").performClick()

        rule.onNodeWithContentDescription("Настройки").performClick()
        assertRussian("settings")
        rule.onNodeWithTag("settings").performScrollToNode(hasText("Сохранить как таблицу"))
        assertRussian("settings-2")
        rule.onNodeWithTag("settings").performScrollToNode(hasText("Автозаписи"))
        rule.onNodeWithText("Автозаписи").performClick()
        rule.onNodeWithText("Искать платежи в уведомлениях").performClick()
        assertRussian("auto")
        rule.onNodeWithContentDescription("Назад").performClick()
        rule.onNodeWithContentDescription("Назад").performClick()

        val app = rule.activity.application as FinGramApp
        runBlocking {
            for (i in 1..2) {
                val time = System.currentTimeMillis() - i * 60_000L
                app.inbox.restore(
                    Pending(
                        id = "p$i", type = EntryType.EXPENSE, refund = false, amountMinor = if (i == 1) 1_234_550L else null,
                        merchant = if (i == 1) "Netflix" else "", time = time, sure = i == 1,
                        sources = setOf("kz.kaspi.mobile"), provisional = false, text = "С вас удержано",
                    ),
                )
            }
        }
        waitText("2 платежа ждут проверки")
        assertRussian("banner")
        rule.onNodeWithText("2 платежа ждут проверки").performClick()
        waitText("Netflix")
        assertRussian("review")
        rule.onNodeWithContentDescription("Назад").performClick()
    }

    /** For what is not on the screen. */
    protected fun waitFor(condition: () -> Boolean) = rule.waitUntil(10_000) {
        rule.waitForIdle()
        condition()
    }

    protected fun seedRussian() = seed(
        entry("a", 1_234_567, "groceries", today, "Magnum").copy(amountMinor = 123_456_750),
        entry("b", 1_300, "eating_out", today),
        entry("c", 45_000_000, "salary", today, income = true),
        entry("d", 2_000_000, "groceries", today.minusMonths(1).withDayOfMonth(1)),
        entry("e", 9_000, "bills", today),
    )
}

/** The phone is in English, and Russian is chosen in the app. */
class ChooseRussianTest : RussianTest() {
    @Test fun switchingLanguageKeepsCategoriesAndEntries() {
        val viewModel = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        val repository = (rule.activity.application as FinGramApp).repository
        seedRussian()
        waitText("Eating out")
        fun category(id: String) = viewModel.state.value.categoriesById.getValue(id)
        viewModel.saveCategory(category("transport").copy(name = "Taxi"))
        viewModel.saveCategory(category("fun").copy(name = "Развлечения"))
        viewModel.addCategory("Coffee", "☕", EntryType.EXPENSE)
        waitFor { viewModel.state.value.categories.any { it.name == "Coffee" } && category("fun").name == "Развлечения" }
        val englishBackup = runBlocking { repository.snapshot() }

        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithTag("settings").performScrollToNode(hasText("Русский"))
        rule.onNodeWithText("Русский").performClick()
        // Still on the settings screen, now in Russian.
        waitText("Настройки")
        waitText("Язык")
        rule.onNodeWithContentDescription("Назад").performClick()
        waitText("Кафе и рестораны")
        assertEquals("Taxi", category("transport").name)
        assertEquals("Coffee", viewModel.state.value.categories.last().name)

        // Only the emoji is changed, so the names go on following the language, or being the user's.
        viewModel.saveCategory(category("groceries").copy(emoji = "🧀"))
        viewModel.saveCategory(category("fun").copy(emoji = "🎲"))
        waitFor { category("groceries").emoji == "🧀" && category("fun").emoji == "🎲" }

        // Backups are the same in both languages, so nothing is there twice after an import.
        val russianBackup = runBlocking { repository.snapshot() }
        assertEquals(englishBackup.categories.map { it.id to it.name }, russianBackup.categories.map { it.id to it.name })
        val plan = planImport(BackupFile.read(BackupFile.write(englishBackup)), russianBackup.categories, russianBackup.entries)
        assertEquals(0, plan.entries.size + plan.categories.size + plan.skipped)

        val csv = File.createTempFile("export", ".csv")
        rule.onNodeWithContentDescription("Поиск по заметкам и категориям").performClick()
        rule.onNodeWithTag("search").performTextReplacement("кафе")
        waitBalance("−1 300 ₸")
        rule.onNodeWithTag("search").performTextReplacement("")
        waitBalance("43 755 132,50 ₸")
        viewModel.exportCsv(Uri.fromFile(csv), CsvLabels(listOf("Дата"), "Расход", "Доход", "возврат"))
        waitFor { "Кафе и рестораны" in csv.readText() }

        rule.onNodeWithContentDescription("Настройки").performClick()
        rule.onNodeWithTag("settings").performScrollToNode(hasText("English"))
        rule.onNodeWithText("English").performClick()
        waitText("Settings")
        rule.onNodeWithContentDescription("Back").performClick()
        waitText("Eating out")
        waitBalance("43 755 132.50 ₸")
        assertEquals("Groceries", category("groceries").name)
        assertEquals("Развлечения", category("fun").name)
        assertEquals(5, runBlocking { repository.snapshot() }.entries.size)
    }
}

/** The phone itself is in Russian. */
class RussianPhoneTest : RussianTest() {
    @Test @Config(qualifiers = "ru-rKZ-w393dp-h852dp-420dpi") fun everyScreenIsRussian() {
        seedRussian()
        walkThroughScreens()
    }
}

/** A narrow phone with a large font. */
class RussianSmallPhoneTest : RussianTest("small") {
    @Test @Config(qualifiers = "ru-rRU-w340dp-h740dp-420dpi", fontScale = 1.3f) fun everyScreenIsRussian() {
        seedRussian()
        walkThroughScreens()
    }
}
