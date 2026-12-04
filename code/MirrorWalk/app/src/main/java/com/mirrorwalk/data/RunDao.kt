package com.mirrorwalk.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RunDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: RunEntity): Long

    @Query("SELECT * FROM runs WHERE ownerUid = :uid AND id = :id")
    fun observeById(id: Long, uid: String): Flow<RunEntity?>

    @Query("SELECT * FROM runs WHERE ownerUid = :uid ORDER BY startedAt DESC")
    fun observeAll(uid: String): Flow<List<RunEntity>>

    @Query("DELETE FROM runs WHERE ownerUid = :uid AND id = :id")
    suspend fun deleteById(id: Long, uid: String)
}
