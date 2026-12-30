package app.fingram

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import app.fingram.core.CsvLabels
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.ui.MainViewModel
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Runs the real app on a simulated phone. Room and the main dispatcher keep state that does not
 * survive Robolectric replacing the Application, so each test class has one test and its own process
 * (see forkEvery in build.gradle.kts).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-420dpi")
abstract class AppTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    protected val today = LocalDate.now()

    protected fun seed(vararg entries: Entry) = runBlocking {
        val repository = (rule.activity.application as FinGramApp).repository
        entries.forEach { repository.save(it) }
    }

    protected fun entry(id: String, amount: Long, category: String, date: LocalDate, note: String = "", income: Boolean = false) =
        Entry(id, if (income) EntryType.INCOME else EntryType.EXPENSE, amount * 100, category, date, note, id.hashCode().toLong())

    protected fun waitText(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun waitGone(text: String) = rule.waitUntil(10_000) {
        rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty()
    }

    protected fun waitBalance(text: String) {
        rule.waitUntil(10_000) {
            rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "balance"))
                .fetchSemanticsNodes().any { n -> n.config[SemanticsProperties.Text].any { it.text == money(text) } }
        }
        rule.onNodeWithTag("balance").assertTextEquals(money(text))
    }

    protected fun money(text: String) = text.replace(' ', '\u00A0')

    protected fun shot(name: String): Bitmap {
        rule.waitForIdle()
        val dir = File(System.getProperty("screenshots")!!).apply { mkdirs() }
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(image)) }
        File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }
}

class EditingTest : AppTest() {
    @Test fun addEditDeleteAndUndo() {
        waitText("Nothing here yet")
        shot("empty")
        rule.onNodeWithContentDescription("Add expense").performClick()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithTag("amount").performTextInput("2 500,50")
        rule.onNodeWithText("Groceries", substring = true).performClick()
        rule.onNodeWithTag("note").performScrollTo().performTextInput("Magnum")
        shot("editor")
        rule.onNodeWithText("Save").performClick()
        waitText("Magnum")
        waitBalance("−2 500.50 ₸")

        rule.onNodeWithContentDescription("Add income").performClick()
        rule.onNodeWithTag("amount").performTextInput("10000")
        rule.onNodeWithText("Salary", substring = true).performClick()
        rule.onNodeWithText("Save").performClick()
        waitBalance("7 499.50 ₸")

        rule.onNodeWithTag("history").performScrollToNode(hasText("Magnum"))
        rule.onNodeWithText("Magnum").performClick()
        rule.onNodeWithTag("amount").performTextReplacement("3000")
        rule.onNodeWithText("Save").performClick()
        waitBalance("7 000 ₸")

        rule.onNodeWithTag("history").performScrollToNode(hasText("Magnum"))
        rule.onNodeWithText("Magnum").performClick()
        rule.onNodeWithContentDescription("Delete").performClick()
        waitBalance("10 000 ₸")
        rule.onNodeWithText("Undo").performClick()
        waitBalance("7 000 ₸")
    }
}

class HistoryTest : AppTest() {
    @Test fun historyPeriodsFiltersAndSorting() {
        val lastMonth = today.withDayOfMonth(1).minusDays(1)
        val lastYear = today.minusYears(1)
        seed(
            entry("a", 4_200, "groceries", today, "Magnum"),
            entry("b", 1_300, "transport", today, "Yandex Go"),
            entry("c", 450_000, "salary", today, income = true),
            entry("d", 6_000, "eating_out", today, "Dinner"),
            entry("e", 9_000, "bills", lastMonth, "Internet"),
            entry("f", 777, "fun", lastYear, "Old one"),
        )
        waitBalance("438 500 ₸")
        shot("month")

        rule.onNodeWithText("Day").performClick()
        waitBalance("438 500 ₸")
        shot("day")

        // The previous year (or month) must not leak in, whatever today's date is.
        rule.onNodeWithText("Year").performClick()
        waitBalance(if (lastMonth.year == today.year) "429 500 ₸" else "438 500 ₸")
        shot("year")
        rule.onNodeWithContentDescription("Previous").performClick()
        waitText("Old one")
        waitGone("Magnum")
        rule.onNodeWithText("Go to today").performClick()
        rule.onNodeWithText("Month").performClick()
        waitBalance("438 500 ₸")

        rule.onNodeWithTag("history").performScrollToNode(hasText("Dinner"))
        rule.onAllNodes(hasText("Expenses")).onFirst().performClick()
        waitBalance("−11 500 ₸")
        rule.onNodeWithText("Newest first").performClick()
        rule.onNodeWithText("Smallest first").performClick()
        waitText("Smallest first")
        shot("filtered")

        rule.onNodeWithContentDescription("Search notes and categories").performClick()
        rule.onNodeWithTag("search").performTextInput("yandex")
        waitBalance("−1 300 ₸")
        rule.onNodeWithText("Clear filters").performScrollTo().performClick()
        waitBalance("438 500 ₸")

        rule.onNodeWithText("Categories").performScrollTo().performClick()
        waitText("Side job")
        rule.onNode(hasText("🛒 Groceries") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performClick()
        waitText("Categories: 1")
        waitBalance("−4 200 ₸")
    }
}

/**
 * Adds and removes categories through the view model: Robolectric never becomes idle while a dialog
 * with a text field is open (a stock AlertDialog does the same), so the dialog can't be driven here.
 */
class SettingsTest : AppTest() {
    @Test fun settingsCurrencyAndCategories() {
        val viewModel = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        seed(entry("a", 100, "groceries", today, "Milk"))
        waitBalance("−100 ₸")
        rule.onNodeWithContentDescription("Settings").performClick()
        shot("settings")
        rule.onNodeWithText("$ USD").performClick()
        viewModel.removeCategory(viewModel.state.value.categories.first { it.name == "Groceries" })
        waitGone("Groceries")
        rule.onNodeWithContentDescription("Back").performClick()
        // The entry keeps the name of its removed category.
        waitBalance("−$100")
        rule.onNodeWithTag("history").performScrollToNode(hasText("Milk"))
        rule.onNodeWithText("Groceries").assertExists()

        rule.onNodeWithContentDescription("Add expense").performClick()
        viewModel.addCategory("Coffee", "☕", EntryType.EXPENSE)
        waitText("Coffee")
        rule.onNodeWithTag("amount").performTextInput("5")
        rule.onNodeWithText("Coffee", substring = true).performClick()
        rule.onNodeWithText("Save").performClick()
        waitBalance("−$105")
    }
}

class DarkThemeTest : AppTest() {
    @Test @Config(qualifiers = "+night") fun darkTheme() {
        seed(
            entry("a", 4_200, "groceries", today, "Magnum"),
            entry("c", 450_000, "salary", today, income = true),
        )
        waitBalance("445 800 ₸")
        shot("month-dark")
    }
}

class RotationTest : AppTest() {
    @Test fun typedTextSurvivesRotation() {
        rule.onNodeWithContentDescription("Add expense").performClick()
        rule.onNodeWithTag("amount").performTextInput("42")
        rule.activityRule.scenario.recreate()
        rule.onNode(hasSetTextAction() and hasText("42")).assertExists()
    }
}

class RefundTest : AppTest() {
    @Test fun partialThenFullRefund() {
        seed(entry("a", 10_000, "clothes", today, "Jacket"))
        waitBalance("−10 000 ₸")
        openJacket()
        rule.onNodeWithText("Refund").performClick()
        shot("refund")
        rule.onNodeWithText("Partial").performClick()
        rule.onNodeWithTag("amount").performTextInput("10001")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithTag("amount").performTextReplacement("4000")
        rule.onNodeWithText("Save").performClick()
        waitBalance("−6 000 ₸")
        rule.onNodeWithTag("history").performScrollToNode(hasText("Refunded", substring = true))
        shot("refunded")

        // The rest is offered next, and the entry can't shrink below what was refunded.
        openJacket()
        rule.onNodeWithTag("amount").performTextReplacement("3999")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithTag("amount").performTextReplacement("10000")
        rule.onNodeWithText("Refund").performClick()
        waitText("Full: " + money("6 000 ₸"))
        rule.onNodeWithText("Save").performClick()
        waitBalance("0 ₸")
        openJacket()
        rule.onAllNodesWithText("Refund").fetchSemanticsNodes().let { check(it.isEmpty()) }

        // Deleting the entry takes its refunds along, and undo brings all of them back.
        rule.onNodeWithContentDescription("Delete").performClick()
        waitText("Nothing here yet")
        rule.onNodeWithText("Undo").performClick()
        waitText("Refunded")
        waitBalance("0 ₸")
    }

    private fun openJacket() {
        waitText("Jacket")
        rule.onNodeWithTag("history").performScrollToNode(hasText("Jacket", substring = true))
        rule.onNodeWithText("Jacket", substring = true).performClick()
    }
}

class BackupTest : AppTest() {
    @Test fun exportThenImport() {
        val viewModel = ViewModelProvider(rule.activity)[MainViewModel::class.java]
        val file = File.createTempFile("backup", ".json")
        val uri = Uri.fromFile(file)
        seed(
            entry("a", 5_000, "clothes", today, "Shoes"),
            entry("b", 2_000, "clothes", today).copy(refundOf = "a"),
        )
        waitBalance("−3 000 ₸")
        rule.onNodeWithContentDescription("Settings").performClick()
        viewModel.exportBackup(uri)
        waitText("File saved")
        viewModel.exportCsv(Uri.fromFile(File(file.path + ".csv")), CsvLabels(listOf("Date"), "Expense", "Income", "refund"))
        rule.waitUntil(10_000) { File(file.path + ".csv").let { it.exists() && "Shoes" in it.readText() } }

        viewModel.readBackup(uri)
        waitText("already on this phone")

        viewModel.delete(entry("a", 5_000, "clothes", today)) {}
        rule.waitForIdle()
        rule.onNodeWithTag("settings").performScrollToNode(hasText("Import backup"))
        viewModel.readBackup(uri)
        waitText("2 new entries will be added")
        rule.onNodeWithText("Import").performClick()
        waitGone("2 new entries")
        rule.onNodeWithContentDescription("Back").performClick()
        waitBalance("−3 000 ₸")

        rule.onNodeWithContentDescription("Settings").performClick()
        file.writeText("not a backup")
        viewModel.readBackup(uri)
        waitText("not a complete FinGram backup")
    }
}

class AmoledTest : AppTest() {
    @Test fun amoledIsPureBlackAndRemembered() {
        seed(entry("a", 4_200, "groceries", today, "Magnum"), entry("c", 450_000, "salary", today, income = true))
        waitBalance("445 800 ₸")
        rule.onNodeWithContentDescription("Settings").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.onNodeWithText("AMOLED black").performClick()
        shot("settings-amoled")
        rule.activityRule.scenario.recreate()
        rule.onNodeWithContentDescription("Back").performClick()
        waitBalance("445 800 ₸")
        val image = shot("amoled")
        assertEquals(Color.BLACK, image.getPixel(5, image.height - 5))
        assertEquals(Color.BLACK, image.getPixel(5, 5))
    }
}
