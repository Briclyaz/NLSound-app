package com.nlsound.app.core.rollback

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase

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
