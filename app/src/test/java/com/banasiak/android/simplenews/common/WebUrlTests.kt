package com.banasiak.android.simplenews.common

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test

class WebUrlTests {
  @Test
  fun `an address without a scheme gets https`() {
    httpsUrlOrNull(" example.com/feed ") shouldBeEqualTo "https://example.com/feed"
  }

  @Test
  fun `http is upgraded and loses port 80`() {
    httpsUrlOrNull("http://example.com:80/feed") shouldBeEqualTo "https://example.com/feed"
    httpsUrlOrNull("http://example.com:8080/feed") shouldBeEqualTo "https://example.com:8080/feed"
  }

  @Test
  fun `anything that is not a web address is refused`() {
    listOf(
      null,
      "",
      "hello",
      "two words.com",
      "file:///etc/passwd",
      "javascript:alert(1)",
      "intent://x#Intent;end",
      "a.com/${"x".repeat(5_000)}"
    )
      .forEach { httpsUrlOrNull(it) shouldBeEqualTo null }
  }

  @Test
  fun `an address's length is counted as it's stored`() {
    httpsUrlOrNull("a.com/${"{".repeat(1_300)}")?.length shouldBeEqualTo 3_914
    httpsUrlOrNull("a.com/${"{".repeat(1_400)}") shouldBeEqualTo null
  }

  @Test
  fun `a link resolves against its base but never to another scheme`() {
    resolveWebUrl("https://example.com/a/", "b").toString() shouldBeEqualTo "https://example.com/a/b"
    resolveWebUrl("https://example.com/a/", "//cdn.example.com/b").toString() shouldBeEqualTo "https://cdn.example.com/b"
    listOf("javascript:alert(1)", "intent://x#Intent;end", "tel:123", "file:///x")
      .forEach { resolveWebUrl("https://example.com", it) shouldBeEqualTo null }
  }

  @Test
  fun `finds the address in shared text`() {
    listOf(
      "https://example.com/news",
      "http://example.com/news",
      "  example.com/news ",
      "A headline: with a colon https://example.com/news",
      "\"A quote\"\nhttps://example.com/news\nSent from my phone https://other.com",
      "Read this (https://example.com/news).",
      "HTTPS://example.com/news"
    ).forEach { sharedAddress(it) shouldBeEqualTo "https://example.com/news" }
  }

  @Test
  fun `shared text without a web address gives nothing`() {
    listOf(
      null,
      "",
      "just some words",
      "javascript:alert(1)",
      "intent://x#Intent;end",
      "content://com.example/1",
      "https://",
      "x ".repeat(20_000)
    )
      .forEach { sharedAddress(it) shouldBeEqualTo null }
  }

  @Test
  fun `a scheme counts only at the start, and feed is a web address`() {
    httpsUrlOrNull("example.com/rss?url=https://other.com/feed") shouldBeEqualTo "https://example.com/rss?url=https://other.com/feed"
    httpsUrlOrNull("feed://example.com/rss") shouldBeEqualTo "https://example.com/rss"
    httpsUrlOrNull("feed:https://example.com/rss") shouldBeEqualTo "https://example.com/rss"
  }

  @Test
  fun `a shared address keeps its own brackets`() {
    val address = "https://en.wikipedia.org/wiki/Feed_(disambiguation)"
    listOf(address, "See ($address).", "$address,").forEach { sharedAddress(it) shouldBeEqualTo address }
  }
}