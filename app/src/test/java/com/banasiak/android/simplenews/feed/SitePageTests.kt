package com.banasiak.android.simplenews.feed

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test

class SitePageTests {
  @Test
  fun `finds feeds and the largest icon that is not SVG`() {
    val html =
      """<head><link rel="alternate" type="application/rss+xml" href="/feed">
      <link rel="alternate" hreflang="es" href="/es">
      <link rel="icon" type="image/svg+xml" href="/icon.svg" sizes="any">
      <link rel="shortcut icon" href="/small.png" sizes="32x32">
      <link rel="apple-touch-icon" href="http://cdn.example.com/touch.png"></head>"""
    parseSitePage(html, "https://example.com/news/") shouldBeEqualTo
      SitePage(listOf(SiteFeed("https://example.com/feed", "")), "https://cdn.example.com/touch.png", "https://example.com/favicon.ico")
  }

  @Test
  fun `lists every feed once, without the comments`() {
    fun link(href: String, title: String) = """<link rel="alternate" type="application/rss+xml" title="$title" href="$href">"""
    val news = link("/news", "News &amp; more") + link("/news", "Again") + link("/sport", "Sport")
    val comments = link("/comments/feed/", "") + link("/c", "Blog » Comments Feed")
    parseSitePage(news + comments, "https://example.com").feeds shouldBeEqualTo
      listOf(SiteFeed("https://example.com/news", "News & more"), SiteFeed("https://example.com/sport", "Sport"))
    parseSitePage(comments, "https://example.com").feeds.size shouldBeEqualTo 2
  }

  @Test
  fun `a page without an icon still gives the favicon`() {
    parseSitePage("<p>Hi", "https://example.com/news/") shouldBeEqualTo SitePage(emptyList(), null, "https://example.com/favicon.ico")
  }
}