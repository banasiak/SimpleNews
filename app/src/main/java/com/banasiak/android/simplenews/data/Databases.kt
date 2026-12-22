package com.banasiak.android.simplenews.data

import androidx.room3.AutoMigration
import androidx.room3.Database
import androidx.room3.RoomDatabase

/** The subscriptions. This is the database that backups include. */
@Database(entities = [Feed::class], version = 1)
abstract class FeedDatabase : RoomDatabase() {
  abstract fun feedDao(): FeedDao
}

/** Everything a refresh can download again, plus the read marks. Backups leave it out. */
@Database(entities = [Article::class, FetchState::class], version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
abstract class ArticleDatabase : RoomDatabase() {
  abstract fun articleDao(): ArticleDao
}