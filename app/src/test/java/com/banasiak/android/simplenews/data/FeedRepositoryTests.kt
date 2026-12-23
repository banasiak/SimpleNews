package com.banasiak.android.simplenews.data

import com.banasiak.android.simplenews.articleDatabase
import com.banasiak.android.simplenews.feed.FeedFetcher
import com.banasiak.android.simplenews.feed.FetchResult
import com.banasiak.android.simplenews.feed.RssFeedParser
import com.banasiak.android.simplenews.feed.SiteFeed
import com.banasiak.android.simplenews.feedDatabase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.spyk
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.amshove.kluent.shouldBeEqualTo
import org.amshove.kluent.shouldBeInstanceOf
import org.jsoup.Jsoup
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.milliseconds

class FeedRepositoryTests {
  private val feedDatabase = feedDatabase()
  private val articleDatabase = articleDatabase()
  private val articles = articleDatabase.articleDao()
  private val fetcher = mockk<FeedFetcher>()
  private val now = Instant.parse("2026-12-19T18:00:00Z")
  private val repository = repository(now)

  // a second repository over the same databases, for a test that moves the clock
  private fun repository(at: Instant) =
    FeedRepository(
      feedDatabase.feedDao(),
      articles,
      fetcher,
      RssFeedParser(Dispatchers.Default),
      Clock.fixed(at, ZoneOffset.UTC),
      Dispatchers.Unconfined
    )

  @AfterEach
  fun close() {
    feedDatabase.close()
    articleDatabase.close()
  }

  private fun success(body: String, url: String = "https://example.com/feed", etag: String? = null) =
    FetchResult.Success(
      body,
      url,
      etag,
      null
    )

  private fun channel(content: String, title: String = "T", link: String = "https://a.com/") =
    "<rss><channel><title>$title</title><link>$link</link>$content</channel></rss>"

  // a feed with one article for each date, titled with its date
  private fun rss(vararg dates: String) =
    channel(
      dates.joinToString("") { "<item><title>$it</title><link>https://example.com/${it.hashCode()}</link><pubDate>$it</pubDate></item>" },
      title = "Example",
      link = "https://example.com"
    )

  private suspend fun shown() = repository.articlesSince(Instant.parse("2026-12-18T00:00:00Z")).first()

  @Test
  fun `adding a feed saves its articles`() =
    runTest {
      coEvery { fetcher.fetch("https://example.com/feed") } returns success(rss("2026-12-19T10:00:00Z", "2026-12-10T10:00:00Z"))
      repository.add("example.com/feed", null) shouldBeEqualTo AddressResult.Saved("Example")
      shown().single().publishedAt shouldBeEqualTo Instant.parse("2026-12-19T10:00:00Z").toEpochMilli()
      repository.add("http://example.com/feed", null) shouldBeEqualTo AddressResult.Duplicate
    }

  @Test
  fun `adding a website finds its feed`() =
    runTest {
      val page = """<html><head><link rel="alternate" type="application/rss+xml" href="/feed"></head></html>"""
      coEvery { fetcher.fetch("https://example.com/") } returns success(page, "https://example.com/")
      coEvery { fetcher.fetch("https://example.com/feed") } returns success(rss())
      repository.add("example.com", null) shouldBeEqualTo AddressResult.Saved("Example")
      repository.allFeeds().single().url shouldBeEqualTo "https://example.com/feed"
    }

  @Test
  fun `looking for a feed saves nothing`() =
    runTest {
      coEvery { fetcher.fetch("https://example.com/feed") } returns success(rss("2026-12-19T10:00:00Z"))
      repository.find("example.com/feed") shouldBeEqualTo AddressResult.Found
      repository.allFeeds() shouldBeEqualTo emptyList()
      shown() shouldBeEqualTo emptyList()
      repository.add("example.com/feed", null)
      repository.find("example.com/feed") shouldBeEqualTo AddressResult.Duplicate
    }

  @Test
  fun `a website with several feeds offers them, and adds nothing`() =
    runTest {
      val links = listOf("a", "b").joinToString("") { "<link rel='alternate' type='application/rss+xml' title='$it' href='/$it'>" }
      coEvery { fetcher.fetch("https://example.com/") } returns success("<html><head>$links</head></html>", "https://example.com/")
      repository.add("example.com", null) shouldBeEqualTo
        AddressResult.Choose(listOf(SiteFeed("https://example.com/a", "a"), SiteFeed("https://example.com/b", "b")))
      repository.allFeeds() shouldBeEqualTo emptyList()
    }

  // a parser that gives up quickly, and a feed that its XML parser takes seconds to read
  private val quickParser = spyk(RssFeedParser(Dispatchers.Default, 100.milliseconds))
  private val quick = quick(now)
  private val deep = channel("<a>".repeat(70_000) + "</a>".repeat(70_000))

  private fun quick(at: Instant) =
    FeedRepository(feedDatabase.feedDao(), articles, fetcher, quickParser, Clock.fixed(at, ZoneOffset.UTC), Dispatchers.Unconfined)

  @Test
  fun `a feed too slow to read waits a day, whatever it serves next`() =
    runTest {
      quick.import(listOf(Feed(url = "https://a.com/f", title = "A")))
      val id = quick.allFeeds().single().id
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(deep)
      quick.refresh() shouldBeEqualTo false
      // something new, the way a hostile feed could change at every fetch
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(deep + " ")
      quick(now.plus(Duration.ofHours(23))).refresh() shouldBeEqualTo false
      articles.state(id)?.error shouldBeEqualTo FetchError.TOO_SLOW
      coVerify(exactly = 1) { fetcher.fetch(any(), any(), any()) }
      coVerify(exactly = 1) { quickParser.parse(any(), any(), any()) }

      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss("2026-12-19T10:00:00Z"))
      // the usual time limit, since a test parser this quick can time out on a small feed under load
      repository(now.plus(Duration.ofDays(1))).refresh() shouldBeEqualTo true
      articles.state(id)?.let { it.error to it.slowAt } shouldBeEqualTo (null to null)
    }

  @Test
  fun `a time in the future doesn't keep a slow feed waiting`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/f", title = "A")))
      val id = repository.allFeeds().single().id
      // as if the phone's clock was set back after the feed took too long
      articles.saveState(FetchState(id, error = FetchError.TOO_SLOW, slowAt = now.plus(Duration.ofDays(30)).toEpochMilli()))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss("2026-12-19T10:00:00Z"))
      repository.refresh() shouldBeEqualTo true
    }

  @Test
  fun `a feed too slow to read is not added`() =
    runTest {
      coEvery { fetcher.fetch(any()) } returns success(deep)
      quick.add("example.com/feed", null) shouldBeEqualTo AddressResult.Failed(FetchError.TOO_SLOW)
      quick.allFeeds() shouldBeEqualTo emptyList()
    }

  @Test
  fun `a page without a feed is not added`() =
    runTest {
      coEvery { fetcher.fetch(any()) } returns success("<html><p>Hi</p></html>")
      repository.add("example.com", null) shouldBeEqualTo AddressResult.Failed(FetchError.NOT_A_FEED)
      repository.add("nonsense", null) shouldBeEqualTo AddressResult.InvalidUrl
      repository.allFeeds() shouldBeEqualTo emptyList()
    }

  @Test
  fun `one failed feed does not stop the others`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/", title = "A"), Feed(url = "https://b.com/", title = "B"))) shouldBeEqualTo 2
      coEvery { fetcher.fetch("https://a.com/", any(), any()) } returns FetchResult.Failure(FetchError.SERVER)
      coEvery { fetcher.fetch("https://b.com/", any(), any()) } returns success(rss("2026-12-19T10:00:00Z"))
      repository.refresh() shouldBeEqualTo true
      shown().size shouldBeEqualTo 1
      repository.fetchStates.first().values.map { it.error } shouldBeEqualTo listOf(FetchError.SERVER, null)
    }

  @Test
  fun `a refresh reports when everything failed`() =
    runTest {
      repository.refresh() shouldBeEqualTo true
      repository.import(listOf(Feed(url = "https://a.com/", title = "A")))
      coEvery { fetcher.fetch(any(), any(), any()) } returns FetchResult.Failure(FetchError.OFFLINE)
      repository.refresh() shouldBeEqualTo false
      repository.refreshing.first() shouldBeEqualTo false
    }

  @Test
  fun `a page that is not a feed doesn't save its ETag`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/", title = "A")))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success("<html></html>", etag = "bad")
      repository.refresh() shouldBeEqualTo false
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss(), etag = "good")
      repository.refresh()
      repository.refresh()
      coVerify(exactly = 0) { fetcher.fetch(any(), "bad", any()) }
      coVerify(exactly = 1) { fetcher.fetch(any(), "good", any()) }
    }

  @Test
  fun `a future date counts as now, and stays put`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/", title = "A")))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss("2027-01-01T00:00:00Z"))
      repository.refresh()
      shown().single().publishedAt shouldBeEqualTo now.toEpochMilli()
    }

  @Test
  fun `removing a feed takes its articles, and undo brings back both`() =
    runTest {
      coEvery { fetcher.fetch(any()) } returns success(rss("2026-12-19T10:00:00Z"))
      repository.add("example.com/feed", null)
      repository.setRead(shown().map { it.id }, true)
      val before = shown()

      val removed = repository.remove(repository.allFeeds().single())!!
      shown() shouldBeEqualTo emptyList()

      repository.restore(removed)
      shown() shouldBeEqualTo before
      repository.allFeeds() shouldBeEqualTo listOf(removed.feed)
    }

  @Test
  fun `a refresh saves at most the feed's limit of articles`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/f", title = "A")))
      val items =
        (1..ArticleDao.MAX_PER_FEED + 200).joinToString("") {
          "<item><guid>$it</guid><title>$it</title><link>https://a.com/$it</link></item>"
        }
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss().replace("</channel>", "$items</channel>"))
      repository.refresh()
      articles.byFeed(repository.allFeeds().single().id).size shouldBeEqualTo ArticleDao.MAX_PER_FEED
    }

  @Test
  fun `a website page that ends the app isn't fetched again at the next refresh`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/f", title = "A", siteUrl = "https://a.com/")))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss())
      repository.refresh()
      // stands in for a page that runs the app out of memory while it's parsed
      coEvery { fetcher.fetch("https://a.com/") } throws OutOfMemoryError()
      runCatching { repository.refreshLogos() }.exceptionOrNull() shouldBeInstanceOf OutOfMemoryError::class
      // caught too, so a fetch that wrongly happens again fails this test by name
      runCatching { repository.refreshLogos() }
      coVerify(exactly = 1) { fetcher.fetch("https://a.com/") }
    }

  @Test
  fun `logos come from the website, then from the feed`() =
    runTest {
      repository.import(
        listOf(Feed(url = "https://a.com/f", title = "A", siteUrl = "https://a.com/"), Feed(url = "https://b.com/f", title = "B"))
      )
      val body = rss().replace("<link>", "<image><url>https://example.com/feed.png</url></image><link>")
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(body)
      repository.refresh()
      coEvery { fetcher.fetch("https://a.com/") } returns success("""<link rel="icon" href="/i.png">""", "https://a.com/")
      repository.refreshLogos()
      repository.refreshLogos()
      repository.fetchStates.first().values.map { it.logoUrl } shouldBeEqualTo listOf("https://a.com/i.png", "https://example.com/feed.png")
      coVerify(exactly = 1) { fetcher.fetch("https://a.com/") }
    }

  @Test
  fun `an article jsoup can't read is saved without its summary`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/f", title = "A"), Feed(url = "https://b.com/f", title = "B")))
      val items =
        "<item><title>Bad</title><link>https://a.com/1</link><description>unreadable</description></item>" +
          "<item><title>Good</title><link>https://a.com/2</link><description>Text</description></item>"
      coEvery { fetcher.fetch("https://a.com/f", any(), any()) } returns success(channel(items))
      coEvery { fetcher.fetch("https://b.com/f", any(), any()) } returns
        success(channel("<item><title>B</title><link>https://b.com/1</link></item>"))
      // stands in for the malformed markup that makes jsoup throw
      mockkStatic(Jsoup::class)
      try {
        every { Jsoup.parse(any<String>()) } answers { callOriginal() }
        every { Jsoup.parse(match<String> { "unreadable" in it }) } throws IllegalStateException()
        repository.refresh() shouldBeEqualTo true
      } finally {
        unmockkStatic(Jsoup::class)
      }
      shown().map { it.title to it.summary }.toSet() shouldBeEqualTo setOf("Bad" to null, "Good" to "Text", "B" to null)
    }

  @Test
  fun `one feed's unexpected error doesn't stop the others`() =
    runTest {
      repository.import(
        listOf(
          Feed(url = "https://a.com/f", title = "A", siteUrl = "https://a.com/"),
          Feed(url = "https://b.com/f", title = "B", siteUrl = "https://b.com/")
        )
      )
      coEvery { fetcher.fetch("https://a.com/f", any(), any()) } throws IllegalStateException()
      coEvery { fetcher.fetch("https://b.com/f", any(), any()) } returns
        success(channel("<item><title>B</title><link>https://b.com/1</link></item>"))
      repository.refresh() shouldBeEqualTo true
      shown().single().title shouldBeEqualTo "B"

      coEvery { fetcher.fetch("https://a.com/f", any(), any()) } returns
        success(channel("<item><title>A</title><link>https://a.com/1</link></item>"))
      repository.refresh()
      coEvery { fetcher.fetch("https://a.com/") } throws IllegalStateException()
      coEvery { fetcher.fetch("https://b.com/") } returns success("""<link rel="icon" href="/i.png">""", "https://b.com/")
      repository.refreshLogos()
      repository.fetchStates.first().values.mapNotNull { it.logoUrl } shouldBeEqualTo listOf("https://b.com/i.png")
    }

  @Test
  fun `a feed is added to its folder, and can move`() =
    runTest {
      coEvery { fetcher.fetch(any()) } returns success(rss())
      repository.add("example.com/feed", "News")
      val feed = repository.allFeeds().single()
      feed.folder shouldBeEqualTo "News"
      repository.setFolder(feed.id, null)
      repository.allFeeds().single() shouldBeEqualTo feed.copy(folder = null)
    }

  @Test
  fun `a new address keeps the name, folder and read marks, and forgets the old ETag`() =
    runTest {
      val kept = "2026-12-19T10:00:00Z"
      repository.import(listOf(Feed(url = "https://old.com/", title = "Mine", folder = "News")))
      coEvery { fetcher.fetch("https://old.com/", any(), any()) } returns success(rss(kept, "2026-12-19T11:00:00Z"), etag = "old")
      repository.refresh()
      repository.setRead(shown().map { it.id }, true)

      coEvery { fetcher.fetch("https://new.com/") } returns success(rss(kept, "2026-12-19T12:00:00Z"), "https://new.com/")
      repository.changeAddress(repository.allFeeds().single(), "new.com") shouldBeEqualTo AddressResult.Saved("Mine")

      val feed = repository.allFeeds().single()
      feed shouldBeEqualTo Feed(feed.id, "https://new.com/", "Mine", "https://example.com/", "News")
      shown().map { it.title to it.read } shouldBeEqualTo listOf("2026-12-19T12:00:00Z" to false, kept to true)
      articles.state(feed.id)?.etag shouldBeEqualTo null
    }

  @Test
  fun `a bad address changes nothing`() =
    runTest {
      repository.import(listOf(Feed(url = "https://a.com/", title = "A"), Feed(url = "https://b.com/", title = "B")))
      val before = repository.allFeeds()
      coEvery { fetcher.fetch(any()) } returns FetchResult.Failure(FetchError.NOT_FOUND)
      repository.changeAddress(before[0], "b.com") shouldBeEqualTo AddressResult.Duplicate
      repository.changeAddress(before[0], "c.com") shouldBeEqualTo AddressResult.Failed(FetchError.NOT_FOUND)
      // c.com's page links to a feed that's already there
      coEvery { fetcher.fetch("https://c.com/") } returns
        success("""<link rel="alternate" type="application/rss+xml" href="https://b.com/">""", "https://c.com/")
      coEvery { fetcher.fetch("https://b.com/") } returns success(rss(), "https://b.com/")
      repository.changeAddress(before[0], "c.com") shouldBeEqualTo AddressResult.Duplicate
      repository.allFeeds() shouldBeEqualTo before
    }

  @Test
  fun `a refresh that was fetching the old address doesn't save what it got`() =
    runTest {
      repository.import(listOf(Feed(url = "https://old.com/", title = "A")))
      coEvery { fetcher.fetch("https://new.com/") } returns success(rss("2026-12-19T12:00:00Z"), "https://new.com/", "new")
      coEvery { fetcher.fetch("https://old.com/", any(), any()) } coAnswers {
        repository.changeAddress(repository.allFeeds().single(), "new.com")
        success(rss("2026-12-19T10:00:00Z"), etag = "old")
      }
      repository.refresh()
      shown().single().title shouldBeEqualTo "2026-12-19T12:00:00Z"
      articles.state(repository.allFeeds().single().id)?.etag shouldBeEqualTo "new"
    }

  private val a = Feed(url = "https://a.com/f", title = "A", siteUrl = "https://site.com/")

  private fun item(title: String, guid: String) =
    "<item><guid>$guid</guid><title>$title</title><link>https://a.com/$title</link><pubDate>2026-12-19T10:00:00Z</pubDate></item>"

  private suspend fun state() = repository.fetchStates.first().values.first()

  @Test
  fun `a read article stays read and single when its shared guid is no longer shared`() =
    runTest {
      repository.import(listOf(a))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(channel(item("one", "G") + item("two", "G")))
      repository.refresh()
      repository.setRead(shown().map { it.id }, true)
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(channel(item("two", "G")))
      repeat(2) { repository.refresh() }
      shown().filter { it.title == "two" }.map { it.read } shouldBeEqualTo listOf(true)

      coEvery { fetcher.fetch("https://new.com/") } returns success(channel(item("two", "G")), "https://new.com/")
      repository.changeAddress(repository.allFeeds().single(), "new.com")
      shown().map { it.title to it.read } shouldBeEqualTo listOf("two" to true)
    }

  @Test
  fun `a logo search and a refresh do not undo each other`() =
    runTest {
      repository.import(listOf(a))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns success(rss(), etag = "1")
      coEvery { fetcher.fetch("https://site.com/") } returns success("""<link rel="icon" href="/i.png">""", "https://site.com/")
      repository.refresh()
      coEvery { fetcher.fetch(a.url, any(), any()) } coAnswers {
        repository.refreshLogos()
        success(rss(), etag = "2")
      }
      repository.refresh()
      state().run { logoUrl to etag } shouldBeEqualTo ("https://site.com/i.png" to "2")
    }

  @Test
  fun `a logo found for the old address does not bring back its ETag`() =
    runTest {
      repository.import(listOf(a))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns success(rss(), etag = "old")
      coEvery { fetcher.fetch("https://new.com/") } returns success(rss(), "https://new.com/")
      repository.refresh()
      coEvery { fetcher.fetch("https://site.com/") } coAnswers {
        repository.changeAddress(repository.allFeeds().single(), "new.com")
        success("""<link rel="icon" href="/i.png">""", "https://site.com/")
      }
      repository.refreshLogos()
      state().run { logoUrl to etag } shouldBeEqualTo (null to null)
    }

  @Test
  fun `a website that fails is tried again the next day, not in a month`() =
    runTest {
      repository.import(listOf(a))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns success(rss())
      coEvery { fetcher.fetch("https://site.com/") } returns FetchResult.Failure(FetchError.OFFLINE)
      repository.refresh()
      repeat(2) { repository.refreshLogos() }
      coVerify(exactly = 1) { fetcher.fetch("https://site.com/") }
      repository(now.plusSeconds(86_400)).refreshLogos()
      coVerify(exactly = 2) { fetcher.fetch("https://site.com/") }
    }

  @Test
  fun `a refresh that fails fetches no website, and one that works finds the logo`() =
    runTest {
      // findLogos also skips a feed whose last update failed, so this passes even without refreshWithLogos's check
      repository.import(listOf(a))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns FetchResult.Failure(FetchError.OFFLINE)
      coEvery { fetcher.fetch("https://site.com/") } returns success("""<link rel="icon" href="/i.png">""", "https://site.com/")
      repository.refreshWithLogos() shouldBeEqualTo false
      coVerify(exactly = 0) { fetcher.fetch("https://site.com/") }
      coEvery { fetcher.fetch(a.url, any(), any()) } returns success(rss())
      repository.refreshWithLogos() shouldBeEqualTo true
      state().logoUrl shouldBeEqualTo "https://site.com/i.png"
    }

  @Test
  fun `the image a feed names is better than a guessed favicon`() =
    runTest {
      repository.import(listOf(a, Feed(url = "https://b.com/f", title = "B", siteUrl = "https://site.com/")))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns success(channel("<image><url>https://a.com/real.png</url></image>"))
      coEvery { fetcher.fetch("https://b.com/f", any(), any()) } returns success(rss())
      coEvery { fetcher.fetch("https://site.com/") } returns success("<p>no icons", "https://site.com/")
      repository.refresh()
      repository.refreshLogos()
      repository.fetchStates.first().values.map { it.logo } shouldBeEqualTo listOf("https://a.com/real.png", "https://site.com/favicon.ico")
    }

  @Test
  fun `removing a feed twice gives nothing the second time`() =
    runTest {
      repository.import(listOf(a))
      val feed = repository.allFeeds().single()
      repository.remove(feed)?.feed shouldBeEqualTo feed
      repository.remove(feed) shouldBeEqualTo null
    }

  @Test
  fun `a refused address change leaves the error`() =
    runTest {
      repository.import(listOf(a, Feed(url = "https://b.com/f", title = "B")))
      coEvery { fetcher.fetch(a.url, any(), any()) } returns FetchResult.Failure(FetchError.NOT_FOUND)
      coEvery { fetcher.fetch("https://b.com/f", any(), any()) } returns success(rss(), "https://b.com/f")
      coEvery { fetcher.fetch("https://c.com/") } returns
        success("""<link rel="alternate" type="application/rss+xml" href="https://b.com/f">""", "https://c.com/")
      repository.refresh()
      repository.changeAddress(repository.allFeeds().first(), "c.com") shouldBeEqualTo AddressResult.Duplicate
      state().error shouldBeEqualTo FetchError.NOT_FOUND
    }

  @Test
  fun `an imported feed learns its name and website, but keeps a name it has`() =
    runTest {
      repository.import(listOf(Feed(url = a.url, title = a.url), Feed(url = "https://b.com/f", title = "Mine")))
      coEvery { fetcher.fetch(any(), any(), any()) } returns success(rss())
      repository.refresh()
      repository.allFeeds().map { it.title to it.siteUrl } shouldBeEqualTo
        listOf("Example" to "https://example.com/", "Mine" to "https://example.com/")
    }

  @Test
  fun `imported folders use the case of the ones already there`() =
    runTest {
      repository.import(listOf(a.copy(folder = "News")))
      repository.import(
        listOf("news", "Tech", "TECH").mapIndexed { i, folder ->
          Feed(url = "https://$i.com/", title = "$i", folder = folder)
        }
      )
      repository.allFeeds().map { it.folder }.distinct() shouldBeEqualTo listOf("News", "Tech")
    }

  private suspend fun serve(vararg items: String) {
    coEvery { fetcher.fetch(a.url, any(), any()) } returns success(channel(items.joinToString("")))
    repository.refresh()
  }

  private suspend fun readMarks() = shown().map { it.title to it.read }.toSet()

  @Test
  fun `a new issue with the same link and headline is unread`() =
    runTest {
      repository.import(listOf(a))
      serve(item("brief", "19"))
      repository.setRead(shown().map { it.id }, true)
      serve(item("brief", "20"))
      shown().map { it.guid to it.read }.toSet() shouldBeEqualTo setOf("19" to true, "20" to false)
    }

  @Test
  fun `an article does not take over the guid and read mark of another`() =
    runTest {
      repository.import(listOf(a))
      serve(item("one", "G"))
      repository.setRead(shown().map { it.id }, true)
      serve(item("two", "G"), item("one", "G"))
      readMarks() shouldBeEqualTo setOf("one" to true, "two" to false)
      serve(item("two", "G"))
      shown().size shouldBeEqualTo 2
      readMarks() shouldBeEqualTo setOf("one" to true, "two" to false)
      repeat(2) { serve(item("three", "G")) }
      shown().size shouldBeEqualTo 3
      readMarks() shouldBeEqualTo setOf("one" to true, "two" to false, "three" to false)
    }

  @Test
  fun `a nameless feed takes its name from its new address`() =
    runTest {
      repository.import(listOf(Feed(url = "https://old.com/", title = "https://old.com/")))
      coEvery { fetcher.fetch("https://new.com/") } returns success(rss(), "https://new.com/")
      repository.changeAddress(repository.allFeeds().single(), "new.com")
      repository.allFeeds().single().title shouldBeEqualTo "Example"
    }

  @Test
  fun `an import keeps thousands of folders apart`() =
    runTest {
      val feeds = (1..5000).map { Feed(url = "https://a.com/$it", title = "$it", folder = "Folder $it") }
      repository.import(feeds) shouldBeEqualTo 5000
      repository.allFeeds().mapNotNull { it.folder }.toSet().size shouldBeEqualTo 5000
    }

  @Test
  fun `an imported folder prefers the exact name`() =
    runTest {
      feedDatabase.feedDao().insert(listOf("News", "news").map { Feed(url = "https://$it.com/", title = it, folder = it) })
      repository.import(listOf(a.copy(folder = "News")))
      repository.allFeeds().first { it.title == "A" }.folder shouldBeEqualTo "News"
    }
}