package app.fingram.auto

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import app.fingram.core.EntryType
import app.fingram.core.Pending
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "pending")
data class PendingRow(
    @PrimaryKey val id: String,
    /** Package names, separated by spaces. */
    val sources: String,
    val type: EntryType,
    val amountMinor: Long?,
    val merchant: String,
    val time: Long,
    val sure: Boolean,
    val refund: Boolean,
    val provisional: Boolean,
    val categoryId: String?,
    val text: String,
    val status: Pending.Status,
)

/** A notification that was handled. Only a hash of its content is kept, to recognise repeats. */
@Entity(tableName = "notices", primaryKeys = ["hash", "time"])
data class NoticeRow(val hash: String, val time: Long, val shownTime: Long)

/** The category that the user chose last for a merchant. */
@Entity(tableName = "rules", primaryKeys = ["type", "merchant"])
data class RuleRow(val type: EntryType, val merchant: String, val categoryId: String)

@Dao
interface InboxDao {
    @Query("SELECT * FROM pending WHERE status = 'WAITING' ORDER BY time DESC")
    fun waiting(): Flow<List<PendingRow>>

    @Query("SELECT * FROM rules")
    fun rules(): Flow<List<RuleRow>>

    @Query("SELECT * FROM pending WHERE time >= :since")
    suspend fun since(since: Long): List<PendingRow>

    @Query("SELECT * FROM pending WHERE id = :id")
    suspend fun pending(id: String): PendingRow?

    @Query("SELECT * FROM notices WHERE hash = :hash")
    suspend fun notices(hash: String): List<NoticeRow>

    @Upsert
    suspend fun upsert(row: PendingRow)

    @Upsert
    suspend fun upsert(row: NoticeRow)

    @Upsert
    suspend fun upsert(row: RuleRow)

    @Query("UPDATE pending SET categoryId = :categoryId WHERE id = :id")
    suspend fun setCategory(id: String, categoryId: String)

    /** The wording has done its job once there is a decision, so it is erased. */
    @Query("UPDATE pending SET status = :status, text = '' WHERE id = :id")
    suspend fun decide(id: String, status: Pending.Status)

    @Query("DELETE FROM pending WHERE status != 'WAITING' AND time < :before")
    suspend fun forgetDecided(before: Long)

    @Query("DELETE FROM notices WHERE time < :before")
    suspend fun forgetNotices(before: Long)
}

/**
 * Kept apart from the entries, because this file is left out of Android's cloud backup (see
 * res/xml/backup_rules.xml).
 */
@Database(entities = [PendingRow::class, NoticeRow::class, RuleRow::class], version = 1)
abstract class InboxDatabase : RoomDatabase() {
    abstract fun dao(): InboxDao

    companion object {
        fun open(context: Context): InboxDatabase =
            Room.databaseBuilder(context, InboxDatabase::class.java, "inbox.db").build()
    }
}
