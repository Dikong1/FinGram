package app.fingram.auto

import android.content.Context
import androidx.core.content.edit
import app.fingram.core.Currency
import app.fingram.core.EntryType
import app.fingram.core.ParsedNotice
import app.fingram.core.PaymentParser
import app.fingram.core.Pending
import app.fingram.core.absorb
import app.fingram.core.findSamePayment
import app.fingram.core.merchantKey
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Apps whose notifications have a known format. */
enum class KnownApp(val packageName: String, val label: String) {
    KASPI("kz.kaspi.mobile", "Kaspi.kz"),
    FREEDOM("kz.bankffin.app", "Freedom Bank"),
    WALLET(PaymentParser.GOOGLE_WALLET, "Google Wallet"),
}

data class AutoSettings(
    val enabled: Boolean = false,
    /** Only notifications of these apps are read. */
    val packages: Set<String> = KnownApp.entries.map { it.packageName }.toSet(),
    val defaultExpense: String = "other_expense",
    val defaultIncome: String = "other_income",
) {
    val defaults: Map<EntryType, String>
        get() = mapOf(EntryType.EXPENSE to defaultExpense, EntryType.INCOME to defaultIncome)
}

/** Payments that were seen in notifications and wait for a decision. */
class Inbox(context: Context, private val dao: InboxDao) {
    private val prefs = context.getSharedPreferences("auto", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AutoSettings> = _settings.asStateFlow()

    val waiting: Flow<List<Pending>> = dao.waiting().map { rows -> rows.map { it.toModel() } }

    /** Learned categories, by type and merchant key. */
    val learned: Flow<Map<Pair<EntryType, String>, String>> =
        dao.rules().map { rows -> rows.associate { (it.type to it.merchant) to it.categoryId } }

    private val receiving = Mutex()

    fun setSettings(value: AutoSettings) {
        prefs.edit {
            putBoolean("enabled", value.enabled)
            putStringSet("packages", value.packages)
            putString("defaultExpense", value.defaultExpense)
            putString("defaultIncome", value.defaultIncome)
        }
        _settings.value = value
    }

    private fun load() = AutoSettings().let {
        AutoSettings(
            prefs.getBoolean("enabled", it.enabled),
            prefs.getStringSet("packages", null)?.toSet() ?: it.packages,
            prefs.getString("defaultExpense", null) ?: it.defaultExpense,
            prefs.getString("defaultIncome", null) ?: it.defaultIncome,
        )
    }

    fun reads(packageName: String): Boolean = settings.value.let { it.enabled && packageName in it.packages }

    /**
     * Takes in one notification. [postTime] is when Android showed it, and [shownTime] is the time
     * that the app itself put on it, which stays the same when the app refreshes it.
     */
    suspend fun receive(
        packageName: String, title: String, text: String, postTime: Long, shownTime: Long, currency: Currency,
    ): Unit = receiving.withLock {
        if (!reads(packageName)) return
        val parsed = PaymentParser.parse(packageName, title, text, currency) as? ParsedNotice.Money ?: return
        if (isRepeat(packageName, title, text, postTime, shownTime)) return

        val new = Pending(
            id = UUID.randomUUID().toString(),
            sources = setOf(packageName),
            type = parsed.type,
            amountMinor = parsed.amountMinor,
            merchant = parsed.merchant,
            time = postTime,
            sure = parsed.sure,
            refund = parsed.refund,
            provisional = parsed.provisional,
            text = listOf(title, text).filter { it.isNotBlank() }.joinToString("\n"),
        )
        val same = findSamePayment(new, dao.since(postTime - 7 * DAY).map { it.toModel() })
        dao.upsert((same?.absorb(new) ?: new).toRow())
        dao.forgetDecided(postTime - 60 * DAY)
        dao.forgetNotices(postTime - 60 * DAY)
    }

    private suspend fun isRepeat(
        packageName: String, title: String, text: String, postTime: Long, shownTime: Long,
    ): Boolean {
        val hash = MessageDigest.getInstance("SHA-256").digest("$packageName\n$title\n$text".toByteArray())
            .joinToString("") { "%02x".format(it) }
        // The remaining balance changes with every payment, so equal texts with one are the same payment.
        val window = if (PaymentParser.statesBalance(text)) DAY else 2 * MINUTE
        val repeat = dao.notices(hash).any {
            it.time == postTime || (shownTime > 0 && it.shownTime == shownTime) || abs(it.time - postTime) < window
        }
        if (!repeat) dao.upsert(NoticeRow(hash, postTime, shownTime))
        return repeat
    }

    suspend fun setCategory(id: String, categoryId: String) = dao.setCategory(id, categoryId)

    /** Marks as approved, and remembers [categoryId] for the merchant's next payment. */
    suspend fun approved(id: String, type: EntryType, categoryId: String) {
        val pending = dao.pending(id) ?: return
        dao.decide(id, Pending.Status.APPROVED)
        val merchant = merchantKey(pending.merchant)
        if (merchant.isNotEmpty() && !pending.refund) dao.upsert(RuleRow(type, merchant, categoryId))
    }

    suspend fun dismiss(id: String) = dao.decide(id, Pending.Status.DISMISSED)

    suspend fun restore(pending: Pending) = dao.upsert(pending.toRow())

    private companion object {
        const val MINUTE = 60_000L
        const val DAY = 24 * 60 * MINUTE
    }
}

private fun PendingRow.toModel() = Pending(
    id, sources.split(' ').toSet(), type, amountMinor, merchant, time, sure, refund, provisional, categoryId, text, status,
)

private fun Pending.toRow() = PendingRow(
    id, sources.joinToString(" "), type, amountMinor, merchant, time, sure, refund, provisional, categoryId, text, status,
)
