package com.banasiak.android.simplenews.opml

import com.banasiak.android.simplenews.data.Feed
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeLessThan
import org.amshove.kluent.shouldContain
import org.amshove.kluent.shouldNotBeNull
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.time.measureTime

class OpmlTests {
  @Test
  fun `reads an export from another reader`() {
    val text = checkNotNull(javaClass.getResource("/feeds.opml")).readText()
    val feeds = parseOpml(text).shouldNotBeNull()
    feeds.size shouldBeEqualTo 82
    feeds.mapNotNull { it.folder }.distinct().size shouldBeEqualTo 9
    feeds shouldContain
      Feed(
        url = "https://simonwillison.net/atom/everything/",
        title = "Simon Willison",
        siteUrl = "https://simonwillison.net/",
        folder = "AI & Agents"
      )
  }

  @Test
  fun `an export reads back the same`() {
    val feeds =
      listOf(
        Feed(
          url = "https://example.com/?a=1&b=2",
          title = "\"Quotes\" & <brackets> 'n' é",
          siteUrl = "https://example.com/",
          folder = "A & B"
        ),
        Feed(url = "https://example.org/feed", title = "No folder")
      )
    parseOpml(writeOpml("Feeds", feeds)) shouldBeEqualTo feeds
  }

  @Test
  fun `an export has the attribute names other readers expect`() {
    val text = writeOpml("Feeds", listOf(Feed(url = "https://example.com/feed", title = "A", siteUrl = "https://example.com/")))
    // a strict parser, because parseOpml ignores case
    val outline =
      DocumentBuilderFactory
        .newInstance()
        .newDocumentBuilder()
        .parse(text.byteInputStream())
        .getElementsByTagName("outline")
        .item(0) as Element
    outline.getAttribute("xmlUrl") shouldBeEqualTo "https://example.com/feed"
    outline.getAttribute("htmlUrl") shouldBeEqualTo "https://example.com/"
  }

  @Test
  fun `keeps only web addresses, once each`() {
    val text =
      """<opml><body><outline text="a" xmlurl="http://example.com/f"/><outline text="b" xmlUrl="https://example.com/f"/>
      <outline text="c" xmlUrl="file:///etc/passwd"/></body></opml>"""
    parseOpml(text) shouldBeEqualTo listOf(Feed(url = "https://example.com/f", title = "a"))
  }

  @Test
  fun `another kind of file is refused`() {
    parseOpml("<rss></rss>") shouldBeEqualTo null
    parseOpml("hello") shouldBeEqualTo null
  }

  @Test
  fun `reads no more than the limit`() {
    val outlines = (1..10).joinToString("") { """<outline text="$it" xmlUrl="https://a.com/$it"/>""" }
    parseOpml("<opml><body>$outlines</body></opml>", limit = 3)?.map { it.title } shouldBeEqualTo listOf("1", "2", "3")
  }

  @Test
  fun `a folder with a long name and many feeds is read quickly`() {
    val outlines = (1..5_000).joinToString("") { """<outline text="$it" xmlUrl="https://a.com/$it"/>""" }
    // the name is cleaned of entities, which is slow at this length, so it should happen only once
    val text = """<opml><body><outline text="${"&amp;amp;".repeat(2_000)}">$outlines</outline></body></opml>"""
    measureTime { parseOpml(text)?.size shouldBeEqualTo 5_000 }.inWholeMilliseconds shouldBeLessThan 1_500
  }
}