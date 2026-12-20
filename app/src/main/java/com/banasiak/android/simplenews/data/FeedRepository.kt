package com.banasiak.android.simplenews.data

import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.httpsUrlOrNull
import com.banasiak.android.simplenews.common.startOfYesterday
import com.banasiak.android.simplenews.feed.FeedFetcher
import com.banasiak.android.simplenews.feed.FeedParser
import com.banasiak.android.simplenews.feed.FetchResult
import com.banasiak.android.simplenews.feed.ParsedFeed
import com.banasiak.android.simplenews.feed.parseSitePage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

sealed class AddResult {
  data class Added(val title: String) : AddResult()

  data object Duplicate : AddResult()

  data object InvalidUrl : AddResult()

  data class Failed(val error: FetchError) : AddResult()
}

/** A feed the user removed, with everything needed to put it back. */
data class RemovedFeed(val feed: Feed, val state: FetchState?, val articles: List<Article>)

/** The subscriptions and their articles: refreshing, adding, removing and marking as read. */
@Singleton
class FeedRepository @Inject constructor(
  private val feedDao: FeedDao,
  private val articleDao: ArticleDao,
  private val fetcher: FeedFetcher,
  private val parser: FeedParser,
  private val clock: Clock,
  @param:DefaultDispatcher private val dispatcher: CoroutineDispatcher
) {
  val feeds: Flow<List<Feed>> = feedDao.observeAll()
  val fetchStates: Flow<Map<Long, FetchState>> = articleDao.observeStates().map { states -> states.associateBy { it.feedId } }

  private val running = MutableStateFlow(0)
  val refreshing: Flow<Boolean> = running.map { it > 0 }.distinctUntilChanged()

  private val refreshLock = Mutex()
  private val logoLock = Mutex()

  fun articlesSince(since: Instant): Flow<List<Article>> = articleDao.observeSince(since.toEpochMilli())

  /**
   * Fetches every feed and deletes what's too old to show. A feed that fails keeps its articles,
   * and its error goes in [fetchStates]. Returns false if there are feeds and all of them failed.
   */
  suspend fun refresh(): Boolean {
    running.update { it + 1 }
    try {
      return withContext(dispatcher) { refreshLock.withLock { refreshAll() } }
    } finally {
      running.update { it - 1 }
    }
  }

  private suspend fun refreshAll(): Boolean {
    val since = clock.startOfYesterday()
    val feeds = feedDao.all()
    val succeeded = feeds.mapConcurrently { refresh(it, since) }
    articleDao.deleteBefore(since.toEpochMilli())
    deleteOrphans()
    return feeds.isEmpty() || succeeded.any { it }
  }

  private suspend fun refresh(feed: Feed, since: Instant): Boolean {
    val state = articleDao.state(feed.id) ?: FetchState(feed.id)
    val error =
      when (val result = fetcher.fetch(feed.url, state.etag, state.lastModified)) {
        is FetchResult.Failure -> {
          result.error
        }
        FetchResult.NotModified -> {
          null
        }
        is FetchResult.Success -> {
          val parsed = parser.parse(result.text, result.url, since)
          if (parsed != null) {
            save(feed, latestState(feed), result, parsed, since)
            fillIn(feed, parsed)
            return true
          }
          FetchError.NOT_A_FEED
        }
      }
    if (error != state.error) articleDao.saveState(latestState(feed).copy(error = error))
    return error == null
  }

  // read again after a fetch, because a logo may have been saved during it
  private suspend fun latestState(feed: Feed) = articleDao.state(feed.id) ?: FetchState(feed.id)

  // an imported feed can come without a name or a website
  private suspend fun fillIn(feed: Feed, parsed: ParsedFeed) {
    val title = if (feed.title == feed.url) parsed.title.ifEmpty { feed.title } else feed.title
    val siteUrl = feed.siteUrl ?: parsed.siteUrl
    if (title != feed.title || siteUrl != feed.siteUrl) feedDao.setDetails(feed.id, title, siteUrl)
  }

  private suspend fun save(feed: Feed, state: FetchState, result: FetchResult.Success, parsed: ParsedFeed, since: Instant) {
    val now = clock.instant()
    val articles =
      parsed.articles.map { article ->
        val published = article.published?.takeIf { it <= now }
        Article(
          feedId = feed.id,
          guid = article.guid,
          title = article.title,
          summary = article.summary,
          link = article.link,
          imageUrl = article.imageUrl,
          publishedAt = (published ?: now).toEpochMilli(),
          dateGuessed = published == null
        )
      }
    articleDao.merge(feed.id, articles, since.toEpochMilli())
    // saved after the articles: if it went first and the app died in between, the server would
    // answer "not modified" and the articles would never arrive
    articleDao.saveState(
      state.copy(
        etag = result.etag,
        lastModified = result.lastModified,
        error = null,
        feedImageUrl = parsed.imageUrl
      )
    )
  }

  /** Looks for the logo of each feed that hasn't been checked lately, on the feed's website. */
  suspend fun refreshLogos() = withContext(dispatcher) { logoLock.withLock { findLogos() } }

  private suspend fun findLogos() {
    val now = clock.instant()
    feedDao.all().mapConcurrently { feed ->
      val state = articleDao.state(feed.id) ?: return@mapConcurrently
      val age = state.logoCheckedAt?.let { Duration.between(Instant.ofEpochMilli(it), now) }
      if (state.error != null || (age != null && age < LOGO_LIFETIME)) return@mapConcurrently
      val page = feed.siteUrl?.let { fetcher.fetch(it) as? FetchResult.Success }?.let { parseSitePage(it.text, it.url) }
      val failed = page == null && feed.siteUrl != null
      // read again, because a refresh may have saved the state during the fetch
      val latest = articleDao.state(feed.id) ?: return@mapConcurrently
      val logo = if (page == null) latest.logoUrl ?: latest.feedImageUrl else page.logoUrl ?: latest.feedImageUrl ?: page.faviconUrl
      val checkedAt = if (failed) now.minus(LOGO_LIFETIME).plus(LOGO_RETRY) else now
      articleDao.saveState(latest.copy(logoUrl = logo, logoCheckedAt = checkedAt.toEpochMilli()))
    }
  }

  /** Subscribes to the feed at [address], or to the first feed that the web page there links to. */
  suspend fun add(address: String): AddResult = withContext(dispatcher) { findAndSubscribe(address) }

  private suspend fun findAndSubscribe(address: String): AddResult {
    val url = httpsUrlOrNull(address) ?: return AddResult.InvalidUrl
    if (feedDao.byUrl(url) != null) return AddResult.Duplicate
    val since = clock.startOfYesterday()
    val first =
      when (val result = fetcher.fetch(url)) {
        is FetchResult.Success -> result
        is FetchResult.Failure -> return AddResult.Failed(result.error)
        FetchResult.NotModified -> return AddResult.Failed(FetchError.SERVER)
      }
    parser.parse(first.text, first.url, since)?.let { return subscribe(url, first, it, since) }

    val linked = parseSitePage(first.text, first.url).feedUrls.firstOrNull() ?: return AddResult.Failed(FetchError.NOT_A_FEED)
    return when (val result = fetcher.fetch(linked)) {
      is FetchResult.Success -> {
        parser.parse(result.text, result.url, since)?.let { subscribe(linked, result, it, since) }
          ?: AddResult.Failed(FetchError.NOT_A_FEED)
      }
      is FetchResult.Failure -> {
        AddResult.Failed(result.error)
      }
      FetchResult.NotModified -> {
        AddResult.Failed(FetchError.SERVER)
      }
    }
  }

  private suspend fun subscribe(url: String, result: FetchResult.Success, parsed: ParsedFeed, since: Instant): AddResult {
    val feed = Feed(url = url, title = parsed.title.ifEmpty { url }, siteUrl = parsed.siteUrl)
    val id = feedDao.insert(listOf(feed)).single()
    if (id == -1L) return AddResult.Duplicate
    save(feed.copy(id = id), FetchState(id), result, parsed, since)
    return AddResult.Added(feed.title)
  }

  /**
   * Subscribes to [feeds] without fetching them, using an existing folder whose name differs only in
   * case. Returns how many were new.
   */
  suspend fun import(feeds: List<Feed>): Int {
    val folders = feedDao.all().mapNotNullTo(mutableSetOf()) { it.folder }
    val matched =
      feeds.map { feed ->
        val folder =
          feed.folder?.takeIf { it !in folders }?.let { name -> folders.find { it.equals(name, ignoreCase = true) } } ?: feed.folder
        folder?.let { folders += it }
        feed.copy(folder = folder)
      }
    return feedDao.insert(matched).count { it != -1L }
  }

  suspend fun allFeeds(): List<Feed> = feedDao.all()

  /** Returns null if the feed was already gone. */
  suspend fun remove(feed: Feed): RemovedFeed? {
    val removed = RemovedFeed(feed, articleDao.state(feed.id), articleDao.byFeed(feed.id))
    if (feedDao.delete(feed.id) == 0) return null
    articleDao.deleteFeed(feed.id)
    return removed
  }

  suspend fun restore(removed: RemovedFeed) {
    if (feedDao.insert(listOf(removed.feed)).single() == -1L) return
    articleDao.save(removed.articles)
    removed.state?.let { articleDao.saveState(it) }
  }

  suspend fun setRead(ids: List<ArticleId>, read: Boolean) = articleDao.setRead(ids, read)

  // a feed removed during a refresh can have its articles saved after they were deleted
  private suspend fun deleteOrphans() {
    // read first, so a feed added in between isn't taken for an orphan
    val stored = articleDao.feedIds()
    val subscribed = feedDao.all().mapTo(mutableSetOf()) { it.id }
    stored.filter { it !in subscribed }.forEach { articleDao.deleteFeed(it) }
  }

  private suspend fun <T, R> List<T>.mapConcurrently(transform: suspend (T) -> R): List<R> {
    val permits = Semaphore(MAX_CONCURRENT)
    return coroutineScope { map { async { permits.withPermit { transform(it) } } }.awaitAll() }
  }

  private companion object {
    const val MAX_CONCURRENT = 6
    val LOGO_LIFETIME: Duration = Duration.ofDays(30)
    val LOGO_RETRY: Duration = Duration.ofDays(1)
  }
}