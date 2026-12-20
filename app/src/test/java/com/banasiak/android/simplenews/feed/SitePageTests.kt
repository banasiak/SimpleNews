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
      SitePage(listOf("https://example.com/feed"), "https://cdn.example.com/touch.png", "https://example.com/favicon.ico")
  }

  @Test
  fun `a page without an icon still gives the favicon`() {
    parseSitePage("<p>Hi", "https://example.com/news/") shouldBeEqualTo SitePage(emptyList(), null, "https://example.com/favicon.ico")
  }
}