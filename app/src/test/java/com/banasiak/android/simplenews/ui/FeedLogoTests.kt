package com.banasiak.android.simplenews.ui

import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test

class FeedLogoTests {
  @Test
  fun `the first character can be an emoji`() {
    listOf("News" to "N", "\uD83D\uDE80 Space" to "\uD83D\uDE80", "" to "").forEach { (name, first) ->
      firstCharacter(name) shouldBeEqualTo
        first
    }
  }
}