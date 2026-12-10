package com.watchwatcher.app.data.news

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

data class FeedItem(
    val title: String,
    val link: String,
    val publishedAt: Long?,
    val summary: String?,
    val imageUrl: String?,
    /** Publisher name when the feed aggregates several sites (Google News). */
    val sourceName: String?,
    val sourceUrl: String?,
)

data class ParsedFeed(val title: String?, val items: List<FeedItem>)

/** Parses RSS 2.0 and Atom feeds, including Google News search feeds. */
object FeedParser {

    fun parse(xml: String, feedUrl: String): ParsedFeed {
        val doc = Jsoup.parse(xml, feedUrl, Parser.xmlParser())
        val rssItems = doc.select("item")
        return if (rssItems.isNotEmpty()) {
            ParsedFeed(doc.selectFirst("channel > title")?.text(), rssItems.mapNotNull(::rssItem))
        } else {
            ParsedFeed(doc.selectFirst("feed > title")?.text(), doc.select("entry").mapNotNull(::atomEntry))
        }
    }

    /**
     * A story's headline, or null for what isn't one: Google News also lists bits of a site's
     * own pages, such as "| recent posts" or a bare page number.
     */
    internal fun headline(raw: String): String? {
        val title = raw.trim()
        if (title.isEmpty() || title.first() in "|-–—:·•/") return null
        val words = title.split(Regex("\\s+")).count { word -> word.count(Char::isLetter) >= 2 }
        return title.takeIf { words >= 3 }
    }

    private fun rssItem(item: Element): FeedItem? {
        val rawTitle = item.child("title")?.text()?.let(::decode) ?: return null
        val link = item.child("link")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: item.child("guid")?.text()?.takeIf { it.startsWith("http") }
            ?: return null
        val source = item.child("source")
        val sourceName = source?.text()?.takeIf { it.isNotBlank() }
        // Google News appends " - Publication"; what's left must still be a headline.
        val title = headline(if (sourceName != null) rawTitle.replace(Regex("\\s*-\\s*${Regex.escape(sourceName)}\\s*$"), "") else rawTitle)
            ?: return null
        val descriptionHtml = item.child("description")?.text()
        val contentHtml = item.firstByTag("content:encoded")?.text()
        val image = item.firstByTag("media:content")?.attr("url")?.takeIf { it.isNotBlank() && !it.endsWith(".mp4") }
            ?: item.firstByTag("media:thumbnail")?.attr("url")?.takeIf { it.isNotBlank() }
            ?: item.select("enclosure").firstOrNull { it.attr("type").startsWith("image") }?.attr("url")
            ?: firstImage(contentHtml) ?: firstImage(descriptionHtml)
        return FeedItem(
            title = title.trim(),
            link = link,
            publishedAt = parseDate(item.child("pubDate")?.text() ?: item.firstByTag("dc:date")?.text()),
            summary = summarize(descriptionHtml ?: contentHtml, title),
            imageUrl = image,
            sourceName = sourceName,
            sourceUrl = source?.attr("url")?.takeIf { it.isNotBlank() },
        )
    }

    private fun atomEntry(entry: Element): FeedItem? {
        val title = entry.child("title")?.text()?.let(::decode)?.let(::headline) ?: return null
        val links = entry.select("link")
        val link = (links.firstOrNull { it.attr("rel") == "alternate" } ?: links.firstOrNull { it.attr("rel").isEmpty() } ?: links.firstOrNull())
            ?.attr("href")?.takeIf { it.isNotBlank() } ?: return null
        val content = entry.child("content")?.text() ?: entry.child("summary")?.text()
        val image = entry.firstByTag("media:thumbnail")?.attr("url")?.takeIf { it.isNotBlank() }
            ?: links.firstOrNull { it.attr("rel") == "enclosure" && it.attr("type").startsWith("image") }?.attr("href")
            ?: firstImage(content)
        return FeedItem(
            title = title.trim(),
            link = link,
            publishedAt = parseDate(entry.child("published")?.text() ?: entry.child("updated")?.text()),
            summary = summarize(content, title),
            imageUrl = image,
            sourceName = entry.selectFirst("author > name")?.text(),
            sourceUrl = null,
        )
    }

    private fun Element.child(tag: String): Element? = children().firstOrNull { it.tagName().equals(tag, ignoreCase = true) }

    /** Finds a namespaced element (e.g. "media:content") regardless of how the parser named it. */
    private fun Element.firstByTag(tag: String): Element? =
        getElementsByTag(tag).firstOrNull() ?: allElements.firstOrNull { it.tagName().equals(tag, ignoreCase = true) }

    private fun decode(text: String): String = Parser.unescapeEntities(text, false)

    private fun firstImage(html: String?): String? {
        if (html.isNullOrBlank()) return null
        return Jsoup.parse(html).selectFirst("img[src]")?.attr("src")?.takeIf { it.startsWith("http") }
    }

    private fun summarize(html: String?, title: String): String? {
        if (html.isNullOrBlank()) return null
        val text = Jsoup.parse(html).text().replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty() || text.startsWith(title)) return null
        return text.replace(Regex("The post .* appeared first on .*$"), "").trim().take(320).ifEmpty { null }
    }

    private val rfc822Patterns = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, d MMM yyyy HH:mm:ss zzz",
        "dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm Z",
    ).map { DateTimeFormatter.ofPattern(it, Locale.US) }

    fun parseDate(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        runCatching { return ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
        runCatching { return OffsetDateTime.parse(text).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(text).toEpochMilli() }
        for (f in rfc822Patterns) {
            runCatching { return ZonedDateTime.parse(text, f).toInstant().toEpochMilli() }
        }
        return null
    }
}
