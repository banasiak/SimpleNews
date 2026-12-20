package com.banasiak.android.simplenews.feed

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertTimeoutPreemptively
import java.time.Duration

class PlainTextTests {
  @Test
  fun `a title loses formatting and entities but keeps other angle brackets`() {
    plainTitle("An <em>important</em>\n  title &amp; more") shouldBeEqualTo "An important title & more"
    plainTitle("Why List<String> beats Array") shouldBeEqualTo "Why List<String> beats Array"
  }

  @Test
  fun `a summary is text only`() {
    plainSummary("<p>Hello&nbsp;<b>there</b></p><script>alert(1)</script><img src=x>") shouldBeEqualTo "Hello there"
    plainSummary("<p>News.</p><p>The post <a>News</a> appeared first on <a>Site</a>.</p>") shouldBeEqualTo "News."
    plainSummary("<img src=x>") shouldBeEqualTo null
    plainSummary("a".repeat(1000))?.length shouldBeEqualTo 300
  }

  @Test
  fun `unfinished tags do not take long`() {
    assertTimeoutPreemptively(Duration.ofSeconds(2)) { repeat(10) { plainTitle("<a ".repeat(10_000)) } }
  }
}