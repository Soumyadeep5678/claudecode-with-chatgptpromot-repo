package com.noveltts.player

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

class TtsEngine(
    context: Context,
    private val onReady: () -> Unit,
    private val onUtteranceDone: (utteranceId: String) -> Unit,
    private val onError: (utteranceId: String, errorCode: Int) -> Unit
) {

    companion object {
        private const val TAG = "TtsEngine"
    }

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    var speechRate: Float = 1.0f
        set(value) {
            field = value
            tts?.setSpeechRate(value)
        }

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.US)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    // Try default locale
                    tts?.setLanguage(Locale.getDefault())
                }
                tts?.setSpeechRate(speechRate)
                setupListener()
                isInitialized = true
                onReady()
            } else {
                Log.e(TAG, "TTS initialization failed with status: $status")
            }
        }
    }

    private fun setupListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                utteranceId?.let { onUtteranceDone(it) }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                utteranceId?.let { onError(it, -1) }
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                utteranceId?.let { onError(it, errorCode) }
            }
        })
    }

    fun speak(text: String, utteranceId: String) {
        if (!isInitialized) {
            Log.w(TAG, "TTS not initialized, cannot speak")
            return
        }
        val params = Bundle().apply {
            putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun stop() {
        tts?.stop()
    }

    fun getAvailableVoices(): List<Voice> {
        return tts?.voices?.filter { !it.isNetworkConnectionRequired }?.toList() ?: emptyList()
    }

    fun setVoice(voice: Voice) {
        tts?.voice = voice
    }

    fun setVoiceByName(name: String) {
        val voice = tts?.voices?.find { it.name == name }
        if (voice != null) {
            tts?.voice = voice
        }
    }

    fun getCurrentVoiceName(): String? {
        return tts?.voice?.name
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isInitialized = false
    }
}
