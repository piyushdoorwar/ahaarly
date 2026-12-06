package com.piyushdoorwar.ahaarly

import android.app.Application
import androidx.room.Room
import com.piyushdoorwar.ahaarly.claude.ClaudeService
import com.piyushdoorwar.ahaarly.data.db.AhaarlyDatabase
import com.piyushdoorwar.ahaarly.data.db.conversationMigration
import com.piyushdoorwar.ahaarly.data.db.DayChatRepository
import com.piyushdoorwar.ahaarly.data.db.EntrySyncRepository
import com.piyushdoorwar.ahaarly.data.images.PhotoStore
import com.piyushdoorwar.ahaarly.data.prefs.SettingsStore
import com.piyushdoorwar.ahaarly.data.secure.ApiKeyStore
import com.piyushdoorwar.ahaarly.health.HealthConnectGateway

class AhaarlyApp : Application() {
    val container by lazy { AppContainer(this) }
}

class AppContainer(app: Application) {
    val database = Room.databaseBuilder(app, AhaarlyDatabase::class.java, "ahaarly.db")
        .addMigrations(conversationMigration(app)).build()
    val photos = PhotoStore(app)
    val keys = ApiKeyStore(app)
    val settings = SettingsStore(app)
    val claude = ClaudeService(app)
    val health = HealthConnectGateway(app)
    val chat = DayChatRepository(database, photos, claude, health)
    val sync = EntrySyncRepository(database.dayDao(), health)
}
