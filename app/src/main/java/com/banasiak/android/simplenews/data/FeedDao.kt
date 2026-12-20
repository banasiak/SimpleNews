package com.banasiak.android.simplenews.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FeedDao {
  @Query("SELECT * FROM feeds ORDER BY title COLLATE NOCASE")
  fun observeAll(): Flow<List<Feed>>

  @Query("SELECT * FROM feeds ORDER BY title COLLATE NOCASE")
  suspend fun all(): List<Feed>

  @Query("SELECT * FROM feeds WHERE url = :url")
  suspend fun byUrl(url: String): Feed?

  /** Returns the new row's ID for each feed, or -1 for a feed whose address is already there. */
  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insert(feeds: List<Feed>): List<Long>

  @Query("UPDATE feeds SET title = :title, siteUrl = :siteUrl WHERE id = :id")
  suspend fun setDetails(id: Long, title: String, siteUrl: String?)

  /** Returns how many rows it deleted: 0 if the feed was already gone. */
  @Query("DELETE FROM feeds WHERE id = :id")
  suspend fun delete(id: Long): Int
}