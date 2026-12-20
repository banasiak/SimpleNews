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