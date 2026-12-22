package com.banasiak.android.simplenews.data

import com.banasiak.android.simplenews.articleDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class ArticleDaoTests {
  private val database = articleDatabase()
  private val dao = database.articleDao()

  @AfterEach
  fun close() = database.close()

  private fun article(guid: String, at: Long, guessed: Boolean = false, title: String = guid) =
    Article(1, guid, title, null, "https://example.com/$guid", null, at, guessed)

  @Test
  fun `a refresh updates an article without losing its read mark`() =
    runTest {
      dao.merge(1, listOf(article("a", 100)), since = 0)
      dao.setRead(1, "a", true)
      dao.merge(1, listOf(article("a", 110, title = "Corrected")), since = 0)
      dao.byFeed(1) shouldBeEqualTo listOf(article("a", 110, title = "Corrected").copy(read = true))
    }

  @Test
  fun `a feed keeps only its newest articles, even if it flooded the table before`() =
    runTest {
      val max = ArticleDao.MAX_PER_FEED
      // saved without the limit, the way an earlier version could have
      dao.save((1..max + 500).map { article("old$it", it.toLong(), guessed = true) })
      dao.merge(1, (1..max).map { article("new$it", 10_000L + it, guessed = true) }, since = 0)
      val kept = dao.byFeed(1)
      kept.size shouldBeEqualTo max
      kept.all { it.guid.startsWith("new") } shouldBeEqualTo true
      // another feed's articles don't count against it
      dao.merge(2, listOf(article("a", 1).copy(feedId = 2)), since = 0)
      dao.byFeed(2).size shouldBeEqualTo 1
    }

  @Test
  fun `a feed at its limit drops what it no longer serves, not what it still does`() =
    runTest {
      val max = ArticleDao.MAX_PER_FEED
      // undated, so all of these share the time they were first seen
      val first = (1..max).map { article("a$it", 100, guessed = true) }
      dao.merge(1, first, since = 0)
      dao.setRead(first.map { ArticleId(1, it.guid) }, true)
      // one new article arrives, and the feed stops serving one from the middle. A deletion by
      // date, then guid, would drop a1 instead
      val next = listOf(article("new", 200, guessed = true)) + first.filter { it.guid != "a500" }
      repeat(3) { dao.merge(1, next, since = 0) }
      val kept = dao.byFeed(1)
      kept.map { it.guid }.toSet() shouldBeEqualTo next.map { it.guid }.toSet()
      kept.filter { !it.read }.map { it.guid } shouldBeEqualTo listOf("new")
    }

  @Test
  fun `an undated article keeps the time it was first seen`() =
    runTest {
      dao.merge(1, listOf(article("a", 100, guessed = true)), since = 0)
      dao.merge(1, listOf(article("a", 500, guessed = true)), since = 0)
      dao.byFeed(1).single().publishedAt shouldBeEqualTo 100
    }

  @Test
  fun `an undated article that expired does not come back as new`() =
    runTest {
      dao.merge(1, listOf(article("a", 100, guessed = true)), since = 0)
      dao.deleteBefore(200)
      dao.merge(1, listOf(article("a", 500, guessed = true)), since = 200)
      dao.observeSince(200).first() shouldBeEqualTo emptyList()

      // and it's forgotten once the feed drops it
      dao.merge(1, emptyList(), since = 200)
      dao.byFeed(1) shouldBeEqualTo emptyList()
    }

  @Test
  fun `shows the window, newest first`() =
    runTest {
      dao.merge(1, listOf(article("old", 100), article("b", 200), article("c", 300)), since = 0)
      dao.observeSince(200).first().map { it.guid } shouldBeEqualTo listOf("c", "b")
    }
}