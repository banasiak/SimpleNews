package com.banasiak.android.simplenews.main

import android.os.Parcelable
import androidx.compose.foundation.lazy.LazyListItemInfo
import com.banasiak.android.simplenews.data.ArticleId
import kotlinx.parcelize.Parcelize

/** The article at the top of the list, saved so the list can come back to it after Android ends the app. */
@Parcelize
// the title breaks ties between articles with the same date, the way the list sorts them
data class ListAnchor(val id: ArticleId, val publishedAt: Long, val title: String, val scrollOffset: Int) : Parcelable

/**
 * Returns the first article on screen, or null when the list is at its top. [items] are the list's visible items,
 * which include a pinned day header, and [cards] holds the articles in the list.
 */
fun listAnchor(items: List<LazyListItemInfo>, firstIndex: Int, firstOffset: Int, cards: Map<ArticleId, ArticleCard>): ListAnchor? {
  if (firstIndex == 0 && firstOffset == 0) return null
  val article = items.filter { it.index >= firstIndex && it.key is ArticleId }.minByOrNull { it.index } ?: return null
  val id = article.key as ArticleId
  val card = cards[id] ?: return null
  // below a day header, the article's own top is on screen
  return ListAnchor(id, card.publishedAt, card.title, if (article.index == firstIndex) firstOffset else 0)
}

/**
 * Returns the list index and scroll offset that bring back [anchor] in [days], laid out as each day's header followed
 * by its articles. If the article is gone, for example hidden once it was read, this is the top of the next article
 * after it by date. Returns null when [days] is empty.
 */
fun anchorPosition(days: List<DaySection>, anchor: ListAnchor): Pair<Int, Int>? {
  var index = 0
  var next: Int? = null
  var last: Int? = null
  days.forEach { section ->
    index++
    section.articles.forEach { article ->
      if (article.id == anchor.id) return index to anchor.scrollOffset
      if (next == null && article.comesAfter(anchor)) next = index
      last = index
      index++
    }
  }
  return (next ?: last)?.let { it to 0 }
}

// in the order of ArticleDao's query: newest first, then by title
private fun ArticleCard.comesAfter(anchor: ListAnchor): Boolean =
  publishedAt < anchor.publishedAt || (publishedAt == anchor.publishedAt && title > anchor.title)