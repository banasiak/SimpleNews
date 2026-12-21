package com.banasiak.android.simplenews.main

import androidx.compose.foundation.lazy.LazyListItemInfo

const val DAY_TYPE = "day"
const val ARTICLE_TYPE = "article"

data class PinnedDay(val headerKey: Any, val articleKey: Any)

/**
 * Returns the day header that's pinned to the top of the list and the article just below it, or null
 * when no header is pinned. A header is pinned once the list has scrolled past its own place.
 * [items] are the list's visible items, which include the pinned header.
 */
fun pinnedDay(items: List<LazyListItemInfo>, firstIndex: Int, firstOffset: Int): PinnedDay? {
  val header =
    items
      .filter { it.contentType == DAY_TYPE && (it.index < firstIndex || (it.index == firstIndex && firstOffset > 0)) }
      .maxByOrNull { it.index } ?: return null
  val nextHeader = items.filter { it.contentType == DAY_TYPE && it.index > header.index }.minOfOrNull { it.index } ?: Int.MAX_VALUE
  val headerBottom = header.offset + header.size
  val article =
    items
      .filter { it.contentType == ARTICLE_TYPE && it.index in header.index + 1 until nextHeader }
      .filter { it.offset + it.size > headerBottom }
      .minByOrNull { it.index } ?: return null
  return PinnedDay(header.key, article.key)
}