package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.DefaultDispatcher
import com.banasiak.android.simplenews.common.MAX_URL_LENGTH
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.resolveHttpsUrl
import com.banasiak.android.simplenews.common.resolveWebUrl
import com.prof18.rssparser.RssParser
import com.prof18.rssparser.RssParserBuilder
import com.prof18.rssparser.model.RssItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jsoup.parser.Parser
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

data class ParsedFeed(
  val title: String,
  val siteUrl: String?,
  val imageUrl: String?,
  val articles: List<ParsedArticle>
)

data class ParsedArticle(
  val guid: String,
  val title: String,
  val summary: String?,
  val link: String,
  val imageUrl: String?,
  val published: Instant?
)

sealed interface ParseResult {
  data class Parsed(val feed: ParsedFeed) : ParseResult

  data object NotAFeed : ParseResult

  data object TooSlow : ParseResult
}

interface FeedParser {
  /**
   * Reads an RSS, Atom or RDF feed that was downloaded from [url], leaving out articles dated
   * before [since]. Returns [ParseResult.NotAFeed] if [xml] isn't a feed, and [ParseResult.TooSlow]
   * if reading it takes longer than the parser allows.
   */
  suspend fun parse(xml: String, url: String, since: Instant): ParseResult
}

/** The only class that uses RSS-Parser, so the library can be replaced here. */
@Singleton
class RssFeedParser internal constructor(private val dispatcher: CoroutineDispatcher, private val timeLimit: Duration) : FeedParser {
  @Inject constructor(@DefaultDispatcher dispatcher: CoroutineDispatcher) : this(dispatcher, TIME_LIMIT)

  // the text is already decoded, so the parser mustn't trust the encoding the XML declares
  private val parser: RssParser = RssParserBuilder(charset = Charsets.UTF_8).build()

  // a parsed feed takes several times the memory of its download
  private val permits = Semaphore(2)

  // not the caller's scope: RSS-Parser can't be stopped partway, so a parse past the time limit is
  // left here to finish
  private val parses = CoroutineScope(SupervisorJob() + dispatcher)

  // the permit goes back at the time limit, so a parse left running doesn't hold up the next feed
  override suspend fun parse(xml: String, url: String, since: Instant): ParseResult =
    permits.withPermit {
      val job = parses.async { read(xml, url, since) }
      // the wait is split into slices, so time the app spends frozen doesn't count against the feed.
      // Android freezes an app soon after the user leaves it, and every clock keeps running. One
      // long timeout would expire during a freeze, and an ordinary feed would wait a day. A slice
      // that expires during one ends when the app wakes, and the next starts counting from then, so
      // a freeze costs one slice at most.
      // On the dispatcher, so the limit counts real time even where the caller's clock is virtual
      withContext(dispatcher) {
        (1..SLICES).firstNotNullOfOrNull { withTimeoutOrNull(timeLimit / SLICES) { job.await() } }
      } ?: ParseResult.TooSlow
    }

  private suspend fun read(xml: String, url: String, since: Instant): ParseResult {
    val channel =
      attempt(onFailure = { Timber.d("Not a feed: ${it.javaClass.simpleName}") }) { parser.parse(xml) }
        ?: return ParseResult.NotAFeed
    val siteUrl = resolveHttpsUrl(url, channel.link)
    return ParseResult.Parsed(
      ParsedFeed(
        title = plainTitle(channel.title),
        siteUrl = siteUrl,
        imageUrl = resolveHttpsUrl(url, channel.image?.url),
        articles = channel.items.toArticles(siteUrl ?: url, since)
      )
    )
  }

  // some feeds give different articles the same guid, so those are told apart by their links, or by
  // their headlines when the link is only the site's home page
  private fun List<RssItem>.toArticles(base: String, since: Instant): List<ParsedArticle> {
    // counted before old articles are left out, or an article's guid would change as the others age
    val shared =
      groupBy { it.guid?.trim() }
        .filterValues { same -> same.size > 1 && same.mapNotNullTo(mutableSetOf()) { it.identity(base) }.size > 1 }
        .keys
    return mapNotNull { it.toArticle(base, since, sharedGuid = it.guid?.trim() in shared) }.distinctBy { it.guid }
  }

  private fun RssItem.identity(base: String): String? =
    webLink(base)?.let { if (it.encodedPath == "/") "$it ${headline()}" else it.toString() }

  private fun RssItem.summary(): String? = plainSummary(description) ?: plainSummary(content)

  private fun RssItem.headline(): String = plainTitle(title).ifEmpty { summary().orEmpty() }

  // some feeds put the article's address only in its guid
  private fun RssItem.webLink(base: String) = resolveWebUrl(base, link) ?: resolveWebUrl(null, guid)

  private fun RssItem.toArticle(base: String, since: Instant, sharedGuid: Boolean): ParsedArticle? {
    val published = parseFeedDate(pubDate)
    if (published != null && published < since) return null
    val webLink = webLink(base) ?: return null
    val summary = summary()
    val headline = headline().ifEmpty { return null }
    return ParsedArticle(
      guid = guid?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_URL_LENGTH && !sharedGuid } ?: identity(base) ?: return null,
      title = headline,
      summary = summary?.takeIf { it != headline },
      link = webLink.toString(),
      imageUrl = resolveHttpsUrl(base, imageAddress()?.let { Parser.unescapeEntities(it, true) }),
      published = published
    )
  }

  private fun RssItem.imageAddress(): String? =
    image?.ifBlank { null }
      ?: youtubeItemData?.thumbnailUrl
      ?: rawMediaContents.firstOrNull { it.type == null && it.medium == null && IMAGE_FILE.containsMatchIn(it.url.orEmpty()) }?.url

  private companion object {
    val TIME_LIMIT = 10.seconds
    const val SLICES = 100
    val IMAGE_FILE = Regex("\\.(jpe?g|png|webp|gif)(\\?|$)", RegexOption.IGNORE_CASE)
  }
}