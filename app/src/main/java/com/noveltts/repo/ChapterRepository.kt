package com.noveltts.repo

import com.noveltts.data.AppDatabase
import com.noveltts.data.BookmarkEntity
import com.noveltts.data.ChapterEntity
import com.noveltts.data.ProgressEntity
import com.noveltts.extractor.ChapterExtractor
import com.noveltts.extractor.ExtractedChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class ChapterRepository(private val db: AppDatabase) {

    private val chapterDao = db.chapterDao()
    private val progressDao = db.progressDao()
    private val bookmarkDao = db.bookmarkDao()
    private val extractor = ChapterExtractor()

    // --- Chapter operations ---

    suspend fun fetchAndCacheChapter(url: String): Result<ChapterEntity> = withContext(Dispatchers.IO) {
        try {
            // Check cache first
            val cached = chapterDao.getByUrl(url)
            if (cached != null && cached.plainText.isNotBlank()) {
                return@withContext Result.success(cached)
            }

            // Fetch and extract
            val extracted = extractor.extract(url)
            val entity = ChapterEntity(
                url = url,
                title = extracted.title,
                plainText = extracted.paragraphs.joinToString("\n\n"),
                nextUrl = extracted.nextUrl,
                prevUrl = extracted.prevUrl
            )
            chapterDao.upsert(entity)
            Result.success(entity)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun getCachedChapter(url: String): ChapterEntity? {
        return chapterDao.getByUrl(url)
    }

    fun getRecentChapters(limit: Int = 50): Flow<List<ChapterEntity>> {
        return chapterDao.getRecent(limit)
    }

    // --- Progress operations ---

    suspend fun saveProgress(chapterUrl: String, paragraphIndex: Int) {
        progressDao.upsert(
            ProgressEntity(
                chapterUrl = chapterUrl,
                paragraphIndex = paragraphIndex,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getProgress(chapterUrl: String): ProgressEntity? {
        return progressDao.getByUrl(chapterUrl)
    }

    suspend fun getLastRead(): ProgressEntity? {
        return progressDao.getLastRead()
    }

    fun getLastReadFlow(): Flow<ProgressEntity?> {
        return progressDao.getLastReadFlow()
    }

    // --- Bookmark operations ---

    suspend fun addBookmark(chapterUrl: String, title: String) {
        bookmarkDao.upsert(BookmarkEntity(chapterUrl = chapterUrl, title = title))
    }

    suspend fun removeBookmark(chapterUrl: String) {
        bookmarkDao.deleteByUrl(chapterUrl)
    }

    suspend fun isBookmarked(chapterUrl: String): Boolean {
        return bookmarkDao.getByUrl(chapterUrl) != null
    }

    fun getAllBookmarks(): Flow<List<BookmarkEntity>> {
        return bookmarkDao.getAll()
    }

    // --- Cache management ---

    suspend fun clearCache() {
        chapterDao.deleteAll()
    }
}
