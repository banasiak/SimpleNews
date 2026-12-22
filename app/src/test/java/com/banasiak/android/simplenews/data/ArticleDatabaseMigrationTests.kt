package com.banasiak.android.simplenews.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ArticleDatabaseMigrationTests {
  @TempDir lateinit var dir: File

  @Test
  fun `version 1 keeps its fetch states and articles`() =
    runTest {
      val file = File(dir, "articles.db")
      // version 1's tables, from app/schemas
      BundledSQLiteDriver().open(file.path).apply {
        execSQL(
          "CREATE TABLE `articles` (`feedId` INTEGER NOT NULL, `guid` TEXT NOT NULL, `title` TEXT NOT NULL, `summary` TEXT, " +
            "`link` TEXT NOT NULL, `imageUrl` TEXT, `publishedAt` INTEGER NOT NULL, `dateGuessed` INTEGER NOT NULL, " +
            "`read` INTEGER NOT NULL, PRIMARY KEY(`feedId`, `guid`))"
        )
        execSQL("CREATE INDEX `index_articles_publishedAt` ON `articles` (`publishedAt`)")
        execSQL(
          "CREATE TABLE `fetch_states` (`feedId` INTEGER NOT NULL, `etag` TEXT, `lastModified` TEXT, `error` TEXT, " +
            "`feedImageUrl` TEXT, `logoUrl` TEXT, `logoCheckedAt` INTEGER, PRIMARY KEY(`feedId`))"
        )
        execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
        execSQL("INSERT INTO room_master_table (id,identity_hash) VALUES(42, '16539c5e7e8a74a31b1cf71ab4dbb0c4')")
        execSQL("PRAGMA user_version = 1")
        execSQL("INSERT INTO fetch_states (feedId, etag, error, logoCheckedAt) VALUES (1, '\"e\"', 'NOT_FOUND', 5)")
        execSQL("INSERT INTO articles VALUES (1, 'g', 'Title', NULL, 'https://a.com/', NULL, 100, 0, 1)")
        close()
      }
      val context = mockk<Context>(relaxed = true)
      every { context.applicationContext } returns context
      every { context.getDatabasePath(any()) } returns file
      val database = Room.databaseBuilder<ArticleDatabase>(context, file.path).setDriver(BundledSQLiteDriver()).build()
      val dao = database.articleDao()
      dao.state(1) shouldBeEqualTo FetchState(1, etag = "\"e\"", error = FetchError.NOT_FOUND, logoCheckedAt = 5)
      dao.byFeed(1).single().read shouldBeEqualTo true
      database.close()
    }
}