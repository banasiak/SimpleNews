package com.banasiak.android.simplenews.main

import com.banasiak.android.simplenews.data.Article
import com.banasiak.android.simplenews.data.id
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.transformLatest
import java.time.Instant
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

// a refresh of about 80 feeds takes less than this, unless one of them is stuck
internal val MAX_HOLD = 10.seconds

// the database can report the last change a moment after the refresh ends
internal val SETTLE = 250.milliseconds

/** The articles dated since [start], newest first. */
data class ArticleWindow(val start: Instant, val articles: List<Article>)

/**
 * Holds the list still during a refresh, which otherwise changes it once for every feed it saves. While [refreshing] is
 * true, only read marks change, and articles that were deleted leave. Everything else shows when the refresh ends, or
 * every [MAX_HOLD] during a slow one. An empty list, or one for a new day, isn't held.
 */
fun Flow<ArticleWindow>.heldDuring(refreshing: Flow<Boolean>): Flow<ArticleWindow> =
  flow {
    var held: ArticleWindow? = null
    var heldFor: Int? = null
    combine(this@heldDuring, refreshing.holds(), ::Pair).collect { (latest, hold) ->
      val before = held
      if (before == null || before.articles.isEmpty() || before.start != latest.start || hold == null || hold != heldFor) {
        held = latest
        heldFor = hold
        emit(latest)
      } else {
        emit(before.withChangesFrom(latest))
      }
    }
  }.distinctUntilChanged()

/** Emits null while the list is free to change, and a new number each time a hold starts. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun Flow<Boolean>.holds(): Flow<Int?> =
  flow {
    var hold = 0
    emitAll(
      transformLatest { refreshing ->
        if (!refreshing) {
          if (hold > 0) delay(SETTLE)
          emit(null)
          return@transformLatest
        }
        while (true) {
          emit(++hold)
          delay(MAX_HOLD)
        }
      }
    )
  }

private fun ArticleWindow.withChangesFrom(latest: ArticleWindow): ArticleWindow {
  val read = latest.articles.associate { it.id to it.read }
  return copy(articles = articles.mapNotNull { article -> read[article.id]?.let { article.copy(read = it) } })
}

/**
 * Returns how many unread articles in [days] are newer than [newestSeen], the date of the newest article that has been on
 * screen.
 */
fun newArticleCount(days: List<DaySection>, newestSeen: Long): Int =
  days
    .asSequence()
    .flatMap { it.articles }
    .takeWhile { it.publishedAt > newestSeen }
    .count { !it.read }