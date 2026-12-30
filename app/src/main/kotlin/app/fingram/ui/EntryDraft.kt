package app.fingram.ui

import androidx.compose.runtime.saveable.listSaver
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.Money
import app.fingram.core.Pending
import app.fingram.core.ReviewItem
import java.time.LocalDate
import java.util.UUID

/**
 * What has been typed in the editor so far. [original] is set when editing an existing entry, and
 * [parent] is the refunded entry when this is a refund.
 */
data class EntryDraft(
    val original: Entry? = null,
    val parent: Entry? = null,
    val type: EntryType = EntryType.EXPENSE,
    val amount: String = "",
    val categoryId: String? = null,
    val date: LocalDate = LocalDate.now(),
    val note: String = "",
    /** The detected payment that this entry is made from. */
    val pendingId: String? = null,
) {
    val isUnchanged: Boolean get() = original != null && this == of(original, parent)

    /** The finished entry, or null while the amount or category is missing. */
    fun toEntry(): Entry? {
        val minor = Money.parse(amount) ?: return null
        val category = categoryId ?: return null
        return Entry(
            id = original?.id ?: pendingId?.let { Pending.ENTRY_PREFIX + it } ?: UUID.randomUUID().toString(),
            type = type,
            amountMinor = minor,
            categoryId = category,
            date = date,
            note = note.trim(),
            createdAt = original?.createdAt ?: System.currentTimeMillis(),
            refundOf = parent?.id,
        )
    }

    companion object {
        /** A new refund of everything in [parent] that is left to refund. */
        fun refund(parent: Entry, left: Long) = EntryDraft(
            parent = parent, type = parent.type, amount = Money.toInput(left), categoryId = parent.categoryId,
        )

        /** Starts from a detected payment. A refund whose entry is unknown can only be saved as income. */
        fun of(item: ReviewItem): EntryDraft {
            val pending = item.pending
            val lostRefund = pending.refund && item.refundOf == null
            return EntryDraft(
                parent = item.refundOf,
                type = if (lostRefund) EntryType.INCOME else pending.type,
                amount = pending.amountMinor?.let(Money::toInput).orEmpty(),
                categoryId = if (lostRefund) null else item.refundOf?.categoryId ?: item.categoryId,
                date = pending.date(),
                note = pending.merchant,
                pendingId = pending.id,
            )
        }

        fun of(entry: Entry, parent: Entry? = null) = EntryDraft(
            entry, parent, entry.type, Money.toInput(entry.amountMinor), entry.categoryId, entry.date, entry.note,
        )

        val Saver = listSaver<EntryDraft, Any?>(
            save = {
                listOf(
                    it.type.name, it.amount, it.categoryId, it.date.toEpochDay(), it.note,
                    it.original?.pack(), it.parent?.pack(), it.pendingId,
                )
            },
            restore = {
                EntryDraft(
                    type = EntryType.valueOf(it[0] as String),
                    amount = it[1] as String,
                    categoryId = it[2] as String?,
                    date = LocalDate.ofEpochDay(it[3] as Long),
                    note = it[4] as String,
                    original = (it[5] as List<*>?)?.unpack(),
                    parent = (it[6] as List<*>?)?.unpack(),
                    pendingId = it[7] as String?,
                )
            },
        )

        private fun Entry.pack() =
            arrayListOf<Any?>(id, type.name, amountMinor, categoryId, date.toEpochDay(), note, createdAt, refundOf)

        private fun List<*>.unpack() = Entry(
            this[0] as String, EntryType.valueOf(this[1] as String), this[2] as Long, this[3] as String,
            LocalDate.ofEpochDay(this[4] as Long), this[5] as String, this[6] as Long, this[7] as String?,
        )
    }
}
