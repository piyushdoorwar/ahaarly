package com.piyushdoorwar.ahaarly.data.db

import android.content.Context
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

fun conversationMigration(context: Context) = assetMigration(context, 1, 2)

fun backupRestoreMigration(context: Context) = assetMigration(context, 2, 3)

fun drinkMigration(context: Context) = assetMigration(context, 3, 4)

fun usageRouteMigration(context: Context) = assetMigration(context, 4, 5)

fun replyFailureMigration(context: Context) = assetMigration(context, 5, 6)

fun foodEditMigration(context: Context) = assetMigration(context, 6, 7)

fun promptVersionMigration(context: Context) = assetMigration(context, 7, 8)

private fun assetMigration(context: Context, from: Int, to: Int) = object : Migration(from, to) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val sql = context.assets.open("migration_${from}_$to.sql").bufferedReader().use { it.readText() }
        sql.split(';').map(String::trim).filter(String::isNotEmpty).forEach(db::execSQL)
    }
}
