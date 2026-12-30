package app.fingram

import android.database.sqlite.SQLiteDatabase
import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.data.FinanceDatabase
import app.fingram.data.Repository
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Builds a database exactly as version 1.0 made it, and opens it with the current version. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpgradeTest {
    @Test fun entriesFromVersion1AreKept() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("fingram.db").apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/app.fingram.data.FinanceDatabase/1.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                run(table.getString("createSql"))
                table.optJSONArray("indices")?.let { for (j in 0 until it.length()) run(it.getJSONObject(j).getString("createSql")) }
            }
            schema.getJSONArray("setupQueries").let { for (i in 0 until it.length()) db.execSQL(it.getString(i)) }
            db.execSQL("INSERT INTO categories VALUES ('mine', 'Coffee', 'C', 'EXPENSE', 3, 0)")
            db.execSQL("INSERT INTO entries VALUES ('old', 'EXPENSE', 150050, 'mine', 20000, 'Latte', 7)")
            db.version = 1
        }

        val repository = Repository(context, FinanceDatabase.open(context).dao())
        val old = Entry("old", EntryType.EXPENSE, 150_050, "mine", LocalDate.ofEpochDay(20_000), "Latte", 7)
        assertEquals(listOf(old), repository.snapshot().entries)
        assertEquals(listOf("Coffee"), repository.snapshot().categories.map { it.name })

        repository.save(Entry("r", EntryType.EXPENSE, 50, "mine", old.date, refundOf = "old"))
        assertEquals(mapOf("old" to 50L), repository.refunded.first())
    }
}
