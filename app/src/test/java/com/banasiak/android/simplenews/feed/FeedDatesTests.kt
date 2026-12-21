package com.banasiak.android.simplenews.feed

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import java.time.Instant

class FeedDatesTests {
  private val expected = Instant.parse("2026-12-19T16:05:00Z")

  @Test
  fun `reads the formats feeds use`() {
    listOf(
      "Sat, 19 Dec 2026 16:05:00 GMT",
      "Sat, 19 Dec 2026 16:05:00 +0000",
      "Sat, 19 Dec 2026 16:05 UT",
      "Sat, 19 Dec 2026 11:05:00 EST",
      "19 Dec 2026 09:05:00 -0700",
      "Sat, 19 December 2026 16:05:00 Z",
      "Sat, 19 Dec 26 16:05:00 +0000",
      "Mon, 19 Dec 2026 16:05:00 +00:00",
      "2026-12-19T16:05:00Z",
      "2026-12-19T09:05:00.000-07:00",
      "2026-12-19 16:05:00",
      "2026-12-19T16:05:00+0000",
      "2026-12-19 09:05:00 -0700",
      "2026-12-19 16:05:00 UTC",
      "2026-12-19T18:05+02",
      "Sat, 19 Dec 2026 16:05:00",
      "Sat, 19 Dec 2026 17:05:00 CET",
      "Sat, 19 Dec 2026 17:05:00 GMT+1",
      "Saturday, 19-Dec-26 16:05:00 GMT",
      "December 19, 2026 16:05:00",
      "Sat, 19 Dec 2026 16:05:00 NOWHERE",
      "2026-12-19t16:05:00z",
      "December 19, 2026 4:05 PM",
      "Dec 19, 2026 11:05:00 am EST",
      "Sun, 20 Dec 2026 01:05:00 JST",
      "Sat, 19 Dec 2026 21:35:00 IST",
      "Sat, 19 Dec 2026 16:05:00 +0000 (UTC)",
      "Sat Dec 19 2026 09:05:00 GMT-0700 (Mountain Standard Time)",
      "Sat Dec 19 16:05:00 UTC 2026",
      "Sat Dec 19 11:05:00 EST 2026",
      "Sat Dec 19 16:05:00 2026"
    ).forEach { parseFeedDate(it) shouldBeEqualTo expected }
  }

  @Test
  fun `a bare date lands at noon`() {
    listOf("2026-12-19", "Sat, 19 Dec 2026", "December 19, 2026")
      .forEach { parseFeedDate(it) shouldBeEqualTo Instant.parse("2026-12-19T12:00:00Z") }
  }

  @Test
  fun `twelve is midnight in the morning and noon after it`() {
    parseFeedDate("December 19, 2026 12:30 AM") shouldBeEqualTo Instant.parse("2026-12-19T00:30:00Z")
    parseFeedDate("December 19, 2026 12:30 PM") shouldBeEqualTo Instant.parse("2026-12-19T12:30:00Z")
  }

  @Test
  fun `a no-break space counts as a space`() {
    parseFeedDate("\u00A0Sat,\u00A019 Dec 2026\u00A016:05:00 GMT") shouldBeEqualTo Instant.parse("2026-12-19T16:05:00Z")
  }

  @Test
  fun `anything else is null`() {
    listOf(
      null,
      "",
      "yesterday",
      "32 Dec 2026 16:05:00 GMT",
      "19 Foo 2026",
      "2026-13-01",
      "19 Dec 2026 25:00:00",
      "(UTC)",
      "Sat Dec 19 16:05:00 UTC"
    ).forEach {
      parseFeedDate(it) shouldBeEqualTo
        null
    }
  }
}