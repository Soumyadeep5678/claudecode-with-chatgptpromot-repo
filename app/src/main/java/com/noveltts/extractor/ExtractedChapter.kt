package com.noveltts.extractor

data class ExtractedChapter(
    val title: String,
    val paragraphs: List<String>,
    val nextUrl: String?,
    val prevUrl: String?
)
