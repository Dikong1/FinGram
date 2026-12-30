package app.fingram.data

import android.content.Context
import android.content.res.Resources
import androidx.core.content.edit
import app.fingram.core.Backup
import app.fingram.core.Category
import app.fingram.core.Currency
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.ImportPlan
import app.fingram.core.Period
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** With [amoled], the dark theme uses a pure black background. */
data class ThemeSettings(val mode: ThemeMode = ThemeMode.SYSTEM, val amoled: Boolean = false)

class Repository(context: Context, private val dao: FinanceDao) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _currency = MutableStateFlow(
        Currency.entries.find { it.name == prefs.getString(KEY_CURRENCY, null) } ?: Currency.KZT,
    )
    val currency: StateFlow<Currency> = _currency.asStateFlow()

    private val _theme = MutableStateFlow(
        ThemeSettings(
            ThemeMode.entries.find { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM,
            prefs.getBoolean(KEY_AMOLED, false),
        ),
    )
    val theme: StateFlow<ThemeSettings> = _theme.asStateFlow()

    private val _language = MutableStateFlow(
        AppLanguage.entries.find { it.name == prefs.getString(KEY_LANGUAGE, null) } ?: AppLanguage.SYSTEM,
    )
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    /** The names of the built-in categories in the language that is on screen. */
    private val builtInNames = MutableStateFlow(
        builtInNames(context.createConfigurationContext(context.languageOverride(_language.value)).resources),
    )

    /** How much of each entry has been refunded, by entry id. */
    val refunded: Flow<Map<String, Long>> =
        dao.refundedTotals().map { rows -> rows.associate { it.refundOf to it.total } }

    val categories: Flow<List<Category>> =
        combine(dao.categories(), builtInNames) { rows, names -> rows.map { it.toModel().translated(names) } }

    val allEntries: Flow<List<Entry>> = dao.watchEntries().map { rows -> rows.map { it.toModel() } }

    fun entries(period: Period): Flow<List<Entry>> =
        dao.entriesBetween(period.start.toEpochDay(), period.endInclusive.toEpochDay())
            .map { rows -> rows.map { it.toModel() } }

    fun setCurrency(value: Currency) {
        prefs.edit { putString(KEY_CURRENCY, value.name) }
        _currency.value = value
    }

    fun setTheme(value: ThemeSettings) {
        prefs.edit {
            putString(KEY_THEME, value.mode.name)
            putBoolean(KEY_AMOLED, value.amoled)
        }
        _theme.value = value
    }

    /** Takes effect when the activity is created again. */
    fun setLanguage(value: AppLanguage) {
        prefs.edit { putString(KEY_LANGUAGE, value.name) }
        _language.value = value
    }

    /** Call when the screen may have changed language. */
    fun takeNamesFrom(resources: Resources) {
        builtInNames.value = builtInNames(resources)
    }

    private fun Category.translated(names: Map<String, String>) =
        if (name == SeedCategories.names[id]) copy(name = names.getValue(id)) else this

    suspend fun entry(id: String): Entry? = dao.entry(id)?.toModel()

    suspend fun save(entry: Entry) = dao.save(entry.toRow())

    suspend fun restore(entries: List<Entry>) = dao.upsertEntries(entries.map { it.toRow() })

    /** Returns what was deleted: the entry and any refunds of it. */
    suspend fun deleteEntry(id: String): List<Entry> = dao.deleteWithRefunds(id).map { it.toModel() }

    /** Everything as stored, so built-in categories have the same names in a backup in any language. */
    suspend fun snapshot() = Backup(
        currency.value,
        dao.allCategories().map { it.toModel() },
        dao.allEntries().map { it.toModel() },
    )

    suspend fun merge(plan: ImportPlan) {
        dao.merge(plan.categories.map { it.toRow() }, plan.entries.map { it.toRow() })
        plan.currency?.let(::setCurrency)
    }

    suspend fun addCategory(name: String, emoji: String, type: EntryType): Category {
        val category = Category(UUID.randomUUID().toString(), name, emoji, type, dao.nextPosition())
        save(category)
        return category
    }

    suspend fun save(category: Category) {
        // Changing only the emoji of a built-in category must not fix its name in today's language.
        val stored = SeedCategories.names[category.id]?.takeIf { name ->
            category.name == builtInNames.value[category.id] &&
                dao.allCategories().any { it.id == category.id && it.name == name }
        }
        dao.upsert(category.copy(name = stored ?: category.name).toRow())
    }

    suspend fun archiveCategory(id: String) = dao.archiveCategory(id)

    private companion object {
        const val KEY_CURRENCY = "currency"
        const val KEY_LANGUAGE = "language"
        const val KEY_THEME = "theme"
        const val KEY_AMOLED = "amoled"
    }
}

private fun CategoryRow.toModel() = Category(id, name, emoji, type, position, archived)
private fun Category.toRow() = CategoryRow(id, name, emoji, type, position, archived)
private fun EntryRow.toModel() =
    Entry(id, type, amountMinor, categoryId, LocalDate.ofEpochDay(epochDay), note, createdAt, refundOf)
private fun Entry.toRow() =
    EntryRow(id, type, amountMinor, categoryId, date.toEpochDay(), note, createdAt, refundOf)
