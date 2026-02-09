package com.noveltts.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Binder
import android.os.IBinder
import android.util.Log
import com.noveltts.data.AppDatabase
import com.noveltts.player.PlaybackState
import com.noveltts.player.TtsEngine
import com.noveltts.repo.ChapterRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TtsPlaybackService : Service() {

    companion object {
        private const val TAG = "TtsPlaybackService"
        const val ACTION_PLAY = "com.noveltts.ACTION_PLAY"
        const val ACTION_PAUSE = "com.noveltts.ACTION_PAUSE"
        const val ACTION_STOP = "com.noveltts.ACTION_STOP"
        const val ACTION_NEXT_PARAGRAPH = "com.noveltts.ACTION_NEXT_PARAGRAPH"
        const val ACTION_PREV_PARAGRAPH = "com.noveltts.ACTION_PREV_PARAGRAPH"
        const val ACTION_NEXT_CHAPTER = "com.noveltts.ACTION_NEXT_CHAPTER"
        const val ACTION_PREV_CHAPTER = "com.noveltts.ACTION_PREV_CHAPTER"
        const val ACTION_LOAD_URL = "com.noveltts.ACTION_LOAD_URL"
        const val ACTION_SET_SPEED = "com.noveltts.ACTION_SET_SPEED"
        const val ACTION_SET_VOICE = "com.noveltts.ACTION_SET_VOICE"
        const val ACTION_SEEK_TO = "com.noveltts.ACTION_SEEK_TO"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_SPEED = "extra_speed"
        const val EXTRA_VOICE = "extra_voice"
        const val EXTRA_INDEX = "extra_index"

        fun loadUrl(context: Context, url: String) {
            val intent = Intent(context, TtsPlaybackService::class.java).apply {
                action = ACTION_LOAD_URL
                putExtra(EXTRA_URL, url)
            }
            context.startForegroundService(intent)
        }

        fun sendAction(context: Context, action: String) {
            val intent = Intent(context, TtsPlaybackService::class.java).apply {
                this.action = action
            }
            context.startService(intent)
        }
    }

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var repository: ChapterRepository
    private lateinit var mediaSessionManager: MediaSessionManager
    private lateinit var notificationManager: MediaNotificationManager
    private lateinit var audioManager: AudioManager
    private lateinit var prefs: SharedPreferences

    private var ttsEngine: TtsEngine? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var loadJob: Job? = null
    private var progressSaveJob: Job? = null
    private var wasPlayingBeforeFocusLoss = false

    // Binder for local binding
    inner class LocalBinder : Binder() {
        fun getService(): TtsPlaybackService = this@TtsPlaybackService
    }

    private val binder = LocalBinder()

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")

        val db = AppDatabase.getInstance(applicationContext)
        repository = ChapterRepository(db)
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        prefs = getSharedPreferences("noveltts_prefs", Context.MODE_PRIVATE)

        // Initialize notification manager first (creates channel)
        notificationManager = MediaNotificationManager(this)

        // Initialize media session
        mediaSessionManager = MediaSessionManager(
            context = this,
            onPlay = { handlePlay() },
            onPause = { handlePause() },
            onSkipNext = { handleNextChapter() },
            onSkipPrev = { handlePrevChapter() },
            onStop = { handleStop() }
        )

        // Initialize TTS engine
        val savedSpeed = prefs.getFloat("speech_rate", 1.0f)
        val savedVoice = prefs.getString("voice_name", null)

        ttsEngine = TtsEngine(
            context = this,
            onReady = {
                ttsEngine?.speechRate = savedSpeed
                savedVoice?.let { ttsEngine?.setVoiceByName(it) }
                _state.value = _state.value.copy(
                    speechRate = savedSpeed,
                    voiceName = ttsEngine?.getCurrentVoiceName()
                )
            },
            onUtteranceDone = { utteranceId ->
                serviceScope.launch { onParagraphDone(utteranceId) }
            },
            onError = { utteranceId, errorCode ->
                Log.e(TAG, "TTS error on utterance $utteranceId: code $errorCode")
                // Try to continue to next paragraph
                serviceScope.launch { onParagraphDone(utteranceId) }
            }
        )

        // Start as foreground service with initial notification
        startForeground(
            MediaNotificationManager.NOTIFICATION_ID,
            notificationManager.buildNotification(_state.value, mediaSessionManager.sessionToken)
        )

        // Periodic progress saving
        startProgressSaving()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_LOAD_URL -> {
                val url = intent.getStringExtra(EXTRA_URL)
                if (!url.isNullOrBlank()) {
                    loadChapter(url)
                }
            }
            ACTION_PLAY -> handlePlay()
            ACTION_PAUSE -> handlePause()
            ACTION_STOP -> handleStop()
            ACTION_NEXT_PARAGRAPH -> handleNextParagraph()
            ACTION_PREV_PARAGRAPH -> handlePrevParagraph()
            ACTION_NEXT_CHAPTER -> handleNextChapter()
            ACTION_PREV_CHAPTER -> handlePrevChapter()
            ACTION_SET_SPEED -> {
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1.0f)
                handleSetSpeed(speed)
            }
            ACTION_SET_VOICE -> {
                val voice = intent.getStringExtra(EXTRA_VOICE)
                voice?.let { handleSetVoice(it) }
            }
            ACTION_SEEK_TO -> {
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                handleSeekTo(index)
            }
        }
        return START_STICKY
    }

    private fun loadChapter(url: String) {
        loadJob?.cancel()
        loadJob = serviceScope.launch {
            _state.value = _state.value.copy(isLoading = true, error = null)
            updateNotification()

            val result = repository.fetchAndCacheChapter(url)
            result.fold(
                onSuccess = { chapter ->
                    val paragraphs = chapter.plainText.split("\n\n").filter { it.isNotBlank() }

                    // Restore progress if available
                    val progress = repository.getProgress(url)
                    val startIndex = progress?.paragraphIndex?.coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0)) ?: 0

                    _state.value = PlaybackState(
                        chapterUrl = chapter.url,
                        chapterTitle = chapter.title,
                        paragraphs = paragraphs,
                        currentIndex = startIndex,
                        isPlaying = false,
                        isLoading = false,
                        nextUrl = chapter.nextUrl,
                        prevUrl = chapter.prevUrl,
                        speechRate = _state.value.speechRate,
                        voiceName = _state.value.voiceName
                    )
                    updateNotification()
                },
                onFailure = { error ->
                    _state.value = _state.value.copy(
                        isLoading = false,
                        error = error.message ?: "Failed to load chapter"
                    )
                    updateNotification()
                }
            )
        }
    }

    private fun handlePlay() {
        val current = _state.value
        if (current.paragraphs.isEmpty()) return

        if (requestAudioFocus()) {
            _state.value = current.copy(isPlaying = true)
            speakCurrentParagraph()
            updateNotification()
        }
    }

    private fun handlePause() {
        ttsEngine?.stop()
        _state.value = _state.value.copy(isPlaying = false)
        saveCurrentProgress()
        updateNotification()
    }

    private fun handleStop() {
        ttsEngine?.stop()
        _state.value = _state.value.copy(isPlaying = false)
        saveCurrentProgress()
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun handleNextParagraph() {
        val current = _state.value
        if (current.currentIndex < current.paragraphs.size - 1) {
            ttsEngine?.stop()
            _state.value = current.copy(currentIndex = current.currentIndex + 1)
            if (current.isPlaying) {
                speakCurrentParagraph()
            }
            updateNotification()
        }
    }

    private fun handlePrevParagraph() {
        val current = _state.value
        if (current.currentIndex > 0) {
            ttsEngine?.stop()
            _state.value = current.copy(currentIndex = current.currentIndex - 1)
            if (current.isPlaying) {
                speakCurrentParagraph()
            }
            updateNotification()
        }
    }

    private fun handleNextChapter() {
        val nextUrl = _state.value.nextUrl
        if (!nextUrl.isNullOrBlank()) {
            ttsEngine?.stop()
            saveCurrentProgress()
            loadChapter(nextUrl)
            // Auto-play after loading
            serviceScope.launch {
                // Wait for loading to finish
                state.collect { s ->
                    if (!s.isLoading && s.chapterUrl == nextUrl && s.paragraphs.isNotEmpty()) {
                        handlePlay()
                        return@collect
                    }
                }
            }
        }
    }

    private fun handlePrevChapter() {
        val prevUrl = _state.value.prevUrl
        if (!prevUrl.isNullOrBlank()) {
            ttsEngine?.stop()
            saveCurrentProgress()
            loadChapter(prevUrl)
        }
    }

    private fun handleSetSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        ttsEngine?.speechRate = clamped
        _state.value = _state.value.copy(speechRate = clamped)
        prefs.edit().putFloat("speech_rate", clamped).apply()

        // If currently playing, restart current paragraph with new speed
        if (_state.value.isPlaying) {
            speakCurrentParagraph()
        }
    }

    private fun handleSetVoice(voiceName: String) {
        ttsEngine?.setVoiceByName(voiceName)
        _state.value = _state.value.copy(voiceName = voiceName)
        prefs.edit().putString("voice_name", voiceName).apply()

        // If currently playing, restart current paragraph with new voice
        if (_state.value.isPlaying) {
            speakCurrentParagraph()
        }
    }

    private fun handleSeekTo(index: Int) {
        val current = _state.value
        val clampedIndex = index.coerceIn(0, (current.paragraphs.size - 1).coerceAtLeast(0))
        ttsEngine?.stop()
        _state.value = current.copy(currentIndex = clampedIndex)
        if (current.isPlaying) {
            speakCurrentParagraph()
        }
        updateNotification()
    }

    private fun speakCurrentParagraph() {
        val current = _state.value
        if (current.currentIndex < current.paragraphs.size) {
            val text = current.paragraphs[current.currentIndex]
            ttsEngine?.speak(text, "para_${current.currentIndex}")
        }
    }

    private fun onParagraphDone(utteranceId: String) {
        val current = _state.value
        if (!current.isPlaying) return

        if (current.currentIndex < current.paragraphs.size - 1) {
            // Move to next paragraph
            _state.value = current.copy(currentIndex = current.currentIndex + 1)
            speakCurrentParagraph()
            updateNotification()
        } else {
            // Chapter finished
            val autoNext = prefs.getBoolean("auto_next", true)
            if (autoNext && !current.nextUrl.isNullOrBlank()) {
                handleNextChapter()
            } else {
                _state.value = current.copy(isPlaying = false)
                updateNotification()
            }
        }
    }

    // --- Audio Focus ---

    private fun requestAudioFocus(): Boolean {
        val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setOnAudioFocusChangeListener { focusChange ->
                when (focusChange) {
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        if (wasPlayingBeforeFocusLoss) {
                            handlePlay()
                            wasPlayingBeforeFocusLoss = false
                        }
                        hasAudioFocus = true
                    }
                    AudioManager.AUDIOFOCUS_LOSS -> {
                        wasPlayingBeforeFocusLoss = _state.value.isPlaying
                        handlePause()
                        hasAudioFocus = false
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        wasPlayingBeforeFocusLoss = _state.value.isPlaying
                        handlePause()
                    }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        // Lower volume temporarily - TTS doesn't support this easily,
                        // so we pause instead
                        wasPlayingBeforeFocusLoss = _state.value.isPlaying
                        handlePause()
                    }
                }
            }
            .build()

        audioFocusRequest = focusRequest
        val result = audioManager.requestAudioFocus(focusRequest)
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        hasAudioFocus = false
    }

    // --- Progress saving ---

    private fun startProgressSaving() {
        progressSaveJob = serviceScope.launch {
            while (true) {
                kotlinx.coroutines.delay(10_000) // Save every 10 seconds
                saveCurrentProgress()
            }
        }
    }

    private fun saveCurrentProgress() {
        val current = _state.value
        if (current.chapterUrl.isNotBlank()) {
            serviceScope.launch(Dispatchers.IO) {
                repository.saveProgress(current.chapterUrl, current.currentIndex)
            }
        }
    }

    // --- Notification ---

    private fun updateNotification() {
        val current = _state.value
        mediaSessionManager.updatePlaybackState(current)
        notificationManager.updateNotification(current, mediaSessionManager.sessionToken)
    }

    // --- Public accessors for UI ---

    fun getAvailableVoices(): List<android.speech.tts.Voice> {
        return ttsEngine?.getAvailableVoices() ?: emptyList()
    }

    // --- Lifecycle ---

    override fun onDestroy() {
        Log.d(TAG, "Service destroyed")
        saveCurrentProgress()
        progressSaveJob?.cancel()
        loadJob?.cancel()
        ttsEngine?.shutdown()
        mediaSessionManager.release()
        abandonAudioFocus()
        serviceScope.cancel()
        super.onDestroy()
    }
}
