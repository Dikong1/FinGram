package app.fingram.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnalyticsTest {
    private fun d(text: String) = LocalDate.parse(text)
    private fun entry(
        amount: Long, date: String, category: String = "food", type: EntryType = EntryType.EXPENSE, refundOf: String? = null,
    ) = Entry("$amount$date$category", type, amount, category, d(date), refundOf = refundOf)
    private fun month(date: String) = Period(PeriodUnit.MONTH, d(date))

    private val today = d("2026-12-10")
    private val entries = listOf(
        entry(300, "2026-12-05"),
        entry(200, "2026-11-08"),
        entry(5_000, "2026-11-25"),
        entry(1_000, "2026-12-01", "home"),
        entry(9_000, "2026-12-01", "pay", EntryType.INCOME),
        entry(50, "2026-12-06", refundOf = "x"),
        entry(777, "2026-12-20"),
    )

    @Test fun `an unfinished month is compared with the same days`() {
        val c = compare(month("2026-12-01"), today)
        assertEquals(d("2026-12-01")..d("2026-12-10"), c.current)
        assertEquals(d("2026-11-01")..d("2026-11-10"), c.previous)
        val (nov, dec) = buckets(entries, EntryType.EXPENSE, "food", listOf(month("2026-11-01"), month("2026-12-01")), today)
        assertEquals(Change(5_200, 0), nov.change)
        // The refund counts, the entry dated in the future does not, and neither does 25 November.
        assertEquals(Change(250, 200), dec.change)
        assertEquals(25.0, dec.change.percent!!, 0.001)
    }

    @Test fun `finished and odd length periods`() {
        assertEquals(d("2026-11-01")..d("2026-11-30"), compare(month("2026-12-01"), d("2026-12-31")).previous)
        assertEquals(d("2026-02-01")..d("2026-02-28"), compare(month("2026-03-01"), d("2026-03-30")).previous)
        assertEquals(d("2027-01-01")..d("2027-02-28"), compare(Period(PeriodUnit.YEAR, d("2028-02-29")), d("2028-02-29")).previous)
        assertEquals(true, compare(Period(PeriodUnit.DAY, today), today).unfinished)
    }

    @Test fun `no percentage without something to compare with`() {
        assertNull(Change(100, 0).percent)
        assertNull(Change(100, -50).percent)
        assertEquals(-100.0, Change(0, 50).percent!!, 0.001)
        assertEquals(-150.0, Change(-25, 50).percent!!, 0.001)
    }

    @Test fun `all categories together and income apart`() {
        val dec = listOf(month("2026-12-01"))
        assertEquals(1_250, buckets(entries, EntryType.EXPENSE, null, dec, today).single().amount)
        assertEquals(9_000, buckets(entries, EntryType.INCOME, null, dec, today).single().amount)
    }

    @Test fun `category changes are sorted by size`() {
        val changes = categoryChanges(entries, month("2026-12-01"), today)
        assertEquals(listOf("pay", "home", "food"), changes.map { it.categoryId })
        assertEquals(50, changes.last().change.delta)
    }

    @Test fun `the chart ends now, or at an older selection`() {
        val recent = chartPeriods(month("2026-03-01"), today)
        assertEquals(12, recent.size)
        assertEquals(d("2026-12-01"), recent.last().start)
        assertEquals(d("2024-05-01"), chartPeriods(month("2024-05-07"), today).last().start)
    }

    @Test fun `numbers for people`() {
        assertEquals(listOf(2_000L, 2_000L, 3_000L, 5_000L, 12_000L, 100_000L), listOf(0L, 2_000, 2_001, 4_500, 11_900, 99_999).map(::niceCeiling))
        assertEquals(listOf("0", "950", "1.5K", "20K", "3M", "−2K"), listOf(0L, 95_000, 150_000, 2_000_000, 300_000_000, -200_000).map(Money::compact))
        assertEquals(
            listOf("+8.3%", "−40%", "+>999%", "+100%", "0%", "+<0.1%", "+10%"),
            listOf(8.33, -40.0, 5000.0, 100.0, 0.0, 0.01, 9.99).map(Money::percent),
        )
    }
}
