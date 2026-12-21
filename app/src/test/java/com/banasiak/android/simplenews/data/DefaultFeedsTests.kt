package com.banasiak.android.simplenews.data

import android.content.Context
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.banasiak.android.simplenews.newInstallFeedDatabase
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class DefaultFeedsTests {
  @Test
  fun `a new install follows the blog`() =
    runTest {
      val dao = newInstallFeedDatabase().feedDao()
      dao.all() shouldBeEqualTo
        listOf(
          Feed(id = 1, url = "https://blog.banasiak.com/index.xml", title = "Cesspool of Knowledge", siteUrl = "https://blog.banasiak.com/")
        )
    }

  @Test
  fun `a removed default feed stays removed when the database is opened again`(@TempDir dir: File) =
    runTest {
      val context = mockk<Context> { every { getDatabasePath(any()) } answers { File(dir, firstArg<String>()) } }
      fun open() =
        Room
          .databaseBuilder<FeedDatabase>(context, "feeds.db")
          .setDriver(BundledSQLiteDriver())
          .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
          .addCallback(DefaultFeeds)
          .build()

      val first = open()
      first.feedDao().run { delete(all().single().id) }
      first.close()

      val second = open()
      second.feedDao().all() shouldBeEqualTo emptyList()
      second.close()
    }
}