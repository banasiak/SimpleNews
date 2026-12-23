package com.banasiak.android.simplenews.data

import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.httpsUrlOrNull
import com.banasiak.android.simplenews.common.startOfYesterday
import com.banasiak.android.simplenews.feed.FeedFetcher
import com.banasiak.android.simplenews.feed.FeedParser
import com.banasiak.android.simplenews.feed.FetchResult
import com.banasiak.android.simplenews.feed.ParseResult
import com.banasiak.android.simplenews.feed.ParsedFeed
import com.banasiak.android.simplenews.feed.SiteFeed
import com.banasiak.android.simplenews.feed.siteFeeds
import com.banasiak.android.simplenews.feed.siteLogo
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
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/** What came of checking an address that the user typed, for a new feed or an existing one. */
sealed class AddressResult {
  data class Saved(val title: String) : AddressResult()

  /** There's a feed to add, and nothing was saved. */
  data object Found : AddressResult()

  data object Duplicate : AddressResult()

  data object InvalidUrl : AddressResult()

  /** The address is a web page that links to these feeds, so the user has to choose one. */
  data class Choose(val feeds: List<SiteFeed>) : AddressResult()

  data class Failed(val error: FetchError) : AddressResult()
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
  private val saveLock = Mutex()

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
    val succeeded = feeds.mapConcurrently(failed = false) { refresh(it, since) }
    articleDao.deleteBefore(since.toEpochMilli())
    deleteOrphans()
    return feeds.isEmpty() || succeeded.any { it }
  }

  private suspend fun refresh(feed: Feed, since: Instant): Boolean {
    val state = latestState(feed)
    // a parse past its time limit keeps running, so the feed waits whatever it serves next, or a
    // feed that changes at every fetch would start another one each time
    if (state.slowWait(clock.instant())) return false
    var slowAt = state.slowAt
    val error =
      when (val result = fetcher.fetch(feed.url, state.etag, state.lastModified)) {
        is FetchResult.Failure -> {
          result.error
        }
        FetchResult.NotModified -> {
          null
        }
        is FetchResult.Success -> {
          when (val parsed = parser.parse(result.text, result.url, since)) {
            is ParseResult.Parsed -> {
              ifCurrent(feed) {
                save(feed, latestState(feed), result, parsed.feed, since)
                fillIn(feed, parsed.feed)
              }
              return true
            }
            ParseResult.NotAFeed -> {
              FetchError.NOT_A_FEED
            }
            ParseResult.TooSlow -> {
              slowAt = clock.millis()
              FetchError.TOO_SLOW
            }
          }
        }
      }
    if (error != state.error || slowAt != state.slowAt) {
      ifCurrent(feed) { articleDao.saveState(latestState(feed).copy(error = error, slowAt = slowAt)) }
    }
    return error == null
  }

  // the feed's current FetchState. It's read again after a fetch, rather than reusing the one read
  // before it, because a logo may have been saved during the fetch
  private suspend fun latestState(feed: Feed) = articleDao.state(feed.id) ?: FetchState(feed.id)

  // an imported feed can come without a name or a website
  private suspend fun fillIn(feed: Feed, parsed: ParsedFeed) {
    val title = if (feed.isNameless) feedTitle(parsed.title, feed.title) else feed.title
    val siteUrl = feed.siteUrl ?: parsed.siteUrl
    if (title != feed.title || siteUrl != feed.siteUrl) feedDao.setDetails(feed.id, title, siteUrl)
  }

  // the user can change a feed's address during its fetch, and what the old one served, its ETag
  // included, must not be saved for the new one
  private suspend fun ifCurrent(feed: Feed, save: suspend () -> Unit) =
    saveLock.withLock { if (feedDao.byId(feed.id)?.url == feed.url) save() }

  private suspend fun save(feed: Feed, state: FetchState, result: FetchResult.Success, parsed: ParsedFeed, since: Instant): Set<String> {
    val now = clock.instant()
    val articles =
      parsed.articles.take(ArticleDao.MAX_PER_FEED).map { article ->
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
    val served = articleDao.merge(feed.id, articles, since.toEpochMilli())
    // saved after the articles: if it went first and the app died in between, the server would
    // answer "not modified" and the articles would never arrive
    articleDao.saveState(
      state.copy(
        etag = result.etag,
        lastModified = result.lastModified,
        error = null,
        slowAt = null,
        feedImageUrl = parsed.imageUrl
      )
    )
    return served
  }

  /**
   * Runs [refresh], then [refreshLogos] if the refresh worked. Returns what the refresh returned, so
   * each caller decides what a failure means.
   */
  suspend fun refreshWithLogos(): Boolean = refresh().also { if (it) refreshLogos() }

  /** Looks for the logo of each feed that hasn't been checked lately, on the feed's website. */
  suspend fun refreshLogos() = withContext(dispatcher) { logoLock.withLock { findLogos() } }

  private suspend fun findLogos() {
    val now = clock.instant()
    feedDao.all().mapConcurrently(failed = Unit) { feed ->
      val state = articleDao.state(feed.id) ?: return@mapConcurrently
      val age = state.logoCheckedAt?.let { Duration.between(Instant.ofEpochMilli(it), now) }
      if (state.error != null || (age != null && age < LOGO_LIFETIME)) return@mapConcurrently
      val retryAt = now.minus(LOGO_LIFETIME).plus(LOGO_RETRY)
      // saved as a failure first, so a page that ends the app is tried again after LOGO_RETRY, not at every refresh
      if (feed.siteUrl != null) ifCurrent(feed) { articleDao.saveState(latestState(feed).copy(logoCheckedAt = retryAt.toEpochMilli())) }
      val page = feed.siteUrl?.let { fetcher.fetch(it) as? FetchResult.Success }?.let { siteLogo(it.text, it.url) }
      val failed = page == null && feed.siteUrl != null
      ifCurrent(feed) {
        // read again, because a refresh may have saved the state during the fetch
        val latest = latestState(feed)
        val logo = if (page == null) latest.logoUrl ?: latest.feedImageUrl else page.logoUrl ?: latest.feedImageUrl ?: page.faviconUrl
        val checkedAt = if (failed) retryAt else now
        articleDao.saveState(latest.copy(logoUrl = logo, logoCheckedAt = checkedAt.toEpochMilli()))
      }
    }
  }

  /** Returns what [add] would find at [address], without saving anything. */
  suspend fun find(address: String): AddressResult =
    withContext(dispatcher) {
      check(address, feedId = null) { found, _ ->
        if (feedDao.byUrl(found.url) == null) AddressResult.Found else AddressResult.Duplicate
      }
    }

  /**
   * Subscribes to the feed at [address], or to the feed that the web page there links to, and puts it
   * in [folder]. Adds nothing if the page links to several.
   */
  suspend fun add(address: String, folder: String?): AddressResult =
    withContext(dispatcher) {
      check(address, feedId = null) { found, since ->
        val feed = Feed(url = found.url, title = feedTitle(found.parsed.title, found.url), siteUrl = found.parsed.siteUrl, folder = folder)
        val id = feedDao.insert(listOf(feed)).single()
        if (id == -1L) return@check AddressResult.Duplicate
        save(feed.copy(id = id), FetchState(id), found.result, found.parsed, since)
        AddressResult.Saved(feed.title)
      }
    }

  /**
   * Points [feed] at [address], or at the feed that the web page there links to. It keeps its
   * name, its folder and the read marks of the articles that the new address also serves. Nothing
   * changes unless there's a feed at the new address.
   */
  suspend fun changeAddress(feed: Feed, address: String): AddressResult =
    withContext(dispatcher) {
      check(address, feed.id) { found, since ->
        saveLock.withLock {
          val before = articleDao.state(feed.id)
          // without the old ETag, and saved before the address: the new one might answer it with "not modified"
          val state = FetchState(feed.id, logoUrl = before?.logoUrl, feedImageUrl = before?.feedImageUrl)
          articleDao.saveState(state)
          val siteUrl = found.parsed.siteUrl ?: feed.siteUrl
          if (feedDao.setAddress(feed.id, found.url, siteUrl) == 0) {
            before?.let { articleDao.saveState(it) }
            return@check AddressResult.Duplicate
          }
          // a feed that never loaded has only its old address for a name
          if (feed.isNameless) feedDao.setDetails(feed.id, feedTitle(found.parsed.title, found.url), siteUrl)
          val served = save(feed, state, found.result, found.parsed, since)
          articleDao.byFeed(feed.id).filter { it.guid !in served }.forEach { articleDao.delete(feed.id, it.guid) }
        }
        AddressResult.Saved(feed.title)
      }
    }

  /** Runs [save] with the feed found at [address], unless a feed other than [feedId] has that address. */
  private suspend fun check(address: String, feedId: Long?, save: suspend (Found, Instant) -> AddressResult): AddressResult {
    val url = httpsUrlOrNull(address) ?: return AddressResult.InvalidUrl
    if (feedDao.byUrl(url).let { it != null && it.id != feedId }) return AddressResult.Duplicate
    val since = clock.startOfYesterday()
    val first = fetcher.fetch(url).successOr { return it }
    when (val parsed = parser.parse(first.text, first.url, since)) {
      is ParseResult.Parsed -> return save(Found(url, first, parsed.feed), since)
      ParseResult.TooSlow -> return AddressResult.Failed(FetchError.TOO_SLOW)
      ParseResult.NotAFeed -> Unit
    }

    val feeds = siteFeeds(first.text, first.url)
    if (feeds.size > 1) return AddressResult.Choose(feeds)
    val linked = feeds.firstOrNull()?.url ?: return AddressResult.Failed(FetchError.NOT_A_FEED)
    val result = fetcher.fetch(linked).successOr { return it }
    return when (val parsed = parser.parse(result.text, result.url, since)) {
      is ParseResult.Parsed -> save(Found(linked, result, parsed.feed), since)
      ParseResult.TooSlow -> AddressResult.Failed(FetchError.TOO_SLOW)
      ParseResult.NotAFeed -> AddressResult.Failed(FetchError.NOT_A_FEED)
    }
  }

  // a fetch without an ETag shouldn't be answered with "not modified", so that counts as a server error
  private inline fun FetchResult.successOr(fail: (AddressResult) -> Nothing): FetchResult.Success =
    when (this) {
      is FetchResult.Success -> this
      is FetchResult.Failure -> fail(AddressResult.Failed(error))
      FetchResult.NotModified -> fail(AddressResult.Failed(FetchError.SERVER))
    }

  /** Moves the feed to [folder], or out of its folder when that's null. */
  suspend fun setFolder(feedId: Long, folder: String?) = feedDao.setFolder(feedId, folder)

  /**
   * Subscribes to [feeds] without fetching them, using an existing folder whose name differs only in
   * case. Returns how many were new.
   */
  suspend fun import(feeds: List<Feed>): Int =
    withContext(dispatcher) {
      val folders = feedDao.all().mapNotNullTo(mutableSetOf()) { it.folder }
      val matched =
        feeds.map { feed ->
          val folder = matchFolder(feed.folder, folders)
          folder?.let { folders += it }
          feed.copy(folder = folder)
        }
      feedDao.insert(matched).count { it != -1L }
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

  // one feed's unexpected error gives [failed] for that feed alone. Without the catch, it would
  // cancel the others, and the same feed would do it again at every refresh
  private suspend fun <T, R> List<T>.mapConcurrently(failed: R, transform: suspend (T) -> R): List<R> {
    val permits = Semaphore(MAX_CONCURRENT)
    return coroutineScope {
      map { async { permits.withPermit { attempt(onFailure = { Timber.w(it, "A feed failed") }) { transform(it) } ?: failed } } }.awaitAll()
    }
  }

  // true for a day after the feed took too long to read. A time in the future, after the clock was
  // set back, doesn't count, or the wait could last until the clock caught up
  private fun FetchState.slowWait(now: Instant): Boolean {
    val at = slowAt?.let(Instant::ofEpochMilli) ?: return false
    return at <= now && Duration.between(at, now) < SLOW_RETRY
  }

  private class Found(val url: String, val result: FetchResult.Success, val parsed: ParsedFeed)

  private companion object {
    const val MAX_CONCURRENT = 6
    val LOGO_LIFETIME: Duration = Duration.ofDays(30)
    val LOGO_RETRY: Duration = Duration.ofDays(1)
    val SLOW_RETRY: Duration = Duration.ofDays(1)
  }
}