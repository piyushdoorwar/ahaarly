package com.piyushdoorwar.ahaarly.data.db

import android.content.Context
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

internal fun RoomDatabase.Builder<AhaarlyDatabase>.withAppMigrations(context: Context) = addMigrations(
    conversationMigration(context), backupRestoreMigration(context), drinkMigration(context),
    usageRouteMigration(context), replyFailureMigration(context), foodEditMigration(context),
    promptVersionMigration(context), syncOutboxMigration(context), myFoodCatalogMigration(context),
    usageCreditsMigration(context), ingredientsMigration(context), foodBasisMigration(context),
    calendarDayMigration(),
).addCallback(syncOutboxCallback(context))

fun conversationMigration(context: Context) = assetMigration(context, 1, 2)

fun backupRestoreMigration(context: Context) = assetMigration(context, 2, 3)

fun drinkMigration(context: Context) = assetMigration(context, 3, 4)

fun usageRouteMigration(context: Context) = assetMigration(context, 4, 5)

fun replyFailureMigration(context: Context) = assetMigration(context, 5, 6)

fun foodEditMigration(context: Context) = assetMigration(context, 6, 7)

fun promptVersionMigration(context: Context) = assetMigration(context, 7, 8)

fun myFoodCatalogMigration(context: Context) = assetMigration(context, 9, 10)

fun usageCreditsMigration(context: Context) = assetMigration(context, 10, 11)

fun ingredientsMigration(context: Context) = assetMigration(context, 11, 12)

fun foodBasisMigration(context: Context) = assetMigration(context, 12, 13)

fun syncOutboxMigration(context: Context) = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        assetMigration(context, 8, 9).migrate(db)
        installSyncTriggers(context, db)
    }
}

/** Fresh installs must have the same triggers as upgraded databases. */
fun syncOutboxCallback(context: Context) = object : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        installSyncTriggers(context, db)
    }
}

private fun installSyncTriggers(context: Context, db: SupportSQLiteDatabase) {
    // A trigger body contains semicolons, so split by an explicit statement separator.
    val sql = context.assets.open("sync_triggers.sql").bufferedReader().use { it.readText() }
    sql.split("-- next statement").map(String::trim).filter(String::isNotEmpty).forEach(db::execSQL)
}

private fun assetMigration(context: Context, from: Int, to: Int) = object : Migration(from, to) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val sql = context.assets.open("migration_${from}_$to.sql").bufferedReader().use { it.readText() }
        sql.split(';').map(String::trim).filter(String::isNotEmpty).forEach(db::execSQL)
    }
}
