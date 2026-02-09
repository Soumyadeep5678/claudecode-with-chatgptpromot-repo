package com.noveltts.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noveltts.data.AppDatabase
import com.noveltts.data.BookmarkEntity
import com.noveltts.data.ChapterEntity
import com.noveltts.data.ProgressEntity
import com.noveltts.repo.ChapterRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val lastRead: ProgressEntity? = null,
    val lastReadChapter: ChapterEntity? = null,
    val recentChapters: List<ChapterEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList()
)

class HomeViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val repository = ChapterRepository(db)

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getRecentChapters().collect { chapters ->
                _uiState.value = _uiState.value.copy(recentChapters = chapters)
            }
        }

        viewModelScope.launch {
            repository.getAllBookmarks().collect { bookmarks ->
                _uiState.value = _uiState.value.copy(bookmarks = bookmarks)
            }
        }

        viewModelScope.launch {
            repository.getLastReadFlow().collect { progress ->
                _uiState.value = _uiState.value.copy(lastRead = progress)
                if (progress != null) {
                    val chapter = repository.getCachedChapter(progress.chapterUrl)
                    _uiState.value = _uiState.value.copy(lastReadChapter = chapter)
                }
            }
        }
    }

    fun removeBookmark(url: String) {
        viewModelScope.launch {
            repository.removeBookmark(url)
        }
    }
}
