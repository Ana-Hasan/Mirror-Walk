package com.mirrorwalk.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [RunEntity::class], version = 3, exportSchema = false)
abstract class MirrorWalkDatabase : RoomDatabase() {
    abstract fun runDao(): RunDao
}

internal val ownerMigration = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE runs ADD COLUMN ownerUid TEXT")
        db.execSQL("ALTER TABLE runs ADD COLUMN activeMs INTEGER")
        db.execSQL("ALTER TABLE runs ADD COLUMN ghostId INTEGER")
    }
}

internal val achievementMigration = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE runs ADD COLUMN ghostWon INTEGER")
        db.execSQL("ALTER TABLE runs ADD COLUMN localDay TEXT")
    }
}
