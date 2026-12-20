package com.banasiak.android.simplenews.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ArticleDao {
  @Query("SELECT * FROM articles WHERE publishedAt >= :since ORDER BY publishedAt DESC, title")
  fun observeSince(since: Long): Flow<List<Article>>

  @Query("SELECT * FROM articles WHERE feedId = :feedId")
  suspend fun byFeed(feedId: Long): List<Article>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun save(articles: List<Article>)

  /**
   * Saves what a feed now serves, keeping each known article's read mark, and the time the app
   * first saw it when its date is a guess.
   *
   * A guid counts as the same article only if the link or the headline matches too, because some
   * feeds reuse theirs. When the app made one of the guids, the link and headline decide.
   *
   * An article with a guessed date is kept for as long as the feed serves it, even after it's too
   * old to show. Otherwise the next refresh would take it for a new one.
   *
   * Returns the guids that the incoming articles are stored under.
   */
  @Transaction
  suspend fun merge(feedId: Long, incoming: List<Article>, since: Long): Set<String> {
    val known = byFeed(feedId).associateBy { it.guid }
    val incomingGuids = incoming.mapTo(mutableSetOf()) { it.guid }
    val byContent = known.values.filter { it.guid !in incomingGuids }.associateBy { it.link to it.title }

    fun storedGuid(article: Article): String {
      val sameGuid = known[article.guid]
      if (sameGuid != null && (sameGuid.link == article.link || sameGuid.title == article.title)) return article.guid
      // a new issue can repeat the last one's link and headline, so a guid from the feed is believed
      val renamed = byContent[article.link to article.title]?.takeIf { sameGuid != null || it.hasMadeGuid() || article.hasMadeGuid() }
      return renamed?.guid ?: if (sameGuid == null) article.guid else article.madeGuid()
    }
    val served = incoming.map { it.copy(guid = storedGuid(it)) }.distinctBy { it.guid }
    val merged =
      served.map { article ->
        val before = known[article.guid] ?: return@map article
        article.copy(
          read = before.read,
          publishedAt = if (article.dateGuessed) before.publishedAt else article.publishedAt
        )
      }
    save(merged.filter { it != known[it.guid] })
    val servedGuids = served.mapTo(mutableSetOf()) { it.guid }
    known.values
      .filter { it.dateGuessed && it.publishedAt < since && it.guid !in servedGuids }
      .forEach { delete(feedId, it.guid) }
    return servedGuids
  }

  @Query("UPDATE articles SET read = :read WHERE feedId = :feedId AND guid = :guid")
  suspend fun setRead(feedId: Long, guid: String, read: Boolean)

  @Transaction
  suspend fun setRead(ids: List<ArticleId>, read: Boolean) = ids.forEach { setRead(it.feedId, it.guid, read) }

  @Query("DELETE FROM articles WHERE feedId = :feedId AND guid = :guid")
  suspend fun delete(feedId: Long, guid: String)

  @Query("DELETE FROM articles WHERE publishedAt < :since AND dateGuessed = 0")
  suspend fun deleteBefore(since: Long)

  @Query("SELECT feedId FROM articles UNION SELECT feedId FROM fetch_states")
  suspend fun feedIds(): List<Long>

  @Query("DELETE FROM articles WHERE feedId = :feedId")
  suspend fun deleteArticles(feedId: Long)

  @Query("DELETE FROM fetch_states WHERE feedId = :feedId")
  suspend fun deleteState(feedId: Long)

  @Transaction
  suspend fun deleteFeed(feedId: Long) {
    deleteArticles(feedId)
    deleteState(feedId)
  }

  @Query("SELECT * FROM fetch_states")
  fun observeStates(): Flow<List<FetchState>>

  @Query("SELECT * FROM fetch_states WHERE feedId = :feedId")
  suspend fun state(feedId: Long): FetchState?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveState(state: FetchState)
}