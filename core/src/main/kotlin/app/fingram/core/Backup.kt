package app.fingram.core

import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject

/** Everything needed to rebuild the app's data on another device. */
data class Backup(val currency: Currency, val categories: List<Category>, val entries: List<Entry>)

class BackupException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { NOT_A_BACKUP, NEWER_VERSION }
}

object BackupFile {
    private const val FORMAT = "fingram-backup"
    private const val VERSION = 1
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    fun write(backup: Backup): String = json.encodeToString(
        FileDto(
            FORMAT,
            VERSION,
            backup.currency.name,
            backup.categories.map { CategoryDto(it.id, it.name, it.emoji, it.type, it.position, it.archived) },
            backup.entries.map {
                EntryDto(
                    it.id, it.type, it.amountMinor, it.categoryId, it.date.toString(), it.note, it.createdAt, it.refundOf,
                )
            },
        ),
    )

    /** @throws BackupException when [text] is not a whole, valid backup. */
    fun read(text: String): Backup = try {
        val root = json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject
        if (root.text("format") != FORMAT) throw BackupException(BackupException.Reason.NOT_A_BACKUP)
        if ((root.text("version")?.toIntOrNull() ?: 0) > VERSION) {
            throw BackupException(BackupException.Reason.NEWER_VERSION)
        }
        json.decodeFromJsonElement<FileDto>(root).toBackup()
    } catch (e: SerializationException) {
        throw BackupException(BackupException.Reason.NOT_A_BACKUP)
    } catch (e: IllegalArgumentException) {
        throw BackupException(BackupException.Reason.NOT_A_BACKUP)
    } catch (e: DateTimeParseException) {
        throw BackupException(BackupException.Reason.NOT_A_BACKUP)
    }

    private fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.content

    private fun FileDto.toBackup(): Backup {
        require(entries.all { it.amountMinor in 1..Money.MAX_MINOR })
        return Backup(
            Currency.valueOf(currency),
            categories.map { Category(it.id, it.name, it.emoji, it.type, it.position, it.archived) },
            entries.map {
                Entry(
                    it.id, it.type, it.amountMinor, it.categoryId, LocalDate.parse(it.date), it.note, it.createdAt,
                    it.refundOf,
                )
            },
        )
    }

    @Serializable
    private class FileDto(
        val format: String,
        val version: Int,
        val currency: String,
        val categories: List<CategoryDto>,
        val entries: List<EntryDto>,
    )

    @Serializable
    private class CategoryDto(
        val id: String,
        val name: String,
        val emoji: String,
        val type: EntryType,
        val position: Int,
        val archived: Boolean = false,
    )

    @Serializable
    private class EntryDto(
        val id: String,
        val type: EntryType,
        val amountMinor: Long,
        val categoryId: String,
        val date: String,
        val note: String = "",
        val createdAt: Long = 0,
        val refundOf: String? = null,
    )
}

/** What importing a backup will do. Nothing already on the device is removed or changed by it. */
data class ImportPlan(
    val categories: List<Category>,
    val entries: List<Entry>,
    val alreadyHere: Int,
    /** Entries that can't be added: a missing category, or a refund that no longer fits its entry. */
    val skipped: Int,
    /** Set only when the device has no entries yet. */
    val currency: Currency?,
)

/**
 * Merges by id, so importing the same file twice adds nothing the second time. What is on the device
 * wins, except that a device with no entries yet takes the names, currency and so on from the file.
 */
fun planImport(backup: Backup, deviceCategories: List<Category>, deviceEntries: List<Entry>): ImportPlan {
    val fresh = deviceEntries.isEmpty()
    val categoryIds = deviceCategories.map { it.id }.toSet()
    val newCategories = backup.categories.distinctBy { it.id }.filter { fresh || it.id !in categoryIds }
    val categories = (deviceCategories + newCategories).associateBy { it.id }

    val known = deviceEntries.associateBy { it.id }.toMutableMap()
    val refunded = deviceEntries.refundedById().toMutableMap()
    val incoming = backup.entries.distinctBy { it.id }
    val (here, missing) = incoming.partition { it.id in known }
    val added = mutableListOf<Entry>()

    // Refunds go last, because each needs the entry that it refunds.
    missing.sortedBy { it.isRefund }.forEach { entry ->
        val accepted = if (entry.refundOf == null) {
            entry.takeIf { categories[it.categoryId]?.type == it.type }
        } else {
            val parent = known[entry.refundOf]?.takeIf { !it.isRefund }
            val total = (refunded[entry.refundOf] ?: 0) + entry.amountMinor
            if (parent != null && total <= parent.amountMinor) {
                refunded[entry.refundOf] = total
                entry.copy(type = parent.type, categoryId = parent.categoryId)
            } else {
                null
            }
        }
        if (accepted != null) {
            known[accepted.id] = accepted
            added += accepted
        }
    }
    return ImportPlan(
        newCategories, added, here.size, missing.size - added.size, backup.currency.takeIf { fresh },
    )
}

/** How much of each entry has been refunded, by entry id. */
fun List<Entry>.refundedById(): Map<String, Long> =
    filter { it.isRefund }.groupBy { it.refundOf!! }.mapValues { (_, refunds) -> refunds.sumOf { it.amountMinor } }
