package app.fingram

import app.fingram.core.Entry
import app.fingram.core.EntryType
import app.fingram.core.ImportPlan
import app.fingram.core.Period
import app.fingram.core.PeriodUnit
import app.fingram.data.FinanceDatabase
import app.fingram.data.Repository
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Leaving the app for more than a few seconds stops the main page from watching the database, and
 * coming back starts it again. With Room 2.8.0 the watching could silently stay off after that, so
 * edits and deletions did not show until another period was opened.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveUpdatesTest {
    private val day = LocalDate.ofEpochDay(20_000)

    private class Seen(val entries: List<Entry>, val refunded: Map<String, Long>, val analytics: List<Entry>)

    @Test fun everyChangeShowsAfterReturningToTheApp() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        // Like the app's main thread: one thread starts and stops everything.
        val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val missed = mutableListOf<String>()

        // Whether the watching was lost depended on timing, so this leaves and returns many times.
        for (launch in 1..LAUNCHES) {
            val database = FinanceDatabase.open(context)
            val repository = Repository(context, database.dao())
            for (visit in 1..VISITS) {
                val seen = MutableStateFlow<Seen?>(null)
                val period = MutableStateFlow(Period(PeriodUnit.MONTH, day))
                // Started in the same order as in MainViewModel.
                val page = launch(main) {
                    combine(
                        period.flatMapLatest(repository::entries),
                        repository.categories,
                        repository.refunded,
                        repository.allEntries,
                    ) { entries, _, refunded, all -> Seen(entries, refunded, all) }.collect { seen.value = it }
                }
                seen.first { it != null }

                suspend fun expect(change: String, shown: (Seen) -> Boolean) {
                    withTimeoutOrNull(3_000) { seen.first { it != null && shown(it) && it.analytics.size == it.entries.size } }
                        ?: missed.add("$change, launch $launch, visit $visit")
                }

                val entry = Entry("a", EntryType.EXPENSE, 100, "groceries", day)
                repository.save(entry)
                expect("add") { it.entries == listOf(entry) }
                repository.save(entry.copy(amountMinor = 250))
                expect("edit") { it.entries.singleOrNull()?.amountMinor == 250L }
                repository.save(Entry("r", EntryType.EXPENSE, 50, "groceries", day, refundOf = "a"))
                expect("refund") { it.refunded == mapOf("a" to 50L) && it.entries.size == 2 }
                val deleted = repository.deleteEntry("a")
                expect("delete") { it.entries.isEmpty() && it.refunded.isEmpty() }
                repository.restore(deleted)
                expect("undo") { it.entries.size == 2 }
                repository.merge(ImportPlan(emptyList(), listOf(entry.copy(id = "b")), 0, 0, null))
                expect("import") { it.entries.size == 3 }

                repository.deleteEntry("a")
                repository.deleteEntry("b")
                page.cancelAndJoin()
                if (missed.isNotEmpty()) break
            }
            database.close()
            if (missed.isNotEmpty()) break
        }
        main.close()
        assertEquals(emptyList<String>(), missed)
    }

    private companion object {
        const val LAUNCHES = 8
        const val VISITS = 100
    }
}
