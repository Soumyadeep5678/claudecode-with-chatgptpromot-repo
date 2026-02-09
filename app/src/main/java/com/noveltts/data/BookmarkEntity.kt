package com.noveltts.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val chapterUrl: String,
    val title: String,
    val addedAt: Long = System.currentTimeMillis()
)
