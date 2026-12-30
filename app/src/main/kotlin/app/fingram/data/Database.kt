package app.fingram.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.fingram.core.EntryType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "categories")
data class CategoryRow(
    @PrimaryKey val id: String,
    val name: String,
    val emoji: String,
    val type: EntryType,
    val position: Int,
    val archived: Boolean,
)

@Entity(tableName = "entries", indices = [Index("epochDay"), Index("categoryId"), Index("refundOf")])
data class EntryRow(
    @PrimaryKey val id: String,
    val type: EntryType,
    val amountMinor: Long,
    val categoryId: String,
    val epochDay: Long,
    val note: String,
    val createdAt: Long,
    val refundOf: String?,
)

data class RefundedTotal(val refundOf: String, val total: Long)

@Dao
interface FinanceDao {
    @Query("SELECT * FROM entries WHERE epochDay BETWEEN :fromDay AND :toDay")
    fun entriesBetween(fromDay: Long, toDay: Long): Flow<List<EntryRow>>

    @Query("SELECT * FROM categories ORDER BY position, name")
    fun categories(): Flow<List<CategoryRow>>

    @Query("SELECT refundOf, SUM(amountMinor) AS total FROM entries WHERE refundOf IS NOT NULL GROUP BY refundOf")
    fun refundedTotals(): Flow<List<RefundedTotal>>

    @Query("SELECT * FROM entries")
    fun watchEntries(): Flow<List<EntryRow>>

    @Query("SELECT * FROM entries")
    suspend fun allEntries(): List<EntryRow>

    @Query("SELECT * FROM categories ORDER BY position, name")
    suspend fun allCategories(): List<CategoryRow>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun entry(id: String): EntryRow?

    @Query("SELECT * FROM entries WHERE id = :id OR refundOf = :id")
    suspend fun entryWithRefunds(id: String): List<EntryRow>

    @Upsert
    suspend fun upsert(entry: EntryRow)

    @Upsert
    suspend fun upsertEntries(entries: List<EntryRow>)

    @Upsert
    suspend fun upsertCategories(categories: List<CategoryRow>)

    @Query("UPDATE entries SET categoryId = :categoryId, type = :type WHERE refundOf = :id")
    suspend fun alignRefunds(id: String, categoryId: String, type: EntryType)

    /** Refunds always follow the entry they refund into its category. */
    @Transaction
    suspend fun save(entry: EntryRow) {
        upsert(entry)
        alignRefunds(entry.id, entry.categoryId, entry.type)
    }

    /** Deletes an entry and its refunds, and returns them so that this can be undone. */
    @Transaction
    suspend fun deleteWithRefunds(id: String): List<EntryRow> =
        entryWithRefunds(id).onEach { deleteEntry(it.id) }

    @Transaction
    suspend fun merge(categories: List<CategoryRow>, entries: List<EntryRow>) {
        upsertCategories(categories)
        upsertEntries(entries)
    }

    @Upsert
    suspend fun upsert(category: CategoryRow)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteEntry(id: String)

    @Query("UPDATE categories SET archived = 1 WHERE id = :id")
    suspend fun archiveCategory(id: String)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM categories")
    suspend fun nextPosition(): Int
}

@Database(entities = [CategoryRow::class, EntryRow::class], version = 2)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun dao(): FinanceDao

    companion object {
        fun open(context: Context): FinanceDatabase =
            Room.databaseBuilder(context, FinanceDatabase::class.java, "fingram.db")
                .addMigrations(AddRefunds)
                .addCallback(SeedCategories)
                .build()
    }
}

/** 1.0 to 1.1. */
private object AddRefunds : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN refundOf TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_entries_refundOf ON entries (refundOf)")
    }
}

/** Fills in the starting categories when the database is first created. */
internal object SeedCategories : RoomDatabase.Callback() {
    private val expense = listOf(
        Triple("groceries", "Groceries", "🛒"),
        Triple("eating_out", "Eating out", "🍽️"),
        Triple("transport", "Transport", "🚕"),
        Triple("home", "Home", "🏠"),
        Triple("bills", "Bills", "🧾"),
        Triple("health", "Health", "💊"),
        Triple("clothes", "Clothes", "👕"),
        Triple("fun", "Fun", "🎬"),
        Triple("education", "Education", "📚"),
        Triple("gifts", "Gifts", "🎁"),
        Triple("travel", "Travel", "✈️"),
        Triple("other_expense", "Other", "📦"),
    )
    private val income = listOf(
        Triple("salary", "Salary", "💼"),
        Triple("side_job", "Side job", "🛠️"),
        Triple("gift_income", "Gift", "🎁"),
        Triple("interest", "Interest", "🏦"),
        Triple("refund", "Refund", "↩️"),
        Triple("other_income", "Other", "💰"),
    )

    /**
     * The stored names by id. They are the same in every language and are translated when shown. A
     * category with any other name was renamed.
     */
    val names: Map<String, String> = (expense + income).associate { it.first to it.second }

    override fun onCreate(db: SupportSQLiteDatabase) {
        val rows = expense.map { it to EntryType.EXPENSE } + income.map { it to EntryType.INCOME }
        rows.forEachIndexed { position, (row, type) ->
            db.execSQL(
                "INSERT INTO categories (id, name, emoji, type, position, archived) VALUES (?, ?, ?, ?, ?, 0)",
                arrayOf<Any>(row.first, row.second, row.third, type.name, position),
            )
        }
    }
}
