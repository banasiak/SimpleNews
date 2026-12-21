package com.banasiak.android.simplenews.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

// data_extraction_rules.xml names both of these files
private const val FEED_DATABASE = "feeds.db"
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
  name = "settings",
  corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
  @Singleton
  @Provides
  fun provideSettingsDataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.dataStore

  @Singleton
  @Provides
  fun provideFeedDao(@ApplicationContext context: Context): FeedDao =
    Room
      .databaseBuilder<FeedDatabase>(context, FEED_DATABASE)
      .setDriver(AndroidSQLiteDriver())
      // a write-ahead log would hold recent changes in a second file, which a backup would miss
      .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
      .addCallback(DefaultFeeds)
      .build()
      .feedDao()

  @Singleton
  @Provides
  fun provideArticleDao(@ApplicationContext context: Context): ArticleDao =
    Room
      .databaseBuilder<ArticleDatabase>(context, "articles.db")
      .setDriver(AndroidSQLiteDriver())
      .build()
      .articleDao()
}