package com.noveltts.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.noveltts.data.AppDatabase
import com.noveltts.repo.ChapterRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SettingsUiState(
    val speechRate: Float = 1.0f,
    val voiceName: String = "",
    val autoNext: Boolean = true,
    val cacheCleared: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("noveltts_prefs", Context.MODE_PRIVATE)
    private val db = AppDatabase.getInstance(application)
    private val repository = ChapterRepository(db)

    private val _uiState = MutableStateFlow(
        SettingsUiState(
            speechRate = prefs.getFloat("speech_rate", 1.0f),
            voiceName = prefs.getString("voice_name", "") ?: "",
            autoNext = prefs.getBoolean("auto_next", true)
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun setAutoNext(enabled: Boolean) {
        prefs.edit().putBoolean("auto_next", enabled).apply()
        _uiState.value = _uiState.value.copy(autoNext = enabled)
    }

    fun setDefaultSpeed(speed: Float) {
        prefs.edit().putFloat("speech_rate", speed).apply()
        _uiState.value = _uiState.value.copy(speechRate = speed)
    }

    fun clearCache() {
        CoroutineScope(Dispatchers.IO).launch {
            repository.clearCache()
            _uiState.value = _uiState.value.copy(cacheCleared = true)
        }
    }
}
