package app.fingram.core

import java.time.LocalDate

enum class EntryType { EXPENSE, INCOME }

data class Category(
    val id: String,
    val name: String,
    val emoji: String,
    val type: EntryType,
    val position: Int,
    /** Hidden from new entries, but kept so that old entries still have a name. */
    val archived: Boolean = false,
)

/**
 * One income or expense, or a refund of one. [amountMinor] is always positive, in hundredths of the
 * currency. A refund has the type and category of the entry in [refundOf] and counts against them,
 * so a refunded purchase lowers spending and does not look like income.
 */
data class Entry(
    val id: String,
    val type: EntryType,
    val amountMinor: Long,
    val categoryId: String,
    val date: LocalDate,
    val note: String = "",
    val createdAt: Long = 0,
    val refundOf: String? = null,
) {
    val isRefund: Boolean get() = refundOf != null

    /** What this adds to the total of its own [type]. */
    val netMinor: Long get() = if (isRefund) -amountMinor else amountMinor

    /** What this adds to the balance. */
    val balanceMinor: Long get() = if (type == EntryType.INCOME) netMinor else -netMinor
}
