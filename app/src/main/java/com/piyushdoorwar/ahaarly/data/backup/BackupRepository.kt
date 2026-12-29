package com.piyushdoorwar.ahaarly.data.backup

import com.piyushdoorwar.ahaarly.data.db.isLoggedDrink
import com.piyushdoorwar.ahaarly.core.lookup.sourceBadge
import com.piyushdoorwar.ahaarly.core.export.FoodLogCsv
import com.piyushdoorwar.ahaarly.core.storage.NotEnoughSpace
import com.piyushdoorwar.ahaarly.core.storage.StorageSpace
import com.piyushdoorwar.ahaarly.core.dashboard.validDrinkMl
import com.piyushdoorwar.ahaarly.data.db.DRINK_DELETING
import com.piyushdoorwar.ahaarly.data.db.DRINK_LOCAL
import com.piyushdoorwar.ahaarly.data.db.DRINK_PENDING
import com.piyushdoorwar.ahaarly.data.db.DRINK_PROPOSED
import com.piyushdoorwar.ahaarly.data.db.DRINK_SYNCED
import com.piyushdoorwar.ahaarly.data.db.EDIT_APPLIED
import com.piyushdoorwar.ahaarly.data.db.editOriginal
import com.piyushdoorwar.ahaarly.data.db.foodItem
import com.piyushdoorwar.ahaarly.data.db.isLogged
import java.time.ZoneOffset

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.room.withTransaction
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.core.barcode.canonicalBarcode
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.PendingBackupRestore
import com.piyushdoorwar.ahaarly.data.db.imagePaths
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.time.OffsetDateTime
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

internal data class BackupPreview(
    val data: BackupSnapshot, val staging: File, val missingLogEntries: Int,
    val syncThrough: Long? = null,
    // Transient UI context; never serialized into backup files.
    val driveOwner: String? = null,
)

@Serializable
private data class RestorePreferences(
    val settings: BackupPreferences,
    val profile: BackupProfile,
    val photo: String?,
    val previousPhoto: String?,
    val previousChatPhotos: List<String>,
    val syncThrough: Long? = null,
    val restoreWatermark: Long? = null,
)

internal class BackupRepository(
    private val context: Context,
    private val database: AhaarlyDatabase,
    private val settings: SettingsStore,
    private val photos: PhotoStore,
    private val freeSpace: () -> Long = { context.filesDir.usableSpace },
) {
    private val backup = database.backupDao()
    private val day = database.dayDao()
    private val operation = Mutex()
    internal val undo = RestoreUndoFile(File(context.noBackupFilesDir, "restore-undo"))

    /** BK-31: before a restore. False when this phone holds nothing to bring back. */
    suspend fun prepareUndo(): Boolean = withContext(Dispatchers.IO) {
        undo.abandon()
        if (!hasDataToExport()) return@withContext false
        try {
            val target = undo.next()
            write(target::outputStream, withPhotos = false)
            true
        } catch (e: Throwable) {
            undo.abandon()
            throw e
        }
    }

    /** BK-31: when the last restore ran, while it can still be undone. */
    suspend fun undoableRestore(): java.time.Instant? = withContext(Dispatchers.IO) { undo.current()?.second }
    suspend fun inspectUndo(): BackupPreview = inspect(withContext(Dispatchers.IO) { undo.current()?.first }
        ?: throw InvalidBackup("The copy from before the restore is no longer on this phone."))
    suspend fun abandonUndo() = withContext(Dispatchers.IO) { undo.abandon() }
    suspend fun clearUndo() = withContext(Dispatchers.IO) { undo.clear() }

    /** QR-02: a half-written backup must not look like a good one. */
    suspend fun export(uri: Uri) = writePickedDocument(context, uri) { open -> write(open) }

    suspend fun export(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        write(file::outputStream, digest)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** BK-29: logged food and drink only; a food with a linked drink is one line with the volume. */
    internal suspend fun foodLogLines(): List<FoodLogCsv.Line> = withContext(Dispatchers.IO) {
        val (foods, drinks) = database.withTransaction { backup.entries().filter { it.isLogged() } to database.drinkDao().all().filter { it.isLoggedDrink() } }
        val linked = drinks.filter { it.foodEntryId != null }.associateBy { it.foodEntryId }
        val ids = foods.map { it.id }.toSet()
        foods.map { row ->
            val item = row.foodItem()
            FoodLogCsv.Line(row.date, row.eaten_at, row.eaten_at_offset, item.mealType.label, false, row.name, row.brand, row.quantity, row.unit,
                linked[row.id]?.volumeMl, item.allValues(),
                sourceBadge(row.basis, row.catalog_version, row.my_food_id) ?: if (row.source == "claude") "Estimate" else "", row.note)
        } + drinks.filter { it.foodEntryId !in ids }.map { FoodLogCsv.Line(it.date, it.consumedAt, it.offsetSeconds, "", true, it.label, volumeMl = it.volumeMl) }
    }

    internal suspend fun exportFoodLog(uri: Uri, days: ClosedRange<LocalDate>) = writePickedDocument(context, uri) { open ->
        val text = FoodLogCsv.write(foodLogLines().filter { LocalDate.parse(it.day) in days })
        withContext(Dispatchers.IO) { open().use { it.write(text.toByteArray()) } }
    }

    suspend fun hasLocalData() = backup.hasLocalData()

    suspend fun hasDataToExport() = backup.hasDataToExport()

    private suspend fun write(outputStream: () -> OutputStream, digest: MessageDigest? = null,
        withPhotos: Boolean = true) = withContext(Dispatchers.IO) {
        operation.withLock {
            photos.keepRetainedPhotos {
                val preferences = settings.values.first()
                val plan = com.piyushdoorwar.ahaarly.data.prefs.FixedMealPlanStore(context).current()
                val snapshot = database.withTransaction {
                    val messages = backup.messages()
                    val images = if (!withPhotos) mutableMapOf<String, File>() else messages.asSequence().flatMap { it.imagePaths().asSequence() }.distinct()
                        .filter(::isChatImagePath).map { it to photos.file(it) }.filter { it.second.isFile }.toMap().toMutableMap()
                    preferences.profilePhoto?.takeIf { withPhotos }?.let(photos::profilePhoto)?.takeIf(File::isFile)?.let {
                        images[BackupCodec.PROFILE_IMAGE] = it
                    }
                    BackupSnapshot(backup.entries(), backup.conversations(), messages, day.foods(),
                        backup.actions(), backup.usage(), BackupProfile(preferences.profileName, preferences.aboutMe),
                        BackupPreferences(photoDays = preferences.photoDays, dashboard = preferences.dashboard, mealPlanSuggestion = preferences.mealPlanSuggestion,
                            hideRecentsPreview = preferences.hideRecentsPreview, theme = preferences.theme.key, waterReminder = preferences.waterReminder,
                            mealPlan = plan.takeIf { it.slots.isNotEmpty() || it.chat.isNotEmpty() }), images, database.drinkDao().all())
                }
                val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
                spaceFor(databaseSize() + images(snapshot)) {
                    outputStream().buffered().use { BackupCodec.write(it, snapshot, OffsetDateTime.now().toString(), version, digest) }
                }
            }
        }
    }

    /** QR-02: checks first, and names a disk that filled up on the way the same way. */
    private suspend fun <T> spaceFor(expectedBytes: Long, work: suspend () -> T): T {
        StorageSpace.require(context.filesDir, expectedBytes, freeSpace())
        return try { work() } catch (e: Exception) {
            if (e !is NotEnoughSpace && StorageSpace.isFull(e)) throw NotEnoughSpace(StorageSpace.needed(expectedBytes), e)
            throw e
        }
    }

    private fun databaseSize(): Long = database.openHelper.databaseName?.let(context::getDatabasePath)
        ?.let { it.length() + File(it.path + "-wal").length() } ?: 0

    // Photos are written as base64, a third larger than the file.
    private fun images(snapshot: BackupSnapshot): Long = snapshot.images.values.sumOf(File::length) * 4 / 3

    /** QR-02: the Drive snapshot copies the rows, and the first one every photo. */
    suspend fun requireSnapshotSpace(withPhotos: Boolean) = withContext(Dispatchers.IO) {
        val photoBytes = if (withPhotos) backup.messages().flatMap { it.imagePaths() }.distinct().filter(::isChatImagePath)
            .sumOf { photos.file(it).length() } else 0
        StorageSpace.require(context.filesDir, databaseSize() + photoBytes, freeSpace())
    }

    suspend fun inspect(uri: Uri): BackupPreview {
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: 0
        return inspect(size) { context.contentResolver.openInputStream(uri) ?: throw IOException() }
    }

    suspend fun inspect(file: File) = inspect(file.length(), file::inputStream)

    private suspend fun inspect(size: Long, inputStream: () -> InputStream) = spaceFor(size) { inspect(inputStream) }

    private suspend fun inspect(inputStream: () -> InputStream): BackupPreview = withContext(Dispatchers.IO) {
        val staging = Files.createTempDirectory(context.cacheDir.toPath(), "import-").toFile()
        try {
            val data = inputStream().buffered().use { BackupCodec.read(it, staging) }
            validate(data)
            val missingLogEntries = database.withTransaction {
                data.missingLogEntries(backup.loggedFoodIds(), database.drinkDao().loggedIds())
            }
            BackupPreview(data, staging, missingLogEntries)
        } catch (e: Exception) {
            staging.deleteRecursively()
            throw e
        }
    }

    internal suspend fun inspectIncremental(data: BackupSnapshot, staging: File, through: Long): BackupPreview {
        validate(data)
        val missing = database.withTransaction {
            data.missingLogEntries(backup.loggedFoodIds(), database.drinkDao().loggedIds())
        }
        return BackupPreview(data, staging, missing, through)
    }

    suspend fun discard(preview: BackupPreview) = withContext(Dispatchers.IO) { preview.staging.deleteRecursively() }

    /** BK-05/BK-06: install new files at unique paths, then commit their references with the Room rows. */
    suspend fun restore(preview: BackupPreview) = withContext(Dispatchers.IO + NonCancellable) {
        operation.withLock {
            photos.keepRetainedPhotos {
                if (backup.pendingRestore() != null) throw RestoreNeedsRecovery()
                if (!preview.staging.isDirectory || preview.data.images.values.any { !it.isFile })
                    throw RestorePreviewExpired("The inspected backup is no longer available. Select it again.")
                val data = preview.data
                spaceFor(data.images.values.sumOf(File::length) + databaseSize()) { }
                val newFiles = mutableListOf<File>()
                val photoPaths = mutableMapOf<String, String>()
                fun storeImage(original: String, target: File) {
                    val source = data.images[original] ?: return
                    target.parentFile?.mkdirs()
                    newFiles.add(target)
                    source.copyTo(target)
                }
                completeRestoreAttempt(
                    hasPending = { backup.pendingRestore() != null },
                    rollbackFiles = { newFiles.forEach { runCatching { it.delete() } } },
                    discardStaging = { preview.staging.deleteRecursively() },
                    finish = { applyPendingRestore() },
                ) {
                    val restoredMessages = data.messages.map { message ->
                        val paths = message.imagePaths().map { original ->
                            photoPaths.getOrPut(original) {
                                val path = "${original.substringBefore('/')}/${UUID.randomUUID()}.jpg"
                                storeImage(original, photos.file(path))
                                path
                            }
                        }
                        message.copy(image_paths = paths.takeIf(List<String>::isNotEmpty)?.let { Json.encodeToString(it) })
                    }
                    val profilePhoto = if (BackupCodec.PROFILE_IMAGE in data.images) {
                        "${UUID.randomUUID()}.jpg".also { storeImage(BackupCodec.PROFILE_IMAGE, photos.profilePhoto(it)) }
                    } else null
                    val previousProfilePhoto = settings.values.first().profilePhoto
                    database.withTransaction {
                        if (preview.driveOwner != null && settings.values.first().account?.id != preview.driveOwner)
                            throw RestorePreviewExpired("The Google account changed. Select the backup again.")
                        val missing = data.missingLogEntries(backup.loggedFoodIds(), database.drinkDao().loggedIds())
                        if (missing != preview.missingLogEntries)
                            throw RestoreReviewChanged(preview.copy(missingLogEntries = missing))
                        val previousChatPhotos = backup.messages().flatMap { it.imagePaths() }.distinct().filter(::isChatImagePath)
                        database.myFoodCatalog().clear()
                        backup.clearActions()
                        backup.clearMessages()
                        backup.clearConversations()
                        database.drinkDao().clear()
                        backup.clearEntries()
                        backup.clearFoods()
                        day.clearUsage()
                        backup.insertConversations(data.conversations)
                        backup.insertMessages(restoredMessages)
                        day.insertEntries(data.entries)
                        database.drinkDao().restore(data.drinks)
                        backup.insertFoods(data.foods)
                        backup.insertActions(data.actions)
                        backup.insertUsage(data.usage)
                        // Capture the restore watermark in the same transaction as the row replacement.
                        // Recovery must not acknowledge a later user edit.
                        val restore = RestorePreferences(data.settings, data.profile, profilePhoto,
                            previousProfilePhoto, previousChatPhotos, preview.syncThrough,
                            database.syncOutbox().lastChangeTime())
                        backup.insertRestore(PendingBackupRestore(data = Json.encodeToString(restore)))
                    }
                }
                runCatching { undo.commit() }
            }
        }
    }

    suspend fun recover(): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        operation.withLock { photos.keepRetainedPhotos {
            // BK-31: a restore finished here after an interruption keeps the copy it wrote.
            applyPendingRestore().also { restored -> runCatching { if (restored) undo.commit() else undo.abandon() } }
        } }
    }
    suspend fun hasPendingRestore() = backup.pendingRestore() != null

    private suspend fun applyPendingRestore(): Boolean {
        val pending = backup.pendingRestore() ?: return false
        val value = Json.decodeFromString<RestorePreferences>(pending.data)
        settings.restoreBackup(value.settings, value.profile, value.photo)
        // Old photos are no longer referenced. Cleanup must not obstruct recovery.
        value.previousPhoto?.let { runCatching { photos.profilePhoto(it).delete() } }
        value.previousChatPhotos.forEach { runCatching { photos.file(it).delete() } }
        database.withTransaction {
            value.syncThrough?.let { through ->
                val outbox = database.syncOutbox()
                // Clear only the changes produced by the restore transaction; preserve subsequent writes.
                value.restoreWatermark?.let { outbox.acknowledgeThrough(it) }
                backedUpSettings(settings.values.first()).forEach { row ->
                    if (outbox.insertSetting(row) == -1L) outbox.updateSetting(row.id, row.data)
                    // Settings restoration is explicit and transactional; acknowledge only this exact record.
                    outbox.pending().firstOrNull { it.table_name == "settings" && it.row_id == row.id }?.let {
                        outbox.acknowledge(it.table_name, it.row_id, it.changed_at)
                    }
                }
                outbox.observeAppliedTime(through)
            }
            backup.finishRestore()
        }
        return true
    }

    private fun validate(data: BackupSnapshot) {
        val chats = data.conversations.map { it.id }.toSet()
        val messages = data.messages.map { it.id }.toSet()
        val chatPhotoPaths = data.messages.flatMap { it.imagePaths() }.toSet()
        if (data.messages.any { it.chat_id !in chats } || data.actions.any { it.message_id !in messages } ||
            chatPhotoPaths.any { !isChatImagePath(it) }
        ) throw InvalidBackup("The backup contains inconsistent data.")
        if (chats.size != data.conversations.size || messages.size != data.messages.size ||
            data.entries.distinctBy { it.id }.size != data.entries.size || data.foods.distinctBy { it.id }.size != data.foods.size ||
            data.actions.distinctBy { it.id }.size != data.actions.size || data.usage.distinctBy { it.id }.size != data.usage.size ||
            data.usage.any { it.uid.isBlank() } || data.usage.distinctBy { it.uid }.size != data.usage.size
        ) throw InvalidBackup("The backup contains repeated records.")
        data.conversations.forEach { it.daily_date?.let(LocalDate::parse) }
        data.messages.forEach {
            LocalDate.parse(it.date)
            if (Json.parseToJsonElement(it.api_content) !is JsonArray) throw InvalidBackup("The backup contains an invalid message.")
        }
        val foodIds = data.entries.map { it.id }.toSet()
        if (data.drinks.distinctBy { it.id }.size != data.drinks.size ||
            data.drinks.mapNotNull { it.foodEntryId }.let { it.distinct().size != it.size }
        ) throw InvalidBackup("The backup contains repeated drinks.")
        data.drinks.forEach {
            LocalDate.parse(it.date)
            ZoneOffset.ofTotalSeconds(it.offsetSeconds)
            if (it.id.isBlank() || it.label.isBlank() || !validDrinkMl(it.volumeMl) || it.syncVersion < 1 ||
                it.status !in setOf(DRINK_PROPOSED, DRINK_LOCAL, DRINK_PENDING, DRINK_SYNCED, DRINK_DELETING) ||
                it.foodEntryId?.let { id -> id !in foodIds } == true ||
                it.proposalMessageId?.let { id -> id !in messages } == true
            ) throw InvalidBackup("The backup contains an invalid drink.")
        }
        data.settings.dashboard?.let { dashboard ->
            if (dashboard.bottleMl != null && !validDrinkMl(dashboard.bottleMl)) {
                throw InvalidBackup("The backup contains an invalid bottle size.")
            }
            dashboard.targets.forEach { (date, targets) ->
                LocalDate.parse(date)
                if (listOfNotNull(targets.calories, targets.protein, targets.fluids, targets.steps).any { it < 1 }) {
                    throw InvalidBackup("The backup contains an invalid dashboard target.")
                }
            }
        }
        data.entries.forEach { row ->
            LocalDate.parse(row.date)
            if (Json.decodeFromString<Map<String, Double>>(row.nutrients).values.any { value -> !value.isFinite() }) {
                throw InvalidBackup("The backup contains an invalid food entry.")
            }
            val original = row.editOriginal()
            if (original != null) {
                LocalDate.parse(original.date)
                if (original.id == row.id || original.edit_snapshot != null || !original.isLogged() ||
                    row.status !in setOf("proposed", EDIT_APPLIED) || row.proposal_message_id == null ||
                    original.foodItem().allValues().values.any { !it.isFinite() }) {
                    throw InvalidBackup("The backup contains an invalid food edit.")
                }
            } else if (row.status == EDIT_APPLIED) throw InvalidBackup("The backup contains an invalid food edit.")
        }
        val foods = data.foods.map { Json.decodeFromString<MyFood>(it.data) }
        val barcodes = foods.mapNotNull(MyFood::barcode)
        // BK-20: a food missing required fields restores as Needs review; malformed numbers still refuse.
        val malformed = foods.any { food ->
            food.nutrients.any { (key, value) -> NutrientCatalog[key] == null || !value.isFinite() || value < 0 } ||
                food.barcode?.let { canonicalBarcode(it) != it } == true || !food.hasValidProvenance()
        }
        if (barcodes.size != barcodes.toSet().size || malformed) {
            throw InvalidBackup("The backup contains an invalid saved food.")
        }
        data.images.forEach { (path, file) ->
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, info)
            val isProfile = path == BackupCodec.PROFILE_IMAGE
            val validSize = if (isProfile) info.outWidth in 1..512 && info.outWidth == info.outHeight
                else info.outWidth in 1..1568 && info.outHeight in 1..1568
            if (!validSize || info.outMimeType != "image/jpeg" || (!isProfile && path !in chatPhotoPaths)) {
                throw InvalidBackup("The backup contains an invalid photo.")
            }
        }
    }

    private fun isChatImagePath(path: String) = path != BackupCodec.PROFILE_IMAGE && BackupCodec.imagePathValid(path)
}
