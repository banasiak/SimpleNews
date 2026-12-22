package com.banasiak.android.simplenews.main

import com.banasiak.android.simplenews.data.Article
import com.banasiak.android.simplenews.data.ArticleId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ArticleWindowTests {
  private val monday = Instant.parse("2026-12-20T07:00:00Z")
  private val tuesday = Instant.parse("2026-12-21T07:00:00Z")
  private val window = MutableStateFlow(window("a", "b"))
  private val refreshing = MutableStateFlow(false)
  private val shown = mutableListOf<List<String>>()

  private fun article(title: String, read: Boolean = false) =
    Article(
      1,
      title,
      title,
      null,
      "https://example.com/$title",
      null,
      0,
      read = read
    )

  private fun window(vararg titles: String, start: Instant = monday) = ArticleWindow(start, titles.map { article(it) })

  private fun TestScope.collectShown() {
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      window.heldDuring(refreshing).collect {
        shown +=
          it.articles.map { article -> if (article.read) "${article.title} read" else article.title }
      }
    }
  }

  @Test
  fun `a refresh changes the list once, when it ends`() =
    runTest {
      collectShown()
      refreshing.value = true
      window.value = window("c", "a", "b")
      window.value = window("d", "c", "a", "b")
      advanceTimeBy(5.seconds)
      shown shouldBeEqualTo listOf(listOf("a", "b"))

      refreshing.value = false
      // the database can report the last feed after the refresh has ended
      window.value = window("e", "d", "c", "a", "b")
      advanceTimeBy(SETTLE + 1.milliseconds)
      shown shouldBeEqualTo listOf(listOf("a", "b"), listOf("e", "d", "c", "a", "b"))
    }

  @Test
  fun `a slow refresh shows what it has every so often`() =
    runTest {
      collectShown()
      refreshing.value = true
      window.value = window("c", "a", "b")
      advanceTimeBy(MAX_HOLD + 1.milliseconds)
      shown.last() shouldBeEqualTo listOf("c", "a", "b")
      window.value = window("d", "c", "a", "b")
      advanceTimeBy(1.seconds)
      shown.last() shouldBeEqualTo listOf("c", "a", "b")
      advanceTimeBy(MAX_HOLD)
      shown.last() shouldBeEqualTo listOf("d", "c", "a", "b")
    }

  @Test
  fun `read marks change and deleted articles leave during a refresh`() =
    runTest {
      collectShown()
      refreshing.value = true
      window.value = ArticleWindow(monday, listOf(article("c"), article("a", read = true), article("b")))
      shown.last() shouldBeEqualTo listOf("a read", "b")
      window.value = window("c", "b")
      shown.last() shouldBeEqualTo listOf("b")
      // for example, when the user undoes removing a feed
      window.value = window("c", "a", "b")
      shown.last() shouldBeEqualTo listOf("a", "b")
    }

  @Test
  fun `an empty list fills up without waiting`() =
    runTest {
      window.value = window()
      collectShown()
      refreshing.value = true
      window.value = window("a")
      shown.last() shouldBeEqualTo listOf("a")
      window.value = window("b", "a")
      shown.last() shouldBeEqualTo listOf("a")
    }

  @Test
  fun `a new day shows without waiting`() =
    runTest {
      collectShown()
      refreshing.value = true
      window.value = window("c", "b", start = tuesday)
      shown.last() shouldBeEqualTo listOf("c", "b")
    }

  @Test
  fun `changes show immediately while nothing is refreshing`() =
    runTest {
      collectShown()
      window.value = window("c", "a", "b")
      shown.last() shouldBeEqualTo listOf("c", "a", "b")
    }

  @Test
  fun `a second refresh right after the first still shows what the first one saved`() =
    runTest {
      collectShown()
      refreshing.value = true
      window.value = window("c", "a", "b")
      refreshing.value = false
      refreshing.value = true
      shown.last() shouldBeEqualTo listOf("c", "a", "b")
    }

  private fun card(at: Long, read: Boolean = false) =
    ArticleCard(
      ArticleId(1, "a$at"),
      "Feed",
      null,
      "Title",
      null,
      "https://example.com",
      null,
      at,
      read
    )

  @Test
  fun `counts the unread articles newer than any that was on screen, across days`() {
    val days =
      listOf(
        DaySection(Day.TODAY, listOf(card(60), card(50, read = true), card(40))),
        DaySection(Day.YESTERDAY, listOf(card(30), card(20), card(10)))
      )
    newArticleCount(days, newestSeen = 20) shouldBeEqualTo 3
    newArticleCount(days, newestSeen = 60) shouldBeEqualTo 0
    newArticleCount(emptyList(), newestSeen = 0) shouldBeEqualTo 0
  }
}