package com.watchwatcher.app.data.news

import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import com.watchwatcher.app.data.ExcludedSources
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NewsTest {

    @Test
    fun `parses a Shopify blog Atom feed like Teddy Baldassarre's`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xml:lang="en-US" xmlns="http://www.w3.org/2005/Atom" xmlns:opensearch="http://a9.com/-/spec/opensearch/1.1/" xmlns:s="http://jadedpixel.com/-/spec/shopify">
              <id>https://teddybaldassarre.com/blogs/watches.atom</id>
              <link rel="alternate" type="text/html" href="https://teddybaldassarre.com/blogs/watches"/>
              <link rel="self" type="application/atom+xml" href="https://teddybaldassarre.com/blogs/watches.atom"/>
              <title>Teddy Baldassarre - Watches</title>
              <updated>2026-12-08T10:05:00-05:00</updated>
              <entry>
                <id>https://teddybaldassarre.com/blogs/watches/123</id>
                <published>2026-12-08T10:00:00-05:00</published>
                <updated>2026-12-08T10:05:00-05:00</updated>
                <link rel="alternate" type="text/html" href="https://teddybaldassarre.com/blogs/watches/best-dive-watches"/>
                <title>The Best Dive Watches Under ${'$'}5,000</title>
                <author><name>Mark Bernardo</name></author>
                <content type="html">&lt;p&gt;&lt;img src="https://cdn.shopify.com/s/files/dive.jpg"&gt;&lt;/p&gt;&lt;p&gt;Our favorite divers, from Tudor to Oris.&lt;/p&gt;</content>
                <summary type="html">&lt;p&gt;Our favorite divers, from Tudor to Oris.&lt;/p&gt;</summary>
              </entry>
            </feed>
        """.trimIndent()

        val feed = FeedParser.parse(xml, "https://teddybaldassarre.com/blogs/watches.atom")
        assertEquals("Teddy Baldassarre - Watches", feed.title)
        val item = feed.items.single()
        assertEquals("The Best Dive Watches Under ${'$'}5,000", item.title)
        assertEquals("https://teddybaldassarre.com/blogs/watches/best-dive-watches", item.link)
        assertEquals(java.time.Instant.parse("2026-12-08T15:00:00Z").toEpochMilli(), item.publishedAt)
        assertEquals("Our favorite divers, from Tudor to Oris.", item.summary)
        assertNotNull(NewsFeeds.defaults.firstOrNull { it.id == "teddybaldassarre" })
    }

    @Test
    fun `parses an RSS feed with media and content`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:media="http://search.yahoo.com/mrss/">
            <channel>
              <title>Fratello</title>
              <item>
                <title>Introducing: The Omega Speedmaster &amp; Friends</title>
                <link>https://www.fratellowatches.com/introducing-speedmaster/</link>
                <pubDate>Tue, 08 Dec 2026 14:30:00 +0000</pubDate>
                <description><![CDATA[<p>Omega unveils a new Moonwatch.</p><p>The post Introducing appeared first on Fratello.</p>]]></description>
                <media:content url="https://img.example.com/speedy.jpg" medium="image"/>
              </item>
              <item>
                <title>No link item</title>
              </item>
            </channel></rss>
        """.trimIndent()

        val feed = FeedParser.parse(xml, "https://www.fratellowatches.com/feed/")
        assertEquals("Fratello", feed.title)
        assertEquals(1, feed.items.size)
        val item = feed.items.single()
        assertEquals("Introducing: The Omega Speedmaster & Friends", item.title)
        assertEquals("https://www.fratellowatches.com/introducing-speedmaster/", item.link)
        assertEquals("https://img.example.com/speedy.jpg", item.imageUrl)
        assertEquals(java.time.Instant.parse("2026-12-08T14:30:00Z").toEpochMilli(), item.publishedAt)
        assertEquals("Omega unveils a new Moonwatch.", item.summary)
    }

    @Test
    fun `strips the publisher suffix from Google News titles`() {
        val xml = """
            <rss version="2.0"><channel><title>Google News</title>
              <item>
                <title>Hands-On With The New Grand Seiko SLGW003 - Monochrome Watches</title>
                <link>https://news.google.com/rss/articles/abc</link>
                <pubDate>Wed, 9 Dec 2026 08:00:00 GMT</pubDate>
                <source url="https://monochrome-watches.com">Monochrome Watches</source>
              </item>
            </channel></rss>
        """.trimIndent()
        val item = FeedParser.parse(xml, "https://news.google.com/rss/search?q=x").items.single()
        assertEquals("Hands-On With The New Grand Seiko SLGW003", item.title)
        assertEquals("Monochrome Watches", item.sourceName)
        assertEquals("https://monochrome-watches.com", item.sourceUrl)
        assertNotNull(item.publishedAt)
    }

    @Test
    fun `skips Google News items that have no headline`() {
        val xml = """
            <rss version="2.0"><channel><title>Google News</title>
              <item>
                <title>- aBlogtoWatch</title>
                <link>https://news.google.com/rss/articles/empty</link>
                <pubDate>Thu, 10 Dec 2026 08:00:00 GMT</pubDate>
                <source url="https://www.ablogtowatch.com">aBlogtoWatch</source>
              </item>
              <item>
                <title>| recent posts - aBlogtoWatch</title>
                <link>https://news.google.com/rss/articles/listing</link>
                <pubDate>Thu, 10 Dec 2026 07:00:00 GMT</pubDate>
                <source url="https://www.ablogtowatch.com">aBlogtoWatch</source>
              </item>
              <item>
                <title>2 - aBlogtoWatch</title>
                <link>https://news.google.com/rss/articles/page2</link>
                <pubDate>Thu, 10 Dec 2026 06:00:00 GMT</pubDate>
                <source url="https://www.ablogtowatch.com">aBlogtoWatch</source>
              </item>
              <item>
                <title>New Release: Bulova Surveyor Watches - aBlogtoWatch</title>
                <link>https://news.google.com/rss/articles/bulova</link>
                <pubDate>Tue, 8 Dec 2026 02:49:11 GMT</pubDate>
                <source url="https://www.ablogtowatch.com">aBlogtoWatch</source>
              </item>
            </channel></rss>
        """.trimIndent()
        val items = FeedParser.parse(xml, "https://news.google.com/rss/search?q=site:ablogtowatch.com").items
        assertEquals(listOf("New Release: Bulova Surveyor Watches"), items.map { it.title })
    }

    @Test
    fun `parses an Atom feed`() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Monochrome</title>
              <entry>
                <title>Review: Zenith Defy Skyline</title>
                <link rel="alternate" href="https://monochrome-watches.com/review-zenith/"/>
                <published>2026-12-01T10:00:00+01:00</published>
                <summary>A full review of the Skyline.</summary>
                <author><name>Brice</name></author>
              </entry>
            </feed>
        """.trimIndent()
        val feed = FeedParser.parse(xml, "https://monochrome-watches.com/feed/atom/")
        assertEquals("Monochrome", feed.title)
        val e = feed.items.single()
        assertEquals("https://monochrome-watches.com/review-zenith/", e.link)
        assertEquals(java.time.Instant.parse("2026-12-01T09:00:00Z").toEpochMilli(), e.publishedAt)
        assertEquals("A full review of the Skyline.", e.summary)
    }

    @Test
    fun `Hodinkee is left out of the news, reviews, videos and shops`() {
        assertTrue(NewsFeeds.defaults.none { ExcludedSources.matches(it.id, it.name, it.url) })
        assertTrue(com.watchwatcher.app.data.reviews.ReviewRepository.PUBLICATIONS.none { ExcludedSources.matches(it.name, it.domain) })
        assertTrue(com.watchwatcher.app.data.video.VideoRepository.TRUSTED_CHANNELS.none { ExcludedSources.matches(it) })
        assertTrue(com.watchwatcher.app.data.price.Shops.all.none { s -> ExcludedSources.matches(s.name, *s.domains.toTypedArray()) })
        assertTrue(ExcludedSources.matches("HODINKEE Shop"))
        assertTrue(ExcludedSources.matches(null, "https://www.hodinkee.com/articles/x"))
        assertFalse(ExcludedSources.matches("Fratello", "https://www.fratellowatches.com"))
    }

    @Test
    fun dates() {
        assertNotNull(FeedParser.parseDate("Tue, 08 Dec 2026 14:30:00 +0000"))
        assertNotNull(FeedParser.parseDate("Tue, 8 Dec 2026 14:30:00 GMT"))
        assertNotNull(FeedParser.parseDate("2026-12-08T14:30:00Z"))
        assertNull(FeedParser.parseDate("yesterday"))
        assertNull(FeedParser.parseDate(null))
    }

    @Test
    fun classification() {
        assertEquals(NewsCategory.LAUNCH, NewsClassifier.classify("Tudor introduces the Black Bay 54 in bronze", null))
        assertEquals(NewsCategory.REVIEW, NewsClassifier.classify("Hands-on: the new Cartier Santos", null))
        assertEquals(NewsCategory.AUCTION, NewsClassifier.classify("Paul Newman Daytona sold for $5m at Phillips", null))
        assertEquals(NewsCategory.EVENT, NewsClassifier.classify("Everything from Watches and Wonders 2026", null))
        assertEquals(NewsCategory.INDUSTRY, NewsClassifier.classify("Swiss watch exports fall in November", null))
        assertEquals(NewsCategory.OTHER, NewsClassifier.classify("A history of the dive watch", null))
    }

    @Test
    fun `notifications prefer the user's brands`() {
        fun article(title: String, category: NewsCategory) =
            NewsArticleEntity(id = title, title = title, url = "https://x/$title", sourceName = "S", feedId = "f", publishedAt = System.currentTimeMillis(), category = category)
        val articles = listOf(
            article("Omega launches a new Seamaster", NewsCategory.LAUNCH),
            article("Zenith unveils Defy Extreme", NewsCategory.LAUNCH),
            article("Omega CEO interview", NewsCategory.INDUSTRY),
            article("Watches and Wonders dates announced", NewsCategory.EVENT),
        )
        val all = NewsRepository.selectForNotification(articles, interests = setOf("Omega"), keywords = setOf("Watches and Wonders"), onlyMyBrands = false)
        assertEquals(4, all.size)
        val mine = NewsRepository.selectForNotification(articles, interests = setOf("Omega"), keywords = emptySet(), onlyMyBrands = true)
        assertEquals(listOf("Omega launches a new Seamaster", "Omega CEO interview"), mine.map { it.title })
    }

    private fun story(id: String, daysOld: Int, now: Long, title: String = "Rolex launches a new Submariner $id") = NewsArticleEntity(
        id = id, title = title, url = "https://example.com/$id", sourceName = "Fratello", feedId = "fratello",
        publishedAt = now - daysOld * 86_400_000L, category = NewsCategory.LAUNCH,
    )

    @Test
    fun `stories older than the retention window are not added again`() {
        val now = 1_800_000_000_000L
        val fetched = listOf(story("a", 1, now), story("b", 59, now), story("c", 120, now), story("d", 2, now))
        val fresh = NewsRepository.newArticles(fetched, known = setOf("d"), now = now)
        assertEquals(listOf("a", "b"), fresh.map { it.id })
    }

    @Test
    fun `only recent stories are notified`() {
        val now = 1_800_000_000_000L
        val picks = NewsRepository.selectForNotification(
            listOf(story("today", 0, now), story("lastmonth", 30, now)),
            interests = setOf("Rolex"), keywords = emptySet(), onlyMyBrands = true, now = now,
        )
        assertEquals(listOf("today"), picks.map { it.id })
    }
}
