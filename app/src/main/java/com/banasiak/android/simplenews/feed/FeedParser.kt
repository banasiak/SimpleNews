package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.MAX_URL_LENGTH
import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.resolveWebUrl
import com.banasiak.android.simplenews.common.upgraded
import com.prof18.rssparser.RssParser
import com.prof18.rssparser.RssParserBuilder
import com.prof18.rssparser.model.RssItem
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jsoup.parser.Parser
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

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

interface FeedParser {
  /**
   * Reads an RSS, Atom or RDF feed that was downloaded from [url], leaving out articles dated
   * before [since]. Returns null if [xml] isn't a feed.
   */
  suspend fun parse(xml: String, url: String, since: Instant): ParsedFeed?
}

/** The only class that uses RSS-Parser, so the library can be replaced here. */
@Singleton
class RssFeedParser @Inject constructor() : FeedParser {
  // the text is already decoded, so the parser mustn't trust the encoding the XML declares
  private val parser: RssParser = RssParserBuilder(charset = Charsets.UTF_8).build()

  // a parsed feed takes several times the memory of its download
  private val permits = Semaphore(2)

  override suspend fun parse(xml: String, url: String, since: Instant): ParsedFeed? =
    permits.withPermit {
      val channel =
        attempt(onFailure = { Timber.d("Not a feed: ${it.javaClass.simpleName}") }) { parser.parse(xml) }
          ?: return@withPermit null
      val siteUrl = resolveWebUrl(url, channel.link)?.upgraded()?.toString()
      ParsedFeed(
        title = plainTitle(channel.title),
        siteUrl = siteUrl,
        imageUrl = resolveWebUrl(url, channel.image?.url)?.upgraded()?.toString(),
        articles = channel.items.toArticles(siteUrl ?: url, since)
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
      imageUrl = resolveWebUrl(base, imageAddress()?.let { Parser.unescapeEntities(it, true) })?.upgraded()?.toString(),
      published = published
    )
  }

  private fun RssItem.imageAddress(): String? =
    image?.ifBlank { null }
      ?: youtubeItemData?.thumbnailUrl
      ?: rawMediaContents.firstOrNull { it.type == null && it.medium == null && IMAGE_FILE.containsMatchIn(it.url.orEmpty()) }?.url

  private companion object {
    val IMAGE_FILE = Regex("\\.(jpe?g|png|webp|gif)(\\?|$)", RegexOption.IGNORE_CASE)
  }
}