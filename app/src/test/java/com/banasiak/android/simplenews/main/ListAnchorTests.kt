package com.banasiak.android.simplenews.main

import androidx.compose.foundation.lazy.LazyListItemInfo
import com.banasiak.android.simplenews.data.ArticleId
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeNull
import org.junit.jupiter.api.Test

class ListAnchorTests {
  private data class Item(
    override val index: Int,
    override val key: Any,
    override val offset: Int,
    override val size: Int,
    override val contentType: Any?
  ) : LazyListItemInfo

  private fun id(n: Int) = ArticleId(1, "a$n")

  private fun card(n: Int, at: Long) =
    ArticleCard(id(n), "Feed", null, "Title $n", null, "https://example.com/$n", null, at, read = false)

  // today: 1 at 50, 2 at 40. yesterday: 3 at 20, 4 at 10
  private val days =
    listOf(DaySection(Day.TODAY, listOf(card(1, 50), card(2, 40))), DaySection(Day.YESTERDAY, listOf(card(3, 20), card(4, 10))))
  private val cards = days.flatMap { it.articles }.associateBy { it.id }

  @Test
  fun `the top of the list has no anchor`() {
    val items = listOf(Item(0, "TODAY", 0, 50, DAY_TYPE), Item(1, id(1), 50, 200, ARTICLE_TYPE))
    listAnchor(items, firstIndex = 0, firstOffset = 0, cards).shouldBeNull()
  }

  @Test
  fun `the anchor is the first article on screen, with how far it's scrolled`() {
    // the pinned header is listed at the top, over article 2
    val items = listOf(Item(0, "TODAY", 0, 50, DAY_TYPE), Item(2, id(2), -30, 200, ARTICLE_TYPE), Item(3, "YESTERDAY", 170, 50, DAY_TYPE))
    listAnchor(items, firstIndex = 2, firstOffset = 30, cards) shouldBeEqualTo ListAnchor(id(2), 40, "Title 2", 30)
  }

  @Test
  fun `below a day header, the anchor is the article after it`() {
    val items = listOf(Item(3, "YESTERDAY", 0, 50, DAY_TYPE), Item(4, id(3), 50, 200, ARTICLE_TYPE))
    listAnchor(items, firstIndex = 3, firstOffset = 10, cards) shouldBeEqualTo ListAnchor(id(3), 20, "Title 3", 0)
  }

  @Test
  fun `an article still in the list comes back where it was`() {
    anchorPosition(days, ListAnchor(id(3), 20, "Title 3", 30)) shouldBeEqualTo (4 to 30)
  }

  @Test
  fun `a hidden article is replaced by the next one after it`() {
    // article 2, at 40, was read and hidden, so article 3 is next
    val shown = listOf(DaySection(Day.TODAY, listOf(card(1, 50))), DaySection(Day.YESTERDAY, listOf(card(3, 20), card(4, 10))))
    anchorPosition(shown, ListAnchor(id(2), 40, "Title 2", 30)) shouldBeEqualTo (3 to 0)
  }

  @Test
  fun `with nothing after it, the list goes to its last article`() {
    anchorPosition(days, ListAnchor(id(9), 5, "Title 9", 0)) shouldBeEqualTo (5 to 0)
    anchorPosition(emptyList(), ListAnchor(id(9), 5, "Title 9", 0)).shouldBeNull()
  }

  @Test
  fun `among articles with the same date, a hidden one is replaced by the next by title`() {
    // A, B, D and E share a date, sorted by title the way the list is, and C was hidden
    val shown = listOf(DaySection(Day.TODAY, listOf("A", "B", "D", "E").map { card(it.first().code, 50).copy(title = it) }))
    anchorPosition(shown, ListAnchor(id(99), 50, "C", 30)) shouldBeEqualTo (3 to 0)
  }
}