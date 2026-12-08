package com.nlsound.app.core.rollback

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AuditTransactionEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AuditDatabase : RoomDatabase() {
    abstract fun auditDao(): AuditDao

    companion object {
        fun create(context: Context): AuditDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AuditDatabase::class.java,
                "nlsound_audit.db",
            ).build()
        }
    }
}
