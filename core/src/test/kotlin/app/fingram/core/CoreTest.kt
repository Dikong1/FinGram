package app.fingram.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val food = Category("food", "Groceries", "🛒", EntryType.EXPENSE, 0)
    private val taxi = Category("taxi", "Transport", "🚕", EntryType.EXPENSE, 1)
    private val salary = Category("salary", "Salary", "💼", EntryType.INCOME, 0)
    private val categories = listOf(food, taxi, salary).associateBy { it.id }

    private fun entry(id: String, c: Category, amount: Long, date: String, note: String = "", at: Long = 0) =
        Entry(id, c.type, amount, c.id, LocalDate.parse(date), note, at)

    private val entries = listOf(
        entry("a", food, 300, "2026-12-01", "Magnum"),
        entry("b", taxi, 100, "2026-12-29", at = 1),
        entry("c", food, 500, "2026-12-29", at = 2),
        entry("d", salary, 9000, "2026-11-30"),
        entry("e", food, 700, "2025-12-31"),
    )

    private fun history(
        unit: PeriodUnit,
        filter: EntryFilter = EntryFilter(),
        sort: EntrySort = EntrySort.NEWEST,
    ) = buildHistory(entries, categories, Period(unit, LocalDate.parse("2026-12-29")), filter, sort)

    private fun History.ids() = groups.flatMap { it.entries }.map { it.id }

    @Test fun `each period only shows its own entries`() {
        assertEquals(listOf("c", "b"), history(PeriodUnit.DAY).ids())
        assertEquals(listOf("c", "b", "a"), history(PeriodUnit.MONTH).ids())
        assertEquals(listOf("c", "b", "a", "d"), history(PeriodUnit.YEAR).ids())
    }

    @Test fun `year is grouped by month and month by day`() {
        assertEquals(
            listOf(LocalDate.parse("2026-12-01"), LocalDate.parse("2026-11-01")),
            history(PeriodUnit.YEAR).groups.map { it.period!!.start },
        )
        assertEquals(
            listOf(LocalDate.parse("2026-12-29"), LocalDate.parse("2026-12-01")),
            history(PeriodUnit.MONTH).groups.map { it.period!!.start },
        )
    }

    @Test fun `sort orders`() {
        assertEquals(listOf("d", "a", "b", "c"), history(PeriodUnit.YEAR, sort = EntrySort.OLDEST).ids())
        assertEquals(listOf("d", "c", "a", "b"), history(PeriodUnit.YEAR, sort = EntrySort.LARGEST).ids())
        assertEquals(listOf("b", "a", "c", "d"), history(PeriodUnit.YEAR, sort = EntrySort.SMALLEST).ids())
        assertNull(history(PeriodUnit.YEAR, sort = EntrySort.LARGEST).groups.single().period)
    }

    @Test fun `filters combine`() {
        assertEquals(listOf("d"), history(PeriodUnit.YEAR, EntryFilter(type = EntryType.INCOME)).ids())
        assertEquals(listOf("c", "a"), history(PeriodUnit.YEAR, EntryFilter(categoryIds = setOf("food"))).ids())
        assertEquals(listOf("a"), history(PeriodUnit.YEAR, EntryFilter(query = " magn ")).ids())
        assertEquals(listOf("b"), history(PeriodUnit.YEAR, EntryFilter(query = "transp")).ids())
        assertTrue(history(PeriodUnit.YEAR, EntryFilter(EntryType.INCOME, setOf("food"))).isEmpty)
    }

    @Test fun `totals and category shares`() {
        val year = history(PeriodUnit.YEAR)
        assertEquals(Totals(income = 9000, expense = 900), year.totals)
        assertEquals(8100, year.totals.balance)
        assertEquals(listOf("food", "taxi", "salary"), year.byCategory.map { it.categoryId })
        assertEquals(800f / 900f, year.byCategory.first().share, 0.0001f)
        assertEquals(1f, year.byCategory.last().share, 0.0001f)
    }

    @Test fun `period edges and shifting`() {
        val feb = Period(PeriodUnit.MONTH, LocalDate.parse("2028-01-31")).shift(1)
        assertEquals(LocalDate.parse("2028-02-29"), feb.endInclusive)
        assertTrue(LocalDate.parse("2028-02-29") in feb)
        assertFalse(LocalDate.parse("2028-03-01") in feb)
        val year = Period(PeriodUnit.YEAR, LocalDate.parse("2028-12-31")).shift(-1)
        assertEquals(LocalDate.parse("2027-12-31"), year.endInclusive)
    }

    @Test fun `parses amounts`() {
        assertEquals(125050L, Money.parse("1 250,50"))
        assertEquals(1250L, Money.parse("12.5"))
        assertEquals(1200L, Money.parse("12."))
        assertEquals(50L, Money.parse(".5"))
        listOf("", "0", "0.00", ".", "-5", "1.234", "abc", "1234567890123").forEach { assertNull(it, Money.parse(it)) }
    }

    @Test fun `formats amounts`() {
        assertEquals("1\u00A0250\u00A0000\u00A0₸", Money.format(125_000_000, Currency.KZT))
        assertEquals("−$12.05", Money.format(-1205, Currency.USD))
        assertEquals("0\u00A0₸", Money.format(0, Currency.KZT))
        assertEquals("−1\u00A0250,05\u00A0₸", Money.format(-125_005, Currency.KZT, NumberStyle.RUSSIAN))
        assertEquals("1,5\u00A0млн", Money.compact(150_000_000, NumberStyle.RUSSIAN))
        assertEquals("+8,3%", Money.percent(8.33, NumberStyle.RUSSIAN))
        assertEquals(1205L, Money.parse(Money.toInput(1205)))
    }
}
