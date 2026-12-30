package app.fingram.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fingram.FinGramApp
import app.fingram.R
import app.fingram.auto.AutoSettings
import app.fingram.auto.PaymentListener
import app.fingram.core.BackupException
import app.fingram.core.BackupFile
import app.fingram.core.Category
import app.fingram.core.CsvLabels
import app.fingram.core.Currency
import app.fingram.core.Entry
import app.fingram.core.EntryFilter
import app.fingram.core.EntrySort
import app.fingram.core.EntryType
import app.fingram.core.History
import app.fingram.core.ImportPlan
import app.fingram.core.Period
import app.fingram.core.Pending
import app.fingram.core.PeriodUnit
import app.fingram.core.ReviewItem
import app.fingram.core.Totals
import app.fingram.core.buildHistory
import app.fingram.core.planImport
import app.fingram.core.review
import app.fingram.core.toCsv
import app.fingram.data.AppLanguage
import app.fingram.data.ThemeSettings
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ViewOptions(
    val period: Period,
    val filter: EntryFilter = EntryFilter(),
    val sort: EntrySort = EntrySort.NEWEST,
)

data class UiState(
    val loaded: Boolean = false,
    val history: History = History(Totals(), emptyList(), emptyList()),
    val categories: List<Category> = emptyList(),
    /** How much of each entry has been refunded, by entry id. */
    val refunded: Map<String, Long> = emptyMap(),
) {
    val categoriesById: Map<String, Category> = categories.associateBy { it.id }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as FinGramApp).repository
    private val inbox = (app as FinGramApp).inbox

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today

    private val _options = MutableStateFlow(ViewOptions(Period(PeriodUnit.MONTH, _today.value)))
    val options: StateFlow<ViewOptions> = _options

    val currency: StateFlow<Currency> = repository.currency

    val theme: StateFlow<ThemeSettings> = repository.theme

    val language: StateFlow<AppLanguage> = repository.language

    /** An import that waits for a yes or no. */
    private val _importPlan = MutableStateFlow<ImportPlan?>(null)
    val importPlan: StateFlow<ImportPlan?> = _importPlan

    /** The outcome of an export or import, until it has been shown. */
    private val _notice = MutableStateFlow<Int?>(null)
    val notice: StateFlow<Int?> = _notice

    val state: StateFlow<UiState> = combine(
        _options.map { it.period }.distinctUntilChanged().flatMapLatest(repository::entries),
        repository.categories,
        repository.refunded,
        _options,
    ) { entries, categories, refunded, options ->
        val byId = categories.associateBy { it.id }
        UiState(true, buildHistory(entries, byId, options.period, options.filter, options.sort), categories, refunded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    val autoSettings: StateFlow<AutoSettings> = inbox.settings

    /** Detected payments with their suggestions, newest first. Null until they are loaded. */
    val reviewItems: StateFlow<List<ReviewItem>?> = inbox.waiting.flatMapLatest { pending ->
        if (pending.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(repository.allEntries, repository.categories, inbox.learned, inbox.settings) { entries, categories, learned, settings ->
                review(pending, entries, categories, learned, settings.defaults)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Set when the app is opened and there are payments that it has not asked about yet. */
    private val _offerReview = MutableStateFlow(false)
    val offerReview: StateFlow<Boolean> = _offerReview
    private val offered = mutableSetOf<String>()

    fun onOpened() {
        refreshToday()
        PaymentListener.reconnect(getApplication())
        viewModelScope.launch {
            // Read now, because reviewItems can still hold what was there when the app was left.
            val new = inbox.waiting.first().map { it.id } - offered
            offered += new
            if (new.isNotEmpty()) _offerReview.value = true
        }
    }

    fun reviewOffered() {
        _offerReview.value = false
    }

    /** Every approved entry, for the analytics. Null until loaded. */
    val allEntries: StateFlow<List<Entry>?> =
        repository.allEntries.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAutoSettings(settings: AutoSettings) = inbox.setSettings(settings)

    fun setPendingCategory(pending: Pending, categoryId: String) {
        viewModelScope.launch { inbox.setCategory(pending.id, categoryId) }
    }

    fun approve(items: List<ReviewItem>) {
        viewModelScope.launch {
            items.forEach { item ->
                val entry = item.toEntry() ?: return@forEach
                repository.save(entry)
                inbox.approved(item.pending.id, entry.type, entry.categoryId)
            }
        }
    }

    fun dismiss(pending: Pending) {
        viewModelScope.launch { inbox.dismiss(pending.id) }
    }

    fun restore(pending: Pending) {
        viewModelScope.launch { inbox.restore(pending) }
    }

    /** Moves a view that was on "today" along when the date has changed since the app was last open. */
    fun refreshToday() {
        val now = LocalDate.now()
        val before = _today.value
        if (now == before) return
        _today.value = now
        _options.update { if (it.period.anchor == before) it.copy(period = it.period.copy(anchor = now)) else it }
    }

    fun setUnit(unit: PeriodUnit) = _options.update { it.copy(period = it.period.copy(unit = unit)) }

    fun shiftPeriod(by: Long) = _options.update {
        val shifted = it.period.shift(by)
        // Back in the current month or year, "Day" should open today and not the 1st.
        it.copy(period = if (_today.value in shifted) shifted.copy(anchor = _today.value) else shifted)
    }

    fun showDate(date: LocalDate) = _options.update { it.copy(period = it.period.copy(anchor = date)) }

    fun open(period: Period) = _options.update { it.copy(period = period) }

    fun setSort(sort: EntrySort) = _options.update { it.copy(sort = sort) }

    fun setQuery(query: String) = _options.update { it.copy(filter = it.filter.copy(query = query)) }

    /** Categories belong to one type, so picking a type drops the selected categories of the other. */
    fun setType(type: EntryType?) = _options.update { options ->
        val byId = state.value.categoriesById
        val kept = options.filter.categoryIds.filter { type == null || byId[it]?.type == type }.toSet()
        options.copy(filter = options.filter.copy(type = type, categoryIds = kept))
    }

    fun setCategories(ids: Set<String>) = _options.update { it.copy(filter = it.filter.copy(categoryIds = ids)) }

    fun clearFilters() = _options.update { it.copy(filter = EntryFilter()) }

    /** Saves [entry]. [pendingId] is the detected payment that it was made from, if any. */
    fun save(entry: Entry, pendingId: String? = null) {
        viewModelScope.launch {
            repository.save(entry)
            pendingId?.let { inbox.approved(it, entry.type, entry.categoryId) }
            if (pendingId == null && entry.date !in _options.value.period) showDate(entry.date)
        }
    }

    /** Deletes the entry and its refunds, and hands them back for [restore]. */
    fun delete(entry: Entry, onDeleted: (List<Entry>) -> Unit) {
        viewModelScope.launch { onDeleted(repository.deleteEntry(entry.id)) }
    }

    fun restore(entries: List<Entry>) {
        viewModelScope.launch { repository.restore(entries) }
    }

    fun withEntry(id: String, block: (Entry) -> Unit) {
        viewModelScope.launch { repository.entry(id)?.let(block) }
    }

    fun addCategory(name: String, emoji: String, type: EntryType, onAdded: (Category) -> Unit = {}) {
        viewModelScope.launch { onAdded(repository.addCategory(name, emoji, type)) }
    }

    fun saveCategory(category: Category) {
        viewModelScope.launch { repository.save(category) }
    }

    fun removeCategory(category: Category) {
        viewModelScope.launch { repository.archiveCategory(category.id) }
    }

    fun setCurrency(currency: Currency) = repository.setCurrency(currency)

    fun setLanguage(language: AppLanguage) = repository.setLanguage(language)

    fun setTheme(theme: ThemeSettings) = repository.setTheme(theme)

    fun exportBackup(uri: Uri) = export(uri) { BackupFile.write(repository.snapshot()) }

    fun exportCsv(uri: Uri, labels: CsvLabels) = export(uri) {
        val data = repository.snapshot()
        val decimalComma = DecimalFormatSymbols.getInstance().decimalSeparator == ','
        toCsv(data.entries, repository.categories.first().associateBy { it.id }, data.currency, labels, decimalComma)
    }

    private fun export(uri: Uri, content: suspend () -> String) {
        viewModelScope.launch {
            _notice.value = withFile {
                val text = content()
                // "wt" also empties the file first, for when an old, longer one is replaced.
                resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException()
                R.string.export_done
            }
        }
    }

    /** Reads the file and works out what it would add. Nothing changes until [confirmImport]. */
    fun readBackup(uri: Uri) {
        viewModelScope.launch {
            _notice.value = withFile {
                val text = resolver.openInputStream(uri)?.use { input ->
                    // A real backup is far smaller. This keeps a wrongly picked video from filling the memory.
                    val bytes = input.readUpTo(MAX_BACKUP_BYTES + 1)
                    if (bytes.size > MAX_BACKUP_BYTES) return@withFile R.string.import_not_backup
                    bytes.decodeToString()
                } ?: throw IOException()
                val backup = try {
                    BackupFile.read(text)
                } catch (e: BackupException) {
                    return@withFile when (e.reason) {
                        BackupException.Reason.NOT_A_BACKUP -> R.string.import_not_backup
                        BackupException.Reason.NEWER_VERSION -> R.string.import_newer
                    }
                }
                val here = repository.snapshot()
                val plan = planImport(backup, here.categories, here.entries)
                if (plan.entries.isEmpty() && plan.categories.isEmpty() && plan.skipped == 0) {
                    R.string.import_nothing
                } else {
                    _importPlan.value = plan
                    null
                }
            }
        }
    }

    fun confirmImport() {
        val plan = _importPlan.value ?: return
        _importPlan.value = null
        viewModelScope.launch {
            repository.merge(plan)
            _notice.value = R.string.import_done
        }
    }

    fun cancelImport() {
        _importPlan.value = null
    }

    fun noticeShown() {
        _notice.value = null
    }

    private val resolver get() = getApplication<Application>().contentResolver

    /** Storage apps can fail in many ways, and none of them should close this app. */
    private suspend fun withFile(block: suspend () -> Int?): Int? =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: IOException) {
                R.string.file_failed
            } catch (e: SecurityException) {
                R.string.file_failed
            } catch (e: IllegalArgumentException) {
                R.string.file_failed
            } catch (e: UnsupportedOperationException) {
                R.string.file_failed
            }
        }

    private companion object {
        const val MAX_BACKUP_BYTES = 30_000_000
    }
}

/** Like InputStream.readNBytes, which Android only has from version 13. */
private fun InputStream.readUpTo(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (out.size() < limit) {
        val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toByteArray()
}
