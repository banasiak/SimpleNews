package com.banasiak.android.simplenews.data

import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection

/**
 * Subscribes a new install to the owner's blog. Room calls this only when it creates `feeds.db`, so
 * a restored backup keeps its own feeds, and a user who removes the blog doesn't get it back.
 */
object DefaultFeeds : RoomDatabase.Callback() {
  val feeds =
    listOf(Feed(url = "https://blog.banasiak.com/index.xml", title = "Cesspool of Knowledge", siteUrl = "https://blog.banasiak.com/"))

  override suspend fun onCreate(connection: SQLiteConnection) {
    feeds.forEach { feed ->
      connection.prepare("INSERT INTO feeds (url, title, siteUrl, folder) VALUES (?, ?, ?, ?)").use { statement ->
        statement.bindText(1, feed.url)
        statement.bindText(2, feed.title)
        feed.siteUrl?.let { statement.bindText(3, it) } ?: statement.bindNull(3)
        feed.folder?.let { statement.bindText(4, it) } ?: statement.bindNull(4)
        statement.step()
      }
    }
  }
}