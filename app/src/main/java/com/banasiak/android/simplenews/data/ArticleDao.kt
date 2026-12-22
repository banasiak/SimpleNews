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

  @Query("SELECT COUNT(*) FROM articles WHERE feedId = :feedId")
  suspend fun count(feedId: Long): Int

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
    // first too, so a feed that flooded the table before the limit loads only what's kept
    trim(feedId, MAX_PER_FEED)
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
    // articles the feed no longer serves go first. Undated ones from one refresh share a time, and
    // deleting one the feed still serves would bring it back at the next refresh, as new and unread
    val excess = count(feedId) - MAX_PER_FEED
    if (excess > 0) {
      byFeed(feedId)
        .sortedWith(compareBy<Article>({ it.guid in servedGuids }, { it.publishedAt }, { it.guid }))
        .take(excess)
        .forEach { delete(feedId, it.guid) }
    }
    return servedGuids
  }

  @Query("UPDATE articles SET read = :read WHERE feedId = :feedId AND guid = :guid")
  suspend fun setRead(feedId: Long, guid: String, read: Boolean)

  @Transaction
  suspend fun setRead(ids: List<ArticleId>, read: Boolean) = ids.forEach { setRead(it.feedId, it.guid, read) }

  @Query("DELETE FROM articles WHERE feedId = :feedId AND guid = :guid")
  suspend fun delete(feedId: Long, guid: String)

  /** Deletes all but the newest [keep] of the feed's articles. */
  @Query(
    "DELETE FROM articles WHERE feedId = :feedId AND guid NOT IN " +
      "(SELECT guid FROM articles WHERE feedId = :feedId ORDER BY publishedAt DESC, guid LIMIT :keep)"
  )
  suspend fun trim(feedId: Long, keep: Int)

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

  companion object {
    /**
     * The most articles one feed keeps. A hostile feed of undated articles with new links at every
     * refresh would otherwise grow the table until a refresh ran out of memory. Real feeds keep far
     * fewer, since dated articles older than yesterday are left out.
     */
    const val MAX_PER_FEED = 1000
  }
}