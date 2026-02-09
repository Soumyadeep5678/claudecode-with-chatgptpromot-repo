package com.noveltts.player

data class PlaybackState(
    val chapterUrl: String = "",
    val chapterTitle: String = "",
    val paragraphs: List<String> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val error: String? = null,
    val nextUrl: String? = null,
    val prevUrl: String? = null,
    val speechRate: Float = 1.0f,
    val voiceName: String? = null
) {
    val totalParagraphs: Int get() = paragraphs.size
    val currentText: String get() = paragraphs.getOrElse(currentIndex) { "" }
    val hasNext: Boolean get() = currentIndex < paragraphs.size - 1
    val hasPrev: Boolean get() = currentIndex > 0
    val hasNextChapter: Boolean get() = !nextUrl.isNullOrBlank()
    val hasPrevChapter: Boolean get() = !prevUrl.isNullOrBlank()
    val progressFraction: Float get() = if (totalParagraphs > 0) currentIndex.toFloat() / totalParagraphs else 0f
}
