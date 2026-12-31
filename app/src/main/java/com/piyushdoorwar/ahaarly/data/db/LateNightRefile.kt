package com.piyushdoorwar.ahaarly.data.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.piyushdoorwar.ahaarly.core.time.LateNightDate
import kotlinx.serialization.json.Json

/**
 * DC-03b: entries timed 00:00 to 03:59 take the local date of their own stored time and offset. Only the date
 * changes: no time, value, sync state or version, so nothing is due for Health Connect.
 */
internal fun FoodEntry.onOwnDate(): FoodEntry {
    val own = LateNightDate.corrected(date, eaten_at, eaten_at_offset)
    val snapshot = correctedSnapshot(edit_snapshot)
    return if (own == null && snapshot == null) this else copy(date = own ?: date, edit_snapshot = snapshot ?: edit_snapshot)
}

internal fun DrinkEntry.onOwnDate(): DrinkEntry =
    LateNightDate.corrected(date, consumedAt, offsetSeconds)?.let { copy(date = it) } ?: this

/** An open edit holds a copy of the entry it changes; both must move, or the edit reads as out of date. */
private fun correctedSnapshot(snapshot: String?): String? = snapshot?.let {
    runCatching {
        val original = Json.decodeFromString<FoodEntry>(it)
        LateNightDate.corrected(original.date, original.eaten_at, original.eaten_at_offset)
            ?.let { own -> Json.encodeToString(original.copy(date = own)) }
    }.getOrNull()
}

/**
 * DC-03b: once, in the upgrade's own transaction, before anything reads the rows. A failure rolls back and the
 * next start tries again. The Drive outbox triggers record each moved row like any other change.
 */
internal fun calendarDayMigration() = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val foods = db.query("SELECT id, date, eaten_at, eaten_at_offset, edit_snapshot FROM food_entry").use { rows ->
            buildList {
                while (rows.moveToNext()) {
                    val values = ContentValues()
                    LateNightDate.corrected(rows.getString(1), rows.getLong(2), rows.getInt(3))?.let { values.put("date", it) }
                    correctedSnapshot(if (rows.isNull(4)) null else rows.getString(4))?.let { values.put("edit_snapshot", it) }
                    if (values.size() > 0) add(rows.getString(0) to values)
                }
            }
        }
        val drinks = db.query("SELECT id, date, consumedAt, offsetSeconds FROM drink_entry").use { rows ->
            buildList {
                while (rows.moveToNext())
                    LateNightDate.corrected(rows.getString(1), rows.getLong(2), rows.getInt(3))
                        ?.let { add(rows.getString(0) to ContentValues().apply { put("date", it) }) }
            }
        }
        foods.forEach { (id, values) -> db.update("food_entry", SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(id)) }
        drinks.forEach { (id, values) -> db.update("drink_entry", SQLiteDatabase.CONFLICT_ABORT, values, "id = ?", arrayOf(id)) }
    }
}
