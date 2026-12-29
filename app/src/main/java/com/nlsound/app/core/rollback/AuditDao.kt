package com.nlsound.app.core.rollback

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_transactions ORDER BY timestampMillis DESC, id DESC")
    fun observeAll(): Flow<List<AuditTransactionEntity>>

    @Query("SELECT * FROM audit_transactions ORDER BY timestampMillis DESC, id DESC")
    suspend fun getAll(): List<AuditTransactionEntity>

    @Query("SELECT * FROM audit_transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AuditTransactionEntity?

    @Insert
    suspend fun insert(entity: AuditTransactionEntity): Long

    @Query("DELETE FROM audit_transactions")
    suspend fun clearAll()
}
