package com.noveltts.service

import android.content.Context
import android.content.Intent
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import com.noveltts.player.PlaybackState

class MediaSessionManager(
    context: Context,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onSkipNext: () -> Unit,
    private val onSkipPrev: () -> Unit,
    private val onStop: () -> Unit
) {

    val mediaSession: MediaSessionCompat = MediaSessionCompat(context, "NovelTTS").apply {
        setFlags(
            MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
        )

        setCallback(object : MediaSessionCompat.Callback() {
            override fun onPlay() = this@MediaSessionManager.onPlay()
            override fun onPause() = this@MediaSessionManager.onPause()
            override fun onSkipToNext() = this@MediaSessionManager.onSkipNext()
            override fun onSkipToPrevious() = this@MediaSessionManager.onSkipPrev()
            override fun onStop() = this@MediaSessionManager.onStop()
        })

        isActive = true
    }

    val sessionToken: MediaSessionCompat.Token get() = mediaSession.sessionToken

    fun updatePlaybackState(state: PlaybackState) {
        val pbState = if (state.isPlaying) {
            PlaybackStateCompat.STATE_PLAYING
        } else {
            PlaybackStateCompat.STATE_PAUSED
        }

        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_STOP or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS

        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setState(pbState, state.currentIndex.toLong(), state.speechRate)
                .setActions(actions)
                .build()
        )

        mediaSession.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, state.chapterTitle)
                .putString(
                    MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE,
                    "Paragraph ${state.currentIndex + 1} / ${state.totalParagraphs}"
                )
                .putLong(MediaMetadataCompat.METADATA_KEY_NUM_TRACKS, state.totalParagraphs.toLong())
                .putLong(MediaMetadataCompat.METADATA_KEY_TRACK_NUMBER, (state.currentIndex + 1).toLong())
                .build()
        )
    }

    fun release() {
        mediaSession.isActive = false
        mediaSession.release()
    }
}
