package com.piyushdoorwar.ahaarly.data.secure

import android.app.Application
import android.graphics.Bitmap
import androidx.room.Room
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import com.piyushdoorwar.ahaarly.core.model.MyFood
import com.piyushdoorwar.ahaarly.core.model.NutrientCatalog
import com.piyushdoorwar.ahaarly.data.backup.BackupRepository
import com.piyushdoorwar.ahaarly.data.db.*
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecureBackupReliabilityTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private fun wrappingKey(): Aead {
        AeadConfig.register()
        return KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }
    private val apiValue = "invented-api-fixture-" + "0123456789"
    private val sessionValue = "invented-session-fixture-" + "9876543210"

    @Test fun `GA-L2a deletion recovery marker survives auth cleanup and ordinary account refresh`() = runBlocking {
        val settings = SettingsStore(context)
        val account = com.piyushdoorwar.ahaarly.core.auth.SignedInAccount(
            UUID.randomUUID().toString(), "fixture@example.invalid", "Fixture")
        try {
            settings.saveAccount(account, 100L)
            settings.setDeletionCheckRequired(true)
            settings.clearAccount()
            assertTrue(SettingsStore(context).values.first().deletionCheckRequired)
            settings.saveAccount(account, 101L)
            assertTrue(settings.values.first().deletionCheckRequired)
            settings.saveAccount(account, 102L, verifiedSignIn = true)
            assertFalse(settings.values.first().deletionCheckRequired)
        } finally {
            settings.setDeletionCheckRequired(false)
            settings.clearAccount()
        }
    }

    @Test fun `RL-29 ST-02 GA-05 encrypted stores persist ciphertext round trip and clear`() = runBlocking {
        val apiMaster = wrappingKey()
        val sessionMaster = wrappingKey()
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val dir = File(context.cacheDir, "secure-test-" + UUID.randomUUID()).apply { mkdirs() }
        val apiFile = File(dir, "secrets.preferences_pb")
        val sessionFile = File(dir, "auth_session.preferences_pb")
        val apiPrefs = PreferenceDataStoreFactory.create(scope = scope) { apiFile }
        val sessionPrefs = PreferenceDataStoreFactory.create(scope = scope) { sessionFile }
        fun api() = ApiKeyStore(apiPrefs, { apiMaster }, { apiMaster })
        fun session() = SessionStore(sessionPrefs, { sessionMaster }, { sessionMaster })
        try {
            api().save(apiValue); session().save(sessionValue)
            assertEquals(apiValue, api().useSaved())
            assertEquals("6789", api().ending())
            assertEquals(sessionValue, session().useSaved())
            assertEquals(setOf("key_ciphertext", "keyset_ciphertext"), apiPrefs.data.first().asMap().keys.map { it.name }.toSet())
            assertEquals(setOf("session_ciphertext", "session_keyset"), sessionPrefs.data.first().asMap().keys.map { it.name }.toSet())
            for (file in listOf(apiFile, sessionFile)) {
                assertTrue("Missing persisted preferences: " + file.name, file.isFile && file.length() > 0)
                val persisted = file.readBytes().toString(Charsets.ISO_8859_1)
                assertFalse(persisted.contains(apiValue))
                assertFalse(persisted.contains(sessionValue))
                assertFalse(persisted.contains(java.util.Base64.getEncoder().encodeToString(apiValue.encodeToByteArray())))
                assertFalse(persisted.contains(java.util.Base64.getEncoder().encodeToString(sessionValue.encodeToByteArray())))
            }
            // Authentication lifecycle clears SessionStore; BYOK has its own explicit remove action.
            session().clear()
            assertNull(session().useSaved())
            assertEquals(apiValue, api().useSaved())
            api().clear()
            assertNull(api().useSaved())
            assertTrue(apiPrefs.data.first().asMap().isEmpty())
            assertTrue(sessionPrefs.data.first().asMap().isEmpty())
        } finally { scope.cancel(); dir.deleteRecursively() }
    }


    @Test fun `RL-26 GA-03 authoritative sign out clears credentials but preserves actual local stores`() = runBlocking {
        val master = wrappingKey()
        val api = ApiKeyStore(context, { master }, { master })
        val session = SessionStore(context, { master }, { master })
        val settings = SettingsStore(context)
        val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java).build()
        val dao = db.dayDao()
        val date = "2026-12-10"
        val owner = UUID.randomUUID().toString()
        val account = com.piyushdoorwar.ahaarly.core.auth.SignedInAccount(owner, "fixture@example.invalid", "Fixture")
        val chat = Conversation("session-chat", date, 1, 2, "Fixture chat")
        val message = ChatMessage("session-message", date, "assistant", "Fixture reply",
            api_content = "[]", created_at = 1, chat_id = chat.id)
        val food = FoodEntry("session-food", date, 1, 0, "lunch", "Fixture meal", null,
            100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}", "high", null,
            proposal_message_id = message.id, status = "synced", hc_record_id = "fixture-hc",
            hc_version = 3, created_at = 1, updated_at = 2)
        try {
            api.save(apiValue)
            session.save(sessionValue)
            settings.saveProfile("Fixture profile", AboutMe(goal = "maintain"), null, null)
            assertTrue(settings.claimLocalLibrary(owner))
            settings.saveAccount(account, 100L)
            dao.insertConversation(chat); dao.insert(message); dao.insertEntries(listOf(food))
            MyFoodRepository(db).save(MyFood(name = "Fixture library food", portion = 100.0, unit = "g",
                nutrients = NutrientCatalog.required.associate { it.key to 0.0 }))
            val library = dao.foods()
            val before = settings.values.first()
            for (status in listOf(401, 403)) {
                session.save(sessionValue)
                settings.saveAccount(account, 100L)
                assertTrue(com.piyushdoorwar.ahaarly.ui.auth.rejectCurrentSession(status, sessionValue,
                    currentToken = { session.useSaved() },
                    signOut = {
                        com.piyushdoorwar.ahaarly.ui.auth.clearAuthenticationState(
                            clearSession = { session.clear() }, clearAccount = { settings.clearAccount() })
                    }))
                assertNull(session.useSaved())
                val after = settings.values.first()
                assertNull(after.account)
                assertNull(after.accountCheckedAt)
                assertEquals(before.profileName, after.profileName)
                assertEquals(before.aboutMe, after.aboutMe)
                assertEquals(before.profileSyncVersion, after.profileSyncVersion)
                assertEquals(apiValue, api.useSaved())
                assertEquals(chat, dao.conversation(chat.id))
                assertEquals(message, dao.message(message.id))
                assertEquals(food, dao.entry(food.id))
                assertEquals(library, dao.foods())
                assertFalse(settings.claimLocalLibrary(UUID.randomUUID().toString()))
                assertTrue(settings.claimLocalLibrary(owner))
            }
        } finally { db.close(); api.clear(); session.clear(); settings.clearAccount() }
    }

    @Test fun `RL-29 BK-03 BK-05 BK-06 manual restore preserves domain rows photos and secrets`() = runBlocking {
        val master = wrappingKey()
        val api = ApiKeyStore(context, { master }, { master })
        val session = SessionStore(context, { master }, { master })
        val settings = SettingsStore(context)
        val photos = PhotoStore(context)
        val db = Room.inMemoryDatabaseBuilder(context, AhaarlyDatabase::class.java)
            .build()
        // Manual restore needs the clock row, not incremental sync triggers or Android assets.
        db.openHelper.writableDatabase.execSQL("INSERT INTO sync_clock (id, last_change) VALUES (1, 0)")
        val dao = db.dayDao()
        val tables = db.backupDao()
        val file = File.createTempFile("manual-backup-", ".json", context.cacheDir)
        val date = "2026-12-10"
        val imagePath = "$date/${UUID.randomUUID()}.jpg"
        val profileName = "${UUID.randomUUID()}.jpg"
        fun jpeg(target: File): ByteArray {
            target.parentFile?.mkdirs()
            val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.BLUE)
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            return target.readBytes()
        }
        try {
            api.clear(); session.clear()
            api.save(apiValue); session.save(sessionValue)
            val chatBytes = jpeg(photos.file(imagePath))
            val profileBytes = jpeg(photos.profilePhoto(profileName))
            settings.saveProfile("Invented profile", AboutMe(), null, null)
            settings.setProfilePhoto(profileName)
            val chat = Conversation("chat", date, 1, 2, "Invented chat")
            val message = ChatMessage("message", date, "assistant", "Invented reply",
                image_paths = Json.encodeToString(listOf(imagePath)), api_content = "[]", created_at = 1, chat_id = chat.id)
            val food = FoodEntry("food", date, 1, 0, "lunch", "Invented food", null,
                100.0, "g", 100.0, 5.0, 11.0, 4.0, null, "{}", "high", null,
                proposal_message_id = message.id, status = "synced", hc_record_id = "invented-hc-id",
                hc_version = 3, created_at = 1, updated_at = 2)
            val drink = DrinkEntry("drink", date, 1, 0, "Water", true, 250.0, proposalMessageId = message.id)
            val action = ChatActionRow("action", message.id, "invented", "{}")
            val usage = UsageRow(created_at = 1, purpose = "chat", date = date, model = "invented-model",
                input_tokens = 20, output_tokens = 10, cache_creation_tokens = 0, cache_read_tokens = 0,
                stop_reason = "end_turn", request_id = null)
            dao.insertConversation(chat); dao.insert(message); dao.insertEntries(listOf(food))
            db.drinkDao().insert(drink); dao.insertAction(action); dao.insertUsage(usage)
            val foods = MyFoodRepository(db)
            foods.save(MyFood(name = "Invented library food", portion = 100.0, unit = "g",
                nutrients = NutrientCatalog.required.associate { it.key to 0.0 }))
            val originalFoods = tables.entries()
            val originalLibrary = dao.foods()
            val originalUsage = tables.usage()
            val backup = BackupRepository(context, db, settings, photos)
            backup.export(file)
            assertFalse(file.readText().contains(apiValue))
            assertFalse(file.readText().contains(sessionValue))
            tables.clearActions(); tables.clearMessages(); tables.clearConversations()
            tables.clearEntries(); tables.clearFoods(); dao.clearUsage(); db.drinkDao().clear()
            settings.saveProfile("Replacement profile", AboutMe(), null, null)
            val preview = backup.inspect(file)
            backup.restore(preview)
            assertEquals(listOf(chat), tables.conversations())
            assertEquals(originalFoods, tables.entries())
            assertEquals(listOf(drink), db.drinkDao().all())
            assertEquals(originalLibrary, dao.foods())
            assertEquals(listOf(action), tables.actions())
            assertEquals(originalUsage, tables.usage())
            val restored = tables.messages().single()
            assertEquals(message.copy(image_paths = restored.image_paths), restored)
            val restoredPath = restored.imagePaths().single()
            assertNotEquals(imagePath, restoredPath)
            assertArrayEquals(chatBytes, photos.file(restoredPath).readBytes())
            val prefs = settings.values.first()
            assertEquals("Invented profile", prefs.profileName)
            assertArrayEquals(profileBytes, photos.profilePhoto(requireNotNull(prefs.profilePhoto)).readBytes())
            assertEquals(apiValue, api.useSaved())
            assertEquals(sessionValue, session.useSaved())
            assertFalse(backup.hasPendingRestore())
            // Restore has no Health Connect dependency; the original synced ID/version are unchanged.
            assertEquals(food, dao.entry(food.id))
        } finally {
            file.delete(); db.close(); api.clear(); session.clear()
        }
    }
}
