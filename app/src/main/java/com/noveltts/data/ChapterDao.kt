package com.noveltts.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chapter: ChapterEntity): Long

    @Query("SELECT * FROM chapters WHERE url = :url LIMIT 1")
    suspend fun getByUrl(url: String): ChapterEntity?

    @Query("SELECT * FROM chapters ORDER BY createdAt DESC LIMIT :limit")
    fun getRecent(limit: Int = 50): Flow<List<ChapterEntity>>

    @Query("DELETE FROM chapters WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM chapters")
    suspend fun deleteAll()
}
