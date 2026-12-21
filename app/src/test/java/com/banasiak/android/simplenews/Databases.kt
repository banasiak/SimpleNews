package com.banasiak.android.simplenews

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.banasiak.android.simplenews.data.ArticleDatabase
import com.banasiak.android.simplenews.data.DefaultFeeds
import com.banasiak.android.simplenews.data.FeedDatabase
import io.mockk.mockk

// real SQLite in memory, so the queries themselves are tested
fun feedDatabase(): FeedDatabase = Room.inMemoryDatabaseBuilder<FeedDatabase>(mockk<Context>(relaxed = true)).forTest()

/** A feed database built the way the app builds its own, with the default feeds. */
fun newInstallFeedDatabase(): FeedDatabase =
  Room.inMemoryDatabaseBuilder<FeedDatabase>(mockk<Context>(relaxed = true)).addCallback(DefaultFeeds).forTest()

fun articleDatabase(): ArticleDatabase = Room.inMemoryDatabaseBuilder<ArticleDatabase>(mockk<Context>(relaxed = true)).forTest()

private fun <T : RoomDatabase> RoomDatabase.Builder<T>.forTest(): T =
  setDriver(BundledSQLiteDriver()).setJournalMode(RoomDatabase.JournalMode.TRUNCATE).build()