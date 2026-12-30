package app.fingram.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RefundAndBackupTest {
    private val clothes = Category("clothes", "Clothes", "👕", EntryType.EXPENSE, 0)
    private val food = Category("food", "Groceries", "🛒", EntryType.EXPENSE, 1)
    private val salary = Category("salary", "Salary", "💼", EntryType.INCOME, 2)
    private val categories = listOf(clothes, food, salary)
    private val day = LocalDate.parse("2026-12-10")

    private val shirt = Entry("shirt", EntryType.EXPENSE, 10_000, "clothes", day, "Shirt; \"blue\"", 1)
    private val back = Entry("back", EntryType.EXPENSE, 4_000, "clothes", day.plusDays(2), "", 2, refundOf = "shirt")
    private val bread = Entry("bread", EntryType.EXPENSE, 2_000, "food", day, "", 3)
    private val pay = Entry("pay", EntryType.INCOME, 50_050, "salary", day, "", 4)
    private val all = listOf(shirt, back, bread, pay)

    private fun month(entries: List<Entry>) = buildHistory(
        entries, categories.associateBy { it.id }, Period(PeriodUnit.MONTH, day), EntryFilter(), EntrySort.NEWEST,
    )

    @Test fun `a refund lowers spending and is not income`() {
        val history = month(all)
        assertEquals(Totals(income = 50_050, expense = 8_000), history.totals)
        assertEquals(listOf(6_000L, 2_000L), history.byCategory.take(2).map { it.amount })
        assertEquals(0.75f, history.byCategory.first().share, 0.0001f)
    }

    @Test fun `a refund of an earlier purchase can make a category negative`() {
        val history = month(listOf(back, bread))
        assertEquals(-2_000, history.totals.expense)
        assertEquals(listOf(1f, 0f), history.byCategory.map { it.share })
    }

    @Test fun `backup survives a round trip`() {
        val backup = Backup(Currency.EUR, categories, all)
        assertEquals(backup, BackupFile.read(BackupFile.write(backup)))
    }

    @Test fun `import on a new phone restores everything`() {
        val renamed = categories.map { if (it.id == "food") it.copy(name = "Food") else it }
        val plan = planImport(Backup(Currency.EUR, renamed, all), categories, emptyList())
        assertEquals(all.toSet(), plan.entries.toSet())
        assertTrue(plan.categories.any { it.name == "Food" })
        assertEquals(Currency.EUR, plan.currency)
    }

    @Test fun `importing twice adds nothing and keeps local edits`() {
        val edited = all.map { if (it.id == "bread") it.copy(amountMinor = 1) else it }
        val plan = planImport(Backup(Currency.EUR, categories, all), categories, edited)
        assertEquals(ImportPlan(emptyList(), emptyList(), 4, 0, null), plan)
    }

    @Test fun `import never refunds more than was paid`() {
        val local = Entry("local", EntryType.EXPENSE, 7_000, "clothes", day, refundOf = "shirt")
        val plan = planImport(Backup(Currency.KZT, categories, all), categories, listOf(shirt, local))
        assertEquals(setOf("bread", "pay"), plan.entries.map { it.id }.toSet())
        assertEquals(1, plan.skipped)
        val orphan = planImport(Backup(Currency.KZT, categories, listOf(back)), categories, emptyList())
        assertEquals(1, orphan.skipped)
    }

    @Test fun `bad files are refused`() {
        fun reason(text: String) = assertThrows(BackupException::class.java) { BackupFile.read(text) }.reason
        val good = BackupFile.write(Backup(Currency.KZT, categories, all))
        listOf(
            "", "hello", "[]", "{}", good.dropLast(20), good.replace("10000", "-5"), good.replace("2026-12-10", "soon"),
            good.replace("KZT", "XXX"),
        ).forEach { assertEquals(it.take(20), BackupException.Reason.NOT_A_BACKUP, reason(it)) }
        assertEquals(BackupException.Reason.NEWER_VERSION, reason(good.replace("\"version\": 1", "\"version\": 2")))
    }

    @Test fun `csv amounts add up to the balance`() {
        val labels = CsvLabels(listOf("Date", "Type", "Category", "Amount", "Currency", "Note"), "Expense", "Income", "refund")
        val byId = categories.associateBy { it.id }
        assertEquals(
            listOf(
                "\uFEFFDate;Type;Category;Amount;Currency;Note",
                "2026-12-10;Expense;Clothes;-100;KZT;\"Shirt; \"\"blue\"\"\"",
                "2026-12-10;Expense;Groceries;-20;KZT;",
                "2026-12-10;Income;Salary;500,50;KZT;",
                "2026-12-12;Expense (refund);Clothes;40;KZT;",
                "",
            ),
            toCsv(all, byId, Currency.KZT, labels, decimalComma = true).split("\r\n"),
        )
        assertTrue(toCsv(all, byId, Currency.KZT, labels, decimalComma = false).contains(",Salary,500.50,KZT,"))
        assertNull(shirt.refundOf)
    }
}
