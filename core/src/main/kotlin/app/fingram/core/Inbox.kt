package app.fingram.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A payment seen in a notification, which waits for the user to approve, change or dismiss it. */
data class Pending(
    val id: String,
    /** Package names of the apps that reported it. More than one when a bank and a wallet both did. */
    val sources: Set<String>,
    val type: EntryType,
    val amountMinor: Long?,
    val merchant: String,
    /** When it was reported, in epoch milliseconds. */
    val time: Long,
    val sure: Boolean,
    val refund: Boolean,
    val provisional: Boolean,
    /** Picked by the user in the review. Null means the suggestion still applies. */
    val categoryId: String? = null,
    /** The original wording, kept only until the user has decided. */
    val text: String = "",
    val status: Status = Status.WAITING,
) {
    enum class Status { WAITING, APPROVED, DISMISSED }

    fun date(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(time).atZone(zone).toLocalDate()

    /** The entry made from this always has the same id, so approving twice can't add it twice. */
    val entryId: String get() = ENTRY_PREFIX + id

    companion object {
        const val ENTRY_PREFIX = "auto-"
    }
}

private const val MINUTE = 60_000L
private const val WALLET_AND_BANK_GAP = 15 * MINUTE
private const val PROVISIONAL_GAP = 5 * 24 * 60 * MINUTE

/**
 * Finds the payment in [recent] that [new] reports again, or null when it is a new one. [recent]
 * must include decided payments, because the second report can come after the user approved the first.
 *
 * Two apps reporting the same amount within minutes is one payment. The same app reporting the same
 * amount twice is two payments, unless the bank first said that the purchase was being processed.
 */
fun findSamePayment(new: Pending, recent: List<Pending>): Pending? {
    if (new.amountMinor == null) return null
    val source = new.sources.single()
    return recent
        .filter { it.type == new.type && it.refund == new.refund && it.amountMinor == new.amountMinor }
        .filter {
            val gap = kotlin.math.abs(it.time - new.time)
            if (source in it.sources) {
                (it.provisional != new.provisional) && gap <= PROVISIONAL_GAP &&
                    merchantKey(it.merchant) == merchantKey(new.merchant)
            } else {
                gap <= WALLET_AND_BANK_GAP
            }
        }
        .minByOrNull { kotlin.math.abs(it.time - new.time) }
}

/** Adds what [new] knows to a payment that was reported before. A decision that was made stands. */
fun Pending.absorb(new: Pending): Pending = copy(
    sources = sources + new.sources,
    merchant = merchant.ifEmpty { new.merchant },
    sure = sure || new.sure,
    provisional = provisional && new.provisional,
)

/** The part of a merchant's name that stays the same between payments. */
fun merchantKey(merchant: String): String =
    merchant.lowercase().substringBefore(',').substringBefore('>').filter { it.isLetterOrDigit() || it == ' ' }.trim()

/** A pending payment together with what approving it would do. */
data class ReviewItem(
    val pending: Pending,
    val categoryId: String?,
    /** For a refund: the entry that was refunded, when it was found. */
    val refundOf: Entry?,
    /** The user seems to have written this payment down by hand already. */
    val alreadyEntered: Boolean,
) {
    /** The entry that approving makes, or null when something is missing that only the user knows. */
    fun toEntry(): Entry? {
        val amount = pending.amountMinor ?: return null
        if (pending.refund && refundOf == null) return null
        return Entry(
            id = pending.entryId,
            type = refundOf?.type ?: pending.type,
            amountMinor = amount,
            categoryId = refundOf?.categoryId ?: categoryId ?: return null,
            date = pending.date(),
            note = pending.merchant,
            createdAt = pending.time,
            refundOf = refundOf?.id,
        )
    }

    /** Safe to approve together with others, without a closer look. */
    val isClear: Boolean get() = pending.sure && !alreadyEntered && toEntry() != null
}

/**
 * Works out the suggestions for [pending]. The category is, in this order: picked for this payment,
 * learned for this merchant ([learned], by [merchantKey]), used last for an entry with this note, or
 * the default of its type.
 */
fun review(
    pending: List<Pending>,
    entries: List<Entry>,
    categories: List<Category>,
    learned: Map<Pair<EntryType, String>, String>,
    defaults: Map<EntryType, String>,
): List<ReviewItem> {
    val active = categories.filterNot { it.archived }
    val refunded = entries.refundedById().toMutableMap()
    val byNote = entries.filter { !it.isRefund && it.note.isNotBlank() }
        .sortedBy { it.createdAt }
        .associate { (it.type to merchantKey(it.note)) to it.categoryId }

    return pending.map { item ->
        val key = item.type to merchantKey(item.merchant)
        fun usable(id: String?) = active.find { it.id == id && it.type == item.type }?.id
        val category = usable(item.categoryId)
            ?: usable(learned[key].takeIf { key.second.isNotEmpty() })
            ?: usable(byNote[key].takeIf { key.second.isNotEmpty() })
            ?: usable(defaults[item.type])
            ?: active.lastOrNull { it.type == item.type }?.id
        val target = if (item.refund) refundTarget(item, entries, refunded) else null
        if (target != null) refunded[target.id] = (refunded[target.id] ?: 0) + item.amountMinor!!
        ReviewItem(
            pending = item,
            categoryId = category,
            refundOf = target,
            alreadyEntered = !item.refund && entries.any {
                !it.id.startsWith(Pending.ENTRY_PREFIX) && !it.isRefund && it.type == item.type &&
                    it.amountMinor == item.amountMinor && it.date == item.date()
            },
        )
    }
}

/** The latest purchase from the same merchant that this refund still fits in. */
private fun refundTarget(item: Pending, entries: List<Entry>, refunded: Map<String, Long>): Entry? {
    val amount = item.amountMinor ?: return null
    val key = merchantKey(item.merchant).ifEmpty { return null }
    return entries
        .filter {
            !it.isRefund && it.type == item.type && merchantKey(it.note) == key && it.date <= item.date() &&
                it.amountMinor - (refunded[it.id] ?: 0) >= amount
        }
        .sortedWith(compareByDescending<Entry> { it.amountMinor == amount }.thenByDescending { it.date })
        .firstOrNull()
}
