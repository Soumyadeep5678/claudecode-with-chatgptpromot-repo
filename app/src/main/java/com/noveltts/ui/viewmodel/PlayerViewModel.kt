package com.noveltts.ui.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.speech.tts.Voice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noveltts.data.AppDatabase
import com.noveltts.player.PlaybackState
import com.noveltts.repo.ChapterRepository
import com.noveltts.service.TtsPlaybackService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getInstance(application)
    private val repository = ChapterRepository(db)

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _isBookmarked = MutableStateFlow(false)
    val isBookmarked: StateFlow<Boolean> = _isBookmarked.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<Voice>>(emptyList())
    val availableVoices: StateFlow<List<Voice>> = _availableVoices.asStateFlow()

    private var service: TtsPlaybackService? = null
    private var bound = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val localBinder = binder as TtsPlaybackService.LocalBinder
            service = localBinder.getService()
            bound = true

            // Collect service state
            viewModelScope.launch {
                service?.state?.collect { state ->
                    _playbackState.value = state
                    // Check bookmark status
                    if (state.chapterUrl.isNotBlank()) {
                        _isBookmarked.value = repository.isBookmarked(state.chapterUrl)
                    }
                }
            }

            // Get available voices
            _availableVoices.value = service?.getAvailableVoices() ?: emptyList()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
        }
    }

    init {
        bindService()
    }

    private fun bindService() {
        val context = getApplication<Application>()
        val intent = Intent(context, TtsPlaybackService::class.java)
        context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    fun loadUrl(url: String) {
        TtsPlaybackService.loadUrl(getApplication(), url)
    }

    fun play() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_PLAY)
    }

    fun pause() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_PAUSE)
    }

    fun nextParagraph() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_NEXT_PARAGRAPH)
    }

    fun prevParagraph() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_PREV_PARAGRAPH)
    }

    fun nextChapter() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_NEXT_CHAPTER)
    }

    fun prevChapter() {
        TtsPlaybackService.sendAction(getApplication(), TtsPlaybackService.ACTION_PREV_CHAPTER)
    }

    fun setSpeed(speed: Float) {
        val context = getApplication<Application>()
        val intent = Intent(context, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_SET_SPEED
            putExtra(TtsPlaybackService.EXTRA_SPEED, speed)
        }
        context.startService(intent)
    }

    fun setVoice(voiceName: String) {
        val context = getApplication<Application>()
        val intent = Intent(context, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_SET_VOICE
            putExtra(TtsPlaybackService.EXTRA_VOICE, voiceName)
        }
        context.startService(intent)
    }

    fun seekTo(index: Int) {
        val context = getApplication<Application>()
        val intent = Intent(context, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_SEEK_TO
            putExtra(TtsPlaybackService.EXTRA_INDEX, index)
        }
        context.startService(intent)
    }

    fun toggleBookmark() {
        val state = _playbackState.value
        if (state.chapterUrl.isBlank()) return

        viewModelScope.launch {
            if (_isBookmarked.value) {
                repository.removeBookmark(state.chapterUrl)
                _isBookmarked.value = false
            } else {
                repository.addBookmark(state.chapterUrl, state.chapterTitle)
                _isBookmarked.value = true
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (bound) {
            getApplication<Application>().unbindService(connection)
            bound = false
        }
    }
}
