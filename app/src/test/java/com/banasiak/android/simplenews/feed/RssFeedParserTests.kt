package com.banasiak.android.simplenews.feed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeInstanceOf
import org.amshove.kluent.shouldBeLessThan
import org.amshove.kluent.shouldNotBeNull
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

class RssFeedParserTests {
  private val parser = RssFeedParser(Dispatchers.Default)
  private val since = Instant.parse("2026-12-18T00:00:00Z")

  private suspend fun parse(xml: String) = (parser.parse(xml, "https://example.com/feed", since) as? ParseResult.Parsed)?.feed

  private fun rss(items: String, channel: String = "") =
    """<?xml version="1.0" encoding="ISO-8859-1"?><rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel>
      <title>Example</title><link>http://example.com/</link>$channel$items</channel></rss>"""

  // the XML parser's time grows with the square of the depth, and this takes it several seconds
  private val deep = rss("<a>".repeat(100_000) + "</a>".repeat(100_000))

  @Test
  fun `a feed that takes too long to read is given up on`() =
    runTest {
      val quick = RssFeedParser(Dispatchers.Default, 500.milliseconds)
      measureTime { quick.parse(deep, "https://example.com/feed", since) shouldBeEqualTo ParseResult.TooSlow }
        .inWholeMilliseconds shouldBeLessThan 2000
    }

  @Test
  fun `feeds given up on don't hold up the next one`() =
    runTest {
      val quick = RssFeedParser(Dispatchers.Default, 500.milliseconds)
      // as many as can be read at once, and both still running
      repeat(2) { quick.parse(deep, "https://example.com/feed", since) shouldBeEqualTo ParseResult.TooSlow }
      measureTime { quick.parse(rss(""), "https://example.com/feed", since) shouldBeInstanceOf ParseResult.Parsed::class }
        .inWholeMilliseconds shouldBeLessThan 2000
    }

  @Test
  fun `reads an RSS article`() =
    runTest {
      val feed =
        parse(
          rss(
            """<item><guid>1</guid><title>Café</title><link>/story</link><pubDate>Sat, 19 Dec 2026 16:05:00 GMT</pubDate>
            <description>&lt;p&gt;Text&lt;/p&gt;</description>
            <media:content url="http://example.com/a.jpg" medium="image"/></item>""",
            channel = "<image><url>/logo.png</url></image>"
          )
        ).shouldNotBeNull()
      feed.title shouldBeEqualTo "Example"
      feed.siteUrl shouldBeEqualTo "https://example.com/"
      feed.imageUrl shouldBeEqualTo "https://example.com/logo.png"
      // the accent also shows that the encoding the XML declares is ignored, since the text is already decoded
      feed.articles shouldBeEqualTo
        listOf(
          ParsedArticle(
            guid = "1",
            title = "Café",
            summary = "Text",
            link = "https://example.com/story",
            imageUrl = "https://example.com/a.jpg",
            published = Instant.parse("2026-12-19T16:05:00Z")
          )
        )
    }

  @Test
  fun `reads an Atom article`() =
    runTest {
      val feed =
        parse(
          """<feed xmlns="http://www.w3.org/2005/Atom"><title>Atom</title><link href="https://example.com/"/>
          <entry><id>tag:1</id><title type="html">One</title><link rel="alternate" href="https://example.com/1"/>
          <published>2026-12-19T16:05:00Z</published><summary>Text</summary></entry></feed>"""
        ).shouldNotBeNull()
      feed.articles.single().run {
        guid shouldBeEqualTo "tag:1"
        link shouldBeEqualTo "https://example.com/1"
        published shouldBeEqualTo Instant.parse("2026-12-19T16:05:00Z")
      }
    }

  @Test
  fun `leaves out old articles, and keeps undated ones`() =
    runTest {
      val items =
        """<item><title>Old</title><link>https://example.com/1</link><pubDate>Thu, 17 Dec 2026 16:05:00 GMT</pubDate></item>
        <item><title>Undated</title><link>https://example.com/2</link></item>"""
      parse(rss(items)).shouldNotBeNull().articles.map { it.title } shouldBeEqualTo listOf("Undated")
    }

  @Test
  fun `articles that share a guid are told apart by link, and repeats are dropped`() =
    runTest {
      fun item(link: String) = "<item><title>T</title><guid>https://example.com/</guid><link>https://example.com/$link</link></item>"
      parse(rss(item("1") + item("2") + item("2"))).shouldNotBeNull().articles.map { it.guid } shouldBeEqualTo
        listOf("https://example.com/1", "https://example.com/2")
    }

  @Test
  fun `articles that all link to the home page are told apart by headline`() =
    runTest {
      fun item(title: String) = "<item><title>$title</title><guid>https://example.com/</guid><link>https://example.com/</link></item>"
      parse(rss(item("A") + item("B") + item("B"))).shouldNotBeNull().articles.map { it.title } shouldBeEqualTo listOf("A", "B")
    }

  @Test
  fun `an image address that was escaped twice is repaired`() =
    runTest {
      val item = """<item><title>T</title><link>https://example.com/1</link>
        <media:content url="https://example.com/a.jpg?w=1&amp;#038;h=2" medium="image"/></item>"""
      parse(rss(item)).shouldNotBeNull().articles.single().imageUrl shouldBeEqualTo "https://example.com/a.jpg?w=1&h=2"
    }

  @Test
  fun `leaves out an article whose link is not a web address`() =
    runTest {
      val items =
        """<item><title>A</title><link>javascript:alert(1)</link></item>
        <item><title>B</title><link>intent://x#Intent;end</link><guid>urn:x</guid></item>"""
      parse(rss(items)).shouldNotBeNull().articles shouldBeEqualTo emptyList()
    }

  @Test
  fun `an external entity is never loaded`() =
    runTest {
      val xml =
        """<!DOCTYPE rss [<!ENTITY x SYSTEM "file:///etc/hostname">]>
        <rss><channel><title>T</title><item><title>[&x;]</title><link>https://example.com/1</link></item></channel></rss>"""
      val host = java.io.File("/etc/hostname").takeIf { it.exists() }?.readText()?.trim()
      val titles = parse(xml)?.articles.orEmpty().map { it.title }
      titles.any { !host.isNullOrEmpty() && host in it } shouldBeEqualTo false
    }

  @Test
  fun `a web page or broken XML is not a feed`() =
    runTest {
      parse("<!DOCTYPE html><html><head><title>x</title></head><body><p>Hi</body></html>") shouldBeEqualTo null
      parse("{}") shouldBeEqualTo null
      parse("") shouldBeEqualTo null
    }

  @Test
  fun `a shared guid stays split when the other article is too old to show`() =
    runTest {
      fun item(title: String, day: Int) =
        "<item><guid>G</guid><title>$title</title><link>/$title</link><pubDate>2026-12-${day}T10:00:00Z</pubDate></item>"
      parse(rss(item("old", 17) + item("new", 19)))!!.articles.map { it.guid } shouldBeEqualTo listOf("https://example.com/new")
    }

  @Test
  fun `an address or guid too long to store is not kept`() =
    runTest {
      val long = "x".repeat(5_000)
      val feed =
        parse(
          rss(
            "<item><guid>$long</guid><title>a</title><link>/a</link></item><item><guid>b</guid><title>b</title><link>/$long</link></item>",
            channel = "<image><url>/$long</url></image>"
          )
        )!!
      feed.articles.map { it.guid } shouldBeEqualTo listOf("https://example.com/a")
      feed.imageUrl shouldBeEqualTo null
    }

  @Test
  fun `untitled articles that link to the home page stay apart`() =
    runTest {
      fun note(text: String) = "<item><link>https://example.com/</link><description>$text</description></item>"
      parse(rss(note("first") + note("second")))!!.articles.map { it.title } shouldBeEqualTo listOf("first", "second")
    }
}