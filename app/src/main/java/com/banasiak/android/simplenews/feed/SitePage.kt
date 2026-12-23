package com.banasiak.android.simplenews.feed

import com.banasiak.android.simplenews.common.attempt
import com.banasiak.android.simplenews.common.resolveHttpsUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import org.jsoup.parser.StreamParser

private const val TOUCH_ICON_SIZE = 180
private const val MAX_FEEDS = 50
private const val MAX_HEAD_LINKS = 500
private const val MAX_HEAD_CHARS = 1_000_000

// sites whose own pages put the feed link in the body. Only a site's own markup is trusted to be
// read whole, because jsoup can take hundreds of times a page's size in memory for nested tags
private val WHOLE_PAGE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com")

/** A feed that a web page links to. [title] can be empty. */
data class SiteFeed(val url: String, val title: String)

/** A web page's logo, if its head names one, and the favicon where the site would keep one. */
data class SiteLogo(val logoUrl: String?, val faviconUrl: String?)

/** A `<link>` tag's attributes, with its address resolved and upgraded to https. */
internal class PageLink(element: Element, base: String) {
  val rel = element.attr("rel").lowercase().split(' ')
  val type = element.attr("type").lowercase()
  val title = element.attr("title")
  val sizes = element.attr("sizes")
  val href = resolveHttpsUrl(base, element.attr("href"))
}

/** The `<link>` tags of a page, and the address they resolve against. */
internal class PageLinks(val links: List<PageLink>, val base: String)

/**
 * Returns the feeds that [html], downloaded from [url], links to in its head, or anywhere in the
 * page on one of [WHOLE_PAGE_HOSTS]. Feeds of reader comments are left out, unless there are no
 * others.
 */
fun siteFeeds(html: String, url: String): List<SiteFeed> {
  val page = pageLinks(url) { if (url.toHttpUrlOrNull()?.host in WHOLE_PAGE_HOSTS) wholePageLinks(html, url) else headLinks(html, url) }
  val feeds =
    page.links
      .filter { "alternate" in it.rel && (it.type == "application/rss+xml" || it.type == "application/atom+xml") }
      .mapNotNull { link -> link.href?.let { SiteFeed(it, plainTitle(link.title)) } }
      .distinctBy { it.url }
  return feeds.filterNot { it.isComments() }.ifEmpty { feeds }.take(MAX_FEEDS)
}

/** Returns the largest icon that the head of [html], downloaded from [url], links to. */
fun siteLogo(html: String, url: String): SiteLogo {
  val page = pageLinks(url) { headLinks(html, url) }
  val icons =
    page.links.filter { link ->
      // Coil needs another library to draw SVG
      ("icon" in link.rel || "apple-touch-icon" in link.rel || "apple-touch-icon-precomposed" in link.rel) &&
        link.href != null && "svg" !in link.type && !link.href.substringBefore('?').endsWith(".svg")
    }
  val logo = icons.maxByOrNull { it.sizes.substringBefore('x').toIntOrNull() ?: if ("icon" in it.rel) 0 else TOUCH_ICON_SIZE }
  return SiteLogo(logo?.href, resolveHttpsUrl(page.base, "/favicon.ico"))
}

/**
 * Returns the `<link>` tags in the head of [html], downloaded from [url]. Reads no further than the
 * head, its first [MAX_HEAD_CHARS] characters, or its first [MAX_HEAD_LINKS] links. [left] sees
 * what's still in the document afterward, so a test can check that it's small.
 */
internal fun headLinks(html: String, url: String, left: (Document) -> Unit = { }): PageLinks =
  StreamParser(Parser.htmlParser()).parse(html.take(MAX_HEAD_CHARS), url).use { parser ->
    val document = parser.document()
    val links = mutableListOf<PageLink>()
    for (element in parser.stream()) {
      if (element.normalName() == "head" || element.normalName() == "body") break
      if (element.normalName() == "link") {
        links += PageLink(element, document.baseUri())
        if (links.size >= MAX_HEAD_LINKS) break
      }
      // a head can hold millions of elements, and each one read stays in the tree unless removed.
      // The text and comments before it go too, all at once: removing them one by one renumbers
      // the rest each time. What comes after it is put back, because the parser has read ahead,
      // and those elements haven't come out of the stream yet
      element.parent()?.let { parent ->
        val ahead = generateSequence(element.nextSibling()) { it.nextSibling() }.toList()
        parent.empty()
        ahead.forEach { parent.appendChild(it) }
      }
    }
    left(document)
    PageLinks(links, document.baseUri())
  }

// jsoup throws on some malformed markup, and a page it can't read counts as one without links
private inline fun pageLinks(url: String, read: () -> PageLinks): PageLinks = attempt { read() } ?: PageLinks(emptyList(), url)

private fun wholePageLinks(html: String, url: String): PageLinks {
  val document = Jsoup.parse(html, url)
  return PageLinks(document.select("link").map { PageLink(it, document.baseUri()) }, document.baseUri())
}

// WordPress links to a feed of every site's comments
private fun SiteFeed.isComments() = title.contains("comments", ignoreCase = true) || "/comments/" in url