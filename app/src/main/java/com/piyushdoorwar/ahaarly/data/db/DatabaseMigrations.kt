package com.piyushdoorwar.ahaarly.data.db

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

fun conversationMigration(context: Context) = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val sql = context.assets.open("migration_1_2.sql").bufferedReader().use { it.readText() }
        sql.split(';').map(String::trim).filter(String::isNotEmpty).forEach(db::execSQL)
    }
}
