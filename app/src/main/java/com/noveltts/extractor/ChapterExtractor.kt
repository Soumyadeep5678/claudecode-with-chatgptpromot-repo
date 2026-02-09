package com.noveltts.extractor

import com.noveltts.network.HttpClient
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

class ChapterExtractor {

    fun extract(url: String): ExtractedChapter {
        val html = HttpClient.fetchHtml(url)
        val doc = Jsoup.parse(html, url)

        // Remove unwanted elements
        doc.select("script, style, nav, footer, header, aside, iframe, noscript, .ads, .advertisement, #ads, .sidebar, .menu, .nav, .footer, .header, .comment, .comments").remove()

        val title = extractTitle(doc)
        val paragraphs = extractParagraphs(doc)
        val nextUrl = extractNavLink(doc, url, isNext = true)
        val prevUrl = extractNavLink(doc, url, isNext = false)

        if (paragraphs.isEmpty()) {
            throw Exception("Could not extract any text content from this page")
        }

        return ExtractedChapter(
            title = title,
            paragraphs = paragraphs,
            nextUrl = nextUrl,
            prevUrl = prevUrl
        )
    }

    private fun extractTitle(doc: Document): String {
        // Try h1 first
        val h1 = doc.selectFirst("h1")?.text()?.trim()
        if (!h1.isNullOrBlank() && h1.length < 200) return h1

        // Try article title or main heading
        val articleTitle = doc.selectFirst("article h1, article h2, .chapter-title, .entry-title, #chapter-title")?.text()?.trim()
        if (!articleTitle.isNullOrBlank()) return articleTitle

        // Fallback to <title> tag, cleaned up
        val pageTitle = doc.title().trim()
        if (pageTitle.isNotBlank()) {
            // Many sites have "Chapter X - Site Name", take the first part
            return pageTitle.split(" - ", " | ", " :: ").first().trim()
        }

        return "Untitled Chapter"
    }

    private fun extractParagraphs(doc: Document): List<String> {
        // Strategy: find the container with the most <p> text content
        val bestContainer = findBestContentContainer(doc)

        val paragraphs = mutableListOf<String>()

        if (bestContainer != null) {
            for (el in bestContainer.children()) {
                val tag = el.tagName().lowercase()
                if (tag in listOf("p", "div") || tag.startsWith("h")) {
                    val text = el.text().trim()
                    if (text.length > 1) {
                        paragraphs.add(text)
                    }
                }
            }
        }

        // Fallback: just get all <p> tags
        if (paragraphs.size < 3) {
            paragraphs.clear()
            for (p in doc.select("p")) {
                val text = p.text().trim()
                if (text.length > 10) {
                    paragraphs.add(text)
                }
            }
        }

        // Last resort: get all text from body and split by double newlines
        if (paragraphs.size < 3) {
            paragraphs.clear()
            val bodyText = doc.body()?.text() ?: ""
            bodyText.split(Regex("\\n\\s*\\n"))
                .map { it.trim() }
                .filter { it.length > 10 }
                .forEach { paragraphs.add(it) }
        }

        return paragraphs
    }

    private fun findBestContentContainer(doc: Document): Element? {
        // Score containers by how much paragraph text they contain
        val candidates = doc.select("article, .chapter-content, .entry-content, #content, .text-content, .chapter-text, .reading-content, .content, main, [role=main], .post-content, #chapter-content, .fr-view")

        var bestElement: Element? = null
        var bestScore = 0

        // Include body children as candidates too
        val allCandidates = candidates.toMutableList()
        doc.body()?.children()?.forEach { child ->
            if (child.tagName().lowercase() in listOf("div", "article", "main", "section")) {
                allCandidates.add(child)
            }
        }

        for (candidate in allCandidates) {
            val pTags = candidate.select("p")
            val totalTextLen = pTags.sumOf { it.text().trim().length }
            val pCount = pTags.size

            // Score = total text length, with bonus for having many paragraphs
            val score = totalTextLen + (pCount * 50)

            if (score > bestScore) {
                bestScore = score
                bestElement = candidate
            }
        }

        // Only return if we found something meaningful
        return if (bestScore > 200) bestElement else null
    }

    private fun extractNavLink(doc: Document, currentUrl: String, isNext: Boolean): String? {
        val baseUri = URI(currentUrl)

        // 1. Try rel=next/prev
        val relAttr = if (isNext) "next" else "prev"
        val relLink = doc.selectFirst("a[rel=$relAttr], link[rel=$relAttr]")
        if (relLink != null) {
            return resolveUrl(relLink.attr("href"), baseUri)
        }

        // 2. Try link text patterns
        val patterns = if (isNext) {
            listOf("next chapter", "next", ">>", ">>>", "\u4e0b\u4e00\u7ae0", "next >", "next page")
        } else {
            listOf("previous chapter", "prev chapter", "previous", "prev", "<<", "<<<", "\u4e0a\u4e00\u7ae0", "< prev", "prev page")
        }

        for (pattern in patterns) {
            val links = doc.select("a")
            for (link in links) {
                val text = link.text().trim().lowercase()
                if (text == pattern || text.contains(pattern)) {
                    val href = link.attr("href")
                    if (href.isNotBlank() && href != "#" && href != currentUrl) {
                        return resolveUrl(href, baseUri)
                    }
                }
            }
        }

        // 3. Try buttons near bottom of page
        val bottomLinks = doc.select(".nav-next a, .next a, .chapter-nav a, .pagination a, .btn-next, a.next, a.next_page")
        for (link in bottomLinks) {
            val text = link.text().trim().lowercase()
            val isNavLink = if (isNext) {
                text.contains("next") || text.contains(">>") || text.contains("\u4e0b")
            } else {
                text.contains("prev") || text.contains("<<") || text.contains("\u4e0a")
            }
            if (isNavLink) {
                val href = link.attr("href")
                if (href.isNotBlank() && href != "#") {
                    return resolveUrl(href, baseUri)
                }
            }
        }

        return null
    }

    private fun resolveUrl(href: String, baseUri: URI): String? {
        if (href.isBlank() || href == "#") return null
        return try {
            if (href.startsWith("http://") || href.startsWith("https://")) {
                href
            } else {
                baseUri.resolve(href).toString()
            }
        } catch (e: Exception) {
            null
        }
    }
}
