package app.fingram.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InboxTest {
    private val day = LocalDate.parse("2026-12-10")
    private val noon = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val minute = 60_000L

    private fun pending(
        id: String, source: String, amount: Long? = 1_000, merchant: String = "MAGNUM", at: Long = 0,
        type: EntryType = EntryType.EXPENSE, refund: Boolean = false, provisional: Boolean = false,
    ) = Pending(id, setOf(source), type, amount, merchant, noon + at * minute, true, refund, provisional)

    private val food = Category("food", "Groceries", "", EntryType.EXPENSE, 0)
    private val fun_ = Category("fun", "Fun", "", EntryType.EXPENSE, 1)
    private val other = Category("other", "Other", "", EntryType.EXPENSE, 2)
    private val categories = listOf(food, fun_, other)
    private val defaults = mapOf(EntryType.EXPENSE to "other")

    private fun one(
        item: Pending, entries: List<Entry> = emptyList(), learned: Map<Pair<EntryType, String>, String> = emptyMap(),
    ) = review(listOf(item), entries, categories, learned, defaults).single()

    @Test fun `wallet and bank are one payment`() {
        val wallet = pending("1", "wallet")
        val bank = pending("2", "bank", merchant = "MAGNUM CASH&CARRY", at = 2)
        assertEquals(wallet, findSamePayment(bank, listOf(wallet)))
        assertEquals(setOf("wallet", "bank"), wallet.absorb(bank).sources)
        // Also when the first was approved before the second arrived.
        val approved = wallet.copy(status = Pending.Status.APPROVED)
        assertEquals(Pending.Status.APPROVED, findSamePayment(bank, listOf(approved))!!.absorb(bank).status)
    }

    @Test fun `two equal purchases in a row stay two`() {
        val first = pending("1", "wallet").absorb(pending("2", "bank"))
        val second = pending("3", "wallet", at = 3)
        assertNull(findSamePayment(second, listOf(first)))
        assertEquals(second, findSamePayment(pending("4", "bank", at = 3), listOf(first, second)))
    }

    @Test fun `different amounts, times and directions are not merged`() {
        val wallet = pending("1", "wallet")
        assertNull(findSamePayment(pending("2", "bank", amount = 1_001), listOf(wallet)))
        assertNull(findSamePayment(pending("2", "bank", at = 40), listOf(wallet)))
        assertNull(findSamePayment(pending("2", "bank", refund = true), listOf(wallet)))
        assertNull(findSamePayment(pending("2", "bank", amount = null), listOf(wallet.copy(amountMinor = null))))
    }

    @Test fun `a processed purchase replaces its first report`() {
        val first = pending("1", "bank", provisional = true)
        val final = pending("2", "bank", at = 24 * 60)
        assertEquals(first, findSamePayment(final, listOf(first)))
        assertFalse(first.absorb(final).provisional)
    }

    @Test fun `category comes from the pick, then learning, then old entries, then the default`() {
        val item = pending("1", "bank", merchant = "Magnum, Almaty")
        val old = Entry("e", EntryType.EXPENSE, 5, "food", day, "magnum")
        val learned = mapOf((EntryType.EXPENSE to "magnum") to "fun")
        assertEquals("other", one(item).categoryId)
        assertEquals("food", one(item, listOf(old)).categoryId)
        assertEquals("fun", one(item, listOf(old), learned).categoryId)
        assertEquals("food", one(item.copy(categoryId = "food"), listOf(old), learned).categoryId)
        // An unknown merchant must not pick up a category learned for another unknown one.
        assertEquals("other", one(item.copy(merchant = ""), learned = mapOf((EntryType.EXPENSE to "") to "fun")).categoryId)
    }

    @Test fun `a refund finds its purchase and never exceeds it`() {
        val buy = Entry("buy", EntryType.EXPENSE, 1_000, "food", day.minusDays(3), "Magnum")
        val item = pending("r", "bank", refund = true)
        val entry = one(item, listOf(buy)).toEntry()!!
        assertEquals("buy", entry.refundOf)
        assertEquals("food", entry.categoryId)
        assertNull(one(item.copy(amountMinor = 1_001), listOf(buy)).toEntry())
        val both = review(listOf(item, item.copy(id = "r2")), listOf(buy), categories, emptyMap(), defaults)
        assertNull(both.last().refundOf)
    }

    @Test fun `only clear payments can be approved together`() {
        val byHand = Entry("mine", EntryType.EXPENSE, 1_000, "food", day, "lunch")
        assertTrue(one(pending("1", "bank")).isClear)
        assertTrue(one(pending("1", "bank"), listOf(byHand)).alreadyEntered)
        assertFalse(one(pending("1", "bank"), listOf(byHand)).isClear)
        assertFalse(one(pending("1", "bank", amount = null)).isClear)
        assertFalse(one(pending("1", "bank").copy(sure = false)).isClear)
        // An entry made from another notification is not one written by hand.
        assertTrue(one(pending("1", "bank"), listOf(byHand.copy(id = "auto-0"))).isClear)
    }
}
