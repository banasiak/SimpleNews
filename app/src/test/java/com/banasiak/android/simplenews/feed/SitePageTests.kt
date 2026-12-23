package com.banasiak.android.simplenews.feed

import io.mockk.every
import io.mockk.mockkConstructor
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkStatic
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeLessThan
import org.jsoup.Jsoup
import org.jsoup.parser.StreamParser
import org.junit.jupiter.api.Test
import kotlin.time.measureTime

class SitePageTests {
  @Test
  fun `finds feeds and the largest icon that is not SVG`() {
    val html =
      """<head><link rel="alternate" type="application/rss+xml" href="/feed">
      <link rel="alternate" hreflang="es" href="/es">
      <link rel="icon" type="image/svg+xml" href="/icon.svg" sizes="any">
      <link rel="shortcut icon" href="/small.png" sizes="32x32">
      <link rel="apple-touch-icon" href="http://cdn.example.com/touch.png"></head>"""
    siteFeeds(html, "https://example.com/news/") shouldBeEqualTo listOf(SiteFeed("https://example.com/feed", ""))
    siteLogo(html, "https://example.com/news/") shouldBeEqualTo
      SiteLogo("https://cdn.example.com/touch.png", "https://example.com/favicon.ico")
  }

  @Test
  fun `lists every feed once, without the comments`() {
    fun link(href: String, title: String) = """<link rel="alternate" type="application/rss+xml" title="$title" href="$href">"""
    val news = link("/news", "News &amp; more") + link("/news", "Again") + link("/sport", "Sport")
    val comments = link("/comments/feed/", "") + link("/c", "Blog » Comments Feed")
    siteFeeds(news + comments, "https://example.com") shouldBeEqualTo
      listOf(SiteFeed("https://example.com/news", "News & more"), SiteFeed("https://example.com/sport", "Sport"))
    siteFeeds(comments, "https://example.com").size shouldBeEqualTo 2
  }

  @Test
  fun `a page without an icon still gives the favicon`() {
    siteLogo("<p>Hi", "https://example.com/news/") shouldBeEqualTo SiteLogo(null, "https://example.com/favicon.ico")
  }

  @Test
  fun `links come from the head, except on YouTube`() {
    val html =
      """<head><link rel="icon" href="/head.png" sizes="16x16"></head><body><p>Hi</p>
      <link rel="alternate" type="application/rss+xml" href="/feed"><link rel="icon" href="/body.png" sizes="512x512">"""
    siteFeeds(html, "https://example.com/") shouldBeEqualTo emptyList()
    siteLogo(html, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/head.png"
    // YouTube puts a channel's feed link in its body
    siteFeeds(html, "https://m.youtube.com/@a") shouldBeEqualTo listOf(SiteFeed("https://m.youtube.com/feed", ""))
    siteLogo(html, "https://m.youtube.com/@a").logoUrl shouldBeEqualTo "https://m.youtube.com/head.png"
    siteFeeds(html, "https://youtube.com.example.com/") shouldBeEqualTo emptyList()
    siteFeeds(html, "https://notyoutube.com/") shouldBeEqualTo emptyList()
  }

  @Test
  fun `icons are found against the head's base address`() {
    val html = """<head><base href="https://cdn.example.com/site/"><link rel="icon" href="i.png"></head>"""
    siteLogo(html, "https://example.com/") shouldBeEqualTo
      SiteLogo("https://cdn.example.com/site/i.png", "https://cdn.example.com/favicon.ico")
  }

  @Test
  fun `only the first links of a head are read`() {
    val small = """<link rel="icon" href="/small.png" sizes="16x16">"""
    val large = """<link rel="icon" href="/large.png" sizes="512x512">"""
    siteLogo("<head>" + small.repeat(499) + large, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/large.png"
    siteLogo("<head>" + small.repeat(500) + large, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/small.png"
  }

  @Test
  fun `only the first million characters of a page are read`() {
    val icon = """<link rel="icon" href="/i.png">"""
    siteLogo("<head>" + "<meta name=a>".repeat(70_000) + icon, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/i.png"
    siteLogo("<head>" + "<meta name=a>".repeat(80_000) + icon, "https://example.com/").logoUrl shouldBeEqualTo null
  }

  @Test
  fun `text and comments in a head don't slow reading it`() {
    // removing only the tags would leave the spaces behind, and each removal would take longer.
    // Removing a long run of comments one by one would too
    val icon = """<link rel="icon" href="/i.png">"""
    for (html in listOf("<head>" + "<meta> ".repeat(140_000) + icon, "<head>" + "<!---->".repeat(140_000) + "<meta><meta>" + icon)) {
      measureTime { siteLogo(html, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/i.png" }
        .inWholeSeconds shouldBeLessThan 3
    }
  }

  @Test
  fun `almost nothing of a head is kept once it's read`() {
    // without the removal, this page kept 158 MB on the JVM
    val html =
      "<head><template>" +
        buildString {
          var i = 0
          while (length < 1_000_000) append("<b c=").append(i++).append("><p>")
        }
    var left = Int.MAX_VALUE
    headLinks(html, "https://example.com/") { left = it.allElements.size }
    left shouldBeLessThan 100
  }

  @Test
  fun `links the parser read ahead are found`() {
    val html = """<head><noscript><meta> <meta> </noscript><link rel="icon" href="/i.png"></head>"""
    siteLogo(html, "https://example.com/").logoUrl shouldBeEqualTo "https://example.com/i.png"
  }

  @Test
  fun `a page jsoup can't read has no links`() {
    // stands in for the malformed markup that makes jsoup throw
    mockkStatic(Jsoup::class)
    mockkConstructor(StreamParser::class)
    try {
      every { anyConstructed<StreamParser>().parse(any<String>(), any()) } throws IllegalStateException()
      every { Jsoup.parse(any<String>(), any<String>()) } throws IllegalStateException()
      val html = """<head><link rel="alternate" type="application/rss+xml" href="/feed"><link rel="icon" href="/i.png">"""
      siteLogo(html, "https://example.com/") shouldBeEqualTo SiteLogo(null, "https://example.com/favicon.ico")
      siteFeeds(html, "https://example.com/") shouldBeEqualTo emptyList()
      siteFeeds(html, "https://www.youtube.com/") shouldBeEqualTo emptyList()
    } finally {
      unmockkConstructor(StreamParser::class)
      unmockkStatic(Jsoup::class)
    }
  }
}