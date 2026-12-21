package com.banasiak.android.simplenews.main

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeNull
import org.junit.jupiter.api.Test

class PinnedDayTests {
  private data class Item(
    override val index: Int,
    override val key: Any,
    override val offset: Int,
    override val size: Int,
    override val contentType: Any?
  ) : LazyListItemInfo

  private fun header(index: Int, key: String, offset: Int) = Item(index, key, offset, 50, DAY_TYPE)

  private fun article(index: Int, offset: Int) = Item(index, "a$index", offset, 200, ARTICLE_TYPE)

  @Test
  fun `no header is pinned at the top of the list`() {
    val items = listOf(header(0, "TODAY", 0), article(1, 50), article(2, 250))
    pinnedDay(items, firstIndex = 0, firstOffset = 0).shouldBeNull()
  }

  @Test
  fun `the pinned header names the article just below it`() {
    // scrolled so that article 1 ends at 120, below the header's bottom at 50
    val items = listOf(header(0, "TODAY", 0), article(1, -80), article(2, 120))
    pinnedDay(items, firstIndex = 1, firstOffset = 80) shouldBeEqualTo PinnedDay("TODAY", "a1")
  }

  @Test
  fun `skips an article hidden behind the header`() {
    val items = listOf(header(0, "TODAY", 0), article(1, -160), article(2, 40))
    pinnedDay(items, firstIndex = 1, firstOffset = 160) shouldBeEqualTo PinnedDay("TODAY", "a2")
  }

  @Test
  fun `the later header takes over once it's pinned`() {
    val items = listOf(header(3, "YESTERDAY", 0), article(2, -100), article(4, 20))
    pinnedDay(items, firstIndex = 3, firstOffset = 10) shouldBeEqualTo PinnedDay("YESTERDAY", "a4")
  }

  @Test
  fun `never names an article from the next day`() {
    // today's last article has scrolled under the header, and yesterday's header is pushing it up
    val items = listOf(header(0, "TODAY", -30), article(1, -190), header(2, "YESTERDAY", 20), article(3, 70))
    pinnedDay(items, firstIndex = 1, firstOffset = 190).shouldBeNull()
  }
}