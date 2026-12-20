package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.resolveWebUrl
import com.banasiak.android.simplenews.common.upgraded
import org.jsoup.Jsoup

private const val TOUCH_ICON_SIZE = 180
private const val MAX_FEEDS = 50

/** A feed that a web page links to. [title] can be empty. */
data class SiteFeed(val url: String, val title: String)

/** What a web page gives for its site's feeds and logo. */
data class SitePage(val feeds: List<SiteFeed>, val logoUrl: String?, val faviconUrl: String?)

/**
 * Reads [html], which was downloaded from [url]. Feeds of reader comments are left out, unless there
 * are no others. The favicon is where the site would keep one, whether or not it does.
 */
fun parseSitePage(html: String, url: String): SitePage {
  val document = Jsoup.parse(html, url)

  fun address(link: String) = resolveWebUrl(document.baseUri(), link)?.upgraded()?.toString()
  val links = document.select("link[href][rel]").map { Triple(it.attr("rel").lowercase().split(' '), it, address(it.attr("href"))) }
  val feeds =
    links
      .filter { (rel, link) ->
        "alternate" in rel && link.attr("type").lowercase().let { it == "application/rss+xml" || it == "application/atom+xml" }
      }.mapNotNull { (_, link, href) -> href?.let { SiteFeed(it, plainTitle(link.attr("title"))) } }
      .distinctBy { it.url }
  val icons =
    links.filter { (rel, link, href) ->
      // Coil needs another library to draw SVG
      ("icon" in rel || "apple-touch-icon" in rel || "apple-touch-icon-precomposed" in rel) &&
        href != null && "svg" !in link.attr("type") && !href.substringBefore('?').endsWith(".svg")
    }
  val logo =
    icons.maxByOrNull { (rel, link) ->
      link.attr("sizes").substringBefore('x').toIntOrNull() ?: if ("icon" in rel) 0 else TOUCH_ICON_SIZE
    }
  return SitePage(
    feeds = feeds.filterNot { it.isComments() }.ifEmpty { feeds }.take(MAX_FEEDS),
    logoUrl = logo?.third,
    faviconUrl = address("/favicon.ico")
  )
}

// WordPress links to a feed of every site's comments
private fun SiteFeed.isComments() = title.contains("comments", ignoreCase = true) || "/comments/" in url