package com.banasiak.android.simplenews.data

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test

class FeedHealthTests {
  private val feeds = listOf(Feed(1, "https://a.com/", "A"), Feed(2, "https://b.com/", "B"))

  private fun health(vararg errors: FetchError?) =
    feedHealth(feeds, errors.withIndex().associate { (i, error) -> i + 1L to FetchState(i + 1L, error = error) })

  @Test
  fun `being offline is not every feed's fault`() {
    health(FetchError.OFFLINE, FetchError.OFFLINE) shouldBeEqualTo FeedHealth(true, emptyMap())
  }

  @Test
  fun `one feed that can't be reached is broken`() {
    health(FetchError.OFFLINE, null) shouldBeEqualTo FeedHealth(false, mapOf(1L to FetchError.OFFLINE))
    health(FetchError.OFFLINE, FetchError.SERVER).errors.size shouldBeEqualTo 2
  }

  @Test
  fun `no feeds, or none fetched yet, is healthy`() {
    feedHealth(emptyList(), emptyMap()) shouldBeEqualTo FeedHealth(false, emptyMap())
    feedHealth(feeds, emptyMap()) shouldBeEqualTo FeedHealth(false, emptyMap())
  }
}