package com.piyushdoorwar.ahaarly.data.backup

import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonGenerator
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.piyushdoorwar.ahaarly.core.chat.PhotoPolicy
import com.piyushdoorwar.ahaarly.core.dashboard.DashboardPreferences
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.data.db.ChatActionRow
import com.piyushdoorwar.ahaarly.data.db.ChatMessage
import com.piyushdoorwar.ahaarly.data.db.Conversation
import com.piyushdoorwar.ahaarly.data.db.FoodEntry
import com.piyushdoorwar.ahaarly.data.db.DrinkEntry
import com.piyushdoorwar.ahaarly.data.db.StoredFood
import com.piyushdoorwar.ahaarly.data.db.UsageRow
import com.piyushdoorwar.ahaarly.data.db.isLogged
import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.data.db.onOwnDate
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class BackupProfile(val name: String = "", val about_me: AboutMe = AboutMe())

@Serializable
internal data class BackupPreferences(
    val model: String? = null,
    @SerialName("summary_model") val summaryModel: String? = null,
    val effort: String = "medium",
    @SerialName("photo_retention_days") val photoDays: Int = PhotoPolicy.DEFAULT_RETENTION_DAYS,
    val dashboard: DashboardPreferences? = null,
    @SerialName("meal_plan_suggestion") val mealPlanSuggestion: Boolean = true,
    /** ST-27: absent in older backups, which then restore the default (On). */
    @SerialName("hide_recents_preview") val hideRecentsPreview: Boolean = true,
    /** DX-40: absent in older backups, which then follow the device. */
    val theme: String = "device",
    /** DH-33: absent in older backups, which then restore the defaults (On). */
    val waterReminder: com.piyushdoorwar.ahaarly.core.dashboard.WaterReminderSettings? = null,
    /** MP-68: the fixed plan and its small chat; absent in older backups and in incremental sync. */
    @SerialName("meal_plan") val mealPlan: com.piyushdoorwar.ahaarly.core.plan.FixedMealPlan? = null,
)

internal data class BackupSnapshot(
    val entries: List<FoodEntry>,
    val conversations: List<Conversation>,
    val messages: List<ChatMessage>,
    val foods: List<StoredFood>,
    val actions: List<ChatActionRow>,
    val usage: List<UsageRow>,
    val profile: BackupProfile,
    val settings: BackupPreferences,
    val images: Map<String, File>,
    val drinks: List<DrinkEntry> = emptyList(),
) {
    /** DC-03b: entries the old rule filed a day early, each on its own date; running it again changes nothing. */
    fun onCalendarDays(): BackupSnapshot =
        copy(entries = entries.map(FoodEntry::onOwnDate), drinks = drinks.map(DrinkEntry::onOwnDate))

    /** BK-23: include a logged entry only if the backup would restore it to the log. */
    fun missingLogEntries(foodIds: List<String>, drinkIds: List<String>): Int {
        val backedUpFoods = entries.filter(FoodEntry::isLogged).mapTo(mutableSetOf(), FoodEntry::id)
        val backedUpDrinks = drinks.filter(DrinkEntry::isLoggedDrink).mapTo(mutableSetOf(), DrinkEntry::id)
        return foodIds.count { it !in backedUpFoods } + drinkIds.count { it !in backedUpDrinks }
    }
}

internal class InvalidBackup(message: String) : IllegalArgumentException(message)

internal object BackupMigrations {
    const val CURRENT = 3

    fun validate(version: Int) {
        if (version > CURRENT) throw InvalidBackup("This backup needs a newer version of Ahaarly.")
        if (version !in 1..CURRENT) throw InvalidBackup("This backup version isn't supported.")
    }
}

/** BK-02, BK-04: stream the envelope and each image, holding one JSON row at a time. */
internal object BackupCodec {
    private const val FORMAT = "ahaarly-backup"
    /** DC-03b: says the entries are filed by calendar day; absent in backups made under the 04:00 rule. */
    private const val CALENDAR_DAYS = "calendar"
    const val PROFILE_IMAGE = "profile/photo.jpg"
    private const val MAX_PHOTO_BYTES = 8 * 1024 * 1024
    // SEC-17: a backup file is untrusted until I confirm it. Past a limit nothing is restored.
    const val MAX_PHOTOS = 20_000
    const val MAX_ROWS = 200_000
    const val MAX_ROW_BYTES = 2 * 1024 * 1024
    const val TOO_LARGE = "This file is too large to be an Ahaarly backup."
    private val photoName = Regex("[a-zA-Z0-9_-]{1,120}\\.jpg")
    private val factory = JsonFactory()
    private val json = Json { ignoreUnknownKeys = true }

    fun imagePathValid(path: String): Boolean {
        if (path == PROFILE_IMAGE) return true
        val parts = path.split('/')
        return parts.size == 2 && runCatching { LocalDate.parse(parts[0]).toString() == parts[0] }.getOrDefault(false) &&
            photoName.matches(parts[1])
    }

    fun write(
        output: OutputStream, snapshot: BackupSnapshot, exportedAt: String, appVersion: String,
        contentDigest: MessageDigest? = null,
    ) {
        val digestStream = contentDigest?.let { DigestOutputStream(output, it).apply { on(false) } }
        factory.createGenerator(digestStream ?: output).use { writer ->
            writer.writeStartObject()
            writer.writeStringField("format", FORMAT)
            writer.writeNumberField("version", BackupMigrations.CURRENT)
            writer.writeStringField("exported_at", exportedAt)
            writer.writeStringField("app_version", appVersion)
            writer.writeStringField("food_day", CALENDAR_DAYS)
            // BK-12: an export's timestamp and app version change independently of backup data.
            writer.flush()
            digestStream?.on(true)
            writer.rows("food_entries", snapshot.entries)
            writer.rows("drink_entries", snapshot.drinks)
            writer.rows("conversations", snapshot.conversations)
            writer.rows("messages", snapshot.messages)
            writer.rows("my_foods", snapshot.foods)
            writer.rows("chat_actions", snapshot.actions)
            writer.rows("usage_log", snapshot.usage)
            writer.writeFieldName("profile")
            writer.writeRawValue(json.encodeToString(snapshot.profile))
            writer.writeFieldName("settings")
            writer.writeRawValue(json.encodeToString(snapshot.settings))
            writer.writeObjectFieldStart("images")
            snapshot.images.toSortedMap().forEach { (path, file) ->
                file.inputStream().use { photo ->
                    writer.writeFieldName(path)
                    writer.writeBinary(photo, -1)
                }
            }
            writer.writeEndObject()
            writer.writeEndObject()
        }
    }

    fun read(input: InputStream, stage: File): BackupSnapshot = factory.createParser(input).use { reader ->
        reader.expect(reader.nextToken(), JsonToken.START_OBJECT)
        val fields = mutableSetOf<String>()
        var version = 0
        var calendarDays = false
        var entries = emptyList<FoodEntry>()
        var drinks = emptyList<DrinkEntry>()
        var conversations = emptyList<Conversation>()
        var messages = emptyList<ChatMessage>()
        var foods = emptyList<StoredFood>()
        var actions = emptyList<ChatActionRow>()
        var usage = emptyList<UsageRow>()
        var profile = BackupProfile()
        var settings = BackupPreferences()
        var images = emptyMap<String, File>()
        while (reader.nextToken() != JsonToken.END_OBJECT) {
            reader.expect(reader.currentToken(), JsonToken.FIELD_NAME)
            val name = reader.currentName()
            if (!fields.add(name)) throw InvalidBackup("The backup has a repeated field.")
            reader.nextToken()
            when (name) {
                "format" -> if (reader.valueAsString != FORMAT) throw InvalidBackup("Choose an Ahaarly backup file.")
                "version" -> {
                    reader.expect(reader.currentToken(), JsonToken.VALUE_NUMBER_INT)
                    version = reader.intValue
                    BackupMigrations.validate(version)
                }
                "food_day" -> {
                    reader.expect(reader.currentToken(), JsonToken.VALUE_STRING)
                    calendarDays = reader.valueAsString == CALENDAR_DAYS
                }
                "food_entries" -> entries = reader.rows()
                "drink_entries" -> drinks = reader.rows()
                "conversations" -> conversations = reader.rows()
                "messages" -> messages = reader.rows()
                "my_foods" -> foods = reader.rows()
                "chat_actions" -> actions = reader.rows()
                "usage_log" -> usage = reader.rows()
                "profile" -> profile = reader.row()
                "settings" -> settings = reader.row()
                "images" -> images = reader.images(stage)
                else -> reader.skipChildren()
            }
        }
        if (!fields.containsAll(setOf("format", "version", "food_entries", "messages", "my_foods", "usage_log")) ||
            (version >= 2 && "drink_entries" !in fields) || reader.nextToken() != null
        ) throw InvalidBackup("The backup file is incomplete or invalid.")
        // BK-22: a retention option from a newer/older app must not block restoring the log.
        val restoredSettings = if (settings.photoDays in PhotoPolicy.retentionOptions) settings
            else settings.copy(photoDays = PhotoPolicy.DEFAULT_RETENTION_DAYS)
        BackupSnapshot(entries, conversations, messages, foods, actions, usage, profile, restoredSettings, images, drinks)
            .let { if (calendarDays) it else it.onCalendarDays() }
    }

    private inline fun <reified T> JsonGenerator.rows(name: String, rows: List<T>) {
        writeArrayFieldStart(name)
        rows.forEach { writeRawValue(json.encodeToString(it)) }
        writeEndArray()
    }

    private inline fun <reified T> JsonParser.rows(): List<T> {
        expect(currentToken(), JsonToken.START_ARRAY)
        return buildList {
            while (nextToken() != JsonToken.END_ARRAY) {
                if (size == MAX_ROWS) throw InvalidBackup(TOO_LARGE)
                add(row<T>())
            }
        }
    }

    private inline fun <reified T> JsonParser.row(): T {
        expect(currentToken(), JsonToken.START_OBJECT)
        val bytes = ByteArrayOutputStream()
        factory.createGenerator(LimitedOutput(bytes, MAX_ROW_BYTES, TOO_LARGE)).use { it.copyCurrentStructure(this) }
        return json.decodeFromString(bytes.toString(Charsets.UTF_8.name()))
    }

    private fun JsonParser.images(stage: File): Map<String, File> {
        expect(currentToken(), JsonToken.START_OBJECT)
        return buildMap {
            while (nextToken() != JsonToken.END_OBJECT) {
                expect(currentToken(), JsonToken.FIELD_NAME)
                val path = currentName()
                if (!imagePathValid(path) || containsKey(path)) throw InvalidBackup("The backup contains an invalid photo path.")
                expect(nextToken(), JsonToken.VALUE_STRING)
                if (size == MAX_PHOTOS) throw InvalidBackup(TOO_LARGE)
                val file = File.createTempFile("image-", ".jpg", stage)
                put(path, file)
                LimitedOutput(file.outputStream(), MAX_PHOTO_BYTES, "The backup contains a photo that is too large.").use { readBinaryValue(it) }
            }
        }
    }

    private fun JsonParser.expect(actual: JsonToken?, expected: JsonToken) {
        if (actual != expected) throw InvalidBackup("The backup file is incomplete or invalid.")
    }

    private class LimitedOutput(output: OutputStream, private val limit: Int, private val problem: String) : FilterOutputStream(output) {
        private var written = 0
        override fun write(value: Int) {
            checkLength(1)
            out.write(value)
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            checkLength(length)
            out.write(bytes, offset, length)
        }

        private fun checkLength(length: Int) {
            written += length
            if (written > limit) throw InvalidBackup(problem)
        }
    }
}
