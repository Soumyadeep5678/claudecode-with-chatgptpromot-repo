package com.noveltts.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProgressDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ProgressEntity)

    @Query("SELECT * FROM progress WHERE chapterUrl = :url LIMIT 1")
    suspend fun getByUrl(url: String): ProgressEntity?

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLastRead(): ProgressEntity?

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC LIMIT 1")
    fun getLastReadFlow(): Flow<ProgressEntity?>

    @Query("DELETE FROM progress WHERE chapterUrl = :url")
    suspend fun deleteByUrl(url: String)
}
