package com.banasiak.android.simplenews.common

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class NewsWindowTests {
  @Test
  fun `the window follows the local calendar, across a daylight saving change`() {
    // clocks in New York went forward on March 8
    val clock = Clock.fixed(Instant.parse("2026-03-09T03:30:00Z"), ZoneId.of("America/New_York"))
    clock.startOfYesterday() shouldBeEqualTo Instant.parse("2026-03-07T05:00:00Z")
  }
}